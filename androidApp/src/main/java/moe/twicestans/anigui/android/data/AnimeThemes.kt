package moe.twicestans.anigui.android.data

import moe.twicestans.lumetela.preview.isAnimeThemeVideo
import moe.twicestans.lumetela.preview.isAnimeThemeAudio
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

internal data class AnimeThemeClip(val type: String, val sequence: Int, val url: String, val audioUrl: String? = null) {
    val label: String get() = (if (type == "OP") "Abertura" else "Encerramento") + " $sequence"
}

internal class AnimeThemesApi(private val client: OkHttpClient = publicAnimeClient) {
    suspend fun clips(anime: DiscoveryAnime): List<AnimeThemeClip> {
        val idRef = "\$id"
        val query = """
            query($idRef: [Int!]) {
              filterAnimeByExternalSite(site: ANILIST, id: $idRef) {
                title { romaji }
                themes { type sequence entries { nsfw spoiler videos { nodes { link resolution size audio { link } } } } }
              }
            }
        """.trimIndent()
        val body = JSONObject().put("query", query).put("variables", JSONObject().put("id", JSONArray(listOf(anime.id))))
        val request = Request.Builder().url("https://rs.animethemes.moe/graphql")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        val json = JSONObject(client.readPublic(request, 1024 * 1024).toString(Charsets.UTF_8))
        return parseAnimeThemeClips(json, anime)
    }
}

internal fun parseAnimeThemeClips(json: JSONObject, anime: DiscoveryAnime): List<AnimeThemeClip> {
    val titles = json.optJSONObject("data")?.optJSONArray("filterAnimeByExternalSite")
        ?: throw IOException("O AnimeThemes não retornou os vídeos.")
    val candidates = titles.objects(16)
    val title = candidates.singleOrNull { row ->
        val name = row.optJSONObject("title")?.optString("romaji").orEmpty()
        anime.aliases.any { animeTitleKey(it) == animeTitleKey(name) }
    } ?: return emptyList()
    return title.optJSONArray("themes").objects(60).mapNotNull { theme ->
        val kind = theme.optString("type")
        if (kind != "OP" && kind != "ED") return@mapNotNull null
        val video = theme.optJSONArray("entries").objects(16)
            .filter { !it.optBoolean("nsfw", true) && !it.optBoolean("spoiler", true) }
            .flatMap { it.optJSONObject("videos")?.optJSONArray("nodes").objects(16) }
            .filter { isAnimeThemeVideo(it.optString("link")) && it.optInt("size") in 1..100_000_000 && it.optInt("resolution") in 240..1080 }
            .minByOrNull { it.optInt("size") } ?: return@mapNotNull null
        AnimeThemeClip(kind, theme.optInt("sequence", 1).coerceAtLeast(1), video.getString("link"),
            video.optJSONObject("audio")?.optString("link")?.takeIf(::isAnimeThemeAudio))
    }.distinctBy { it.url }.take(12)
}

private fun JSONArray?.objects(max: Int): List<JSONObject> =
    if (this == null) emptyList() else (0 until minOf(max, length())).mapNotNull(::optJSONObject)
