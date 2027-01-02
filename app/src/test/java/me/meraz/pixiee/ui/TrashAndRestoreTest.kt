package me.meraz.pixiee.ui

import android.app.AppOpsManager
import android.app.Application
import android.net.Uri
import android.os.Looper
import android.os.Process
import me.meraz.pixiee.data.PhotoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment
import java.time.LocalDate

/**
 * Protects the promise that a trashed photo can be brought back until the viewer closes.
 * If one of these fails, a feature people use has changed: fix the code, not the test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TrashAndRestoreTest {

    private lateinit var app: Application
    private lateinit var viewModel: GalleryViewModel
    private val photos = listOf(photo(1), photo(2), photo(3))

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        // Grant all-files access, so photos go to Trash without a system dialog.
        ShadowEnvironment.addExternalDir("shared")
        shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED
        )
        viewModel = GalleryViewModel(app)
    }

    @Test
    fun `back from an album returns to the albums tab`() {
        viewModel.selectTab(PixieeTab.Albums)
        viewModel.openAlbum(1)
        assertEquals(PixieeTab.Gallery, viewModel.activeTab.value)
        assertTrue(viewModel.handleSystemBack())
        assertNull(viewModel.selectedAlbumId.value)
        assertEquals(PixieeTab.Albums, viewModel.activeTab.value)
    }

    @Test
    fun `restoring the displayed pending photo leaves other photos queued`() {
        viewModel.trashItems(photos)
        val target = photos[1]
        val preview = me.meraz.pixiee.data.TrashedItem(
            target.id, target.uri, target.displayName, daysRemaining = 30, isPendingLocal = true
        )
        viewModel.restoreItems(listOf(preview))
        assertEquals(listOf(1L, 3L), viewModel.pendingQueue.value.map { it.id })
        assertEquals(2, viewModel.undoBanner.value?.stackSize)
    }

    @Test
    fun `swiping down brings back the photo just trashed`() {
        viewModel.openViewer(photos, 1, "Pixiee")
        viewModel.trashPhotoFromViewer(photos[1])
        assertEquals(listOf(1L, 3L), viewerIds())

        viewModel.swipeDownRestore()

        assertEquals(setOf(1L, 2L, 3L), viewerIds().toSet())
        assertTrue(viewModel.pendingQueue.value.isEmpty())
        assertNull(viewModel.statusPill.value)
    }

    @Test
    fun `swiping down repeatedly restores the newest photo first`() {
        viewModel.openViewer(photos, 0, "Pixiee")
        viewModel.trashPhotoFromViewer(photos[0])
        viewModel.trashPhotoFromViewer(photos[1])

        viewModel.swipeDownRestore()
        assertEquals(setOf(2L, 3L), viewerIds().toSet())

        viewModel.swipeDownRestore()
        assertEquals(setOf(1L, 2L, 3L), viewerIds().toSet())
    }

    @Test
    fun `trashing in the viewer offers undo and review`() {
        viewModel.openViewer(photos, 0, "Pixiee")
        viewModel.trashPhotoFromViewer(photos[0])

        assertEquals(1L, viewModel.undoBanner.value?.item?.id)
        viewModel.openPendingSheet()
        assertTrue(viewModel.showPendingSheet.value)
    }

    @Test
    fun `undo after trashing a selection restores the last photo`() {
        viewModel.trashItems(photos)
        assertNotNull(viewModel.undoBanner.value)
        assertEquals(3, viewModel.undoBanner.value?.stackSize)

        viewModel.undoLastTrash()

        assertEquals(listOf(1L, 2L), viewModel.pendingQueue.value.map { it.id })
    }

    @Test
    fun `closing the viewer moves queued photos to Trash`() {
        viewModel.openViewer(photos, 0, "Pixiee")
        viewModel.trashPhotoFromViewer(photos[0])

        viewModel.closeViewer()

        assertNull(viewModel.viewerSession.value)
        assertTrue(viewModel.pendingQueue.value.isEmpty())
        assertEquals(listOf(photos[0].uri), waitForTrashedUris())
    }

    private fun viewerIds() = viewModel.viewerSession.value?.items.orEmpty().map { it.id }

    /** The move runs on a background thread, so give it a moment to reach MediaStore. */
    private fun waitForTrashedUris(): List<Uri> {
        val resolver = shadowOf(app.contentResolver)
        val deadline = System.currentTimeMillis() + 5_000
        while (resolver.updateStatements.isEmpty() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        return resolver.updateStatements.map { it.uri }
    }

    private fun photo(id: Long): PhotoItem {
        val date = LocalDate.of(2026, 1, 1)
        return PhotoItem(
            id = id,
            uri = Uri.parse("content://media/external/images/media/$id"),
            displayName = "photo$id.jpg",
            dateAddedSec = id,
            dateTakenMs = id * 1000,
            bucketId = 1,
            bucketName = "Camera",
            width = 100,
            height = 100,
            sizeBytes = 1000,
            localDate = date,
            addedDate = date,
            dateLabel = "Jan 1, 2026"
        )
    }
}
