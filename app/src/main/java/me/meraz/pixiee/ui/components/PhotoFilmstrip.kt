package me.meraz.pixiee.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import me.meraz.pixiee.data.PhotoItem
import me.meraz.pixiee.data.PhotoRotations
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.theme.PixieeColors
import kotlin.math.abs
import kotlin.math.roundToInt

/** One scroll position drives both the large photo and the visible window of thumbnails. */
@Composable
fun PhotoFilmstrip(photos: List<PhotoItem>, pager: PagerState, enabled: Boolean) {
    if (photos.isEmpty()) return
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val pitch = with(LocalDensity.current) { 32.dp.toPx() }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    var scrub by remember { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { delta ->
        scrub = (scrub - direction * delta / pitch).coerceIn(0f, photos.lastIndex.toFloat())
        val target = scrub.roundToInt()
        if (target != pager.currentPage) pager.requestScrollToPage(target)
    }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(58.dp).clipToBounds()
            .draggable(
                state = drag,
                orientation = Orientation.Horizontal,
                enabled = enabled,
                onDragStarted = { scrub = pager.currentPage + pager.currentPageOffsetFraction }
            ),
        contentAlignment = Alignment.Center
    ) {
        val radius = (constraints.maxWidth / (2 * pitch)).toInt() + 2
        val center = pager.currentPage
        for (index in maxOf(0, center - radius)..minOf(photos.lastIndex, center + radius)) {
            val photo = photos[index]
            key(photo.uri, PhotoRotations.version(photo.uri)) {
                val request = remember {
                    ImageRequest.Builder(context).data(photo.uri)
                        .memoryCacheKey("thumb_${photo.id}")
                        .setParameter("pixiee_thumb", true)
                        .size(256).crossfade(false).build()
                }
                Box(
                    Modifier.graphicsLayer {
                        val distance = index - pager.currentPage - pager.currentPageOffsetFraction
                        translationX = direction * pitch * (distance + 0.22f * distance.coerceIn(-1f, 1f))
                    }.size(32.dp, 54.dp)
                        .semantics { selected = index == center }
                        .clickable(enabled = enabled) {
                            scope.launch { pager.animateScrollToPage(index) }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp, 38.dp)
                            .graphicsLayer {
                                val distance = abs(index - pager.currentPage - pager.currentPageOffsetFraction)
                                val t = 1f - distance.coerceAtMost(1f)
                                val focus = t * t * (3f - 2f * t)
                                scaleX = 1f + 0.22f * focus
                                scaleY = 1f + 0.28f * focus
                                alpha = 0.78f + 0.22f * focus
                            }
                            .clip(RoundedCornerShape(4.dp))
                            .background(PixieeColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = request,
                            contentDescription = "Show ${photo.displayName}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                        if (photo.isVideo) {
                            Icon(
                                imageVector = PixieeIcons.Play,
                                contentDescription = null,
                                tint = PixieeColors.PureWhite.copy(alpha = 0.9f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
