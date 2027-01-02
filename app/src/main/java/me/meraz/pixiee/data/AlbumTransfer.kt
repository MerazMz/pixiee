package me.meraz.pixiee.data

import android.content.ContentResolver
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.CancellationException

data class AlbumFolder(val volume: String, val path: String)

internal fun validAlbumName(name: String): Boolean =
    name.isNotBlank() && name == name.trim() && !name.startsWith('.') && !name.endsWith('.') &&
        name.toByteArray().size <= 200 && name.none { it.isISOControl() || it in "/\\:*?\"<>|" }

// MediaStore owns conflict resolution and the index. Never emulate a move by
// deleting an original after copying it across volumes.
@RequiresApi(Build.VERSION_CODES.Q)
internal suspend fun ContentResolver.transferPhotos(
    photos: List<PhotoItem>,
    folder: AlbumFolder,
    copy: Boolean,
    progress: (Int) -> Unit
): Int = withContext(Dispatchers.IO) {
    var completed = 0
    for (photo in photos) {
        ensureActive()
        try {
            val values = ContentValues().apply { put(MediaColumns.RELATIVE_PATH, folder.path) }
            if (copy) {
                val type = getType(photo.uri) ?: break
                check(type.startsWith("image/"))
                values.put(MediaColumns.DISPLAY_NAME, photo.displayName)
                values.put(MediaColumns.MIME_TYPE, type)
                values.put(MediaColumns.IS_PENDING, 1)
                val collection = MediaStore.Images.Media.getContentUri(folder.volume)
                val target = checkNotNull(insert(collection, values))
                try {
                    val bytes = checkNotNull(openInputStream(MediaStore.setRequireOriginal(photo.uri))).use { input ->
                        checkNotNull(openOutputStream(target)).use { output -> input.copyTo(output) }
                    }
                    check(bytes > 0 && (photo.sizeBytes <= 0 || bytes == photo.sizeBytes))
                    val publish = ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }
                    check(update(target, publish, null, null) == 1)
                } catch (e: Exception) {
                    runCatching { delete(target, null, null) }
                    throw e
                }
            } else {
                check(photo.folder?.volume == folder.volume)
                check(update(photo.uri, values, null, null) == 1)
            }
            progress(++completed)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            break
        }
    }
    completed
}
