package moe.twicestans.anigui.android.tv

import moe.twicestans.lumetela.preview.TvPairWire
import moe.twicestans.anigui.android.data.DebridTokenStore
import moe.twicestans.anigui.android.data.TorrentioConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.twicestans.anigui.android.MainActivity
import moe.twicestans.anigui.android.R
import moe.twicestans.anigui.android.data.AniService
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.selects.select

internal enum class TvPhase { Idle, Browsing, Preparing, Configure, Encoding, Original, Finalizing, Ready, Incomplete, Error }

internal fun tvBlackScreenAvailable(phase: TvPhase): Boolean =
    phase in setOf(TvPhase.Preparing, TvPhase.Encoding, TvPhase.Finalizing, TvPhase.Original, TvPhase.Ready)

internal fun tvBlackScreenShouldClose(previous: TvPhase, current: TvPhase): Boolean =
    !tvBlackScreenAvailable(current) || (current == TvPhase.Ready && previous != TvPhase.Ready)

internal data class TvState(
    val phase: TvPhase = TvPhase.Idle, val title: String = "", val media: TvMedia? = null,
    val url: String? = null, val encodedMs: Long = 0, val hasHls: Boolean = false,
    val hasMp4: Boolean = false, val message: String? = null, val subtitleInBrowser: Boolean = false,
    val sessionId: String? = null, val transport: TvTransport = TvTransport.Web,
    val dlnaAvailable: Boolean = false, val conversionId: String? = null,
    val bytesRead: Long = 0, val totalBytes: Long? = null, val elapsedMs: Long = 0,
    val canUseFastCaptions: Boolean = false, val rolling: Boolean = false, val temporary: Boolean = false,
    val dlnaDiscoverable: Boolean = false, val dlnaSearchReplies: Int = 0,
    val io: TvIoDetails? = null, val sourceBytes: Long? = null, val conversionPlan: String? = null,
    val workingOnSd: Boolean = false, val workingFree: Long? = null, val nextTitle: String? = null,
    val prefetch: TvPrefetchStatus? = null, val webConfigure: Boolean = false, val webDefaults: TvOptions? = null,
    val hybridRequest: String? = null
)

internal class TvTask(
    val video: TvSelection?, val reusedOptions: TvOptions? = null,
    val preparedInput: TvPreparedEpisode? = null, val configureOnTv: Boolean = false,
    val hybridRequest: String? = null
) {
    val browsing get() = video == null
    val selection get() = requireNotNull(video)
    var configureRequestedOnTv = true
    val prepareNext = Channel<Unit>(Channel.CONFLATED)
    var prefetch: TvPrefetchStatus? = null // Guarded by TvStudio's monitor.
    var preparedNext: TvPreparedEpisode? = null // Handed off after the worker joins.
    val options = Channel<TvOptions>(1)
    val quit = CompletableDeferred<Unit>()
    val fastCaptions = CompletableDeferred<Unit>()
    var hasStarted = false
    @Volatile var selectedOptions: TvOptions? = null
    @Volatile var nextRequested = false
    @Volatile var requestedQueue: TvQueue? = null
    @Volatile var requestedSelection: TvSelection? = null
    var requestedHybrid: String? = null // Guarded by TvStudio's monitor.
}

internal object TvStudio {
    private val mutableState = MutableStateFlow(TvState())
    val state = mutableState.asStateFlow()
    @Volatile private var active: TvTask? = null

    @Synchronized
    fun select(context: Context, selection: TvSelection): Boolean {
        if (Build.SUPPORTED_64_BIT_ABIS.isEmpty() || !android.os.Process.is64Bit()) {
            mutableState.value = TvState(TvPhase.Error, message = "O Estúdio de TV requer um Android de 64 bits.")
            return true
        }
        val current = active
        if (current != null) {
            if (!current.browsing || current.nextRequested || current.quit.isCompleted) return false
            current.requestedSelection = selection
            current.configureRequestedOnTv = false
            current.nextRequested = true
            current.quit.complete(Unit)
            return true
        }
        return launch(context, TvTask(selection))
    }

    @Synchronized fun startSite(context: Context): Boolean =
        active == null && launch(context, TvTask(null))

    private fun launch(context: Context, task: TvTask): Boolean {
        active = task
        val title = task.video?.title.orEmpty()
        mutableState.value = TvState(TvPhase.Preparing, title,
            message = if (task.browsing) "Ativando o site da TV…" else null)
        try {
            ContextCompat.startForegroundService(context, Intent(context, TvService::class.java))
        } catch (_: RuntimeException) {
            release(task, title, "O Android não deixou iniciar a transmissão. Tente com o LumeTela aberto.")
        }
        return true
    }

    @Synchronized fun claim(): TvTask? = active?.takeUnless { it.hasStarted }?.also { it.hasStarted = true }

    @Synchronized fun publish(task: TvTask, state: TvState) {
        if (active === task) mutableState.value = state.copy(
            nextTitle = if (task.selectedOptions != null && !task.nextRequested) task.video?.queue?.next?.title else null,
            prefetch = task.prefetch, hybridRequest = task.hybridRequest)
    }

    @Synchronized fun release(task: TvTask, title: String, error: String?) {
        if (active !== task) return
        active = null
        task.options.close()
        task.prepareNext.close()
        mutableState.value = if (error == null) TvState() else TvState(TvPhase.Error, title, message = error)
    }

    @Synchronized fun encode(options: TvOptions): Boolean {
        val task = active ?: return false
        if (mutableState.value.phase != TvPhase.Configure || !task.options.trySend(options).isSuccess) return false
        task.selectedOptions = options
        return true
    }

    @Synchronized fun requestPreparation(session: String): Boolean {
        val task = active ?: return false
        val status = mutableState.value
        if (status.sessionId != session || status.transport != TvTransport.Web ||
            status.nextTitle == null || task.quit.isCompleted || task.nextRequested ||
            task.prefetch?.phase in setOf(TvPrefetchPhase.Downloading, TvPrefetchPhase.Ready)) return false
        if (!task.prepareNext.trySend(Unit).isSuccess) return false
        updatePreparation(task, TvPrefetchStatus(TvPrefetchPhase.Downloading))
        return true
    }

    @Synchronized fun updatePreparation(task: TvTask, status: TvPrefetchStatus) {
        if (active !== task || task.nextRequested || task.quit.isCompleted) return
        task.prefetch = status
        mutableState.value = mutableState.value.copy(prefetch = status)
    }

    @Synchronized fun requestNext(session: String? = null, deferStop: Boolean = false): TvTask? {
        val task = active ?: return null
        if (session != null && mutableState.value.sessionId != session) return null
        if (task.quit.isCompleted || task.nextRequested || task.selectedOptions == null || task.video?.queue?.next == null) return null
        task.nextRequested = true
        mutableState.value = mutableState.value.copy(nextTitle = null, message = "Preparando o próximo episódio…")
        if (!deferStop) task.quit.complete(Unit)
        return task
    }

