package app.onestream

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.onestream.ui.dragScroll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GestureTest {
    @Test
    fun rowsCanBeDraggedAndStillClicked() {
        val state = LazyListState()
        var clicks = 0
        val scene = ImageComposeScene(400, 100, Density(1f)) {
            LazyRow(Modifier.dragScroll(state), state = state) { items(40) { Box(Modifier.size(100.dp).clickable { clicks++ }) } }
        }
        var t = 0L
        fun frame() { t += 16; scene.render(t * 1_000_000) }
        fun send(type: PointerEventType, x: Float) { scene.sendPointerEvent(type, Offset(x, 50f), timeMillis = t); frame() }
        try {
            frame()
            send(PointerEventType.Press, 50f); send(PointerEventType.Release, 50f)
            assertEquals(1, clicks)
            send(PointerEventType.Press, 350f)
            for (x in listOf(300f, 220f, 140f, 60f)) send(PointerEventType.Move, x)
            send(PointerEventType.Release, 60f)
            repeat(5) { frame() }
            assertTrue(state.firstVisibleItemIndex >= 2, "dragging should scroll, at ${state.firstVisibleItemIndex}")
            assertEquals(1, clicks, "a drag is not a click")
        } finally { scene.close() }
    }
}
