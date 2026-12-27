package me.meraz.pixiee.ui.screens

import android.animation.ValueAnimator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import me.meraz.pixiee.ui.icons.PixieeIcons
import kotlin.math.sin

/** A glass dock for the mesh. Its reflections follow the fold, not a separate clock. */
@Composable
internal fun GenieOrb(restoring: Boolean, fold: () -> Float) {
    Box(
        Modifier.size(42.dp).drawWithCache {
            val r = size.minDimension / 2
            val center = Offset(size.width / 2, size.height / 2)
            val tint = if (restoring) Color(0xFF9AE8DD) else Color(0xFFCCC3F6)
            val halo = Brush.radialGradient(listOf(tint.copy(alpha = .52f), Color.Transparent), center, r * 1.75f)
            val glass = Brush.radialGradient(
                listOf(Color(0xFF676576), Color(0xFF282832), Color(0xFF111118), Color(0xFF494957)),
                center - Offset(.24f, .29f) * r, r * 1.34f
            )
            val edge = Brush.sweepGradient(
                listOf(tint, Color.Transparent, Color.White, Color.Transparent, tint), center
            )
            val rim = Stroke(.85.dp.toPx())
            val glint = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)
            val animate = ValueAnimator.areAnimatorsEnabled()
            onDrawBehind {
                val p = if (animate) fold() else .5f
                val energy = sin(p * Math.PI).toFloat().coerceIn(0f, 1f)
                val radius = r * (.92f + .12f * energy)
                drawCircle(halo, r * 1.75f, alpha = .45f + .55f * energy)
                drawCircle(glass, radius)
                rotate(205f * p) {
                    drawCircle(edge, radius, style = rim)
                    val arc = radius * .82f
                    drawArc(tint, 194f, 28f + 36f * energy, false,
                        center - Offset(arc, arc), Size(2 * arc, 2 * arc), .8f, glint)
                }
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Icon(if (restoring) PixieeIcons.Restore else PixieeIcons.Trash, null,
            Modifier.size(18.dp), Color.White)
    }
}
