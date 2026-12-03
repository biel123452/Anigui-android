package moe.twicestans.anigui.android.data

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal const val MaxTrackedEpisode = 5000

internal data class WatchBookmark(val episode: Episode, val positionMs: Long)

internal data class WatchTitle(
    val id: String,
    val title: String,
    val total: Int? = null,
    val aniListId: Int? = null,
    val cover: String? = null,
    val folder: String? = null,
    val status: WatchStatus = WatchStatus.Planned,
    val watched: Set<Int> = emptySet(),
    val bookmark: WatchBookmark? = null,
    val updated: Long = 0
) {
    val limit get() = total ?: MaxTrackedEpisode
    val next get() = (1..limit).firstOrNull { it !in watched }

    fun withWatched(episodes: Set<Int>, now: Long): WatchTitle {
        val valid = episodes.filterTo(sortedSetOf()) { it in 1..limit }
        val nextState = when {
            total != null && valid.size == total -> WatchStatus.Completed
            status == WatchStatus.Completed || status == WatchStatus.Planned && valid.isNotEmpty() -> WatchStatus.Watching
            else -> status
        }
        return copy(watched = valid, status = nextState, updated = now,
            bookmark = bookmark?.takeUnless { it.episode.number in valid })
    }

    fun withStatus(value: WatchStatus, now: Long): WatchTitle =
        if (value == WatchStatus.Completed && total != null) withWatched((1..total).toSet(), now)
        else copy(status = value, updated = now, bookmark = bookmark?.takeUnless { value == WatchStatus.Completed })

    fun positionFor(candidate: Episode): Long {
        val point = bookmark ?: return 0
        val matches = when {
            candidate.remotePath != null -> candidate.remotePath == point.episode.remotePath
            candidate.url != null -> candidate.url == point.episode.url
            else -> candidate.number > 0 && candidate.number == point.episode.number &&
                point.episode.remotePath == null && point.episode.url == null
        }
        return if (matches) point.positionMs else 0
    }
}

private val multipleEpisodes = Regex("""(?i)\d\s*(?:[-–~+]|e|&|\ba\b)\s*\d""")
private val otherSeason = Regex("""(?i)(?<![\p{L}\d])s0*[2-9]\d*e\d|(?<![\p{L}\d])s[1-9]\d+e\d""")
private val explicitEpisode = Regex("""(?i)(?<![\p{L}\d])(?:s0*1e|epis[oó]dio\s*|ep[.\s]*|e)(\d{1,4})(?![\p{L}\d])""")
private val filenameEpisode = Regex("""(?:^|\s[-–]\s)(\d{1,4})(?=$|\s|[-–(])""")

internal fun trackedEpisodeNumber(filename: String, total: Int?): Int? {
    val stem = filename.substringBeforeLast('.', filename).replace(Regex("""\[[^]]*]"""), " ").trim()
    val withoutSeasonPrefix = stem.replace(Regex("""(?i)(?<![\p{L}\d])s0*1e(?=\d)"""), "E")
    if (multipleEpisodes.containsMatchIn(withoutSeasonPrefix) || otherSeason.containsMatchIn(stem)) return null
    val explicit = explicitEpisode.findAll(stem).map { it.groupValues[1] }.toList()
    val found = if (explicit.isNotEmpty()) explicit else filenameEpisode.findAll(stem).map { it.groupValues[1] }.toList()
    return found.distinct().singleOrNull()?.toIntOrNull()?.takeIf {
        it in 1..(total ?: MaxTrackedEpisode) && (explicit.isNotEmpty() || it !in 1900..2099)
    }
}

internal class WatchJournal(private val prefs: SharedPreferences) {
    var titles by mutableStateOf(load())
        private set

    fun find(anime: DiscoveryAnime): WatchTitle? = titles.values.firstOrNull { it.aniListId == anime.id }
        ?: titles.values.singleOrNull { it.aniListId == null && anime.aliases.any { alias ->
            animeTitleKey(alias) == animeTitleKey(it.title)
        } }

    fun forPath(path: String): WatchTitle? {
        val normalized = path.trim('/')
        return titles.values.filter { title -> title.folder?.let { normalized == it || normalized.startsWith("$it/") } == true }
            .maxByOrNull { it.folder.orEmpty().length }
    }

    fun save(anime: DiscoveryAnime, label: String, folder: String?): WatchTitle {
        val previous = find(anime)
        val now = System.currentTimeMillis()
        val base = previous ?: WatchTitle("anilist:${anime.id}", label)
        val total = anime.episodes ?: (if (anime.format == "MOVIE") 1 else base.total)
        val bounded = base.watched.filterTo(sortedSetOf()) { it <= (total ?: MaxTrackedEpisode) }
        val entry = base.copy(aniListId = anime.id, cover = anime.cover ?: base.cover, total = total,
            folder = base.folder ?: folder?.trim('/')?.takeIf(String::isNotBlank),
            watched = bounded, updated = now)
        put(entry)
        return entry
    }

    fun saveLegacy(anime: Anime): WatchTitle = titles[anime.id] ?: WatchTitle(
        anime.id, anime.title, anime.episodes, updated = System.currentTimeMillis()
    ).also(::put)

    fun add(title: String, total: Int? = null): WatchTitle {
        val clean = title.trim().take(180)
        val existing = titles.values.firstOrNull { animeTitleKey(it.title) == animeTitleKey(clean) }
        return existing ?: WatchTitle(UUID.randomUUID().toString(), clean, total,
            updated = System.currentTimeMillis()).also(::put)
    }

