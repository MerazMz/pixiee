package me.meraz.pixiee.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import me.meraz.pixiee.data.AlbumSummary
import me.meraz.pixiee.data.PhotoItem
import me.meraz.pixiee.ui.TempViewAlbum
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.rememberPixieeHaptics
import me.meraz.pixiee.ui.theme.PixieeColors
import kotlin.math.roundToInt

private const val ALBUM_STEP_ZOOM = 1.22f
private const val MIN_ALBUM_COLUMNS = 1
private const val MAX_ALBUM_COLUMNS = 7

private val ArcHairline = Color(0x16FFFFFF)
private val ArcPopoverSurface = Color(0xEB18181C)
private val ArcToolbarSurface = Color(0xFF141418)
private val ArcScrim = Brush.verticalGradient(
    0.0f to Color.Transparent,
    0.60f to Color.Transparent,
    1.0f to Color(0xB8000000)
)

private val CoverLarge = RoundedCornerShape(20.dp)
private val CoverMedium = RoundedCornerShape(16.dp)
private val CoverSmall = RoundedCornerShape(11.dp)
private val CoverTiny = RoundedCornerShape(7.dp)
private val PopoverShape = RoundedCornerShape(16.dp)
private val CoverPickerTileShape = RoundedCornerShape(14.dp)
private val PillShape = RoundedCornerShape(999.dp)

private val AlbumResizeSpring = spring<IntOffset>(
    stiffness = Spring.StiffnessMediumLow,
    dampingRatio = Spring.DampingRatioNoBouncy
)

private fun coverShapeFor(columns: Int): RoundedCornerShape = when {
    columns <= 2 -> CoverLarge
    columns == 3 -> CoverMedium
    columns <= 5 -> CoverSmall
    else -> CoverTiny
}

private sealed interface AlbumEntry {
    data class SectionRow(
        val title: String,
        val showViewAll: Boolean = false
    ) : AlbumEntry

    data class TempTile(val temp: TempViewAlbum) : AlbumEntry
    data class Tile(val album: AlbumSummary) : AlbumEntry
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumsScreen(
    albums: List<AlbumSummary>,
    tempAlbums: List<TempViewAlbum>,
    nowMs: Long,
    searchQuery: String,
    columns: Int,
    showingAll: Boolean,
    onShowingAllChange: (Boolean) -> Unit,
    onColumnsChange: (Int) -> Unit,
    onReorder: (List<Long>) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenTempAlbum: (String) -> Unit,
    onRemoveTempAlbum: (String) -> Unit,
    resolveTempCover: (TempViewAlbum) -> Uri?,
    onSetAlbumCover: (Long, Uri) -> Unit,
    onResetAlbumCover: (Long) -> Unit,
    onToggleAlbumHidden: (Long) -> Unit,
    onToggleAlbumEssential: (Long) -> Unit,
    onModalVisibleChange: (Boolean) -> Unit,
    getAlbumPhotos: (Long) -> List<PhotoItem>,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState()
) {
    val pixieeHaptics = rememberPixieeHaptics()
    val density = LocalDensity.current

    val tileBounds = remember { mutableStateMapOf<Long, Rect>() }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var actionTarget by remember { mutableStateOf<AlbumSummary?>(null) }
    var actionAnchor by remember { mutableStateOf<Rect?>(null) }
    var actionTouchPoint by remember { mutableStateOf<Offset?>(null) }
    var coverPickerTarget by remember { mutableStateOf<AlbumSummary?>(null) }
    var coverPickerPhotos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }

    val modalOpen = actionTarget != null || coverPickerTarget != null
    LaunchedEffect(modalOpen) {
        onModalVisibleChange(modalOpen)
    }

    val essentials = remember(albums) { albums.filter { it.isEssential } }
    val activePool = remember(albums, essentials, showingAll, searchQuery) {
        val base = when {
            searchQuery.isNotBlank() -> albums
            showingAll -> albums
            else -> essentials
        }
        if (searchQuery.isBlank()) base else base.filter {
            it.name.contains(searchQuery, ignoreCase = true)
        }
    }

