package me.meraz.pixiee.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.lerp as lerpRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import me.meraz.pixiee.ui.PixieeTab
import me.meraz.pixiee.ui.rememberPixieeHaptics
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.theme.PixieeColors

@Composable
fun FloatingTopPillBar(
    title: String,
    subtitle: String?,
    isSearching: Boolean,
    searchQuery: String,
    showBack: Boolean,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .shadow(14.dp, RoundedCornerShape(28.dp), clip = false),
            shape = RoundedCornerShape(28.dp),
            color = PixieeColors.PillDark,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showBack) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = PixieeIcons.Back,
                            contentDescription = "Back",
                            tint = PixieeColors.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }

                if (isSearching) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = PixieeColors.White),
                        cursorBrush = SolidColor(PixieeColors.PureWhite),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search photos, albums, dates",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PixieeColors.Muted
                                )
                            }
                            inner()
                        }
                    )
                } else {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = PixieeColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = PixieeColors.Muted,
                                maxLines = 1
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleSearch),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSearching) PixieeIcons.Close else PixieeIcons.Search,
                        contentDescription = if (isSearching) "Close search" else "Search",
                        tint = PixieeColors.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

private const val VOID_HOLD_MS = 2000L

@Composable
fun FloatingBottomNavPill(
    activeTab: PixieeTab,
    trashCount: Int,
    onSelectTab: (PixieeTab) -> Unit,
    modifier: Modifier = Modifier,
    onVoidSpace: () -> Unit = {},
    onTrashTargetPositioned: (Offset) -> Unit = {}
) {
    val openVoid by rememberUpdatedState(onVoidSpace)
    val haptics = rememberPixieeHaptics()
    var photos by remember { mutableStateOf(Rect.Zero) }
    var albums by remember { mutableStateOf(Rect.Zero) }
    var trash by remember { mutableStateOf(Rect.Zero) }
    // Animate in tab space so changing the Trash count doesn't start another glide.
    val target = when (activeTab) {
        PixieeTab.Gallery -> 0f
        PixieeTab.Albums -> 1f
        PixieeTab.Trash -> 2f
    }
    val lead by animateFloatAsState(target, spring(0.86f, 620f), label = "Pill lead")
    val trail by animateFloatAsState(target, spring(0.92f, 340f), label = "Pill trail")
    // 0 = over Trash, 1 = over Photos
    val slide = remember { Animatable(0f) }
    var armed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.shadow(16.dp, RoundedCornerShape(28.dp), clip = false),
            shape = RoundedCornerShape(28.dp),
            color = PixieeColors.PillDark
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!trash.contains(down.position)) return@awaitEachGesture
                            val cancelled = withTimeoutOrNull(VOID_HOLD_MS) {
                                while (true) {
                                    val p = awaitPointerEvent().changes.singleOrNull() ?: break
                                    if (!p.pressed || p.id != down.id ||
                                        (p.position - down.position).getDistance() > viewConfiguration.touchSlop
                                    ) break
                                }
                                true
                            }
                            if (cancelled == true) return@awaitEachGesture
                            haptics.voidArmed()
                            armed = true
                            scope.launch { slide.snapTo(0f) }
                            val travel = (trash.center.x - photos.center.x).coerceAtLeast(1f)
                            // From here on the hold owns this touch, including its final up.
                            var tracking = true
                            try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val p = event.changes.singleOrNull()
                                event.changes.forEach { it.consume() }
                                if (p == null || p.id != down.id || !p.pressed ||
                                    p.position.y !in -viewConfiguration.touchSlop..(size.height + viewConfiguration.touchSlop)
                                ) tracking = false
                                if (tracking && p != null) {
                                    val progress = ((down.position.x - p.position.x) / travel).coerceIn(0f, 1f)
                                    val reached = progress >= 0.97f
                                    scope.launch { slide.snapTo(if (reached) 1f else progress) }
                                    if (reached) {
                                        tracking = false
                                        haptics.voidReached()
                                        openVoid()
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                            } finally {
                                // Glide home on release; a new hold cancels this.
                                scope.launch {
                                    slide.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 420f))
                                    armed = false
                                }
                            }
                        }
                    }
            ) {
            Row(
                modifier = Modifier
                    .selectableGroup()
                    .graphicsLayer {
                        alpha = if (armed) 0.35f else 1f
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        fun boundsAt(position: Float): Rect = if (position <= 1f) {
                            lerpRect(photos, albums, position)
                        } else {
                            lerpRect(albums, trash, position - 1f)
                        }
                        // Span both springs so the leading edge stretches in either direction.
                        val front = boundsAt(lead)
                        val back = boundsAt(trail)
                        val pill = Rect(
                            minOf(front.left, back.left), front.top,
                            maxOf(front.right, back.right), front.bottom
                        )
                        val radius = CornerRadius(pill.height / 2)
                        // Recolor only the covered part of each label, then fill behind it.
                        drawRoundRect(PixieeColors.Black, pill.topLeft, pill.size, radius, blendMode = BlendMode.SrcAtop)
                        drawRoundRect(PixieeColors.PureWhite, pill.topLeft, pill.size, radius, blendMode = BlendMode.DstOver)
                    },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavPillItem(
                    label = "Photos",
                    modifier = Modifier.onGloballyPositioned { photos = it.boundsInParent() },
                    selected = activeTab == PixieeTab.Gallery,
                    onClick = { onSelectTab(PixieeTab.Gallery) }
                )
                NavPillItem(
                    label = "Albums",
                    modifier = Modifier.onGloballyPositioned { albums = it.boundsInParent() },
                    selected = activeTab == PixieeTab.Albums,
                    onClick = { onSelectTab(PixieeTab.Albums) }
                )
                NavPillItem(
                    label = if (trashCount > 0) "Trash  $trashCount" else "Trash",
                    modifier = Modifier.onGloballyPositioned {
                        trash = it.boundsInParent()
                        onTrashTargetPositioned(it.boundsInRoot().center)
                    },
                    selected = activeTab == PixieeTab.Trash,
                    onClick = { onSelectTab(PixieeTab.Trash) }
                )
            }
            if (armed) {
                val density = LocalDensity.current
                Row(
                    modifier = Modifier
                        .offset { IntOffset(lerp(trash.left, photos.left, slide.value).roundToInt(), 0) }
                        .size(
                            with(density) { lerp(trash.width, photos.width, slide.value).toDp() },
                            with(density) { trash.height.toDp() }
                        )
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF48484E)),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(PixieeIcons.Void, null, Modifier.size(18.dp), PixieeColors.PureWhite)
                    Spacer(Modifier.width(5.dp))
                    Text("Void", style = MaterialTheme.typography.labelMedium, color = PixieeColors.PureWhite, maxLines = 1)
                }
            }
            }
        }
    }
}

@Composable
private fun NavPillItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        if (selected) 1.04f else 1f,
        spring(0.8f, 420f),
        visibilityThreshold = 0.0005f,
        label = "Tab label scale"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = PixieeColors.Muted
        )
    }
}

@Composable
fun FloatingUndoPill(
    visible: Boolean,
    label: String = "Moved to Trash",
    onReview: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    onMoveToTrash: (() -> Unit)? = null
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier.shadow(16.dp, RoundedCornerShape(24.dp), clip = false),
            shape = RoundedCornerShape(24.dp),
            color = PixieeColors.SurfaceElevated
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onReview)
                    .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PixieeColors.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(PixieeColors.PureWhite)
                        .clickable(onClick = onUndo)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Undo",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PixieeColors.Black
                    )
                }
                if (onMoveToTrash != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(PixieeColors.PillDark)
                            .clickable(onClick = onMoveToTrash)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Move to trash",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = PixieeColors.White
                        )
                    }
                }
            }
        }
    }
}
