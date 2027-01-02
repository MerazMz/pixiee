package me.meraz.pixiee.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.runtime.key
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.meraz.pixiee.data.PhotoItem
import me.meraz.pixiee.data.PhotoRotations
import me.meraz.pixiee.ui.UndoBannerState
import me.meraz.pixiee.ui.ViewerLock
import me.meraz.pixiee.ui.ViewerSession
import me.meraz.pixiee.ui.components.FloatingUndoPill
import me.meraz.pixiee.ui.components.MetadataSheet
import me.meraz.pixiee.ui.components.PhotoFilmstrip
import me.meraz.pixiee.ui.components.VideoPlayer
import me.meraz.pixiee.ui.components.fileExtension
import me.meraz.pixiee.ui.components.formatDateTime
import me.meraz.pixiee.ui.components.formatFileSize
import me.meraz.pixiee.ui.components.formatMegapixels
import me.meraz.pixiee.ui.components.formatVideoDuration
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.theme.PixieeColors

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
    onDismiss: () -> Unit,
    onCurrentItemChanged: (Long?) -> Unit = {},
    onOcclude: (PhotoItem) -> Unit = {}
) {
    val lockInfo = session.lock as? ViewerLock.Locked
    val isLocked = lockInfo != null
    val isSingleLocked = lockInfo?.singlePhoto == true
    var savingRotation by remember { mutableStateOf(false) }
    val saveRotation = rememberRotationSave()

    BackHandler(onBack = {
        // Stealth mode: ignore Back silently so the guest never sees a lock prompt
        if (!isLocked && !savingRotation) onDismiss()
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
                color = PixieeColors.Muted.copy(alpha = 0.7f),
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

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dockY = WindowInsets.statusBars.getTop(density) + with(density) { 37.dp.toPx() }
    val currentItem = items.getOrNull(pagerState.currentPage)
    LaunchedEffect(currentItem?.id) {
        onCurrentItemChanged(currentItem?.id)
    }
    val nextItem = items.getOrNull(pagerState.currentPage + 1) ?: items.getOrNull(pagerState.currentPage - 1)
    val latestSession by rememberUpdatedState(session)
    val latestQueued by rememberUpdatedState(lastTrashedPhoto)

    // Only the attached pages and the head of the undo stack need strong references.
    val images = remember { mutableStateMapOf<Long, Bitmap>() }
    var queued by remember { mutableStateOf<Pair<Long, Bitmap>?>(null) }
    var motion by remember { mutableStateOf<PhotoGenie?>(null) }
    var activeZoomed by remember(currentItem?.id) { mutableStateOf(false) }
    LaunchedEffect(lastTrashedPhoto?.id, isLocked) {
        val target = lastTrashedPhoto.takeUnless { isLocked }
        if (target == null) {
            queued = null
        } else if (queued?.first != target.id) {
            queued = null
            val result = context.imageLoader.execute(viewerRequest(context, target))
            val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
            if (bitmap != null && !bitmap.isRecycled) queued = target.id to bitmap
        }
    }

    fun begin(restore: Boolean): PhotoGenie? {
        val current = currentItem ?: return null
        val front = if (restore) (latestQueued ?: return null) else current
        val bitmap = if (restore) queued?.takeIf { it.first == front.id }?.second else images[front.id]
        if (bitmap == null || bitmap.isRecycled) return null
        val backId = if (restore) current.id else nextItem?.id
        return PhotoGenie(front.id, bitmap, restore, backId, backId?.let { images[it] })
    }

    fun finish(commit: Boolean, velocity: Float, fromButton: Boolean = false) {
        val animation = motion ?: return
        if (animation.settling) return
        scope.launch {
            try {
                animation.settle(commit, velocity)
                if (!commit || latestSession.lock != ViewerLock.None) return@launch
                val before = latestSession
                if (animation.restoring) {
                    if (latestQueued?.id != animation.photoId) return@launch
                    if (fromButton) onUndo() else onSwipeDownRestore()
                } else {
                    val photo = currentItem ?: return@launch
                    if (photo.id != animation.photoId) return@launch
                    images[photo.id]?.let { queued = photo.id to it }
                    onTrash(photo)
                }

                // Keep the final frame until the keyed pager has rebound to the destination.
                // Bound the wait in case the image is unavailable or the queue changed.
                withTimeoutOrNull(650L) {
                    val updated = snapshotFlow { latestSession }.first { it !== before }
                    val target = updated.items.getOrNull(updated.initialIndex) ?: return@withTimeoutOrNull
                    pagerState.scrollToPage(updated.initialIndex)
                    snapshotFlow { images[target.id] }.first { it != null }
                    withFrameNanos { }
                }
            } finally {
                motion = null
            }
        }
    }

    // A restore from the review sheet can also change the page. Only animate a
    // ready bitmap: never let a late decode restart an already visible photo.
    LaunchedEffect(session.restoreNonce) {
        if (session.restoreNonce == 0 || motion != null || isLocked) return@LaunchedEffect
        val target = items.getOrNull(session.initialIndex) ?: return@LaunchedEffect
        val bitmap = queued?.takeIf { it.first == target.id }?.second ?: images[target.id]
        if (bitmap == null || target.id != session.justRestoredId) {
            pagerState.scrollToPage(session.initialIndex)
            return@LaunchedEffect
        }
        val entrance = PhotoGenie(target.id, bitmap, true, currentItem?.id, currentItem?.let { images[it.id] })
        motion = entrance
        try {
            pagerState.scrollToPage(session.initialIndex)
            entrance.settle(commit = true, velocity = 0f)
        } finally {
            motion = null
        }
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var showInfoSheet by remember { mutableStateOf(false) }
    // The pager already loads the immediate neighbours.
    LaunchedEffect(items) {
        snapshotFlow { pagerState.settledPage }.collect { center ->
            for (offset in intArrayOf(2, -2)) {
                val neighbor = items.getOrNull(center + offset) ?: continue
                if (!neighbor.isVideo) {
                    context.imageLoader.enqueue(viewerRequest(context, neighbor))
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(PixieeColors.Black)) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !activeZoomed && !isSingleLocked && motion == null && !savingRotation,
            beyondViewportPageCount = if (isSingleLocked) 0 else 1,
            key = { index -> items[index].id },
            modifier = Modifier.fillMaxSize().drawWithContent {
                val active = motion
                if (active == null) drawContent()
                else active.draw(this, dockY, active.backdropId?.let { images[it] })
            }
        ) { page ->
            val photo = items.getOrNull(page) ?: return@HorizontalPager
            // The replacement image can arrive synchronously from memory before
            // Compose disposes the old image. Only evict when the whole page leaves.
            DisposableEffect(photo.id) {
                onDispose { images.remove(photo.id) }
            }
            if (photo.isVideo) {
                VideoPlayer(
                    uri = photo.uri,
                    isCurrent = page == pagerState.currentPage,
                    controlsVisible = chromeVisible,
                    gesturesLocked = isLocked,
                    busy = { motion?.settling == true || savingRotation },
                    onTap = { chromeVisible = !chromeVisible },
                    onImageReady = { images[photo.id] = it },
                    onPull = { dy ->
                        if (motion?.restoring != (dy > 0f)) motion = begin(restore = dy > 0f)
                        motion?.drag(abs(dy))
                    },
                    onRelease = { restore, commit, velocity ->
                        if (motion != null) {
                            finish(commit, velocity)
                        } else if (commit && restore) {
                            onSwipeDownRestore()
                        }
                    }
                )
            } else key(PhotoRotations.version(photo.uri)) {
                ZoomableSwipeablePhoto(
                    photo = photo,
                    isCurrent = page == pagerState.currentPage,
                    pageOffset = { pagerState.getOffsetDistanceInPages(page) },
                    gesturesLocked = isLocked,
                    busy = { motion?.settling == true || savingRotation },
                    onRotate = { degrees, settle ->
                        val bitmap = images[photo.id]
                        scope.launch {
                            savingRotation = true
                            try {
                                settle(degrees.toFloat())
                                if (degrees % 360 != 0 && (bitmap == null || !saveRotation(photo, degrees, bitmap))) {
                                    settle(0f)
                                }
                            } finally {
                                savingRotation = false
                            }
                        }
                    },
                    onZoomStateChanged = { zoomed ->
                        if (page == pagerState.currentPage) activeZoomed = zoomed
                    },
                    onTap = { chromeVisible = !chromeVisible },
                    onImageReady = { images[photo.id] = it },
                    onPull = { dy ->
                        if (motion?.restoring != (dy > 0f)) motion = begin(restore = dy > 0f)
                        motion?.drag(abs(dy))
                    },
                    onRelease = { restore, commit, velocity ->
                        if (motion != null) {
                            finish(commit, velocity)
                        } else if (commit && restore) {
                            // Cold undo, or an empty queue: let the view model handle it.
                            onSwipeDownRestore()
                        }
                    }
                )
            }
        }

        // Cross-fade the dock if the finger changes direction without lifting.
        for (restore in listOf(false, true)) {
            AnimatedVisibility(
                visible = motion?.restoring == restore,
                enter = fadeIn(tween(95)) + scaleIn(tween(140), initialScale = 0.82f),
                exit = fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.86f),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 16.dp)
            ) {
                val animation = motion?.takeIf { it.restoring == restore }
                val dock = remember { animation }
                GenieOrb(restore) { (animation ?: dock)?.fold ?: 0f }
            }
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
            visible = !isLocked && chromeVisible && currentItem != null && motion == null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(85)),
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
                color = PixieeColors.PillDark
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
                            .clickable(enabled = !savingRotation, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = PixieeIcons.Back,
                            contentDescription = "Back",
                            tint = PixieeColors.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentItem?.displayName ?: "",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = PixieeColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentItem?.dateLabel ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = PixieeColors.Muted
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    if (currentItem?.isVideo != true) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !savingRotation) { currentItem?.let(onOcclude) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(PixieeIcons.Void, "Occlude", Modifier.size(21.dp), PixieeColors.White)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !savingRotation) {
                                currentItem?.let(onLockCurrentPhoto)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = PixieeIcons.Lock,
                            contentDescription = "Lock this photo",
                            tint = PixieeColors.White,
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
                            imageVector = PixieeIcons.Info,
                            contentDescription = "Photo details",
                            tint = PixieeColors.White,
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
                        color = PixieeColors.SurfaceElevated
                    ) {
                        Text(
                            text = statusPill ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PixieeColors.White,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }

                FloatingUndoPill(
                    visible = undoBanner != null,
                    label = undoBanner?.let {
                        if (it.stackSize > 1) "${it.stackSize} queued for Trash" else "Moved to Trash"
                    } ?: "Moved to Trash",
                    onReview = { if (motion == null && !savingRotation) onReviewPending() },
                    onUndo = {
                        if (motion == null && !savingRotation && !pagerState.isScrollInProgress) {
                            motion = begin(restore = true)
                            if (motion == null) onUndo() else finish(true, 0f, fromButton = true)
                        }
                    },
                    onMoveToTrash = { if (motion == null && !savingRotation) onMoveToTrash() },
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            AnimatedVisibility(
                visible = chromeVisible && items.isNotEmpty() && !isSingleLocked,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180))
            ) {
                if (!isLocked && items.size > 1) {
                    PhotoFilmstrip(items, pagerState, enabled = motion == null && !savingRotation)
                } else Surface(
                    modifier = Modifier.shadow(12.dp, RoundedCornerShape(24.dp), clip = false),
                    shape = RoundedCornerShape(24.dp),
                    color = PixieeColors.PillDark
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${items.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = PixieeColors.White,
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
                    if (infoPhoto.isVideo && infoPhoto.durationMs > 0L) {
                        add("Duration" to formatVideoDuration(infoPhoto.durationMs))
                    }
                    add("Format" to fileExtension(infoPhoto.displayName))
                },
                onDismiss = { showInfoSheet = false }
            )
        }
    }
}

private fun viewerRequest(context: Context, photo: PhotoItem) =
    ImageRequest.Builder(context)
        .data(photo.uri)
        .memoryCacheKey(photo.uri.toString())
        .placeholderMemoryCacheKey("thumb_${photo.id}")
        .size(1920)
        .allowHardware(false)
        .crossfade(false)
        .build()

@Composable
private fun ZoomableSwipeablePhoto(
    photo: PhotoItem,
    isCurrent: Boolean,
    pageOffset: () -> Float,
    gesturesLocked: Boolean,
    busy: () -> Boolean,
    onRotate: (Int, suspend (Float) -> Unit) -> Unit,
    onZoomStateChanged: (Boolean) -> Unit,
    onTap: () -> Unit,
    onImageReady: (Bitmap) -> Unit,
    onPull: (Float) -> Unit,
    onRelease: (restore: Boolean, commit: Boolean, velocity: Float) -> Unit
) {
    val context = LocalContext.current
    val request = remember(photo.uri) { viewerRequest(context, photo) }
    var zoomScale by remember(photo.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(photo.id) { mutableStateOf(Offset.Zero) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var aspect by remember { mutableFloatStateOf(1f) }
    var bitmap by remember(request) { mutableStateOf<Bitmap?>(null) }
    val rotate by rememberUpdatedState(onRotate)
    val pull by rememberUpdatedState(onPull)
    val release by rememberUpdatedState(onRelease)
    val zoomChanged by rememberUpdatedState(onZoomStateChanged)

    LaunchedEffect(photo.id, isCurrent) {
        if (!isCurrent) {
            zoomScale = 1f
            panOffset = Offset.Zero
            return@LaunchedEffect
        }
        snapshotFlow { zoomScale > 1.02f }.collect { zoomChanged(it) }
    }

    AsyncImage(
        model = request,
        contentDescription = photo.displayName,
        contentScale = ContentScale.Fit,
        onSuccess = { state ->
            (state.result.drawable as? BitmapDrawable)?.bitmap?.let {
                bitmap = it
                aspect = it.width.toFloat() / it.height
                onImageReady(it)
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(photo.id) {
                detectTapGestures(
                    onTap = { if (!busy()) onTap() },
                    onDoubleTap = {
                        if (!busy()) {
                            zoomScale = if (zoomScale > 1.05f) 1f else 2.4f
                            panOffset = Offset.Zero
                        }
                    }
                )
            }
            .pointerInput(photo.id, gesturesLocked) {
                val fling = 650.dp.toPx()
                val trashThreshold = 128.dp.toPx()
                val restoreThreshold = 88.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (busy()) return@awaitEachGesture
                    val span = (size.height * 0.55f).coerceIn(260.dp.toPx(), 480.dp.toPx())
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var vertical = false
                    var transforming = zoomScale > 1.02f
                    var dy = 0f
                    var twist = 0f
                    var handedOff = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            if (fingers == 0) {
                                // Compose delivers ACTION_CANCEL as a consumed up. Only
                                // a genuine release can commit, even past the threshold.
                                val up = event.changes.firstOrNull { it.changedToUp() }
                                    ?: return@awaitEachGesture
                                tracker.addPosition(up.uptimeMillis, up.position)
                                break
                            }
                            if (fingers > 1 || transforming) {
                                if (vertical) return@awaitEachGesture
                                transforming = true
                                if (!gesturesLocked && fingers == 2) {
                                    twist += event.calculateRotation()
                                    // Keep the first few degrees of ordinary pinch jitter invisible.
                                    if (abs(twist) > 8f || rotation != 0f) rotation = twist
                                }
                                zoomScale = (zoomScale * event.calculateZoom()).coerceIn(1f, 4.5f)
                                val pan = panOffset + event.calculatePan()
                                val maxX = size.width * (zoomScale - 1f) / 2f
                                val maxY = size.height * (zoomScale - 1f) / 2f
                                panOffset = Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }
                            val change = event.changes.first()
                            if (gesturesLocked || change.isConsumed || busy()) return@awaitEachGesture
                            val delta = change.position - down.position
                            tracker.addPosition(change.uptimeMillis, change.position)
                            if (!vertical) {
                                if (maxOf(abs(delta.x), abs(delta.y)) <= viewConfiguration.touchSlop) continue
                                if (abs(delta.y) <= abs(delta.x) * 1.15f) return@awaitEachGesture
                                vertical = true
                            }
                            change.consume()
                            dy = delta.y
                            pull(dy / span)
                        }
                        if (rotation != 0f) {
                            handedOff = true
                            val turns = (rotation / 90f).roundToInt()
                            rotate(turns * 90) { target ->
                                val angle = rotation
                                val scale = zoomScale
                                val offset = panOffset
                                animate(0f, 1f, animationSpec = tween(170)) { t, _ ->
                                    rotation = angle + (target - angle) * t
                                    if (turns != 0) {
                                        zoomScale = scale + (1f - scale) * t
                                        panOffset = offset * (1f - t)
                                    }
                                }
                                if (target % 360f == 0f) rotation = 0f
                            }
                        } else if (vertical) {
                            val restore = dy > 0f
                            val speed = tracker.calculateVelocity().y * (if (restore) 1f else -1f)
                            val threshold = if (restore) restoreThreshold else trashThreshold
                            val commit = speed >= fling || (abs(dy) >= threshold && speed > -fling)
                            vertical = false
                            release(restore, commit, speed / span)
                        }
                    } finally {
                        if (!handedOff) rotation = 0f
                        if (vertical) release(dy > 0f, false, 0f)
                    }
                }
            }
            .graphicsLayer {
                translationX = panOffset.x + pageOffset() * 48f
                translationY = panOffset.y
                rotationZ = rotation
                val fit = if (rotation == 0f) 1f else {
                    val radians = Math.toRadians(rotation.toDouble())
                    val c = abs(cos(radians)).toFloat()
                    val s = abs(sin(radians)).toFloat()
                    val h = minOf(size.height, size.width / aspect)
                    val w = h * aspect
                    minOf(size.width / (w * c + h * s), size.height / (h * c + w * s))
                }
                scaleX = zoomScale * fit
                scaleY = zoomScale * fit
            }
            .photoRipple(photo.id, viewer = true) { bitmap }
    )
}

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
