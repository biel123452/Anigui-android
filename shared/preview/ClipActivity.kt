package moe.twicestans.lumetela.preview

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerControlView

/** A real accelerated window for short clips, independent of the Studio and of Compose dialogs. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ClipActivity : ComponentActivity() {
    private var trailerId: String? = null
    private var videoUrl: String? = null
    private var audioUrl: String? = null
    private var compatibility: ThemeCompatibility? = null
    private var preparing: Job? = null
    private var compatiblePlayback = false
    private var web: WebView? = null
    private var player: ExoPlayer? = null
    private var texture: TextureView? = null
    private var transport: PlayerControlView? = null
    private var full = false
    private var playOnResume = true
    private var resumed = false
    private var firstFrame = false
    private var switching = false
    private var listenOnly = false
    private var usingSeparateAudio = false

    private lateinit var root: LinearLayout
    private lateinit var toolbar: LinearLayout
    private lateinit var stage: FrameLayout
    private lateinit var note: TextView
    private lateinit var fullButton: Button
    private var audioButton: Button? = null
    private val handler = Handler(Looper.getMainLooper())
    private val frameTimeout = object : Runnable {
        override fun run() {
            val engine = player ?: return
            if (!listenOnly && !firstFrame && engine.isPlaying && engine.currentPosition - frameStart >= 4_000) {
                fallbackToAudio()
            }
            if (resumed && !listenOnly && !firstFrame && preparing?.isActive != true) handler.postDelayed(this, 750)
        }
    }
    private var frameStart = 0L
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    private val tv get() = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        trailerId = intent.getStringExtra("youtube")?.takeIf(youtubeId::matches)
        videoUrl = intent.getStringExtra("video")?.takeIf(::isAnimeThemeVideo)
        audioUrl = intent.getStringExtra("audio")?.takeIf(::isAnimeThemeAudio)
        val themeId = intent.getStringExtra("themeId")
        if (themeId != null) compatibility = ThemeCompatibility(
            intent.getStringExtra("themeOrigin").orEmpty(), intent.getStringExtra("themeSession").orEmpty(), themeId)
        if (trailerId == null && videoUrl == null) { finish(); return }
        val caption = intent.getStringExtra("title").orEmpty().take(100)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        toolbar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val title = TextView(this).apply {
            text = caption; textSize = 17f; setTextColor(Color.WHITE)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        toolbar.addView(title, LinearLayout.LayoutParams(0, wrap, 1f))
        fullButton = button("Tela cheia") { setExpanded(true) }
        toolbar.addView(fullButton)
        val close = button("Fechar") { finish() }
        toolbar.addView(close)
        root.addView(toolbar, LinearLayout.LayoutParams(match, wrap))
        stage = FrameLayout(this)
        root.addView(stage, LinearLayout.LayoutParams(match, 0, 1f))
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(2), dp(8), dp(6))
        }
        note = TextView(this).apply {
            textSize = 14f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); visibility = View.GONE
        }
        actions.addView(note)
        if (trailerId != null) actions.addView(button("Abrir no YouTube") {
            val url = "https://www.youtube.com/watch?v=${requireNotNull(trailerId)}"
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))); finish() }
            catch (_: android.content.ActivityNotFoundException) { notice("Nenhum aplicativo pôde abrir o YouTube.") }
        })
        else {
            audioButton = button("Ouvir só o áudio") {
                if (listenOnly) playTheme(audio = false, reason = "")
                else if (compatibility != null) prepareCompatible(true)
                else playTheme(audio = true, reason = "Somente áudio")
            }
            actions.addView(audioButton)
            if (compatibility != null) actions.addView(button("Modo compatível") { prepareCompatible(false) })
        }
        root.addView(actions)
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(if (full) 0 else bars.left, if (full) 0 else bars.top,
                if (full) 0 else bars.right, if (full) 0 else bars.bottom)
            insets
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (full) setExpanded(false) else finish() }
        })
        if (tv) fullButton.requestFocus()
        if (trailerId == null) startTheme()
    }

    private fun button(label: String, click: () -> Unit) = Button(this).apply {
        val selected = intArrayOf(android.R.attr.state_focused)
        val pressed = intArrayOf(android.R.attr.state_pressed)
        val disabled = intArrayOf(-android.R.attr.state_enabled)
        fun fill(color: Int, border: Int, stroke: Int) = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(color)
            setStroke(dp(stroke), border)
        }
        backgroundTintList = null
        background = StateListDrawable().apply {
            addState(disabled, fill(0xFF141C29.toInt(), Color.TRANSPARENT, 1))
            addState(pressed, fill(0xFFC2F6E8.toInt(), Color.WHITE, 2))
            addState(selected, fill(0xFFA3E5CF.toInt(), Color.WHITE, 3))
            addState(intArrayOf(), fill(0xFF29354A.toInt(), 0xFF52637A.toInt(), 1))
        }
        setTextColor(ColorStateList(arrayOf(disabled, pressed, selected, intArrayOf()),
            intArrayOf(0xFFA2ADBC.toInt(), 0xFF063D31.toInt(), 0xFF063D31.toInt(), Color.WHITE)))
        layoutParams = LinearLayout.LayoutParams(wrap, dp(44)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        setPadding(dp(12), 0, dp(12), 0)
        text = label
        isAllCaps = false
        isFocusable = true
        setOnFocusChangeListener { _, focused -> elevation = dp(if (focused) 6 else 0).toFloat() }
        setOnClickListener { click() }
    }

    private fun prepareCompatible(audio: Boolean) {
        val relay = compatibility ?: return
        if (preparing?.isActive == true) return
        if (full) setExpanded(false)
        player?.pause()
        notice(if (audio) "Preparando áudio compatível no celular…" else "Preparando vídeo compatível no celular…")
        preparing = lifecycleScope.launch {
            val url = relay.prepare(audio)
            preparing = null
            if (url != null) playTheme(audio, if (audio) "Áudio compatível · AAC" else "Vídeo compatível · H.264 / AAC", compatibleUrl = url)
            else if (!audio) prepareCompatible(true)
            else notice("O modo compatível não ficou disponível. Confira o Estúdio no celular e tente novamente.")
        }
    }

    private fun notice(message: String) {
        note.text = message
        note.visibility = if (message.isBlank()) View.GONE else View.VISIBLE
    }

    private fun setExpanded(expanded: Boolean) {
        full = expanded
        ViewCompat.requestApplyInsets(root)
        toolbar.visibility = if (expanded) View.GONE else View.VISIBLE
        note.parent.let { (it as View).visibility = if (expanded) View.GONE else View.VISIBLE }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (expanded) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            if (!tv) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            web?.requestFocus()
            Toast.makeText(this, "Use Voltar para sair da tela cheia", Toast.LENGTH_SHORT).show()
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            if (!tv) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            fullButton.requestFocus()
        }
    }

    private fun aspectViewport(ratio: Float) = AspectRatioFrameLayout(this).apply {
        setAspectRatio(ratio)
        stage.addView(this, FrameLayout.LayoutParams(match, match, Gravity.CENTER))
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startTrailer(id: String) {
        if (web != null || !youtubeId.matches(id)) return
        val viewport = aspectViewport(16f / 9f)
        val view = WebView(this)
        web = view
        view.setBackgroundColor(Color.BLACK)
        // The window owns the accelerated compositor. Do not force a software or cached view layer.
        view.setLayerType(View.LAYER_TYPE_NONE, null)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.isForMainFrame || request.url.scheme != "https" || request.url.host != "www.youtube-nocookie.com"

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) trailerError()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (web === view) {
                    detachTrailer(view)
                    trailerError()
                }
                return true
            }
        }
        viewport.addView(view, FrameLayout.LayoutParams(match, match))
        view.loadDataWithBaseURL("https://$packageName/", trailerHtml(id), "text/html", "UTF-8", null)
    }

    private fun trailerError() {
        if (full) setExpanded(false)
        notice("O trailer não abriu. Tente no YouTube.")
    }

    private fun detachTrailer(view: WebView) {
        web = null
        (view.parent as? ViewGroup)?.removeView(view)
        stage.removeAllViews()
        view.destroy()
    }

    private fun startTheme() {
        val viewport = aspectViewport(16f / 9f)
        val videoOutput = TextureView(this)
        texture = videoOutput
        viewport.addView(videoOutput, FrameLayout.LayoutParams(match, match))
        val controls = PlayerControlView(this).apply {
            setShowNextButton(false)
            setShowPreviousButton(false)
            showTimeoutMs = 0
        }
        stage.addView(controls, FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM))
        transport = controls
        val renderers = DefaultRenderersFactory(this).setEnableDecoderFallback(true)
        val engine = ExoPlayer.Builder(this, renderers).build()
        player = engine
        engine.setVideoTextureView(videoOutput)
        controls.player = engine
        engine.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { if (!listenOnly) firstFrame = true }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.height > 0 && videoSize.width > 0) {
                    viewport.setAspectRatio(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height)
                }
            }
            override fun onTracksChanged(tracks: Tracks) {
                if (!listenOnly && tracks.containsType(C.TRACK_TYPE_VIDEO) && !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO)) {
                    handler.post { if (!listenOnly && !isFinishing) fallbackToAudio() }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                handler.post {
                    if (player !== engine || engine.playerError !== error || isFinishing) return@post
                    when {
                        !listenOnly && compatibility != null && !compatiblePlayback -> prepareCompatible(false)
                        !listenOnly -> fallbackToAudio()
                        !compatiblePlayback && compatibility != null -> prepareCompatible(true)
                        usingSeparateAudio -> playTheme(audio = true,
                            reason = "Somente áudio · faixa do arquivo original", trySeparate = false)
                        else -> {
                            if (full) setExpanded(false)
                            notice("Não foi possível reproduzir esta faixa do AnimeThemes.")
                        }
                    }
                }
            }
        })
        playTheme(audio = false, reason = "")
    }

    private fun fallbackToAudio() {
        if (listenOnly || switching || player == null) return
        if (full) setExpanded(false)
        if (compatibility != null) prepareCompatible(compatiblePlayback)
        else playTheme(audio = true, reason = "Vídeo indisponível · reproduzindo só o áudio")
    }

    private fun playTheme(audio: Boolean, reason: String, trySeparate: Boolean = true, compatibleUrl: String? = null) {
        val engine = player ?: return
        val separate = if (audio && trySeparate) audioUrl else null
        val url = compatibleUrl ?: separate ?: videoUrl ?: return
        val position = engine.currentPosition.coerceAtLeast(0)
        val shouldPlay = engine.playWhenReady || engine.playerError != null || engine.mediaItemCount == 0 || compatibleUrl != null
        switching = true
        listenOnly = audio
        compatiblePlayback = compatibleUrl != null
        usingSeparateAudio = compatibleUrl == null && separate != null
        firstFrame = false
        frameStart = position
        notice(reason)
        audioButton?.text = if (audio) "Tentar vídeo" else "Ouvir só o áudio"
        fullButton.isEnabled = !audio
        texture?.visibility = if (audio) View.INVISIBLE else View.VISIBLE
        engine.trackSelectionParameters = engine.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audio).build()
        engine.setMediaItem(MediaItem.fromUri(url), position)
        engine.prepare()
        playOnResume = shouldPlay
        engine.playWhenReady = resumed && shouldPlay
        handler.removeCallbacks(frameTimeout)
        if (resumed && !audio) handler.postDelayed(frameTimeout, 750)
        switching = false
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        trailerId?.let(::startTrailer)
        player?.playWhenReady = playOnResume
        if (player != null && !firstFrame && !listenOnly) handler.postDelayed(frameTimeout, 750)
    }

    override fun onPause() {
        resumed = false
        handler.removeCallbacks(frameTimeout)
        player?.let { playOnResume = it.playWhenReady; it.pause() }
        web?.let { it.onPause(); it.stopLoading(); detachTrailer(it) }
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        transport?.player = null
        transport = null
        player?.release()
        player = null
        web?.let(::detachTrailer)
        super.onDestroy()
    }
}
