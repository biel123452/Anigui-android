@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import moe.twicestans.lumetela.preview.Clip
import moe.twicestans.lumetela.preview.openClip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.twicestans.anigui.android.data.*

@Composable
internal fun StremioDebridScreen(onPlay: (String, String) -> Unit) {
    val context = LocalContext.current
    val api = remember { StremioDebridApi() }
    val store = remember(context) { DebridTokenStore(context) }
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf<TorrentioConfig?>(null) }
    var configLoaded by remember { mutableStateOf(false) }
    var configOpen by remember { mutableStateOf(false) }
    var configBusy by remember { mutableStateOf(false) }
    var configError by remember { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf(StremioKind.Movie) }
    var shelf by rememberSaveable { mutableStateOf(StremioShelf.Popular) }
    var text by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<StremioTitle?>(null) }
    var episode by remember { mutableStateOf<StremioEpisode?>(null) }
    var season by remember(selected?.id) { mutableIntStateOf(-1) }
    val catalogPosition = rememberLazyListState()
    var movieSources by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var page by remember(kind, shelf, search, retry) { mutableIntStateOf(0) }
    var titles by remember(kind, shelf, search, retry) { mutableStateOf(emptyList<StremioTitle>()) }
    var offset by remember(kind, shelf, search, retry) { mutableIntStateOf(0) }
    var more by remember(kind, shelf, search, retry) { mutableStateOf(false) }
    var loading by remember(kind, shelf, search, retry, page) { mutableStateOf(true) }
    var catalogError by remember(kind, shelf, search, retry, page) { mutableStateOf<String?>(null) }
    val showingSources = movieSources || episode != null

    LaunchedEffect(store) {
        config = withContext(Dispatchers.IO) { store.readTorrentio()?.let(TorrentioConfig::parse) }
        configLoaded = true
    }
    LaunchedEffect(kind, shelf, search, retry, page) {
        try {
            val result = api.catalog(kind, shelf, search, offset)
            val combined = (titles + result).distinctBy { it.id }
            more = result.isNotEmpty() && combined.size > titles.size
            titles = combined
            offset += result.size
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { catalogError = e.message }
        finally { loading = false }
    }
    fun back() {
        if (showingSources) {
            episode = null
            movieSources = false
        } else selected = null
    }
    BackHandler(selected != null) { back() }

    val item = selected
    when {
        item == null -> LazyColumn(Modifier.fillMaxSize(), state = catalogPosition, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Descubra o que assistir", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black)
                    TextButton(enabled = configLoaded, onClick = { configError = null; configOpen = true }) {
                        Text(if (config == null) "Configurar" else "Torrentio")
                    }
                }
                Text(if (config == null) "Cinemeta · Fontes via Real-Debrid" else "Cinemeta · Torrentio conectado",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
            item {
                OutlinedTextField(text, { text = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Buscar filmes e séries") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search = text.trim() }),
                    trailingIcon = { TextButton(onClick = { search = text.trim() }) { Text("Buscar") } },
                    shape = RoundedCornerShape(14.dp))
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    item { FilterChip(kind == StremioKind.Movie, { kind = StremioKind.Movie }, label = { Text("Filmes") }) }
                    item { FilterChip(kind == StremioKind.Series, { kind = StremioKind.Series }, label = { Text("Séries") }) }
                    if (search.isNotEmpty()) item { TextButton(onClick = { text = ""; search = "" }) { Text("Limpar busca") } }
                    else items(StremioShelf.entries) { row ->
                        FilterChip(shelf == row, { shelf = row }, label = { Text(row.label) })
                    }
                }
                Text(if (search.isEmpty()) shelf.label else "Resultados para “$search”",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            items(titles.chunked(3), key = { it.first().id }) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { title ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(
                            role = androidx.compose.ui.semantics.Role.Button, onClick = { selected = title })) {
                            CoverArt(title.poster, Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp)))
                            Text(title.name, Modifier.padding(top = 4.dp), fontSize = 13.sp, lineHeight = 16.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (title.year.isNotBlank()) Text(title.year, fontSize = 12.sp, lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            catalogError?.let { error ->
                item {
                    Text(error)
                    TextButton(onClick = { if (titles.isEmpty()) retry++ else page++ }) { Text("Tentar novamente") }
                }
            }
            if (!loading && catalogError == null) item {
                if (titles.isEmpty()) Text("Nenhum título encontrado.")
                else if (more) OutlinedButton(onClick = { page++ }) { Text("Carregar mais") }
            }
        }
        showingSources -> {
            val current = episode
            val name = current?.let { "${item.name} · T${it.season} E${it.number}" } ?: item.name
            StremioSourceScreen(api, config, item.kind, current?.id ?: item.id, name,
                onConfigure = { configError = null; configOpen = true }, onBack = ::back, onPlay = onPlay)
        }
        else -> StremioTitleScreen(api, item, season, { season = it }, onBack = ::back,
            onMovie = { movieSources = true }, onEpisode = { episode = it })
    }

    if (configOpen) {
        var manifest by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { if (!configBusy) configOpen = false }, title = { Text("Torrentio + Real-Debrid") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Na configuração do Torrentio, selecione Real-Debrid, informe a chave e copie o link de instalação.")
                    Text("Esse link contém a chave. O LumeTela guarda o link criptografado e o usa para consultar o Torrentio.")
                    TextButton(enabled = !configBusy, onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TorrentioSettings))) }
                            .onFailure { configError = "Não foi possível abrir o navegador." }
                    }) { Text("Abrir configuração do Torrentio") }
                    OutlinedTextField(manifest, { manifest = it.take(4096) }, label = { Text("Link de instalação") },
                        singleLine = true, enabled = !configBusy, visualTransformation = PasswordVisualTransformation())
                    configError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (configBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (config != null) TextButton(enabled = !configBusy, onClick = {
                        configBusy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { store.clearTorrentio() }
                                config = null
                                configOpen = false
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { configError = e.message }
                            finally { configBusy = false }
                        }
                    }) { Text("Remover Torrentio") }
                }
            },
            confirmButton = {
                TextButton(enabled = !configBusy && manifest.isNotBlank(), onClick = {
                    val parsed = TorrentioConfig.parse(manifest)
                    if (parsed == null) {
                        configError = "Cole o link do Torrentio configurado com Real-Debrid, terminado em manifest.json."
                    } else {
                        configBusy = true
                        configError = null
                        scope.launch {
                            try {
                                api.checkConfig(parsed)
                                withContext(Dispatchers.IO) { store.saveTorrentio(parsed.manifest.toString()) }
                                config = parsed
                                manifest = ""
                                configOpen = false
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { configError = e.message }
                            finally { configBusy = false }
                        }
                    }
                }) { Text("Conectar") }
            }, dismissButton = { TextButton(enabled = !configBusy, onClick = { configOpen = false }) { Text("Cancelar") } })
    }
}

