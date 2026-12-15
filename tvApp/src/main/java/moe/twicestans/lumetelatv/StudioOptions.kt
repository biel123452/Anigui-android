package moe.twicestans.lumetelatv

import org.json.JSONObject

/** The server validates these fields against its probed media and conversion rules. */
internal data class StudioOptions(
    val profile: String = "Balanced", val height: Int = 1080, val bitrate: Int = 5500,
    val fps: Int = 0, val audio: Int = -1, val subtitle: Int = -1,
    val captionMode: String = "browser", val audioFormat: String = "Aac",
    val channels: Int = 2, val audioRate: Int = 160, val container: String = "Mp4",
    val sourceBitrate: Boolean = false, val sourceAudio: Boolean = false,
    val keep: Boolean = true, val mp4: Boolean = true
) {
    fun json(): JSONObject = JSONObject().put("profile", profile).put("height", height)
        .put("bitrate", bitrate).put("fps", fps).put("audio", audio).put("subtitle", subtitle)
        .put("audioFormat", audioFormat).put("channels", channels).put("audioRate", audioRate)
        .put("container", container).put("sourceBitrate", sourceBitrate).put("sourceAudio", sourceAudio)
        .put("keep", keep).put("mp4", mp4).put("browser", captionMode == "browser")
        .put("progressive", captionMode == "progressive")
}

internal fun defaultStudioOptions(config: StudioConfiguration): StudioOptions {
    val d = config.defaults
    return StudioOptions(
        profile = d.optString("profile").ifBlank { "Balanced" },
        height = d.optInt("height", 1080).takeIf { it in setOf(0, 480, 720, 1080, 1440, 2160) } ?: 1080,
        bitrate = d.optInt("bitrate", 5500).takeIf { it in 500..35000 } ?: 5500,
        fps = d.optInt("fps", 0),
        audio = if (d.has("audio")) d.optInt("audio", -1) else config.audio.firstOrNull()?.id ?: -1,
        subtitle = d.optInt("subtitle", -1),
        captionMode = if (d.optBoolean("progressive")) "progressive" else if (d.has("browser") && !d.optBoolean("browser")) "burn" else "browser",
        audioFormat = d.optString("audioFormat").ifBlank { "Aac" },
        channels = d.optInt("channels", 2), audioRate = d.optInt("audioRate", 160),
        container = d.optString("container").ifBlank { "Mp4" },
        sourceBitrate = config.hasVideoRate && d.optBoolean("sourceBitrate"),
        sourceAudio = d.optBoolean("sourceAudio"), keep = d.optBoolean("keep", true), mp4 = d.optBoolean("mp4", true)
    )
}

internal enum class RemoteAction { TOGGLE, SEEK_BACK, SEEK_FORWARD, NONE }

/** Android key codes are used here so remote behavior can be tested independently of a TV. */
internal fun remoteAction(code: Int, repeat: Int): RemoteAction = when (code) {
    23, 66, 160, 85 -> if (repeat == 0) RemoteAction.TOGGLE else RemoteAction.NONE
    21 -> RemoteAction.SEEK_BACK
    22 -> RemoteAction.SEEK_FORWARD
    else -> RemoteAction.NONE
}

internal fun seekTarget(position: Long, duration: Long, delta: Long): Long =
    (position + delta).coerceAtLeast(0L).let { if (duration > 0) it.coerceAtMost(duration) else it }
