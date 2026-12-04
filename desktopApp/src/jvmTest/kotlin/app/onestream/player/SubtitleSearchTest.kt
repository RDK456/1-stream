package app.onestream.player

import kotlin.test.Test
import kotlin.test.assertEquals

class SubtitleSearchTest {
    private val asked = mutableListOf<String>()
    private val search = SubtitleSearch { url ->
        asked += url
        (if ("cinemeta" in url) """{"metas":[{"id":"tt1","name":"Show","releaseInfo":"2020"},{"id":"kitsu:1","name":"Other"}]}"""
        else """{"subtitles":[{"lang":"fre","url":"https://s.example/f"},{"lang":"eng","url":"https://s.example/e"},{"lang":"eng","url":"file:///c:/x"}]}""").toByteArray()
    }

    @Test
    fun findsTitlesThenWebSubtitlesWithPreferredLanguageFirst() {
        assertEquals(listOf("tt1"), search.titles("a b", series = true).map { it.imdbId })
        assertEquals(listOf("fre", "eng"), search.files("tt1", 1, 2, preferred = "fre").map { it.language })
        assertEquals(
            listOf("https://v3-cinemeta.strem.io/catalog/series/top/search=a%20b.json", "https://opensubtitles-v3.strem.io/subtitles/series/tt1:1:2.json"),
            asked,
        )
        assertEquals("tt1727587", search.titles(" tt1727587 ", series = false).single().imdbId)
        assertEquals(2, asked.size)
        assertEquals("Sintel", SubtitleSearch.cleanTitle("Sintel (Trailer) [1080p]"))
        assertEquals("English", SubtitleSearch.languageName("eng"))
    }
}
