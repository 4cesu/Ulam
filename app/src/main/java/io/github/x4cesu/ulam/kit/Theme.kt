package io.github.x4cesu.ulam.kit

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.x4cesu.ulam.Brand
import io.github.x4cesu.ulam.R

/** The approved look. Values come from design/DESIGN.md and live in Brand.kt. */
@Immutable
data class AppColors(
    val background: Color,
    val bar: Color,
    val ink: Color,
    val soft: Color,
    val line: Color,
    val main: Color,
    val onMain: Color,
    val highlight: Color,
    val bad: Color,
)

private val LocalColors = staticCompositionLocalOf { Brand.light }

val colors: AppColors @Composable get() = LocalColors.current
val type: Typography @Composable get() = MaterialTheme.typography

@OptIn(ExperimentalTextApi::class)
private val AppFont = FontFamily(
    listOf(400, 650, 700, 800).map { weight ->
        Font(R.font.app_font, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", 20f)))
    },
)

private fun style(size: Double, line: Int, weight: Int) = TextStyle(
    fontFamily = AppFont, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight),
    // Digits line up in columns.
    fontFeatureSettings = "tnum",
    letterSpacing = if (weight == 800) (-0.01).em else 0.em,
)

private val AppType = Typography(
    displayLarge = style(60.0, 66, 800),
    displayMedium = style(48.0, 54, 800),
    displaySmall = style(38.0, 44, 800),
    headlineLarge = style(26.0, 31, 800),
    headlineMedium = style(26.0, 31, 800),
    headlineSmall = style(24.0, 30, 700),
    titleLarge = style(17.0, 23, 700),
    titleMedium = style(16.0, 22, 650),
    titleSmall = style(14.0, 19, 650),
    bodyLarge = style(16.0, 22, 400),
    bodyMedium = style(14.0, 19, 400),
    bodySmall = style(14.0, 19, 400),
    labelLarge = style(15.0, 20, 650),
    labelMedium = style(12.5, 16, 650),
    labelSmall = style(12.5, 16, 400),
)

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) Brand.dark else Brand.light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.main, onPrimary = c.onMain, primaryContainer = c.main, onPrimaryContainer = c.onMain,
        secondary = c.main, onSecondary = c.onMain, secondaryContainer = c.line, onSecondaryContainer = c.ink,
        tertiary = c.main, onTertiary = c.onMain, tertiaryContainer = c.main, onTertiaryContainer = c.onMain,
        background = c.background, onBackground = c.ink, surface = c.bar, onSurface = c.ink,
        surfaceVariant = c.line, onSurfaceVariant = c.soft, surfaceTint = c.bar,
        surfaceContainerLowest = c.bar, surfaceContainerLow = c.bar, surfaceContainer = c.bar,
        surfaceContainerHigh = c.bar, surfaceContainerHighest = c.bar,
        outline = c.soft, outlineVariant = c.line, error = c.bad, onError = c.bar,
        inverseSurface = c.ink, inverseOnSurface = c.background, inversePrimary = if (dark) Brand.light.main else Brand.dark.main,
    )
    CompositionLocalProvider(LocalColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = AppType, content = content)
    }
}
