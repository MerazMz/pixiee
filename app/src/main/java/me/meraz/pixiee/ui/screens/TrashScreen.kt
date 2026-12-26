package me.meraz.pixiee.ui.screens

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.drawable.Animatable
import android.os.Build
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.sqrt
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import me.meraz.pixiee.R
import me.meraz.pixiee.data.TrashedItem
import me.meraz.pixiee.ui.components.ExpandButton
import me.meraz.pixiee.ui.components.HoldToConfirm
import me.meraz.pixiee.ui.components.MetadataSheet
import me.meraz.pixiee.ui.components.PreviewPhoto
import me.meraz.pixiee.ui.components.SelectionPreview
import me.meraz.pixiee.ui.components.fileExtension
import me.meraz.pixiee.ui.components.formatDateTime
import me.meraz.pixiee.ui.components.formatFileSize
import me.meraz.pixiee.ui.components.formatMegapixels
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.rememberPixieeHaptics
import me.meraz.pixiee.ui.theme.PixieeColors

@Composable
fun TrashScreen(
    items: List<TrashedItem>,
    isBusy: Boolean,
    onPreview: (TrashedItem) -> Unit,
    onRestoreMany: (List<TrashedItem>) -> Unit,
    onDeleteMany: (List<TrashedItem>) -> Unit,
    onEmptyTrash: () -> Unit,
    onSelectionActiveChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var confirmDeleteTargets by remember { mutableStateOf<List<TrashedItem>?>(null) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }

    // Back clears an active selection before it navigates anywhere
    val selectionActive = selectedIds.isNotEmpty()
    DisposableEffect(selectionActive) {
        onSelectionActiveChange(selectionActive)
        onDispose { onSelectionActiveChange(false) }
    }

    BackHandler(enabled = selectionActive) {
        selectedIds = emptySet()
    }

    // Drop ids that no longer exist (e.g. after a restore) so counts stay honest
    LaunchedEffect(items) {
        val valid = items.mapTo(mutableSetOf()) { it.id }
        selectedIds = selectedIds.filterTo(mutableSetOf()) { it in valid }
    }

    if (items.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AndroidView(
                    modifier = Modifier.size(176.dp, 132.dp),
                    factory = { context ->
                        ImageView(context).apply {
                            if (Build.VERSION.SDK_INT >= 28 && ValueAnimator.areAnimatorsEnabled()) {
                                setImageResource(R.drawable.trash_motion)
                                (drawable as? Animatable)?.start()
                            } else {
                                setImageResource(R.drawable.trash_still)
                            }
                        }
                    },
                    onRelease = { (it.drawable as? Animatable)?.stop() }
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Trash is empty",
                    style = MaterialTheme.typography.titleLarge,
                    color = PixieeColors.White
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Deleted photos stay here for 30 days.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PixieeColors.Muted
                )
            }
        }
        return
    }

    val context = LocalContext.current
    val pixieeHaptics = rememberPixieeHaptics()
    val density = LocalDensity.current
    val inSelection = selectedIds.isNotEmpty()
    val gridState = rememberLazyGridState()

    var isDragSelecting by remember { mutableStateOf(false) }
    var dragPointerPos by remember { mutableStateOf<Offset?>(null) }
    var dragAnchorIndex by remember { mutableIntStateOf(-1) }
    var dragAddMode by remember { mutableStateOf(true) }
    var dragPreSelection by remember { mutableStateOf(emptySet<Long>()) }

    val latestItems by rememberUpdatedState(items)
    val padStartPx = with(density) { 14.dp.toPx() }
    val padTopPx = with(density) { 98.dp.toPx() }
    val edgeZonePx = with(density) { 136.dp.toPx() }

    fun updateCumulativeSelectionAt(pos: Offset) {
        val anchor = dragAnchorIndex
        val list = latestItems
        if (anchor < 0 || list.isEmpty()) return
        val hit = gridState.nearestVisibleIndexAt(pos, padStartPx, padTopPx) ?: return
        val lo = minOf(anchor, hit).coerceIn(0, list.lastIndex)
        val hi = maxOf(anchor, hit).coerceIn(0, list.lastIndex)
        val rangeIds = HashSet<Long>(hi - lo + 1)
        for (i in lo..hi) {
            rangeIds.add(list[i].id)
        }
        selectedIds = if (dragAddMode) {
            dragPreSelection + rangeIds
        } else {
            dragPreSelection - rangeIds
        }
    }

    LaunchedEffect(isDragSelecting) {
        if (!isDragSelecting) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { }
            val pos = dragPointerPos ?: continue
            val viewportH = gridState.layoutInfo.viewportSize.height.toFloat()
            if (viewportH <= 0f) continue
            val deltaPx = when {
                pos.y > viewportH - edgeZonePx -> {
                    val ratio = ((pos.y - (viewportH - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                    6f + 110f * ratio * ratio
                }
                pos.y < edgeZonePx -> {
                    val ratio = ((edgeZonePx - pos.y) / edgeZonePx).coerceIn(0f, 1f)
                    -(6f + 110f * ratio * ratio)
                }
                else -> 0f
            }
            if (deltaPx != 0f) {
                val moved = gridState.scrollBy(deltaPx)
                if (moved != 0f) {
                    updateCumulativeSelectionAt(pos)
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(3),
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(items) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            var longPressed = true
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) { longPressed = false; break }
                                if (event.changes.count { it.pressed } > 1) { longPressed = false; break }
                                val travel = sqrt(
                                    (change.position.x - down.position.x) * (change.position.x - down.position.x) +
                                    (change.position.y - down.position.y) * (change.position.y - down.position.y)
                                )
                                if (travel > viewConfiguration.touchSlop) { longPressed = false; break }
                            }
                            longPressed
                        } ?: true
                        if (!held) return@awaitEachGesture

                        val startIdx = gridState.visibleItemIndexAt(down.position, padStartPx, padTopPx)
                            ?: return@awaitEachGesture
                        val startItem = items.getOrNull(startIdx) ?: return@awaitEachGesture
                        pixieeHaptics.selectConfirm()
                        dragPreSelection = selectedIds
                        dragAddMode = startItem.id !in selectedIds
                        dragAnchorIndex = startIdx
                        dragPointerPos = down.position
                        isDragSelecting = true
                        updateCumulativeSelectionAt(down.position)

                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { change ->
                                    if (change.pressed || change.positionChanged()) change.consume()
                                }
                                val change = event.changes.firstOrNull { it.pressed } ?: break
                                dragPointerPos = change.position
                                updateCumulativeSelectionAt(change.position)
                            }
                        } finally {
                            isDragSelecting = false
                            dragPointerPos = null
                            dragAnchorIndex = -1
                        }
                    }
                },
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = 98.dp,
                bottom = 160.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                val isSelected = item.id in selectedIds
                TrashTile(
                    item = item,
                    isSelected = isSelected,
                    inSelection = inSelection,
                    onExpand = { previewIndex = index },
                    onClick = {
                        if (inSelection) {
                            selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                        } else {
                            onPreview(item)
                        }
                    }
                )
            }
        }

        // Bottom action zone, lifted above the floating nav pill
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 78.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (inSelection) {
                SelectionActionBar(
                    count = selectedIds.size,
                    allSelected = selectedIds.size == items.size,
                    onToggleAll = {
                        selectedIds = if (selectedIds.size == items.size) {
                            emptySet()
                        } else {
                            items.mapTo(mutableSetOf()) { it.id }
                        }
                    },
                    onRestore = {
                        onRestoreMany(items.filter { it.id in selectedIds })
                        selectedIds = emptySet()
                    },
                    onDelete = {
                        confirmDeleteTargets = items.filter { it.id in selectedIds }
                    }
                )
            } else {
                HoldToConfirm(
                    label = "Hold to empty trash",
                    confirmedLabel = "Emptying trash",
                    icon = PixieeIcons.Trash,
                    onConfirm = onEmptyTrash,
                    enabled = !isBusy
                )
            }
        }

        if (isBusy) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .shadow(16.dp, RoundedCornerShape(24.dp), clip = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = PixieeColors.SurfaceElevated
                ) {
                    Text(
                        text = "Working…",
                        style = MaterialTheme.typography.labelMedium,
                        color = PixieeColors.White,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }

    previewIndex?.let { start ->
        SelectionPreview(
            count = items.size,
            startIndex = start,
            photoAt = { items.getOrNull(it)?.let { t -> PreviewPhoto(t.id, t.uri, t.displayName) } },
            selectedIds = selectedIds,
            onToggle = { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id },
            onClose = { previewIndex = null }
        )
    }

    confirmDeleteTargets?.let { targets ->
        DeleteConfirmDialog(
            items = targets,
            title = "Delete ${if (targets.size == 1) "1 photo" else "${targets.size} photos"} forever?",
            body = if (targets.size == 1) {
                "This photo will be gone for good. It won't go back to your gallery."
            } else {
                "These photos will be gone for good. They won't go back to your gallery."
            },
            confirmLabel = "Delete",
            onCancel = { confirmDeleteTargets = null },
            onConfirm = {
                onDeleteMany(targets)
                confirmDeleteTargets = null
                selectedIds = emptySet()
            }
        )
    }
}

