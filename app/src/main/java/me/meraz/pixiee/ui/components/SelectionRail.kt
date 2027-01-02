package me.meraz.pixiee.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import me.meraz.pixiee.ui.screens.MoveIcon
import me.meraz.pixiee.ui.screens.CopyIcon
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.meraz.pixiee.ui.TempLifetime
import me.meraz.pixiee.ui.icons.PixieeIcons
import me.meraz.pixiee.ui.rememberPixieeHaptics
import me.meraz.pixiee.ui.theme.PixieeColors
import kotlin.math.roundToInt

private val RailShape = RoundedCornerShape(28.dp)
private val RailItemShape = RoundedCornerShape(22.dp)

internal fun railCountLabel(count: Int) = if (count > 9999) "9999+" else "$count"

/** Actions for the selected photos: clear, select all, share, lock, then trash set apart. */
@Composable
fun SelectionRail(
    count: Int,
    allSelected: Boolean,
    lockMenuOpen: Boolean,
    onClear: () -> Unit,
    onToggleAll: () -> Unit,
    onShare: () -> Unit,
    onTransfer: (Boolean) -> Unit,
    onLock: () -> Unit,
    onOcclude: () -> Unit,
    onTrash: () -> Unit,
    modifier: Modifier = Modifier
) {
    ActionRail(modifier) {
        RailItem(PixieeIcons.Close, railCountLabel(count), "Clear selection, $count selected", onClear)
        RailItem(PixieeIcons.Check, "All", if (allSelected) "Select none" else "Select all", onToggleAll, active = allSelected)
        RailItem(PixieeIcons.Share, "Share", "Share selected", onShare)
        RailItem(MoveIcon, "Move", "Move to album", { onTransfer(false) })
        RailItem(CopyIcon, "Copy", "Copy to album", { onTransfer(true) })
        RailItem(PixieeIcons.Lock, "Lock", "Lock options", onLock, active = lockMenuOpen)
        RailItem(PixieeIcons.Void, "Occlude", "Occlude selected photos", onOcclude)
        RailDivider()
        RailItem(PixieeIcons.Trash, "Trash", "Trash selected", onTrash)
    }
}

