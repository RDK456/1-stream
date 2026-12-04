package app.onestream.ui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Grab a row with the mouse and throw it. Clicks on posters still work: a drag only starts past the touch slop. */
@Composable
fun Modifier.dragScroll(state: LazyListState): Modifier {
    val scope = rememberCoroutineScope()
    return pointerInput(state) {
        val velocity = VelocityTracker()
        var fling: Job? = null
        detectHorizontalDragGestures(
            onDragStart = { fling?.cancel(); velocity.resetTracking() },
            onDragEnd = {
                val v = -velocity.calculateVelocity().x
                fling = scope.launch {
                    var last = 0f
                    AnimationState(0f, v).animateDecay(exponentialDecay(frictionMultiplier = 1.6f)) {
                        val step = value - last
                        last = value
                        if (state.dispatchRawDelta(step) == 0f && step != 0f) cancelAnimation()
                    }
                }
            },
        ) { change, dx ->
            change.consume()
            velocity.addPosition(change.uptimeMillis, change.position)
            state.dispatchRawDelta(-dx)
        }
    }
}

/** Swipe sideways: [onSwipe] gets +1 for "next" (dragged left) and -1 for "previous". */
@Composable
fun Modifier.swipe(onSwipe: (Int) -> Unit): Modifier {
    val action by rememberUpdatedState(onSwipe)
    return pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = { if (abs(total) > 60f) action(if (total < 0) 1 else -1) },
        ) { change, dx -> change.consume(); total += dx }
    }
}

/** A button that gives under the finger. Pass the same [source] to its clickable. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val s by animateFloatAsState(if (pressed && !reduce) 0.95f else 1f, Motion.snappy())
    return graphicsLayer { scaleX = s; scaleY = s }
}
