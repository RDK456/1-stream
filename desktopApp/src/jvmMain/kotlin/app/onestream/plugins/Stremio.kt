package app.onestream.plugins

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.URLEncoder

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.obj(k: String) = this[k] as? JsonObject
private fun JsonObject.arr(k: String) = (this[k] as? JsonArray).orEmpty()
private fun JsonObject.objects(k: String) = arr(k).filterIsInstance<JsonObject>()
private fun strings(a: List<JsonElement>) = a.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
private fun tvType(type: String) = when (type) {
    "movie" -> TvType.Movie
    "anime" -> TvType.Anime
    "tv", "channel" -> TvType.Live
    else -> TvType.TvSeries
}

/**
 * Wraps one Stremio addon (HTTP + JSON, no code is downloaded or run) as a provider.
 * [url] is the manifest URL; [fetch] must enforce HTTPS.
 * Torrent streams (`infoHash`) become magnet links played by Torrents; YouTube and external-page streams are skipped.
 */
class StremioAddon(val url: String, manifestJson: String, private val fetch: (String) -> ByteArray) : MainAPI() {
    private val base = url.substringBefore("/manifest.json").trimEnd('/')
    private val manifest = Json.parseToJsonElement(manifestJson) as JsonObject
    private val catalogs = manifest.objects("catalogs")

    override var name = manifest.str("name") ?: error("Not a Stremio addon: no name")
    override var mainUrl = base
    override var lang = "en"
    override val supportedTypes = strings(manifest.arr("types")).map(::tvType).toSet()

    private fun extras(c: JsonObject) = c.objects("extra").mapNotNull { it.str("name") } + strings(c.arr("extraSupported"))
    private fun required(c: JsonObject) =
        c.objects("extra").filter { (it["isRequired"] as? JsonPrimitive)?.booleanOrNull == true }.mapNotNull { it.str("name") } + strings(c.arr("extraRequired"))

    override val mainPage = catalogs.filter { required(it).isEmpty() }.mapNotNull { c ->
        val type = c.str("type") ?: return@mapNotNull null
        val id = c.str("id") ?: return@mapNotNull null
        MainPageData("${c.str("name") ?: id} · $type", "$type/$id")
    }
    override val hasMainPage = mainPage.isNotEmpty()

    init {
        require("resources" in manifest) { "Not a Stremio addon: no resources" }
        sourcePlugin = "stremio:$url"
    }

    /** Whether this addon declares [resource] for this type and id. */
    fun serves(resource: String, type: String, id: String): Boolean = manifest.arr("resources").any { r ->
        val o = r as? JsonObject
        val n = o?.str("name") ?: (r as? JsonPrimitive)?.contentOrNull
        val types = strings((o?.get("types") ?: manifest["types"]) as? JsonArray ?: emptyList())
        val prefixes = strings((o?.get("idPrefixes") ?: manifest["idPrefixes"]) as? JsonArray ?: emptyList())
        n == resource && type in types && (prefixes.isEmpty() || prefixes.any { id.startsWith(it) })
    }

    private suspend fun json(path: String): JsonObject = withContext(Dispatchers.IO) {
        Json.parseToJsonElement(String(fetch("$base/$path"), Charsets.UTF_8)) as JsonObject
    }

