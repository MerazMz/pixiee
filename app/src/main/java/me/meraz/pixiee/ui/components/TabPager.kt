package me.meraz.pixiee.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collectLatest
import me.meraz.pixiee.ui.PixieeTab

/**
 * Pager for swiping between the tabs, kept in step with [activeTab] in both directions:
 * tab taps and Back move the pager, and a finished swipe calls [onSelectTab].
 *
 * Opening or closing an album jumps instead of sliding, because the Photos page swaps its content
 * at the same moment and would visibly change halfway through the slide.
 */
@Composable
fun rememberTabPagerState(
    activeTab: PixieeTab,
    openAlbumId: Long?,
    onSelectTab: (PixieeTab) -> Unit
): PagerState {
    val tabs = PixieeTab.entries
    val pager = rememberPagerState(initialPage = activeTab.ordinal) { tabs.size }
    val currentTab by rememberUpdatedState(activeTab)
    val selectTab by rememberUpdatedState(onSelectTab)
    val lastAlbumId = remember { mutableStateOf(openAlbumId) }

    LaunchedEffect(activeTab, openAlbumId) {
        val albumChanged = lastAlbumId.value != openAlbumId
        lastAlbumId.value = openAlbumId
        val page = activeTab.ordinal
        if (pager.currentPage == page && !pager.isScrollInProgress) return@LaunchedEffect
        if (albumChanged) {
            pager.scrollToPage(page)
        } else {
            pager.animateScrollToPage(
                page = page,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
            )
        }
    }

    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) return@collectLatest
            // Lifting a finger or tapping another tab mid-slide stops the pager for an instant
            // before the next animation starts. Only a stop that lasts counts.
            withFrameNanos { }
            withFrameNanos { }
            val tab = tabs[pager.currentPage]
            if (!pager.isScrollInProgress && tab != currentTab) selectTab(tab)
        }
    }
    return pager
}
