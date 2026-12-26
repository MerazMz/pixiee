package me.meraz.pixiee.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import androidx.exifinterface.media.ExifInterface
import com.google.crypto.tink.BinaryKeysetReader
import com.google.crypto.tink.BinaryKeysetWriter
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import com.google.crypto.tink.streamingaead.StreamingAeadKeyTemplates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/** Only ciphertext is written to disk. Neither names nor thumbnails are indexed. */
class VoidVault(context: Context) {
    private val resolver = context.contentResolver
    private val directory = File(context.noBackupFilesDir, "void")
    private val cipher by lazy {
        StreamingAeadConfig.register()
        val keyFile = File(directory, "keyset")
        val master = AndroidKeystoreKmsClient.getOrGenerateNewAeadKey(
            "android-keystore://pixiee.void.v1"
        )
        if (!keyFile.exists()) {
            check(entries().isEmpty()) // Never replace a missing key for an existing vault.
            val keys = KeysetHandle.generateNew(StreamingAeadKeyTemplates.AES256_GCM_HKDF_1MB)
            writeAtomically(keyFile) { keys.write(BinaryKeysetWriter.withFile(it), master) }
        }
        KeysetHandle.read(BinaryKeysetReader.withFile(keyFile), master)
            .getPrimitive(StreamingAead::class.java)
    }

    private fun entries() = directory.listFiles { f -> f.extension == "void" }.orEmpty()

    suspend fun list() = withContext(Dispatchers.IO) { entries().sortedByDescending { it.lastModified() } }

    private fun writeAtomically(target: File, write: (File) -> Unit) {
        check(directory.isDirectory || directory.mkdirs())
        val temp = File(directory, "${target.name}.partial")
        try {
            write(temp)
            java.io.FileOutputStream(temp, true).use { it.fd.sync() }
            check(temp.renameTo(target))
            val fd = Os.open(directory.path, OsConstants.O_RDONLY, 0)
            try { Os.fsync(fd) } finally { Os.close(fd) }
        } finally {
            temp.delete()
        }
    }

    private fun <T> read(file: File, block: (String, String, DataInputStream) -> T): T {
        val aead = cipher
        return file.inputStream().use { raw ->
            DataInputStream(aead.newDecryptingStream(raw, file.name.toByteArray())).use {
                block(it.readUTF(), it.readUTF(), it)
            }
        }
    }

    private fun digest(input: InputStream): ByteArray {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            hash.update(buffer, 0, count)
        }
        return hash.digest()
    }

    /** A failed copy or failed verification must never cause deletion of the original. */
    suspend fun occlude(photo: PhotoItem) = withContext(Dispatchers.IO) {
        val target = File(directory, "${UUID.randomUUID()}.void")
        val original = if (Build.VERSION.SDK_INT >= 29 && photo.uri.scheme == "content") {
            MediaStore.setRequireOriginal(photo.uri)
        } else photo.uri
        fun source() = checkNotNull(resolver.openInputStream(original))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        source().use { BitmapFactory.decodeStream(it, null, bounds) }
        val mime = checkNotNull(bounds.outMimeType)
        check(mime.startsWith("image/") && bounds.outWidth > 0 && bounds.outHeight > 0)
        val aead = cipher
        writeAtomically(target) { temp ->
            temp.outputStream().use { raw ->
                DataOutputStream(aead.newEncryptingStream(raw, target.name.toByteArray())).use { out ->
                    out.writeUTF(photo.displayName)
                    out.writeUTF(mime)
                    val length = source().use { it.copyTo(out, 65536) }
                    check(length > 0 && (photo.sizeBytes <= 0 || length == photo.sizeBytes))
                }
            }
        }
        try {
            val verified = read(target) { _, _, input -> digest(input) }
            check(verified.contentEquals(source().use(::digest)))
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        // Never discard the verified copy if a provider's deletion outcome is ambiguous.
        val deleted = if (photo.uri.scheme == "file") {
            File(checkNotNull(photo.uri.path)).delete()
        } else {
            resolver.delete(photo.uri, null, null) == 1
        }
        check(deleted)
    }

    /** Publish only a fully authenticated and read-back verified restore. */
    suspend fun restore(file: File) = withContext(Dispatchers.IO) {
        read(file) { name, mime, input ->
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, File(name).name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Pixiee")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
            try {
                checkNotNull(resolver.openOutputStream(uri)).use { input.copyTo(it, 65536) }
                val hash = checkNotNull(resolver.openInputStream(uri)).use(::digest)
                check(hash.contentEquals(read(file) { _, _, stream -> digest(stream) }))
                if (Build.VERSION.SDK_INT >= 29) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    check(resolver.update(uri, values, null, null) == 1)
                }
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            check(file.delete())
        }
    }

    // Decode directly from authenticated streams, outside the gallery's shared Coil caches.
    suspend fun preview(file: File, edge: Int): Bitmap = withContext(Dispatchers.IO) {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read(file) { _, _, input -> BitmapFactory.decodeStream(input, null, options) }
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > edge * 1.5) {
            options.inSampleSize *= 2
        }
        val bitmap = read(file) { _, _, input -> checkNotNull(BitmapFactory.decodeStream(input, null, options)) }
        val transform = read(file) { _, _, input ->
            val exif = ExifInterface(input)
            Matrix().apply {
                if (exif.isFlipped) postScale(-1f, 1f)
                postRotate(exif.rotationDegrees.toFloat())
            }
        }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
    }
}
