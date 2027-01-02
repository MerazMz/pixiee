package me.meraz.pixiee.ui.screens

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.meraz.pixiee.data.AlbumSummary
import me.meraz.pixiee.data.PhotoItem
import me.meraz.pixiee.data.PhotoRotations
import me.meraz.pixiee.ui.SortMode
import me.meraz.pixiee.ui.TempLifetime
import me.meraz.pixiee.ui.components.ExpandButton
import me.meraz.pixiee.ui.components.LockPanel
import me.meraz.pixiee.ui.components.PreviewPhoto
import me.meraz.pixiee.ui.components.SelectionPreview
import me.meraz.pixiee.ui.components.SelectionRail
import me.meraz.pixiee.ui.components.formatVideoDuration
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.rememberPixieeHaptics
import me.meraz.pixiee.ui.theme.PixieeColors

private val MonthHeaderFormat = DateTimeFormatter.ofPattern("MMMM yyyy")

/** Pinch-out (fingers apart) grows tiles, pinch-in shrinks them, one column per step. */
private const val COLUMN_STEP_ZOOM = 1.22f
private const val MIN_COLUMNS = 1
private const val MAX_COLUMNS = 7

private val TileShapeLarge = RoundedCornerShape(20.dp)
private val TileShapeMedium = RoundedCornerShape(16.dp)
private val TileShapeSmall = RoundedCornerShape(10.dp)
private val TileShapeTiny = RoundedCornerShape(7.dp)
private val AlbumCardShape = RoundedCornerShape(22.dp)
private val AlbumCoverShape = RoundedCornerShape(18.dp)
private val GridResizeSpring = spring<IntOffset>(
    stiffness = Spring.StiffnessMediumLow,
    dampingRatio = Spring.DampingRatioNoBouncy
)

private fun tileShapeForColumns(columns: Int): RoundedCornerShape = when {
    columns <= 2 -> TileShapeLarge
    columns <= 4 -> TileShapeMedium
    columns <= 6 -> TileShapeSmall
    else -> TileShapeTiny
}

private sealed interface GalleryEntry {
    data class Month(val ym: YearMonth, val entryIndex: Int, val count: Int) : GalleryEntry
    data class Header(val ym: YearMonth, val label: String) : GalleryEntry
    data class Photo(val item: PhotoItem, val flatIndex: Int) : GalleryEntry
}

