package moe.twicestans.anigui.android.data

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class Anime(
    val id: String, val title: String, val genre: String, val format: String, val episodes: Int,
    val quality: String, val score: String, val color: Long, val synopsis: String
) {
    fun episode(number: Int) = Episode("$title · Ep. $number", animeId = id, number = number)
}

internal val catalog = listOf(
    Anime("frieren", "Sousou no Frieren", "Fantasia", "TV", 28, "1080p BD", "9,3", 0xFF0F766E, "Depois de derrotar o Rei Demônio, uma elfa maga parte em uma jornada para entender o tempo e os laços que deixou para trás."),
    Anime("lain", "Serial Experiments Lain", "Psicológico", "TV", 13, "1080p BD", "8,9", 0xFF4C1D95, "Lain descobre a Wired, uma rede em que a fronteira entre consciência e mundo digital começa a desaparecer."),
    Anime("aot", "Shingeki no Kyojin", "Ação", "TV", 25, "1080p BD", "9,1", 0xFF7F1D1D, "Protegida por muralhas, a humanidade enfrenta titãs e os segredos por trás deles."),
    Anime("kimetsu", "Kimetsu no Yaiba", "Ação", "TV", 26, "1080p BD", "8,7", 0xFF115E59, "Tanjiro se torna caçador de onis para proteger sua irmã Nezuko."),
    Anime("chihiro", "A Viagem de Chihiro", "Filmes", "Filme", 1, "4K HDR", "9,2", 0xFF9A3412, "Chihiro trabalha em uma casa de banhos no mundo dos espíritos para salvar seus pais."),
    Anime("edgerunners", "Cyberpunk: Edgerunners", "Sci-Fi", "ONA", 10, "1080p WEB", "8,8", 0xFF9D174D, "Nas ruas de Night City, um jovem se torna um mercenário cibernético."),
    Anime("bebop", "Cowboy Bebop", "Sci-Fi", "TV", 26, "1080p BD", "9,0", 0xFF1D4ED8, "Caçadores de recompensas atravessam o sistema solar ao som de jazz e reencontram seu passado."),
    Anime("vinland", "Vinland Saga", "Ação", "TV", 24, "720p", "8,9", 0xFF334155, "Nas guerras vikings, Thorfinn busca vingança e descobre o que significa ser um guerreiro.")
)

internal enum class WatchStatus(val label: String) {
    Watching("Assistindo"), Planned("Planejo assistir"), Completed("Concluídos"), Paused("Pausados")
}

internal data class Episode(
    val title: String, val animeId: String? = null, val number: Int = 0,
    val url: String? = null, val remotePath: String? = null
)
internal data class Playlist(val id: String, val name: String, val episodes: List<Episode> = emptyList())

internal class LocalLibrary(private val prefs: SharedPreferences) {
    var playlists by mutableStateOf(readPlaylists())
        private set

    fun createPlaylist(name: String, episodes: List<Episode> = emptyList()) {
        playlists = playlists + Playlist(UUID.randomUUID().toString(), name, episodes)
        persistPlaylists()
    }

    fun addEpisode(id: String, episode: Episode) = updatePlaylist(id) { it.copy(episodes = it.episodes + episode) }
    fun removeEpisode(id: String, index: Int) = updatePlaylist(id) { playlist ->
        playlist.copy(episodes = playlist.episodes.filterIndexed { i, _ -> i != index })
    }
    fun renamePlaylist(id: String, name: String) = updatePlaylist(id) { it.copy(name = name) }
    fun deletePlaylist(id: String) {
        playlists = playlists.filterNot { it.id == id }
        persistPlaylists()
    }

    private fun updatePlaylist(id: String, update: (Playlist) -> Playlist) {
        playlists = playlists.map { if (it.id == id) update(it) else it }
        persistPlaylists()
    }

    private fun readPlaylists() = runCatching {
        val json = JSONArray(prefs.getString("playlists", "[]") ?: "[]")
        json.objects().map { item ->
            Playlist(item.getString("id"), item.getString("name"), item.getJSONArray("episodes").objects().map {
                Episode(it.getString("title"), it.optionalString("anime"), it.optInt("number"),
                    it.optionalString("url"), it.optionalString("remotePath"))
            })
        }
    }.getOrDefault(emptyList())

    private fun persistPlaylists() {
        val json = JSONArray()
        playlists.forEach { playlist ->
            val episodes = JSONArray()
            playlist.episodes.forEach {
                episodes.put(JSONObject().put("title", it.title).put("anime", it.animeId)
                    .put("number", it.number).put("url", it.url).put("remotePath", it.remotePath))
            }
            json.put(JSONObject().put("id", playlist.id).put("name", playlist.name).put("episodes", episodes))
        }
        prefs.edit().putString("playlists", json.toString()).apply()
    }
}

private fun JSONArray.objects() = (0 until length()).mapNotNull(::optJSONObject)
private fun JSONObject.optionalString(key: String) = if (isNull(key)) null else optString(key)

/** Keep URLs supplied outside the authenticated acervo on HTTPS and reject embedded credentials. */
internal fun mediaUrl(input: String): HttpUrl? = input.trim().toHttpUrlOrNull()
    ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }

internal fun bridgeUrl(input: String): HttpUrl? = mediaUrl(input)
    ?.takeIf { it.query == null && it.fragment == null }

internal fun episodeUrl(base: HttpUrl, episode: Episode): HttpUrl? {
    val id = episode.animeId ?: return null
    return base.newBuilder().apply {
        if (base.pathSegments.lastOrNull() == "") removePathSegment(base.pathSize - 1)
        addPathSegment("stream")
        addPathSegment(id)
        addPathSegment("${episode.number}.mp4")
    }.build()
}

internal object M3u {
    const val MaxBytes = 1024 * 1024
    private const val MaxEntries = 1_000

    fun read(text: String): List<Episode> {
        val lines = text.removePrefix("\uFEFF").lineSequence()
        val result = mutableListOf<Episode>()
        var title: String? = null
        for (raw in lines) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-", ignoreCase = true) ->
                    throw IllegalArgumentException("Este arquivo é um manifesto HLS. Abra a URL dele no Player.")
                line.startsWith("#EXTINF:", ignoreCase = true) -> title = line.substringAfter(',', "").trim()
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    mediaUrl(line)?.let { url ->
                        require(result.size < MaxEntries) { "A playlist pode ter até $MaxEntries faixas." }
                        result += Episode(title?.takeIf { it.isNotBlank() } ?: url.pathSegments.last().ifBlank { url.host }, url = url.toString())
                    }
                    title = null
                }
            }
        }
        require(result.isNotEmpty()) { "Nenhuma faixa com URL HTTPS foi encontrada." }
        return result
    }

    fun write(playlist: Playlist, base: HttpUrl?): Pair<String, Int> {
        val links = playlist.episodes.mapNotNull { episode ->
            val url = episode.url?.let(::mediaUrl) ?: base?.let { episodeUrl(it, episode) }
            url?.let { episode.title.replace(Regex("[\\p{Cntrl}\\u2028\\u2029]"), " ") to it }
        }
        val text = buildString {
            appendLine("#EXTM3U")
            links.forEach { (title, url) ->
                appendLine("#EXTINF:-1,$title")
                appendLine(url)
            }
        }
        return text to links.size
    }
}
