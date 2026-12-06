package app.onestream.player

import com.frostwire.jlibtorrent.SessionManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorrentsTest {
    @Test fun magnetDetection() {
        assertTrue(Torrents.isMagnet("magnet:?xt=urn:btih:abc"))
        assertFalse(Torrents.isMagnet("https://x/magnet:?"))
    }

    /** The bundled native library loads and the engine starts (no network needed). */
    @Test fun engineStarts() {
        Torrents.prepareNative()
        val sm = SessionManager()
        sm.start()
        try { assertTrue(sm.isRunning) } finally { sm.stop() }
        assertEquals(false, sm.isRunning)
    }
}
