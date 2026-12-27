package me.meraz.pixiee.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object PixieeIcons {
    val Void: ImageVector by lazy {
        ImageVector.Builder("Void", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
                moveTo(4.6f, 12.8f)
                arcTo(7.5f, 7.5f, 0f, false, true, 17.9f, 7.4f)
                moveTo(19.4f, 11.2f)
                arcTo(7.5f, 7.5f, 0f, false, true, 6.1f, 16.6f)
                moveTo(6.5f, 11.1f)
                curveTo(-8f, 21f, 32f, 3f, 17.5f, 12.9f)
            }
        }.build()
    }

    val Search: ImageVector by lazy {
        ImageVector.Builder(
            name = "Search",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, true, 10.99f, 4f)
                close()
                moveTo(20f, 20f)
                lineTo(16.2f, 16.2f)
            }
        }.build()
    }

    val Expand: ImageVector by lazy {
        ImageVector.Builder(
            name = "Expand",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 4f)
                lineTo(20f, 4f)
                lineTo(20f, 10f)
                moveTo(20f, 4f)
                lineTo(13.5f, 10.5f)
                moveTo(10f, 20f)
                lineTo(4f, 20f)
                lineTo(4f, 14f)
                moveTo(4f, 20f)
                lineTo(10.5f, 13.5f)
            }
        }.build()
    }

    val Close: ImageVector by lazy {
        ImageVector.Builder(
            name = "Close",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }.build()
    }

    val Back: ImageVector by lazy {
        ImageVector.Builder(
            name = "Back",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 6f)
                lineTo(9f, 12f)
                lineTo(15f, 18f)
            }
        }.build()
    }

    val Trash: ImageVector by lazy {
        ImageVector.Builder(
            name = "Trash",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f)
                lineTo(20f, 7f)
                moveTo(9f, 7f)
                lineTo(9f, 4.5f)
                lineTo(15f, 4.5f)
                lineTo(15f, 7f)
                moveTo(6.5f, 7f)
                lineTo(7.5f, 19.5f)
                lineTo(16.5f, 19.5f)
                lineTo(17.5f, 7f)
            }
        }.build()
    }

    val Restore: ImageVector by lazy {
        ImageVector.Builder(
            name = "Restore",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 12f)
                arcTo(8f, 8f, 0f, true, true, 12f, 20f)
                moveTo(4f, 6f)
                lineTo(4f, 12f)
                lineTo(10f, 12f)
            }
        }.build()
    }

    val Check: ImageVector by lazy {
        ImageVector.Builder(
            name = "Check",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 12.5f)
                lineTo(9.5f, 17f)
                lineTo(19f, 7.5f)
            }
        }.build()
    }

    val Share: ImageVector by lazy {
        ImageVector.Builder(
            name = "Share",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 15f)
                lineTo(12f, 3.5f)
                moveTo(8f, 7f)
                lineTo(12f, 3f)
                lineTo(16f, 7f)
                moveTo(8f, 10.5f)
                lineTo(6f, 10.5f)
                lineTo(6f, 20f)
                lineTo(18f, 20f)
                lineTo(18f, 10.5f)
                lineTo(16f, 10.5f)
            }
        }.build()
    }

    val Info: ImageVector by lazy {
        ImageVector.Builder(
            name = "Info",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 21f)
                arcTo(9f, 9f, 0f, true, true, 11.99f, 21f)
                close()
                moveTo(12f, 11.5f)
                lineTo(12f, 16.5f)
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(12.9f, 7.5f)
                arcTo(0.9f, 0.9f, 0f, true, true, 11.1f, 7.5f)
                arcTo(0.9f, 0.9f, 0f, true, true, 12.9f, 7.5f)
                close()
            }
        }.build()
    }
    val Device: ImageVector by lazy {
        ImageVector.Builder(
            name = "Device",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8f, 3f)
                lineTo(16f, 3f)
                lineTo(16f, 21f)
                lineTo(8f, 21f)
                close()
                moveTo(11f, 18f)
                lineTo(13f, 18f)
            }
        }.build()
    }

    val SdCard: ImageVector by lazy {
        ImageVector.Builder(
            name = "SdCard",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 3f)
                lineTo(14f, 3f)
                lineTo(18f, 7f)
                lineTo(18f, 21f)
                lineTo(6f, 21f)
                close()
                moveTo(9.5f, 7f)
                lineTo(9.5f, 10.5f)
                moveTo(12f, 7f)
                lineTo(12f, 10.5f)
                moveTo(14.5f, 7f)
                lineTo(14.5f, 10.5f)
            }
        }.build()
    }

    val CoverPhoto: ImageVector by lazy {
        ImageVector.Builder(
            name = "CoverPhoto",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 6f)
                lineTo(20f, 6f)
                lineTo(20f, 18f)
                lineTo(4f, 18f)
                close()
                moveTo(4f, 15f)
                lineTo(9f, 10.5f)
                lineTo(13.5f, 14.5f)
                lineTo(16.5f, 12f)
                lineTo(20f, 15.5f)
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(16.2f, 9.2f)
                arcTo(1.2f, 1.2f, 0f, true, true, 13.8f, 9.2f)
                arcTo(1.2f, 1.2f, 0f, true, true, 16.2f, 9.2f)
                close()
            }
        }.build()
    }

    val EyeOff: ImageVector by lazy {
        ImageVector.Builder(
            name = "EyeOff",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 3f)
                lineTo(21f, 21f)
                moveTo(9.9f, 9.9f)
                arcTo(3f, 3f, 0f, false, false, 14.1f, 14.1f)
                moveTo(10.7f, 5.1f)
                curveTo(11.1f, 5f, 11.6f, 5f, 12f, 5f)
                curveTo(16.5f, 5f, 20.1f, 8.2f, 21.5f, 12f)
                curveTo(21f, 13.4f, 20.1f, 14.8f, 19f, 15.9f)
                moveTo(6.6f, 6.7f)
                curveTo(4.7f, 8f, 3.3f, 9.9f, 2.5f, 12f)
                curveTo(3.9f, 15.8f, 7.5f, 19f, 12f, 19f)
                curveTo(13.6f, 19f, 15.1f, 18.6f, 16.4f, 17.9f)
            }
        }.build()
    }

    val Eye: ImageVector by lazy {
        ImageVector.Builder(
            name = "Eye",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(2.5f, 12f)
                curveTo(3.9f, 8.2f, 7.5f, 5f, 12f, 5f)
                curveTo(16.5f, 5f, 20.1f, 8.2f, 21.5f, 12f)
                curveTo(20.1f, 15.8f, 16.5f, 19f, 12f, 19f)
                curveTo(7.5f, 19f, 3.9f, 15.8f, 2.5f, 12f)
                close()
                moveTo(15f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                arcTo(3f, 3f, 0f, true, true, 15f, 12f)
                close()
            }
        }.build()
    }

    val Pin: ImageVector by lazy {
        ImageVector.Builder(
            name = "Pin",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 17f)
                lineTo(12f, 21.5f)
                moveTo(6.5f, 17f)
                lineTo(17.5f, 17f)
                lineTo(16f, 12.5f)
                lineTo(16f, 7f)
                lineTo(17.5f, 5f)
                lineTo(6.5f, 5f)
                lineTo(8f, 7f)
                lineTo(8f, 12.5f)
                close()
            }
        }.build()
    }

    val Lock: ImageVector by lazy {
        ImageVector.Builder(
            name = "Lock",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 11f)
                lineTo(18f, 11f)
                lineTo(18f, 20f)
                lineTo(6f, 20f)
                close()
                moveTo(8.5f, 11f)
                lineTo(8.5f, 7.5f)
                arcTo(3.5f, 3.5f, 0f, true, true, 15.5f, 7.5f)
                lineTo(15.5f, 11f)
            }
        }.build()
    }

    val Clock: ImageVector by lazy {
        ImageVector.Builder(
            name = "Clock",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                close()
                moveTo(12f, 7.5f)
                lineTo(12f, 12f)
                lineTo(15.5f, 14f)
            }
        }.build()
    }

    val Play: ImageVector by lazy {
        ImageVector.Builder(
            name = "Play",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(8f, 5.5f)
                lineTo(19f, 12f)
                lineTo(8f, 18.5f)
                close()
            }
        }.build()
    }

    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "Pause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(7f, 5f)
                lineTo(10.5f, 5f)
                lineTo(10.5f, 19f)
                lineTo(7f, 19f)
                close()
                moveTo(13.5f, 5f)
                lineTo(17f, 5f)
                lineTo(17f, 19f)
                lineTo(13.5f, 19f)
                close()
            }
        }.build()
    }

    val SeekBack: ImageVector by lazy {
        ImageVector.Builder(
            name = "SeekBack",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(11f, 6f)
                lineTo(5f, 12f)
                lineTo(11f, 18f)
                moveTo(18f, 6f)
                lineTo(12f, 12f)
                lineTo(18f, 18f)
            }
        }.build()
    }

    val SeekForward: ImageVector by lazy {
        ImageVector.Builder(
            name = "SeekForward",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 6f)
                lineTo(12f, 12f)
                lineTo(6f, 18f)
                moveTo(13f, 6f)
                lineTo(19f, 12f)
                lineTo(13f, 18f)
            }
        }.build()
    }

    val VolumeOn: ImageVector by lazy {
        ImageVector.Builder(
            name = "VolumeOn",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 9.5f)
                lineTo(8f, 9.5f)
                lineTo(13f, 5.5f)
                lineTo(13f, 18.5f)
                lineTo(8f, 14.5f)
                lineTo(4f, 14.5f)
                close()
                moveTo(16.5f, 8.5f)
                arcTo(4.5f, 4.5f, 0f, false, true, 16.5f, 15.5f)
                moveTo(19f, 6f)
                arcTo(8f, 8f, 0f, false, true, 19f, 18f)
            }
        }.build()
    }

    val VolumeOff: ImageVector by lazy {
        ImageVector.Builder(
            name = "VolumeOff",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 9.5f)
                lineTo(8f, 9.5f)
                lineTo(13f, 5.5f)
                lineTo(13f, 18.5f)
                lineTo(8f, 14.5f)
                lineTo(4f, 14.5f)
                close()
                moveTo(16.5f, 9.5f)
                lineTo(21f, 14.5f)
                moveTo(21f, 9.5f)
                lineTo(16.5f, 14.5f)
            }
        }.build()
    }
}
