@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android

import android.app.DownloadManager
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.produceState
import moe.twicestans.anigui.android.ui.CoverArt
import moe.twicestans.anigui.android.ui.AnimeEditorialSections
import moe.twicestans.anigui.android.ui.AnimeThemeVideos
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TrackSelectionDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.twicestans.anigui.android.data.AndroidDownload
import moe.twicestans.anigui.android.data.AndroidDownloads
import moe.twicestans.anigui.android.data.AniFile
import moe.twicestans.anigui.android.data.AniService
import moe.twicestans.anigui.android.data.DirectoryListing
import moe.twicestans.anigui.android.data.SearchHit
import moe.twicestans.anigui.android.data.AcervoArtwork
import moe.twicestans.anigui.android.data.AcervoArtworkLookup
import moe.twicestans.anigui.android.data.AnimeDiscovery
import moe.twicestans.anigui.android.data.DiscoveryAnime
import moe.twicestans.anigui.android.data.animeFolder
import moe.twicestans.anigui.android.data.findAnimeFolders
import moe.twicestans.anigui.android.data.isFolder
import moe.twicestans.anigui.android.data.isPlayableFile
import moe.twicestans.anigui.android.data.acervoVideoFiles
import moe.twicestans.anigui.android.tv.TvQueue
import moe.twicestans.anigui.android.tv.TvQueueItem
import moe.twicestans.anigui.android.data.isPublicAnimeQuery
import moe.twicestans.anigui.android.data.matchFolder
import org.json.JSONArray
import java.util.Locale

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import moe.twicestans.anigui.android.data.Episode
import moe.twicestans.anigui.android.data.LocalLibrary
import moe.twicestans.anigui.android.data.WatchJournal
import moe.twicestans.anigui.android.data.WatchStatus
import moe.twicestans.anigui.android.data.WatchTitle
import moe.twicestans.anigui.android.data.trackedEpisodeNumber
import moe.twicestans.anigui.android.data.animeTitleKey
import moe.twicestans.anigui.android.data.catalog
import moe.twicestans.anigui.android.data.bridgeUrl
import moe.twicestans.anigui.android.data.episodeUrl
import moe.twicestans.anigui.android.ui.*
import moe.twicestans.anigui.android.tv.TvSelection
import moe.twicestans.anigui.android.tv.TvStudio
import moe.twicestans.anigui.android.tv.TvSourceSelection
import moe.twicestans.anigui.android.tv.TvPhase
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AniApp() }
    }
}

private enum class Tab(val label: String, val mark: String) {
    Catalog("Catálogo", "◈"), Library("Acervo", "⌂"), Watchlist("Minha Lista", "✓"),
    Playlists("Playlists", "♫"), More("Mais", "⋯"), Search("Buscar no acervo", "⌕"),
    Downloads("Downloads", "↓"), Saved("Pastas salvas", "♥"), Settings("Ajustes", "⚙"),
    Player("Player", "▶"), Tv("Estúdio de TV", "▣"), TvHistory("Histórico de TV", "◷"), Debrid("Debrid", "☁"), About("Sobre", "ⓘ")
}

private val mainTabs = listOf(Tab.Catalog, Tab.Library, Tab.Watchlist, Tab.Playlists, Tab.Debrid, Tab.More)
private val extraTabs = listOf(Tab.Tv, Tab.TvHistory, Tab.Player, Tab.Downloads, Tab.Search, Tab.Saved, Tab.Settings, Tab.About)
@Composable
private fun LumeBottomNavigation(tab: Tab, searchOrigin: Tab, eco: Boolean, onSelect: (Tab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        tonalElevation = 2.dp, shadowElevation = 5.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                mainTabs.forEach { destination ->
                    val selected = if (tab == Tab.Search) destination == searchOrigin
                        else tab == destination || (destination == Tab.More && tab in extraTabs)
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        if (pressed) .85f else if (selected) 1.12f else 1f,
                        animationSpec = lumeSpatial(!eco), label = "nav-icon")
                    val color by animateColorAsState(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = lumeEffects(!eco), label = "nav-color")
                    val background by animateColorAsState(
                        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        animationSpec = lumeEffects(!eco), label = "nav-background")
                    val symbol = when (destination) {
                        Tab.Catalog -> Icons.Filled.Home
                        Tab.Library -> Icons.Filled.Menu
                        Tab.Watchlist -> Icons.Filled.FavoriteBorder
                        Tab.Playlists -> Icons.AutoMirrored.Filled.List
                        Tab.Debrid -> Icons.Filled.PlayArrow
                        else -> Icons.Filled.MoreVert
                    }
                    Column(
                        Modifier.weight(1f).height(76.dp).selectable(
                            selected = selected, interactionSource = interaction, indication = null,
                            role = Role.Tab, onClick = { onSelect(destination) }
                        ), horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(5.dp))
                        Box(
                            Modifier.width(50.dp).height(36.dp)
                                .clip(RoundedCornerShape(topStart = 15.dp, topEnd = 8.dp, bottomEnd = 15.dp, bottomStart = 8.dp))
                                .background(background),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(symbol, contentDescription = null,
                                modifier = Modifier.size(22.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = color)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(if (destination == Tab.Watchlist) "Minha\nLista" else destination.label,
                            color = color, textAlign = TextAlign.Center, fontSize = 10.sp, lineHeight = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 2)
                    }
                }
            }
        }
    }
}

private data class PlaybackChoice(val queue: List<Episode>, val index: Int)
private data class Playback(val queue: List<Episode>, val index: Int, val url: String, val cookie: String, val demo: Boolean)

