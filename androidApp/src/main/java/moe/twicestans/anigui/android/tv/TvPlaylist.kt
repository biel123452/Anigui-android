package moe.twicestans.anigui.android.tv

import java.io.File
import kotlin.math.roundToLong

internal val tvPart = Regex("part-[0-9]{6}\\.ts")

internal data class TvPlaylistResult(val durationMs: Long, val sealed: Boolean) {
    fun isComplete(expectedMs: Long): Boolean {
        // The HLS segment clock and the source/container clock need not round the last frame the same way.
        val tolerance = (expectedMs / 100).coerceIn(TvSegmentSeconds * 1_000L, 5_000L)
        return sealed && durationMs > 0 && (expectedMs <= 0 || durationMs >= expectedMs - tolerance)
    }
}

internal fun tvReadPlaylist(directory: File): TvPlaylistResult {
    val playlist = File(directory, "live.m3u8")
    if (!playlist.isFile || playlist.length() !in 1..(2 * 1024 * 1024L)) return TvPlaylistResult(0, false)
    var total = 0.0
    var header = false
    var pending: Double? = null
    var sealed = false
    val segments = hashSetOf<String>()
    playlist.useLines { lines ->
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (!header) {
                if (line != "#EXTM3U") break
                header = true
                continue
            }
            if (sealed) return TvPlaylistResult((total * 1_000).roundToLong(), false)
            when {
                line.startsWith("#EXTINF:") -> {
                    if (pending != null) break
                    pending = line.substringAfter(':').substringBefore(',').toDoubleOrNull()
                        ?.takeIf { it.isFinite() && it > 0 && it <= 24 * 60 * 60 } ?: break
                }
                line == "#EXT-X-ENDLIST" -> sealed = pending == null
                line.startsWith("#") -> Unit
                else -> {
                    val duration = pending ?: break
                    if (!tvPart.matches(line) || !segments.add(line)) break
                    val segment = File(directory, line)
                    if (!segment.isFile || segment.length() == 0L) break
                    total += duration
                    pending = null
                }
            }
        }
    }
    return TvPlaylistResult((total * 1_000).roundToLong(), sealed && segments.isNotEmpty())
}

internal fun tvVodPlaylist(text: String): String = text.lineSequence()
    .filterNot { it.startsWith("#EXT-X-PLAYLIST-TYPE:") }
    .map { if (it == "#EXTM3U") "$it\n#EXT-X-PLAYLIST-TYPE:VOD" else it }
    .joinToString("\n")

internal fun tvDurationLabel(ms: Long): String {
    val seconds = ms / 1_000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}


internal fun tvFirstSegment(directory: File): Int? {
    val playlist = File(directory, "live.m3u8")
    if (!playlist.isFile) return null
    return playlist.useLines { lines ->
        lines.firstOrNull { tvPart.matches(it.trim()) }?.trim()?.substring(5, 11)?.toIntOrNull()
    }
}

internal fun tvLiveResult(directory: File, rolling: Boolean, encodedMs: Long): TvPlaylistResult {
    val window = tvReadPlaylist(directory)
    return if (rolling && window.sealed) window.copy(durationMs = maxOf(window.durationMs, encodedMs)) else window
}

/** FFmpeg versions differ in whether deleting old video segments also drops their WebVTT sidecars. */
internal fun tvPruneLiveCaptions(directory: File) {
    val first = tvFirstSegment(directory) ?: return
    val cutoff = first - TvLiveGrace
    if (cutoff <= 0) return
    directory.listFiles()?.forEach { file ->
        if (file.name.startsWith("live") && file.name.endsWith(".vtt") &&
            (file.name.removePrefix("live").removeSuffix(".vtt").toIntOrNull() ?: cutoff) < cutoff) file.delete()
    }
}
