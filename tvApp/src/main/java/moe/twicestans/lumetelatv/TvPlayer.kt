package moe.twicestans.lumetelatv

import androidx.activity.compose.BackHandler
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import okhttp3.OkHttpClient
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun TvImmersiveBars() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val previous = controller?.systemBarsBehavior
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            if (previous != null) controller?.systemBarsBehavior = previous
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun TvPlayer(origin: String, status: StudioStatus?, resumeAt: Long, direct: DirectPlayback? = null,
    onDirectFailure: ((Long) -> Unit)? = null, onBack: (String, Long) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val player = remember(origin, direct) {
        if (direct == null) ExoPlayer.Builder(context).build()
        else {
            // Bind the Acervo cookie to its HTTPS origin, including on redirect and Range requests.
            val http = OkHttpClient.Builder().followSslRedirects(false).addNetworkInterceptor { chain ->
                val request = chain.request()
                val builder = request.newBuilder().removeHeader("Cookie")
                if (direct.cookie.isNotBlank() && request.url.isHttps &&
                    request.url.host == "nuvem.twicestans.moe" && request.url.port == 443) {
                    builder.header("Cookie", direct.cookie)
                }
                chain.proceed(builder.build())
            }.build()
            ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
                .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(OkHttpDataSource.Factory(http)))
                .build()
        }
    }
    val handleFailure by rememberUpdatedState(onDirectFailure)
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var loadedSession by remember(player) { mutableStateOf("") }
    var loadedMedia by remember(player) { mutableStateOf("") }
    var failure by remember(player) { mutableStateOf<String?>(null) }
    var preparingDirect by remember(player) { mutableStateOf(direct != null) }
    var failedDirect by remember(player) { mutableStateOf(false) }
    fun reportDirectFailure() {
        if (failedDirect) return
        failedDirect = true
        val checkpoint = player.currentPosition.coerceAtLeast(0)
        player.stop()
        val handler = handleFailure
        if (handler != null) handler(checkpoint)
        else failure = "Não foi possível reproduzir diretamente. Escolha outra fonte ou use o modo híbrido."
    }
    var overlay by remember { mutableStateOf<String?>(null) }
    var interaction by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    BackHandler { onBack(loadedSession, player.currentPosition.coerceAtLeast(0)) }
    LaunchedEffect(Unit) { withFrameNanos { }; focus.requestFocus() }
    TvImmersiveBars()
    DisposableEffect(player, owner) {
        val lifecycle = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
            if (event == Lifecycle.Event.ON_RESUME) scope.launch { withFrameNanos { }; focus.requestFocus() }
        }
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (direct != null) reportDirectFailure()
                else failure = "Não foi possível reproduzir. Pressione Voltar e confira a transmissão no celular."
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && !player.currentTracks.containsType(C.TRACK_TYPE_VIDEO))
                    preparingDirect = false
            }
            override fun onRenderedFirstFrame() { preparingDirect = false }
            override fun onTracksChanged(tracks: Tracks) {
                if (direct == null || tracks.isEmpty) return
                val unsupportedVideo = tracks.containsType(C.TRACK_TYPE_VIDEO) && !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO)
                val unsupportedAudio = tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)
                if (unsupportedVideo || unsupportedAudio) scope.launch { reportDirectFailure() }
            }
        }
        owner.lifecycle.addObserver(lifecycle)
        player.addListener(listener)
        onDispose { owner.lifecycle.removeObserver(lifecycle); player.removeListener(listener); player.release() }
    }
    LaunchedEffect(status?.session, status?.media, direct) {
        val media = direct?.url ?: status?.media ?: return@LaunchedEffect
        val session = if (direct != null) "direct" else status?.session.orEmpty()
        if (session.isNotBlank() && (session != loadedSession || media != loadedMedia)) {
            val sameSession = session == loadedSession
            val position = if (sameSession) player.currentPosition.coerceAtLeast(0) else if (loadedSession.isEmpty()) resumeAt else 0L
            val play = if (sameSession) player.playWhenReady else true
            player.setMediaItem(MediaItem.fromUri(if (direct != null) media else "$origin/$media"), position)
            player.prepare()
            player.playWhenReady = play
            loadedSession = session
            loadedMedia = media
            failure = null
        }
    }
    LaunchedEffect(player, preparingDirect) {
        if (preparingDirect) {
            var activeSeconds = 0
            while (activeSeconds < 35 && !failedDirect) {
                delay(1000)
                if (player.playWhenReady) activeSeconds++
            }
            if (!failedDirect) reportDirectFailure()
        }
    }
    LaunchedEffect(interaction) {
        if (interaction > 0) { delay(2800); overlay = null }
    }
    LaunchedEffect(overlay) {
        while (overlay != null) {
            position = player.currentPosition.coerceAtLeast(0)
            duration = player.duration.coerceAtLeast(0)
            delay(500)
        }
    }
    fun show(label: String) {
        overlay = label
        position = player.currentPosition.coerceAtLeast(0)
        duration = player.duration.coerceAtLeast(0)
        interaction++
    }
    Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(focus)
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (remoteAction(event.nativeKeyEvent.keyCode, event.nativeKeyEvent.repeatCount)) {
                RemoteAction.TOGGLE -> {
                    if (player.playWhenReady) { player.pause(); show("Pausado") }
                    else { player.play(); show("Reproduzindo") }
                    true
                }
                RemoteAction.SEEK_BACK, RemoteAction.SEEK_FORWARD -> {
                    val forward = event.nativeKeyEvent.keyCode == 22
                    if (player.isCurrentMediaItemSeekable) {
                        player.seekTo(seekTarget(player.currentPosition, player.duration, if (forward) 10_000 else -10_000))
                        show(if (forward) "+10 s" else "−10 s")
                    } else show("Avanço indisponível nesta transmissão")
                    true
                }
                RemoteAction.NONE -> event.nativeKeyEvent.keyCode in setOf(23, 66, 160, 85)
            }
        }.focusable()) {
        AndroidView(factory = { ctx -> PlayerView(ctx).apply {
            this.player = player
            useController = false
            isFocusable = false
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        } }, update = { it.player = player }, onRelease = { it.player = null }, modifier = Modifier.fillMaxSize())
        overlay?.let { label ->
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .72f))
                .padding(horizontal = 32.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(direct?.title ?: status?.title.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, color = Color.White)
                    Text("${tvTime(position)} / ${if (duration > 0) tvTime(duration) else "--:--"}", color = Color.White)
                }
                if (duration > 0) LinearProgressIndicator(progress = { (position.toFloat() / duration).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (preparingDirect && !failedDirect) Text("Abrindo vídeo…",
            Modifier.align(Alignment.BottomCenter).background(Color.Black.copy(alpha = .85f)).padding(16.dp), color = Color.White)
        failure?.let { Text(it, Modifier.align(Alignment.BottomCenter).background(Color.Black.copy(alpha = .85f)).padding(16.dp), color = Color.White) }
    }
}

private fun tvTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
        else "%d:%02d".format(seconds / 60, seconds % 60)
}
