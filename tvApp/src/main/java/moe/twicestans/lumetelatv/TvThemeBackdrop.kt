package moe.twicestans.lumetelatv

import android.view.LayoutInflater
import moe.twicestans.lumetela.preview.ThemeCompatibility
import kotlinx.coroutines.launch
import moe.twicestans.lumetela.preview.isAnimeThemeVideo
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import kotlinx.coroutines.delay
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun TvThemeBackdrop(url: String, audioUrl: String?, compatibility: ThemeCompatibility?, audible: Boolean, modifier: Modifier) {
    if (!isAnimeThemeVideo(url)) return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (!resumed) return
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var ready by remember(url, audible) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DisposableEffect(url, audioUrl, audible, compatibility) {
        val engine = ExoPlayer.Builder(context).build()
        engine.repeatMode = Player.REPEAT_MODE_ONE
        engine.volume = if (audible) 0.55f else 0f
        fun play(source: String, audioOnly: Boolean) {
            engine.trackSelectionParameters = engine.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !audible)
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly).build()
            engine.setMediaItem(MediaItem.fromUri(source))
            engine.prepare()
            engine.play()
        }
        var stage = 0
        var disposed = false
        var retry: kotlinx.coroutines.Job? = null
        fun recover() {
            if (disposed || retry?.isActive == true) return
            if (stage == 0 && compatibility != null) {
                stage = 1
                retry = scope.launch {
                    val video = compatibility.prepare(false)
                    if (video != null) play(video, false)
                    else if (audible) {
                        stage = 2
                        (compatibility.prepare(true) ?: audioUrl)?.let { play(it, true) }
                    }
                }
            } else if (stage < 2 && audible) {
                stage = 2
                retry = scope.launch {
                    (compatibility?.prepare(true) ?: audioUrl)?.let { play(it, true) }
                }
            }
        }
        engine.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { ready = true }
            override fun onTracksChanged(tracks: Tracks) {
                val missingVideo = !tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
                val missingAudio = audible && tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)
                if (stage < 2 && !tracks.isEmpty && (missingVideo || missingAudio)) {
                    scope.launch { recover() }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                ready = false
                recover()
            }
        })
        val watchdog = scope.launch {
            delay(5_000)
            if (!ready && engine.isPlaying && stage == 0) recover()
        }
        ready = false
        play(url, false)
        player = engine
        onDispose { disposed = true; watchdog.cancel(); retry?.cancel(); player = null; engine.release() }
    }
    AndroidView(factory = { ctx ->
        LayoutInflater.from(ctx).inflate(R.layout.tv_theme_backdrop, null) as PlayerView
    }, modifier = modifier, update = { view ->
        if (view.player !== player) view.player = player
        view.alpha = if (ready) 1f else 0f
    }, onRelease = { it.player = null })
}
