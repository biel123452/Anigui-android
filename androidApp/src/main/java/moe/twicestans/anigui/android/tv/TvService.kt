package moe.twicestans.anigui.android.tv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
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
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

internal enum class TvPhase { Idle, Preparing, Configure, Encoding, Original, Finalizing, Ready, Incomplete, Error }

internal data class TvState(
    val phase: TvPhase = TvPhase.Idle, val title: String = "", val media: TvMedia? = null,
    val url: String? = null, val encodedMs: Long = 0, val hasHls: Boolean = false,
    val hasMp4: Boolean = false, val message: String? = null, val subtitleInBrowser: Boolean = false,
    val sessionId: String? = null
)

internal class TvTask(val selection: TvSelection) {
    val options = Channel<TvOptions>(1)
    val quit = CompletableDeferred<Unit>()
    var hasStarted = false
}

internal object TvStudio {
    private val mutableState = MutableStateFlow(TvState())
    val state = mutableState.asStateFlow()
    @Volatile private var active: TvTask? = null

    @Synchronized
    fun select(context: Context, selection: TvSelection): Boolean {
        if (active != null) return false
        if (Build.SUPPORTED_64_BIT_ABIS.isEmpty() || !android.os.Process.is64Bit()) {
            mutableState.value = TvState(TvPhase.Error, message = "O Estúdio de TV requer um Android de 64 bits.")
            return true
        }
        val task = TvTask(selection)
        active = task
        mutableState.value = TvState(TvPhase.Preparing, selection.title)
        try {
            ContextCompat.startForegroundService(context, Intent(context, TvService::class.java))
        } catch (_: RuntimeException) {
            release(task, selection.title, "O Android não deixou iniciar a transmissão. Tente com o AniGUI aberto.")
        }
        return true
    }

    @Synchronized fun claim(): TvTask? = active?.takeUnless { it.hasStarted }?.also { it.hasStarted = true }

    @Synchronized fun publish(task: TvTask, state: TvState) {
        if (active === task) mutableState.value = state
    }

    @Synchronized fun release(task: TvTask, title: String, error: String?) {
        if (active !== task) return
        active = null
        task.options.close()
        mutableState.value = if (error == null) TvState() else TvState(TvPhase.Error, title, message = error)
    }

    @Synchronized fun encode(options: TvOptions): Boolean =
        mutableState.value.phase == TvPhase.Configure && active?.options?.trySend(options)?.isSuccess == true

    fun stop() { active?.quit?.complete(Unit) }
}

