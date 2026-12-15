package moe.twicestans.lumetelatv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Composable
internal fun TvLibraryScreen(source: String, query: String, page: StudioPage?, busy: Boolean, error: String?,
    artworkSession: String, loadArtwork: suspend (String, String) -> String?,
    hasHistory: Boolean, allowDownloads: Boolean = true, kind: String, shelf: String, onKind: (String) -> Unit, onShelf: (String) -> Unit,
    onSource: (String) -> Unit, onQuery: (String) -> Unit, onSearch: () -> Unit,
    onBack: () -> Unit, onOpen: (StudioItem) -> Unit) {
    val artQueue = remember { Mutex() }
    val artCache = remember(source, page, artworkSession) { mutableStateMapOf<String, String>() }
    val first = remember { FocusRequester() }
    val grid = rememberLazyGridState()
    val keyboard = LocalSoftwareKeyboardController.current
    val firstPlayable = page?.items?.indexOfFirst { it.folder || it.playable } ?: -1
    var selected by remember { mutableStateOf<StudioItem?>(null) }
    LaunchedEffect(Unit) { withFrameNanos { }; first.requestFocus() }
    LaunchedEffect(busy, error) { if (!busy && error != null) { withFrameNanos { }; first.requestFocus() } }
    LaunchedEffect(page) {
        if (firstPlayable >= 0) {
            grid.scrollToItem(firstPlayable)
        }
    }
    BackHandler(enabled = selected == null, onBack = onBack)
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF172030), Color(0xFF0A0E16))))
        .padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Buscar vídeos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(query, onQuery, Modifier.weight(1f), singleLine = true,
                placeholder = { Text("Anime, filme ou episódio") }, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch() }))
            TvButton("Buscar", enabled = !busy) { keyboard?.hide(); onSearch() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("acervo" to "Acervo", "downloads" to "Downloads", "stremio" to "Stremio").filter { allowDownloads || it.first != "downloads" }.forEach { (key, label) ->
                TvButton(label, if (source == key) Modifier.focusRequester(first) else Modifier,
                    selected = source == key, compact = true) { if (!busy) onSource(key) }
            }
            TvButton(if (hasHistory) "Pasta anterior" else "Estúdio", compact = true, onClick = onBack)
        }
        if (source == "stremio" && !hasHistory) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("movie" to "Filmes", "series" to "Séries").forEach { (value, label) ->
                    TvButton(label, selected = value == kind, compact = true) { onKind(value) }
                }
                Spacer(Modifier.width(8.dp))
                listOf("Popular" to "Populares", "Featured" to "Bem avaliados", "Animation" to "Animação").forEach { (value, label) ->
                    TvButton(label, selected = query.isBlank() && value == shelf, compact = true) { onShelf(value) }
                }
            }
        }
        if (busy) Text("Carregando…", style = MaterialTheme.typography.bodySmall)
        else if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        else Text(if (page == null) "Selecione uma fonte e pesquise." else if (page.items.isEmpty()) "Nenhum título encontrado." else "${page.items.size} itens", style = MaterialTheme.typography.bodySmall)
        val rows = page?.items.orEmpty()
        val posters = source == "stremio" && !hasHistory
        LazyVerticalGrid(columns = GridCells.Fixed(5), state = grid, modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(rows, key = { _, item -> item.id }) { _, item ->
                val supplied = item.poster.takeIf(::safePoster).orEmpty()
                if (supplied.isEmpty() && artworkSession.isNotBlank() && source != "stremio" &&
                    (item.playable || item.kind == "acervo-title")) {
                    LaunchedEffect(item.id, artworkSession, artCache) {
                        if (!artCache.containsKey(item.id)) artQueue.withLock {
                            try { artCache[item.id] = loadArtwork(source, item.id).orEmpty() }
                            catch (error: CancellationException) { throw error }
                            catch (_: Exception) { /* Older phones and unavailable artwork keep the placeholder. */ }
                        }
                    }
                }
                val artwork = supplied.ifBlank { artCache[item.id].orEmpty() }
                TvResultCard(item, artwork, posters, source == "stremio" && !item.folder) {
                    if (!busy) { if (item.folder || source == "stremio") onOpen(item) else selected = item }
                }
            }
        }
    }
    selected?.let { item ->
        val confirmFocus = remember(item.id) { FocusRequester() }
        AlertDialog(onDismissRequest = { selected = null }, title = { Text("Abrir vídeo?") },
            text = { Text("${item.name}\nA conversão atual será interrompida.") },
            confirmButton = {
                LaunchedEffect(item.id) { withFrameNanos { }; confirmFocus.requestFocus() }
                TextButton(onClick = { selected = null; onOpen(item) }, modifier = Modifier.focusRequester(confirmFocus)) { Text("Abrir") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Cancelar") } })
    }
}


@Composable
private fun TvResultCard(item: StudioItem, artwork: String, portrait: Boolean, version: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "Foco do resultado")
    val shape = RoundedCornerShape(12.dp)
    val title = item.name.replace(Regex("(?i)\\.(mkv|mp4|avi|mov|webm|m4v|ts)$"), "").ifBlank { item.name }
    Column(Modifier.fillMaxWidth().zIndex(if (focused) 1f else 0f)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.shape = shape
            shadowElevation = if (focused) 10.dp.toPx() else 0f
        }.clip(shape).border(BorderStroke(if (focused) 2.dp else 1.dp,
            if (focused) Color(0xFFF5FEFF) else Color(0x263D5268)), shape)
        .background(Color(0xFF19212D))
        .clickable(interactionSource = interaction, indication = null, enabled = item.folder || item.playable,
            role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (portrait) 2f / 3f else 16f / 9f)
            .background(Brush.linearGradient(listOf(Color(0xFF283C4B), Color(0xFF121A25)))),
            contentAlignment = Alignment.Center) {
            if (artwork.isNotEmpty()) TvPoster(artwork, Modifier.matchParentSize(), showPlaceholder = false,
                fit = !portrait && !artwork.contains("/background/"))
            else Text(if (item.folder) "▰" else "▷", color = Color(0xFFA2BBC9),
                style = MaterialTheme.typography.headlineSmall)
        }
        Column(Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
            Text(title, color = Color.White, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            val meta = if (version) sourceSize(item) else item.year.takeIf { it.isNotBlank() }
            meta?.let { Text(it, color = Color(0xFFACB8C8), maxLines = 1, style = MaterialTheme.typography.labelSmall) }
        }
    }
}
