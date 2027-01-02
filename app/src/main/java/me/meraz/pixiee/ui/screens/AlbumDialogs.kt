package me.meraz.pixiee.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.meraz.pixiee.data.AlbumFolder
import me.meraz.pixiee.data.AlbumSummary
import me.meraz.pixiee.data.PhotoItem
import me.meraz.pixiee.data.validAlbumName
import me.meraz.pixiee.ui.GalleryViewModel

internal data class AlbumRequest(
    val action: String,
    val photos: List<PhotoItem>,
    val source: AlbumSummary? = null
)

@Composable
internal fun AlbumDialogs(
    model: GalleryViewModel,
    request: AlbumRequest?,
    albums: List<AlbumSummary>,
    occlude: (List<PhotoItem>) -> Unit,
    close: () -> Unit
) {
    val progress by model.albumProgress.collectAsStateWithLifecycle()
    val result by model.albumResult.collectAsStateWithLifecycle()
    val message = progress ?: result
    if (message != null) {
        AlertDialog(
            onDismissRequest = { if (progress == null) model.clearAlbumResult() },
            text = { Text(message) },
            confirmButton = {
                if (progress == null) TextButton(onClick = model::clearAlbumResult) { Text("Done") }
            }
        )
        return
    }
    if (request == null) return
    val (action, photos, source) = request
    val context = LocalContext.current
    var target by remember(request) { mutableStateOf<AlbumSummary?>(null) }
    var naming by remember(request) { mutableStateOf(action == "Create" || action == "Rename") }
    var name by remember(request) { mutableStateOf(if (action == "Rename") source?.name.orEmpty() else "") }
    val clean = name.trim()
    val copy = action == "Copy"
    val empty = source?.count == 0
    val transfer = action in listOf("Copy", "Move", "Merge") || (action == "Rename" && !empty)
    val folder = if (naming) {
        val volume = if (copy) "external_primary" else photos.firstOrNull()?.folder?.volume ?: "external_primary"
        val parent = if (action == "Rename") source?.folder?.path?.trimEnd('/')?.substringBeforeLast('/', "Pictures") else null
        AlbumFolder(volume, "${parent ?: "Pictures"}/$clean/")
    } else target?.folder
    val problem = when {
        empty && action !in listOf("Delete", "Rename") -> "This album is empty. Select photos and choose Move or Copy to fill it."
        source != null && source.count != photos.size -> "The album changed. Please select it again."
        action == "Delete" && !empty && (Build.VERSION.SDK_INT < 30 || photos.any { it.uri.scheme != "content" }) ->
            "Some photos cannot go to Android Trash. Nothing will be permanently deleted."
        transfer && (Build.VERSION.SDK_INT < 29 || photos.any { it.folder == null }) ->
            "Moving and copying require indexed photos on Android 10 or newer."
        transfer && !copy && folder != null && photos.any { it.folder?.volume != folder.volume } ->
            "Moving between storage devices isn't supported. Copy the photos instead."
        else -> null
    }
    val conflict = naming && albums.any { it.name.equals(clean, true) }
    val ready = problem == null && (!transfer || folder != null) &&
        (!naming || (validAlbumName(clean) && !conflict))
    fun submit() {
        when {
            action == "Void" -> occlude(photos)
            action == "Delete" && !empty -> model.trashItems(photos)
            action == "Delete" -> model.editEmptyAlbum(source?.name, null)
            action == "Create" || (action == "Rename" && empty) -> model.editEmptyAlbum(source?.name, clean)
            transfer -> model.transfer(photos, checkNotNull(folder), copy, target?.takeIf { it.count == 0 }?.name)
        }
        close()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) submit()
        else Toast.makeText(context, "Original photo access is needed to preserve metadata.", Toast.LENGTH_LONG).show()
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (action == "Create") "Create album" else "$action ${source?.name ?: "photos"}") },
        text = {
            Column {
                if (action != "Create") Text("${photos.size} photos", style = MaterialTheme.typography.labelLarge)
                when {
                    problem != null -> Text(problem)
                    action == "Delete" -> Text(if (empty) "Remove this empty album?" else
                        "Send all these photos to Trash? Other files in the folder stay where they are.")
                    action == "Void" -> Text("Move all photos into Void? They will be stored individually, without the album grouping.")
                    naming -> {
                        OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Album name") })
                        Text(when {
                            conflict -> "An album with this name already exists."
                            clean.isNotEmpty() && !validAlbumName(clean) -> "Enter a valid folder name."
                            !transfer -> "Find it in All albums. The folder is created when you add photos."
                            else -> "${if (copy) "Copy" else "Move"} photos to ${folder?.path}. Other files stay in place."
                        })
                    }
                    target != null -> Text(
                        "${if (copy) "Copy" else "Move"} photos into ${folder?.path}? " +
                            if (copy) "Originals stay in place." else "They'll leave their original albums."
                    )
                    else -> {
                        Text("Choose a destination")
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            if (action != "Merge") item {
                                TextButton(onClick = { naming = true }) { Text("+ New album") }
                            }
                            val available = albums.filter { album ->
                                album.folder != null && photos.none { it.folder == album.folder } &&
                                    (action != "Merge" || album.count > 0)
                            }
                            if (available.isEmpty()) item { Text("No other compatible albums") }
                            items(available) { album ->
                                Column(Modifier.fillMaxWidth().clickable { target = album }.padding(vertical = 12.dp)) {
                                    Text(album.name)
                                    Text("${storageLabel(album)} · ${album.folder?.path}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        confirmButton = {
            if (ready) TextButton(onClick = {
                if (copy && Build.VERSION.SDK_INT >= 29 &&
                    context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED
                ) permission.launch(Manifest.permission.ACCESS_MEDIA_LOCATION) else submit()
            }) { Text(if (action == "Delete" && !empty) "Move to Trash" else action) }
        }
    )
}
