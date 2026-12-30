package app.hatch.core.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object HatchFonts {
    val mono = FontFamily(
        Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
        Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
    )
    val display = FontFamily(
        Font(R.font.space_grotesk_medium, FontWeight.Medium),
        Font(R.font.space_grotesk_bold, FontWeight.Bold),
    )
}

val LocalHatchPalette = staticCompositionLocalOf { HatchPalette.of(ThemeId.DEFAULT) }

object Hatch {
    val palette: HatchPalette
        @Composable @ReadOnlyComposable get() = LocalHatchPalette.current
}

@Composable
fun HatchTheme(theme: ThemeId, content: @Composable () -> Unit) {
    val p = HatchPalette.of(theme)
    CompositionLocalProvider(LocalHatchPalette provides p) {
        MaterialTheme(colorScheme = colorsFor(p), typography = TYPOGRAPHY, shapes = SHAPES, content = content)
    }
}

private fun colorsFor(p: HatchPalette) = darkColorScheme(
    primary = p.accent,
    onPrimary = p.onAccent,
    primaryContainer = p.accent.copy(alpha = 0.16f).compositeOver(Color.Black),
    onPrimaryContainer = p.accent,
    inversePrimary = p.accent,
    secondary = p.secondary,
    onSecondary = Color.Black,
    secondaryContainer = p.secondary.copy(alpha = 0.16f).compositeOver(Color.Black),
    onSecondaryContainer = p.secondary,
    tertiary = p.warning,
    onTertiary = Color.Black,
    tertiaryContainer = p.warning.copy(alpha = 0.16f).compositeOver(Color.Black),
    onTertiaryContainer = p.warning,
    background = p.background,
    onBackground = p.text,
    surface = p.background,
    onSurface = p.text,
    surfaceVariant = p.surfaceHigh,
    onSurfaceVariant = p.textMuted,
    surfaceTint = Color.Transparent,
    inverseSurface = p.text,
    inverseOnSurface = Color.Black,
    error = p.danger,
    onError = Color.Black,
    errorContainer = p.danger.copy(alpha = 0.16f).compositeOver(Color.Black),
    onErrorContainer = p.danger,
    outline = p.outline,
    outlineVariant = p.hairline,
    scrim = Color.Black,
    surfaceBright = p.surfaceHighest,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = p.surface,
    surfaceContainer = p.surface,
    surfaceContainerHigh = p.surfaceHigh,
    surfaceContainerHighest = p.surfaceHighest,
)

private fun display(size: Int, weight: FontWeight = FontWeight.Bold, line: Int = size + 6) =
    TextStyle(fontFamily = HatchFonts.display, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.2).sp)

private fun mono(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = size + 7) =
    TextStyle(fontFamily = HatchFonts.mono, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

/** Space Grotesk for titles, JetBrains Mono for everything you read or copy. */
private val TYPOGRAPHY = Typography(
    displayLarge = display(52), displayMedium = display(42), displaySmall = display(34),
    headlineLarge = display(30), headlineMedium = display(26), headlineSmall = display(22),
    titleLarge = display(22), titleMedium = display(17), titleSmall = display(15, FontWeight.Medium),
    bodyLarge = mono(15), bodyMedium = mono(13), bodySmall = mono(12),
    labelLarge = mono(14, FontWeight.Medium), labelMedium = mono(12, FontWeight.Medium), labelSmall = mono(11, FontWeight.Medium),
)

private val SHAPES = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)
