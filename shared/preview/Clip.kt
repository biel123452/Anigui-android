package moe.twicestans.lumetela.preview

import android.content.Context
import android.content.Intent
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal sealed interface Clip {
    val title: String
    data class Direct(override val title: String, val url: String, val audioUrl: String? = null,
        val compatibility: ThemeCompatibility? = null) : Clip
    data class Trailer(override val title: String, val id: String) : Clip
}

internal val youtubeId = Regex("[A-Za-z0-9_-]{11}")
internal fun youtubeVideoId(url: String): String? {
    val uri = url.toHttpUrlOrNull() ?: return null
    return uri.queryParameter("v")?.takeIf {
        uri.isHttps && uri.port == 443 && uri.host == "www.youtube.com" &&
            uri.username.isEmpty() && uri.password.isEmpty() && uri.encodedPath == "/watch" && youtubeId.matches(it)
    }
}

internal fun isAnimeThemeVideo(raw: String): Boolean = animeThemeAsset(raw, "v.animethemes.moe", "webm")
internal fun isAnimeThemeAudio(raw: String): Boolean = animeThemeAsset(raw, "a.animethemes.moe", "ogg")

private fun animeThemeAsset(raw: String, host: String, extension: String): Boolean = raw.toHttpUrlOrNull()?.let {
    it.isHttps && it.port == 443 && it.host == host && it.username.isEmpty() && it.password.isEmpty() &&
        it.query == null && it.fragment == null &&
        Regex("/[A-Za-z0-9][A-Za-z0-9._-]{0,220}\\.$extension").matches(it.encodedPath)
} == true

internal fun openClip(context: Context, clip: Clip) {
    val intent = Intent(context, ClipActivity::class.java).putExtra("title", clip.title)
    when (clip) {
        is Clip.Trailer -> intent.putExtra("youtube", clip.id)
        is Clip.Direct -> {
            intent.putExtra("video", clip.url).putExtra("audio", clip.audioUrl)
            clip.compatibility?.let { intent.putExtra("themeOrigin", it.origin).putExtra("themeSession", it.session).putExtra("themeId", it.id) }
        }
    }
    context.startActivity(intent)
}

/** The app handles fullscreen by resizing this same iframe; the YouTube fullscreen control is hidden. */
internal fun trailerHtml(id: String): String {
    require(youtubeId.matches(id))
    return """
        <!doctype html><html lang="pt-BR"><meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; frame-src https://www.youtube-nocookie.com">
        <style>html,body,iframe{margin:0;width:100%;height:100%;display:block;border:0;background:#000}</style>
        <iframe title="Trailer" src="https://www.youtube-nocookie.com/embed/$id?autoplay=1&amp;playsinline=1&amp;fs=0&amp;hl=pt-BR"
          allow="autoplay; encrypted-media" sandbox="allow-scripts allow-same-origin allow-presentation"></iframe></html>
    """.trimIndent()
}
