package moe.twicestans.anigui.android.tv

import kotlinx.coroutines.*
import moe.twicestans.lumetela.preview.isAnimeThemeAudio
import moe.twicestans.lumetela.preview.isAnimeThemeVideo
import org.json.JSONArray
import java.io.File
import java.util.UUID

internal val tvThemeMediaPath = Regex("/theme/([a-z0-9]{12})/([a-f0-9]{32})/(video|audio)\\.(mp4|m4a)")

internal fun tvThemeArgs(url: String, output: File, mode: String, encoder: String): List<String> {
    require(isAnimeThemeVideo(url) || (mode == "audio" && isAnimeThemeAudio(url)))
    val video = mode == "video"
    return listOf("-nostdin", "-y", "-rw_timeout", "12000000", "-i", url, "-t", "360", "-map_metadata", "-1") +
        (if (video) listOf("-map", "0:v:0", "-map", "0:a:0?", "-vf", "scale=640:-2,fps=24",
            "-c:v", encoder, "-pix_fmt", "yuv420p", "-b:v", "1000k") else listOf("-vn", "-map", "0:a:0")) +
        listOf("-c:a", "aac", "-ac", "2", "-ar", "48000", "-b:a", "128k", "-movflags", "+faststart", output.absolutePath)
}

/** One encoder job at a time; links are registered from AnimeThemes, never accepted from a LAN request. */
internal class TvThemeCompatibility(cache: File, private val scope: CoroutineScope) {
    private val directory = File(cache, "tv-theme").apply { deleteRecursively(); mkdirs() }
    private data class Clip(val session: String, val video: String, val audio: String?)
    private data class Job(val file: File, val task: Deferred<Boolean>)
    private val clips = linkedMapOf<String, Clip>()
    private val jobs = linkedMapOf<String, Job>()

    @Synchronized fun register(session: String, rows: JSONArray?) {
        if (rows == null) return
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val video = row.optString("url").takeIf(::isAnimeThemeVideo) ?: continue
            val clip = Clip(session, video, row.optString("audioUrl").takeIf(::isAnimeThemeAudio))
            val id = clips.entries.firstOrNull { it.value == clip }?.key ?: UUID.randomUUID().toString().replace("-", "").also {
                if (clips.size >= 100) clips.remove(clips.keys.first())
                clips[it] = clip
            }
            row.put("compatibilityId", id)
        }
    }

    @Synchronized fun prepare(session: String, id: String, mode: String): TvResponse {
        val clip = clips[id]?.takeIf { it.session == session } ?: return TvResponse(404)
        if (mode !in setOf("video", "audio")) return TvResponse(400)
        val key = "$id-$mode"
        val previous = jobs[key]
        if (previous != null) {
            if (!previous.task.isCompleted) return TvResponse(503)
            return TvResponse(if (previous.file.isFile) 200 else 502)
        }
        if (jobs.values.any { !it.task.isCompleted }) return TvResponse(503)
        if (jobs.size >= 4) jobs.remove(jobs.keys.first())?.file?.delete()
        val file = File(directory, "$key.${if (mode == "video") "mp4" else "m4a"}")
        val partial = File(directory, "working-${file.name}")
        val task = scope.async {
            try {
                val url = if (mode == "audio") clip.audio ?: clip.video else clip.video
                val success = withTimeoutOrNull(55_000) {
                    runFfmpeg(tvThemeArgs(url, partial, mode, "h264_mediacodec"), null) ||
                        (mode == "video" && runFfmpeg(tvThemeArgs(url, partial, mode, "libx264"), null))
                } == true
                success && partial.renameTo(file)
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { false }
            catch (_: LinkageError) { false }
            finally { partial.delete() }
        }
        jobs[key] = Job(file, task)
        return TvResponse(503)
    }

    @Synchronized fun serve(request: TvRequest, session: String, id: String, mode: String): TvResponse {
        if (clips[id]?.session != session) return TvResponse(404)
        val job = jobs["$id-$mode"]?.takeIf { it.task.isCompleted && it.file.isFile } ?: return TvResponse(404)
        return tvFile(request, job.file, if (mode == "video") "video/mp4" else "audio/mp4")
    }
}
