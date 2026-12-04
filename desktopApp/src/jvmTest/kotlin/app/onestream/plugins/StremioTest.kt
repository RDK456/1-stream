package app.onestream.plugins

import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StremioTest {
    private val pages = mapOf(
        "manifest.json" to """{"name":"Fake","types":["series"],"resources":["catalog","meta",{"name":"stream","types":["series"],"idPrefixes":["tt"]}],
            "catalogs":[{"type":"series","id":"top","extra":[{"name":"search"}]}]}""",
        "catalog/series/top/search=a%20b.json" to """{"metas":[{"id":"tt1","type":"series","name":"Show"}]}""",
        "meta/series/tt1.json" to """{"meta":{"id":"tt1","name":"Show","videos":[{"id":"tt1:1:2","season":1,"episode":2},{"id":"tt1:1:1","season":1,"episode":1}]}}""",
        "stream/series/tt1%3A1%3A1.json" to """{"streams":[{"url":"https://v.example/a.m3u8","title":"1080p"},{"url":"file:///c:/x"},{"infoHash":"abc"}]}""",
    )
    private val fetch = { u: String -> pages.getValue(u.removePrefix("https://a.example/")).toByteArray() }

    @Test
    fun searchLoadAndStreamsKeepOnlyWebLinks() = runTest {
        val addon = StremioAddon("https://a.example/manifest.json", pages.getValue("manifest.json"), fetch)
        StremioAddon.register(addon)
        try {
            val hit = addon.search("a b").single()
            val show = addon.load(hit.url) as TvSeriesLoadResponse
            assertEquals(listOf(1, 2), show.episodes.map { it.episode })
            val links = mutableListOf<ExtractorLink>()
            assertTrue(addon.loadLinks(show.episodes.first().data, false, {}, { links += it }))
            assertEquals("https://v.example/a.m3u8", links.single().url)
            assertEquals(1080, links.single().quality)
        } finally { StremioAddon.unregister(addon.url) }
    }
}
