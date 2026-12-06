package app.onestream

import app.onestream.plugins.SiteCheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SiteCheckTest {
    @Test fun detectsChallenge() {
        assertTrue(SiteCheck.isChallenge(403, "challenge", null))
        assertTrue(SiteCheck.isChallenge(503, null, "cloudflare"))
        assertFalse(SiteCheck.isChallenge(403, null, "nginx"))
        assertFalse(SiteCheck.isChallenge(200, null, "cloudflare"))
    }

    @Test fun cookieHeader() {
        assertEquals("cf_clearance=abc", SiteCheck.cookieHeader(" abc "))
        assertEquals("a=1; b=2", SiteCheck.cookieHeader("a=1; b=2"))
        assertNull(SiteCheck.cookieHeader("x\r\nEvil: 1"))
        assertNull(SiteCheck.cookieHeader("  "))
    }
}
