package me.meraz.pixiee.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.exifinterface.media.ExifInterface
import coil.imageLoader
import coil.memory.MemoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

object PhotoRotations {
    private val versions = mutableStateMapOf<Uri, Int>()

    fun version(uri: Uri) = versions[uri] ?: 0

    /** Edit the original orientation tag, never re-encode the viewer's downsampled bitmap. */
    suspend fun save(context: Context, photo: PhotoItem, degrees: Int, preview: Bitmap) {
        require(degrees % 90 == 0)
        val resolver = context.contentResolver
        val uri = photo.uri
        val cache = context.imageLoader.memoryCache
        withContext(NonCancellable + Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outMimeType !in setOf("image/jpeg", "image/webp", "image/png")) {
                throw UnsupportedOperationException("Unsupported photo format")
            }
            // "rw" opens without truncation. ExifInterface preserves existing mirror flags
            // and backs up the source before rewriting the metadata.
            fun write(exif: ExifInterface) {
                // Screenshots and exports often have no EXIF block. AndroidX leaves
                // an undefined orientation undefined when asked to rotate it.
                if (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) !in 1..8) {
                    exif.resetOrientation()
                }
                exif.rotate(degrees)
                exif.saveAttributes()
            }
            if (uri.scheme == "file") {
                write(ExifInterface(File(requireNotNull(uri.path))))
            } else {
                val descriptor = resolver.openFileDescriptor(uri, "rw") ?: throw IOException("Cannot open photo")
                descriptor.use { write(ExifInterface(it.fileDescriptor)) }
            }

            // The media scanner may not yet have regenerated the system thumbnail.
            if (cache != null) {
                val matrix = Matrix().apply { setRotate(degrees.toFloat()) }
                val image = Bitmap.createBitmap(preview, 0, 0, preview.width, preview.height, matrix, true)
                val scale = (256f / maxOf(image.width, image.height)).coerceAtMost(1f)
                val thumb = Bitmap.createScaledBitmap(
                    image, (image.width * scale).toInt().coerceAtLeast(1),
                    (image.height * scale).toInt().coerceAtLeast(1), true
                )
                val stale = setOf(uri.toString(), "grid_512_${photo.id}", "grid_1080_${photo.id}",
                    "thumb_${photo.id}", "trash_full_${photo.id}")
                cache.keys.filter { it.key in stale }.forEach(cache::remove)
                cache[MemoryCache.Key(uri.toString())] = MemoryCache.Value(image)
                cache[MemoryCache.Key("thumb_${photo.id}")] = MemoryCache.Value(thumb)
            }
            withContext(Dispatchers.Main.immediate) { versions[uri] = version(uri) + 1 }
        }
    }
}