    @Synchronized fun requestSelection(session: String, queue: TvQueue, hybridRequest: String? = null): TvTask? {
        val task = active ?: return null
        if (mutableState.value.sessionId != session || mutableState.value.transport != TvTransport.Web ||
            task.quit.isCompleted || task.nextRequested) return null
        if (!task.browsing) task.selectedOptions = task.selectedOptions ?: task.reusedOptions ?: return null
        task.requestedQueue = queue
        task.requestedHybrid = hybridRequest
        task.nextRequested = true
        mutableState.value = mutableState.value.copy(nextTitle = null, message = "Abrindo vídeo do Acervo…")
        return task
    }

    @Synchronized fun requestDirectSelection(session: String, selection: TvSelection, hybridRequest: String? = null): TvTask? {
        val task = active ?: return null
        if (mutableState.value.sessionId != session || mutableState.value.transport != TvTransport.Web ||
            task.quit.isCompleted || task.nextRequested) return null
        if (!task.browsing) task.selectedOptions = task.selectedOptions ?: task.reusedOptions ?: return null
        task.requestedSelection = selection
        task.requestedHybrid = hybridRequest
        task.nextRequested = true
        mutableState.value = mutableState.value.copy(nextTitle = null, message = "Abrindo vídeo escolhido…")
        return task
    }

    @Synchronized fun configureFromWeb(session: String, payload: JSONObject, folder: String?): Boolean {
        val task = active ?: return false
        val state = mutableState.value
        if (state.sessionId != session || state.phase != TvPhase.Configure || !state.webConfigure) return false
        val options = tvWebOptions(requireNotNull(state.media), payload, folder ?: task.reusedOptions?.saveFolder)
        return encode(options)
    }

    @Synchronized fun continueWith(task: TvTask, selection: TvSelection): TvTask? {
        if (active !== task || !task.nextRequested) return null
        task.options.close()
        task.prepareNext.close()
        val prepared = if (task.requestedSelection == null && (task.requestedQueue == null || task.video?.queue?.next?.remotePath == selection.queue?.items?.getOrNull(selection.queue.index)?.remotePath))
            task.preparedNext else null
        if (prepared == null) task.preparedNext?.close()
        return TvTask(selection, task.selectedOptions, prepared,
            configureOnTv = task.configureRequestedOnTv && (task.requestedQueue != null || task.requestedSelection != null),
            hybridRequest = task.requestedHybrid).also {
            task.preparedNext = null
            it.hasStarted = true
            active = it
            mutableState.value = TvState(TvPhase.Preparing, selection.title, message = "Preparando o próximo episódio…")
        }
    }

    @Synchronized fun useFastCaptions() {
        if (mutableState.value.canUseFastCaptions) active?.fastCaptions?.complete(Unit)
    }

    @Synchronized fun stop() {
        active?.let { it.nextRequested = false; it.quit.complete(Unit) }
    }
}