@Composable
private fun TrashTile(
    item: TrashedItem,
    isSelected: Boolean,
    inSelection: Boolean,
    onExpand: () -> Unit,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(20.dp))
            .background(PixieeColors.Surface)
            .clickable(onClick = onClick)
    ) {
        val request = remember(item.id) {
            ImageRequest.Builder(context)
                .data(item.uri)
                .memoryCacheKey("thumb_${item.id}")
                .setParameter("pixiee_thumb", true)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .size(240)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = item.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isSelected) 0.4f else 1f)
        )

        if (!inSelection) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PixieeColors.PillDark)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${item.daysRemaining}d",
                    style = MaterialTheme.typography.labelSmall,
                    color = PixieeColors.White
                )
            }
        }

        if (inSelection) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) PixieeColors.PureWhite else PixieeColors.PillDark),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = PixieeIcons.Check,
                        contentDescription = "Selected",
                        tint = PixieeColors.Black,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        if (inSelection) {
            ExpandButton(item.displayName, 3, onExpand, Modifier.align(Alignment.BottomEnd))
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(2.dp, PixieeColors.PureWhite, RoundedCornerShape(20.dp))
            )
        }
    }
}

/** Which visible grid cell sits under [position], or null if the finger is in a gap.
 *  Touch positions are in node space (content padding included) while item offsets are
 *  content-relative (padding excluded) — so the padding must be subtracted first. */
