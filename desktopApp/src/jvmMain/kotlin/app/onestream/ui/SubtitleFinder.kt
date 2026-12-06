package app.onestream.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.onestream.player.FoundSub
import app.onestream.player.SubMatch
import app.onestream.player.SubtitleSearch
import app.onestream.plugins.Repositories
import com.lagradost.cloudstream3.SubtitleFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is playing, as far as subtitles care. */
data class SubQuery(val title: String, val season: Int?, val episode: Int?, val isEpisode: Boolean)

/** "Search online" inside the player panel: type a title, pick the match, pick a file. The chosen file goes to [onFound]. */
@Suppress("DEPRECATION")
@Composable
fun SubtitleFinder(query: SubQuery, onFound: (SubtitleFile) -> Unit) {
    val search = remember { SubtitleSearch(Repositories()::fetchRaw) }
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var title by remember(query) { mutableStateOf(SubtitleSearch.cleanTitle(query.title)) }
    var series by remember(query) { mutableStateOf(query.isEpisode) }
    var season by remember(query) { mutableStateOf((query.season ?: 1).toString()) }
    var episode by remember(query) { mutableStateOf((query.episode ?: 1).toString()) }
    var matches by remember(query) { mutableStateOf<List<SubMatch>>(emptyList()) }
    var files by remember(query) { mutableStateOf<List<FoundSub>>(emptyList()) }
    var note by remember(query) { mutableStateOf<String?>(null) }
    var busy by remember(query) { mutableStateOf(false) }

    fun <T> ask(work: () -> List<T>, empty: String, done: (List<T>) -> Unit) = scope.launch {
        busy = true; note = null
        runCatching { withContext(Dispatchers.IO) { work() } }
            .onSuccess { done(it); if (it.isEmpty()) note = empty }
            .onFailure { note = "Search failed: ${it.message ?: it.javaClass.simpleName}" }
        busy = false
    }

    if (!open) {
        GhostButton("Search subtitles online", { open = true }, icon = IconKind.Search)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("The title you search is sent to Cinemeta and OpenSubtitles.", color = Brand.Muted, style = MaterialTheme.typography.labelSmall)
        SearchField(title, { title = it }, "Title or IMDb id (tt…)")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Movie", !series) { series = false; matches = emptyList(); files = emptyList() }
            Chip("Series", series) { series = true; matches = emptyList(); files = emptyList() }
        }
        if (series) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("S", color = Brand.Muted)
            Column(Modifier.width(110.dp)) { SearchField(season, { season = it.filter(Char::isDigit).take(3) }, "Season") }
            Text("E", color = Brand.Muted)
            Column(Modifier.width(120.dp)) { SearchField(episode, { episode = it.filter(Char::isDigit).take(4) }, "Episode") }
        }
        GradientButton(if (busy) "Searching…" else "Find", {
            files = emptyList(); matches = emptyList()
            val t = title; val s = series
            ask({ search.titles(t, s) }, "No title matched") { matches = it }
        }, enabled = !busy && title.isNotBlank(), icon = IconKind.Search)
        note?.let { Text(it, color = Brand.Muted) }
        if (files.isEmpty()) matches.forEach { m ->
            Line("${m.name}  ${m.year}") {
                val s = if (series) season.toIntOrNull() ?: 1 else null
                val e = if (series) episode.toIntOrNull() ?: 1 else null
                ask({ search.files(m.imdbId, s, e) }, "No subtitles for this title") { files = it }
            }
        }
        files.take(40).forEach { f ->
            val language = SubtitleSearch.languageName(f.language)
            Line(listOf(language, f.release).filter { it.isNotBlank() }.joinToString("  ·  ")) {
                onFound(SubtitleFile("$language (online)", f.url))
                note = "Loaded $language"
            }
        }
    }
}

@Composable
private fun Line(text: String, onClick: () -> Unit) = Text(
    text, maxLines = 1, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
        .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 8.dp, vertical = 8.dp),
)