class TvService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var work: Job? = null
    private val temporaryEpisodes = mutableListOf<File>()
    private val library by lazy { createTvSources(applicationContext) }
    private val artworkBusy = java.util.concurrent.Semaphore(1)
    private val themeCompatibility by lazy { TvThemeCompatibility(cacheDir, scope) }
    private val libraryBusy = java.util.concurrent.Semaphore(1)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == StopAction) {
            TvStudio.stop()
            if (work == null) stopSelf()
            return START_NOT_STICKY
        }
        val task = TvStudio.claim()
        if (task == null) {
            if (work == null) stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        try {
            manager.createNotificationChannel(NotificationChannel(ChannelId, "Transmissão para TV", NotificationManager.IMPORTANCE_LOW))
            val notice = notification()
            // AndroidX Core 1.15 masks out the API 35 mediaProcessing flag.
            when {
                Build.VERSION.SDK_INT >= 35 -> startForeground(
                    NotificationId, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                )
                Build.VERSION.SDK_INT >= 29 -> startForeground(
                    NotificationId, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
                else -> startForeground(NotificationId, notice)
            }
        } catch (error: RuntimeException) {
            // Log the exception type only; never include the session link or source URL.
            android.util.Log.w("LumeTelaTV", "TV foreground service rejected on API ${Build.VERSION.SDK_INT}: ${error.javaClass.simpleName}")
            TvStudio.release(task, task.video?.title.orEmpty(),
                "O Android não deixou iniciar o servidor de TV (${error.javaClass.simpleName}). Tente com o LumeTela aberto.")
            stopSelf()
            return START_NOT_STICKY
        }
        work = scope.launch {
            var current: TvTask = task
            var problem: String? = null
            try {
                while (true) {
                    problem = null
                    try {
                        if (current.browsing) runSite(current) else runTvTask(current)
                    } catch (e: CancellationException) {
                        if (!current.quit.isCompleted) problem = e.message?.takeIf { e is TvInterrupted }
                        if (!isActive) throw e
                    } catch (e: IOException) {
                        problem = e.message ?: "Falha ao abrir o vídeo ou a rede."
                    } catch (_: LinkageError) {
                        problem = "Este aparelho não é compatível com o motor de transcodificação."
                    } catch (_: Exception) {
                        problem = "A transmissão falhou. Tente outro arquivo, perfil ou faixa de legenda."
                    }
                    val queue = current.requestedQueue ?: current.video?.queue?.advance()
                    val next = queue?.items?.getOrNull(queue.index)
                    if (!current.nextRequested || (next == null && current.requestedSelection == null)) break
                    try {
                        val selection = current.requestedSelection ?: run {
                            val item = requireNotNull(next)
                            val service = AniService(applicationContext)
                            TvSelection(item.title, service.streamUrl(item.remotePath),
                                if (current.preparedNext != null && (current.requestedQueue == null || current.video?.queue?.next?.remotePath == item.remotePath)) "" else service.sessionCookie(), queue)
                        }
                        current = TvStudio.continueWith(current, selection) ?: break
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        problem = "Não foi possível abrir o próximo episódio do Acervo. Confira sua conexão e sessão."
                        break
                    }
                }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    current.preparedNext?.close()
                    current.preparedInput?.close()
                    temporaryEpisodes.forEach { it.deleteRecursively() }
                    temporaryEpisodes.clear()
                }
                withContext(NonCancellable + Dispatchers.Main) {
                    work = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    TvStudio.release(current, current.video?.title.orEmpty(), problem)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    @androidx.annotation.RequiresApi(35)
    override fun onTimeout(startId: Int, fgsType: Int) {
        TvStudio.stop()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 2, Intent(this, TvService::class.java).setAction(StopAction),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, ChannelId)
            .setSmallIcon(R.drawable.ic_lumetela_notification).setContentTitle("LumeTela · Estúdio de TV")
            .setContentText("Servidor local ativo · toque para voltar ao LumeTela")
            .setOngoing(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Encerrar", stop).build()).build()
    }

    private suspend fun runSite(task: TvTask) {
        if (task.quit.isCompleted) return
        val lan = wifiAddress() ?: throw IOException("Conecte o celular ao mesmo Wi-Fi da TV para iniciar.")
        val address = "http://${lan.address.hostAddress}:$TvPort"
        val state = TvState(TvPhase.Browsing, url = address, sessionId = tvToken(),
            message = "Site ativo. Escolha um vídeo na TV ou no celular.")
        val server = try { serveTv(lan, "") }
        catch (_: java.net.BindException) {
            throw IOException("A porta 8766 está em uso. Libere a porta no celular e tente novamente.")
        }
        server.use {
            TvStudio.publish(task, state)
            task.quit.await()
        }
    }

    private suspend fun runTvTask(task: TvTask): Unit = coroutineScope {
        val lan = wifiAddress() ?: throw IOException("Conecte o celular ao mesmo Wi-Fi da TV para iniciar.")
        // Remove abandoned cache from versions that did not keep a conversion history.
        File(cacheDir, "anigui-tv").deleteRecursively()
        val archive = TvArchive.get(this@TvService)
        val directory = archive.startSession()
        val finished = File(directory, "video.mp4")
        val owner = requireNotNull(coroutineContext[Job])
        val source = try { task.preparedInput ?: tvSource(this@TvService, task.selection) } catch (e: Exception) {
            archive.release(directory)
            throw e
        }
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LumeTela:TvSession")
        var localInput: TvHttp? = null
        var public: TvHttp? = null
        val localCopy = java.util.concurrent.atomic.AtomicReference<TvSource?>()
        val inputCache = java.util.concurrent.atomic.AtomicReference<TvRangeCache?>()
        val meter = TvIoMeter(source is RemoteTvSource, SystemClock.elapsedRealtime())
        if (source is RemoteTvSource) source.meter = meter
        val watchdog = launch {
            val began = SystemClock.elapsedRealtime()
            while (isActive) {
                withTimeoutOrNull(3_000) { task.quit.await() }
                if (task.quit.isCompleted) {
                    owner.cancel()
                    break
                }
                if (wifiAddress() != lan) {
                    owner.cancel(TvInterrupted("O Wi-Fi mudou. Inicie outra transmissão na rede da TV."))
                    break
                }
                if (SystemClock.elapsedRealtime() - began > SessionMaxMs) {
                    owner.cancel(TvInterrupted("A transmissão atingiu o limite de três horas."))
                    break
                }
                val phase = TvStudio.state.value.phase
                val usesCache = phase in setOf(TvPhase.Encoding, TvPhase.Finalizing, TvPhase.Ready, TvPhase.Incomplete)
                if (usesCache && !directory.isDirectory) {
                    owner.cancel(TvInterrupted("O armazenamento da conversão não está disponível. Reconecte o cartão SD e tente novamente."))
                    break
                }
                if (usesCache && directory.usableSpace < MinimumFreeBytes) {
                    owner.cancel(TvInterrupted("Pouco espaço livre no local de trabalho: ${tvSpace(directory.usableSpace)}. São necessários pelo menos ${tvSpace(MinimumFreeBytes)} de reserva, além dos trechos produzidos."))
                    break
                }
            }
        }
        val prefetchWorker = launch {
            for (ignored in task.prepareNext) downloadNext(task, requireNotNull(directory.parentFile))
        }
        try {
            wakeLock.acquire(SessionMaxMs)
            val loopback = InetAddress.getByName("127.0.0.1")
            val sourcePath = "/${tvToken()}/input"
            val readProgress = java.util.concurrent.atomic.AtomicReference<TvReadProgress?>(null)
            val preparedAt = SystemClock.elapsedRealtime()
            // The workspace is already on the selected volume, including its original copy.
            val preparedSource = if (source is RemoteTvSource) {
                source.prepare(directory, Long.MAX_VALUE, MinimumFreeBytes) { bytes, total ->
                    TvStudio.publish(task, TvState(TvPhase.Preparing, task.selection.title,
                        message = "A origem não permite ler por trechos. Preparando cópia temporária…",
                        bytesRead = bytes, totalBytes = total, elapsedMs = SystemClock.elapsedRealtime() - preparedAt,
                        io = meter.sample(SystemClock.elapsedRealtime())))
                }
            } else source
            localInput = TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }) { req ->
                if (req.path != sourcePath) TvResponse(404) else {
                    val progress = readProgress.get()
                    val working = localCopy.get() ?: inputCache.get() ?: preparedSource
                    val reply = working.read(req, "application/octet-stream")
                    val response = if (working !is RemoteTvSource && working !is TvRangeCache && reply.body != null)
                        reply.copy(body = meter.fromStorage(reply.body)) else reply
                    progress?.wrap(response) ?: response
                }
            }
            val inputUrl = "http://127.0.0.1:${localInput.port}$sourcePath"
            val media = tvProbe(inputUrl)
            val config = TvState(TvPhase.Configure, task.selection.title, media, sessionId = tvToken(), sourceBytes = (source as? RemoteTvSource)?.rangeSize,
                workingOnSd = archive.usesExternalWorkspace(directory), workingFree = directory.usableSpace)
            var publishedConfig = config
            if (task.configureOnTv || task.reusedOptions?.transport == TvTransport.Web) {
                public = try { serveTv(lan, task.selection.title, media, preparedSource, directory) }
                    catch (_: java.net.BindException) {
                        throw IOException("A porta 8766 está em uso. Libere a porta no celular e tente novamente.")
                    }
                publishedConfig = config.copy(url = "http://${lan.address.hostAddress}:$TvPort")
            }
            val reused = task.reusedOptions?.let { tvNextOptions(it, media) }
            if (task.reusedOptions != null && reused == null)
                publishedConfig = publishedConfig.copy(message = "As faixas ou opções do próximo episódio são diferentes. Revise as configurações antes de iniciar.")
            if (public != null && (task.configureOnTv || (task.reusedOptions != null && reused == null)))
                publishedConfig = publishedConfig.copy(webConfigure = true, webDefaults = reused)
            TvStudio.publish(task, publishedConfig)
            val opts = if (task.configureOnTv) task.options.receive() else reused ?: task.options.receive()
            task.selectedOptions = opts
            // Experimental burn-in consumes the same ranges in parallel.
            if (source is RemoteTvSource && opts.progressiveCaptions) {
                val budget = minOf(MaxCacheBytes / 2, maxOf(0, directory.usableSpace - MinimumFreeBytes) / 2)
                val size = source.rangeSize
                if (size != null && budget >= 1024 * 1024) {
                    inputCache.set(runCatching {
                        TvRangeCache(File(directory, "cloud-range-cache"), size, budget, meter,
                            { directory.usableSpace > MinimumFreeBytes + 1024 * 1024 }, source::read)
                    }.getOrNull())
                }
            }
            val stageClassic: suspend (TvState) -> Unit = { state ->
                if (preparedSource is RemoteTvSource) {
                    val started = SystemClock.elapsedRealtime()
                    localCopy.set(preparedSource.downloadForConversion(directory, Long.MAX_VALUE, MinimumFreeBytes) { bytes, total ->
                        val now = SystemClock.elapsedRealtime()
                        TvStudio.publish(task, state.copy(phase = TvPhase.Preparing,
                            message = "Baixando o original uma vez para usar na legenda e na conversão…",
                            bytesRead = bytes, totalBytes = total, elapsedMs = now - started, io = meter.sample(now)))
                    })
                }
            }
            val releaseConversionInput = {
                inputCache.getAndSet(null)?.close()
                localCopy.set(null)
                (source as? RemoteTvSource)?.releaseTemporaryCopy()
                Unit
            }
            if (opts.transport == TvTransport.Dlna) {
                public?.close()
                public = null
                runDlna(task, lan, config.copy(transport = TvTransport.Dlna, temporary = !opts.keepRecording),
                    preparedSource, directory, inputUrl, opts, readProgress, meter, stageClassic, releaseConversionInput)
                return@coroutineScope
            }
            if (public == null) public = try {
                serveTv(lan, task.selection.title, media, preparedSource, directory)
            } catch (_: java.net.BindException) {
                throw IOException("A porta 8766 está em uso. Libere a porta no celular e tente novamente.")
            }
            val address = "http://${lan.address.hostAddress}:$TvPort"
            var state = config.copy(url = address, temporary = !opts.keepRecording)
            if (opts.profile == TvProfile.Original) {
                TvStudio.publish(task, state.copy(phase = TvPhase.Original))
                awaitCancellation()
            }
            if (directory.usableSpace < MinimumFreeBytes) throw IOException("Livre no local de trabalho: ${tvSpace(directory.usableSpace)}. Necessária reserva de ${tvSpace(MinimumFreeBytes)} para criar o vídeo.")
            val encodeOpts = prepareTvEncoding(task, state, opts, directory, inputUrl, readProgress, meter, stageClassic)
            val screen = File(directory, if (encodeOpts.subtitleInBrowser) "master.m3u8" else "live.m3u8")
            state = state.copy(phase = TvPhase.Encoding, subtitleInBrowser = encodeOpts.subtitleInBrowser,
                conversionPlan = tvRunningPlan(media, encodeOpts))
            val encodedTime = AtomicLong()
            val status = launch { trackEncoding(task, state, encodedTime, directory, meter) { screen.isFile } }
            val encode = try { runTvEncoding(inputUrl, media, encodeOpts, directory, encodedTime) }
                finally {
                    status.cancelAndJoin()
                    releaseConversionInput()
                }
            val produced = tvLiveResult(directory, rolling = false, encodedMs = encodedTime.get())
            if (!encode.success || !screen.isFile || !produced.isComplete(media.durationMs)) {
                val expected = media.durationMs.takeIf { it > 0 }?.let { " de ${tvDurationLabel(it)}" }.orEmpty()
                val message = when {
                    encode.failure != null -> encode.failure.message + if (produced.durationMs > 0)
                        " Produzido: ${tvDurationLabel(produced.durationMs)}$expected." else ""
                    produced.durationMs > 0 -> "Conversão interrompida: ${tvDurationLabel(produced.durationMs)}$expected. " +
                        "Encerre a sessão e tente novamente. Se o vídeo estiver na nuvem, baixe-o primeiro."
                    else -> "A conversão não gerou vídeo para o site (TV-SEM-TRECHOS). Encerre a sessão e tente novamente."
                }
                val retry = if (encodeOpts.progressiveCaptions) " Se necessário, desative Gravar aos poucos." else ""
                TvStudio.publish(task, state.copy(phase = TvPhase.Incomplete, encodedMs = produced.durationMs, message = message + retry,
                    io = meter.sample(SystemClock.elapsedRealtime(), directory)))
                awaitCancellation()
            }
            state = state.copy(encodedMs = produced.durationMs, hasHls = true, message = null,
                io = meter.sample(SystemClock.elapsedRealtime(), directory))
            val outputBytes = directory.listFiles()?.filter { it.extension == "ts" }?.sumOf { it.length() } ?: 0
            val enoughSpace = tvHasMuxSpace(directory.usableSpace, outputBytes, MinimumFreeBytes)
            if (opts.keepRecording && opts.makeMp4 && enoughSpace) {
                val finalizing = state.copy(phase = TvPhase.Finalizing)
                val ticker = launch {
                    while (isActive) {
                        TvStudio.publish(task, finalizing.copy(io = meter.sample(SystemClock.elapsedRealtime(), directory)))
                        delay(500)
                    }
                }
                val temporary = File(directory, "finish.tmp")
                val made = try { runFfmpeg(tvMp4Args(directory), null) && temporary.renameTo(finished) }
                    finally { ticker.cancelAndJoin() }
                if (!made) {
                    temporary.delete()
                    state = state.copy(message = "HLS disponível. O celular não conseguiu gerar a cópia MP4.")
                }
            } else if (opts.keepRecording && opts.makeMp4) {
                state = state.copy(message = "HLS disponível. Faltou espaço para criar a cópia MP4.")
            }
            completeConversion(task, directory, state.copy(phase = TvPhase.Ready, hasMp4 = finished.isFile), encodeOpts)
            awaitCancellation()
        } finally {
            watchdog.cancel()
            withContext(NonCancellable) { prefetchWorker.cancelAndJoin() }
            if (!task.nextRequested) {
                task.preparedNext?.close()
                task.preparedNext = null
            }
            runCatching { public?.close() }
            runCatching { localInput?.close() }
            runCatching { source.close() }
            runCatching { inputCache.getAndSet(null)?.close() }
            if (wakeLock.isHeld) wakeLock.release()
            val retain = task.nextRequested && task.selectedOptions?.keepRecording == false
            archive.release(directory, preserveTemporary = retain)
            if (retain) temporaryEpisodes.add(directory)
        }
    }

    private suspend fun downloadNext(task: TvTask, volume: File) {
        val next = task.video?.queue?.next ?: return
        var copy: TvPreparedEpisode? = null
        try {
            val acervo = AniService(applicationContext)
            val cookie = acervo.sessionCookie()
            val workspace = TvPreparedEpisode.create(volume)
            copy = workspace
            val origin = tvSource(this, TvSelection(next.title, acervo.streamUrl(next.remotePath), cookie)) as RemoteTvSource
            var lastUpdate = Long.MIN_VALUE
            // Keep more free space than the current conversion requires, even on a shared volume.
            workspace.download(origin, MinimumFreeBytes * 2) { bytes, total ->
                val now = SystemClock.elapsedRealtime()
                if (lastUpdate == Long.MIN_VALUE || now - lastUpdate >= 350 || bytes == total) {
                    lastUpdate = now
                    TvStudio.updatePreparation(task, TvPrefetchStatus(TvPrefetchPhase.Downloading, bytes, total))
                }
            }
            task.preparedNext = workspace
            copy = null
            TvStudio.updatePreparation(task, TvPrefetchStatus(TvPrefetchPhase.Ready))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            TvStudio.updatePreparation(task, TvPrefetchStatus(TvPrefetchPhase.Failed,
                message = "Não foi possível baixar o episódio. Confira o espaço livre e a conexão do celular."))
        } finally {
            copy?.close()
        }
    }

    private suspend fun runDlna(
        task: TvTask, lan: LanAddress, config: TvState, source: TvSource,
        directory: File, inputUrl: String, opts: TvOptions,
        readProgress: java.util.concurrent.atomic.AtomicReference<TvReadProgress?>,
        meter: TvIoMeter, stageClassic: suspend (TvState) -> Unit, releaseInput: () -> Unit
    ): Unit = coroutineScope {
        val media = requireNotNull(config.media)
        if (opts.profile == TvProfile.Original) {
            if (!tvCanShareOriginalDlna(media.mimeType)) throw IOException(
                "O formato original não está disponível por DLNA. Escolha o perfil Leve para converter."
            )
            val size = source.read(TvRequest(true, "/", null), media.mimeType).use {
                it.length?.takeIf { n -> it.status == 200 && it.seekable && n > 0 }
            } ?: throw IOException("Não foi possível ler o tamanho do original para DLNA. Tente baixar o vídeo primeiro.")
            val video = TvDlnaVideo(config.title, media.mimeType, size, media.durationMs, converted = false) {
                source.read(it, media.mimeType)
            }
            withDlna(lan, video) { discovery ->
                while (currentCoroutineContext().isActive) {
                    TvStudio.publish(task, config.copy(phase = TvPhase.Original, dlnaAvailable = true,
                        dlnaDiscoverable = true, dlnaSearchReplies = discovery.searchReplies))
                    delay(1_000)
                }
            }
            return@coroutineScope
        }
        if (directory.usableSpace < MinimumFreeBytes) throw IOException("Livre no local de trabalho: ${tvSpace(directory.usableSpace)}. Necessária reserva de ${tvSpace(MinimumFreeBytes)} para converter o vídeo.")
        val live = TvDlnaLive(directory, rolling = false)
        val stream = TvDlnaVideo(config.title, TvDlnaLiveMime, null, 0, converted = true, read = live::serve)
        try {
            withDlna(lan, stream, available = { live.available }) { discovery ->
                val announced = config.copy(dlnaDiscoverable = true)
                val encodeOpts = prepareTvEncoding(task, announced, opts.copy(subtitleInBrowser = false),
                    directory, inputUrl, readProgress, meter, stageClassic, discovery)
                val encodedTime = AtomicLong()
                val encoding = announced.copy(phase = TvPhase.Encoding, conversionPlan = tvRunningPlan(media, encodeOpts))
                val status = launch {
                    trackEncoding(task, encoding, encodedTime, directory, meter, discovery) { live.available }
                }
                val encode = try { runTvEncoding(inputUrl, media, encodeOpts, directory, encodedTime) }
                    finally {
                        status.cancelAndJoin()
                        releaseInput()
                    }
                val result = tvLiveResult(directory, rolling = false, encodedMs = encodedTime.get())
                val complete = encode.success && result.isComplete(media.durationMs)
                live.finish(complete)
                val terminal = if (complete) {
                    discovery.refresh()
                    announced.copy(phase = TvPhase.Ready, encodedMs = result.durationMs, dlnaAvailable = true,
                        dlnaSearchReplies = discovery.searchReplies, io = meter.sample(SystemClock.elapsedRealtime(), directory))
                } else {
                    val detail = if (result.durationMs > 0 && media.durationMs > 0)
                        " Produzido: ${tvDurationLabel(result.durationMs)} de ${tvDurationLabel(media.durationMs)}." else ""
                    announced.copy(phase = TvPhase.Incomplete, encodedMs = result.durationMs,
                        dlnaSearchReplies = discovery.searchReplies, io = meter.sample(SystemClock.elapsedRealtime(), directory),
                        message = (encode.failure?.message ?: "A transmissão DLNA foi interrompida.") + detail +
                            if (encodeOpts.progressiveCaptions) " Se necessário, desative Gravar aos poucos."
                            else "")
                }
                if (complete) {
                    completeConversion(task, directory, terminal, encodeOpts)
                    val completed = TvStudio.state.value
                    while (currentCoroutineContext().isActive) {
                        delay(1_000)
                        TvStudio.publish(task, completed.copy(dlnaSearchReplies = discovery.searchReplies))
                    }
                } else {
                    TvStudio.publish(task, terminal)
                    awaitCancellation()
                }
            }
        } finally {
            live.finish(false)
        }
    }

    private fun completeConversion(task: TvTask, directory: File, state: TvState, opts: TvOptions) {
        if (!opts.keepRecording) {
            TvStudio.publish(task, state.copy(message = "Transmissão concluída. O vídeo temporário fica disponível até encerrar a sessão."))
            return
        }
        if (opts.audioTrack != null && (!File(directory, TvArchiveAudio).isFile || File(directory, TvArchiveAudio).length() == 0L))
            throw IOException("O áudio para o arquivo não foi concluído. Tente novamente.")
        val archive = TvArchive.get(this)
        archive.complete(directory, state, opts)
        opts.saveFolder?.let(Uri::parse)?.let { archive.saveInFolder(directory.name, it) }
        TvStudio.publish(task, state.copy(conversionId = directory.name))
    }

    private suspend fun withDlna(lan: LanAddress, video: TvDlnaVideo, available: () -> Boolean = { true },
        block: suspend (TvSsdp) -> Unit) {
        val device = TvDlna("http://${lan.address.hostAddress}:$TvPort", video, available = available)
        val peerAllowed: (InetAddress) -> Boolean = { sameSubnet(lan.address, it, lan.prefixLength) }
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        val multicast = wifi.createMulticastLock("LumeTela:DLNA").apply { setReferenceCounted(false) }
        try {
            val http = try {
                TvHttp(lan.address, TvPort, peerAllowed, requireLocalHost = true, allowDlna = true, serve = device::route)
            } catch (_: java.net.BindException) {
                throw IOException("A porta 8766 está em uso. Libere a porta no celular e tente novamente.")
            }
            http.use {
                val discovery = try {
                    multicast.acquire()
                    TvSsdp(device, lan.address, peerAllowed) { lan.network.bindSocket(it) }
                } catch (_: IOException) {
                    throw IOException("Não foi possível anunciar o LumeTela por DLNA no Wi-Fi. Tente novamente ou use o Site local.")
                } catch (_: SecurityException) {
                    throw IOException("O Android não permitiu a descoberta DLNA. Tente novamente ou use o Site local.")
                }
                discovery.use { block(it) }
            }
        } finally {
            if (multicast.isHeld) multicast.release()
        }
    }

    private suspend fun prepareTvEncoding(
        task: TvTask, state: TvState, opts: TvOptions, directory: File, inputUrl: String,
        readProgress: java.util.concurrent.atomic.AtomicReference<TvReadProgress?>, meter: TvIoMeter,
        stageClassic: suspend (TvState) -> Unit, discovery: TvSsdp? = null
    ): TvOptions = coroutineScope {
        FFmpegKitConfig.setFontDirectory(this@TvService, "/system/fonts", mapOf(
            "Arial" to "Roboto", "Helvetica" to "Roboto", "sans-serif" to "Roboto"
        ))
        if (opts.sidecar != null) return@coroutineScope opts.copy(sidecar = copySubtitle(Uri.parse(opts.sidecar), directory))
        val subtitle = opts.subtitle
        if (subtitle == null || subtitle.isBitmap || opts.subtitleInBrowser || opts.progressiveCaptions) return@coroutineScope opts
        stageClassic(state)
        val output = File(directory, "captions.mkv")
        val readMeter = TvReadProgress()
        val started = SystemClock.elapsedRealtime()
        val fast = opts.transport == TvTransport.Web
        readProgress.set(readMeter)
        val job = async { runFfmpeg(tvExtractSubtitleArgs(inputUrl, subtitle, output), null) }
        val monitor = launch {
            var lastActivity = -1L
            var lastActiveAt = started
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val read = readMeter.snapshot()
                if (read.activity != lastActivity) {
                    lastActivity = read.activity
                    lastActiveAt = now
                }
                if (output.length() > 64 * 1024 * 1024)
                    throw IOException("A faixa de legenda ou suas fontes excedem 64 MB. Use uma legenda separada.")
                if (now - lastActiveAt > StallMs)
                    throw IOException("A leitura da legenda ficou sem resposta. Tente uma legenda separada ou o modo Legenda na TV.")
                TvStudio.publish(task, state.copy(phase = TvPhase.Preparing,
                    message = "Extraindo a legenda e suas fontes para gravar na imagem…",
                    bytesRead = read.bytes, totalBytes = read.total, elapsedMs = now - started,
                    canUseFastCaptions = fast, dlnaSearchReplies = discovery?.searchReplies ?: 0, io = meter.sample(now, directory)))
                delay(350)
            }
        }
        try {
            val success = select<Boolean?> {
                job.onAwait { it }
                if (fast) task.fastCaptions.onAwait { null }
            }
            if (success == null) {
                job.cancelAndJoin()
                output.delete()
                opts.copy(subtitleInBrowser = true)
            } else {
                if (!success || output.length() !in 1..(64L * 1024 * 1024))
                    throw IOException("Não foi possível extrair a legenda completa. Tente uma legenda separada ou outra faixa.")
                opts.copy(sidecar = output.absolutePath)
            }
        } finally {
            monitor.cancelAndJoin()
            readProgress.set(null)
        }
    }

    private suspend fun trackEncoding(
        task: TvTask, state: TvState, time: AtomicLong, directory: File, meter: TvIoMeter,
        discovery: TvSsdp? = null, available: () -> Boolean
    ) {
        val started = SystemClock.elapsedRealtime()
        var last = -1L
        var lastActiveAt = started
        var wasPlayable = false
        while (currentCoroutineContext().isActive) {
            val now = SystemClock.elapsedRealtime()
            val position = time.get()
            if (position > last) { last = position; lastActiveAt = now }
            if (now - lastActiveAt > StallMs)
                throw IOException("O vídeo ficou sem avançar. Confira a conexão ou tente um perfil mais leve.")
            if (state.rolling && state.subtitleInBrowser) tvPruneLiveCaptions(directory)
            val playable = available()
            if (playable && !wasPlayable) discovery?.refresh()
            wasPlayable = playable
            TvStudio.publish(task, state.copy(encodedMs = position, elapsedMs = now - started,
                hasHls = discovery == null && playable, dlnaAvailable = discovery != null && playable,
                dlnaSearchReplies = discovery?.searchReplies ?: 0, io = meter.sample(now, directory)))
            delay(350)
        }
    }

    private fun serveTv(
        lan: LanAddress, title: String, media: TvMedia? = null, source: TvSource? = null, directory: File? = null
    ) = TvHttp(lan.address, TvPort, peerAllowed = { sameSubnet(lan.address, it, lan.prefixLength) },
        requireLocalHost = true) { request ->
        val themeMedia = tvThemeMediaPath.matchEntire(request.path)
        if (themeMedia != null) {
            val (session, id, mode, _) = themeMedia.destructured
            if (TvStudio.state.value.sessionId == session) themeCompatibility.serve(request, session, id, mode)
            else TvResponse(404)
        } else {
        val control = tvControlPath.matchEntire(request.path)?.takeIf { request.post }
        if (control != null) {
            val (session, action) = control.destructured
            if (TvStudio.state.value.sessionId != session) TvResponse(409)
            else if (action == "pair") {
                val payload = JSONObject(String(request.body ?: ByteArray(0), Charsets.UTF_8))
                val encrypted = TvPairing.claim(applicationContext, session, payload.optString("proof"))
                if (encrypted == null) TvResponse(409)
                else tvBytes(JSONObject().put("data", encrypted).toString().toByteArray(), "application/json; charset=utf-8")
            } else if (action == "hybrid") {
                if (!libraryBusy.tryAcquire()) TvResponse(503)
                else try {
                    val payload = JSONObject(String(request.body ?: ByteArray(0), Charsets.UTF_8))
                    val key = DebridTokenStore(applicationContext).readTvKey()
                    val clear = key?.let { runCatching { TvPairWire.open(it, "hybrid/$session", payload.optString("data")) }.getOrNull() }
                    if (clear == null) TvResponse(409) else {
                        val media = JSONObject(clear)
                        val now = System.currentTimeMillis() / 1000
                        val requestId = media.optString("request").takeIf { it.matches(Regex("[a-f0-9]{32}")) }
                        val reservation = if (requestId == null || media.optLong("expires") !in now..(now + 90)) null else when (media.optString("source")) {
                            "acervo" -> {
                                val queue = runBlocking { library.pairedAcervo(media.optString("path")) }
                                TvStudio.requestSelection(session, queue, requestId)
                            }
                            "stremio" -> {
                                val config = DebridTokenStore(applicationContext).readTorrentio()?.let(TorrentioConfig::parse)
                                val url = media.optString("url").toHttpUrlOrNull()?.let { config?.mediaUrl(it) }
                                url?.let { TvStudio.requestDirectSelection(session, TvSelection(media.optString("title").take(300), it), requestId) }
                            }
                            else -> null
                        }
                        if (reservation == null) TvResponse(409)
                        else TvResponse(200, length = 0, close = { reservation.quit.complete(Unit) })
                    }
                } catch (_: Exception) { webError("Não foi possível preparar esta fonte no Estúdio.") }
                finally { libraryBusy.release() }
            } else if (action == "prepare") TvResponse(if (TvStudio.requestPreparation(session)) 200 else 409)
            else if (action == "next") {
                val reserved = TvStudio.requestNext(session, deferStop = true)
                if (reserved == null) TvResponse(409)
                else TvResponse(200, length = 0, close = { reserved.quit.complete(Unit) })
            } else if (action == "configure") {
                try {
                    val payload = JSONObject(String(request.body ?: ByteArray(0), Charsets.UTF_8))
                    TvResponse(if (TvStudio.configureFromWeb(session, payload, TvDestination.current(applicationContext)?.toString())) 200 else 409)
                } catch (e: Exception) { webError(e.message ?: "Opções inválidas.") }
            } else if (action == "theme") {
                val payload = JSONObject(String(request.body ?: ByteArray(0), Charsets.UTF_8))
                themeCompatibility.prepare(session, payload.optString("id"), payload.optString("mode"))
            } else if (action == "artwork") {
                if (!artworkBusy.tryAcquire()) TvResponse(503)
                else try {
                    val payload = JSONObject(String(request.body ?: ByteArray(0), Charsets.UTF_8))
                    val result = runBlocking {
                        withTimeoutOrNull(7_000) { library.tileArtwork(payload.optString("source"), payload.optString("id")) }
                    }
                    if (result == null) TvResponse(503)
                    else tvBytes(result.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8")
                } catch (_: Exception) { TvResponse(404) }
                finally { artworkBusy.release() }
            } else if (!libraryBusy.tryAcquire()) TvResponse(503)
            else try {
                val payload = JSONObject(String(request.body ?: ByteArray(0), Charsets.UTF_8))
                val sourceName = payload.optString("source", "acervo")
                if (action == "select") {
                    val selected = runBlocking { library.select(sourceName, payload.optString("id")) }
                    val reserved = when (selected) {
                        is TvSourceSelection.Acervo -> TvStudio.requestSelection(session, selected.queue)
                        is TvSourceSelection.Direct -> TvStudio.requestDirectSelection(session, selected.selection)
                    }
                    if (reserved == null) TvResponse(409)
                    else TvResponse(200, length = 0, close = { reserved.quit.complete(Unit) })
                } else {
                    val result = runBlocking {
                        when (action) {
                            "browse" -> library.browse(sourceName, payload.optString("id"))
                            "details" -> library.titleDetails(sourceName, payload.optString("id"))
                            else -> library.search(sourceName, payload.optString("query"), payload.optString("kind"), payload.optString("shelf"))
                        }
                    }
                    if (action == "details") themeCompatibility.register(session, result.optJSONArray("themes"))
                    tvBytes(result.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8")
                }
            } catch (e: Exception) { webError(e.message ?: "Não foi possível acessar o Acervo.") }
            finally { libraryBusy.release() }
        } else tvRoute(request, "/", title, TvStudio.state.value, media?.mimeType ?: "application/octet-stream",
            { req, mime -> source?.read(req, mime) ?: TvResponse(404) }, directory) { name ->
            assets.open("tv/$name").use { it.readBytes() }
        }
        }
    }

    private fun webError(message: String): TvResponse {
        val bytes = JSONObject().put("message", message.take(300)).toString().toByteArray(Charsets.UTF_8)
        return TvResponse(400, "application/json; charset=utf-8", bytes.size.toLong(), body = java.io.ByteArrayInputStream(bytes))
    }

    private fun wifiAddress(): LanAddress? {
        val manager = getSystemService(ConnectivityManager::class.java)
        // The app's default route can be a VPN or mobile data while the TV uses Wi-Fi.
        val active = manager.activeNetwork
        return (listOfNotNull(active) + manager.allNetworks).asSequence().distinct()
            .filter { network ->
                manager.getNetworkCapabilities(network)?.let {
                    it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                } == true
            }.mapNotNull { network ->
                manager.getLinkProperties(network)?.linkAddresses
                    ?.firstOrNull { it.address.address.size == 4 && it.address.isSiteLocalAddress && it.prefixLength in 1..30 }
                    ?.let { LanAddress(it.address, it.prefixLength, network) }
            }.firstOrNull()
    }

    private fun copySubtitle(uri: Uri, directory: File): String {
        val name = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0).orEmpty() else "" }.orEmpty()
        val ext = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        if (ext !in setOf("ass", "ssa", "srt", "vtt")) throw IOException("Escolha uma legenda .ass, .ssa, .srt ou .vtt.")
        val destination = File(directory, "caption.$ext")
        contentResolver.openInputStream(uri)?.use { input ->
            destination.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val size = input.read(buffer)
                    if (size == -1) break
                    total += size
                    if (total > 16 * 1024 * 1024) throw IOException("A legenda deve ter até 16 MB.")
                    output.write(buffer, 0, size)
                }
            }
        } ?: throw IOException("Não foi possível ler a legenda escolhida.")
        return destination.absolutePath
    }

    private companion object {
        const val SessionMaxMs = 3 * 60 * 60 * 1000L
        const val MaxCacheBytes = 8L * 1024 * 1024 * 1024
        const val MinimumFreeBytes = 256L * 1024 * 1024
        const val StallMs = 75_000L
        const val TvPort = 8766
        const val NotificationId = 3519
        const val ChannelId = "anigui-tv"
        const val StopAction = "moe.twicestans.anigui.android.STOP_TV"
    }
}

