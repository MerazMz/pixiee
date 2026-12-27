package me.meraz.pixiee.ui.screens

import android.animation.ValueAnimator
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.flow.first
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

// Native adaptation of the React Bits DotGrid interaction. Grid selection owns
// its own gesture; only the full-screen viewer captures movement after a hold.
internal fun Modifier.photoDotGrid(id: Long, viewer: Boolean = false, aspect: () -> Float = { 0f }) =
    composed {
        var field by remember(id) { mutableStateOf<DotField?>(null) }
        val currentAspect by rememberUpdatedState(aspect)
        val active = field
        if (active != null) {
            LaunchedEffect(active) {
                val start = withFrameNanos { it }
                var previous = start
                var last = active.pointer
                var moved = start
                while (true) {
                    val now = withFrameNanos { it }
                    if (last != active.pointer) {
                        last = active.pointer
                        moved = now
                    }
                    val elapsed = (now - moved) / 1e9f
                    active.step((now - previous).coerceAtMost(50_000_000L) / 1e9f,
                        (now - start) / 1e9f, elapsed)
                    previous = now
                    if (last == null && elapsed >= .8f) {
                        if (field === active) field = null
                        break
                    }
                    // No frame callbacks for a stationary finger after the springs settle.
                    if (elapsed >= 1.2f) snapshotFlow { active.pointer }.first { it != last }
                }
            }
        }
        this.pointerInput(id, viewer) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!ValueAnimator.areAnimatorsEnabled()) return@awaitEachGesture
                val ratio = currentAspect()
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val width = if (ratio > 0) minOf(w, h * ratio) else w
                val height = if (ratio > 0) minOf(h, w / ratio) else h
                val bounds = Rect((w - width) / 2, (h - height) / 2, (w + width) / 2, (h + height) / 2)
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
                val dots = DotField(bounds, down.position, density)
                field = dots
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (viewer) change.consume()
                        if (!change.pressed) break
                        if (!viewer && !bounds.contains(change.position)) break
                        // Keep ownership in the letterbox too: leaving the image
                        // during a hold must never turn that drag into a delete.
                        dots.pointer = Offset(
                            change.position.x.coerceIn(bounds.left, bounds.right),
                            change.position.y.coerceIn(bounds.top, bounds.bottom)
                        )
                    }
                } finally {
                    dots.pointer = null
                }
            }
        }.drawWithContent {
            drawContent()
            field?.draw(this)
        }
    }

// Array<Offset> boxes every update. Keep both spring buffers allocation-free.
private class Vectors(count: Int) {
    private val data = FloatArray(count * 2)
    operator fun get(i: Int) = Offset(data[2 * i], data[2 * i + 1])
    operator fun set(i: Int, value: Offset) {
        data[2 * i] = value.x
        data[2 * i + 1] = value.y
    }
}

private class DotField(val bounds: Rect, val origin: Offset, density: Float) {
    var pointer by mutableStateOf<Offset?>(origin)
    private var frame by mutableIntStateOf(0)
    private val unit = density * (minOf(bounds.width, bounds.height) / (260 * density)).coerceIn(.48f, 1f)
    private val cell = unit * 23
    private val cols = max(1, ((bounds.width + 18 * unit) / cell).toInt())
    private val rows = max(1, ((bounds.height + 18 * unit) / cell).toInt())
    private val dots = Array(cols * rows) { i ->
        bounds.center + Offset(i % cols - (cols - 1) / 2f, i / cols - (rows - 1) / 2f) * cell
    }
    private val offset = Vectors(dots.size)
    private val velocity = Vectors(dots.size)
    private var last = origin
    private var age = 0f
    private var alpha = 1f

    fun step(dt: Float, time: Float, elapsed: Float) {
        age = time
        val touch = pointer
        alpha = if (touch == null) (1f - elapsed / .8f).coerceIn(0f, 1f) else 1f
        val delta = (touch ?: last) - last
        if (touch != null) last = touch
        // Small substeps keep the coupled springs stable on slower displays.
        val steps = (dt * 120).toInt() + 1
        val h = dt / steps
        repeat(steps) { step ->
            for (i in dots.indices) {
                val x = offset[i]
                var tension = Offset.Zero
                if (i % cols > 0) tension += offset[i - 1] - x
                if (i % cols < cols - 1) tension += offset[i + 1] - x
                if (i >= cols) tension += offset[i - cols] - x
                if (i + cols < dots.size) tension += offset[i + cols] - x
                val v = velocity[i]
                velocity[i] = v + (tension * 245f - x * 104f - v * 10f) * h
                if (step == 0 && delta != Offset.Zero) {
                    val weight = (1f - (dots[i] - last).getDistance() / (140 * unit)).coerceAtLeast(0f)
                    velocity[i] += delta * (weight * weight * 8)
                }
            }
            for (i in dots.indices) offset[i] += velocity[i] * h
        }
        frame++
    }

    fun draw(scope: DrawScope) = with(scope) {
        if (frame == 0 || alpha <= 0f) return@with
        val front = age * 650 * unit
        val power = (1f - front / (320 * unit)).coerceAtLeast(0f)
        clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
            for (i in dots.indices) {
                val radial = dots[i] - origin
                val distance = radial.getDistance()
                val intro = ((age - distance / (1800 * unit)) / .19f).coerceIn(0f, 1f)
                if (intro <= 0f) continue
                val u = (distance - front) / (cell * 1.4f)
                val wave = if (power > 0 && u in -3f..3f) exp(-u * u) * power else 0f
                val push = radial * (wave * cell * 1.2f / max(distance, 1f))
                val point = dots[i] + offset[i] + push
                val near = (1f - (point - last).getDistance() / (140 * unit)).coerceAtLeast(0f)
                val energy = max(near * .74f, wave + velocity[i].getDistance() / (380 * unit)).coerceAtMost(1f)
                val radius = 2.5f * unit * (1 + .8f * energy) * (intro + .24f * sin(intro * 3.14159f))
                val color = lerp(Color(0xFF3A3446), Color.White, (energy * 1.4f).coerceAtMost(1f))
                val streak = velocity[i] * .01f + push * .18f
                if (energy > .05f) drawCircle(color, radius * 2.1f, point, alpha * energy * .19f)
                drawLine(color, point - streak, point + streak, radius * 2, StrokeCap.Round, alpha = alpha)
            }
        }
    }
}
