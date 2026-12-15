package moe.twicestans.anigui.android.ui

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

/** Cria um ExoPlayer com SurfaceView, HTTP autenticado e suporte a URIs content:// dos downloads. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
fun createStreamPlayer(context: Context, streamUrl: String, cookie: String, resumeAt: Long = 0): ExoPlayer {
    val headers = buildMap {
        put("User-Agent", "LumeTela-Android/1.1")
        if (cookie.isNotBlank()) put("Cookie", cookie)
    }
    val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("LumeTela-Android/1.1")
        .setDefaultRequestProperties(headers)
    val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
    val mediaSourceFactory = DefaultMediaSourceFactory(context)
        .setDataSourceFactory(dataSourceFactory)
    val selector = DefaultTrackSelector(context)

    return ExoPlayer.Builder(context)
        .setTrackSelector(selector)
        .setMediaSourceFactory(mediaSourceFactory)
        .build()
        .apply {
            setMediaItem(MediaItem.fromUri(streamUrl), resumeAt.coerceAtLeast(0))
            playWhenReady = true
            prepare()
        }
}
