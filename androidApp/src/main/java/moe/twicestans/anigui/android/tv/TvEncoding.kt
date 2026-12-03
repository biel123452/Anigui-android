package moe.twicestans.anigui.android.tv

import java.io.File
import kotlin.math.roundToInt

internal data class TvTrack(val index: Int, val ordinal: Int, val label: String, val codec: String) {
    val isBitmap get() = codec in setOf("hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub")
    val canBurn get() = isBitmap || codec in setOf("ass", "ssa", "subrip", "webvtt", "mov_text", "text", "microdvd")
}

internal data class TvMedia(
    val width: Int, val height: Int, val fps: Double, val durationMs: Long,
    val audio: List<TvTrack>, val subtitles: List<TvTrack>, val mimeType: String,
    val hdrTransfer: String? = null
)

internal enum class TvProfile(val label: String, val height: Int, val bitrate: Int, val maxFps: Int = 30) {
    Light("Leve · até 720p", 720, 2_500), Balanced("Equilibrado · até 1080p", 1080, 5_500),
    Detail("Alta qualidade · resolução da fonte", 0, 15_000, 60), Custom("Personalizado", 1080, 5_500),
    Original("Original · sem recodificar", 0, 0)
}

internal data class TvOptions(
    val profile: TvProfile, val maxHeight: Int, val bitrateKbps: Int, val maxFps: Int,
    val audioKbps: Int, val audioTrack: TvTrack?, val subtitle: TvTrack?, val sidecar: String?,
    val makeMp4: Boolean, val subtitleInBrowser: Boolean = false
)

internal const val TvInputFormats = "mov,matroska,webm,avi,mpegts,mpeg,flv,asf,ogg"
internal const val TvInputProtocols = "http,tcp"

internal const val TvSegmentSeconds = 2

private fun tvInputArgs(source: String) = listOf(
    "-hide_banner", "-loglevel", "error", "-nostdin", "-y",
    "-rw_timeout", "15000000",
    // The local bridge is seekable. Resume an interrupted HTTP body at the current byte.
    "-reconnect", "1", "-reconnect_on_network_error", "1", "-reconnect_on_http_error", "502,503,504",
    "-reconnect_max_retries", "3", "-reconnect_delay_max", "4", "-reconnect_delay_total_max", "8",
    "-protocol_whitelist", TvInputProtocols,
    "-format_whitelist", TvInputFormats, "-i", source
)

internal fun tvTranscodeArgs(
    source: String, media: TvMedia, opts: TvOptions, directory: File
): List<String> {
    require(opts.profile != TvProfile.Original)
    require(opts.maxHeight in setOf(0, 480, 720, 1080, 1440, 2160))
    require(opts.bitrateKbps in 500..35_000 && opts.audioKbps in 64..320 && opts.maxFps in 24..60)
    val subtitle = opts.subtitle
    require(!opts.subtitleInBrowser || (opts.sidecar == null && subtitle != null && subtitle.canBurn && !subtitle.isBitmap))
    val filters = buildList {
        media.hdrTransfer?.let { transfer ->
            require(transfer in setOf("smpte2084", "arib-std-b67"))
            add("zscale=pin=bt2020:min=bt2020nc:tin=$transfer:t=linear:npl=100")
            add("format=gbrpf32le")
            add("tonemap=tonemap=hable")
            add("zscale=p=bt709:t=bt709:m=bt709:r=limited")
        }
        if (!opts.subtitleInBrowser && (opts.sidecar != null || (subtitle != null && !subtitle.isBitmap))) {
            val path = opts.sidecar ?: source
            val track = if (opts.sidecar != null) "" else ":si=${requireNotNull(subtitle).ordinal}"
            add("subtitles=filename=${tvFilterPath(path)}$track")
        }
        if (opts.maxHeight > 0) {
            val maxWidth = opts.maxHeight * 16 / 9
            add("scale=w='min(iw,$maxWidth)':h='min(ih,${opts.maxHeight})':force_original_aspect_ratio=decrease:force_divisible_by=2")
        } else {
            add("scale=w=trunc(iw/2)*2:h=trunc(ih/2)*2")
        }
        if (media.fps.isFinite() && media.fps > opts.maxFps) add("fps=${opts.maxFps}")
        add("format=yuv420p")
    }.joinToString(",")
    val frames = media.fps.takeIf { it.isFinite() && it >= 1.0 }?.coerceAtMost(opts.maxFps.toDouble()) ?: 30.0
    val window = TvSegmentSeconds
    return buildList {
        addAll(tvInputArgs(source))
        val bitmap = opts.subtitle?.takeIf { it.isBitmap && opts.sidecar == null }
        if (bitmap == null) {
            addAll(listOf("-map", "0:V:0", "-vf", filters))
        } else {
            addAll(listOf("-filter_complex", "[0:V:0][0:${bitmap.index}]overlay=eof_action=pass,$filters[v]",
                "-map", "[v]"))
        }
        if (opts.audioTrack != null) {
            addAll(listOf("-map", "0:${opts.audioTrack.index}", "-c:a", "aac", "-ac", "2",
                "-ar", "48000", "-b:a", "${opts.audioKbps}k"))
        } else add("-an")
        if (opts.subtitleInBrowser) {
            addAll(listOf("-map", "0:${requireNotNull(subtitle).index}", "-c:s", "webvtt",
                "-max_interleave_delta", "1000000"))
        } else add("-sn")
        addAll(listOf("-dn", "-map_metadata", "-1",
            "-c:v", "h264_mediacodec", "-b:v", "${opts.bitrateKbps}k",
            "-g", (frames * window).roundToInt().toString(),
            "-force_key_frames", "expr:gte(t,n_forced*$window)",
            "-f", "hls", "-hls_time", window.toString(), "-hls_playlist_type", "event",
            "-hls_flags", "temp_file+independent_segments",
            "-hls_segment_filename", File(directory, "part-%06d.ts").absolutePath))
        if (opts.subtitleInBrowser) {
            val audioMapping = if (opts.audioTrack == null) "" else ",a:0"
            // WebVTT uses source time; do not add the default MPEG-TS muxer delay to video timestamps.
            addAll(listOf("-hls_segment_options", "mpegts_copyts=1",
                "-var_stream_map", "v:0$audioMapping,s:0,sgroup:caption,sname:Legenda",
                "-master_pl_name", "master.m3u8"))
        }
        add(File(directory, "live.m3u8").absolutePath)
    }
}

internal fun tvFilterPath(path: String): String {
    // Single quotes protect the graph delimiter; backslashes protect option delimiters.
    // Only locally generated fixed paths and the loopback source URL are used by the caller.
    require(path.none { it == '\'' || it == '\\' || it.isISOControl() })
    return "'" + path.replace(":", "\\:") + "'"
}

internal fun tvMp4Args(directory: File) = listOf(
    "-hide_banner", "-loglevel", "error", "-nostdin", "-y", "-protocol_whitelist", "file",
    "-i", File(directory, "live.m3u8").absolutePath,
    "-map", "0:V:0", "-map", "0:a:0?", "-c", "copy", "-movflags", "+faststart", "-f", "mp4",
    File(directory, "finish.tmp").absolutePath
)