@Composable
private fun StremioTitleScreen(
    api: StremioDebridApi, item: StremioTitle, season: Int, onSeason: (Int) -> Unit,
    onBack: () -> Unit,
    onMovie: () -> Unit, onEpisode: (StremioEpisode) -> Unit
) {
    val clipContext = LocalContext.current
    var details by remember(item) { mutableStateOf<StremioDetails?>(null) }
    var error by remember(item) { mutableStateOf<String?>(null) }
    var retry by remember(item) { mutableIntStateOf(0) }
    LaunchedEffect(item, retry) {
        error = null
        try {
            val data = api.details(item)
            details = data
            if (season == -1) onSeason(data.episodes.firstOrNull { it.season > 0 }?.season
                ?: data.episodes.firstOrNull()?.season ?: 0)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message }
    }
    val info = details?.title ?: item
    var showArt by remember(item.id) { mutableStateOf(false) }
    val portrait = info.poster
    if (showArt && portrait != null) Dialog(onDismissRequest = { showArt = false },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            CoverArt(portrait.replace("/poster/small/", "/poster/large/"), Modifier.matchParentSize(),
                highResolution = true, fallbackUrl = portrait, scale = ContentScale.Fit)
            FilledTonalButton(onClick = { showArt = false }, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                Text("Fechar arte")
            }
        }
    }
    val episodes = details?.episodes.orEmpty()
    val seasons = remember(episodes) { episodes.map { it.season }.distinct() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TextButton(onClick = onBack) { Text("‹ Descobrir") }
            val art = info.background ?: info.poster
            Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
                Box(Modifier.fillMaxWidth()) {
                    if (art != null) {
                        CoverArt(art, Modifier.matchParentSize(), highResolution = true, fallbackUrl = info.poster)
                        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.26f),
                            0.34f to Color.Black.copy(alpha = 0.68f),
                            1f to Color.Black.copy(alpha = 0.83f)
                        )))
                    }
                    val textColor = if (art != null) Color.White else MaterialTheme.colorScheme.onSurface
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (info.poster != null) CoverArt(info.poster, Modifier.size(84.dp, 116.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(if (info.kind == StremioKind.Movie) "FILME · CINEMETA" else "SÉRIE · CINEMETA",
                                style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.88f))
                            Text(info.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = textColor)
                            val metadata = listOf(info.year, info.runtime, info.rating.takeIf { it.isNotBlank() }
                                ?.let { "★ $it IMDb" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
                            if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.labelMedium, color = textColor)
                            if (info.genres.isNotEmpty()) Text(info.genres.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = textColor.copy(alpha = 0.9f))
                        }
                    }
                }
            }
        }
        val trailers = details?.trailers.orEmpty()
        if (portrait != null || trailers.isNotEmpty() || item.kind == StremioKind.Movie) item(key = "actions") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                trailers.forEachIndexed { index, id ->
                    val label = if (trailers.size == 1) "Trailer" else "Trailer ${index + 1}"
                    FilledTonalButton(onClick = { openClip(clipContext, Clip.Trailer(label, id)) }) { Text("▶ $label") }
                }
                if (portrait != null) OutlinedButton(onClick = { showArt = true }) { Text("Ver arte") }
                if (item.kind == StremioKind.Movie) Button(onClick = onMovie) { Text("Ver fontes no Real-Debrid") }
            }
        }
        if (info.description.isNotBlank() || details != null) item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sinopse", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(info.description.ifBlank { "O catálogo não informou uma sinopse para este título." })
                }
            }
        }
        if (details == null && error == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let { value ->
            item { Text(value); TextButton(onClick = { retry++ }) { Text("Tentar novamente") } }
        }
        if (item.kind == StremioKind.Series && details != null) {
            item {
                Text("Episódios", style = MaterialTheme.typography.titleLarge)
                if (seasons.isEmpty()) Text("O Cinemeta não listou episódios deste título.")
                else LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons) { n ->
                        FilterChip(n == season, { onSeason(n) }, label = { Text(if (n == 0) "Especiais" else "Temporada $n") })
                    }
                }
            }
            items(episodes.filter { it.season == season }, key = { it.id }) { video ->
                OutlinedCard(onClick = { onEpisode(video) }, modifier = Modifier.fillMaxWidth()) {
                    Text(listOf("Episódio ${video.number}", video.name).filter(String::isNotBlank).joinToString(" · "),
                        Modifier.padding(14.dp))
                }
            }
        }
    }
}

