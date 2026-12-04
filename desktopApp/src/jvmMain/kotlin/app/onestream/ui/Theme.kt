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

/** "Screening room": blue-black surfaces so artwork supplies the colour, warm gold as the one accent. */
object Brand {
    /** The one accent: progress, selection, badges. Text on it is [Ink]. */
    val Signal = Color(0xFFF0B552)
    val Emerald = Color(0xFF4CCB8A)
    val Amber = Color(0xFFF0B552)
    val Rose = Color(0xFFFF6B6B)

    /** App background. */
    val Ink = Color(0xFF07090D)
    val Rail = Color(0xFF0A0D12)
    val Accent = Signal
    /** Cards and dialogs. */
    val Panel = Color(0xFF12161E)
    val PanelHi = Color(0xFF1C222D)
    /** Inset area inside a plate ("well"). */
    val Well = Color(0xFF0D1117)
    val Line = Color(0xFF2A313E)
    val Muted = Color(0xFFA3ABBA)
    val Text = Color(0xFFF4F5F7)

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
    copy(
        headlineSmall = headlineSmall.copy(letterSpacing = (-0.02).em),
        titleLarge = titleLarge.copy(letterSpacing = (-0.015).em),
        titleMedium = titleMedium.copy(letterSpacing = (-0.005).em),
    )
}

@Composable
fun OneStreamTheme(reduceMotion: Boolean = false, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = scheme, typography = type) {
        CompositionLocalProvider(LocalReduceMotion provides reduceMotion, content = content)
    }
