package me.meraz.pixiee.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import me.meraz.pixiee.data.VoidVault
import me.meraz.pixiee.ui.GalleryViewModel
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.theme.PixieeColors
import java.io.File

@Composable
fun VoidDialogs(viewModel: GalleryViewModel, count: Int, accept: () -> Unit, cancel: () -> Unit) {
    val progress by viewModel.vaultProgress.collectAsStateWithLifecycle()
    val result by viewModel.vaultResult.collectAsStateWithLifecycle()
    when {
        progress != null -> AlertDialog(
            onDismissRequest = {},
            title = { Text(progress.orEmpty()) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {}
        )
        result != null -> AlertDialog(
            onDismissRequest = viewModel::clearVaultResult,
            text = { Text(result.orEmpty()) },
            confirmButton = { TextButton(onClick = viewModel::clearVaultResult) { Text("Done") } }
        )
        count > 0 -> AlertDialog(
            onDismissRequest = cancel,
            icon = { Icon(PixieeIcons.Void, null, Modifier.size(36.dp), PixieeColors.PureWhite) },
            title = { Text(if (count == 1) "Occlude photo?" else "Occlude $count photos?") },
            text = {
                Text(
                    "Move to encrypted Void and remove the originals without using Trash. " +
                        "Photo location access preserves the original metadata. Existing copies and backups are unaffected.\n\n" +
                        "Hold Trash for 2 seconds, then slide to Photos without lifting. Use your screen lock to enter.\n\n" +
                        "Restore photos before uninstalling Pixiee or clearing its data. Otherwise they’ll be lost."
                )
            },
            confirmButton = { TextButton(onClick = accept) { Text("Occlude") } },
            dismissButton = { TextButton(onClick = cancel) { Text("Cancel") } }
        )
    }
}

@Composable
fun VoidSpaceScreen(viewModel: GalleryViewModel, onClose: () -> Unit) {
    val revision by viewModel.vaultRevision.collectAsStateWithLifecycle()
    var files by remember { mutableStateOf<List<File>?>(null) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var restore by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(revision) {
        selected = null
        files = viewModel.vault.list()
    }
    fun back() {
        if (selected == null) onClose() else selected = null
    }
    BackHandler { back() }
    Column(
        Modifier.fillMaxSize().background(PixieeColors.Black).safeDrawingPadding()
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp)
                .background(PixieeColors.PillDark, RoundedCornerShape(28.dp)).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = ::back) { Icon(PixieeIcons.Back, "Back", tint = PixieeColors.PureWhite) }
            Spacer(Modifier.weight(1f))
            Icon(PixieeIcons.Void, null, Modifier.size(26.dp), PixieeColors.PureWhite)
            Spacer(Modifier.width(8.dp))
            Text("Void", style = MaterialTheme.typography.titleMedium, color = PixieeColors.PureWhite)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(PixieeIcons.Lock, "Lock Void", tint = PixieeColors.PureWhite) }
        }
        val photos = files
        val start = selected
        when {
            photos == null -> CircularProgressIndicator()
            photos.isEmpty() -> Column(
                Modifier.weight(1f).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(PixieeIcons.Void, null, Modifier.size(78.dp), PixieeColors.PureWhite)
                Spacer(Modifier.height(16.dp))
                Text("No private photos", style = MaterialTheme.typography.titleLarge, color = PixieeColors.PureWhite)
                Spacer(Modifier.height(8.dp))
                Text("Choose Occlude on a photo to move it here.", color = PixieeColors.Muted,
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            }
            start == null -> LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                itemsIndexed(photos, key = { _, file -> file.name }) { index, file ->
                    PrivateImage(viewModel.vault, file, index, false,
                        Modifier.aspectRatio(1f).clip(RoundedCornerShape(15.dp)).clickable { selected = index })
                }
            }
            else -> {
                val pager = rememberPagerState(initialPage = start) { photos.size }
                HorizontalPager(pager, Modifier.weight(1f)) { index ->
                    PrivateImage(viewModel.vault, photos[index], index, true, Modifier.fillMaxSize())
                }
                TextButton(
                    enabled = !pager.isScrollInProgress,
                    onClick = { restore = photos[pager.currentPage] }
                ) {
                    Icon(PixieeIcons.Restore, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Restore to gallery")
                }
            }
        }
    }
    restore?.let { photo ->
        AlertDialog(
            onDismissRequest = { restore = null },
            title = { Text("Restore to gallery?") },
            text = { Text("This removes the photo from Void and makes it visible to other apps.") },
            confirmButton = {
                TextButton(onClick = { restore = null; viewModel.restoreFromVoid(photo) }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { restore = null }) { Text("Cancel") } }
        )
    }
}

private val decodeSlots = Semaphore(2)

@Composable
private fun PrivateImage(vault: VoidVault, file: File, index: Int, full: Boolean, modifier: Modifier) {
    var failed by remember(file) { mutableStateOf(false) }
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file, full) {
        try {
            value = decodeSlots.withPermit { vault.preview(file, if (full) 2048 else 384).asImageBitmap() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    Box(modifier.background(if (full) PixieeColors.Black else PixieeColors.Surface), Alignment.Center) {
        image?.let {
            Image(it, "Private photo ${index + 1}", Modifier.fillMaxSize(),
                contentScale = if (full) ContentScale.Fit else ContentScale.Crop)
        }
        if (failed) Text("Preview unavailable", textAlign = TextAlign.Center, color = PixieeColors.Muted)
    }
}
