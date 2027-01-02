package me.meraz.pixiee.data

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore.MediaColumns
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** Android refuses to restore an SD card photo unless its URI names the card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SdCardTrashTest {

    @Test
    fun `trashed photos are addressed on the storage they live on`() = runBlocking {
        ShadowContentResolver.registerProviderInternal("media", TrashedRows)

        val uris = MediaRepository(RuntimeEnvironment.getApplication())
            .loadSystemTrashedPhotos().associate { it.id to it.uri.toString() }

        assertEquals("content://media/0295-11f5/images/media/7", uris[7L])
        assertEquals("content://media/external_primary/images/media/8", uris[8L])
    }

    private object TrashedRows : ContentProvider() {
        override fun query(
            uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?
        ): Cursor {
            val columns = checkNotNull(projection)
            return MatrixCursor(columns).apply {
                for ((id, volume) in listOf(7L to "0295-11f5", 8L to "external_primary")) {
                    addRow(columns.map {
                        when (it) {
                            MediaColumns._ID -> id
                            MediaColumns.VOLUME_NAME -> volume
                            MediaColumns.DISPLAY_NAME -> "photo$id.jpg"
                            else -> 0
                        }
                    })
                }
            }
        }

        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }
}
