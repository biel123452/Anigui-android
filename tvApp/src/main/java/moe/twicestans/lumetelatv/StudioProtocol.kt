package moe.twicestans.lumetelatv

import java.net.URI
import moe.twicestans.lumetela.preview.isAnimeThemeAudio
import moe.twicestans.lumetela.preview.isAnimeThemeVideo
import org.json.JSONObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The phone announces a private Wi-Fi IPv4 address on fixed port 8766. */
internal fun studioOrigin(raw: String): String? {
    val input = raw.trim()
    if (input.isEmpty() || input.length > 60) return null
    val text = if (input.startsWith("http://", true)) input else "http://$input"
    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    if (!uri.scheme.equals("http", true) || uri.userInfo != null || uri.query != null ||
        uri.fragment != null || uri.path !in listOf("", "/") || uri.port !in listOf(-1, 8766)) return null
    val host = uri.host ?: return null
    val parts = host.split('.')
    if (parts.size != 4 || parts.any { !it.matches(Regex("0|[1-9][0-9]{0,2}")) }) return null
    val numbers = parts.map { it.toInt() }
    if (numbers.any { it > 255 }) return null
    val privateAddress = numbers[0] == 10 ||
        (numbers[0] == 172 && numbers[1] in 16..31) ||
        (numbers[0] == 192 && numbers[1] == 168)
    if (!privateAddress) return null
    return "http://$host:8766"
}

internal fun sameStudioOrigin(origin: String, target: String): Boolean {
    val source = runCatching { URI(origin) }.getOrNull() ?: return false
    val uri = runCatching { URI(target) }.getOrNull() ?: return false
    return uri.scheme == "http" && uri.host == source.host && uri.port == 8766 && uri.userInfo == null
}

internal data class StudioStatus(
    val session: String, val title: String, val phase: String, val media: String?,
    val nextTitle: String, val preparingNext: Boolean, val preparationText: String,
    val needsConfiguration: Boolean, val message: String, val configuration: StudioConfiguration? = null,
    val hybridRequest: String = ""
)

internal data class StudioTrack(val id: Int, val label: String, val bitmap: Boolean = false)
internal data class StudioConfiguration(
    val audio: List<StudioTrack>, val subtitles: List<StudioTrack>, val canCopy: Boolean,
    val hasVideoRate: Boolean, val defaults: JSONObject
)
internal data class StudioItem(val id: String, val name: String, val folder: Boolean, val playable: Boolean, val detail: String,
    val kind: String = "", val poster: String = "", val year: String = "", val sizeBytes: Long = 0)
internal data class StudioPage(val title: String, val items: List<StudioItem>)
internal data class StudioThemeClip(val label: String, val url: String, val audioUrl: String? = null, val compatibilityId: String? = null)
internal data class StudioTitleDetails(val name: String, val poster: String, val year: String, val description: String,
    val trailers: List<String>, val background: String = "", val themes: List<StudioThemeClip> = emptyList())

internal fun safePoster(raw: String): Boolean = raw.toHttpUrlOrNull()?.let {
    it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null && it.query == null &&
        ((it.host == "images.metahub.space" && (it.encodedPath.startsWith("/poster/") || it.encodedPath.startsWith("/background/"))) ||
            (it.host in setOf("s4.anilist.co", "s3.anilist.co") && it.encodedPath.startsWith("/file/anilistcdn/media/anime/")))
} == true

internal fun parseStudioPage(json: JSONObject): StudioPage {
    val items = json.optJSONArray("items") ?: org.json.JSONArray()
    val rows = (0 until minOf(items.length(), 12_000)).mapNotNull { index ->
        val row = items.optJSONObject(index) ?: return@mapNotNull null
        val id = row.optString("id")
        if (!id.matches(Regex("[a-f0-9]{32}"))) return@mapNotNull null
        StudioItem(id, row.optString("name").take(300), row.optBoolean("folder"),
            row.optBoolean("playable"), row.optString("detail").take(4000), row.optString("kind").take(20),
            row.optString("poster").take(500), row.optString("year").take(40), row.optLong("sizeBytes", 0).coerceAtLeast(0))
    }
    return StudioPage(json.optString("title").take(300), rows)
}

