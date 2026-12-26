package me.meraz.pixiee.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import me.meraz.pixiee.R

val OutfitFontFamily = FontFamily(
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
    Font(R.font.outfit_bold, FontWeight.Bold)
)

object PixieeColors {
    val Black = Color(0xFF0A0A0A)
    val Surface = Color(0xFF141414)
    val SurfaceElevated = Color(0xFF1E1E1E)
    val PillDark = Color(0xEB181818)
    val White = Color(0xFFFAFAFA)
    val PureWhite = Color(0xFFFFFFFF)
    val Muted = Color(0xFF8E8E93)
    val Subtle = Color(0xFF2C2C2E)
}

private val MonochromeColorScheme = darkColorScheme(
    primary = PixieeColors.PureWhite,
    onPrimary = PixieeColors.Black,
    secondary = PixieeColors.White,
    onSecondary = PixieeColors.Black,
    background = PixieeColors.Black,
    onBackground = PixieeColors.White,
    surface = PixieeColors.Surface,
    onSurface = PixieeColors.White,
    surfaceVariant = PixieeColors.SurfaceElevated,
    onSurfaceVariant = PixieeColors.Muted
)

val PixieeTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun PixieeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MonochromeColorScheme,
        typography = PixieeTypography,
        content = content
    )
}
