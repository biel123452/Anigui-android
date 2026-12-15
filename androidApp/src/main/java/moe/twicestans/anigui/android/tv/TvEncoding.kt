package moe.twicestans.anigui.android.tv

import java.io.File
import kotlin.math.roundToInt

internal data class TvTrack(val index: Int, val ordinal: Int, val label: String, val codec: String,
    val bitrateBps: Long? = null, val channels: Int? = null
) {
    val isBitmap get() = codec in setOf("hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub")
    val canBurn get() = isBitmap || codec in setOf("ass", "ssa", "subrip", "webvtt", "mov_text", "text", "microdvd")
}

internal data class TvMedia(
    val width: Int, val height: Int, val fps: Double, val durationMs: Long,
    val audio: List<TvTrack>, val subtitles: List<TvTrack>, val mimeType: String,
    val hdrTransfer: String? = null, val videoCodec: String = "desconhecido",
    val videoBitrateBps: Long? = null,
    val primaries: String? = null, val transfer: String? = null, val matrix: String? = null,
    val range: String? = null, val pixelFormat: String? = null, val dolbyVision: Boolean = false, val videoBits: Int? = null
)

internal enum class TvProfile(val label: String, val height: Int, val bitrate: Int, val maxFps: Int = 30) {
    Light("Leve · até 720p", 720, 2_500), Balanced("Equilibrado · até 1080p", 1080, 5_500),
    Detail("Alta qualidade · resolução da fonte", 0, 15_000, 60), Custom("Personalizado", 1080, 5_500),
    CopyVideo("Preservar vídeo · converter áudio", 0, 0, 0),
    Original("Original · sem recodificar", 0, 0)
}

internal fun tvCanCopyVideo(media: TvMedia) = media.videoCodec in setOf("h264", "hevc") && !media.dolbyVision

private val tvPrimariesCodes = mapOf("bt709" to 1, "bt470m" to 4, "bt470bg" to 5, "smpte170m" to 6,
    "smpte240m" to 7, "film" to 8, "bt2020" to 9, "smpte431" to 11, "smpte432" to 12)
private val tvTransferCodes = mapOf("bt709" to 1, "gamma22" to 4, "gamma28" to 5, "smpte170m" to 6,
    "smpte240m" to 7, "iec61966-2-1" to 13, "bt2020-10" to 14, "bt2020-12" to 15,
    "smpte2084" to 16, "arib-std-b67" to 18)
private val tvMatrixCodes = mapOf("bt709" to 1, "fcc" to 4, "bt470bg" to 5, "smpte170m" to 6,
    "smpte240m" to 7, "bt2020nc" to 9, "bt2020c" to 10)

internal fun tvCopyColorFilter(media: TvMedia): String? {
    if (!tvCanCopyVideo(media)) return null
    val fields = listOfNotNull(
        tvPrimariesCodes[media.primaries]?.let { "colour_primaries=$it" },
        tvTransferCodes[media.transfer ?: media.hdrTransfer]?.let { "transfer_characteristics=$it" },
        tvMatrixCodes[media.matrix]?.let { "matrix_coefficients=$it" },
        when (media.range) { "pc" -> "video_full_range_flag=1"; "tv" -> "video_full_range_flag=0"; else -> null }
    )
    return fields.takeIf { it.isNotEmpty() }?.joinToString(":", prefix = "${media.videoCodec}_metadata=")
}

internal fun tvOutputFps(media: TvMedia, opts: TvOptions): Double? = media.fps.takeIf { it.isFinite() && it > 0 }
    ?.let { if (opts.maxFps == 0 || opts.profile == TvProfile.Original || opts.profile == TvProfile.CopyVideo) it
        else it.coerceAtMost(opts.maxFps.toDouble()) }

