package moe.twicestans.anigui.android.tv

import org.json.JSONObject

/** Values are mapped to known options and probed tracks; no arguments from the browser reach FFmpeg. */
internal fun tvWebOptions(media: TvMedia, json: JSONObject, saveFolder: String?): TvOptions {
    fun number(name: String, allowed: Set<Int>): Int = json.optInt(name, Int.MIN_VALUE).also { require(it in allowed) { "Opção inválida: $name." } }
    val profile = TvProfile.entries.firstOrNull { it.name == json.optString("profile") } ?: throw IllegalArgumentException("Perfil inválido.")
    require(profile != TvProfile.CopyVideo || tvCanCopyVideo(media)) { "O vídeo não pode ser preservado neste formato." }
    val height = number("height", setOf(0, 480, 720, 1080, 1440, 2160))
    val bitrate = json.optInt("bitrate", 5500).also { require(it in 500..35000) }
    val fps = number("fps", setOf(0, 24, 30, 60))
    val audioId = json.optInt("audio", -1)
    val subId = json.optInt("subtitle", -1)
    val audio = if (audioId == -1) null else requireNotNull(media.audio.find { it.index == audioId }) { "Faixa de áudio indisponível." }
    val subtitle = if (subId == -1) null else requireNotNull(media.subtitles.find { it.index == subId && it.canBurn }) { "Legenda indisponível." }
    val format = TvAudioFormat.entries.firstOrNull { it.name == json.optString("audioFormat") } ?: throw IllegalArgumentException("Formato de áudio inválido.")
    val container = TvContainer.entries.firstOrNull { it.name == json.optString("container") } ?: throw IllegalArgumentException("Formato de arquivo inválido.")
    val channels = number("channels", setOf(0, 1, 2, 6, 8))
    val audioRate = number("audioRate", setOf(96,128,160,192,224,256,320,384,448,512,576,640))
    val keep = json.optBoolean("keep", true)
    if (subtitle != null && subtitle.isBitmap && profile != TvProfile.Original) {
        require(!json.optBoolean("browser") && !json.optBoolean("progressive")) {
            "Esta legenda é uma imagem. Escolha Gravar na imagem."
        }
    }
    require(profile != TvProfile.CopyVideo || subtitle == null || (!subtitle.isBitmap && json.optBoolean("browser"))) {
        "Preservar vídeo não grava legenda na imagem. Escolha Legenda na TV ou outro perfil."
    }
    val browser = subtitle != null && !subtitle.isBitmap && json.optBoolean("browser")
    val sourceBitrate = json.optBoolean("sourceBitrate")
    require(!sourceBitrate || media.videoBitrateBps != null) { "A fonte não informou o bitrate do vídeo." }
    val sourceAudio = json.optBoolean("sourceAudio")
    require(!sourceAudio || audio?.bitrateBps != null || (audio != null && format == TvAudioFormat.Source && channels == 0)) { "A fonte não informou o bitrate do áudio." }
    val result = TvOptions(profile, if (profile == TvProfile.Custom) height else profile.height,
        if (profile == TvProfile.Custom) bitrate else profile.bitrate, fps, audioRate, audio,
        if (profile == TvProfile.Original) null else subtitle, null,
        keep && json.optBoolean("mp4"), browser && profile != TvProfile.Original, TvTransport.Web,
        sourceBitrate && profile != TvProfile.Original && profile != TvProfile.CopyVideo,
        format, channels, sourceAudio, container, keep,
        progressiveCaptions = json.optBoolean("progressive") && subtitle != null && !subtitle.isBitmap && !browser && profile != TvProfile.Original && profile != TvProfile.CopyVideo,
        saveFolder = if (keep) saveFolder else null)
    if (profile != TvProfile.Original && keep) tvAudioProblem(result)?.let { throw IllegalArgumentException(it) }
    return result
}
