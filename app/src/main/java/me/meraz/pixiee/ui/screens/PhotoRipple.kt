package me.meraz.pixiee.ui.screens

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.math.sqrt

// Observe grid selection without stealing its drag. In the viewer a held drag
// belongs to the ripple, even when it crosses into the letterbox.
internal fun Modifier.photoRipple(id: Long, viewer: Boolean = false, bitmap: () -> Bitmap?) =
    composed {
        val image by rememberUpdatedState(bitmap)
        var ripple by remember(id) { mutableStateOf<PhotoRipple?>(null) }
        val active = ripple
        if (active != null) {
            LaunchedEffect(active) {
                val start = withFrameNanos { it }
                var released: Long? = null
                while (true) {
                    val now = withFrameNanos { it }
                    if (!active.held && released == null) released = now
                    val fade = released?.let { (now - it) / 360_000_000f } ?: 0f
                    if (fade >= 1f) break
                    active.update((now - start) / 1e9f, fade)
                }
                if (ripple === active) ripple = null
            }
        }
        this.pointerInput(id, viewer) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!ValueAnimator.areAnimatorsEnabled()) return@awaitEachGesture
                val photo = image() ?: return@awaitEachGesture
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val sx = w / photo.width
                val sy = h / photo.height
                val scale = if (viewer) minOf(sx, sy) else maxOf(sx, sy)
                val half = Offset(photo.width * scale, photo.height * scale) / 2f
                val center = Offset(w, h) / 2f
                val destination = Rect(center - half, center + half)
                val bounds = destination.intersect(Rect(0f, 0f, w, h))
                if (!bounds.contains(down.position)) return@awaitEachGesture
                val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val change = awaitPointerEvent().changes.singleOrNull() ?: break
                        if (!change.pressed || change.isConsumed ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) break
                    }
                    true
                }
                if (cancelled == true) return@awaitEachGesture
                val effect = PhotoRipple(photo, destination, bounds, down.position, density)
                ripple = effect
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (viewer) change.consume()
                        if (!change.pressed || (!viewer && !bounds.contains(change.position))) break
                        effect.touch = Offset(
                            change.position.x.coerceIn(bounds.left, bounds.right),
                            change.position.y.coerceIn(bounds.top, bounds.bottom)
                        )
                    }
                } finally {
                    effect.held = false
                }
            }
        }.drawWithContent {
            val effect = ripple
            if (effect == null || effect.photo !== image() || effect.photo.isRecycled) {
                drawContent()
            } else {
                effect.draw(this)
            }
        }
    }

// A single textured mesh replaces the normal image draw only during a hold.
// No bitmap copies, painted dots or pixel reads, including on pre-Android 13.
private class PhotoRipple(
    val photo: Bitmap,
    private val dest: Rect,
    private val bounds: Rect,
    var touch: Offset,
    density: Float
) {
    var held = true
    private var time by mutableStateOf(0f)
    private var strength = 0f
    private val radius = minOf(bounds.minDimension * .85f, 190f * density)
    private val cols = ceil(dest.width * 22 / radius).toInt().coerceIn(2, 80)
    private val rows = ceil(dest.height * 22 / radius).toInt().coerceIn(2, 80)
    private val vertices = FloatArray((cols + 1) * (rows + 1) * 2)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun update(seconds: Float, fade: Float) {
        strength = minOf(seconds / .16f, 1f) * (1f - fade) * (1f - fade)
        time = seconds
    }

    fun draw(scope: DrawScope) = with(scope) {
        val phase = time * 7f
        var index = 0
        for (row in 0..rows) {
            val y = dest.top + dest.height * row / rows
            for (col in 0..cols) {
                val x = dest.left + dest.width * col / cols
                val dx = x - touch.x
                val dy = y - touch.y
                val r = sqrt(dx * dx + dy * dy) / radius
                // Pin the image boundary and taper displacement to zero at the wave edge.
                val edge = minOf(minOf(x - dest.left, dest.right - x), minOf(y - dest.top, dest.bottom - y))
                val warp = if (r < 1f && edge > 0f) {
                    val falloff = (1f - r) * (1f - r) * minOf(1f, edge / (radius * .22f))
                    strength * falloff * (.16f + .24f * sin(14f * r - phase))
                } else 0f
                vertices[index++] = x + dx * warp
                vertices[index++] = y + dy * warp
            }
        }
        clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
            drawContext.canvas.nativeCanvas.drawBitmapMesh(photo, cols, rows, vertices, 0, null, 0, paint)
        }
    }
}
