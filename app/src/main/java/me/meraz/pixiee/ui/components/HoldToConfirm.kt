package me.meraz.pixiee.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.rememberPixieeHaptics
import me.meraz.pixiee.ui.theme.PixieeColors

private val HoldDanger = Color(0xFFFF6B6B)
private const val DONE_RESET_MS = 2500L

/**
 * Compose version of Arc's hold-to-confirm (https://uiarc.dev/components/hold-to-confirm).
 * A fill tracks the hold; letting go or sliding off rewinds it, and only a full hold confirms.
 */
@Composable
fun HoldToConfirm(
    label: String,
    confirmedLabel: String,
    icon: ImageVector,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    durationMs: Int = 1200
) {
    val haptics = rememberPixieeHaptics()
    val confirm by rememberUpdatedState(onConfirm)
    val progress = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (holding) 0.97f else 1f, label = "holdPress")

    fun complete() {
        if (done) return
        done = true
        haptics.selectConfirm()
        confirm()
    }

    LaunchedEffect(holding, done) {
        when {
            done -> {
                progress.snapTo(1f)
                delay(DONE_RESET_MS)
                done = false
            }
            holding -> {
                // Timed by hand: with animations turned off in system settings, an animation spec
                // would finish at once and a single tap would confirm.
                val from = progress.value
                val start = withFrameNanos { it }
                while (progress.value < 1f) {
                    val elapsedMs = (withFrameNanos { it } - start) / 1_000_000f
                    progress.snapTo((from + elapsedMs / durationMs).coerceAtMost(1f))
                }
                complete()
            }
            else -> progress.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
        }
    }

    val shape = RoundedCornerShape(22.dp)
    val text = if (done) confirmedLabel else label
    val shownIcon = if (done) PixieeIcons.Check else icon

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(16.dp, shape, clip = false)
            .clip(shape)
            .background(PixieeColors.SurfaceElevated)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = text
                if (!enabled) disabled()
                // Screen readers send this for double-tap and hold
                onLongClick(label = label) {
                    if (enabled) complete()
                    enabled
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val slack = 24.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    if (done) return@awaitEachGesture
                    haptics.monthTick()
                    holding = true
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            val p = change.position
                            val outside = p.x < -slack || p.y < -slack ||
                                p.x > size.width + slack || p.y > size.height + slack
                            if (!change.pressed || outside) break
                        }
                    } finally {
                        holding = false
                    }
                }
            }
    ) {
        HoldFace(shownIcon, text, HoldDanger)
        // A second copy in inverted colours, revealed by the fill, so the text flips at its edge
        HoldFace(
            icon = shownIcon,
            text = text,
            color = PixieeColors.Black,
            modifier = Modifier
                .drawWithContent {
                    clipRect(right = size.width * progress.value) { this@drawWithContent.drawContent() }
                }
                .background(HoldDanger)
        )
    }
}

@Composable
private fun HoldFace(icon: ImageVector, text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.height(44.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, Modifier.size(17.dp), color)
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}