internal fun tvBitDepth(raw: String?, pixelFormat: String?): Int? =
    raw?.toIntOrNull()?.takeIf { it in 8..16 }
        ?: Regex("(?:p0?|gray|gbrp)(9|10|12|14|16)(?:le|be)$").find(pixelFormat.orEmpty())
            ?.groupValues?.get(1)?.toIntOrNull()
        ?: if (pixelFormat in setOf("yuv420p", "yuvj420p", "yuv422p", "yuv444p", "nv12", "nv21")) 8 else null

internal fun tvColorLabel(media: TvMedia): String = (when {
    media.dolbyVision -> "Dolby Vision"
    media.hdrTransfer == "smpte2084" -> "HDR PQ"
    media.hdrTransfer == "arib-std-b67" -> "HDR HLG"
    media.transfer != null || media.primaries != null -> "SDR"
    else -> "Cores não informadas"
}) + (media.videoBits?.let { " · $it bits" }.orEmpty())

internal enum class TvTransport { Web, Dlna }

internal fun tvCanShareOriginalDlna(mime: String) = mime.startsWith("video/")

internal enum class TvAudioFormat(val label: String) {
    Source("Mesmo formato da fonte"), Aac("AAC"), Ac3("AC-3"), Flac("FLAC")
}

internal enum class TvContainer(val label: String, val extension: String, val mime: String, val muxer: String) {
    Mp4("MP4", "mp4", "video/mp4", "mp4"),
    Mkv("MKV", "mkv", "video/x-matroska", "matroska"),
    Ts("MPEG-TS", "ts", "video/mp2t", "mpegts")
}

internal data class TvOptions(
    val profile: TvProfile, val maxHeight: Int, val bitrateKbps: Int, val maxFps: Int,
    val audioKbps: Int, val audioTrack: TvTrack?, val subtitle: TvTrack?, val sidecar: String?,
    val makeMp4: Boolean, val subtitleInBrowser: Boolean = false, val transport: TvTransport = TvTransport.Web,
    val keepSourceBitrate: Boolean = false,
    val audioFormat: TvAudioFormat = TvAudioFormat.Aac,
    val audioChannels: Int = 2, // zero selects the source channel count
    val keepAudioBitrate: Boolean = false,
    val container: TvContainer = TvContainer.Mp4,
    val keepRecording: Boolean = true, val progressiveCaptions: Boolean = false, val saveFolder: String? = null
)

internal const val TvInputFormats = "mov,matroska,webm,avi,mpegts,mpeg,flv,asf,ogg"
internal const val TvInputProtocols = "http,tcp"

internal const val TvSegmentSeconds = 2

private fun tvInputArgs(source: String, paced: Boolean = false) = listOf(
    "-hide_banner", "-loglevel", "error", "-nostdin", "-y",
    "-rw_timeout", "15000000",
    // The local bridge is seekable. Resume an interrupted HTTP body at the current byte.
    "-reconnect", "1", "-reconnect_on_network_error", "1", "-reconnect_on_http_error", "502,503,504",
    "-reconnect_max_retries", "3", "-reconnect_delay_max", "4", "-reconnect_delay_total_max", "8",
    "-protocol_whitelist", TvInputProtocols,
    "-format_whitelist", TvInputFormats
) + (if (paced) listOf("-readrate", "1") else emptyList()) + listOf("-i", source)

internal const val TvLiveSegments = 60
internal const val TvLiveGrace = 6

internal fun tvExtractSubtitleArgs(source: String, track: TvTrack, output: File): List<String> {
    require(track.canBurn && !track.isBitmap)
    return tvInputArgs(source) + listOf("-map", "0:${track.index}", "-map", "0:t?", "-c", "copy",
        // Remove container tags only; Matroska requires filename and MIME tags on attachments.
        "-map_metadata:g", "-1", "-map_chapters", "-1", "-f", "matroska", output.absolutePath)
}