@Composable
fun GalleryHomeScreen(
    photos: List<PhotoItem>,
    albums: List<AlbumSummary>,
    showAlbumStrip: Boolean,
    sortMode: SortMode,
    onSortModeChange: (SortMode) -> Unit,
    columns: Int,
    onColumnsChange: (Int) -> Unit,
    onTrashSelected: (List<Pair<PhotoItem, Rect?>>) -> Unit,
    onTransfer: (List<PhotoItem>, Boolean) -> Unit,
    onLockSelected: (List<PhotoItem>) -> Unit,
    onCreateTempAlbum: (List<PhotoItem>, TempLifetime) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onPhotoClick: (Int, Rect?) -> Unit,
    onRegisterBoundsResolver: ((Long) -> Rect?) -> Unit = {},
    onSelectionActiveChange: (Boolean) -> Unit,
    onOcclude: (List<PhotoItem>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Group by the same date the list is sorted by: date taken for "Taken" modes,
    // date added for "Added" modes. Grouping and sorting must never disagree,
    // or the same month header could be emitted twice.
    val entries = remember(photos, sortMode) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val yesterday = today.minusDays(1)
        val dayFormat = DateTimeFormatter.ofPattern("MMM d, yyyy")
        val ymCache = HashMap<LocalDate, YearMonth>(128)
        val labelCache = HashMap<LocalDate, String>(128)
        fun groupDate(p: PhotoItem): LocalDate =
            if (sortMode.byTaken) p.localDate else p.addedDate
        fun cachedYm(d: LocalDate): YearMonth = ymCache.getOrPut(d) { YearMonth.from(d) }
        fun dayLabel(d: LocalDate): String = labelCache.getOrPut(d) {
            when (d) {
                today -> "Today"
                yesterday -> "Yesterday"
                else -> d.format(dayFormat)
            }
        }

        val list = ArrayList<GalleryEntry>(photos.size + 64)
        var lastYm: YearMonth? = null
        var lastLabel: String? = null
        val monthCounts = HashMap<YearMonth, Int>()
        photos.forEach { monthCounts.merge(cachedYm(groupDate(it)), 1, Int::plus) }
        photos.forEachIndexed { index, photo ->
            val date = groupDate(photo)
            val ym = cachedYm(date)
            if (ym != lastYm) {
                list.add(GalleryEntry.Month(ym, list.size, monthCounts[ym] ?: 0))
                lastYm = ym
                lastLabel = null
            }
            val label = dayLabel(date)
            if (label != lastLabel) {
                list.add(GalleryEntry.Header(ym, label))
                lastLabel = label
            }
            list.add(GalleryEntry.Photo(photo, index))
        }
        list
    }

    if (photos.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No photos found",
                style = MaterialTheme.typography.bodyMedium,
                color = PixieeColors.Muted
            )
        }
        return
    }

    val context = LocalContext.current
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val headerOffset = if (showAlbumStrip && albums.isNotEmpty()) 1 else 0
    val months = remember(entries) { entries.filterIsInstance<GalleryEntry.Month>() }

    // After a brief pause, loads thumbnails just past the visible rows in the scroll direction.
    // The visible rows load themselves; asking for them here would fetch each one twice.
    LaunchedEffect(entries, headerOffset) {
        val loader = context.imageLoader
        var prevFirst = -1
        snapshotFlow { gridState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collectLatest { first ->
                delay(80L)
                val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@collectLatest
                val ahead = if (first >= prevFirst) last + 1..last + 18 else first - 18 until first
                prevFirst = first
                for (idx in ahead) {
                    val photo = (entries.getOrNull(idx - headerOffset) as? GalleryEntry.Photo)?.item ?: continue
                    val key = MemoryCache.Key("thumb_${photo.id}")
                    if (loader.memoryCache?.get(key) != null) continue
                    loader.enqueue(
                        ImageRequest.Builder(context)
                            .data(photo.uri)
                            .memoryCacheKey(key)
                            .setParameter("pixiee_thumb", true)
                            .size(256)
                            .crossfade(false)
                            .build()
                    )
                }
            }
    }

    // Multi-select: hold a photo, then glide. Shared by drag detector and taps.
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var showLockMenu by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    val inSelection = selectedIds.isNotEmpty()
    LaunchedEffect(inSelection) {
        if (!inSelection) showLockMenu = false
    }
    DisposableEffect(inSelection) {
        onSelectionActiveChange(inSelection)
        onDispose { onSelectionActiveChange(false) }
    }
    val pixieeHaptics = rememberPixieeHaptics()
    val density = LocalDensity.current

    // Cumulative range-selection + proportional edge auto-scroll state
    var isDragSelecting by remember { mutableStateOf(false) }
    var dragPointerPos by remember { mutableStateOf<Offset?>(null) }
    var dragAnchorIndex by remember { mutableIntStateOf(-1) }
    var dragAddMode by remember { mutableStateOf(true) }
    var dragPreSelection by remember { mutableStateOf(emptySet<Long>()) }

    val latestPhotos by rememberUpdatedState(photos)
    val latestEntries by rememberUpdatedState(entries)

    // Shared with the grid's contentPadding, so touches always map to the photo under the finger
    val gridSidePadding = if (columns >= 6) 8.dp else 14.dp
    val padStartPx = with(density) { gridSidePadding.toPx() }
    val padTopPx = with(density) { 126.dp.toPx() }
    val edgeZonePx = with(density) { 136.dp.toPx() }
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }

    fun itemBoundsFor(photoId: Long): Rect? {
        val info = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == photoId } ?: return null
        val left = gridOrigin.x + padStartPx + info.offset.x
        val top = gridOrigin.y + padTopPx + info.offset.y
        return Rect(left, top, left + info.size.width, top + info.size.height)
    }

    LaunchedEffect(gridState, padStartPx, padTopPx) {
        onRegisterBoundsResolver(::itemBoundsFor)
    }

    fun updateCumulativeSelectionAt(pos: Offset) {
        val anchor = dragAnchorIndex
        val list = latestPhotos
        if (anchor < 0 || list.isEmpty()) return
        val hit = nearestPhotoFlatIndexAt(
            state = gridState,
            headerOffset = headerOffset,
            entries = latestEntries,
            position = pos,
            padStartPx = padStartPx,
            padTopPx = padTopPx
        ) ?: return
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

    // Drop ids that vanished (trashed/restored/filtered) so counts stay honest
    LaunchedEffect(photos) {
        val valid = photos.mapTo(mutableSetOf()) { it.id }
        selectedIds = selectedIds.filterTo(mutableSetOf()) { it in valid }
    }

    // Live ref so the pinch detector always sees the current column count
    val columnsRef = remember { mutableIntStateOf(columns) }
    LaunchedEffect(columns) { columnsRef.intValue = columns }

    val selectedItems = { entries.filterIsInstance<GalleryEntry.Photo>()
        .filter { it.item.id in selectedIds }
        .map { it.item } }

    // Holds the last real count while the sidebar slides away, so it never flashes 0
    val lastCount = remember { mutableIntStateOf(0) }
    LaunchedEffect(selectedIds) { if (inSelection) lastCount.intValue = selectedIds.size }
    val railCount = if (inSelection) selectedIds.size else lastCount.intValue

    // Back clears an active selection before it navigates anywhere
    BackHandler(enabled = inSelection) {
        selectedIds = emptySet()
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { gridOrigin = it.positionInRoot() }
                .pointerInput(Unit) {
                    // Two-finger pinch resizes the grid: exactly ONE step per pinch.
                    // Fingers apart (pinch out) = zoom in = fewer, bigger tiles.
                    // Fingers together (pinch in) = zoom out = more, smaller tiles.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var accum = 1f
                        var stepped = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed == 0) break
                            if (pressed > 1) {
                                event.changes.forEach {
                                    if (it.positionChanged()) it.consume()
                                }
                                if (!stepped) {
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        accum *= zoom
                                        val cols = columnsRef.intValue
                                        val next = when {
                                            // fingers apart -> zoom in -> fewer, bigger tiles
                                            accum > COLUMN_STEP_ZOOM && cols > MIN_COLUMNS -> cols - 1
                                            // fingers together -> zoom out -> more, smaller tiles
                                            accum < 1f / COLUMN_STEP_ZOOM && cols < MAX_COLUMNS -> cols + 1
                                            else -> cols
                                        }
                                        if (next != cols) {
                                            columnsRef.intValue = next
                                            pixieeHaptics.selectConfirm()
                                            onColumnsChange(next)
                                            stepped = true
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .pointerInput(entries, gridSidePadding) {
                    // Hold on a photo, then glide: Google-Photos style cumulative range
                    // selection + proportional edge auto-scroll at top and bottom edges.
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

                        val startEntry = gridEntryAt(
                            gridState, headerOffset, entries, down.position, padStartPx, padTopPx
                        )
                        if (startEntry !is GalleryEntry.Photo) return@awaitEachGesture
                        pixieeHaptics.selectConfirm()
                        dragPreSelection = selectedIds
                        dragAddMode = startEntry.item.id !in selectedIds
                        dragAnchorIndex = startEntry.flatIndex
                        dragPointerPos = down.position
                        isDragSelecting = true
                        updateCumulativeSelectionAt(down.position)

                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { change ->
                                    change.consume()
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
                start = gridSidePadding,
                end = gridSidePadding,
                top = 126.dp,
                bottom = 110.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(
                when {
                    columns >= 6 -> 4.dp
                    columns == 5 -> 6.dp
                    else -> 8.dp
                }
            ),
            verticalArrangement = Arrangement.spacedBy(
                when {
                    columns >= 6 -> 4.dp
                    columns == 5 -> 6.dp
                    else -> 8.dp
                }
            )
        ) {
            if (showAlbumStrip && albums.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "album_strip") {
                    Column(modifier = Modifier.padding(bottom = 10.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(albums.take(12), key = { it.bucketId }) { album ->
                                AlbumStripCard(
                                    album = album,
                                    onClick = { onOpenAlbum(album.bucketId) }
                                )
                            }
                        }
                    }
                }
            }

            itemsIndexed(
                items = entries,
                key = { _, entry ->
                    when (entry) {
                        is GalleryEntry.Month -> "m_${entry.ym}"
                        is GalleryEntry.Header -> "h_${entry.ym}_${entry.label}"
                        is GalleryEntry.Photo -> entry.item.id
                    }
                },
                contentType = { _, entry ->
                    when (entry) {
                        is GalleryEntry.Month -> "month"
                        is GalleryEntry.Header -> "header"
                        is GalleryEntry.Photo -> "photo"
                    }
                },
                span = { _, entry ->
                    when (entry) {
                        is GalleryEntry.Month -> GridItemSpan(maxLineSpan)
                        is GalleryEntry.Header -> GridItemSpan(maxLineSpan)
                        is GalleryEntry.Photo -> GridItemSpan(1)
                    }
                }
            ) { index, entry ->
                when (entry) {
                    is GalleryEntry.Month -> {
                        Column(
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = null,
                                    placementSpec = GridResizeSpring,
                                    fadeOutSpec = null
                                )
                                .padding(top = 16.dp, bottom = 6.dp)
                                .padding(start = 2.dp)
                        ) {
                            Text(
                                text = entry.ym.format(MonthHeaderFormat),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = PixieeColors.White
                            )
                            Text(
                                text = "${entry.count} photos",
                                style = MaterialTheme.typography.labelSmall,
                                color = PixieeColors.Muted,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                        }
                    }
                    is GalleryEntry.Header -> {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = PixieeColors.Muted,
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = null,
                                    placementSpec = GridResizeSpring,
                                    fadeOutSpec = null
                                )
                                .padding(top = 10.dp, bottom = 4.dp)
                                .padding(start = 2.dp)
                        )
                    }
                    is GalleryEntry.Photo -> {
                        PhotoGridTile(
                            photo = entry.item,
                            columns = columns,
                            // Tiles get too small for a second button beyond five columns
                            onExpand = if (columns <= 5) ({ previewIndex = entry.flatIndex }) else null,
                            isSelected = entry.item.id in selectedIds,
                            inSelection = inSelection,
                            modifier = Modifier.animateItem(
                                    fadeInSpec = null,
                                    placementSpec = GridResizeSpring,
                                    fadeOutSpec = null
                                ),
                            onClick = {
                                if (inSelection) {
                                    selectedIds = if (entry.item.id in selectedIds) {
                                        selectedIds - entry.item.id
                                    } else {
                                        selectedIds + entry.item.id
                                    }
                                } else {
                                    onPhotoClick(entry.flatIndex, itemBoundsFor(entry.item.id))
                                }
                            }
                        )
                    }
                }
            }
        }

        // Compact sort cycler pill tucked cleanly under the top bar (month pills now live in the sidebar)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 74.dp, end = 16.dp)
                .shadow(10.dp, RoundedCornerShape(18.dp), clip = false)
                .clip(RoundedCornerShape(18.dp))
                .background(PixieeColors.PillDark)
                .clickable {
                    val next = when (sortMode) {
                        SortMode.DATE_TAKEN_DESC -> SortMode.DATE_TAKEN_ASC
                        SortMode.DATE_TAKEN_ASC -> SortMode.DATE_ADDED_DESC
                        SortMode.DATE_ADDED_DESC -> SortMode.DATE_ADDED_ASC
                        SortMode.DATE_ADDED_ASC -> SortMode.DATE_TAKEN_DESC
                    }
                    onSortModeChange(next)
                }
                .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            Text(
                text = sortMode.label,
                style = MaterialTheme.typography.labelSmall,
                color = PixieeColors.White,
                maxLines = 1
            )
        }

        // Lightweight linear scrollbar (no magnetic snapping, zero recompositions on scroll)
        SmoothScrollbar(
            gridState = gridState,
            totalEntries = entries.size,
            months = months,
            onJumpToEntry = { entryIndex, animated ->
                scope.launch {
                    if (animated) {
                        gridState.animateScrollToItem(entryIndex + headerOffset)
                    } else {
                        gridState.scrollToItem(entryIndex + headerOffset)
                    }
                }
            },
            modifier = Modifier.align(Alignment.CenterEnd)
        )

        if (inSelection && showLockMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .pointerInput(Unit) { detectTapGestures { showLockMenu = false } }
            )
        }

        AnimatedVisibility(
            visible = inSelection && showLockMenu,
            enter = scaleIn(tween(140), 0.94f, TransformOrigin(0f, 0.5f)) + fadeIn(tween(110)),
            exit = fadeOut(tween(90)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 72.dp, end = 8.dp)
        ) {
            LockPanel(
                count = railCount,
                onLockWithoutLimit = {
                    val targets = selectedItems()
                    selectedIds = emptySet()
                    if (targets.isNotEmpty()) onLockSelected(targets)
                },
                onStart = { lifetime ->
                    val targets = selectedItems()
                    selectedIds = emptySet()
                    if (targets.isNotEmpty()) onCreateTempAlbum(targets, lifetime)
                }
            )
        }

        AnimatedVisibility(
            visible = inSelection,
            enter = slideInHorizontally(tween(160)) { -it } + fadeIn(tween(110)),
            exit = slideOutHorizontally(tween(120)) { -it } + fadeOut(tween(100)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 8.dp)
        ) {
            SelectionRail(
                count = railCount,
                allSelected = selectedIds.size >= photos.size,
                lockMenuOpen = showLockMenu,
                onTransfer = { copy ->
                    val targets = selectedItems()
                    showLockMenu = false
                    selectedIds = emptySet()
                    if (targets.isNotEmpty()) onTransfer(targets, copy)
                },
                onClear = { selectedIds = emptySet() },
                onToggleAll = {
                    selectedIds = if (selectedIds.size >= photos.size) {
                        emptySet()
                    } else {
                        photos.mapTo(mutableSetOf()) { it.id }
                    }
                },
                onShare = {
                    showLockMenu = false
                    sharePhotos(context, selectedItems())
                },
                onLock = {
                    pixieeHaptics.selectConfirm()
                    showLockMenu = !showLockMenu
                },
                onOcclude = {
                    showLockMenu = false
                    val targets = selectedItems()
                    selectedIds = emptySet()
                    if (targets.isNotEmpty()) onOcclude(targets)
                },
                onTrash = {
                    val targets = selectedItems()
                    val withBounds = targets.map { it to itemBoundsFor(it.id) }
                    selectedIds = emptySet()
                    if (withBounds.isNotEmpty()) onTrashSelected(withBounds)
                }
            )
        }
    }

    previewIndex?.let { start ->
        SelectionPreview(
            count = photos.size,
            startIndex = start,
            photoAt = { photos.getOrNull(it)?.let { p -> PreviewPhoto(p.id, p.uri, p.displayName) } },
            selectedIds = selectedIds,
            onToggle = { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id },
            onClose = { lastSeen ->
                previewIndex = null
                val target = entries.indexOfFirst { it is GalleryEntry.Photo && it.flatIndex == lastSeen } + headerOffset
                val onScreen = gridState.layoutInfo.visibleItemsInfo.any { it.index == target }
                if (lastSeen != start && target >= headerOffset && !onScreen) {
                    scope.launch { gridState.scrollToItem(target) }
                }
            }
        )
    }
}