    fun link(id: String, folder: String) {
        val old = titles[id] ?: return
        val path = folder.trim('/')
        if (path.isNotBlank() && old.folder != path) put(old.copy(folder = path))
    }

    fun setStatus(id: String, state: WatchStatus) {
        titles[id]?.let { put(it.withStatus(state, System.currentTimeMillis())) }
    }

    fun setWatched(id: String, number: Int, watched: Boolean) {
        titles[id]?.let {
            if (number !in 1..it.limit) return
            put(it.withWatched(if (watched) it.watched + number else it.watched - number, System.currentTimeMillis()))
        }
    }

    fun markThrough(id: String, number: Int) {
        titles[id]?.let {
            if (number !in 1..it.limit) return
            put(it.withWatched(it.watched + (1..number), System.currentTimeMillis()))
        }
    }

    fun checkpoint(episode: Episode, positionMs: Long) {
        val entry = titles[episode.animeId] ?: return
        if (positionMs < 1_000 || episode.number in entry.watched || entry.positionFor(episode) == positionMs) return
        val parent = episode.remotePath?.substringBeforeLast('/', "")?.takeIf(String::isNotBlank)
        val newFolder = if (entry.folder == null) parent else entry.folder
        put(entry.copy(status = WatchStatus.Watching, bookmark = WatchBookmark(episode, positionMs),
            folder = newFolder, updated = System.currentTimeMillis()))
    }

    fun finish(episode: Episode) {
        val entry = titles[episode.animeId] ?: return
        val now = System.currentTimeMillis()
        val updated = if (episode.number in 1..entry.limit) {
            entry.copy(status = WatchStatus.Watching).withWatched(entry.watched + episode.number, now)
        } else entry.copy(updated = now)
        val parent = episode.remotePath?.substringBeforeLast('/', "")?.takeIf(String::isNotBlank)
        put(updated.copy(bookmark = updated.bookmark?.takeUnless { entry.positionFor(episode) > 0 },
            folder = entry.folder ?: parent))
    }

    fun remove(id: String) {
        titles = titles - id
        persist()
    }

    // Keep the diary on the phone, but do not reuse a private file reference after changing accounts.
    fun detachAcervo() {
        titles = titles.mapValues { (_, item) ->
            item.copy(folder = null, bookmark = item.bookmark?.takeUnless { it.episode.remotePath != null })
        }
        persist()
    }

    private fun put(title: WatchTitle) {
        titles = titles + (title.id to title)
        persist()
    }

    private fun load(): Map<String, WatchTitle> = runCatching {
        val stored = prefs.getString("watchlist_v2", null)
        if (stored != null) return@runCatching readJournal(JSONArray(stored))
        val legacy = JSONObject(prefs.getString("watchlist", "{}").orEmpty())
        catalog.mapNotNull { anime ->
            val entry = legacy.optJSONObject(anime.id) ?: return@mapNotNull null
            val status = WatchStatus.entries.find { it.name == entry.optString("status") } ?: return@mapNotNull null
            anime.id to migrateWatchTitle(anime, status, entry.optInt("count"))
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun persist() {
        prefs.edit().putString("watchlist_v2", writeJournal(titles.values).toString()).apply()
    }
}

internal fun migrateWatchTitle(anime: Anime, status: WatchStatus, count: Int): WatchTitle =
    WatchTitle(anime.id, anime.title, anime.episodes, status = status,
        watched = (1..count.coerceIn(0, anime.episodes)).toSet())

internal fun readJournal(raw: JSONArray): Map<String, WatchTitle> =
    (0 until raw.length()).mapNotNull { index ->
        val item = raw.optJSONObject(index) ?: return@mapNotNull null
        val id = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
        val title = item.optString("title").takeIf(String::isNotBlank) ?: return@mapNotNull null
        val status = WatchStatus.entries.firstOrNull { it.name == item.optString("status") } ?: WatchStatus.Planned
        val total = item.optInt("total").takeIf { it in 1..MaxTrackedEpisode }
        val checked = item.optJSONArray("watched") ?: JSONArray()
        val bookmark = item.optJSONObject("bookmark")?.let { saved ->
            val label = saved.optString("title").takeIf(String::isNotBlank) ?: return@let null
            val position = saved.optLong("position").takeIf { it > 0L } ?: return@let null
            WatchBookmark(Episode(label, id, saved.optInt("number"), saved.text("url"), saved.text("remotePath")), position)
        }
        id to WatchTitle(id, title, total, item.optInt("anilist").takeIf { it > 0 },
            item.text("cover"), item.text("folder"), status,
            (0 until checked.length()).map { checked.optInt(it) }.filterTo(sortedSetOf()) { it in 1..(total ?: MaxTrackedEpisode) },
            bookmark, item.optLong("updated"))
    }.toMap()

internal fun writeJournal(titles: Collection<WatchTitle>) = JSONArray().apply {
    titles.forEach { title ->
        val entry = JSONObject().put("id", title.id).put("title", title.title).put("total", title.total)
            .put("anilist", title.aniListId).put("cover", title.cover).put("folder", title.folder)
            .put("status", title.status.name).put("watched", JSONArray(title.watched.sorted())).put("updated", title.updated)
        title.bookmark?.let { point ->
            entry.put("bookmark", JSONObject().put("position", point.positionMs).put("title", point.episode.title)
                .put("number", point.episode.number).put("url", point.episode.url).put("remotePath", point.episode.remotePath))
        }
        put(entry)
    }
}

private fun JSONObject.text(key: String): String? = optString(key).takeIf { !isNull(key) && it.isNotBlank() }