internal fun tvProgressiveCaptionArgs(source: String, track: TvTrack, clock: File, cues: File): List<String> {
    require(track.canBurn && !track.isBitmap)
    return tvInputArgs(source, paced = true) + listOf(
        "-map", "0:V:0", "-c:v", "copy", "-flush_packets", "1", "-f", "framecrc", clock.absolutePath,
        "-map", "0:${track.index}", "-c:s", "srt", "-flush_packets", "1", "-f", "srt", cues.absolutePath
    )
}

internal fun tvTranscodeArgs(
    source: String, media: TvMedia, opts: TvOptions, directory: File, captionUrl: String? = null,
    encoderInput: TvEncoderInput = TvEncoderInput.Planar
): List<String> {
    require(opts.profile != TvProfile.Original)
    val copyVideo = opts.profile == TvProfile.CopyVideo
    require(!copyVideo || (tvCanCopyVideo(media) && opts.sidecar == null && captionUrl == null &&
        (opts.subtitle == null || opts.subtitleInBrowser)))
    require(opts.maxHeight in setOf(0, 480, 720, 1080, 1440, 2160))
    require((copyVideo || opts.keepSourceBitrate || opts.bitrateKbps in 500..35_000) &&
        opts.audioKbps in 64..640 && (opts.maxFps == 0 || opts.maxFps in 24..60))
    require(!opts.keepRecording || tvAudioProblem(opts) == null) { tvAudioProblem(opts).orEmpty() }
    require(opts.progressiveCaptions == (captionUrl != null))
    require(captionUrl == null || (opts.sidecar == null && !opts.subtitleInBrowser &&
        opts.subtitle?.canBurn == true && !opts.subtitle.isBitmap))
    val videoBitrate = if (copyVideo) 0L else tvTargetBitrate(media, opts)
    val subtitle = opts.subtitle
    val liveAudioRate = opts.audioKbps.coerceAtMost(320)
    require(!opts.subtitleInBrowser || (opts.transport == TvTransport.Web && opts.sidecar == null &&
        subtitle != null && subtitle.canBurn && !subtitle.isBitmap))
    val filters = if (copyVideo) "" else buildList {
        media.hdrTransfer?.let { transfer ->
            require(transfer in setOf("smpte2084", "arib-std-b67"))
            // The bundled FFmpeg builds swscale without libzimg. Convert the actual color
            // values before blending SDR subtitles and tagging the output as BT.709.
            add("scale=in_color_matrix=bt2020:in_primaries=bt2020:in_transfer=$transfer:" +
                "out_color_matrix=bt709:out_primaries=bt709:out_transfer=bt709:out_range=tv")
            add("format=yuv420p")
        }
        if (captionUrl == null && !opts.subtitleInBrowser && (opts.sidecar != null || (subtitle != null && !subtitle.isBitmap))) {
            val path = opts.sidecar ?: source
            val track = if (opts.sidecar != null) "" else ":si=${requireNotNull(subtitle).ordinal}"
            add("subtitles=filename=${tvFilterPath(path)}$track")
        }
        val rangeOptions = if (media.hdrTransfer == null && media.range in setOf("tv", "pc"))
            ":in_range=${media.range}:out_range=${media.range}" else ""
        if (opts.maxHeight > 0) {
            val maxWidth = opts.maxHeight * 16 / 9
            add("scale=w='min(iw,$maxWidth)':h='min(ih,${opts.maxHeight})':force_original_aspect_ratio=decrease:force_divisible_by=2$rangeOptions")
        } else {
            add("scale=w=trunc(iw/2)*2:h=trunc(ih/2)*2$rangeOptions")
        }
        if (opts.maxFps > 0 && media.fps.isFinite() && media.fps > opts.maxFps) add("fps=${opts.maxFps}")
        add("format=yuv420p")
    }.joinToString(",")
    val frames = (tvOutputFps(media, opts) ?: 30.0).coerceAtLeast(1.0)
    val window = TvSegmentSeconds
    return buildList {
        addAll(tvInputArgs(source, paced = false))
        val bitmap = opts.subtitle?.takeIf { it.isBitmap && opts.sidecar == null }
        if (copyVideo) addAll(listOf("-map", "0:V:0"))
        else if (captionUrl != null) {
            addAll(listOf("-probesize", "32", "-analyzeduration", "1", "-seekable", "0",
                "-protocol_whitelist", TvInputProtocols, "-f", "rawvideo", "-pixel_format", "rgba",
                "-video_size", "${TvCaptionWidth}x$TvCaptionHeight", "-framerate", TvCaptionFps.toString(), "-i", captionUrl))
            addAll(listOf("-filter_complex",
                "[0:V:0]$filters[base];[base]split[ref][video];" +
                    "[1:v][ref]scale=w=rw:h=rh,setsar=1[caption];" +
                    "[video][caption]overlay=eof_action=pass:alpha=premultiplied[v]", "-map", "[v]"))
        } else if (bitmap == null) {
            addAll(listOf("-map", "0:V:0", "-vf", filters))
        } else {
            addAll(listOf("-filter_complex", "[0:V:0][0:${bitmap.index}]overlay=eof_action=pass,$filters[v]",
                "-map", "[v]"))
        }
        if (opts.audioTrack != null) {
            addAll(listOf("-map", "0:${opts.audioTrack.index}", "-c:a", "aac", "-ac", "2",
                "-ar", "48000", "-b:a", "${liveAudioRate}k"))
        } else add("-an")
        if (opts.subtitleInBrowser) {
            addAll(listOf("-map", "0:${requireNotNull(subtitle).index}", "-c:s", "webvtt",
                "-max_interleave_delta", "1000000"))
        } else add("-sn")
        addAll(listOf("-dn", "-map_metadata", "-1"))
        if (copyVideo) {
            addAll(listOf("-c:v", "copy"))
            // MPEG-TS does not carry the source container's color tags. Signal known values in the bitstream.
            tvCopyColorFilter(media)?.let { addAll(listOf("-bsf:v", it)) }
        } else {
            addAll(listOf("-c:v", "h264_mediacodec", "-b:v", videoBitrate.toString(),
                "-g", (frames * window).roundToInt().coerceAtLeast(1).toString(),
                "-pix_fmt", encoderInput.pixelFormat))
            // FFmpegKit's bundled CLI accepts numeric ratios. -1 uses the input clock,
            // retaining fractional and variable cadence without forcing a new frame rate.
            if (opts.maxFps == 0) addAll(listOf("-fps_mode", "passthrough", "-enc_time_base", "-1"))
            if (media.hdrTransfer != null) {
                addAll(listOf("-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709", "-color_range", "tv"))
            } else {
                media.primaries?.let { addAll(listOf("-color_primaries", it)) }
                media.transfer?.let { addAll(listOf("-color_trc", it)) }
                media.matrix?.let { addAll(listOf("-colorspace", it)) }
                media.range?.let { addAll(listOf("-color_range", it)) }
            }
            addAll(listOf("-force_key_frames", "expr:gte(t,n_forced*$window)"))
        }
        addAll(listOf(
            "-f", "hls", "-hls_time", window.toString(),
            "-hls_segment_filename", File(directory, "part-%06d.ts").absolutePath))
        // Retain the complete session for seeking and reconnecting, even without an archive.
        addAll(listOf("-hls_playlist_type", "event", "-hls_flags", "temp_file+independent_segments"))
        if (opts.subtitleInBrowser) {
            val audioMapping = if (opts.audioTrack == null) "" else ",a:0"
            // WebVTT uses source time; do not add the default MPEG-TS muxer delay to video timestamps.
            addAll(listOf("-hls_segment_options", "mpegts_copyts=1",
                "-var_stream_map", "v:0$audioMapping,s:0,sgroup:caption,sname:Legenda",
                "-master_pl_name", "master.m3u8"))
        }
        add(File(directory, "live.m3u8").absolutePath)
        // Audio for the saved file is encoded concurrently from the original source.
        // The live player keeps its compatible AAC stereo stream.
        opts.audioTrack?.takeIf { opts.keepRecording }?.let { track ->
            val copy = tvCopySourceAudio(opts)
            addAll(listOf("-map", "0:${track.index}", "-vn", "-sn", "-dn", "-map_metadata", "-1",
                "-c:a", if (copy) "copy" else requireNotNull(tvAudioEncoder(opts))))
            if (!copy) {
                addAll(listOf("-ac", tvAudioChannels(opts).toString(), "-ar", "48000"))
                if (tvAudioEncoder(opts) != "flac") addAll(listOf("-b:a", tvAudioBitrate(opts).toString()))
            }
            addAll(listOf("-f", "matroska", File(directory, TvArchiveAudio).absolutePath))
        }
    }
}