internal fun parseStudioTitleDetails(json: JSONObject): StudioTitleDetails {
    val trailers = json.optJSONArray("trailers") ?: org.json.JSONArray()
    val ids = (0 until minOf(trailers.length(), 10)).mapNotNull { index ->
        trailers.optString(index).takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }.distinct()
    val themeRows = json.optJSONArray("themes") ?: org.json.JSONArray()
    val themes = (0 until minOf(themeRows.length(), 12)).mapNotNull { index ->
        val row = themeRows.optJSONObject(index) ?: return@mapNotNull null
        val url = row.optString("url")
        if (isAnimeThemeVideo(url)) StudioThemeClip(row.optString("label").take(40), url,
            row.optString("audioUrl").takeIf(::isAnimeThemeAudio),
            row.optString("compatibilityId").takeIf { it.matches(Regex("[a-f0-9]{32}")) }) else null
    }
    return StudioTitleDetails(json.optString("name").take(300), json.optString("poster").take(500),
        json.optString("year").take(40), json.optString("description").take(8000), ids,
        json.optString("background").take(500).takeIf(::safePoster).orEmpty(), themes)
}

internal fun sourceSize(item: StudioItem): String? = if (item.sizeBytes > 0) {
    val size = item.sizeBytes.toDouble()
    when {
        size >= 1_000_000_000_000 -> String.format(java.util.Locale("pt", "BR"), "%.2f TB", size / 1_000_000_000_000)
        size >= 1_000_000_000 -> String.format(java.util.Locale("pt", "BR"), "%.2f GB", size / 1_000_000_000)
        else -> String.format(java.util.Locale("pt", "BR"), "%.2f MB", size / 1_000_000)
    }
} else Regex("(?i)(?<![\\w.])([0-9]+(?:[.,][0-9]+)?\\s*(?:TiB|GiB|MiB|TB|GB|MB))(?![\\w])")
    .find(item.detail)?.groupValues?.get(1)

private fun parseStudioTracks(json: JSONObject, name: String): List<StudioTrack> {
    val entries = json.optJSONArray(name) ?: return emptyList()
    return (0 until minOf(entries.length(), 256)).mapNotNull { index ->
        val track = entries.optJSONObject(index) ?: return@mapNotNull null
        val id = track.optInt("id", -1)
        if (id < 0) null else StudioTrack(id, track.optString("label").take(300), track.optBoolean("bitmap"))
    }
}

/** Do not render the journey once video can be played, or during configuration/errors. */
internal fun shouldShowJourney(enabled: Boolean, connected: Boolean, status: StudioStatus?): Boolean =
    enabled && connected && status != null && status.session.isNotEmpty() && status.media == null &&
        status.phase in setOf("Preparing", "Encoding", "Finalizing")

internal fun parseStudioStatus(json: JSONObject): StudioStatus {
    val session = json.optString("session").takeIf { it.matches(Regex("[a-z0-9]{12}")) }.orEmpty()
    val phase = json.optString("phase")
    val captions = json.optBoolean("subtitleInBrowser")
    val published = json.optLong("published") > 0
    val media = when {
        session.isEmpty() -> null
        phase == "Original" -> "media/$session/original"
        json.optBoolean("ready") && phase != "Incomplete" -> "media/$session/" + if (published)
            (if (captions) "vod-master.m3u8" else "vod.m3u8")
            else (if (captions) "master.m3u8" else "live.m3u8")
        json.optBoolean("mp4") && phase != "Incomplete" -> "media/$session/video.mp4"
        else -> null
    }
    val preparation = json.optJSONObject("prefetch")
    val prepPhase = preparation?.optString("phase").orEmpty()
    val bytes = preparation?.optLong("bytes", 0) ?: 0
    val total = preparation?.optLong("total", 0) ?: 0
    val prepText = when (prepPhase) {
        "Ready" -> "Próximo episódio preparado"
        "Downloading" -> if (total > 0) "Preparando: ${(100.0 * bytes / total).toInt().coerceIn(0, 100)}%" else "Preparando próximo episódio…"
        "Failed" -> preparation?.optString("message").orEmpty().ifBlank { "Não foi possível preparar o próximo episódio." }
        else -> ""
    }
    val configuration = if (phase == "Configure" && json.optBoolean("webConfigure")) StudioConfiguration(
        parseStudioTracks(json, "audioTracks"), parseStudioTracks(json, "subtitleTracks"),
        json.optBoolean("canCopy"), json.optBoolean("hasVideoRate"), json.optJSONObject("defaults") ?: JSONObject()
    ) else null
    return StudioStatus(session, json.optString("title").take(250), phase, media,
        json.optString("nextTitle").take(250), prepPhase == "Downloading", prepText,
        phase == "Configure", json.optString("message").take(500), configuration,
        json.optString("hybridRequest").takeIf { it.matches(Regex("[a-f0-9]{32}")) }.orEmpty())
}