private fun nearestPhotoFlatIndexAt(
    state: LazyGridState,
    headerOffset: Int,
    entries: List<GalleryEntry>,
    position: Offset,
    padStartPx: Float,
    padTopPx: Float
): Int? {
    val exact = gridEntryAt(state, headerOffset, entries, position, padStartPx, padTopPx)
    if (exact is GalleryEntry.Photo) return exact.flatIndex

    // Fall back to the nearest visible photo (handles gaps, headers, or finger past top/bottom edge)
    val x = position.x - padStartPx
    val y = position.y - padTopPx
    var bestFlat: Int? = null
    var bestDist = Float.MAX_VALUE
    for (info in state.layoutInfo.visibleItemsInfo) {
        val entry = entries.getOrNull(info.index - headerOffset)
        if (entry is GalleryEntry.Photo) {
            val cx = info.offset.x + info.size.width / 2f
            val cy = info.offset.y + info.size.height / 2f
            val dx = x - cx
            val dy = y - cy
            val dist = dy * dy * 2f + dx * dx
            if (dist < bestDist) {
                bestDist = dist
                bestFlat = entry.flatIndex
            }
        }
    }
    return bestFlat
}

/** Which grid entry sits under [position], or null over gaps, headers or the album strip.
 *  Touch positions are in node space (content padding included) while item offsets are
 *  content-relative (padding excluded) — so the padding must be subtracted first. */