@Composable
private fun AniApp() {
    val context = LocalContext.current
    val activity = context.findActivity()
    val service = remember { AniService(context) }
    val prefs = remember { context.getSharedPreferences("anigui_ui", Context.MODE_PRIVATE) }
    val local = remember { LocalLibrary(prefs) }
    val journal = remember { WatchJournal(prefs) }
    var editingWatchId by rememberSaveable { mutableStateOf<String?>(null) }
    var watchFilter by rememberSaveable { mutableStateOf<WatchStatus?>(null) }
    var watchLaunch by rememberSaveable { mutableIntStateOf(0) }
    var themeMode by rememberSaveable { mutableStateOf(prefs.getString("theme", "system") ?: "system") }
    var accent by rememberSaveable { mutableStateOf(prefs.getString("accent", "coral") ?: "coral") }
    var hapticsEnabled by rememberSaveable { mutableStateOf(prefs.getBoolean("haptics", true)) }
    var eco by rememberSaveable { mutableStateOf(prefs.getBoolean("eco", false)) }
    var baseUrl by rememberSaveable { mutableStateOf(prefs.getString("bridge", "").orEmpty()) }
    var bridgeOnline by remember { mutableStateOf<Boolean?>(null) }
    var bridgeTesting by remember { mutableStateOf(false) }
    var bridgeJob by remember { mutableStateOf<Job?>(null) }
    val bridge = remember(baseUrl) { bridgeUrl(baseUrl) }
    val bridgeStatus = when {
        bridgeTesting -> "Testando conexão…"
        bridgeOnline == true -> "Ponte Rust ARM conectada"
        bridgeOnline == false -> "Ponte indisponível"
        bridge != null -> "Ponte configurada"
        else -> "Modo local"
    }
    val initialSaved = remember { runCatching { JSONArray(prefs.getString("favorites", "[]")) }.getOrElse { JSONArray() } }
    val favorites = remember { mutableStateListOf<String>().apply { for (i in 0 until initialSaved.length()) add(initialSaved.optString(i)) } }
    var session by remember { mutableStateOf(service.savedSession()) }
    var tab by rememberSaveable { mutableStateOf(Tab.Catalog) }
    var extraOrigin by rememberSaveable { mutableStateOf(Tab.More) }
    var libraryGrid by rememberSaveable { mutableStateOf(prefs.getBoolean("acervo_grid", false)) }
    fun openExtra(destination: Tab) {
        if (tab in mainTabs) extraOrigin = tab
        tab = destination
    }
    var listing by remember { mutableStateOf<DirectoryListing?>(null) }
    var currentPath by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var loginBusy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searchBusy by remember { mutableStateOf(false) }
    var searchOrigin by rememberSaveable { mutableStateOf(Tab.Catalog) }
    var searchEntries by remember { mutableStateOf<List<DiscoveryAnime>>(emptyList()) }
    var searchIssues by remember { mutableStateOf<List<String>>(emptyList()) }
    val discovery = remember { AnimeDiscovery() }
    val artworkLookup = remember(discovery) { AcervoArtworkLookup(discovery) }
    var trending by remember { mutableStateOf<List<DiscoveryAnime>>(emptyList()) }
    var trendingBusy by remember { mutableStateOf(true) }
    var pickedAnime by remember { mutableStateOf<DiscoveryAnime?>(null) }
    var pickedTitle by remember { mutableStateOf("") }
    var pickedFiles by remember { mutableStateOf(AnimeFiles()) }
    var folderArt by remember { mutableStateOf<Pair<String, AcervoArtwork?>?>(null) }
    val folderAnime = folderArt?.takeIf { it.first == animeFolder(currentPath) }?.second?.anime
    var knownFolderAnime by remember { mutableStateOf<Pair<String, DiscoveryAnime>?>(null) }
    var downloads by remember { mutableStateOf<List<AndroidDownload>>(emptyList()) }
    var playback by remember { mutableStateOf<Playback?>(null) }
    var destinationChoice by remember { mutableStateOf<PlaybackChoice?>(null) }
    val tvState by TvStudio.state.collectAsStateWithLifecycle()
    var playbackJob by remember { mutableStateOf<Job?>(null) }
    var listingJob by remember { mutableStateOf<Job?>(null) }
    var recommendationJob by remember { mutableStateOf<Job?>(null) }
    val recommendationTrail = remember { mutableStateListOf<Pair<String, String>>() }
    var addToPlaylist by remember { mutableStateOf<Episode?>(null) }
    val scope = rememberCoroutineScope()
    val nativeHaptic = LocalHapticFeedback.current
    val haptic = if (hapticsEnabled) nativeHaptic else SilentHaptics
    val snackbar = remember { SnackbarHostState() }
    val saveableState = rememberSaveableStateHolder()
    val demoUri = "android.resource://${context.packageName}/${R.raw.anigui_demo}"

    fun notify(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun toggleFavorite(path: String) {
        if (path.isBlank()) return
        if (!favorites.remove(path)) favorites.add(path)
        val data = JSONArray()
        favorites.forEach(data::put)
        prefs.edit().putString("favorites", data.toString()).apply()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun openFolder(target: String) {
        listingJob?.cancel()
        listingJob = scope.launch {
            loading = true
            error = null
            try {
                listing = service.list(target)
                currentPath = target
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Não foi possível carregar esta pasta."
            } finally {
                loading = false
            }
        }
    }

    fun openWatchlist(status: WatchStatus?) {
        watchFilter = status
        watchLaunch++
        tab = Tab.Watchlist
    }

    fun startSearch(origin: Tab) {
        searchOrigin = origin
        tab = Tab.Search
    }

    fun showAnime(anime: DiscoveryAnime, title: String = anime.titleForPortuguese()) {
        pickedTitle = title
        pickedFiles = AnimeFiles(busy = session != null)
        pickedAnime = anime
    }

    fun openRecommendation(anime: DiscoveryAnime) {
        recommendationJob?.cancel()
        val from = currentPath
        recommendationJob = scope.launch {
            val target = try { findAnimeFolders(anime, service::search).firstOrNull() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            if (tab != Tab.Library || currentPath != from) return@launch
            if (target != null && target != from) {
                recommendationTrail.add(target to from)
                knownFolderAnime = target to anime
                openFolder(target)
            } else if (target == null) showAnime(anime)
        }
    }

    fun launchPublicLink(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            notify("Nenhum navegador disponível para abrir este link.")
        }
    }

    fun signOut() {
        TvStudio.stop()
        playbackJob?.cancel()
        listingJob?.cancel()
        recommendationJob?.cancel()
        recommendationTrail.clear()
        playback = null
        service.signOut()
        journal.detachAcervo()
        session = null
        listing = null
        searchResults = emptyList()
        pickedAnime = null
        folderArt = null
        pickedFiles = AnimeFiles()
        knownFolderAnime = null
        currentPath = ""
        error = null
        tab = Tab.Library
    }

    suspend fun resolve(queue: List<Episode>, index: Int): Playback {
        val ep = queue[index]
        val remotePath = ep.remotePath
        val stream = bridge?.let { episodeUrl(it, ep) }?.toString()
        return when {
            remotePath != null -> Playback(queue, index, service.streamUrl(remotePath), service.sessionCookie(), false)
            ep.url != null -> Playback(queue, index, ep.url, "", ep.url == demoUri)
            stream != null -> Playback(queue, index, stream, "", false)
            else -> Playback(queue, index, demoUri, "", true)
        }
    }

    fun play(queue: List<Episode>, index: Int) {
        if (index !in queue.indices) return
        playbackJob?.cancel()
        playbackJob = scope.launch {
            try {
                playback = resolve(queue, index)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(e.message ?: "Falha ao preparar o player.")
            }
        }
    }

    fun choosePlayback(queue: List<Episode>, index: Int) {
        if (index in queue.indices) destinationChoice = PlaybackChoice(queue, index)
    }

    fun trackedFile(name: String, path: String, anime: DiscoveryAnime? = null): Episode {
        val entry = anime?.let(journal::find) ?: journal.forPath(path)
        if (entry == null) return Episode(name, remotePath = path)
        val aliases = anime?.aliases.orEmpty() + entry.title
        val key = animeTitleKey(name.substringBeforeLast('.', name))
        val movie = entry.total == 1 && aliases.any {
            val title = animeTitleKey(it)
            title.length >= 5 && " $key ".contains(" $title ")
        }
        val number = trackedEpisodeNumber(name, entry.total) ?: if (movie) 1 else 0
        val parent = animeFolder(path) ?: path.substringBeforeLast('/', "")
        if (entry.folder == null && parent.isNotBlank()) journal.link(entry.id, parent)
        return Episode(name, animeId = entry.id, number = number, remotePath = path)
    }

    fun resumeAnime(entry: WatchTitle) {
        val mark = entry.bookmark?.episode
        if (mark != null && (mark.remotePath != null && session != null || mark.url != null ||
                mark.remotePath == null && bridge != null && catalog.any { it.id == entry.id })) {
            play(listOf(mark), 0)
            return
        }
        val folder = entry.folder
        if (folder != null && session != null) {
            val next = entry.next
            playbackJob?.cancel()
            playbackJob = scope.launch {
                val files = try { service.list(folder).files }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { emptyList() }
                val match = next?.let { target ->
                    files.filter { !it.isDirectory && it.isPlayable && trackedEpisodeNumber(it.name, entry.total) == target }.singleOrNull()
                }
                if (match != null) play(listOf(Episode(match.name, entry.id, next, remotePath = joinRemote(folder, match.name))), 0)
                else {
                    tab = Tab.Library
                    openFolder(folder)
                }
            }
            return
        }
        val legacy = catalog.find { it.id == entry.id }
        if (bridge != null && legacy != null) {
            val queue = (1..legacy.episodes).map(legacy::episode)
            play(queue, ((entry.next ?: legacy.episodes) - 1).coerceIn(queue.indices))
        } else {
            query = entry.title
            startSearch(tab)
        }
    }

    fun tvQueue(queue: List<Episode>, index: Int): TvQueue? {
        if (queue.isEmpty() || queue.any { it.remotePath == null }) return null
        return TvQueue(queue.map { TvQueueItem(it.title, requireNotNull(it.remotePath)) }, index)
    }

    fun chooseAcervoFile(path: String, name: String, anime: DiscoveryAnime? = null) {
        playbackJob?.cancel()
        playbackJob = scope.launch {
            try {
                val folder = path.substringBeforeLast('/', "")
                val files = acervoVideoFiles(service.list(folder).files)
                val queue = files.map { trackedFile(it.name, joinRemote(folder, it.name), anime) }
                val index = queue.indexOfFirst { it.remotePath == path }
                if (index >= 0) choosePlayback(queue, index)
                else choosePlayback(listOf(trackedFile(name, path, anime)), 0)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notify(e.message ?: "Não foi possível carregar os episódios desta pasta.") }
        }
    }

    fun openStudio(selection: TvSelection) {
        if (!TvStudio.select(context, selection)) {
            notify("Encerre a sessão atual no Estúdio de TV antes de trocar de vídeo.")
        }
        playback = null
        openExtra(Tab.Tv)
    }

    fun closePlayer() {
        playbackJob?.cancel()
        playback = null
    }

    fun changeTheme(value: String) {
        themeMode = value
        prefs.edit().putString("theme", value).apply()
    }

    fun refreshDownloads() {
        scope.launch { downloads = withContext(Dispatchers.IO) { AndroidDownloads.query(context) } }
    }

    LaunchedEffect(tvState.conversionId) {
        if (tvState.conversionId != null && tab != Tab.Tv) notify("Conversão concluída. Abra o Histórico do Estúdio de TV.")
    }

    LaunchedEffect(session, tab) {
        if (tab == Tab.Library && session != null && listing == null) openFolder(currentPath)
    }

    LaunchedEffect(tab) {
        if (tab == Tab.Catalog) {
            trendingBusy = true
            try { trending = discovery.trending() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Keep the local catalog available. */ }
            finally { trendingBusy = false }
        }
    }

    LaunchedEffect(tab, query, session != null) {
        if (tab != Tab.Search) return@LaunchedEffect
        searchResults = emptyList()
        searchEntries = emptyList()
        searchIssues = emptyList()
        searchBusy = query.trim().length >= 2
        if (!searchBusy) return@LaunchedEffect
        val term = query.trim()
        try {
            delay(500)
            coroutineScope {
                if (session != null) launch {
                    try {
                        searchResults = (searchResults + service.search(term)).filter { it.path.isNotBlank() }
                            .distinctBy { it.path }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { searchIssues = searchIssues + "O Acervo não respondeu à busca." }
                }
                if (isPublicAnimeQuery(term)) launch {
                    try { searchEntries = discovery.search(term) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { searchIssues = searchIssues + "O AniList está indisponível no momento." }
                }
            }
            val match = searchEntries.singleOrNull { it.matchFolder(term) }
            if (session != null && match != null && searchResults.none {
                    animeFolder(it.path)?.substringAfterLast('/')?.let(match::matchFolder) == true
                }) {
                try {
                    val aliases = findAnimeFolders(match, service::search)
                    searchResults = (searchResults + aliases.map { SearchHit(it.substringAfterLast('/'), it, "folder") })
                        .distinctBy { it.path }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* Keep independent search results available. */ }
            }
        } finally {
            searchBusy = false
        }
    }

    val activeTitlePath = animeFolder(currentPath)
    LaunchedEffect(activeTitlePath, tab, session != null, knownFolderAnime) {
        if (tab != Tab.Library || session == null || activeTitlePath == null) return@LaunchedEffect
        val known = knownFolderAnime?.takeIf { it.first == activeTitlePath }?.second
        val art = if (known != null && (known.cover != null || known.banner != null)) AcervoArtwork.fromAnime(known)
            else artworkLookup.find(activeTitlePath)
        folderArt = activeTitlePath to art
    }

    LaunchedEffect(pickedAnime, session != null) {
        val anime = pickedAnime ?: return@LaunchedEffect
        if (session == null) {
            pickedFiles = AnimeFiles()
            return@LaunchedEffect
        }
        pickedFiles = AnimeFiles(busy = true)
        try {
            val known = knownFolderAnime?.takeIf { it.second.id == anime.id }?.first
            val current = activeTitlePath?.takeIf { anime.matchFolder(it.substringAfterLast('/')) }
            val folders = (listOfNotNull(current, known).distinct().ifEmpty {
                findAnimeFolders(anime, service::search)
            })
            val files = if (folders.isEmpty()) emptyList() else service.list(folders.first()).files
                .filter { it.isDirectory || it.isPlayable }
                .sortedWith(compareBy<AniFile> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }).take(12)
            pickedFiles = AnimeFiles(folders, files)
            journal.find(anime)?.takeIf { it.folder == null }?.let { saved ->
                folders.firstOrNull()?.let { journal.link(saved.id, it) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { pickedFiles = AnimeFiles(error = true) }
    }

    val appLifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(tab, eco, appLifecycle) {
        if (tab != Tab.Downloads) return@LaunchedEffect
        appLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                downloads = withContext(Dispatchers.IO) { AndroidDownloads.query(context) }
                delay(if (eco) 5000 else 1400)
            }
        }
    }

    fun goUpLibrary() {
        val jump = recommendationTrail.lastOrNull()
        if (jump?.first == currentPath) {
            recommendationTrail.removeAt(recommendationTrail.lastIndex)
            openFolder(jump.second)
        } else openFolder(listing?.parent ?: currentPath.substringBeforeLast('/', ""))
    }
    BackHandler(enabled = playback != null || playbackJob?.isActive == true || tab != Tab.Catalog) {
        when {
            playback != null -> closePlayer()
            playbackJob?.isActive == true -> playbackJob?.cancel()
            tab == Tab.Search -> tab = searchOrigin
            tab == Tab.Library && recommendationJob?.isActive == true -> recommendationJob?.cancel()
            tab == Tab.Library && loading -> listingJob?.cancel()
            tab == Tab.Library && currentPath.isNotBlank() -> goUpLibrary()
            tab in extraTabs -> tab = extraOrigin
            else -> tab = Tab.Catalog
        }
    }
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    SideEffect {
        activity?.window?.let { window ->
            val dark = themeMode in setOf("dark", "amoled") || (themeMode == "system" && systemDark)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark && playback == null
                isAppearanceLightNavigationBars = !dark && playback == null
            }
        }
    }

    val ripple = remember { RippleConfiguration() }
    CompositionLocalProvider(LocalHapticFeedback provides haptic, LocalRippleConfiguration provides if (eco) null else ripple,
        LocalLumeMotion provides !eco) {
        AniTheme(themeMode, accent) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = { if (playback == null) Header(signedIn = session != null, tvActive = tvState.url != null) {
                    openExtra(Tab.Tv)
                } },
                bottomBar = {
                    if (playback == null) LumeBottomNavigation(tab, searchOrigin, eco) { destination ->
                        if (tab != destination) {
                            playbackJob?.cancel()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            tab = destination
                            error = null
                        }
                    }
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    val playing = playback
                    if (playing != null) {
                        val episode = playing.queue[playing.index]
                        val resumeAt = remember(playing) { journal.titles[episode.animeId]?.positionFor(episode) ?: 0 }
                        PlayerScreen(
                            title = playing.queue[playing.index].title, url = playing.url, cookie = playing.cookie,
                            sourceKey = playing.index, demo = playing.demo, eco = eco, onClose = ::closePlayer,
                            resumeAt = if (playing.demo) 0 else resumeAt,
                            onCheckpoint = {
                                if (!playing.demo && (episode.remotePath == null || session != null))
                                    journal.checkpoint(episode, it)
                            },
                            onTv = {
                                playbackJob?.cancel()
                                openStudio(TvSelection(playing.queue[playing.index].title, playing.url, playing.cookie, tvQueue(playing.queue, playing.index)))
                            },
                            onPrevious = if (playing.index > 0) ({ play(playing.queue, playing.index - 1) }) else null,
                            onNext = if (playing.index < playing.queue.lastIndex) ({ play(playing.queue, playing.index + 1) }) else null,
                            onComplete = {
                                if (!playing.demo) journal.finish(episode)
                                if (playing.index < playing.queue.lastIndex) play(playing.queue, playing.index + 1)
                            }
                        )
                    } else {
                        AnimatedContent(
                            targetState = tab,
                            modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 980.dp).fillMaxSize(),
                            transitionSpec = {
                                (fadeIn(lumeEffects(!eco)) +
                                    slideInVertically(lumeSpatial(!eco)) { if (eco) 0 else it / 40 })
                                    .togetherWith(fadeOut(lumeEffects(!eco)) +
                                        slideOutVertically(lumeSpatial(!eco)) { if (eco) 0 else -it / 60 })
                            }, label = "page-transition"
                        ) { destination ->
                            saveableState.SaveableStateProvider(destination.name) {
                                when (destination) {
                                    Tab.Catalog -> CatalogScreen(
                                        journal, ::choosePlayback, hasBridge = bridge != null,
                                        onLibrary = { tab = Tab.Library; error = null },
                                        onTv = { openExtra(Tab.Tv); error = null },
                                        trending = trending, trendingBusy = trendingBusy,
                                        onDiscovery = { showAnime(it) }, onSearch = { startSearch(Tab.Catalog) },
                                        onList = ::openWatchlist, onResume = ::resumeAnime, onManage = { editingWatchId = it.id }
                                    )
                                    Tab.Watchlist -> key(watchLaunch) {
                                        WatchlistScreen(journal.titles.values.toList(), watchFilter,
                                            onSearch = { startSearch(Tab.Watchlist) },
                                            onAdd = { title, total -> journal.add(title, total) },
                                            onResume = ::resumeAnime, onManage = { editingWatchId = it.id })
                                    }
                                    Tab.Playlists -> PlaylistsScreen(local, baseUrl, ::notify, ::choosePlayback)
                                    Tab.Debrid -> DebridScreen(trending) { title, url ->
                                        choosePlayback(listOf(Episode(title, url = url)), 0)
                                    }
                                    Tab.More -> MoreScreen { if (it == Tab.Search) startSearch(Tab.More) else openExtra(it); error = null }
                                    Tab.About -> AboutScreen()
                                    Tab.Tv, Tab.TvHistory -> TvScreen(
                                        tvState, eco = eco, historyOnly = destination == Tab.TvHistory,
                                        onPick = { title, url -> choosePlayback(listOf(Episode(title, url = url)), 0) },
                                        onLink = { url -> openStudio(TvSelection("Vídeo por link", url)) },
                                        onTestCloud = {
                                            openStudio(TvSelection("Sintel · Blender Foundation",
                                                "https://media.w3.org/2010/05/sintel/trailer.mp4"))
                                        },
                                        onStop = { TvStudio.stop() },
                                        onSource = { choice ->
                                            val session = TvStudio.state.value.sessionId
                                            if (TvStudio.state.value.phase !in setOf(TvPhase.Idle, TvPhase.Error)) {
                                                val task = if (session == null) null else when (choice) {
                                                    is TvSourceSelection.Acervo -> TvStudio.requestSelection(session, choice.queue)
                                                    is TvSourceSelection.Direct -> TvStudio.requestDirectSelection(session, choice.selection)
                                                }
                                                if (task == null) throw java.io.IOException("Encerre a sessão atual para abrir outro vídeo.")
                                                task.quit.complete(Unit)
                                            } else {
                                                val selection = when (choice) {
                                                    is TvSourceSelection.Direct -> choice.selection
                                                    is TvSourceSelection.Acervo -> {
                                                        val item = choice.queue.items[choice.queue.index]
                                                        TvSelection(item.title, service.streamUrl(item.remotePath), service.sessionCookie(), choice.queue)
                                                    }
                                                }
                                                openStudio(selection)
                                            }
                                        }
                                    )
                                    Tab.Player -> PlayerHome({ url ->
                                        choosePlayback(listOf(Episode("Vídeo por URL", url = url)), 0)
                                    }, { choosePlayback(listOf(Episode("Demonstração offline", url = demoUri)), 0) })
                                    Tab.Settings -> AppSettings(
                                        themeMode, ::changeTheme, accent, { accent = it; prefs.edit().putString("accent", it).apply() },
                                        hapticsEnabled, { hapticsEnabled = it; prefs.edit().putBoolean("haptics", it).apply() },
                                        eco, { eco = it; prefs.edit().putBoolean("eco", it).apply() },
                                        baseUrl, { value ->
                                            if (value.isNotEmpty() && bridgeUrl(value) == null) false
                                            else {
                                                bridgeJob?.cancel()
                                                bridgeTesting = false
                                                bridgeOnline = null
                                                baseUrl = value
                                                prefs.edit().putString("bridge", value).apply()
                                                notify("Configuração da ponte salva.")
                                                true
                                            }
                                        }, bridgeStatus, bridgeTesting, {
                                            bridge?.let { url ->
                                                bridgeJob?.cancel()
                                                bridgeJob = scope.launch {
                                                    bridgeTesting = true
                                                    try {
                                                        val healthy = checkBridge(url)
                                                        bridgeOnline = healthy
                                                        notify(if (healthy) "Servidor respondeu ao teste." else "O servidor não respondeu ao teste.")
                                                    } finally {
                                                        bridgeTesting = false
                                                    }
                                                }
                                            }
                                        }, session != null, ::signOut
                                    )
                                    Tab.Downloads -> DownloadsScreen(
                                        rows = downloads, eco = eco, onRefresh = ::refreshDownloads,
                                        onAssign = { id, title ->
                                            scope.launch {
                                                downloads = withContext(Dispatchers.IO) {
                                                    AndroidDownloads.assignWork(context, id, title)
                                                    AndroidDownloads.query(context)
                                                }
                                            }
                                        },
                                        onRemove = { ids ->
                                            scope.launch {
                                                downloads = withContext(Dispatchers.IO) {
                                                    AndroidDownloads.remove(context, *ids.toLongArray())
                                                    AndroidDownloads.query(context)
                                                }
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                        onPlay = { row -> row.uri?.let { choosePlayback(listOf(Episode(row.title, url = it.toString())), 0) } }
                                    )
                                    Tab.Search -> DiscoverySearchScreen(
                                        query, { query = it }, searchEntries, searchResults, searchBusy, searchIssues,
                                        session != null, searchOrigin == Tab.Library,
                                        onOpen = { showAnime(it, it.titleFor(query)) },
                                        onHit = { hit ->
                                            when {
                                                hit.isPlayableFile() -> chooseAcervoFile(hit.path, hit.name)
                                                else -> {
                                                    tab = Tab.Library
                                                    openFolder(if (hit.isFolder()) hit.path else hit.path.substringBeforeLast('/', ""))
                                                }
                                            }
                                        }
                                    )
                                    Tab.Library, Tab.Saved -> {
                                        if (session == null) LoginScreen(loginBusy, error, themeMode, ::changeTheme) {
                                            scope.launch {
                                                loginBusy = true
                                                error = null
                                                try {
                                                    session = service.login { url ->
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                                                    }
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (e: Exception) {
                                                    error = e.message ?: "Não foi possível entrar."
                                                } finally {
                                                    loginBusy = false
                                                }
                                            }
                                        } else when (destination) {
                                            Tab.Library -> LibraryScreen(
                                                listing, loading, currentPath, error, favorites.contains(currentPath),
                                                anime = folderAnime?.takeIf { activeTitlePath != null &&
                                                    it.matchFolder(activeTitlePath.substringAfterLast('/')) },
                                                onSearch = { startSearch(Tab.Library) }, onLink = ::launchPublicLink,
                                                onAnime = { showAnime(it) },
                                                onSaveFolder = activeTitlePath?.let { path -> {
                                                    val anime = folderAnime?.takeIf { it.matchFolder(path.substringAfterLast('/')) }
                                                    val entry = if (anime != null) journal.save(anime, anime.titleForPortuguese(), path)
                                                    else journal.forPath(path) ?: journal.add(path.substringAfterLast('/'))
                                                    if (entry.folder == null) journal.link(entry.id, path)
                                                    editingWatchId = entry.id
                                                } },
                                                grid = libraryGrid, onLayout = { grid ->
                                                    libraryGrid = grid
                                                    prefs.edit().putBoolean("acervo_grid", grid).apply()
                                                }, artworkLookup = artworkLookup,
                                                art = folderArt?.takeIf { it.first == activeTitlePath }?.second,
                                                discovery = discovery, onRecommendation = ::openRecommendation,
                                                onUp = { goUpLibrary() },
                                                onFavorite = { toggleFavorite(currentPath) }, onOpenFolder = ::openFolder,
                                                onPlay = { file ->
                                                    val queue = acervoVideoFiles(listing?.files.orEmpty())
                                                        .map { trackedFile(it.name, joinRemote(currentPath, it.name), folderAnime) }
                                                    val index = queue.indexOfFirst { it.title == file.name }
                                                    if (index >= 0) choosePlayback(queue, index)
                                                    else choosePlayback(listOf(trackedFile(file.name, joinRemote(currentPath, file.name), folderAnime)), 0)
                                                },
                                                onPlaylist = { file -> addToPlaylist = trackedFile(file.name, joinRemote(currentPath, file.name), folderAnime) },
                                                onDownload = { file ->
                                                    val remote = joinRemote(currentPath, file.name)
                                                    val workPath = activeTitlePath
                                                    scope.launch {
                                                        try {
                                                            val cookie = service.sessionCookie()
                                                            val id = withContext(Dispatchers.IO) {
                                                                AndroidDownloads.enqueue(context, service.streamUrl(remote), cookie, file.name, workPath)
                                                            }
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            openExtra(Tab.Downloads)
                                                            notify("Download adicionado à fila (nº $id).")
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (e: Exception) {
                                                            notify(e.message ?: "Falha ao iniciar download.")
                                                        }
                                                    }
                                                },
                                                onRetry = { openFolder(currentPath) }
                                            )
                                            Tab.Saved -> SavedScreen(favorites.toList(), { path ->
                                                if (listing == null) currentPath = path else openFolder(path)
                                                tab = Tab.Library
                                            }, ::toggleFavorite)
                                            else -> Unit
                                        }
                                    }
                                }
                            }
                        }

                    }
                }
            }
            pickedAnime?.let { anime ->
                AnimeDetailDialog(anime, pickedTitle, pickedFiles, session != null,
                    saved = journal.find(anime),
                    onSave = { journal.save(anime, pickedTitle, pickedFiles.folders.firstOrNull()) },
                    onManage = { pickedAnime = null; editingWatchId = it.id },
                    onClose = { pickedAnime = null }, onLink = ::launchPublicLink,
                    onFolder = { path ->
                        knownFolderAnime = path to anime
                        pickedAnime = null
                        tab = Tab.Library
                        openFolder(path)
                    },
                    onFile = { path, file ->
                        val target = joinRemote(path, file.name)
                        knownFolderAnime = path to anime
                        pickedAnime = null
                        if (file.isDirectory) {
                            tab = Tab.Library
                            openFolder(target)
                        } else chooseAcervoFile(target, file.name, anime)
                    }
                )
            }
            editingWatchId?.let { id ->
                journal.titles[id]?.let { entry ->
                    WatchEditor(entry, onClose = { editingWatchId = null },
                        onStatus = { journal.setStatus(id, it) },
                        onWatch = { number, watched -> journal.setWatched(id, number, watched) },
                        onThrough = { journal.markThrough(id, it) },
                        onRemove = { journal.remove(id); editingWatchId = null })
                }
            }
            destinationChoice?.let { choice ->
                val episode = choice.queue[choice.index]
                AlertDialog(
                    onDismissRequest = { destinationChoice = null },
                    title = { Text("Onde quer assistir?") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(episode.title, style = MaterialTheme.typography.titleMedium)
                            Text("Use o player do celular ou prepare este vídeo para a TV pelo Wi-Fi.")
                        }
                    },
                    confirmButton = { TextButton(onClick = {
                        destinationChoice = null
                        play(choice.queue, choice.index)
                    }) { Text("No celular") } },
                    dismissButton = { TextButton(onClick = {
                        destinationChoice = null
                        playbackJob?.cancel()
                        playbackJob = scope.launch {
                            try {
                                val item = resolve(choice.queue, choice.index)
                                openStudio(TvSelection(episode.title, item.url, item.cookie, tvQueue(choice.queue, choice.index)))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                notify(e.message ?: "Não foi possível enviar este vídeo à TV.")
                            }
                        }
                    }) { Text("Na TV") } }
                )
            }
            addToPlaylist?.let { episode ->
                AddToPlaylistDialog(local, episode, { addToPlaylist = null }) {
                    addToPlaylist = null
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    notify("Adicionado à playlist.")
                }
            }
        }
    }
}

private object SilentHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

private val bridgeClient = OkHttpClient.Builder().callTimeout(2, TimeUnit.SECONDS)
    .followRedirects(false).followSslRedirects(false).build()

private suspend fun checkBridge(base: HttpUrl): Boolean = withContext(Dispatchers.IO) {
    val health = base.newBuilder().apply {
        if (base.pathSegments.lastOrNull() == "") removePathSegment(base.pathSize - 1)
        addPathSegment("health")
    }.build()
    try {
        bridgeClient.newCall(Request.Builder().url(health).build()).execute().use { it.isSuccessful }
    } catch (_: java.io.IOException) {
        false
    }
}

@Composable
private fun MoreScreen(onOpen: (Tab) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("FERRAMENTAS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                Text("Mais", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text("Gerencie suas sessões, arquivos e preferências.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(extraTabs) { page -> SimpleResultCard(page.label, when (page) {
            Tab.Tv -> "Envie vídeo e legendas à TV pelo Wi-Fi"
            Tab.TvHistory -> "Abra e gerencie suas conversões"
            Tab.Player -> "URL de vídeo ou demo offline"
            Tab.Downloads -> "Arquivos disponíveis no dispositivo"
            Tab.Search -> "Consulte a biblioteca do Anitsu"
            Tab.Saved -> "Atalhos das suas pastas favoritas"
            Tab.Settings -> "Tema, feedback tátil e servidor"
            else -> "Recursos e informações do dispositivo"
        }, page.mark) { onOpen(page) } }
    }
}

@Composable
private fun Header(signedIn: Boolean, tvActive: Boolean, onTv: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.widthIn(max = 980.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(painterResource(R.drawable.ic_lumetela), contentDescription = null, Modifier.size(36.dp))
                Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black)
                if (tvActive) TextButton(onClick = onTv) { Text("TV ativa") }
                else Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
                        Text(if (signedIn) "Conectado" else "Modo local",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(
    busy: Boolean,
    error: String?,
    themeMode: String,
    onTheme: (String) -> Unit,
    onLogin: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.surfaceVariant)))) {
        Box(Modifier.align(Alignment.TopEnd).padding(top = 26.dp, end = 18.dp).size(150.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = .08f)))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(painterResource(R.drawable.ic_lumetela), contentDescription = null, Modifier.size(76.dp))
            Spacer(Modifier.height(20.dp))
            Text("SUA PRÓXIMA MARATONA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(8.dp))
            Text("Histórias que\nficam com você.", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, lineHeight = 38.sp)
            Spacer(Modifier.height(10.dp))
            Text("Entre com a conta Discord que você já usa no Anitsu para acessar seu acervo.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(22.dp))
            Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .88f))) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    if (!error.isNullOrBlank()) {
                        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(12.dp))
                    }
                    HapticButton(onClick = onLogin, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Text(if (error.isNullOrBlank()) "Continuar com Discord" else "Tentar login novamente", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("O navegador tenta voltar automaticamente. Se não voltar, toque em Abrir LumeTela na página de retorno.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(22.dp))
            Text("APARÊNCIA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            ChoiceRow(themeChoices, themeMode, onTheme)
        }
    }
}

@Composable
private fun LibraryScreen(
    listing: DirectoryListing?, loading: Boolean, currentPath: String, error: String?, isFavorite: Boolean,
    anime: DiscoveryAnime?, grid: Boolean, onLayout: (Boolean) -> Unit,
    artworkLookup: AcervoArtworkLookup, art: AcervoArtwork?, discovery: AnimeDiscovery,
    onRecommendation: (DiscoveryAnime) -> Unit, onSearch: () -> Unit, onLink: (String) -> Unit, onAnime: (DiscoveryAnime) -> Unit,
    onSaveFolder: (() -> Unit)?, onUp: () -> Unit, onFavorite: () -> Unit, onOpenFolder: (String) -> Unit,
    onPlay: (AniFile) -> Unit, onPlaylist: (AniFile) -> Unit, onDownload: (AniFile) -> Unit, onRetry: () -> Unit
) {
    val backdrop = art?.background ?: art?.cover
    val hasArt = backdrop != null
    Box(Modifier.fillMaxSize()) {
        if (backdrop != null) {
            CoverArt(backdrop, Modifier.matchParentSize(), highResolution = true, fallbackUrl = art?.cover)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                Color.Black.copy(alpha = 0.24f), Color.Black.copy(alpha = 0.72f),
                MaterialTheme.colorScheme.background.copy(alpha = 0.95f)))))
        }
        key(currentPath) {
            LazyVerticalGrid(if (grid) GridCells.Adaptive(145.dp) else GridCells.Fixed(1),
                modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
                    FilledTonalButton(onClick = onSearch, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Search, contentDescription = null, Modifier.size(19.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Buscar no Acervo")
                    }
                }
                item(key = "location", span = { GridItemSpan(maxLineSpan) }) {
                    Card(modifier = if (hasArt) Modifier.padding(top = 72.dp) else Modifier, colors = if (hasArt) CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.42f), contentColor = Color.White)
                        else CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 11.dp, bottom = 11.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("SEU ACERVO  /  ${listing?.files?.size ?: 0} ITENS",
                                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Text(currentPath.substringAfterLast('/').ifBlank { "Minhas pastas" },
                                    style = if (hasArt) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                                if (currentPath.isNotBlank()) Text(currentPath.replace("/", " › "), maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                            if (currentPath.isNotBlank()) {
                                IconButton(onClick = onUp, modifier = Modifier.semantics { contentDescription = "Pasta anterior" }) { Text("↑") }
                                IconButton(onClick = onFavorite, modifier = Modifier.semantics { contentDescription = "Favoritar pasta" }) {
                                    Text(if (isFavorite) "♥" else "♡", fontSize = 23.sp)
                                }
                            }
                        }
                    }
                }
                if (listing?.files?.any { it.isDirectory } == true) item(key = "layout", span = { GridItemSpan(maxLineSpan) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !grid, onClick = { onLayout(false) }, label = { Text("Lista") })
                        FilterChip(selected = grid, onClick = { onLayout(true) }, label = { Text("Grade") })
                    }
                }
                if (onSaveFolder != null) item(key = "diary", span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedButton(onClick = onSaveFolder) { Text("Minha Lista · Salvar ou editar progresso") }
                }
                if (anime != null) item(key = "metadata", span = { GridItemSpan(maxLineSpan) }) {
                    AnimeOverview(anime, short = true, onLink = onLink, onDetails = { onAnime(anime) })
                }
                if (anime != null) item(key = "editorial", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnimeEditorialSections(anime, discovery, onRecommendation)
                        AnimeThemeVideos(anime)
                    }
                }
                if (anime == null) art?.cinema?.let { movie ->
                    item(key = "cinema-info", span = { GridItemSpan(maxLineSpan) }) {
                        Card {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CoverArt(art.cover ?: art.background, Modifier.size(91.dp, 132.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(if (movie.kind.id == "movie") "Filme · Cinemeta" else "Série · Cinemeta",
                                            style = MaterialTheme.typography.labelMedium)
                                        Text(movie.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        if (movie.year.isNotBlank()) Text(movie.year, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                if (movie.description.isNotBlank()) {
                                    Text("Sinopse", fontWeight = FontWeight.Bold)
                                    Text(movie.description, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                when {
                    loading -> item(span = { GridItemSpan(maxLineSpan) }) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    error != null -> item(span = { GridItemSpan(maxLineSpan) }) { ErrorPanel(error, onRetry) }
                    listing == null -> item(span = { GridItemSpan(maxLineSpan) }) { EmptyPanel("Nenhuma pasta carregada.", "Toque em atualizar para tentar novamente.", onRetry) }
                    listing.files.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) { EmptyPanel("Esta pasta está vazia", "Quando houver arquivos, eles aparecerão aqui.", null) }
                    else -> {
                        val grouped = listing.files.groupBy { file ->
                            when {
                                file.isDirectory -> "Pastas e versões"
                                file.isPlayable -> "Vídeos e áudio"
                                else -> "Legendas e outros arquivos"
                            }
                        }
                        listOf("Vídeos e áudio", "Pastas e versões", "Legendas e outros arquivos").forEach { title ->
                            val files = grouped[title].orEmpty().sortedWith { a, b -> moe.twicestans.anigui.android.data.compareEpisodeNames(a.name, b.name) }
                            if (files.isNotEmpty()) {
                                item(key = title, span = { GridItemSpan(maxLineSpan) }) { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                                gridItems(files, key = { (if (it.isDirectory) "d:" else "f:") + it.name },
                                    span = { GridItemSpan(if (grid && it.isDirectory) 1 else maxLineSpan) }) { file ->
                                    val path = joinRemote(currentPath, file.name)
                                    val artwork by produceState<AcervoArtwork?>(null, path, artworkLookup) {
                                        if (file.isDirectory && animeFolder(path) == path && isPublicAnimeQuery(file.name)) {
                                            value = artworkLookup.find(path)
                                        }
                                    }
                                    if (grid && file.isDirectory) {
                                        Card(onClick = { onOpenFolder(path) }, modifier = Modifier.fillMaxWidth()) {
                                            if (artwork?.cover != null || artwork?.background != null) CoverArt(artwork?.cover ?: artwork?.background, Modifier.fillMaxWidth().aspectRatio(0.78f))
                                            else Box(Modifier.fillMaxWidth().aspectRatio(0.78f)
                                                .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer,
                                                    MaterialTheme.colorScheme.secondaryContainer))), contentAlignment = Alignment.Center) {
                                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(file.name.take(1).uppercase(), style = MaterialTheme.typography.displaySmall)
                                                if (artwork == null && animeFolder(path) == path) {
                                                    Text("Capa indisponível", style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                            }
                                            Text(file.name, Modifier.padding(10.dp).heightIn(min = 44.dp), maxLines = 2,
                                                overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                        }
                                    } else FileCard(file, onClick = {
                                        if (file.isDirectory) onOpenFolder(path)
                                        else if (file.isPlayable) onPlay(file)
                                    }, onPlaylist = if (!file.isDirectory && file.isPlayable) ({ onPlaylist(file) }) else null,
                                        onDownload = if (!file.isDirectory) ({ onDownload(file) }) else null, cover = artwork?.cover ?: artwork?.background)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileCard(file: AniFile, onClick: () -> Unit, onPlaylist: (() -> Unit)?, onDownload: (() -> Unit)?, cover: String? = null) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Card(
        modifier = Modifier.fillMaxWidth().lumePress(interaction).clickable(interactionSource = interaction, indication = LocalIndication.current) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f))
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cover != null) CoverArt(cover, Modifier.size(width = 44.dp, height = 62.dp))
            else Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text(if (file.isDirectory) "▰" else if (file.isPlayable) "▶" else "▤", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(file.name, fontWeight = FontWeight.SemiBold, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(3.dp))
                Text(
                    if (file.isDirectory) "Pasta" else listOfNotNull(if (file.size > 0) formatBytes(file.size) else null, file.extension?.removePrefix(".")?.uppercase()).joinToString(" · ").ifBlank { "Arquivo" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onPlaylist != null) {
                IconButton(modifier = Modifier.semantics { contentDescription = "Adicionar à playlist" }, onClick = onPlaylist) {
                    Text("+", fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (onDownload != null) {
                IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onDownload() }) {
                    Text("↓", fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                Text(if (file.isDirectory) "›" else "", fontSize = 25.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
    }
}

@Composable
private fun DownloadsScreen(
    rows: List<AndroidDownload>, eco: Boolean, onRefresh: () -> Unit, onAssign: (Long, String) -> Unit,
    onRemove: (List<Long>) -> Unit, onPlay: (AndroidDownload) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingExport by rememberSaveable { mutableStateOf<Long?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingExport
        pendingExport = null
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && id != null && uri?.scheme == "content") {
            exporting = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { AndroidDownloads.export(context, id, uri) }
                    exportMessage = "Vídeo original salvo no local escolhido."
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    exportMessage = "Não foi possível salvar a cópia. Confira o espaço e tente outro local."
                } finally {
                    exporting = false
                }
            }
        }
    }
    fun saveOriginal(row: AndroidDownload) {
        pendingExport = row.id
        exportMessage = null
        val mime = android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(row.title.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
        val create = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(mime).putExtra(Intent.EXTRA_TITLE, row.title)
        if (runCatching { exportPicker.launch(create) }.isFailure) {
            pendingExport = null
            exportMessage = "O seletor de arquivos do Android não está disponível."
        }
    }
    var pendingRemoval by remember { mutableStateOf<List<Long>>(emptyList()) }
    var editingWork by remember { mutableStateOf<AndroidDownload?>(null) }
    var workInput by remember { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var expandedWork by rememberSaveable { mutableStateOf<String?>(null) }
    var blackScreen by remember { mutableStateOf(false) }
    var journeyDownloadId by remember { mutableStateOf<Long?>(null) }
    val tracked = rows.firstOrNull { it.id == journeyDownloadId }
    val nextActive = rows.firstOrNull { AndroidDownloads.isActive(it.status) }
    val arrived = tracked?.status == DownloadManager.STATUS_SUCCESSFUL
    LaunchedEffect(tracked?.id, tracked?.status, nextActive?.id) {
        if (arrived) delay(4_000)
        if (tracked == null || !AndroidDownloads.isActive(tracked.status)) journeyDownloadId = nextActive?.id
    }
    val actualProgress = when {
        arrived -> 1f
        tracked != null && tracked.total > 0 && AndroidDownloads.isActive(tracked.status) ->
            (tracked.downloaded.toDouble() / tracked.total).toFloat().coerceIn(0f, .999f)
        else -> null
    }
    val canDimScreen = exporting || nextActive != null
    LaunchedEffect(canDimScreen) {
        if (!canDimScreen) {
            blackScreen = false
        }
    }
    if (blackScreen && canDimScreen) BlackScreen { blackScreen = false }
    val completed = rows.filter { it.status == DownloadManager.STATUS_SUCCESSFUL }
    if (pendingRemoval.isNotEmpty()) AlertDialog(
        onDismissRequest = { pendingRemoval = emptyList() },
        title = { Text("Remover downloads?") },
        text = { Text("O LumeTela vai apagar ${pendingRemoval.size} arquivo(s) ou cancelar seus downloads. Os arquivos do servidor ficam no acervo.") },
        confirmButton = { TextButton(onClick = { onRemove(pendingRemoval); pendingRemoval = emptyList() }) { Text("Remover") } },
        dismissButton = { TextButton(onClick = { pendingRemoval = emptyList() }) { Text("Cancelar") } }
    )
    editingWork?.let { row ->
        AlertDialog(
            onDismissRequest = { editingWork = null },
            title = { Text("Organizar por obra") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    OutlinedTextField(value = workInput, onValueChange = { workInput = it.take(120) },
                        label = { Text("Nome da obra") }, singleLine = true)
                    Text("A mudança organiza a lista; o arquivo permanece na pasta atual.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = {
                onAssign(row.id, workInput)
                expandedWork = workInput.trim().takeIf { it.isNotEmpty() }?.let { "obra:$it" } ?: "sem_obra"
                editingWork = null
            }) { Text("Salvar") } },
            dismissButton = { TextButton(onClick = { editingWork = null }) { Text("Cancelar") } }
        )
    }
    val query = search.trim()
    val filtered = rows.filter { it.title.contains(query, ignoreCase = true) || it.work?.contains(query, ignoreCase = true) == true }
    val groups = filtered.groupBy { it.work?.let { title -> "obra:$title" } ?: "sem_obra" }.entries.sortedWith(
        compareByDescending<Map.Entry<String, List<AndroidDownload>>> { group -> group.value.any { AndroidDownloads.isActive(it.status) } }
            .thenBy { it.key.lowercase(Locale.ROOT) }
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SEU ACERVO OFFLINE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Downloads", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = onRefresh) { Text("Atualizar") }
                    }
                    Text("${completed.size} concluídos · ${formatBytes(rows.sumOf { it.downloaded.coerceAtLeast(0) })} no dispositivo",
                        style = MaterialTheme.typography.bodyMedium)
                    Text("${rows.mapNotNull { it.work }.distinct().size} obras identificadas",
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (canDimScreen || arrived) item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (canDimScreen) FilledTonalButton(onClick = { blackScreen = true }) { Text("Tela preta · economizar bateria") }
                if (!blackScreen) RetroWaitAnimation(animate = !eco, downloadProgress = actualProgress)
                Text("Toque na tela preta ou use Voltar para retornar.", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (exporting) item { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Copiando o vídeo para o local escolhido…") }
        exportMessage?.let { message -> item { Text(message) } }
        if (rows.isNotEmpty()) item {
            OutlinedTextField(value = search, onValueChange = { search = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), label = { Text("Buscar obra ou arquivo") })
        }
        if (completed.isNotEmpty()) item { TextButton(onClick = { pendingRemoval = completed.map { it.id } }) { Text("Limpar downloads concluídos") } }
        if (rows.isEmpty()) item { EmptyPanel("Sua fila está vazia", "Toque na seta ao lado de um episódio para baixar.", null) }
        else if (groups.isEmpty()) item { Text("Nenhum download encontrado. Tente outra busca.") }
        items(groups, key = { it.key }) { group ->
            val opened = expandedWork == group.key
            val displayName = group.value.first().work ?: "Sem obra"
            val finished = group.value.count { it.status == DownloadManager.STATUS_SUCCESSFUL }
            val active = group.value.count { AndroidDownloads.isActive(it.status) }
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f))) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (group.key == "sem_obra") "PARA ORGANIZAR" else "OBRA", color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text(displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${group.value.size} arquivo(s) · $finished concluído(s)" +
                                if (active > 0) " · $active em andamento" else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { expandedWork = if (opened) null else group.key }) { Text(if (opened) "Fechar" else "Abrir") }
                    }
                    if (opened) group.value.forEach { row ->
                        HorizontalDivider()
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            val complete = row.status == DownloadManager.STATUS_SUCCESSFUL
                            val failed = row.status == DownloadManager.STATUS_FAILED
                            val progress = if (row.total > 0) row.downloaded.toFloat() / row.total else 0f
                            Text(row.title, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(downloadStatus(row), style = MaterialTheme.typography.labelSmall,
                                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!complete && !failed) {
                                Spacer(Modifier.height(8.dp))
                                if (row.id != journeyDownloadId || actualProgress == null || blackScreen) {
                                    if (row.total > 0) LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (complete && row.uri != null) TextButton(onClick = { onPlay(row) }) { Text("Assistir") }
                                if (complete && row.uri != null) TextButton(enabled = !exporting && pendingExport == null,
                                    onClick = { saveOriginal(row) }) { Text("Salvar em…") }
                                TextButton(onClick = {
                                    editingWork = row
                                    workInput = row.work.orEmpty()
                                }) { Text("Alterar obra") }
                                TextButton(onClick = { pendingRemoval = listOf(row.id) }) { Text("Excluir") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedScreen(favorites: List<String>, onOpen: (String) -> Unit, onRemove: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Text("Pastas salvas", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Acesso rápido aos seus favoritos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        if (favorites.isEmpty()) EmptyPanel("Sem pastas salvas", "Use o coração no Acervo para guardar uma pasta aqui.", null)
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(favorites, key = { it }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SimpleResultCard(title = it.substringAfterLast('/'), subtitle = it, mark = "♥") { onOpen(it) } }
                    IconButton(onClick = { onRemove(it) }) { Text("×", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 22.sp) }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
private fun PlayerScreen(
    title: String, url: String, cookie: String, sourceKey: Int, demo: Boolean, eco: Boolean,
    resumeAt: Long, onCheckpoint: (Long) -> Unit, onClose: () -> Unit, onTv: () -> Unit, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, onComplete: () -> Unit
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val originalOrientation = remember(activity) { activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    val player = remember(url, cookie, sourceKey) { createStreamPlayer(context, url, cookie, resumeAt) }
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var theater by rememberSaveable { mutableStateOf(false) }
    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    BackHandler(enabled = fullScreen || theater) {
        if (fullScreen) fullScreen = false else theater = false
    }
    val completed by rememberUpdatedState(onComplete)
    var failed by remember(player) { mutableStateOf<String?>(null) }
    var position by remember(player) { mutableIntStateOf(0) }
    var duration by remember(player) { mutableIntStateOf(0) }
    var hasAudio by remember(player) { mutableStateOf(false) }
    var hasText by remember(player) { mutableStateOf(false) }
    var seekable by remember(player) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (player.playbackState != Player.STATE_ENDED) onCheckpoint(player.currentPosition)
                player.pause()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(player, speed) { player.setPlaybackSpeed(speed) }
    LaunchedEffect(player) {
        while (true) {
            delay(7_000)
            if (player.isPlaying) onCheckpoint(player.currentPosition)
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                hasAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
                hasText = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) completed()
            }

            override fun onEvents(player: Player, events: Player.Events) {
                seekable = player.isCurrentMediaItemSeekable
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = error.message ?: "Não foi possível reproduzir este arquivo."
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            if (player.playbackState != Player.STATE_ENDED) onCheckpoint(player.currentPosition)
            player.release()
        }
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = originalOrientation
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    SideEffect {
        activity?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (fullScreen) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = originalOrientation
            }
        }
    }
    LaunchedEffect(player, eco, fullScreen, theater) {
        if (fullScreen || theater) return@LaunchedEffect
        while (true) {
            position = player.currentPosition.toInt().coerceAtLeast(0)
            duration = player.duration.takeIf { it != C.TIME_UNSET }?.toInt()?.coerceAtLeast(0) ?: 0
            delay(if (eco) 1500 else 500)
        }
    }

    val audioDialog = {
        if (hasAudio) TrackSelectionDialogBuilder(context, "Faixa de áudio", player, C.TRACK_TYPE_AUDIO)
            .setShowDisableOption(false).build().show()
        else Toast.makeText(context, "Nenhuma faixa de áudio alternativa encontrada.", Toast.LENGTH_SHORT).show()
    }
    val subtitleDialog = {
        if (hasText) TrackSelectionDialogBuilder(context, "Legendas", player, C.TRACK_TYPE_TEXT)
            .setShowDisableOption(true).build().show()
        else Toast.makeText(context, "Este vídeo não expõe faixas de legenda ao player.", Toast.LENGTH_SHORT).show()
    }
    val openExternal = {
        if (cookie.isEmpty()) openVideoExternally(context, url)
        else Toast.makeText(context, "Baixe este vídeo e abra em Downloads para usar um player externo.", Toast.LENGTH_LONG).show()
    }

    val activePlayer = player
    val pageModifier = when {
        fullScreen -> Modifier.fillMaxSize()
        theater -> Modifier.fillMaxSize().navigationBarsPadding()
        else -> Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState())
    }
    Column(pageModifier.background(Color.Black)) {
        AnimatedVisibility(visible = !fullScreen,
            enter = fadeIn(lumeEffects(!eco)) + expandVertically(lumeEffects(!eco)),
            exit = fadeOut(lumeEffects(!eco)) + shrinkVertically(lumeEffects(!eco))) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) { Text("‹", fontSize = 32.sp, color = MaterialTheme.colorScheme.primary) }
                Column(Modifier.weight(1f)) {
                    Text(if (demo) "DEMONSTRAÇÃO OFFLINE" else "ASSISTINDO AGORA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                IconButton(modifier = Modifier.semantics { contentDescription = "Enviar para a TV" }, onClick = onTv) {
                    Text("▣", fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(modifier = Modifier.semantics { contentDescription = if (theater) "Sair do modo teatro" else "Modo teatro" },
                    onClick = { theater = !theater }) { Text(if (theater) "⊟" else "▭", fontSize = 24.sp) }
                IconButton(modifier = Modifier.semantics { contentDescription = "Tela cheia" }, onClick = { fullScreen = true }) {
                    Text("⛶", fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .then(if (fullScreen || theater) Modifier.weight(1f) else Modifier.aspectRatio(16f / 9f))
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        setPlayer(activePlayer)
                        useController = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        controllerShowTimeoutMs = 4_500
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        setKeepContentOnPlayerReset(false)
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { it.setPlayer(activePlayer) },
                onRelease = { it.setPlayer(null) },
                modifier = Modifier.fillMaxSize()
            )
            if (fullScreen) {
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .78f), Color.Transparent)))
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { fullScreen = false }) { Text("×", fontSize = 26.sp, color = Color.White) }
                    Text(title, Modifier.weight(1f), color = Color.White, maxLines = 1, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = audioDialog, enabled = hasAudio) { Text("♫", color = Color.White, fontSize = 21.sp) }
                    IconButton(onClick = subtitleDialog) { Text("CC", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                    if (!demo) IconButton(onClick = openExternal) { Text("↗", color = Color.White, fontSize = 22.sp) }
                }
            }
        }
        if (theater && !fullScreen && failed != null) {
            Text(failed.orEmpty(), Modifier.padding(12.dp), color = Color.White)
        }
        AnimatedVisibility(visible = !fullScreen && !theater,
            enter = fadeIn(lumeEffects(!eco)) + expandVertically(lumeEffects(!eco)),
            exit = fadeOut(lumeEffects(!eco)) + shrinkVertically(lumeEffects(!eco))) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 18.dp, vertical = 18.dp)) {
                Text("CONTROLES DO PLAYER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2)
                Spacer(Modifier.height(6.dp))
                Text("${formatTime(position)}  /  ${formatTime(duration)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) { Text("Anterior") }
                    FilledTonalButton(onClick = { onNext?.invoke() }, enabled = onNext != null) { Text("Próximo") }
                    FilledTonalButton(onClick = {
                        val target = player.currentPosition + 85_000
                        player.seekTo(if (player.duration > 0) target.coerceAtMost(player.duration) else target)
                    }, enabled = seekable) { Text("Pular abertura (+85 s)") }
                    OptionMenu("Velocidade $speed×", listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map { it to "$it×" }) { speed = it }
                }
                if (!demo) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = audioDialog, enabled = hasAudio) { Text("♫ Áudio") }
                    FilledTonalButton(onClick = subtitleDialog, enabled = hasText) { Text("CC Legendas") }
                    OutlinedButton(onClick = openExternal) { Text("↗ Externo") }
                }
                if (failed != null) {
                    Spacer(Modifier.height(14.dp))
                    Text(failed!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    Text("Tente novamente ou abra o arquivo em um player compatível.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(16.dp))
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .72f))) {
                    Text(
                        "Dica: o menu de reprodução permite buscar na linha do tempo. As faixas disponíveis dependem do arquivo e do formato de legenda.",
                        Modifier.padding(15.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(16.dp))
                HapticOutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Fechar player") }
            }
        }
    }
}

private fun openVideoExternally(context: Context, url: String) {
    try {
        val uri = android.net.Uri.parse(url)
        val type = if (uri.lastPathSegment?.endsWith(".m3u8", ignoreCase = true) == true) "application/vnd.apple.mpegurl" else "video/*"
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
        if (uri.scheme == "content") intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, "Abrir vídeo com"))
    } catch (_: android.content.ActivityNotFoundException) {
        Toast.makeText(context, "Nenhum player externo compatível foi encontrado.", Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, "O Android não permitiu compartilhar este vídeo.", Toast.LENGTH_LONG).show()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun SimpleResultCard(title: String, subtitle: String, mark: String, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Card(
        modifier = Modifier.fillMaxWidth().lumePress(interaction).clickable(interactionSource = interaction, indication = LocalIndication.current) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
        },
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f))
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(mark, fontSize = 21.sp, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text("›", fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EmptyPanel(title: String, subtitle: String, action: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(58.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Text("· · ·", color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(5.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            HapticTextButton(onClick = action) { Text("Tentar novamente") }
        }
    }
}

@Composable
private fun ErrorPanel(message: String, retry: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Algo não deu certo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (retry != null) {
            Spacer(Modifier.height(12.dp))
            HapticOutlinedButton(onClick = retry) { Text("Tentar novamente") }
        }
    }
}

@Composable
private fun HapticButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Button(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }, modifier = modifier, enabled = enabled, content = content)
}

@Composable
private fun HapticOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }, modifier = modifier, content = content)
}

@Composable
private fun HapticTextButton(
    onClick: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    TextButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }, content = content)
}

private fun joinRemote(parent: String, child: String): String = listOf(parent.trim('/'), child.trim('/')).filter { it.isNotBlank() }.joinToString("/")

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format(Locale.getDefault(), "%.1f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatTime(ms: Int): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

private fun downloadStatus(row: AndroidDownload): String = when (row.status) {
    DownloadManager.STATUS_SUCCESSFUL -> "Concluído · ${formatBytes(row.total.coerceAtLeast(row.downloaded))}"
    DownloadManager.STATUS_FAILED -> "Falhou (código ${row.reason})"
    DownloadManager.STATUS_PAUSED -> "Pausado pelo Android · ${formatBytes(row.downloaded)}"
    DownloadManager.STATUS_PENDING -> "Na fila"
    DownloadManager.STATUS_RUNNING -> if (row.total > 0) "${(row.downloaded * 100 / row.total).coerceIn(0, 100)}% · ${formatBytes(row.downloaded)} de ${formatBytes(row.total)}" else "Baixando · ${formatBytes(row.downloaded)}"
    else -> "Preparando download"
}
