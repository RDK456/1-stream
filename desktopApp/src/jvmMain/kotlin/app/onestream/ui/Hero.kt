package app.onestream.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * The art behind a featured title. Posters are small and tall, so instead of stretching one across the window it
 * lights the room (blurred, full width) and stands sharp on the right, leaning toward the pointer.
 * A real wide [backdropUrl] is shown as it is, drifting slowly.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HeroArt(posterUrl: String?, backdropUrl: String? = null) {
    val reduce = LocalReduceMotion.current
    val compact = LocalCompact.current
    val side = LocalSide.current
    val drift = remember(posterUrl, backdropUrl) { Animatable(0f) }
    LaunchedEffect(posterUrl, backdropUrl) { if (!reduce) drift.animateTo(1f, tween(9000, easing = LinearEasing)) }
    var pointer by remember { mutableStateOf(Offset.Zero) } // -1..1 from the centre
    var width by remember { mutableStateOf(1f) }
    var height by remember { mutableStateOf(1f) }
    val tiltX by animateFloatAsState(if (reduce) 0f else pointer.x, Motion.gentle())
    val tiltY by animateFloatAsState(if (reduce) 0f else pointer.y, Motion.gentle())

    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { width = it.width.toFloat(); height = it.height.toFloat() }
            .onPointerEvent(PointerEventType.Move) { e ->
                val p = e.changes.first().position
                pointer = Offset((p.x / width * 2f - 1f).coerceIn(-1f, 1f), (p.y / height * 2f - 1f).coerceIn(-1f, 1f))
            }
            .onPointerEvent(PointerEventType.Exit) { pointer = Offset.Zero },
    ) {
        if (backdropUrl != null) AsyncImage(
            backdropUrl, null,
            Modifier.fillMaxSize().graphicsLayer { val k = 1f + 0.07f * drift.value; scaleX = k; scaleY = k },
            contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
        ) else if (posterUrl != null) AsyncImage(
            posterUrl, null, Modifier.fillMaxSize().blur(70.dp).graphicsLayer { alpha = 0.95f }, contentScale = ContentScale.Crop,
        )
        // Scrims only: they keep the title readable over any artwork
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Brand.Ink.copy(alpha = 0.95f), 0.38f to Brand.Ink.copy(alpha = 0.55f), 0.75f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.62f to Color.Transparent, 1f to Brand.Ink)))
        if (backdropUrl == null && posterUrl != null && !compact) AsyncImage(
            posterUrl, null,
            Modifier.align(Alignment.CenterEnd).padding(end = side * 1.6f, top = 28.dp, bottom = 44.dp).fillMaxHeight().aspectRatio(2f / 3f, matchHeightConstraintsFirst = true)
                .graphicsLayer {
                    rotationY = tiltX * 7f
                    rotationX = -tiltY * 5f
                    translationY = -10f * drift.value
                    cameraDistance = 14f * density
                }
                .clip(RoundedCornerShape(18.dp)),
            contentScale = ContentScale.Crop,
        )
    }
}
