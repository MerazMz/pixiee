package me.meraz.pixiee.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.theme.PixieeColors

class PreviewPhoto(val id: Long, val uri: Uri, val name: String)

/**
 * Opens the large preview from a tile while selecting. Tapping the rest of the tile still selects,
 * so the touch area scales with the tile and never reaches its centre.
 */
@Composable
fun ExpandButton(name: String, columns: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val touchSize = when {
        columns <= 3 -> 44.dp
        columns == 4 -> 36.dp
        else -> 29.dp
    }
    // Compose would otherwise grow this to 48dp and swallow taps meant for the photo
    val base = LocalViewConfiguration.current
    val exactTouch = remember(base) {
        object : ViewConfiguration by base {
            override val minimumTouchTargetSize = DpSize.Zero
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides exactTouch) {
        Box(
            modifier = modifier
                .size(touchSize)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(if (columns <= 4) 6.dp else 4.dp),
            contentAlignment = Alignment.BottomEnd
        ) {
            Box(
                modifier = Modifier.size(22.dp).clip(CircleShape).background(PixieeColors.PillDark),
                contentAlignment = Alignment.Center
            ) {
                Icon(PixieeIcons.Expand, "Preview $name", Modifier.size(13.dp), PixieeColors.White)
            }
        }
    }
}

/**
 * Large preview used while selecting: swipe between photos, pinch or double-tap to zoom, and select
 * or unselect without leaving. [onClose] gets the index of the photo that was on screen.
 */
@Composable
fun SelectionPreview(
    count: Int,
    startIndex: Int,
    photoAt: (Int) -> PreviewPhoto?,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    onClose: (Int) -> Unit
) {
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, (count - 1).coerceAtLeast(0))) { count }
    var zoomed by remember { mutableStateOf(false) }
    LaunchedEffect(count) { if (count == 0) onClose(0) }

    Dialog(
        onDismissRequest = { onClose(pager.currentPage) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(PixieeColors.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onClose(pager.currentPage) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(PixieeIcons.Close, "Close preview", Modifier.size(20.dp), PixieeColors.White)
                }
                Text(
                    text = "${pager.currentPage + 1} of $count",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PixieeColors.White,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${selectedIds.size} selected",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PixieeColors.Muted,
                    modifier = Modifier.padding(end = 16.dp)
                )
            }

            HorizontalPager(
                state = pager,
                userScrollEnabled = !zoomed,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { page ->
                photoAt(page)?.let { photo ->
                    ZoomablePhoto(
                        photo = photo,
                        isCurrent = pager.currentPage == page,
                        onZoomedChange = { zoomed = it }
                    )
                }
            }

            val current = photoAt(pager.currentPage)
            val isSelected = current != null && current.id in selectedIds
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(if (isSelected) PixieeColors.PureWhite else PixieeColors.SurfaceElevated)
                    .clickable(role = Role.Button) { current?.let { onToggle(it.id) } },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                val color = if (isSelected) PixieeColors.Black else PixieeColors.White
                if (isSelected) Icon(PixieeIcons.Check, null, Modifier.size(16.dp), color)
                Text(
                    text = if (isSelected) "Selected" else "Select",
                    style = MaterialTheme.typography.bodyMedium,
                    color = color
                )
            }
        }
    }
}

@Composable
internal fun ZoomablePhoto(photo: PreviewPhoto, isCurrent: Boolean, onZoomedChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(IntSize.Zero) }

    fun zoomTo(newScale: Float, pan: Offset) {
        scale = newScale.coerceIn(1f, 5f)
        val maxX = area.width * (scale - 1f) / 2f
        val maxY = area.height * (scale - 1f) / 2f
        offset = Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
        onZoomedChange(scale > 1.01f)
    }

    LaunchedEffect(isCurrent) {
        if (!isCurrent) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    val transform = rememberTransformableState { zoom, pan, _ -> zoomTo(scale * zoom, pan) }
    val request = remember(photo.id) {
        ImageRequest.Builder(context)
            .data(photo.uri)
            .placeholderMemoryCacheKey("thumb_${photo.id}")
            .size(2048)
            .crossfade(false)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = photo.name,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { area = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { zoomTo(if (scale > 1.01f) 1f else 2.5f, Offset.Zero) })
            }
            // Panning only once zoomed, so a plain swipe still reaches the pager
            .transformable(transform, canPan = { scale > 1.01f })
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }
    )
}
