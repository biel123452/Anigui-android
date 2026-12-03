package moe.twicestans.anigui.android.tv

import org.json.JSONObject
import java.io.File

private val tvCaptionPart = Regex("live[0-9]{1,6}\\.vtt")

internal fun tvRoute(
    request: TvRequest, prefix: String, title: String, state: TvState, mime: String,
    original: (TvRequest, String) -> TvResponse, directory: File, asset: (String) -> ByteArray
): TvResponse {
    if (request.path == prefix.dropLast(1)) return TvResponse(308, location = prefix)
    if (!request.path.startsWith(prefix)) return TvResponse(404)
    val route = request.path.removePrefix(prefix)
    val mediaBase = state.sessionId?.let { "media/$it/" }
    val namespaced = route.startsWith("media/")
    if (namespaced && (mediaBase == null || !route.startsWith(mediaBase))) return TvResponse(404)
    val name = if (namespaced) route.removePrefix(requireNotNull(mediaBase)) else route
    if (namespaced && name in setOf("", "index.html", "style.css", "tv.js", "hls.min.js", "status")) return TvResponse(404)
    val complete = state.phase in setOf(TvPhase.Ready, TvPhase.Finalizing) && state.hasHls
    if (state.phase == TvPhase.Incomplete && name !in setOf("", "index.html", "style.css", "tv.js", "hls.min.js", "status")) {
        return TvResponse(404)
    }
    return when (name) {
        "", "index.html" -> tvBytes(asset("index.html"), "text/html; charset=utf-8", request.head)
        "style.css" -> tvBytes(asset(name), "text/css; charset=utf-8", request.head)
        "tv.js", "hls.min.js" -> tvBytes(asset(name), "text/javascript; charset=utf-8", request.head)
        "status" -> tvBytes(JSONObject().apply {
            put("title", title)
            put("phase", state.phase.name)
            put("ready", state.hasHls)
            put("mp4", state.hasMp4)
            put("subtitleInBrowser", state.subtitleInBrowser)
            put("session", state.sessionId.orEmpty())
            put("published", if (complete) state.encodedMs else 0)
            put("duration", state.media?.durationMs ?: 0)
            put("position", state.encodedMs)
            put("mime", mime)
            put("message", state.message.orEmpty())
        }.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8", request.head)
        "original" -> if (state.phase == TvPhase.Original) original(request, mime) else TvResponse(404)
        "video.mp4" -> if (state.hasMp4) tvFile(request, File(directory, name), "video/mp4") else TvResponse(404)
        "live.m3u8" -> tvFile(request, File(directory, name), "application/vnd.apple.mpegurl")
        "vod.m3u8" -> if (complete) tvFinalManifest(request, directory, "live.m3u8") else TvResponse(404)
        "vod_vtt.m3u8" -> if (complete && state.subtitleInBrowser)
            tvFinalManifest(request, directory, "live_vtt.m3u8") else TvResponse(404)
        "vod-master.m3u8" -> if (complete && state.subtitleInBrowser)
            tvFinalManifest(request, directory, "master.m3u8") else TvResponse(404)
        "master.m3u8", "live_vtt.m3u8" -> if (state.subtitleInBrowser)
            tvFile(request, File(directory, name), "application/vnd.apple.mpegurl") else TvResponse(404)
        else -> when {
            tvPart.matches(name) -> tvFile(request, File(directory, name), "video/mp2t")
            state.subtitleInBrowser && tvCaptionPart.matches(name) ->
                tvCaption(request, File(directory, name))
            else -> TvResponse(404)
        }
    }
}


private fun tvFinalManifest(request: TvRequest, directory: File, name: String): TvResponse {
    val file = File(directory, name)
    if (!file.isFile || file.length() !in 1..(2 * 1024 * 1024L)) return TvResponse(404)
    val text = file.readText()
    val playlist = if (name == "master.m3u8")
        text.replace("URI=\"live_vtt.m3u8\"", "URI=\"vod_vtt.m3u8\"").replace("\nlive.m3u8", "\nvod.m3u8")
    else tvVodPlaylist(text)
    return tvBytes(playlist.toByteArray(Charsets.UTF_8), "application/vnd.apple.mpegurl", request.head)
}

private fun tvCaption(request: TvRequest, file: File): TvResponse {
    if (!file.isFile || file.length() !in 7L..1024 * 1024L) return TvResponse(404)
    // FFmpeg writes absolute WebVTT cue times but no explicit HLS time mapping.
    val text = file.readText(Charsets.UTF_8)
    if (!text.startsWith("WEBVTT\n")) return TvResponse(404)
    val mapped = "WEBVTT\nX-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:0\n" + text.removePrefix("WEBVTT\n")
    return tvBytes(mapped.toByteArray(Charsets.UTF_8), "text/vtt; charset=utf-8", request.head)
}