private fun LazyGridState.visibleItemIndexAt(
    position: Offset,
    padStartPx: Float,
    padTopPx: Float
): Int? {
    val x = position.x - padStartPx
    val y = position.y - padTopPx
    return layoutInfo.visibleItemsInfo.firstOrNull { info ->
        x >= info.offset.x && x < info.offset.x + info.size.width &&
                y >= info.offset.y && y < info.offset.y + info.size.height
    }?.index
}

private fun LazyGridState.nearestVisibleIndexAt(
    position: Offset,
    padStartPx: Float,
    padTopPx: Float
): Int? {
    visibleItemIndexAt(position, padStartPx, padTopPx)?.let { return it }
    val x = position.x - padStartPx
    val y = position.y - padTopPx
    var bestIdx: Int? = null
    var bestDist = Float.MAX_VALUE
    for (info in layoutInfo.visibleItemsInfo) {
        val cx = info.offset.x + info.size.width / 2f
        val cy = info.offset.y + info.size.height / 2f
        val dx = x - cx
        val dy = y - cy
        val dist = dy * dy * 2f + dx * dx
        if (dist < bestDist) {
            bestDist = dist
            bestIdx = info.index
        }
    }
    return bestIdx
}

@Composable
private fun SelectionActionBar(
    count: Int,
    allSelected: Boolean,
    onToggleAll: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier.shadow(16.dp, RoundedCornerShape(26.dp), clip = false),
        shape = RoundedCornerShape(26.dp),
        color = PixieeColors.PillDark
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onToggleAll)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = if (allSelected) "Clear" else "All",
                    style = MaterialTheme.typography.labelMedium,
                    color = PixieeColors.Muted
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(PixieeColors.PureWhite)
                    .clickable(onClick = onRestore)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = PixieeIcons.Restore,
                        contentDescription = null,
                        tint = PixieeColors.Black,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Restore $count",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PixieeColors.Black
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(PixieeColors.SurfaceElevated)
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = PixieeIcons.Trash,
                        contentDescription = null,
                        tint = PixieeColors.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Delete $count",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PixieeColors.White
                    )
                }
            }
        }
    }
}