private fun gridEntryAt(
    state: LazyGridState,
    headerOffset: Int,
    entries: List<GalleryEntry>,
    position: Offset,
    padStartPx: Float,
    padTopPx: Float
): GalleryEntry? {
    val x = position.x - padStartPx
    val y = position.y - padTopPx
    val info = state.layoutInfo.visibleItemsInfo.firstOrNull {
        x >= it.offset.x && x < it.offset.x + it.size.width &&
                y >= it.offset.y && y < it.offset.y + it.size.height
    } ?: return null
    return entries.getOrNull(info.index - headerOffset)
}

private fun sharePhotos(context: android.content.Context, items: List<PhotoItem>) {
    if (items.isEmpty()) return
    val uris = items.map { it.uri }
    val hasImages = items.any { !it.isVideo }
    val hasVideos = items.any { it.isVideo }
    val mimeType = when {
        hasImages && hasVideos -> "*/*"
        hasVideos -> "video/*"
        else -> "image/*"
    }
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = mimeType
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        val clip = ClipData.newUri(context.contentResolver, "media", uris.first())
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        clipData = clip
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

@Composable
private fun AlbumStripCard(
    album: AlbumSummary,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val coverRequest = remember(album.bucketId, album.coverUri) {
        ImageRequest.Builder(context)
            .data(album.coverUri)
            .setParameter("pixiee_thumb", true)
            .size(256)
            .crossfade(false)
            .build()
    }
    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(AlbumCardShape)
            .background(PixieeColors.Surface)
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        key(PhotoRotations.version(album.coverUri)) {
            AsyncImage(
                model = coverRequest,
                contentDescription = album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(AlbumCoverShape)
                    .background(PixieeColors.SurfaceElevated)
            )
        }
        Text(
            text = album.name,
            style = MaterialTheme.typography.labelMedium,
            color = PixieeColors.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
        ) {
            Text(
                text = "${album.count}",
                style = MaterialTheme.typography.labelSmall,
                color = PixieeColors.Muted
            )
            Spacer(Modifier.width(4.dp))
            if (album.hasInternal) {
                Icon(
                    imageVector = PixieeIcons.Device,
                    contentDescription = "Device storage",
                    tint = PixieeColors.Muted,
                    modifier = Modifier.size(10.dp)
                )
            }
            if (album.hasSdCard) {
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = PixieeIcons.SdCard,
                    contentDescription = "SD card",
                    tint = PixieeColors.Muted,
                    modifier = Modifier.size(10.dp)
                )
            }
        }
    }
}

