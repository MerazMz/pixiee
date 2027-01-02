package me.meraz.pixiee.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.theme.PixieeColors
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SEEK_STEP_MS = 10_000L
private const val STRIP_FRAME_COUNT = 8

fun formatVideoDuration(durationMs: Long): String {
    val totalSec = (durationMs.coerceAtLeast(0L) / 1000L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, mins, secs)
    } else {
        "%d:%02d".format(mins, secs)
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    uri: Uri,
    isCurrent: Boolean,
    controlsVisible: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    gesturesLocked: Boolean = false,
    busy: () -> Boolean = { false },
    onImageReady: (Bitmap) -> Unit = {},
    onPull: (Float) -> Unit = {},
    onRelease: (restore: Boolean, commit: Boolean, velocity: Float) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            setSeekParameters(SeekParameters.EXACT)
            prepare()
        }
    }

    var isPlaying by remember(uri) { mutableStateOf(false) }
    var durationMs by remember(uri) { mutableLongStateOf(0L) }
    var positionMs by remember(uri) { mutableLongStateOf(0L) }
    var isScrubbing by remember(uri) { mutableStateOf(false) }
    var wasPlayingBeforeScrub by remember(uri) { mutableStateOf(false) }
    var scrubPositionMs by remember(uri) { mutableLongStateOf(0L) }
    var pendingSeekTargetMs by remember(uri) { mutableStateOf<Long?>(null) }
    var pendingSeekSetAtWallMs by remember(uri) { mutableLongStateOf(0L) }
    var seekInFlight by remember(uri) { mutableStateOf(false) }
    var volume by remember(uri) { mutableFloatStateOf(1f) }
    var showVolumeSlider by remember(uri) { mutableStateOf(false) }
    var framesExpanded by remember(uri) { mutableStateOf(false) }
    var videoFrames by remember(uri) { mutableStateOf<List<ImageBitmap>>(emptyList()) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = player.duration
                if (dur > 0L) durationMs = dur
                if (playbackState == Player.STATE_READY) {
                    seekInFlight = false
                } else if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    seekInFlight = false
                }
            }

            override fun onRenderedFirstFrame() {
                seekInFlight = false
                pendingSeekTargetMs = null
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    seekInFlight = false
                    pendingSeekTargetMs = null
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isCurrent, player) {
        if (isCurrent) {
            player.playWhenReady = true
        } else {
            player.pause()
        }
    }

    LaunchedEffect(isPlaying, isCurrent, isScrubbing, player) {
        while (isCurrent && isPlaying && !isScrubbing) {
            val pending = pendingSeekTargetMs
            val timedOut = pending != null &&
                (android.os.SystemClock.uptimeMillis() - pendingSeekSetAtWallMs > 400L)
            if (pending == null || timedOut) {
                pendingSeekTargetMs = null
                positionMs = player.currentPosition.coerceAtLeast(0L)
            }
            val dur = player.duration
            if (dur > 0L) durationMs = dur
            delay(50L)
        }
    }

    // Issue the next exact seek only after the previous seek finishes rendering,
    // so ExoPlayer never cancels in-flight decodes mid-drag.
    LaunchedEffect(isScrubbing, player) {
        if (!isScrubbing) return@LaunchedEffect
        var lastSeeked = -1L
        var lastSeekStartWall = 0L
        while (isScrubbing) {
            val target = scrubPositionMs
            val now = android.os.SystemClock.uptimeMillis()
            val timedOut = seekInFlight && (now - lastSeekStartWall > 220L)
            if (target != lastSeeked && (!seekInFlight || timedOut)) {
                seekInFlight = true
                lastSeeked = target
                lastSeekStartWall = now
                player.seekTo(target)
            }
            delay(16L)
        }
    }

    // Pre-extract lightweight video frames as soon as the video loads so expanding the bar is instant.
    LaunchedEffect(isCurrent, durationMs, uri) {
        if (!isCurrent || videoFrames.isNotEmpty() || durationMs <= 0L) return@LaunchedEffect
        val extracted = withContext(Dispatchers.IO) {
            val frames = ArrayList<ImageBitmap>(STRIP_FRAME_COUNT)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                for (i in 0 until STRIP_FRAME_COUNT) {
                    val timeUs = (((i + 0.5f) / STRIP_FRAME_COUNT) * durationMs * 1000f).toLong()
                    val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: continue
                    val targetH = 64
                    val scale = targetH.toFloat() / raw.height.coerceAtLeast(1)
                    val targetW = (raw.width * scale).roundToInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
                    if (scaled !== raw) raw.recycle()
                    frames.add(scaled.asImageBitmap())
                }
            } catch (_: Throwable) {
                // Ignore unsupported codecs/metadata errors gracefully
            } finally {
                runCatching { retriever.release() }
            }
            frames
        }
        if (extracted.isNotEmpty()) {
            videoFrames = extracted
        }
    }

    // Provide a representative video frame bitmap so PhotoGenie swipe-up/down animations work on videos.
    LaunchedEffect(uri, isCurrent) {
        if (!isCurrent) return@LaunchedEffect
        val frameBitmap = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
        if (frameBitmap != null && !frameBitmap.isRecycled) {
            onImageReady(frameBitmap)
        }
    }

    fun startScrub(initialMs: Long) {
        if (!isScrubbing) {
            wasPlayingBeforeScrub = player.isPlaying
            player.pause()
            seekInFlight = false
            isScrubbing = true
        }
        scrubPositionMs = initialMs
    }

    fun finishScrub() {
        if (!isScrubbing) return
        seekInFlight = false
        pendingSeekTargetMs = scrubPositionMs
        pendingSeekSetAtWallMs = android.os.SystemClock.uptimeMillis()
        player.seekTo(scrubPositionMs)
        positionMs = scrubPositionMs
        isScrubbing = false
        if (wasPlayingBeforeScrub) {
            player.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val dur = player.duration.takeIf { it > 0L } ?: durationMs
        val target = (player.currentPosition + deltaMs).coerceIn(0L, dur.coerceAtLeast(0L))
        pendingSeekTargetMs = target
        pendingSeekSetAtWallMs = android.os.SystemClock.uptimeMillis()
        player.seekTo(target)
        positionMs = target
    }

    fun togglePlayPause() {
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0L)
            player.play()
        } else if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(uri) {
                detectTapGestures(onTap = { onTap() })
            }
            .pointerInput(uri, gesturesLocked) {
                val fling = 650.dp.toPx()
                val trashThreshold = 128.dp.toPx()
                val restoreThreshold = 88.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (gesturesLocked || busy()) return@awaitEachGesture
                    val span = (size.height * 0.55f).coerceIn(260.dp.toPx(), 480.dp.toPx())
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var vertical = false
                    var dy = 0f
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            if (fingers == 0) {
                                val up = event.changes.firstOrNull { it.changedToUp() }
                                    ?: return@awaitEachGesture
                                tracker.addPosition(up.uptimeMillis, up.position)
                                break
                            }
                            if (fingers > 1) return@awaitEachGesture
                            val change = event.changes.first()
                            if (change.isConsumed || busy()) return@awaitEachGesture
                            val delta = change.position - down.position
                            tracker.addPosition(change.uptimeMillis, change.position)
                            if (!vertical) {
                                if (maxOf(abs(delta.x), abs(delta.y)) <= viewConfiguration.touchSlop) continue
                                if (abs(delta.y) <= abs(delta.x) * 1.15f) return@awaitEachGesture
                                vertical = true
                                player.pause()
                            }
                            change.consume()
                            dy = delta.y
                            onPull(dy / span)
                        }
                        if (vertical) {
                            val restore = dy > 0f
                            val speed = tracker.calculateVelocity().y * (if (restore) 1f else -1f)
                            val threshold = if (restore) restoreThreshold else trashThreshold
                            val commit = speed >= fling || (abs(dy) >= threshold && speed > -fling)
                            vertical = false
                            onRelease(restore, commit, speed / span)
                        }
                    } finally {
                        if (vertical) onRelease(dy > 0f, false, 0f)
                    }
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    this.player = player
                }
            },
            update = { view ->
                if (view.player !== player) {
                    view.player = player
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .shadow(12.dp, CircleShape, clip = false)
                        .clip(CircleShape)
                        .background(PixieeColors.PillDark)
                        .clickable { seekBy(-SEEK_STEP_MS) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = PixieeIcons.SeekBack,
                        contentDescription = "Seek backward 10 seconds",
                        tint = PixieeColors.PureWhite,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .shadow(14.dp, CircleShape, clip = false)
                        .clip(CircleShape)
                        .background(PixieeColors.PillDark)
                        .clickable { togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) PixieeIcons.Pause else PixieeIcons.Play,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = PixieeColors.PureWhite,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .shadow(12.dp, CircleShape, clip = false)
                        .clip(CircleShape)
                        .background(PixieeColors.PillDark)
                        .clickable { seekBy(SEEK_STEP_MS) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = PixieeIcons.SeekForward,
                        contentDescription = "Seek forward 10 seconds",
                        tint = PixieeColors.PureWhite,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 88.dp)
        ) {
            Column(horizontalAlignment = Alignment.End) {
                if (showVolumeSlider) {
                    Surface(
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .width(180.dp)
                            .shadow(12.dp, RoundedCornerShape(20.dp), clip = false),
                        shape = RoundedCornerShape(20.dp),
                        color = PixieeColors.PillDark
                    ) {
                        Slider(
                            value = volume,
                            onValueChange = { next ->
                                volume = next
                                player.volume = next
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = PixieeColors.PureWhite,
                                activeTrackColor = PixieeColors.PureWhite,
                                inactiveTrackColor = PixieeColors.Muted.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                }

                val displayedPos = if (isScrubbing) scrubPositionMs else positionMs
                val maxDur = durationMs.coerceAtLeast(1L)

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(14.dp, RoundedCornerShape(24.dp), clip = false)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = { framesExpanded = !framesExpanded }
                        ),
                    shape = RoundedCornerShape(24.dp),
                    color = PixieeColors.PillDark
                ) {
                    // Morphs the bar itself between the compact slider bar and the expanded frame strip.
                    AnimatedContent(
                        targetState = framesExpanded,
                        transitionSpec = {
                            (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.96f))
                                .togetherWith(
                                    fadeOut(tween(160)) +
                                        scaleOut(tween(160), targetScale = 0.96f)
                                )
                        },
                        label = "video_bar_morph"
                    ) { expanded ->
                        if (expanded) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(PixieeColors.SurfaceElevated)
                                    .pointerInput(maxDur) {
                                        detectTapGestures(
                                            onTap = { offset ->
                                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                val targetMs = (frac * maxDur).toLong()
                                                pendingSeekTargetMs = targetMs
                                                pendingSeekSetAtWallMs = android.os.SystemClock.uptimeMillis()
                                                player.seekTo(targetMs)
                                                positionMs = targetMs
                                            }
                                        )
                                    }
                                    .pointerInput(maxDur) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { offset ->
                                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                startScrub((frac * maxDur).toLong())
                                            },
                                            onHorizontalDrag = { change, _ ->
                                                change.consume()
                                                val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                scrubPositionMs = (frac * maxDur).toLong()
                                            },
                                            onDragEnd = { finishScrub() },
                                            onDragCancel = { finishScrub() }
                                        )
                                    }
                            ) {
                                if (videoFrames.isNotEmpty()) {
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        for (frame in videoFrames) {
                                            Image(
                                                bitmap = frame,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                            )
                                        }
                                    }
                                }
                                val progress = (displayedPos.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f)
                                val indicatorX = ((constraints.maxWidth - 4) * progress).roundToInt()
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(indicatorX, 0) }
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .background(PixieeColors.PureWhite)
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(PixieeColors.PillDark)
                                        .clickable { framesExpanded = false }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${formatVideoDuration(displayedPos)} / ${formatVideoDuration(durationMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PixieeColors.PureWhite
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formatVideoDuration(displayedPos),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PixieeColors.White
                                )
                                Spacer(Modifier.width(8.dp))
                                Slider(
                                    value = displayedPos.coerceIn(0L, maxDur).toFloat(),
                                    onValueChange = { value ->
                                        startScrub(value.toLong().coerceIn(0L, maxDur))
                                    },
                                    onValueChangeFinished = { finishScrub() },
                                    valueRange = 0f..maxDur.toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = PixieeColors.PureWhite,
                                        activeTrackColor = PixieeColors.PureWhite,
                                        inactiveTrackColor = PixieeColors.Muted.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(32.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = formatVideoDuration(durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PixieeColors.Muted
                                )
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (showVolumeSlider) {
                                                val next = if (volume > 0f) 0f else 1f
                                                volume = next
                                                player.volume = next
                                            } else {
                                                showVolumeSlider = true
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (volume <= 0.01f) PixieeIcons.VolumeOff else PixieeIcons.VolumeOn,
                                        contentDescription = if (volume <= 0.01f) "Unmute" else "Volume",
                                        tint = PixieeColors.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