/** The slim sidebar shared by photo and album selection. */
@Composable
internal fun ActionRail(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = RailShape,
        color = PixieeColors.PillDark.copy(alpha = 0.82f),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier.padding(4.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

@Composable
internal fun RailDivider() {
    Box(
        Modifier
            .padding(vertical = 3.dp)
            .width(24.dp)
            .height(1.dp)
            .background(PixieeColors.Subtle)
    )
}

@Composable
internal fun RailItem(
    icon: ImageVector,
    label: String,
    description: String,
    onClick: () -> Unit,
    active: Boolean = false
) {
    val color = if (active) PixieeColors.Black else PixieeColors.White
    Column(
        modifier = Modifier
            .size(48.dp)
            .clip(RailItemShape)
            .background(if (active) PixieeColors.PureWhite else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, description, Modifier.size(18.dp), color)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

/** Short names that fit under a stop. The full name shows at the top of the panel. */
private val TempLifetime.stopLabel: String
    get() = when (this) {
        TempLifetime.ONE_VIEW -> "Once"
        TempLifetime.SCREEN_OFF -> "Off"
        TempLifetime.MIN_5 -> "5m"
        TempLifetime.MIN_15 -> "15m"
        TempLifetime.MIN_30 -> "30m"
        TempLifetime.MIN_60 -> "60m"
    }

/** Opens beside the rail: pick how long the photos stay viewable, then start. */
@Composable
fun LockPanel(
    count: Int,
    onLockWithoutLimit: () -> Unit,
    onStart: (TempLifetime) -> Unit,
    modifier: Modifier = Modifier
) {
    val stops = TempLifetime.entries
    var index by remember { mutableIntStateOf(0) }

    Surface(
        modifier = modifier.width(256.dp),
        shape = RailShape,
        color = PixieeColors.PillDark,
        shadowElevation = 12.dp
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (count == 1) "Lock 1 photo" else "Lock $count photos",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PixieeColors.White,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stops[index].label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PixieeColors.Muted,
                    maxLines = 1
                )
            }

            StopSlider(
                labels = stops.map { it.stopLabel },
                description = "Lock ends after",
                valueText = stops[index].label,
                index = index,
                onIndexChange = { index = it }
            )

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelButton("No time limit", PixieeColors.Subtle, PixieeColors.White, onLockWithoutLimit, Modifier.weight(1f))
                PanelButton("Start", PixieeColors.PureWhite, PixieeColors.Black, { onStart(stops[index]) }, Modifier.weight(1f))
            }
            Text(
                text = "Triple-tap the top edge to exit",
                style = MaterialTheme.typography.labelSmall,
                color = PixieeColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun PanelButton(
    label: String,
    background: Color,
    foreground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = foreground, maxLines = 1)
    }
}

/**
 * Slider with one evenly spaced stop per label. The thumb stays under the finger while dragging and
 * settles on the nearest stop when released. Tapping a stop or its label works too.
 */
@Composable
private fun StopSlider(
    labels: List<String>,
    description: String,
    valueText: String,
    index: Int,
    onIndexChange: (Int) -> Unit
) {
    val haptics = rememberPixieeHaptics()
    val currentIndex by rememberUpdatedState(index)
    val changeIndex by rememberUpdatedState(onIndexChange)
    var dragging by remember { mutableStateOf(false) }
    var fingerPosition by remember { mutableFloatStateOf(index.toFloat()) }
    val last = labels.lastIndex

    // Measured in stops: 0 is the first one, 2.5 is halfway between the third and fourth
    val position by animateFloatAsState(
        targetValue = if (dragging) fingerPosition else index.toFloat(),
        animationSpec = if (dragging) snap() else spring(stiffness = Spring.StiffnessMedium),
        label = "stopSliderPosition"
    )
    val thumbRadius by animateDpAsState(if (dragging) 11.dp else 9.dp, label = "stopSliderThumb")

    fun moveTo(stop: Int) {
        if (stop == currentIndex) return
        haptics.monthTick()
        changeIndex(stop)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = description
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..last.toFloat(), last - 1)
                setProgress { value ->
                    moveTo(value.roundToInt().coerceIn(0, last))
                    true
                }
            }
            // Must not be keyed on the value: a restart would end the drag at the first stop
            .pointerInput(last) {
                awaitEachGesture {
                    fun follow(x: Float) {
                        val stopWidth = size.width.toFloat() / (last + 1)
                        fingerPosition = (x / stopWidth - 0.5f).coerceIn(0f, last.toFloat())
                        moveTo(fingerPosition.roundToInt())
                    }

                    val down = awaitFirstDown()
                    down.consume()
                    follow(down.position.x)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            // Following only starts here, so a plain tap glides to its stop
                            dragging = true
                            follow(change.position.x)
                        }
                    } finally {
                        dragging = false
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
            val stopWidth = size.width / (last + 1)
            fun at(stop: Float) = Offset((stop + 0.5f) * stopWidth, center.y)
            drawLine(PixieeColors.Subtle, at(0f), at(last.toFloat()), 4.dp.toPx(), StrokeCap.Round)
            drawLine(PixieeColors.PureWhite, at(0f), at(position), 4.dp.toPx(), StrokeCap.Round)
            for (stop in 0..last) {
                drawCircle(if (stop <= position) PixieeColors.PureWhite else PixieeColors.Muted, 3.dp.toPx(), at(stop.toFloat()))
            }
            drawCircle(PixieeColors.PureWhite, thumbRadius.toPx(), at(position))
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { stop, label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (stop == index) PixieeColors.White else PixieeColors.Muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