@Composable
fun PhotoGridTile(
    photo: PhotoItem,
    isSelected: Boolean = false,
    inSelection: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 3,
    onExpand: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val shape = tileShapeForColumns(columns)
    val thumbSize = when {
        columns == 1 -> 1080
        columns == 2 -> 512
        else -> 256
    }
    val useSystemThumb = columns >= 3
    val request = remember(photo.id, thumbSize, useSystemThumb) {
        ImageRequest.Builder(context)
            .data(photo.uri)
            .apply {
                if (useSystemThumb) {
                    memoryCacheKey("thumb_${photo.id}")
                    setParameter("pixiee_thumb", true)
                } else {
                    memoryCacheKey("grid_${thumbSize}_${photo.id}")
                    placeholderMemoryCacheKey("thumb_${photo.id}")
                }
            }
            .size(thumbSize)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(shape)
            .background(PixieeColors.Surface)
            .clickable(onClick = onClick)
    ) {
        key(PhotoRotations.version(photo.uri)) {
            var bitmap by remember(request) { mutableStateOf<Bitmap?>(null) }
            AsyncImage(
                model = request,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                onSuccess = { bitmap = (it.result.drawable as? BitmapDrawable)?.bitmap },
                modifier = Modifier
                    .matchParentSize()
                    .then(if (isSelected) Modifier.alpha(0.4f) else Modifier)
                    .photoRipple(photo.id) { bitmap }
            )
        }

        if (photo.isVideo && columns <= 5) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(if (columns >= 4) 5.dp else 7.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(PixieeColors.PillDark)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = PixieeIcons.Play,
                    contentDescription = "Video",
                    tint = PixieeColors.PureWhite,
                    modifier = Modifier.size(10.dp)
                )
                if (photo.durationMs > 0L) {
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = formatVideoDuration(photo.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = PixieeColors.PureWhite
                    )
                }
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

        if (inSelection && onExpand != null) {
            ExpandButton(photo.displayName, columns, onExpand, Modifier.align(Alignment.BottomEnd))
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(2.dp, PixieeColors.PureWhite, shape)
            )
        }
    }
}