    private fun item(m: JsonObject, fallbackType: String): SearchResponse? {
        val id = m.str("id") ?: return null
        val type = m.str("type") ?: fallbackType
        return newMovieSearchResponse(m.str("name") ?: return null, "$base/meta/${enc(type)}/${enc(id)}.json", tvType(type)) {
            posterUrl = m.str("poster")
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? {
        val (type, id) = request.data.split("/", limit = 2)
        val canSkip = catalogs.any { it.str("type") == type && it.str("id") == id && "skip" in extras(it) }
        if (page > 1 && !canSkip) return newHomePageResponse(request.name, emptyList<SearchResponse>(), false)
        // shortcut: assumes the protocol's usual page size of 100; addons with smaller pages repeat a few titles
        val skip = if (page > 1) "/skip=${(page - 1) * 100}" else ""
        val list = json("catalog/${enc(type)}/${enc(id)}$skip.json").objects("metas").mapNotNull { item(it, type) }
        return newHomePageResponse(request.name, list, canSkip && list.isNotEmpty())
    }

    override suspend fun search(query: String): List<SearchResponse> = coroutineScope {
        catalogs.filter { "search" in extras(it) && required(it).all { r -> r == "search" } }.map { c ->
            async {
                val type = c.str("type") ?: return@async emptyList<SearchResponse>()
                val id = c.str("id") ?: return@async emptyList<SearchResponse>()
                runCatching { json("catalog/${enc(type)}/${enc(id)}/search=${enc(query)}.json").objects("metas").mapNotNull { item(it, type) } }
                    .getOrDefault(emptyList())
            }
        }.awaitAll().flatten().distinctBy { it.url }
    }

    override suspend fun load(url: String): LoadResponse? {
        // Library and history entries keep this URL, so it is only trusted if it belongs to this addon
        if (!url.startsWith("$base/meta/")) return null
        val (type, rawId) = url.removePrefix("$base/meta/").removeSuffix(".json").split("/", limit = 2)
        val meta = json("meta/$type/$rawId.json").obj("meta") ?: return null
        val id = meta.str("id") ?: return null
        val title = meta.str("name") ?: return null
        val videos = meta.objects("videos")
        fun LoadResponse.fill() {
            posterUrl = meta.str("poster")
            backgroundPosterUrl = meta.str("background")
            plot = meta.str("description")
            year = meta.str("releaseInfo")?.take(4)?.toIntOrNull()
            tags = strings(meta.arr("genres"))
        }
        if (type != "series" && videos.isEmpty()) return newMovieLoadResponse(title, url, tvType(type), "$type/$id") { fill() }
        val episodes = videos.mapNotNull { v ->
            val vid = v.str("id") ?: return@mapNotNull null
            newEpisode("$type/$vid", {
                name = v.str("title") ?: v.str("name")
                season = (v["season"] as? JsonPrimitive)?.intOrNull
                episode = (v["episode"] as? JsonPrimitive)?.intOrNull
                posterUrl = v.str("thumbnail")
                description = v.str("overview")
            }, fix = false)
        }.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
        return newTvSeriesLoadResponse(title, url, tvType(type), episodes) { fill() }
    }

    /** Asks every installed addon that streams this title, since catalog addons (e.g. Cinemeta) have no streams of their own. */
    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val (type, id) = data.split("/", limit = 2)
        val addons = APIHolder.allProviders.withLock { APIHolder.allProviders.filterIsInstance<StremioAddon>() }
            .filter { it.serves("stream", type, id) }
        val links = coroutineScope { addons.map { a -> async { runCatching { a.streams(type, id) }.getOrDefault(emptyList()) } }.awaitAll().flatten() }
        links.forEach(callback)
        APIHolder.allProviders.withLock { APIHolder.allProviders.filterIsInstance<StremioAddon>() }
            .filter { it.serves("subtitles", type, id) }
            .forEach { a -> runCatching { a.subtitles(type, id) }.getOrDefault(emptyList()).forEach(subtitleCallback) }
        return links.isNotEmpty()
    }

    private suspend fun subtitles(type: String, id: String): List<SubtitleFile> =
        json("subtitles/${enc(type)}/${enc(id)}.json").objects("subtitles").mapNotNull { s ->
            val link = s.str("url")?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) } ?: return@mapNotNull null
            newSubtitleFile(s.str("lang") ?: "Subtitle", link)
        }

    private suspend fun streams(type: String, id: String): List<ExtractorLink> =
        json("stream/${enc(type)}/${enc(id)}.json").objects("streams").mapNotNull { s ->
            val label = listOfNotNull(s.str("name"), s.str("title") ?: s.str("description")).joinToString(" ").replace('\n', ' ').ifBlank { name }
            s.str("infoHash")?.takeIf { Regex("[0-9a-fA-F]{40}").matches(it) }?.let { hash ->
                val trackers = strings(s.arr("sources")).filter { it.startsWith("tracker:") }.map { it.removePrefix("tracker:") }
                    .filter { Regex("(udp|https?)://.+", RegexOption.IGNORE_CASE).matches(it) }.joinToString("") { "&tr=${enc(it)}" }
                val pick = (s["fileIdx"] as? JsonPrimitive)?.intOrNull?.let { "&so=$it" }.orEmpty()
                val q = Regex("(2160|1440|1080|720|480|360)p").find(label)?.groupValues?.get(1)?.toInt()
                return@mapNotNull newExtractorLink(name, "$label (torrent)", "magnet:?xt=urn:btih:$hash&dn=${enc(label)}$trackers$pick", ExtractorLinkType.MAGNET) { if (q != null) quality = q }
            }
            // Only web URLs reach the player: an addon must not be able to point it at local files or other protocols
            val link = s.str("url")?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) } ?: return@mapNotNull null
            val sent = s.obj("behaviorHints")?.obj("proxyHeaders")?.obj("request")
                ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty()
            newExtractorLink(name, label, link, if (".m3u8" in link) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO) {
                headers = sent
                referer = sent.entries.firstOrNull { it.key.equals("referer", true) }?.value.orEmpty()
                quality = Regex("(2160|1440|1080|720|480|360)p").find(label)?.groupValues?.get(1)?.toInt() ?: quality
            }
        }

    companion object {
        /** `stremio://host/manifest.json` or an https manifest link. */
        fun isAddonUrl(input: String) = input.trim().let { it.startsWith("stremio://", true) || it.substringBefore('?').endsWith("/manifest.json") }
        fun normalize(input: String) = input.trim().replace(Regex("^stremio://", RegexOption.IGNORE_CASE), "https://")

        fun register(addon: StremioAddon) {
            unregister(addon.url)
            // Providers are looked up by name, so it must not collide with a plugin's
            if (APIHolder.getApiFromNameNull(addon.name) != null) addon.name += " (Stremio)"
            APIHolder.allProviders.add(addon)
            APIHolder.addPluginMapping(addon)
        }

        fun unregister(url: String) {
            APIHolder.allProviders.withLock { APIHolder.allProviders.filter { it.sourcePlugin == "stremio:$url" } }.forEach {
                APIHolder.allProviders.remove(it)
                APIHolder.removePluginMapping(it)
            }
        }
    }
}