private class TvInterrupted(message: String) : CancellationException(message)
private data class LanAddress(val address: InetAddress, val prefixLength: Int, val network: Network)

private fun tvToken(): String {
    val alphabet = "23456789abcdefghjkmnpqrstuvwxyz"
    val random = SecureRandom()
    return buildString { repeat(12) { append(alphabet[random.nextInt(alphabet.length)]) } }
}

private suspend fun tvProbe(url: String): TvMedia {
    val completed = CompletableDeferred<com.arthenica.ffmpegkit.MediaInformationSession>()
    val command = listOf("-v", "error", "-print_format", "json", "-show_format", "-show_streams",
        "-rw_timeout", "15000000", "-protocol_whitelist", TvInputProtocols, "-format_whitelist", TvInputFormats,
        "-i", url).joinToString(" ")
    val session = FFprobeKit.getMediaInformationFromCommandAsync(command, { completed.complete(it) }, {}, 3_000)
    val probe = try { withTimeout(35_000) { completed.await() } }
    catch (_: TimeoutCancellationException) {
        throw IOException("A leitura do vídeo demorou demais. Tente baixar o arquivo primeiro.")
    } finally {
        if (!completed.isCompleted) {
            FFmpegKit.cancel(session.sessionId)
            withContext(NonCancellable) { completed.await() }
        }
    }
    val json = probe.mediaInformation?.allProperties ?: throw IOException(
        "Não foi possível ler este vídeo. Use um arquivo de vídeo local ou um link direto HTTPS, como MP4 ou MKV."
    )
    val streams = json.optJSONArray("streams") ?: throw IOException("O arquivo não contém faixas de vídeo.")
    val rows = (0 until streams.length()).mapNotNull { streams.optJSONObject(it) }
    val video = rows.firstOrNull { it.optString("codec_type") == "video" && it.optJSONObject("disposition")?.optInt("attached_pic") != 1 }
        ?: throw IOException("O arquivo não contém vídeo.")
    fun bitrate(stream: JSONObject): Long? {
        val tags = stream.optJSONObject("tags")
        return tvReadBitrate(stream.optString("bit_rate"), tags?.optString("BPS"), tags?.optString("BPS-eng"))
    }
    fun tracks(type: String) = rows.filter { it.optString("codec_type") == type }.mapIndexed { ordinal, stream ->
        val codec = stream.optString("codec_name", "desconhecido")
        val tags = stream.optJSONObject("tags")
        val details = listOfNotNull(
            tags?.optString("language")?.takeIf { it.isNotBlank() && it != "und" },
            tags?.optString("title")?.takeIf { it.isNotBlank() }?.take(55), codec.uppercase(java.util.Locale.ROOT)
        ).joinToString(" · ")
        TvTrack(stream.optInt("index"), ordinal, "${ordinal + 1} · $details", codec, bitrate(stream),
            stream.optInt("channels").takeIf { it > 0 })
    }
    val rates = video.optString("avg_frame_rate").split('/')
    val fps = rates.getOrNull(0)?.toDoubleOrNull()?.let { n ->
        (rates.getOrNull(1)?.toDoubleOrNull() ?: 1.0).takeIf { it > 0 }?.let { n / it }
    } ?: 0.0
    val format = json.optJSONObject("format") ?: JSONObject()
    val mime = when (format.optString("format_name").substringBefore(',')) {
        "mov" -> "video/mp4"
        "matroska", "webm" -> "video/x-matroska"
        "mpegts" -> "video/mp2t"
        "avi" -> "video/x-msvideo"
        else -> "application/octet-stream"
    }
    fun seconds(value: String) = value.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val tag = video.optJSONObject("tags")?.optString("DURATION").orEmpty().split(':')
    val tagSeconds = if (tag.size == 3) {
        val hours = tag[0].toIntOrNull()
        val minutes = tag[1].toIntOrNull()
        val tail = tag[2].toDoubleOrNull()
        if (hours != null && hours >= 0 && minutes != null && minutes in 0..59 && tail != null && tail >= 0 && tail < 60)
            hours * 3_600.0 + minutes * 60 + tail else null
    } else null
    val expectedSeconds = seconds(video.optString("duration"))
        ?: tagSeconds?.takeIf { it > 0 } ?: seconds(format.optString("duration")) ?: 0.0
    return TvMedia(video.optInt("width"), video.optInt("height"), fps,
        (expectedSeconds * 1000).toLong(),
        tracks("audio"), tracks("subtitle"), mime,
        video.optString("color_transfer").takeIf { it in setOf("smpte2084", "arib-std-b67") },
        video.optString("codec_name", "desconhecido"), bitrate(video),
        primaries = video.optString("color_primaries").takeIf { it in setOf("bt709", "bt2020", "smpte170m", "smpte240m", "bt470m", "bt470bg", "smpte431", "smpte432", "film") },
        transfer = video.optString("color_transfer").takeIf { it in setOf("bt709", "smpte170m", "smpte240m", "bt470m", "gamma22", "gamma28", "iec61966-2-1", "bt2020-10", "bt2020-12", "smpte2084", "arib-std-b67") && it != "bt470m" },
        matrix = video.optString("color_space").takeIf { it in setOf("bt709", "bt2020nc", "bt2020c", "smpte170m", "smpte240m", "bt470bg", "fcc") },
        range = video.optString("color_range").takeIf { it == "pc" || it == "tv" },
        pixelFormat = video.optString("pix_fmt").takeIf { it.isNotBlank() },
        videoBits = tvBitDepth(video.optString("bits_per_raw_sample"), video.optString("pix_fmt")),
        dolbyVision = video.optString("codec_tag_string") in setOf("dvh1", "dvhe", "dav1") ||
            video.optJSONArray("side_data_list")?.let { list ->
                (0 until list.length()).any { list.optJSONObject(it)?.optString("side_data_type")
                    ?.let { type -> type.contains("DOVI", true) || type.contains("Dolby Vision", true) } == true }
            } == true)
}

internal suspend fun runFfmpeg(
    args: List<String>, progress: AtomicLong?,
    failure: java.util.concurrent.atomic.AtomicReference<TvEncodeFailure?>? = null
): Boolean {
    val completed = CompletableDeferred<Boolean>()
    val session = FFmpegKit.executeWithArgumentsAsync(args.toTypedArray(), {
        completed.complete(ReturnCode.isSuccess(it.returnCode))
    }, { /* Never surface raw native logs: they can contain private paths or URLs. */ }, { stats ->
        progress?.set(stats.time.toLong().coerceAtLeast(0))
    })
    return try {
        val success = completed.await()
        // Session completion can precede delivery of native logs.
        if (!success && failure != null) {
            val reports = session.getAllLogs(750).asSequence().mapNotNull { tvEncodeFailure(it.message.orEmpty()) }.toList()
            failure.set(reports.firstOrNull { it != TvEncodeFailure.Source } ?: reports.firstOrNull())
        }
        success
    } finally {
        if (!completed.isCompleted) {
            FFmpegKit.cancel(session.sessionId)
            withContext(NonCancellable) { completed.await() }
        }
    }
}