    var preview by remember(activePool) { mutableStateOf<List<AlbumSummary>?>(null) }
    val ordered = preview ?: activePool
    var held by remember { mutableStateOf<AlbumSummary?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var grab by remember { mutableStateOf(Offset.Zero) }
    var tileWidth by remember { mutableIntStateOf(0) }

    fun move(list: List<AlbumSummary>, from: Int, to: Int) =
        list.toMutableList().apply { add(to, removeAt(from)) }

    val entries = remember(ordered, tempAlbums, albums.size, showingAll, searchQuery) {
        val list = ArrayList<AlbumEntry>(activePool.size + tempAlbums.size + 4)
        if (searchQuery.isBlank() && !showingAll && tempAlbums.isNotEmpty()) {
            list.add(AlbumEntry.SectionRow("Temporary views"))
            tempAlbums.forEach { list.add(AlbumEntry.TempTile(it)) }
        }
        when {
            searchQuery.isNotBlank() -> {
                list.add(
                    AlbumEntry.SectionRow(
                        if (activePool.isEmpty()) "No matching albums" else "${activePool.size} matching"
                    )
                )
            }

            showingAll -> {
                list.add(AlbumEntry.SectionRow("All albums"))
            }

            else -> {
                list.add(
                    AlbumEntry.SectionRow(
                        title = "Essential albums",
                        showViewAll = albums.isNotEmpty()
                    )
                )
            }
        }
        ordered.forEach { list.add(AlbumEntry.Tile(it)) }
        list
    }

    BackHandler(enabled = coverPickerTarget != null) {
        coverPickerTarget = null
        coverPickerPhotos = emptyList()
    }
    BackHandler(enabled = coverPickerTarget == null && actionTarget != null) {
        actionTarget = null
        actionAnchor = null
        actionTouchPoint = null
    }
    BackHandler(enabled = coverPickerTarget == null && actionTarget == null && showingAll) {
        onShowingAllChange(false)
    }

    val columnsRef = remember { mutableIntStateOf(columns) }
    LaunchedEffect(columns) { columnsRef.intValue = columns }

    val gap = when {
        columns >= 6 -> 6.dp
        columns == 5 -> 8.dp
        columns == 4 -> 10.dp
        else -> 12.dp
    }
    val verticalGap = when {
        columns >= 6 -> 6.dp
        columns >= 4 -> 14.dp
        else -> 16.dp
    }
    val sidePadding = if (columns >= 6) 10.dp else 16.dp
    val inset = with(density) { sidePadding.roundToPx() }
    val firstAlbum = entries.size - activePool.size

    fun tileAt(point: Offset) = gridState.layoutInfo.run {
        visibleItemsInfo.firstOrNull {
            it.index >= firstAlbum &&
                point.x - inset - it.offset.x in 0f..it.size.width.toFloat() &&
                point.y - beforeContentPadding - it.offset.y in 0f..it.size.height.toFloat()
        }
    }

    fun updateTarget() {
        val list = preview ?: return
        val from = list.indexOf(held)
        val to = (tileAt(finger)?.index ?: return) - firstAlbum
        if (from >= 0 && to in list.indices && from != to) preview = move(list, from, to)
    }

    // Keep the dragged copy under the finger even when its original row scrolls away.
    LaunchedEffect(preview != null) {
        if (preview == null) return@LaunchedEffect
        val edge = with(density) { 108.dp.toPx() }
        var previous = withFrameNanos { it }
        while (preview != null) {
            val now = withFrameNanos { it }
            val seconds = (now - previous).coerceAtMost(40_000_000L) / 1e9f
            previous = now
            val y = finger.y
            val speed = (y - edge).coerceAtMost(0f) + (y + edge - containerSize.height).coerceAtLeast(0f)
            if (speed != 0f && gridState.scrollBy(speed * 7f * seconds) != 0f) updateTarget()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PixieeColors.Black)
            .onSizeChanged { containerSize = it }
            .pointerInput(activePool, columns, firstAlbum, modalOpen) {
                if (modalOpen) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tile = tileAt(down.position) ?: return@awaitEachGesture
                    val album = activePool.getOrNull(tile.index - firstAlbum) ?: return@awaitEachGesture
                    if (awaitLongPressOrCancellation(down.id) == null) return@awaitEachGesture
                    pixieeHaptics.selectConfirm()
                    held = album
                    tileWidth = tile.size.width
                    grab = down.position - Offset(
                        (inset + tile.offset.x).toFloat(),
                        (gridState.layoutInfo.beforeContentPadding + tile.offset.y).toFloat()
                    )
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.singleOrNull() ?: break
                            change.consume()
                            if (!change.pressed) {
                                val result = preview
                                if (result == null) {
                                    actionAnchor = tileBounds[album.bucketId]
                                    actionTouchPoint = down.position
                                    actionTarget = album
                                } else if (result != activePool) {
                                    onReorder(result.map { it.bucketId })
                                }
                                break
                            }
                            finger = change.position
                            if (preview == null && (finger - down.position).getDistance() > viewConfiguration.touchSlop) {
                                preview = activePool
                            }
                            updateTarget()
                        }
                    } finally {
                        held = null
                        preview = null
                    }
                }
            }
    ) {
        if (albums.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No albums found",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PixieeColors.Muted
                )
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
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
                                                accum > ALBUM_STEP_ZOOM && cols > MIN_ALBUM_COLUMNS -> cols - 1
                                                accum < 1f / ALBUM_STEP_ZOOM && cols < MAX_ALBUM_COLUMNS -> cols + 1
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
                    },
                contentPadding = PaddingValues(
                    start = sidePadding,
                    end = sidePadding,
                    top = 98.dp,
                    bottom = 112.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(verticalGap)
            ) {
                itemsIndexed(
                    items = entries,
                    key = { _, entry ->
                        when (entry) {
                            is AlbumEntry.SectionRow -> "sec_${entry.title}"
                            is AlbumEntry.TempTile -> "tmp_${entry.temp.id}"
                            is AlbumEntry.Tile -> "album_${entry.album.bucketId}"
                        }
                    },
                    contentType = { _, entry ->
                        when (entry) {
                            is AlbumEntry.SectionRow -> "section"
                            is AlbumEntry.TempTile -> "temp_tile"
                            is AlbumEntry.Tile -> "tile"
                        }
                    },
                    span = { _, entry ->
                        when (entry) {
                            is AlbumEntry.Tile, is AlbumEntry.TempTile -> GridItemSpan(1)
                            else -> GridItemSpan(maxLineSpan)
                        }
                    }
                ) { index, entry ->
                    when (entry) {
                        is AlbumEntry.SectionRow -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = PixieeColors.White,
                                    modifier = Modifier.weight(1f)
                                )
                                if (entry.showViewAll) {
                                    Text(
                                        text = "View all",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = PixieeColors.Muted,
                                        modifier = Modifier.clickable {
                                            pixieeHaptics.selectConfirm()
                                            onShowingAllChange(true)
                                        }
                                    )
                                }
                            }
                        }

                        is AlbumEntry.TempTile -> {
                            TempAlbumCard(
                                temp = entry.temp,
                                nowMs = nowMs,
                                columns = columns,
                                coverUri = resolveTempCover(entry.temp),
                                onClick = {
                                    pixieeHaptics.selectConfirm()
                                    onOpenTempAlbum(entry.temp.id)
                                },
                                onLongClick = {
                                    pixieeHaptics.selectConfirm()
                                    onRemoveTempAlbum(entry.temp.id)
                                }
                            )
                        }

                        is AlbumEntry.Tile -> {
                            val position = index - firstAlbum
                            fun showMenu() {
                                actionAnchor = tileBounds[entry.album.bucketId]
                                actionTouchPoint = actionAnchor?.center
                                actionTarget = entry.album
                            }
                            ArcAlbumCard(
                                album = entry.album,
                                columns = columns,
                                gridState = gridState,
                                lazyIndex = index,
                                modifier = Modifier
                                    .graphicsLayer { alpha = if (preview != null && held == entry.album) 0f else 1f }
                                    .semantics {
                                        onLongClick("Album options") { showMenu(); true }
                                        customActions = listOf(-1, 1).mapNotNull { step ->
                                            val to = position + step
                                            if (to !in ordered.indices) return@mapNotNull null
                                            CustomAccessibilityAction(if (step < 0) "Move earlier" else "Move later") {
                                                onReorder(move(ordered, position, to).map { it.bucketId })
                                                true
                                            }
                                        }
                                    }
                                    .animateItem(
                                        fadeInSpec = null,
                                        placementSpec = AlbumResizeSpring,
                                        fadeOutSpec = null
                                    )
                                    .onGloballyPositioned { coords ->
                                        tileBounds[entry.album.bucketId] = coords.boundsInRoot()
                                    },
                                onClick = { onOpenAlbum(entry.album.bucketId) }
                            )
                        }
                    }
                }
            }
        }

        val dragging = held
        if (dragging != null && preview != null) {
            ArcAlbumCard(
                album = dragging, columns = columns, gridState = gridState, lazyIndex = -1,
                onClick = {},
                modifier = Modifier
                    .offset { IntOffset((finger.x - grab.x).roundToInt(), (finger.y - grab.y).roundToInt()) }
                    .width(with(density) { tileWidth.toDp() })
                    .graphicsLayer { scaleX = 1.05f; scaleY = 1.05f; alpha = 0.94f }
            )
        }

        // Subtle scrim behind anchored floating popover
        AnimatedVisibility(
            visible = actionTarget != null,
            enter = fadeIn(tween(110)),
            exit = fadeOut(tween(110))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x45000000))
                    .clickable {
                        actionTarget = null
                        actionAnchor = null
                        actionTouchPoint = null
                    }
            )
        }

        // Compact floating menu positioned directly beside the user's finger
        val target = actionTarget
        val popSideFromRight = (actionTouchPoint?.x ?: actionAnchor?.center?.x ?: (containerSize.width / 2f)) >
                (containerSize.width / 2f)
        AnimatedVisibility(
            visible = target != null,
            enter = scaleIn(
                initialScale = 0.88f,
                transformOrigin = TransformOrigin(if (popSideFromRight) 1f else 0f, 0.5f),
                animationSpec = tween(140)
            ) + fadeIn(tween(110)),
            exit = scaleOut(
                targetScale = 0.90f,
                transformOrigin = TransformOrigin(if (popSideFromRight) 1f else 0f, 0.5f),
                animationSpec = tween(110)
            ) + fadeOut(tween(90))
        ) {
            if (target != null) {
                val popWidthPx = with(density) { 196.dp.roundToPx() }
                val estHeightPx = with(density) {
                    (if (target.hasCustomCover) 186.dp else 150.dp).roundToPx()
                }
                val edgeMarginPx = with(density) { 12.dp.roundToPx() }
                val sideGapPx = with(density) { 16.dp.roundToPx() }
                val topSafePx = with(density) { 88.dp.roundToPx() }
                val bottomSafePx = with(density) { 28.dp.roundToPx() }

                val touch = actionTouchPoint ?: actionAnchor?.center
                val maxX = (containerSize.width - popWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val maxY = (containerSize.height - estHeightPx - bottomSafePx).coerceAtLeast(topSafePx)

                val posX = if (touch != null) {
                    if (touch.x > containerSize.width / 2f) {
                        (touch.x.roundToInt() - popWidthPx - sideGapPx).coerceIn(edgeMarginPx, maxX)
                    } else {
                        (touch.x.roundToInt() + sideGapPx).coerceIn(edgeMarginPx, maxX)
                    }
                } else {
                    ((containerSize.width - popWidthPx) / 2).coerceAtLeast(edgeMarginPx)
                }
                val posY = if (touch != null) {
                    (touch.y.roundToInt() - estHeightPx / 2).coerceIn(topSafePx, maxY)
                } else {
                    ((containerSize.height - estHeightPx) / 2).coerceIn(topSafePx, maxY)
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    FloatingAlbumPopover(
                        album = target,
                        onChangeCover = {
                            actionTarget = null
                            actionAnchor = null
                            actionTouchPoint = null
                            coverPickerPhotos = getAlbumPhotos(target.bucketId)
                            coverPickerTarget = target
                        },
                        onResetCover = {
                            onResetAlbumCover(target.bucketId)
                            pixieeHaptics.selectConfirm()
                            actionTarget = null
                            actionAnchor = null
                            actionTouchPoint = null
                        },
                        onToggleEssential = {
                            onToggleAlbumEssential(target.bucketId)
                            pixieeHaptics.selectConfirm()
                            actionTarget = null
                            actionAnchor = null
                            actionTouchPoint = null
                        },
                        onToggleHide = {
                            onToggleAlbumHidden(target.bucketId)
                            pixieeHaptics.selectConfirm()
                            actionTarget = null
                            actionAnchor = null
                            actionTouchPoint = null
                        },
                        modifier = Modifier.offset { IntOffset(posX, posY) }
                    )
                }
            }
        }

        // Full-screen Cover Picker
        AnimatedVisibility(
            visible = coverPickerTarget != null,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(tween(180)),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(tween(150))
        ) {
            val target = coverPickerTarget
            if (target != null) {
                CoverPickerOverlay(
                    album = target,
                    photos = coverPickerPhotos,
                    onPick = { photo ->
                        pixieeHaptics.selectConfirm()
                        onSetAlbumCover(target.bucketId, photo.uri)
                        coverPickerTarget = null
                        coverPickerPhotos = emptyList()
                    },
                    onReset = {
                        pixieeHaptics.selectConfirm()
                        onResetAlbumCover(target.bucketId)
                        coverPickerTarget = null
                        coverPickerPhotos = emptyList()
                    },
                    onDismiss = {
                        coverPickerTarget = null
                        coverPickerPhotos = emptyList()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArcAlbumCard(
    album: AlbumSummary,
    columns: Int,
    gridState: LazyGridState,
    lazyIndex: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shape = coverShapeFor(columns)
    val thumbSize = when {
        columns == 1 -> 960
        columns == 2 -> 512
        else -> 320
    }
    val useSystemThumb = columns >= 3
    val request = remember(album.bucketId, album.coverUri, thumbSize, useSystemThumb) {
        ImageRequest.Builder(context)
            .data(album.coverUri)
            .apply {
                if (useSystemThumb) setParameter("pixiee_thumb", true)
            }
            .size(thumbSize)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (columns == 1) 1.35f else 1f)
                .clip(shape)
                .background(PixieeColors.Surface)
        ) {
            AsyncImage(
                model = request,
                contentDescription = album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        var eased = 1f
                        val layoutInfo = gridState.layoutInfo
                        val visible = layoutInfo.visibleItemsInfo
                        if (visible.isNotEmpty()) {
                            val rel = lazyIndex - visible[0].index
                            val info = visible.getOrNull(rel)?.takeIf { it.index == lazyIndex }
                            if (info != null) {
                                val bottomEdge = layoutInfo.viewportEndOffset.toFloat()
                                if (bottomEdge > 0f) {
                                    val span = bottomEdge * 0.18f
                                    val p = ((bottomEdge - info.offset.y.toFloat()) / span).coerceIn(0f, 1f)
                                    val inv = 1f - p
                                    eased = 1f - inv * inv
                                }
                            }
                        }
                        alpha = 0.50f + 0.50f * eased
                        val s = 0.94f + 0.06f * eased
                        scaleX = s
                        scaleY = s
                        translationY = (1f - eased) * 12f
                    }
            )

            if (columns <= 3) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ArcScrim)
                )
                // Clean storage icons with no outline or box padding
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (album.hasInternal) {
                        Icon(
                            imageVector = PixieeIcons.Device,
                            contentDescription = "Device storage",
                            tint = PixieeColors.PureWhite,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    if (album.hasSdCard) {
                        Icon(
                            imageVector = PixieeIcons.SdCard,
                            contentDescription = "SD card",
                            tint = PixieeColors.PureWhite,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                // Clean count text with no outline or box padding
                Text(
                    text = "${album.count}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    color = PixieeColors.PureWhite,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 6.dp)
                )
            }

            if (album.isHidden && columns <= 5) {
                Icon(
                    imageVector = PixieeIcons.EyeOff,
                    contentDescription = "Hidden from Photos",
                    tint = PixieeColors.PureWhite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(13.dp)
                )
            }
        }

        if (columns <= 5) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (columns <= 3) 6.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = album.name,
                    style = when {
                        columns == 1 -> MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )

                        columns == 2 -> MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                        else -> MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
                    },
                    color = PixieeColors.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (columns in 4..5) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${album.count}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PixieeColors.Muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Tight, minimal floating menu anchored directly near the long-pressed album.
 */
@Composable
private fun FloatingAlbumPopover(
    album: AlbumSummary,
    onChangeCover: () -> Unit,
    onResetCover: () -> Unit,
    onToggleEssential: () -> Unit,
    onToggleHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .width(196.dp)
            .border(0.5.dp, ArcHairline, PopoverShape)
            .clickable(enabled = false) { },
        shape = PopoverShape,
        color = ArcPopoverSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            Text(
                text = album.name,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = PixieeColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .height(0.5.dp)
                    .background(ArcHairline)
            )
            PopoverRow(
                icon = PixieeIcons.CoverPhoto,
                label = "Change cover",
                onClick = onChangeCover
            )
            if (album.hasCustomCover) {
                PopoverRow(
                    icon = PixieeIcons.Restore,
                    label = "Reset cover",
                    onClick = onResetCover
                )
            }
            PopoverRow(
                icon = PixieeIcons.Pin,
                label = if (album.isEssential) "Remove essential" else "Add to essential",
                onClick = onToggleEssential
            )
            PopoverRow(
                icon = if (album.isHidden) PixieeIcons.Eye else PixieeIcons.EyeOff,
                label = if (album.isHidden) "Show in Photos" else "Hide from Photos",
                onClick = onToggleHide
            )
        }
    }
}

@Composable
private fun PopoverRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = PixieeColors.White,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = PixieeColors.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CoverPickerOverlay(
    album: AlbumSummary,
    photos: List<PhotoItem>,
    onPick: (PhotoItem) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currentUriStr = album.coverUri.toString()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixieeColors.Black)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .clip(PillShape)
                .background(ArcToolbarSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(PixieeColors.Surface)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PixieeIcons.Close,
                    contentDescription = "Close cover picker",
                    tint = PixieeColors.White,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Choose cover",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PixieeColors.White
                )
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = PixieeColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (album.hasCustomCover) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelMedium,
                    color = PixieeColors.White,
                    modifier = Modifier
                        .clickable(onClick = onReset)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        if (photos.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No photos in this album",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PixieeColors.Muted
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 4.dp,
                    bottom = 32.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(photos, key = { _, p -> p.id }) { _, photo ->
                    val isCurrent = photo.uri.toString() == currentUriStr
                    val req = remember(photo.id) {
                        ImageRequest.Builder(context)
                            .data(photo.uri)
                            .memoryCacheKey("thumb_${photo.id}")
                            .setParameter("pixiee_thumb", true)
                            .size(256)
                            .crossfade(false)
                            .build()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(CoverPickerTileShape)
                            .background(PixieeColors.Surface)
                            .then(
                                if (isCurrent) {
                                    Modifier.border(2.dp, PixieeColors.PureWhite, CoverPickerTileShape)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onPick(photo) }
                    ) {
                        AsyncImage(
                            model = req,
                            contentDescription = photo.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isCurrent) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(PixieeColors.PureWhite),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = PixieeIcons.Check,
                                    contentDescription = "Current cover",
                                    tint = PixieeColors.Black,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TempAlbumCard(
    temp: TempViewAlbum,
    nowMs: Long,
    columns: Int,
    coverUri: Uri?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val shape = coverShapeFor(columns)
    val badgeText = temp.expiresAtMs?.let { exp -> formatCountdown(exp - nowMs) } ?: temp.lifetime.label
    val request = remember(temp.id, coverUri) {
        ImageRequest.Builder(context)
            .data(coverUri)
            .setParameter("pixiee_thumb", true)
            .size(320)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (columns == 1) 1.35f else 1f)
                .clip(shape)
                .background(PixieeColors.Surface)
                .border(0.75.dp, Color(0x33FFFFFF), shape)
        ) {
            if (coverUri != null) {
                AsyncImage(
                    model = request,
                    contentDescription = temp.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ArcScrim)
            )
            Icon(
                imageVector = PixieeIcons.Lock,
                contentDescription = "Locked session",
                tint = PixieeColors.PureWhite,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .size(13.dp)
            )
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = PixieeColors.PureWhite,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, bottom = 6.dp)
            )
            Text(
                text = "${temp.photoIds.size}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = PixieeColors.PureWhite,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 8.dp, bottom = 6.dp)
            )
        }
        if (columns <= 5) {
            Text(
                text = temp.name,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = PixieeColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

internal fun storageLabel(album: AlbumSummary): String = when {
    album.hasSdCard && album.hasInternal -> "Device + SD card"
    album.hasSdCard -> "SD card"
    else -> "Device storage"
}