/** Full-screen preview shown from the app root so it draws over the floating chrome. */
@Composable
fun TrashPreviewOverlay(
    item: TrashedItem,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    var showInfoSheet by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixieeColors.Black)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(item.uri)
                .memoryCacheKey("trash_full_${item.id}")
                .placeholderMemoryCacheKey("thumb_${item.id}")
                .size(2048)
                .crossfade(false)
                .build(),
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(PixieeColors.PillDark)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PixieeIcons.Close,
                    contentDescription = "Close preview",
                    tint = PixieeColors.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PixieeColors.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Auto-deletes in ${item.daysRemaining} days",
                    style = MaterialTheme.typography.labelSmall,
                    color = PixieeColors.Muted
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(PixieeColors.PillDark)
                    .clickable(onClick = { showInfoSheet = true }),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PixieeIcons.Info,
                    contentDescription = "Photo details",
                    tint = PixieeColors.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(PixieeColors.PureWhite)
                    .clickable(onClick = onRestore),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = PixieeIcons.Restore,
                        contentDescription = null,
                        tint = PixieeColors.Black,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Restore",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PixieeColors.Black
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(PixieeColors.SurfaceElevated)
                    .clickable(onClick = onDeleteForever),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = PixieeIcons.Trash,
                        contentDescription = null,
                        tint = PixieeColors.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Delete forever",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PixieeColors.White
                    )
                }
            }
        }

        if (showInfoSheet) {
            MetadataSheet(
                title = item.displayName,
                subtitle = "In Trash",
                thumbUri = item.uri,
                rows = buildList {
                    item.bucketName?.let { add("Album" to it) }
                    formatDateTime(item.dateTakenMs)?.let { add("Taken" to it) }
                    if (item.width > 0 && item.height > 0) {
                        add(
                            "Dimensions" to "${item.width} × ${item.height}" +
                                    " · ${formatMegapixels(item.width, item.height)}"
                        )
                    }
                    if (item.sizeBytes > 0) {
                        add("File size" to formatFileSize(item.sizeBytes))
                    }
                    add("Format" to fileExtension(item.displayName))
                    add("Trash" to "Auto-deletes in ${item.daysRemaining} days")
                },
                onDismiss = { showInfoSheet = false }
            )
        }
    }
}

@Composable
private fun DeleteConfirmDialog(
    items: List<TrashedItem>,
    title: String,
    body: String,
    confirmLabel: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 26.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(PixieeColors.Surface)
                .padding(20.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = PixieeColors.White
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = PixieeColors.Muted
            )

            if (items.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                val shown = items.take(9)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(64.dp)
                ) {
                    itemsIndexed(shown, key = { _, it -> it.id }) { _, thumb ->
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(thumb.uri)
                                .size(128)
                                .build(),
                            contentDescription = thumb.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(PixieeColors.SurfaceElevated)
                        )
                    }
                    if (items.size > shown.size) {
                        item {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(PixieeColors.SurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "+${items.size - shown.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PixieeColors.Muted
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(PixieeColors.SurfaceElevated)
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PixieeColors.White
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(PixieeColors.PureWhite)
                        .clickable(onClick = onConfirm),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = confirmLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PixieeColors.Black
                    )
                }
            }
        }
    }
}
