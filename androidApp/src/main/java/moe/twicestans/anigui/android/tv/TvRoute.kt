package moe.twicestans.anigui.android.tv

import org.json.JSONObject
import org.json.JSONArray
import java.io.File

private val tvCaptionPart = Regex("live[0-9]{1,6}\\.vtt")

internal fun tvRoute(
    request: TvRequest, prefix: String, title: String, state: TvState, mime: String,
    original: (TvRequest, String) -> TvResponse, directory: File?, asset: (String) -> ByteArray
): TvResponse {
    if (request.path == prefix.dropLast(1)) return TvResponse(308, location = prefix)
    if (!request.path.startsWith(prefix)) return TvResponse(404)
    val route = request.path.removePrefix(prefix)
    val mediaBase = state.sessionId?.let { "media/$it/" }
    val namespaced = route.startsWith("media/")
    if (namespaced && (mediaBase == null || !route.startsWith(mediaBase))) return TvResponse(404)
    val name = if (namespaced) route.removePrefix(requireNotNull(mediaBase)) else route
    val pageRoute = name in setOf("", "index.html", "samsung", "style.css", "tv.js", "hls.min.js", "brand.svg", "status")
    if (namespaced && pageRoute) return TvResponse(404)
    val complete = !state.rolling && state.phase in setOf(TvPhase.Ready, TvPhase.Finalizing) && state.hasHls
    if ((directory == null || state.phase == TvPhase.Incomplete) && !pageRoute) {
        return TvResponse(404)
    }
    return when (name) {
        "", "index.html", "samsung" -> tvBytes(asset("index.html"), "text/html; charset=utf-8", request.head)
        "brand.svg" -> tvBytes(asset(name), "image/svg+xml", request.head)
        "style.css" -> tvBytes(asset(name), "text/css; charset=utf-8", request.head)
        "tv.js", "hls.min.js" -> tvBytes(asset(name), "text/javascript; charset=utf-8", request.head)
        "status" -> tvBytes(JSONObject().apply {
            put("title", title)
            put("nextTitle", state.nextTitle.orEmpty())
            state.media?.let { media ->
                if (media.height > 0) put("sourceHeight", media.height)
                media.videoBits?.let { put("sourceBits", it) }
            }
            state.prefetch?.let { info ->
                put("prefetch", JSONObject().apply {
                    put("phase", info.phase.name)
                    put("bytes", info.bytes)
                    put("total", info.total ?: 0)
                    put("message", info.message.orEmpty())
                })
            }
            put("webConfigure", state.webConfigure)
            if (state.webConfigure) state.media?.let { media ->
                put("canCopy", tvCanCopyVideo(media))
                put("hasVideoRate", media.videoBitrateBps != null)
                fun tracks(items: List<TvTrack>): JSONArray = JSONArray().apply {
                    items.forEach { track -> put(JSONObject().put("id", track.index).put("label", track.label)
                        .put("bitmap", track.isBitmap).put("rate", track.bitrateBps != null).put("channels", track.channels ?: 0)) }
                }
                put("audioTracks", tracks(media.audio))
                put("subtitleTracks", tracks(media.subtitles.filter { it.canBurn }))
                state.webDefaults?.let { opts ->
                    put("defaults", JSONObject().put("profile", opts.profile.name).put("height", opts.maxHeight)
                        .put("bitrate", opts.bitrateKbps).put("fps", opts.maxFps).put("audioRate", opts.audioKbps)
                        .put("audio", opts.audioTrack?.index ?: -1).put("subtitle", opts.subtitle?.index ?: -1)
                        .put("audioFormat", opts.audioFormat.name).put("channels", opts.audioChannels)
                        .put("sourceAudio", opts.keepAudioBitrate).put("sourceBitrate", opts.keepSourceBitrate)
                        .put("container", opts.container.name).put("keep", opts.keepRecording).put("mp4", opts.makeMp4)
                        .put("browser", opts.subtitleInBrowser).put("progressive", opts.progressiveCaptions))
                }
            }
            put("phase", state.phase.name)
            put("ready", state.hasHls)
            put("mp4", state.hasMp4)
            put("subtitleInBrowser", state.subtitleInBrowser)
            put("session", state.sessionId.orEmpty())
            put("hybridRequest", state.hybridRequest.orEmpty())
            put("published", if (complete) state.encodedMs else 0)
            put("duration", state.media?.durationMs ?: 0)
            put("position", state.encodedMs)
            put("mime", mime)
            put("bytesRead", state.bytesRead)
            put("totalBytes", state.totalBytes ?: 0)
            put("elapsedMs", state.elapsedMs)
            state.io?.let { io ->
                put("io", JSONObject().apply {
                    put("remote", io.remote)
                    put("received", io.received)
                    put("reused", io.reused)
                    put("receiveRate", io.receiveRate)
                    put("writeRate", io.writeRate)
                    put("readRate", io.readRate)
                })
            }
            put("conversionPlan", state.conversionPlan)
            put("rolling", state.rolling)
            put("temporary", state.temporary)
            put("message", state.message.orEmpty())
        }.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8", request.head)
        "original" -> if (state.phase == TvPhase.Original) original(request, mime) else TvResponse(404)
        "video.mp4" -> if (state.hasMp4) tvFile(request, File(requireNotNull(directory), name), "video/mp4") else TvResponse(404)
        "live.m3u8" -> tvFile(request, File(requireNotNull(directory), name), "application/vnd.apple.mpegurl")
        "vod.m3u8" -> if (complete) tvFinalManifest(request, requireNotNull(directory), "live.m3u8") else TvResponse(404)
        "vod_vtt.m3u8" -> if (complete && state.subtitleInBrowser)
            tvFinalManifest(request, requireNotNull(directory), "live_vtt.m3u8") else TvResponse(404)
        "vod-master.m3u8" -> if (complete && state.subtitleInBrowser)
            tvFinalManifest(request, requireNotNull(directory), "master.m3u8") else TvResponse(404)
        "master.m3u8", "live_vtt.m3u8" -> if (state.subtitleInBrowser)
            tvFile(request, File(requireNotNull(directory), name), "application/vnd.apple.mpegurl") else TvResponse(404)
        else -> when {
            tvPart.matches(name) -> tvFile(request, File(requireNotNull(directory), name), "video/mp2t")
            state.subtitleInBrowser && tvCaptionPart.matches(name) ->
                tvCaption(request, File(requireNotNull(directory), name))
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