/**
 * Basic, linear, non-magnetic scrollbar along the right edge with crisp haptic feedback.
 * Idle thumb position is read strictly inside `graphicsLayer` so normal grid scrolling
 * triggers zero recompositions.
 */
@Composable
private fun SmoothScrollbar(
    gridState: LazyGridState,
    totalEntries: Int,
    months: List<GalleryEntry.Month>,
    onJumpToEntry: (entryIndex: Int, animated: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    if (totalEntries < 24) return

    val pixieeHaptics = rememberPixieeHaptics()
    val density = LocalDensity.current
    val thumbIdleHeightPx = with(density) { 48.dp.toPx() }
    val thumbDragHeightPx = with(density) { 64.dp.toPx() }
    val bubbleOffsetXPx = with(density) { 40.dp.toPx() }
    val bubbleHalfHeightPx = with(density) { 20.dp.toPx() }

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragMonth by remember { mutableStateOf<GalleryEntry.Month?>(null) }
    var lastHapticMonth by remember { mutableStateOf<YearMonth?>(null) }
    var lastScrubBucket by remember { mutableIntStateOf(-1) }
    var pendingJump by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var trackHeightPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(pendingJump) {
        val jump = pendingJump ?: return@LaunchedEffect
        onJumpToEntry(jump.first, jump.second)
    }

    fun applyLinearFraction(f: Float, animated: Boolean) {
        val clamped = f.coerceIn(0f, 1f)
        dragFraction = clamped
        val maxIdx = (totalEntries - 1).coerceAtLeast(1)
        val target = (clamped * maxIdx).roundToInt().coerceIn(0, maxIdx)
        val month = months.lastOrNull { it.entryIndex <= target } ?: months.firstOrNull()
        dragMonth = month

        if (month != null && lastHapticMonth != month.ym) {
            lastHapticMonth = month.ym
            pixieeHaptics.monthTick()
        } else {
            val bucket = (clamped * 32f).toInt()
            if (bucket != lastScrubBucket) {
                lastScrubBucket = bucket
                pixieeHaptics.scrubTick()
            }
        }
        pendingJump = target to animated
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(34.dp)
            .padding(top = 128.dp, bottom = 104.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(30.dp)
                .onSizeChanged { trackHeightPx = it.height.toFloat() }
                .pointerInput(totalEntries, months) {
                    detectTapGestures { pos ->
                        val h = size.height.coerceAtLeast(1)
                        lastHapticMonth = null
                        lastScrubBucket = -1
                        pixieeHaptics.selectConfirm()
                        applyLinearFraction(pos.y / h, animated = true)
                    }
                }
                .pointerInput(totalEntries, months) {
                    detectVerticalDragGestures(
                        onDragStart = { pos ->
                            val h = size.height.coerceAtLeast(1)
                            dragging = true
                            lastHapticMonth = null
                            lastScrubBucket = -1
                            pixieeHaptics.selectConfirm()
                            applyLinearFraction(pos.y / h, animated = false)
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val h = size.height.coerceAtLeast(1)
                            applyLinearFraction(change.position.y / h, animated = false)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false }
                    )
                }
        ) {
            // Subtle track line
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .width(if (dragging) 5.dp else 3.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (dragging) PixieeColors.Subtle else PixieeColors.Subtle.copy(alpha = 0.45f))
            )

            // Thumb positioned purely in draw phase via graphicsLayer (zero recompositions on scroll)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 5.dp)
                    .graphicsLayer {
                        val h = trackHeightPx
                        val thumbPx = if (dragging) thumbDragHeightPx else thumbIdleHeightPx
                        val travel = (h - thumbPx).coerceAtLeast(0f)
                        val fraction = if (dragging) {
                            dragFraction
                        } else {
                            val info = gridState.layoutInfo
                            val total = info.totalItemsCount
                            val visible = info.visibleItemsInfo.size
                            val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
                            if (total <= visible || visible == 0) {
                                0f
                            } else {
                                (first.toFloat() / (total - visible).coerceAtLeast(1)).coerceIn(0f, 1f)
                            }
                        }
                        translationY = fraction * travel
                    }
                    .width(if (dragging) 7.dp else 5.dp)
                    .height(if (dragging) 64.dp else 48.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (dragging) PixieeColors.PureWhite else PixieeColors.Muted.copy(alpha = 0.85f))
            )

            // Minimal month label pill shown only while actively scrubbing
            AnimatedVisibility(
                visible = dragging && dragMonth != null,
                enter = fadeIn(tween(90)),
                exit = fadeOut(tween(150)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer {
                        val travel = (trackHeightPx - thumbDragHeightPx).coerceAtLeast(0f)
                        translationX = -bubbleOffsetXPx
                        translationY = dragFraction * travel + thumbDragHeightPx / 2f - bubbleHalfHeightPx
                    }
            ) {
                val m = dragMonth
                if (m != null) {
                    Surface(
                        modifier = Modifier.shadow(12.dp, RoundedCornerShape(16.dp), clip = false),
                        shape = RoundedCornerShape(16.dp),
                        color = PixieeColors.SurfaceElevated
                    ) {
                        Text(
                            text = m.ym.format(MonthHeaderFormat),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = PixieeColors.White,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
