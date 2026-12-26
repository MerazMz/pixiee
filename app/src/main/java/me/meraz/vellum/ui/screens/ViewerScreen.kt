package me.meraz.vellum.ui.screens

import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.meraz.vellum.data.PhotoItem
import me.meraz.vellum.ui.UndoBannerState
import me.meraz.vellum.ui.ViewerLock
import me.meraz.vellum.ui.ViewerSession
import me.meraz.vellum.ui.components.FloatingUndoPill
import me.meraz.vellum.ui.components.MetadataSheet
import me.meraz.vellum.ui.components.fileExtension
import me.meraz.vellum.ui.components.formatDateTime
import me.meraz.vellum.ui.components.formatFileSize
import me.meraz.vellum.ui.components.formatMegapixels
import me.meraz.vellum.ui.icons.VellumIcons
import me.meraz.vellum.ui.theme.VellumColors
import kotlin.math.abs

@Composable
fun ViewerScreen(
    session: ViewerSession,
    nowMs: Long,
    undoBanner: UndoBannerState?,
    lastTrashedPhoto: PhotoItem?,
    statusPill: String?,
    onTrash: (PhotoItem) -> Unit,
    onSwipeDownRestore: () -> Unit,
    onReviewPending: () -> Unit,
    onUndo: () -> Unit,
    onMoveToTrash: () -> Unit,
    onLockCurrentPhoto: (PhotoItem) -> Unit,
    onRequestUnlock: () -> Unit,
    onDismiss: () -> Unit
) {
    val lockInfo = session.lock as? ViewerLock.Locked
    val isLocked = lockInfo != null
    val isSingleLocked = lockInfo?.singlePhoto == true

    BackHandler(onBack = {
        // Stealth mode: ignore Back silently so the guest never sees a lock prompt
        if (!isLocked) onDismiss()
    })

    if (session.sessionEnded) {
        // Neutral blank state — zero lock icon, zero "Unlock" button, zero hint to guests.
        // Owner exits via triple-tap on the top edge or long-press anywhere.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0A0A))
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { onRequestUnlock() })
                }
        ) {
            StealthExitHotspot(
                onUnlock = onRequestUnlock,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            Text(
                text = "No photos",
                style = MaterialTheme.typography.bodyMedium,
                color = VellumColors.Muted.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.Center)
            )
            StealthStatusDot(modifier = Modifier.align(Alignment.TopEnd))
        }
        return
    }

    val items = session.items
    val pagerState = rememberPagerState(
        initialPage = session.initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size }
    )

    // Cache of software bitmaps for trashed photos (for instant 0ms swipe-down Genie restore)
    val trashedBitmaps = remember { mutableStateMapOf<Long, android.graphics.Bitmap>() }
    val readyPhotoIds = remember { mutableStateMapOf<Long, Boolean>() }

    var activeRestoreBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var activeRestoreT by remember { mutableFloatStateOf(1f) }
    var isRestoreOverlayVisible by remember { mutableStateOf(false) }
    var pinnedTargetId by remember { mutableStateOf<Long?>(null) }

    val prefetchContext = LocalContext.current
    val dockTopOffsetPx = with(LocalDensity.current) { 42.dp.toPx() }
    val restoreMeshPaint = remember {
        android.graphics.Paint(
            android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG
        )
    }
    val restoreRows = 48
    val restoreVerts = remember { FloatArray((restoreRows + 1) * 2 * 2) }

    // Preload top-of-stack trashed photo into trashedBitmaps immediately if not already cached
    LaunchedEffect(lastTrashedPhoto?.id) {
        val target = lastTrashedPhoto ?: return@LaunchedEffect
        val existing = trashedBitmaps[target.id]
        if (existing == null || existing.isRecycled) {
            val req = ImageRequest.Builder(prefetchContext)
                .data(target.uri)
                .memoryCacheKey(target.uri.toString())
                .size(1920)
                .allowHardware(false)
                .build()
            val result = prefetchContext.imageLoader.execute(req)
            val bmp = (result.drawable as? BitmapDrawable)?.bitmap
            if (bmp != null && !bmp.isRecycled) {
                trashedBitmaps[target.id] = bmp
            }
        }
    }

    LaunchedEffect(session.restoreNonce) {
        if (session.restoreNonce > 0 && items.isNotEmpty()) {
            val target = session.initialIndex.coerceIn(0, items.lastIndex)
            val targetId = items[target].id
            pinnedTargetId = targetId
            pagerState.scrollToPage(target)
        }
    }

    LaunchedEffect(pinnedTargetId, isRestoreOverlayVisible, items) {
        val targetId = pinnedTargetId ?: return@LaunchedEffect
        if (!isRestoreOverlayVisible || activeRestoreBitmap == null) return@LaunchedEffect
        snapshotFlow { readyPhotoIds[targetId] == true }
            .distinctUntilChanged()
            .collect { ready ->
                if (ready) {
                    repeat(2) { withFrameNanos { } }
                    isRestoreOverlayVisible = false
                    activeRestoreBitmap = null
                    activeRestoreT = 1f
                    pinnedTargetId = null
                }
            }
    }

    var hasPaged by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != session.initialIndex) {
            hasPaged = true
        }
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var activeZoomed by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    // Keep neighbouring full-size images warm in the memory cache so paging in
    // either direction is instant. The request must exactly match the viewer's
    // (memoryCacheKey, size, allowHardware) or the cache entry won't be reused.
    LaunchedEffect(items) {
        snapshotFlow { pagerState.settledPage }.collect { center ->
            val loader = prefetchContext.imageLoader
            for (offset in intArrayOf(1, -1, 2, -2)) {
                val neighbor = items.getOrNull(center + offset) ?: continue
                loader.enqueue(
                    ImageRequest.Builder(prefetchContext)
                        .data(neighbor.uri)
                        .memoryCacheKey(neighbor.uri.toString())
                        .size(1920)
                        .allowHardware(false)
                        .crossfade(false)
                        .build()
                )
            }
        }
    }

    val currentItem = items.getOrNull(pagerState.currentPage)
    val neutralTint by animateColorAsState(
        targetValue = if (currentItem != null && (currentItem.id % 2L == 0L)) {
            Color(0xFF0A0A0A)
        } else {
            Color(0xFF101012)
        },
        animationSpec = tween(320),
        label = "viewerBg"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(neutralTint)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !activeZoomed && !isSingleLocked,
            beyondViewportPageCount = if (isSingleLocked) 0 else 1,
            key = { index -> items.getOrNull(index)?.id ?: index },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val photo = items.getOrNull(page) ?: return@HorizontalPager
            val nextPhoto = if (isLocked) null else items.getOrNull(page + 1) ?: items.getOrNull(page - 1)

            ZoomableSwipeablePhoto(
                photo = photo,
                nextPhoto = nextPhoto,
                lastTrashedPhoto = if (isLocked) null else lastTrashedPhoto,
                trashedBitmaps = trashedBitmaps,
                pageOffset = { pagerState.getOffsetDistanceInPages(page) },
                isJustRestored = !isLocked && (photo.id == session.justRestoredId),
                restoreNonce = session.restoreNonce,
                restoreProgressExternal = if (!isLocked && isRestoreOverlayVisible && page == pagerState.currentPage) activeRestoreT else 1f,
                gesturesLocked = isLocked,
                onZoomStateChanged = { zoomed ->
                    if (page == pagerState.currentPage) activeZoomed = zoomed
                },
                onTap = { chromeVisible = !chromeVisible },
                onTrash = { capturedBmp ->
                    if (capturedBmp != null && !capturedBmp.isRecycled) {
                        trashedBitmaps[photo.id] = capturedBmp
                        // Cap in-memory cache to ~12 recent bitmaps so RAM stays low
                        if (trashedBitmaps.size > 12) {
                            val oldest = trashedBitmaps.keys.firstOrNull { it != photo.id }
                            if (oldest != null) trashedBitmaps.remove(oldest)
                        }
                    }
                    onTrash(photo)
                },
                onImageReady = { id -> readyPhotoIds[id] = true },
                onImageDisposed = { id -> readyPhotoIds.remove(id) },
                onRestoreDragProgress = { bmp, t ->
                    activeRestoreBitmap = bmp
                    activeRestoreT = t
                    isRestoreOverlayVisible = bmp != null
                },
                onRestoreCancel = {
                    isRestoreOverlayVisible = false
                    activeRestoreBitmap = null
                    activeRestoreT = 1f
                },
                onSwipeDownRestore = { restoredId, bmp ->
                    if (bmp != null) {
                        activeRestoreBitmap = bmp
                        activeRestoreT = 0f
                        isRestoreOverlayVisible = true
                    }
                    if (restoredId != null) {
                        trashedBitmaps.remove(restoredId)
                    }
                    onSwipeDownRestore()
                },
            )
        }

        // Top-level interactive Genie restore overlay: unfolds live on top of the pager and
        // stays pinned at t=0 until the restored AsyncImage has painted underneath (zero blink).
        val restoreBmp = activeRestoreBitmap
        if (isRestoreOverlayVisible && restoreBmp != null && !restoreBmp.isRecycled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawGenieMesh(
                            bmp = restoreBmp,
                            t = activeRestoreT,
                            viewW = size.width,
                            viewH = size.height,
                            dockX = size.width / 2f,
                            dockY = dockTopOffsetPx,
                            fitToContentBounds = !isScreenSizedBitmap(restoreBmp, size.width, size.height),
                            rows = restoreRows,
                            verts = restoreVerts,
                            meshPaint = restoreMeshPaint
                        )
                    }
            )
        }

        // Stealth mode: no padlock, no "Locked" text, no countdown, no Unlock button.
        // Only the owner knows to triple-tap the top edge (tiny 4dp dot hints stealth mode is active).
        if (isLocked) {
            StealthExitHotspot(
                onUnlock = onRequestUnlock,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            StealthStatusDot(modifier = Modifier.align(Alignment.TopEnd))
        }

        AnimatedVisibility(
            visible = !isLocked && chromeVisible && currentItem != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(14.dp, RoundedCornerShape(28.dp), clip = false),
                shape = RoundedCornerShape(28.dp),
                color = VellumColors.PillDark
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = VellumIcons.Back,
                            contentDescription = "Back",
                            tint = VellumColors.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentItem?.displayName ?: "",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = VellumColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentItem?.dateLabel ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = VellumColors.Muted
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable {
                                currentItem?.let(onLockCurrentPhoto)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = VellumIcons.Lock,
                            contentDescription = "Lock this photo",
                            tint = VellumColors.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(onClick = { showInfoSheet = true }),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = VellumIcons.Info,
                            contentDescription = "Photo details",
                            tint = VellumColors.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!isLocked) {
                AnimatedVisibility(
                    visible = statusPill != null,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    Surface(
                        modifier = Modifier.shadow(14.dp, RoundedCornerShape(24.dp), clip = false),
                        shape = RoundedCornerShape(24.dp),
                        color = VellumColors.SurfaceElevated
                    ) {
                        Text(
                            text = statusPill ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VellumColors.White,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }

                FloatingUndoPill(
                    visible = undoBanner != null,
                    label = undoBanner?.let {
                        if (it.stackSize > 1) "${it.stackSize} queued for Trash" else "Moved to Trash"
                    } ?: "Moved to Trash",
                    onReview = onReviewPending,
                    onUndo = onUndo,
                    onMoveToTrash = onMoveToTrash,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            AnimatedVisibility(
                visible = chromeVisible && items.isNotEmpty() && !isSingleLocked,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180))
            ) {
                Surface(
                    modifier = Modifier.shadow(12.dp, RoundedCornerShape(24.dp), clip = false),
                    shape = RoundedCornerShape(24.dp),
                    color = VellumColors.PillDark
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${items.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = VellumColors.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        val infoPhoto = if (!isLocked && showInfoSheet) currentItem else null
        if (infoPhoto != null) {
            MetadataSheet(
                title = infoPhoto.displayName,
                subtitle = infoPhoto.dateLabel,
                thumbUri = infoPhoto.uri,
                rows = buildList {
                    add("Album" to infoPhoto.bucketName)
                    val takenMs = if (infoPhoto.dateTakenMs > 0) {
                        infoPhoto.dateTakenMs
                    } else {
                        infoPhoto.dateAddedSec * 1000
                    }
                    formatDateTime(takenMs)?.let { add("Taken" to it) }
                    if (infoPhoto.width > 0 && infoPhoto.height > 0) {
                        add(
                            "Dimensions" to "${infoPhoto.width} × ${infoPhoto.height}" +
                                    " · ${formatMegapixels(infoPhoto.width, infoPhoto.height)}"
                        )
                    }
                    if (infoPhoto.sizeBytes > 0) {
                        add("File size" to formatFileSize(infoPhoto.sizeBytes))
                    }
                    add("Format" to fileExtension(infoPhoto.displayName))
                },
                onDismiss = { showInfoSheet = false }
            )
        }
    }
}

@Composable
private fun ZoomableSwipeablePhoto(
    photo: PhotoItem,
    nextPhoto: PhotoItem?,
    lastTrashedPhoto: PhotoItem?,
    trashedBitmaps: Map<Long, android.graphics.Bitmap>,
    pageOffset: () -> Float,
    isJustRestored: Boolean,
    restoreNonce: Int,
    restoreProgressExternal: Float,
    gesturesLocked: Boolean,
    onZoomStateChanged: (Boolean) -> Unit,
    onTap: () -> Unit,
    onTrash: (android.graphics.Bitmap?) -> Unit,
    onImageReady: (Long) -> Unit,
    onImageDisposed: (Long) -> Unit,
    onRestoreDragProgress: (android.graphics.Bitmap?, Float) -> Unit,
    onRestoreCancel: () -> Unit,
    onSwipeDownRestore: (Long?, android.graphics.Bitmap?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trashThresholdPx = with(LocalDensity.current) { 128.dp.toPx() }
    val restoreThresholdPx = with(LocalDensity.current) { 88.dp.toPx() }
    val restoreFullSpanPx = with(LocalDensity.current) { 360.dp.toPx() }
    val dockTopOffsetPx = with(LocalDensity.current) { 42.dp.toPx() }

    val latestTrashedPhoto by rememberUpdatedState(lastTrashedPhoto)
    val latestTrashedBitmaps by rememberUpdatedState(trashedBitmaps)

    var zoomScale by remember(photo.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(photo.id) { mutableStateOf(Offset.Zero) }
    var dragY by remember(photo.id) { mutableFloatStateOf(0f) }
    var genieProgress by remember(photo.id) { mutableFloatStateOf(0f) }
    var settleJob by remember(photo.id) { mutableStateOf<Job?>(null) }
    var isTrashing by remember(photo.id) { mutableStateOf(false) }

    val photoLayer = rememberGraphicsLayer()
    var genieBitmap by remember(photo.id) { mutableStateOf<android.graphics.Bitmap?>(null) }

    DisposableEffect(photo.id) {
        onDispose { onImageDisposed(photo.id) }
    }

    LaunchedEffect(photo.id, restoreNonce) {
        if (isJustRestored) {
            genieProgress = 1f
            kotlinx.coroutines.delay(16L)
            runCatching { genieBitmap = photoLayer.toImageBitmap().asAndroidBitmap() }
            animate(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec = tween(durationMillis = 420)
            ) { value, _ -> genieProgress = value }
            genieProgress = 0f
            genieBitmap = null
        }
    }

    LaunchedEffect(photo.id) {
        snapshotFlow { zoomScale > 1.02f }
            .distinctUntilChanged()
            .collect { onZoomStateChanged(it) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(photo.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (zoomScale > 1.05f) {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        } else {
                            zoomScale = 2.4f
                        }
                    }
                )
            }
            .pointerInput(photo.id) {
                val flingPxPerSec = 650.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var verticalLocked = false
                    var horizontalLocked = false
                    var totalDx = 0f
                    var totalDy = 0f
                    var captureRequested = false
                    var restoreBmpForGesture: android.graphics.Bitmap? = null
                    var restoreT = 1f

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break

                        if (pressedCount > 1 || zoomScale > 1.02f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (zoomScale * zoomChange).coerceIn(1f, 4.5f)
                            zoomScale = nextScale
                            if (nextScale > 1.02f) {
                                val maxX = (size.width * (nextScale - 1f)) / 2f
                                val maxY = (size.height * (nextScale - 1f)) / 2f
                                panOffset = Offset(
                                    x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (panOffset.y + panChange.y).coerceIn(-maxY, maxY)
                                )
                            } else {
                                panOffset = Offset.Zero
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else {
                            val change = event.changes.first()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val delta = change.position - change.previousPosition
                            totalDx += delta.x
                            totalDy += delta.y

                            if (!verticalLocked && !horizontalLocked &&
                                (abs(totalDx) > viewConfiguration.touchSlop || abs(totalDy) > viewConfiguration.touchSlop)
                            ) {
                                if (!gesturesLocked && abs(totalDy) > abs(totalDx) * 1.15f) {
                                    verticalLocked = true
                                    if (!isTrashing) {
                                        settleJob?.cancel()
                                        settleJob = null
                                        genieProgress = 0f
                                    }
                                    val trashed = latestTrashedPhoto
                                    if (trashed != null) {
                                        restoreBmpForGesture = latestTrashedBitmaps[trashed.id]
                                    }
                                    if (!captureRequested) {
                                        captureRequested = true
                                        scope.launch {
                                            runCatching {
                                                genieBitmap = photoLayer.toImageBitmap().asAndroidBitmap()
                                            }
                                            if (trashed != null && restoreBmpForGesture == null) {
                                                val req = ImageRequest.Builder(context)
                                                    .data(trashed.uri)
                                                    .memoryCacheKey(trashed.uri.toString())
                                                    .size(1920)
                                                    .allowHardware(false)
                                                    .build()
                                                val res = context.imageLoader.execute(req)
                                                restoreBmpForGesture = (res.drawable as? BitmapDrawable)?.bitmap
                                            }
                                        }
                                    }
                                } else {
                                    horizontalLocked = true
                                }
                            }

                            if (verticalLocked) {
                                change.consume()
                                if (isTrashing) continue
                                val nextY = dragY + delta.y
                                dragY = nextY
                                val trashed = latestTrashedPhoto
                                if (nextY < 0f) {
                                    onRestoreCancel()
                                } else if (nextY > 0f && trashed != null) {
                                    val bmp = restoreBmpForGesture ?: latestTrashedBitmaps[trashed.id]
                                    restoreBmpForGesture = bmp
                                    restoreT = (1f - (nextY / restoreFullSpanPx)).coerceIn(0f, 1f)
                                    onRestoreDragProgress(bmp, restoreT)
                                }
                            }
                        }
                    }

                    if (verticalLocked && !isTrashing) {
                        val currentY = dragY
                        val velocityY = velocityTracker.calculateVelocity().y
                        val flickUp = velocityY < -flingPxPerSec
                        val flickDown = velocityY > flingPxPerSec

                        when {
                            currentY <= -trashThresholdPx || flickUp -> {
                                onRestoreCancel()
                                isTrashing = true
                                settleJob = scope.launch {
                                    if (genieBitmap == null) {
                                        runCatching { genieBitmap = photoLayer.toImageBitmap().asAndroidBitmap() }
                                    }
                                    val upward = ((-dragY).coerceAtLeast(0f) / 700f).coerceIn(0f, 1f)
                                    animate(
                                        initialValue = maxOf(upward, genieProgress),
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = if (flickUp) 200 else 320)
                                    ) { value, _ -> genieProgress = value }
                                    onTrash(genieBitmap)
                                }
                            }

                            currentY >= restoreThresholdPx || flickDown -> {
                                val trashed = latestTrashedPhoto
                                if (trashed != null) {
                                    settleJob = scope.launch {
                                        dragY = 0f
                                        var bmp = restoreBmpForGesture ?: latestTrashedBitmaps[trashed.id]
                                        if (bmp == null) {
                                            val req = ImageRequest.Builder(context)
                                                .data(trashed.uri)
                                                .memoryCacheKey(trashed.uri.toString())
                                                .size(1920)
                                                .allowHardware(false)
                                                .build()
                                            val res = context.imageLoader.execute(req)
                                            bmp = (res.drawable as? BitmapDrawable)?.bitmap
                                        }
                                        animate(
                                            initialValue = restoreT,
                                            targetValue = 0f,
                                            animationSpec = tween(durationMillis = if (flickDown) 180 else 220)
                                        ) { value, _ ->
                                            restoreT = value
                                            onRestoreDragProgress(bmp, value)
                                        }
                                        onSwipeDownRestore(trashed.id, bmp)
                                    }
                                } else {
                                    onRestoreCancel()
                                    settleJob = scope.launch {
                                        animate(
                                            initialValue = dragY,
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        ) { value, _ -> dragY = value }
                                        dragY = 0f
                                    }
                                    onSwipeDownRestore(null, null)
                                }
                            }

                            else -> {
                                val trashed = latestTrashedPhoto
                                val bmp = restoreBmpForGesture ?: trashed?.let { latestTrashedBitmaps[it.id] }
                                settleJob = scope.launch {
                                    if (bmp != null && restoreT < 1f) {
                                        animate(
                                            initialValue = restoreT,
                                            targetValue = 1f,
                                            animationSpec = tween(200)
                                        ) { value, _ ->
                                            restoreT = value
                                            onRestoreDragProgress(bmp, value)
                                        }
                                    }
                                    onRestoreCancel()
                                    animate(
                                        initialValue = dragY,
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    ) { value, _ -> dragY = value }
                                    dragY = 0f
                                    genieProgress = 0f
                                    genieBitmap = null
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val meshPaint = remember {
            android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG
            )
        }
        val rows = 48
        val verts = remember { FloatArray((rows + 1) * 2 * 2) }

        if (nextPhoto != null && !isJustRestored) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(nextPhoto.uri)
                    .memoryCacheKey(nextPhoto.uri.toString())
                    .placeholderMemoryCacheKey("thumb_${nextPhoto.id}")
                    .size(1920)
                    .allowHardware(false)
                    .crossfade(false)
                    .build(),
                contentDescription = nextPhoto.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = maxOf(
                            ((-dragY).coerceAtLeast(0f) / 700f).coerceIn(0f, 1f),
                            genieProgress
                        )
                        val bgScale = 0.94f + 0.06f * t
                        scaleX = bgScale
                        scaleY = bgScale
                        alpha = if (t > 0.002f) (0.35f + 0.65f * t).coerceIn(0f, 1f) else 0f
                    }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val reveal = (1f - restoreProgressExternal).coerceIn(0f, 1f)
                    if (reveal > 0f) {
                        val s = 1f - 0.06f * reveal
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.65f * reveal
                    }
                }
                .drawWithContent {
                    val bmp = genieBitmap
                    val upward = ((-dragY).coerceAtLeast(0f) / 700f).coerceIn(0f, 1f)
                    val t = maxOf(upward, genieProgress)
                    if (t > 0.002f && bmp != null && !bmp.isRecycled) {
                        drawGenieMesh(
                            bmp = bmp,
                            t = t,
                            viewW = size.width,
                            viewH = size.height,
                            dockX = size.width / 2f,
                            dockY = dockTopOffsetPx,
                            fitToContentBounds = false,
                            rows = rows,
                            verts = verts,
                            meshPaint = meshPaint
                        )
                    } else {
                        drawContent()
                    }
                }
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(photo.uri)
                    .memoryCacheKey(photo.uri.toString())
                    .placeholderMemoryCacheKey("thumb_${photo.id}")
                    .size(1920)
                    .allowHardware(false)
                    .crossfade(false)
                    .build(),
                contentDescription = photo.displayName,
                contentScale = ContentScale.Fit,
                onSuccess = { onImageReady(photo.id) },
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        photoLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(photoLayer)
                    }
                    .graphicsLayer {
                        translationX = panOffset.x + (pageOffset() * 48f)
                        translationY = panOffset.y
                        scaleX = zoomScale
                        scaleY = zoomScale
                    }
            )
        }
    }
}

private fun isScreenSizedBitmap(bmp: android.graphics.Bitmap, viewW: Float, viewH: Float): Boolean {
    return kotlin.math.abs(bmp.width.toFloat() - viewW) <= 2f &&
            kotlin.math.abs(bmp.height.toFloat() - viewH) <= 2f
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGenieMesh(
    bmp: android.graphics.Bitmap,
    t: Float,
    viewW: Float,
    viewH: Float,
    dockX: Float,
    dockY: Float,
    fitToContentBounds: Boolean,
    rows: Int,
    verts: FloatArray,
    meshPaint: android.graphics.Paint
) {
    val startX: Float
    val startY: Float
    val drawW: Float
    val drawH: Float
    if (fitToContentBounds) {
        val fitScale = minOf(viewW / bmp.width.coerceAtLeast(1), viewH / bmp.height.coerceAtLeast(1))
        drawW = bmp.width * fitScale
        drawH = bmp.height * fitScale
        startX = (viewW - drawW) / 2f
        startY = (viewH - drawH) / 2f
    } else {
        startX = 0f
        startY = 0f
        drawW = viewW
        drawH = viewH
    }

    for (i in 0..rows) {
        val r = i.toFloat() / rows
        val rowXStart = r * 0.65f
        val xE = genieEaseInOutCubic(((t - rowXStart) / (1f - rowXStart)).coerceIn(0f, 1f))
        val rowYStart = r * 0.20f
        val yE = genieEaseInQuad(((t - rowYStart) / (1f - rowYStart)).coerceIn(0f, 1f))

        val left = genieLerp(startX, dockX, xE)
        val right = genieLerp(startX + drawW, dockX, xE)
        val destY = genieLerp(startY + r * drawH, dockY, yE)

        val idx = i * 4
        verts[idx] = left
        verts[idx + 1] = destY
        verts[idx + 2] = right
        verts[idx + 3] = destY
    }

    meshPaint.alpha = 255
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawBitmapMesh(
            bmp,
            1,
            rows,
            verts,
            0,
            null,
            0,
            meshPaint
        )
    }

    if (t > 0.75f) {
        val glowAlpha = genieEaseOutQuad((t - 0.75f) / 0.25f) * 0.30f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = glowAlpha), Color.Transparent),
                center = Offset(dockX, dockY),
                radius = 120f
            ),
            radius = 120f,
            center = Offset(dockX, dockY)
        )
    }
}

private fun genieLerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun genieEaseInOutCubic(t: Float): Float =
    if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f) * (-2f * t + 2f) * (-2f * t + 2f) / 2f

private fun genieEaseInQuad(t: Float): Float = t * t

private fun genieEaseOutQuad(t: Float): Float = 1f - (1f - t) * (1f - t)

internal fun formatCountdown(remainingMs: Long): String {
    val totalSec = (remainingMs.coerceAtLeast(0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

/**
 * Invisible triple-tap zone across the top edge so only the owner can trigger
 * device credential unlock without showing any lock or unlock UI to a guest.
 */
@Composable
internal fun StealthExitHotspot(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .pointerInput(Unit) {
                var taps = 0
                var lastTapMs = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val now = down.uptimeMillis
                    if (now - lastTapMs <= 420L) {
                        taps++
                    } else {
                        taps = 1
                    }
                    lastTapMs = now
                    if (taps >= 3) {
                        taps = 0
                        onUnlock()
                    }
                }
            }
    )
}

/** Ultra-subtle 4dp dot in the top-right status area so only the owner recognizes stealth mode. */
@Composable
internal fun StealthStatusDot(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 10.dp, end = 12.dp)
            .size(4.dp)
            .clip(CircleShape)
            .background(Color(0x38FFFFFF))
    )
}