class TvService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var work: Job? = null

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
            android.util.Log.w("AniGuiTV", "TV foreground service rejected on API ${Build.VERSION.SDK_INT}: ${error.javaClass.simpleName}")
            TvStudio.release(task, task.selection.title,
                "O Android não deixou iniciar o servidor de TV (${error.javaClass.simpleName}). Tente com o AniGUI aberto.")
            stopSelf()
            return START_NOT_STICKY
        }
        work = scope.launch {
            var problem: String? = null
            try {
                runTvTask(task)
            } catch (e: CancellationException) {
                if (!task.quit.isCompleted) problem = e.message?.takeIf { e is TvInterrupted }
            } catch (e: IOException) {
                problem = e.message ?: "Falha ao abrir o vídeo ou a rede."
            } catch (_: LinkageError) {
                problem = "Este aparelho não é compatível com o motor de transcodificação."
            } catch (_: Exception) {
                problem = "A transmissão falhou. Tente outro arquivo, perfil ou faixa de legenda."
            } finally {
                withContext(NonCancellable + Dispatchers.Main) {
                    work = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    TvStudio.release(task, task.selection.title, problem)
                    // A new user action happens after this main-thread block, so it can start a new service.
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
            .setSmallIcon(R.drawable.ic_anigui).setContentTitle("AniGUI · Estúdio de TV")
            .setContentText("Servidor local ativo · toque para voltar ao AniGUI")
            .setOngoing(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Encerrar", stop).build()).build()
    }

    private suspend fun runTvTask(task: TvTask): Unit = coroutineScope {
        val lan = wifiAddress() ?: throw IOException("Conecte o celular ao mesmo Wi-Fi da TV para iniciar.")
        val root = File(cacheDir, "anigui-tv").apply { mkdirs() }
        root.listFiles()?.forEach { it.deleteRecursively() }
        val directory = java.nio.file.Files.createTempDirectory(root.toPath(), "session-").toFile()
        val finished = File(directory, "video.mp4")
        val owner = requireNotNull(coroutineContext[Job])
        val source = try { tvSource(this@TvService, task.selection) } catch (e: Exception) {
            directory.deleteRecursively()
            throw e
        }
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AniGUI:TvSession")
        var localInput: TvHttp? = null
        var public: TvHttp? = null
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
                if (usesCache && directory.usableSpace < MinimumFreeBytes) {
                    owner.cancel(TvInterrupted("Pouco espaço livre. Remova arquivos ou use o modo Original."))
                    break
                }
                if (usesCache && (directory.listFiles()?.sumOf { it.length() } ?: 0) > MaxCacheBytes) {
                    owner.cancel(TvInterrupted("O vídeo atingiu o limite de cache. Escolha um perfil mais leve ou use um arquivo já baixado."))
                    break
                }
            }
        }
        try {
            wakeLock.acquire(SessionMaxMs)
            val loopback = InetAddress.getByName("127.0.0.1")
            val sourcePath = "/${tvToken()}/input"
            val preparedSource = if (source is RemoteTvSource) {
                source.prepare(directory, MaxCacheBytes, MinimumFreeBytes) {
                    TvStudio.publish(task, TvState(TvPhase.Preparing, task.selection.title,
                        message = "Esta origem não permite ler por trechos. Copiando o vídeo para o cache do celular…"))
                }
            } else source
            localInput = TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }) { req ->
                if (req.path == sourcePath) preparedSource.read(req, "application/octet-stream") else TvResponse(404)
            }
            val inputUrl = "http://127.0.0.1:${localInput.port}$sourcePath"
            val media = tvProbe(inputUrl)
            val config = TvState(TvPhase.Configure, task.selection.title, media)
            TvStudio.publish(task, config)
            val opts = task.options.receive()
            public = try {
                serveTv(lan, task.selection.title, media, preparedSource, directory)
            } catch (_: java.net.BindException) {
                throw IOException("A porta 8766 está em uso. Libere a porta no celular e tente novamente.")
            }
            val address = "http://${lan.address.hostAddress}:$TvPort"
            var state = config.copy(url = address, sessionId = tvToken())
            if (opts.profile == TvProfile.Original) {
                TvStudio.publish(task, state.copy(phase = TvPhase.Original))
                awaitCancellation()
            }
            if (directory.usableSpace < MinimumFreeBytes) throw IOException("Libere espaço no celular para criar o vídeo.")
            FFmpegKitConfig.setFontDirectory(this@TvService, "/system/fonts", mapOf(
                "Arial" to "Roboto", "Helvetica" to "Roboto", "sans-serif" to "Roboto"
            ))
            val copySidecar = opts.sidecar?.let { copySubtitle(Uri.parse(it), directory) }
            val encodeOpts = opts.copy(sidecar = copySidecar)
            val screen = File(directory, if (encodeOpts.subtitleInBrowser) "master.m3u8" else "live.m3u8")
            state = state.copy(phase = TvPhase.Encoding, subtitleInBrowser = encodeOpts.subtitleInBrowser,
                message = if (!encodeOpts.subtitleInBrowser && encodeOpts.subtitle?.isBitmap == false && encodeOpts.sidecar == null)
                    "Lendo a faixa completa para gravar seus efeitos na imagem. Para começar mais cedo, use Legenda na TV." else null)
            TvStudio.publish(task, state)
            val encodedTime = AtomicLong()
            val status = launch {
                while (isActive) {
                    TvStudio.publish(task, state.copy(encodedMs = encodedTime.get(), hasHls = screen.isFile))
                    delay(350)
                }
            }
            val success = try { runFfmpeg(tvTranscodeArgs(inputUrl, media, encodeOpts, directory), encodedTime) }
                finally { status.cancelAndJoin() }
            val produced = tvReadPlaylist(directory)
            if (!success || !screen.isFile || !produced.isComplete(media.durationMs)) {
                val expected = media.durationMs.takeIf { it > 0 }?.let { " de ${tvDurationLabel(it)}" }.orEmpty()
                val message = if (produced.durationMs > 0)
                    "Conversão interrompida: ${tvDurationLabel(produced.durationMs)}$expected. " +
                        "Encerre a sessão e tente novamente. Se o vídeo estiver na nuvem, baixe-o primeiro."
                else "O celular não conseguiu codificar este vídeo. Teste 720p, outra legenda ou o modo Original."
                TvStudio.publish(task, state.copy(phase = TvPhase.Incomplete, encodedMs = produced.durationMs, message = message))
                awaitCancellation()
            }
            state = state.copy(encodedMs = produced.durationMs, hasHls = true, message = null)
            val outputBytes = directory.listFiles()?.filter { it.extension == "ts" }?.sumOf { it.length() } ?: 0
            val cacheBytes = directory.listFiles()?.sumOf { it.length() } ?: 0
            val enoughSpace = directory.usableSpace > outputBytes + MinimumFreeBytes &&
                cacheBytes + outputBytes <= MaxCacheBytes
            if (opts.makeMp4 && enoughSpace) {
                TvStudio.publish(task, state.copy(phase = TvPhase.Finalizing))
                val temporary = File(directory, "finish.tmp")
                val made = runFfmpeg(tvMp4Args(directory), null) && temporary.renameTo(finished)
                if (!made) {
                    temporary.delete()
                    state = state.copy(message = "HLS disponível. O celular não conseguiu gerar a cópia MP4.")
                }
            } else if (opts.makeMp4) {
                state = state.copy(message = "HLS disponível. Faltou espaço para criar a cópia MP4.")
            }
            TvStudio.publish(task, state.copy(phase = TvPhase.Ready, hasMp4 = finished.isFile))
            awaitCancellation()
        } finally {
            watchdog.cancel()
            runCatching { public?.close() }
            runCatching { localInput?.close() }
            runCatching { source.close() }
            if (wakeLock.isHeld) wakeLock.release()
            directory.deleteRecursively()
        }
    }

    private fun serveTv(
        lan: LanAddress, title: String, media: TvMedia, source: TvSource, directory: File
    ) = TvHttp(lan.address, TvPort, peerAllowed = { sameSubnet(lan.address, it, lan.prefixLength) },
        requireLocalHost = true) { request ->
        tvRoute(request, "/", title, TvStudio.state.value, media.mimeType, source::read, directory) { name ->
            assets.open("tv/$name").use { it.readBytes() }
        }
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
                    ?.let { LanAddress(it.address, it.prefixLength) }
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
        const val TvPort = 8766
        const val NotificationId = 3519
        const val ChannelId = "anigui-tv"
        const val StopAction = "moe.twicestans.anigui.android.STOP_TV"
    }
}