@Composable
private fun StremioSourceScreen(
    api: StremioDebridApi, config: TorrentioConfig?, kind: StremioKind, id: String, name: String,
    onConfigure: () -> Unit, onBack: () -> Unit, onPlay: (String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var retry by remember(config, id) { mutableIntStateOf(0) }
    var sources by remember(config, id, retry) { mutableStateOf<List<TorrentioSource>?>(null) }
    var listError by remember(config, id, retry) { mutableStateOf<String?>(null) }
    var opening by remember(config, id) { mutableStateOf(false) }
    var openError by remember(config, id) { mutableStateOf<String?>(null) }
    LaunchedEffect(config, id, retry) {
        if (config != null) {
            try { sources = api.sources(config, kind, id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { listError = e.message }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(onClick = onBack) { Text("‹ Voltar ao título") }
            Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Fontes prontas no Real-Debrid · Torrentio", style = MaterialTheme.typography.labelLarge)
        }
        if (config == null) item { Button(onClick = onConfigure) { Text("Configurar Torrentio") } }
        else if (sources == null && listError == null || opening) item {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (opening) "Abrindo o vídeo no Real-Debrid…" else "Buscando fontes em cache…")
        }
        listError?.let { error ->
            item {
                Text(error)
                TextButton(onClick = { retry++ }) { Text("Tentar novamente") }
                TextButton(onClick = onConfigure) { Text("Configurar Torrentio") }
            }
        }
        openError?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }
        if (sources?.isEmpty() == true) item {
            Text("Nenhuma fonte em cache para este vídeo. Confira os filtros do Torrentio ou escolha outro título.")
            TextButton(onClick = onConfigure) { Text("Configurar Torrentio") }
        }
        if (config != null) items(sources.orEmpty()) { source ->
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(source.label, fontWeight = FontWeight.Bold)
                    Text(source.detail, style = MaterialTheme.typography.bodySmall, maxLines = 5)
                    FilledTonalButton(enabled = !opening, onClick = {
                        if (opening) return@FilledTonalButton
                        opening = true
                        openError = null
                        scope.launch {
                            try { onPlay(name, api.resolve(config, source)) }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { openError = e.message }
                            finally { opening = false }
                        }
                    }) { Text("Escolher onde assistir") }
                }
            }
        }
    }
}
