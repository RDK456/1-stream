package app.onestream.player

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLEncoder
import java.util.Locale

/** A title the subtitle service knows, to pick the right one before listing files. */
data class SubMatch(val imdbId: String, val name: String, val year: String)

data class FoundSub(val language: String, val url: String, val release: String)

/**
 * Keyless online subtitles: Cinemeta turns a typed title into an IMDb id, the OpenSubtitles addon lists files for it.
 * Both are plain HTTPS JSON. Only what the user searches for is sent. [fetch] must enforce HTTPS.
 */
class SubtitleSearch(private val fetch: (String) -> ByteArray) {
    private fun list(url: String, key: String): List<JsonObject> =
        ((Json.parseToJsonElement(String(fetch(url), Charsets.UTF_8)) as? JsonObject)?.get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

    fun titles(query: String, series: Boolean): List<SubMatch> {
        // The title search misses some films, so an IMDb id can be typed instead
        val typed = query.trim()
        if (typed.matches(Regex("""tt\d{5,}"""))) return listOf(SubMatch(typed, typed, ""))
        val q = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        return list("https://v3-cinemeta.strem.io/catalog/${if (series) "series" else "movie"}/top/search=$q.json", "metas").mapNotNull { m ->
            val id = m.str("id")?.takeIf { it.matches(Regex("tt\\d+")) } ?: return@mapNotNull null
            SubMatch(id, m.str("name") ?: return@mapNotNull null, m.str("releaseInfo").orEmpty())
        }.take(6)
    }

    /** Files for one title, [season]/[episode] set for series. The preferred language comes first. */
    fun files(imdbId: String, season: Int?, episode: Int?, preferred: String = Locale.getDefault().isO3Language): List<FoundSub> {
        val path = if (season != null && episode != null) "series/$imdbId:$season:$episode" else "movie/$imdbId"
        return list("https://opensubtitles-v3.strem.io/subtitles/$path.json", "subtitles").mapNotNull { s ->
            // Only web links reach the player
            val url = s.str("url")?.takeIf { it.startsWith("https://", true) } ?: return@mapNotNull null
            FoundSub(s.str("lang") ?: "und", url, s.str("movieReleaseName") ?: s.str("subtitleFileName") ?: "")
        }.sortedWith(compareBy({ it.language != preferred }, { it.language != "eng" }, { languageName(it.language) }))
    }

    companion object {
        /** Drops "(2010)", "[1080p]" and the like, which the title search would not match. */
        fun cleanTitle(title: String) = title.replace(Regex("""\s*[\(\[][^\)\]]*[\)\]]"""), "").trim().ifEmpty { title.trim() }

        private val names by lazy {
            Locale.getISOLanguages().associate { Locale.forLanguageTag(it).let { l -> l.isO3Language to l.getDisplayLanguage(Locale.ENGLISH) } }
        }
        fun languageName(code: String) = names[code] ?: code
    }
}