internal fun tvFilterPath(path: String): String {
    // Single quotes protect the graph delimiter; backslashes protect option delimiters.
    // Only locally generated fixed paths and the loopback source URL are used by the caller.
    require(path.none { it == '\'' || it == '\\' || it.isISOControl() })
    return "'" + path.replace(":", "\\:") + "'"
}

internal fun tvReadBitrate(vararg values: String?): Long? =
    values.firstNotNullOfOrNull { it?.trim()?.toLongOrNull()?.takeIf { bps -> bps in 1..Int.MAX_VALUE.toLong() } }

internal fun tvTargetBitrate(media: TvMedia, opts: TvOptions): Long =
    if (opts.keepSourceBitrate) requireNotNull(media.videoBitrateBps).also { require(it in 1..Int.MAX_VALUE.toLong()) }
    else opts.bitrateKbps * 1_000L

internal fun tvTargetResolution(media: TvMedia, opts: TvOptions): Pair<Int, Int>? {
    if (media.width <= 0 || media.height <= 0) return null
    if (opts.profile in setOf(TvProfile.Original, TvProfile.CopyVideo)) return media.width to media.height
    val ratio = if (opts.maxHeight == 0) 1.0 else minOf(1.0,
        (opts.maxHeight * 16 / 9).toDouble() / media.width, opts.maxHeight.toDouble() / media.height)
    fun even(value: Int) = ((value * ratio).toInt() / 2 * 2).coerceAtLeast(2)
    return even(media.width) to even(media.height)
}

