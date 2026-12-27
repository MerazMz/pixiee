package me.meraz.pixiee.ui.screens

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** One continuous path, from the fitted photo (0) to the mouth of the dock (1). */
internal class PhotoGenie(
    val photoId: Long,
    private val photo: Bitmap,
    val restoring: Boolean,
    val backdropId: Long?,
    private val backdrop: Bitmap?
) {
    var fold by mutableFloatStateOf(if (restoring) 1f else 0f)
        private set
    var settling by mutableStateOf(false)
        private set

    fun drag(distance: Float) {
        // Direct tracking, then resistance so a long pull never exhausts the animation.
        val extra = (distance - 0.65f).coerceAtLeast(0f)
        val progress = distance.coerceAtMost(0.65f) + 0.35f * extra / (0.35f + extra)
        fold = if (restoring) 1f - progress else progress
    }

    /** Velocity is in gesture spans per second, positive towards the requested action. */
    suspend fun settle(commit: Boolean, velocity: Float) {
        settling = true
        val finishFolded = if (restoring) !commit else commit
        val end = if (finishFolded) 1f else 0f
        val remaining = abs(end - fold)
        if (remaining < 0.001f) {
            fold = end
            return
        }
        if (!commit) {
            val returnSpring = spring(dampingRatio = 1f, stiffness = 520f, visibilityThreshold = 0.0005f)
            animate(fold, end, animationSpec = returnSpring) { v, _ ->
                fold = v
            }
            return
        }
        // Match the slope at release, then brake as the trailing edge reaches its destination.
        val speed = velocity.coerceIn(0f, 5f)
        val ms = (155f + 275f * remaining - 23f * speed).roundToInt().coerceIn(145, 430)
        val slope = (speed * ms / (1000f * remaining)).coerceAtMost(2.8f)
        val ease = CubicBezierEasing(0.26f, 0.26f * slope, 0.36f, 1f)
        animate(fold, end, animationSpec = tween(ms, easing = ease)) { v, _ -> fold = v }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()
    private val vertices = FloatArray((ROWS + 1) * (COLUMNS + 1) * 2)

    fun draw(scope: DrawScope, dockY: Float, loadedBackdrop: Bitmap?) = with(scope) {
        val p = fold.coerceIn(0f, 1f)
        val behind = backdrop ?: loadedBackdrop
        if (behind != null && !behind.isRecycled && p > 0f) {
            val reveal = smooth(p / 0.94f)
            val fit = minOf(size.width / behind.width, size.height / behind.height)
            val scale = fit * (0.965f + 0.035f * reveal)
            val w = behind.width * scale
            val h = behind.height * scale
            bounds.set(center.x - w / 2, center.y - h / 2, center.x + w / 2, center.y + h / 2)
            paint.alpha = (255 * reveal).roundToInt()
            drawIntoCanvas { it.nativeCanvas.drawBitmap(behind, null, bounds, paint) }
        }
        if (p >= 1f || photo.isRecycled) return@with

        // Fit the bitmap, not the whole screen. The leading edge arrives first; the rest
        // of the picture flows through a stationary S-shaped funnel in screen space.
        val fit = minOf(size.width / photo.width, size.height / photo.height)
        val halfWidth = photo.width * fit / 2f
        val halfHeight = photo.height * fit / 2f
        val top = center.y - halfHeight
        val bottom = center.y + halfHeight
        val dock = dockY.coerceAtMost(center.y * 0.8f)
        val lead = (1f - p / 0.54f).coerceAtLeast(0f)
        val head = dock + (top - dock) * lead * lead
        val tail = bottom - (bottom - dock) * p * (0.30f + 0.70f * p)
        val span = tail - head
        val funnel = (bottom - dock) * 0.64f
        val pinch = smooth(p / 0.52f)
        val throat = minOf(halfWidth, 8.dp.toPx())
        val curl = minOf(span * 0.065f, 28.dp.toPx()) * (4f * p * (1f - p))

        var i = 0
        for (row in 0..ROWS) {
            val r = row.toFloat() / ROWS
            val y = head + span * r
            // A quintic profile joins the straight sides with zero slope and curvature.
            val t = ((y - head) / funnel).coerceIn(0f, 1f)
            val flare = t * t * t * (10f + t * (6f * t - 15f))
            val narrow = pinch * (1f - flare)
            val radius = halfWidth - narrow * (halfWidth - throat)
            // The centre leads the corners slightly, without bending the image at rest.
            val lift = curl * (lead + (1f - lead) * r)
            for (col in 0..COLUMNS) {
                val u = 2f * col / COLUMNS - 1f
                vertices[i++] = center.x + u * radius
                vertices[i++] = y - lift * (1f - u * u)
            }
        }
        paint.alpha = (255 * smooth((1f - p) / 0.055f)).roundToInt()
        drawIntoCanvas {
            it.nativeCanvas.drawBitmapMesh(photo, COLUMNS, ROWS, vertices, 0, null, 0, paint)
        }
    }

    private fun smooth(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private companion object {
        const val COLUMNS = 12
        const val ROWS = 56
    }
}