private class TvInterrupted(message: String) : CancellationException(message)
private data class LanAddress(val address: InetAddress, val prefixLength: Int)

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
    fun tracks(type: String) = rows.filter { it.optString("codec_type") == type }.mapIndexed { ordinal, stream ->
        val codec = stream.optString("codec_name", "desconhecido")
        val tags = stream.optJSONObject("tags")
        val details = listOfNotNull(
            tags?.optString("language")?.takeIf { it.isNotBlank() && it != "und" },
            tags?.optString("title")?.takeIf { it.isNotBlank() }?.take(55), codec.uppercase(java.util.Locale.ROOT)
        ).joinToString(" · ")
        TvTrack(stream.optInt("index"), ordinal, "${ordinal + 1} · $details", codec)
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
        video.optString("color_transfer").takeIf { it in setOf("smpte2084", "arib-std-b67") })
}

private suspend fun runFfmpeg(args: List<String>, progress: AtomicLong?): Boolean {
    val completed = CompletableDeferred<Boolean>()
    val session = FFmpegKit.executeWithArgumentsAsync(args.toTypedArray(), {
        completed.complete(ReturnCode.isSuccess(it.returnCode))
    }, { /* Do not display source or server paths in logs. */ }, { stats ->
        progress?.set(stats.time.toLong().coerceAtLeast(0))
    })
    return try { completed.await() } finally {
        if (!completed.isCompleted) {
            FFmpegKit.cancel(session.sessionId)
            withContext(NonCancellable) { completed.await() }
        }
    }
}
