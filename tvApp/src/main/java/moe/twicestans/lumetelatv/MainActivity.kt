package moe.twicestans.lumetelatv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import moe.twicestans.lumetela.preview.TvPairWire

private val palette = darkColorScheme(
    primary = Color(0xFFC9BCFF), onPrimary = Color(0xFF27195E),
    primaryContainer = Color(0xFF4D3C87), onPrimaryContainer = Color(0xFFEEE6FF),
    secondary = Color(0xFFA3E5CF), onSecondary = Color(0xFF063D31),
    background = Color(0xFF0C101B), surface = Color(0xFF151D2D), surfaceContainer = Color(0xFF202A3C),
    surfaceContainerHigh = Color(0xFF29354A)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { MaterialTheme(colorScheme = palette) { TvApp() } }
    }
}

@Composable
private fun TvApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("tv_studio", 0) }
    var address by rememberSaveable { mutableStateOf(prefs.getString("address", "").orEmpty()) }
    var origin by rememberSaveable { mutableStateOf(studioOrigin(address)) }
    var mode by remember { mutableStateOf(StudioMode.entries.find { it.name == prefs.getString("mode", null) } ?: StudioMode.Phone) }
    val local = mode != StudioMode.Phone
    val standalone = remember { StandaloneStudio(context.applicationContext) }
    var pairing by remember { mutableStateOf<TvPairStatus?>(null) }
    var pairRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(pairRevision) {
        pairing = withContext(Dispatchers.IO) { TvPairStatus(standalone.paired, standalone.hasAcervo, standalone.hasTorrentio) }
    }
    var screen by rememberSaveable { mutableStateOf(if (origin == null && !local) "connect" else "studio") }
    var direct by remember { mutableStateOf<DirectPlayback?>(null) }
    var directReturn by remember { mutableStateOf("library") }
    var directJob by remember { mutableStateOf<Job?>(null) }
    var hybrid by remember { mutableStateOf<HybridAttempt?>(null) }
    var hybridConfigured by remember { mutableStateOf(false) }
    var status by remember(origin) { mutableStateOf<StudioStatus?>(null) }
    var connected by remember(origin) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showModes by remember { mutableStateOf(false) }
    var showJourney by remember { mutableStateOf(false) }
    var journeyEnabled by remember { mutableStateOf(prefs.getBoolean("journey_enabled", true)) }
    val scope = rememberCoroutineScope()
    val client = remember(origin) { origin?.let(::StudioClient) }
    var actionBusy by remember { mutableStateOf(false) }
    var pendingFrom by remember { mutableStateOf<String?>(null) }
    var submittedSession by remember { mutableStateOf<String?>(null) }
    var autoPlayNext by remember { mutableStateOf(false) }
    var playbackCheckpoint by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var source by remember { mutableStateOf("acervo") }
    var query by rememberSaveable { mutableStateOf("") }
    var stremioKind by rememberSaveable { mutableStateOf("movie") }
    var stremioShelf by rememberSaveable { mutableStateOf("Popular") }
    var page by remember { mutableStateOf<StudioPage?>(null) }
    val history = remember { mutableStateListOf<StudioPage>() }
    var libraryBusy by remember { mutableStateOf(false) }
    var libraryError by remember { mutableStateOf<String?>(null) }
    var libraryJob by remember { mutableStateOf<Job?>(null) }
    var requestSequence by remember { mutableIntStateOf(0) }
    var selectedItem by remember { mutableStateOf<StudioItem?>(null) }
    var titleDetails by remember { mutableStateOf<StudioTitleDetails?>(null) }
    var detailsError by remember { mutableStateOf<String?>(null) }
    var detailsLoading by remember { mutableStateOf(false) }
    var detailsJob by remember { mutableStateOf<Job?>(null) }

    val needsPhone = !local || showModes || screen == "waiting" || screen == "player"
    LaunchedEffect(client, needsPhone) {
        if (client != null && needsPhone) while (true) {
            try { status = client.status(); connected = true }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { connected = false }
            delay(2000)
        }
    }
    LaunchedEffect(screen, status, connected, pendingFrom, submittedSession) {
        val current = status ?: return@LaunchedEffect
        if (screen != "waiting" || local || !connected || current.session.isEmpty() || current.session == pendingFrom) return@LaunchedEffect
        if (current.configuration != null && current.session != submittedSession) {
            pendingFrom = null; screen = "configure"
        } else if (current.media != null || current.phase in setOf("Error", "Incomplete")) {
            pendingFrom = null; submittedSession = null
            screen = if (autoPlayNext && current.media != null) "player" else "studio"
            autoPlayNext = false
        }
    }
    LaunchedEffect(screen, status, connected, hybrid) {
        val attempt = hybrid ?: return@LaunchedEffect
        val c = client ?: return@LaunchedEffect
        val current = status ?: return@LaunchedEffect
        if (screen != "waiting" || !connected || current.session.isBlank() || current.hybridRequest != attempt.request) return@LaunchedEffect
        when {
            current.media != null -> {
                playbackCheckpoint = current.session to attempt.position
                hybrid = null
                screen = "player"
            }
            current.phase in setOf("Error", "Incomplete") -> {
                hybrid = null
                error = "O celular não conseguiu converter este vídeo. Confira o Estúdio de TV."
                screen = directReturn
            }
            current.configuration != null && !hybridConfigured -> {
                hybridConfigured = true
                scope.launch {
                    try {
                        val options = defaultStudioOptions(current.configuration).copy(
                            profile = "Balanced", height = 1080, bitrate = 5500, fps = 0,
                            captionMode = "browser", sourceBitrate = false, keep = false, mp4 = false)
                        c.command(current.session, "configure", options.json())
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        if (hybrid == attempt) {
                            error = "O Estúdio precisa de uma configuração manual para este vídeo."
                            screen = "configure"
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(hybrid) {
        val attempt = hybrid ?: return@LaunchedEffect
        delay(120_000)
        if (hybrid == attempt) {
            hybrid = null
            error = "A conversão ainda não está disponível. Confira o Estúdio no celular."
            screen = directReturn
        }
    }
    LaunchedEffect(Unit) {
        if (screen in setOf("library", "title", "sourceDetails", "direct", "waiting") || (origin == null && screen == "player")) {
            screen = if (!local && origin == null) "connect" else "studio"
        }
    }
    suspend fun libraryCommand(action: String, data: JSONObject, session: String): JSONObject =
        if (local) standalone.command(action, data) else requireNotNull(client).command(session, action, data)

    fun action(action: String, payload: JSONObject? = null, after: (String) -> Unit = {}) {
        val c = client ?: return
        val session = status?.session.orEmpty()
        if (!connected || actionBusy || session.isBlank()) return
        actionBusy = true; error = null
        scope.launch {
            try { c.command(session, action, payload); error = null; after(session) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Não foi possível concluir a ação." }
            finally { actionBusy = false }
        }
    }
    fun loadLibrary(action: String, data: JSONObject, push: Boolean, activeSource: String = source, after: () -> Unit = {}) {
        val session = if (local) "" else status?.session.orEmpty()
        if (!local && (client == null || !connected || session.isEmpty())) { libraryError = "Conecte o Estúdio no celular."; return }
        libraryJob?.cancel()
        val sequence = ++requestSequence
        val previous = page
        libraryBusy = true; libraryError = null; error = null
        libraryJob = scope.launch {
            try {
                val result = parseStudioPage(libraryCommand(action, data.put("source", activeSource), session))
                if (sequence != requestSequence || (!local && status?.session != session)) return@launch
                if (push && previous != null) history.add(previous) else if (!push) history.clear()
                page = result
                after()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (sequence == requestSequence) libraryError = e.message ?: "Não foi possível carregar a lista." }
            finally { if (sequence == requestSequence) libraryBusy = false }
        }
    }
    fun openTitle(item: StudioItem) {
        detailsJob?.cancel()
        selectedItem = item; titleDetails = null; detailsError = null; libraryError = null; detailsLoading = true
        screen = "title"
        val session = if (local) "" else status?.session.orEmpty()
        if (!local && (client == null || !connected || session.isEmpty())) {
            detailsLoading = false; detailsError = "Conecte o Estúdio no celular."
            return
        }
        detailsJob = scope.launch {
            try {
                val result = libraryCommand("details", JSONObject().put("source", source).put("id", item.id), session)
                if (selectedItem?.id == item.id && (local || status?.session == session)) titleDetails = parseStudioTitleDetails(result)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (selectedItem?.id == item.id) detailsError = "Ficha indisponível. Tente novamente." }
            finally { if (selectedItem?.id == item.id) detailsLoading = false }
        }
    }
    fun openVideo(item: StudioItem) {
        if (!local) {
            action("select", JSONObject().put("source", source).put("id", item.id)) { session ->
                selectedItem = null; pendingFrom = session; submittedSession = null; autoPlayNext = false; screen = "waiting"
            }
            return
        }
        if (actionBusy) return
        val from = screen
        actionBusy = true; error = null
        directJob = scope.launch {
            try {
                val media = standalone.open(source, item.id)
                if (screen == from) { directReturn = from; direct = media; screen = "direct" }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (screen == from) error = when {
                    source == "acervo" && pairing?.acervo != true -> "Autorize o Acervo em Ajustes → Modos e pareamento."
                    source == "stremio" && pairing?.torrentio != true -> "Configure o Torrentio no celular e pareie a TV."
                    else -> "Não foi possível abrir esta fonte. Tente outra versão ou renove o pareamento."
                }
            } finally { actionBusy = false }
        }
    }
    fun fallBack(media: DirectPlayback, position: Long) {
        direct = null
        val c = client
        if (c == null || pairing?.paired != true) {
            error = "Pareie a TV e ative o site do Estúdio no celular para converter."
            screen = directReturn
            return
        }
        val request = TvPairWire.secret()
        hybridConfigured = false
        hybrid = HybridAttempt(request, position)
        screen = "waiting"; error = null
        directJob = scope.launch {
            try {
                val current = c.status()
                if (current.session.isBlank()) throw IllegalStateException()
                standalone.requestConversion(c, current.session, media, request)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                hybrid = null
                error = "O Estúdio não aceitou a conversão. Confira se o site está ativo e o pareamento é válido."
                screen = directReturn
            }
        }
    }
    fun closeDetails() {
        detailsJob?.cancel(); libraryJob?.cancel(); requestSequence++; libraryBusy = false
        selectedItem = null; detailsError = null; libraryError = null; error = null; screen = "library"
    }
    fun search(activeSource: String = source) {
        val text = query.trim()
        if (activeSource in setOf("stremio", "acervo") && text.length == 1) {
            libraryJob?.cancel(); requestSequence++; libraryBusy = false; page = null; history.clear()
            libraryError = "Digite ao menos duas letras para buscar."; return
        }
        val payload = JSONObject().put("query", text)
        if (activeSource == "stremio") payload.put("kind", stremioKind).put("shelf", stremioShelf)
        loadLibrary("search", payload, false, activeSource)
    }
    fun startSearch(activeSource: String) {
        source = activeSource; query = ""; page = null; history.clear(); screen = "library"; search(activeSource)
    }
    fun backFromLibrary() {
        directJob?.cancel()
        libraryJob?.cancel(); requestSequence++; libraryBusy = false; libraryError = null
        if (history.isNotEmpty()) page = history.removeAt(history.lastIndex) else screen = "studio"
    }
    fun changeAddress() {
        libraryJob?.cancel(); directJob?.cancel(); requestSequence++; libraryBusy = false; page = null; history.clear()
        hybrid = null; pendingFrom = null; submittedSession = null; autoPlayNext = false
        playbackCheckpoint = null; error = null; origin = null; screen = "connect"
    }
    BackHandler(enabled = !showSettings && !showModes && !showJourney && (screen == "waiting" || (screen == "studio" && !local))) {
        if (screen == "waiting") {
            directJob?.cancel(); hybrid = null; pendingFrom = null; submittedSession = null; autoPlayNext = false
            screen = if (local) directReturn else "studio"
        } else changeAddress()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (screen) {
            "connect" -> ConnectScreen(address, { address = it.take(60); error = null }, error,
                onConnect = {
                    val next = studioOrigin(address)
                    if (next == null) error = "Digite o IP local exibido no Estúdio de TV."
                    else { prefs.edit().putString("address", address).apply(); origin = next; error = null; screen = "studio" }
                }, onSettings = { showSettings = true })
            "studio", "waiting" -> if (local && screen == "studio") LocalStudioHome(mode, pairing, error,
                onSearch = { startSearch(if (pairing?.acervo == true) "acervo" else "stremio") }, onSettings = { showSettings = true })
            else StudioScreen(status, connected, actionBusy, screen == "waiting", journeyEnabled,
                showSettings, error, origin.orEmpty(), onSearch = { startSearch("acervo") },
                onPlay = { screen = "player" }, onSettings = { showSettings = true }, onAddress = ::changeAddress,
                onConfigure = { error = null; screen = "configure" },
                onPrepare = { action("prepare") },
                onNext = { action("next") { session -> pendingFrom = session; submittedSession = null; autoPlayNext = true; screen = "waiting" } })
            "library" -> TvLibraryScreen(source, query, page, libraryBusy || actionBusy, libraryError ?: error, hasHistory = history.isNotEmpty(),
                onSource = { source = it; page = null; history.clear(); search(it) }, onQuery = { query = it.take(120) },
                kind = stremioKind, shelf = stremioShelf,
                artworkSession = if (local) "local/$pairRevision" else status?.session.orEmpty(), allowDownloads = !local,
                loadArtwork = { activeSource, id ->
                    val session = status?.session.orEmpty()
                    if (!local && (client == null || !connected || session.isBlank())) null
                    else libraryCommand("artwork", JSONObject().put("source", activeSource).put("id", id), session)
                        .let { result ->
                            result.optString("background").takeIf(::safePoster)
                                ?: result.optString("poster").takeIf(::safePoster)
                        }
                },
                onKind = { stremioKind = it; search("stremio") },
                onShelf = { stremioShelf = it; query = ""; search("stremio") },
                onSearch = { search() }, onBack = ::backFromLibrary, onOpen = { item ->
                    if (item.folder && ((source == "acervo" && item.kind == "acervo-title") ||
                        (source == "stremio" && (item.kind in setOf("movie", "series") || item.detail in setOf("Filme", "Série"))))) openTitle(item)
                    else if (source == "stremio" && !item.folder) { selectedItem = item; error = null; screen = "sourceDetails" }
                    else if (item.folder) loadLibrary("browse", JSONObject().put("id", item.id), true)
                    else openVideo(item)
                })
            "title" -> selectedItem?.let { item ->
                TvTitleDetailsScreen(item, titleDetails, detailsLoading, libraryError ?: detailsError, libraryBusy,
                    origin = if (local) "" else origin.orEmpty(), session = if (local) "" else status?.session.orEmpty(),
                    onBack = ::closeDetails, onBrowse = {
                        detailsJob?.cancel(); detailsLoading = false
                        loadLibrary("browse", JSONObject().put("id", item.id), true) { selectedItem = null; screen = "library" }
                    })
            }
            "sourceDetails" -> selectedItem?.let { item ->
                TvSourceDetailsScreen(item, actionBusy, error, onBack = ::closeDetails, onOpen = {
                    openVideo(item)
                })
            }
            "configure" -> {
                val s = status
                if (s?.configuration != null) TvConfigurationScreen(s, actionBusy || !connected,
                    error ?: if (!connected) "Reconecte o Estúdio no celular." else null, onBack = { hybrid = null; error = null; screen = if (local) directReturn else "studio" },
                    onStart = { options -> action("configure", options.json()) { session ->
                        submittedSession = session; pendingFrom = null; screen = "waiting"
                    } })
                else LaunchedEffect(s?.session, s?.phase) { screen = "studio" }
            }
            "direct" -> direct?.let { media ->
                TvPlayer("", null, 0, direct = media,
                    onDirectFailure = if (mode == StudioMode.Hybrid) ({ position -> fallBack(media, position) }) else null
                ) { _, _ -> direct = null; screen = directReturn }
            }
            "player" -> TvPlayer(origin.orEmpty(), status,
                playbackCheckpoint?.takeIf { it.first == status?.session }?.second ?: 0L) { session, position ->
                playbackCheckpoint = session.takeIf { it.isNotBlank() }?.let { it to position }
                screen = if (local) directReturn else "studio"
            }
        }
    }
    if (showSettings) TvSettingsMenu(onModes = { showSettings = false; showModes = true },
        onJourney = { showSettings = false; showJourney = true }, onClose = { showSettings = false })
    if (showModes) TvModeDialog(mode, pairing, client, status?.session.orEmpty().takeIf { connected }.orEmpty(), standalone,
        onMode = {
            libraryJob?.cancel(); detailsJob?.cancel(); directJob?.cancel(); requestSequence++
            page = null; history.clear(); error = null; libraryBusy = false; hybrid = null
            mode = it; prefs.edit().putString("mode", it.name).apply()
            screen = if (it == StudioMode.Phone && origin == null) "connect" else "studio"
            showModes = false
        }, onPairChanged = { pairRevision++ },
        onAddress = { showModes = false; changeAddress() }, onClose = { showModes = false })
    if (showJourney) JourneySettings(journeyEnabled, { enabled ->
        journeyEnabled = enabled; prefs.edit().putBoolean("journey_enabled", enabled).apply()
    }, { showJourney = false })
}

@Composable
internal fun PairingPanel(title: String, subtitle: String, address: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(26.dp), color = Color(0x563B5274),
        border = BorderStroke(1.dp, Color(0x447D9AC1))) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(painterResource(R.drawable.tv_icon), contentDescription = null, modifier = Modifier.size(46.dp))
            Text("REDE LOCAL", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium)
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (address.isNotBlank()) Text(address.removePrefix("http://"), color = MaterialTheme.colorScheme.secondary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun Modifier.studioBackdrop() = background(Brush.linearGradient(
    listOf(Color(0xFF090D17), Color(0xFF121E33), Color(0xFF182538))))

@Composable
private fun ConnectScreen(address: String, onAddressChange: (String) -> Unit, error: String?,
                          onConnect: () -> Unit, onSettings: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; first.requestFocus() }
    Row(Modifier.fillMaxSize().studioBackdrop().padding(horizontal = 36.dp, vertical = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("LUMETELA TV", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge)
            Text("Conecte à sua TV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text("No celular, abra Estúdio de TV → Ativar site da TV.", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(address, onAddressChange, Modifier.fillMaxWidth().focusRequester(first), singleLine = true,
                label = { Text("IP do celular") }, placeholder = { Text("192.168.1.42") })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton("Conectar", onClick = onConnect)
                TvButton("Ajustes", onClick = onSettings)
            }
        }
        PairingPanel("Pareamento por Wi-Fi", "Use o endereço do Estúdio. A TV e o celular precisam estar na mesma rede.",
            "", Modifier.weight(1f))
    }
}

@Composable
private fun StudioScreen(status: StudioStatus?, connected: Boolean, busy: Boolean, waiting: Boolean,
    journeyEnabled: Boolean, settingsOpen: Boolean, error: String?, origin: String, onSearch: () -> Unit, onPlay: () -> Unit,
    onSettings: () -> Unit, onAddress: () -> Unit, onConfigure: () -> Unit, onPrepare: () -> Unit, onNext: () -> Unit) {
    val first = remember { FocusRequester() }
    val canSearch = connected && status?.session?.isNotEmpty() == true && !waiting && !busy
    LaunchedEffect(canSearch) { withFrameNanos { }; first.requestFocus() }
    Row(Modifier.fillMaxSize().studioBackdrop().padding(horizontal = 36.dp, vertical = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(30.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1.45f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("LUMETELA TV", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge)
            Text(when {
                !connected -> "Aguardando conexão"
                waiting -> "Preparando vídeo"
                else -> status?.title.orEmpty().ifBlank { "O que vamos assistir?" }
            }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(when {
                !connected -> "Ative o site no Estúdio de TV do celular e confirme o Wi-Fi."
                waiting -> "Aguarde o celular preparar a transmissão."
                status?.configuration != null -> "Ajuste a conversão antes de assistir."
                status?.needsConfiguration == true -> "Conclua a configuração no celular."
                status?.media != null -> "Pronto para assistir em tela cheia."
                else -> "Explore seu Acervo, Downloads e Stremio."
            }, style = MaterialTheme.typography.bodyMedium)
            status?.preparationText?.takeIf { connected && it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (canSearch) TvButton("Buscar vídeos", Modifier.focusRequester(first), onClick = onSearch)
                if (connected && status?.media != null && !waiting) TvButton("Assistir", enabled = !busy, onClick = onPlay)
                if (connected && status?.configuration != null && !waiting) TvButton("Configurar", enabled = !busy, onClick = onConfigure)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                TvButton("Trocar IP", if (!canSearch) Modifier.focusRequester(first) else Modifier, onClick = onAddress)
                TvButton("Ajustes", onClick = onSettings)
            }
            if (connected && !status?.nextTitle.isNullOrBlank() && !waiting) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    TvButton("Preparar próximo", enabled = !busy && status?.preparingNext != true, onClick = onPrepare)
                    TvButton("Próximo episódio", enabled = !busy, onClick = onNext)
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PairingPanel(if (connected) "Celular conectado" else "Celular fora de alcance",
                if (status?.media != null && connected) "Transmissão disponível" else if (connected)
                    "Estúdio disponível nesta rede." else "Confira o endereço e conecte os dois aparelhos ao mesmo Wi-Fi.",
                origin, Modifier.fillMaxWidth())
            if (!settingsOpen && shouldShowJourney(journeyEnabled, connected, status)) {
                TvJourney(Modifier.fillMaxWidth().heightIn(max = 105.dp))
            }
        }
    }
}