internal const val TvArchiveAudio = "archive-audio.mka"

internal fun tvCopySourceAudio(opts: TvOptions) = opts.audioFormat == TvAudioFormat.Source &&
    opts.audioChannels == 0 && opts.keepAudioBitrate

internal fun tvAudioEncoder(opts: TvOptions): String? = when (opts.audioFormat) {
    TvAudioFormat.Aac -> "aac"
    TvAudioFormat.Ac3 -> "ac3"
    TvAudioFormat.Flac -> "flac"
    TvAudioFormat.Source -> when (opts.audioTrack?.codec) {
        "aac" -> "aac"
        "ac3" -> "ac3"
        "flac" -> "flac"
        else -> null
    }
}

internal fun tvAudioChannels(opts: TvOptions): Int =
    if (opts.audioChannels == 0) requireNotNull(opts.audioTrack?.channels) else opts.audioChannels

internal fun tvAudioBitrate(opts: TvOptions): Long =
    if (opts.keepAudioBitrate) requireNotNull(opts.audioTrack?.bitrateBps)
    else opts.audioKbps * 1_000L

internal fun tvAudioProblem(opts: TvOptions): String? {
    val track = opts.audioTrack ?: return null
    val copy = tvCopySourceAudio(opts)
    val codec = if (copy) track.codec else tvAudioEncoder(opts)
        ?: return "Este formato de áudio da fonte só pode ser copiado sem mudar seus canais ou bitrate."
    val supported = when (opts.container) {
        TvContainer.Mp4 -> codec in setOf("aac", "ac3", "eac3", "mp3", "alac")
        TvContainer.Mkv -> codec in setOf("aac", "ac3", "eac3", "mp3", "flac", "opus", "vorbis", "alac", "dts", "truehd", "pcm_s16le", "pcm_s24le")
        TvContainer.Ts -> codec in setOf("aac", "ac3", "eac3", "mp3", "dts")
    }
    if (!supported) return "Esse formato de áudio não é compatível com ${opts.container.label}. Escolha outro formato de arquivo ou de áudio."
    if (!copy && opts.audioChannels == 0 && track.channels == null) return "A fonte não informou o número de canais."
    val channels = if (copy) track.channels ?: 2 else tvAudioChannels(opts)
    if (!copy && (channels !in 1..8 || (codec == "ac3" && channels > 6))) return "O número de canais não é aceito por esse formato."
    if (!copy && codec != "flac") {
        val bitrate = if (opts.keepAudioBitrate) track.bitrateBps ?: return "A fonte não informou o bitrate do áudio." else opts.audioKbps * 1_000L
        if (bitrate !in 8_000..1_536_000) return "Esse bitrate de áudio está fora do limite disponível."
        if (codec == "aac" && bitrate > 288_000L * channels)
            return "O bitrate escolhido é alto demais para AAC com esse número de canais."
        if (codec == "ac3" && bitrate !in setOf(32_000L,40_000L,48_000L,56_000L,64_000L,80_000L,96_000L,112_000L,
                128_000L,160_000L,192_000L,224_000L,256_000L,320_000L,384_000L,448_000L,512_000L,576_000L,640_000L))
            return "AC-3 exige um bitrate compatível. Escolha uma das taxas disponíveis."
    }
    return null
}

