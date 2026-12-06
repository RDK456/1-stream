package app.onestream.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/** "Ember": warm charcoal surfaces and cream text so artwork supplies the colour, one vermilion accent. */
object Brand {
    /** The one accent: progress, selection, badges. Text on it is [Ink]. */
    val Signal = Color(0xFFFF5C39)
    val Emerald = Color(0xFF4CCB8A)
    val Amber = Color(0xFFFFB347)
    val Rose = Color(0xFFFF6B6B)

    /** App background. */
    val Ink = Color(0xFF0C0909)
    val Rail = Color(0xFF120D0D)
    val Accent = Signal
    /** Cards and dialogs. */
    val Panel = Color(0xFF181212)
    val PanelHi = Color(0xFF261C1B)
    /** Inset area inside a plate ("well"). */
    val Well = Color(0xFF110C0C)
    val Line = Color(0xFF372B2A)
    val Muted = Color(0xFFB8A9A4)
    val Text = Color(0xFFFBF4EE)

    val Gradient = Brush.linearGradient(listOf(Signal, Signal))
    val GradientH = Brush.horizontalGradient(listOf(Signal, Signal))
}

/** Page side margin, scaled from the window width (set once in App). */
val LocalSide = androidx.compose.runtime.compositionLocalOf { 48.dp }
/** True in narrow windows, where screens drop secondary buttons and stack their content. */
val LocalCompact = androidx.compose.runtime.compositionLocalOf { false }

private val scheme = darkColorScheme(
    primary = Brand.Signal,
    onPrimary = Brand.Ink,
    secondary = Brand.Signal,
    background = Brand.Ink,
    onBackground = Brand.Text,
    surface = Brand.Panel,
    onSurface = Brand.Text,
    surfaceVariant = Brand.PanelHi,
    onSurfaceVariant = Brand.Muted,
    error = Brand.Rose,
    outline = Brand.Line,
)

private val type = Typography().run {
    val serif = androidx.compose.ui.text.font.FontFamily.Serif
    copy(
        displayLarge = displayLarge.copy(fontFamily = serif), displayMedium = displayMedium.copy(fontFamily = serif), displaySmall = displaySmall.copy(fontFamily = serif),
        headlineLarge = headlineLarge.copy(fontFamily = serif), headlineMedium = headlineMedium.copy(fontFamily = serif),
        headlineSmall = headlineSmall.copy(fontFamily = serif, letterSpacing = (-0.02).em),
        titleLarge = titleLarge.copy(fontFamily = serif, letterSpacing = (-0.015).em),
        titleMedium = titleMedium.copy(letterSpacing = (-0.005).em),
    )
}

@Composable
fun OneStreamTheme(reduceMotion: Boolean = false, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = scheme, typography = type) {
        CompositionLocalProvider(LocalReduceMotion provides reduceMotion, content = content)
    }