internal fun tvExportArgs(directory: File, output: File, container: TvContainer, separateAudio: Boolean) = buildList {
    addAll(listOf("-hide_banner", "-loglevel", "error", "-nostdin", "-y", "-protocol_whitelist", "file",
        "-i", File(directory, "live.m3u8").absolutePath))
    if (separateAudio) addAll(listOf("-i", File(directory, TvArchiveAudio).absolutePath))
    addAll(listOf("-map", "0:V:0", "-map", if (separateAudio) "1:a:0" else "0:a:0?", "-c", "copy"))
    if (container == TvContainer.Mp4) addAll(listOf("-movflags", "+faststart"))
    addAll(listOf("-f", container.muxer, output.absolutePath))
}

internal fun tvMp4Args(directory: File, output: File = File(directory, "finish.tmp")) = listOf(
    "-hide_banner", "-loglevel", "error", "-nostdin", "-y", "-protocol_whitelist", "file",
    "-i", File(directory, "live.m3u8").absolutePath,
    "-map", "0:V:0", "-map", "0:a:0?", "-c", "copy", "-movflags", "+faststart", "-f", "mp4",
    output.absolutePath
)

internal fun tvRunningPlan(media: TvMedia, opts: TvOptions): String {
    val size = tvTargetResolution(media, opts)?.let { " · ${it.first} × ${it.second}" }.orEmpty()
    val audio = if (opts.audioTrack == null) "Sem áudio" else "AAC estéreo"
    val caption = when {
        opts.subtitleInBrowser -> "Legendas no player (WebVTT)"
        opts.progressiveCaptions -> "Texto gravado aos poucos"
        opts.subtitle != null || opts.sidecar != null -> "Legenda gravada na imagem"
        else -> "Sem legenda"
    }
    val video = if (opts.profile == TvProfile.CopyVideo) "${media.videoCodec.uppercase()} copiado · ${tvColorLabel(media)}"
        else "H.264 via MediaCodec" + if (media.hdrTransfer != null) " · HDR → SDR" else ""
    return "$video$size · $audio · $caption"
}
