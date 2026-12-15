@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.Html
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.twicestans.anigui.android.data.*
import okhttp3.Request
import moe.twicestans.lumetela.preview.Clip
import moe.twicestans.lumetela.preview.openClip
import moe.twicestans.lumetela.preview.youtubeVideoId

private val posters = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

@Composable
private fun AnimePoster(anime: DiscoveryAnime, modifier: Modifier = Modifier) = CoverArt(anime.cover, modifier)

@Composable
internal fun CoverArt(url: String?, modifier: Modifier = Modifier, highResolution: Boolean = false,
    fallbackUrl: String? = null, scale: ContentScale = ContentScale.Crop) {
    val image by produceState<Bitmap?>(null, url, highResolution, fallbackUrl) {
        value = null
        for (candidate in listOfNotNull(url, fallbackUrl).distinct()) {
            value = loadCover(candidate, highResolution)
            if (value != null) break
        }
    }
    Box(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = scale)
        else if (!highResolution) Text("ANI", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Black)
    }
}

private suspend fun loadCover(url: String, highResolution: Boolean): Bitmap? {
    if (!(isDiscoveryCharacter(url) || isDiscoveryCover(url) || isCinemetaPoster(url) || isCinemetaBackground(url) || isDiscoveryBanner(url))) return null
    val key = "$highResolution:$url"
    posters.get(key)?.let { return it }
    return try {
        val bytes = publicAnimeClient.readPublic(Request.Builder().url(url).build(), 4 * 1024 * 1024)
        val decoded = withContext(Dispatchers.Default) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width !in 1..8000 || height !in 1..8000) null else {
                val limit = if (highResolution) 1600 else 450
                var sample = 1
                while (maxOf(width, height) / sample > limit) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
        decoded?.also { posters.put(key, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) { null }
}

internal data class AnimeFiles(
    val folders: List<String> = emptyList(),
    val files: List<AniFile> = emptyList(),
    val busy: Boolean = false,
    val error: Boolean = false
)

@Composable
internal fun DiscoveryShelf(
    entries: List<DiscoveryAnime>, busy: Boolean, onSearch: () -> Unit, onOpen: (DiscoveryAnime) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("GUIA DA TEMPORADA", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
        Text("Em alta no AniList", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        Text("Abra uma ficha para conferir a história, o trailer e as versões no seu Acervo.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onClick = onSearch) {
            Icon(Icons.Filled.Search, contentDescription = null, Modifier.size(19.dp))
            Spacer(Modifier.width(7.dp))
            Text("Buscar anime e arquivos")
        }
        if (busy && entries.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (entries.isEmpty() && !busy) {
            Text("As recomendações online estão indisponíveis. A seleção local continua abaixo.",
                style = MaterialTheme.typography.bodySmall)
        }
        if (entries.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(entries, key = { it.id }) { anime ->
                val interaction = remember { MutableInteractionSource() }
                Card(onClick = { onOpen(anime) }, modifier = Modifier.width(132.dp).lumePress(interaction), interactionSource = interaction,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    AnimePoster(anime, Modifier.fillMaxWidth().height(174.dp))
                    Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(anime.titleForPortuguese(), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(anime.score?.let { "★ $it%" } ?: formatLabel(anime.format).orEmpty(),
                            color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscoverySearchScreen(
    query: String, onQuery: (String) -> Unit, entries: List<DiscoveryAnime>, hits: List<SearchHit>,
    busy: Boolean, issues: List<String>, connected: Boolean, fromLibrary: Boolean,
    onOpen: (DiscoveryAnime) -> Unit, onHit: (SearchHit) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(if (fromLibrary) "Buscar no Acervo" else "Encontre um anime",
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text("Use títulos em português, inglês ou japonês. Os termos de título são consultados no AniList e no Acervo conectado.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Nome do anime ou arquivo") }, leadingIcon = { Icon(Icons.Filled.Search, null) })
            }
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        items(issues) { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (query.trim().length < 2) item {
            Text("Experimente “A Viagem de Chihiro” ou “Sen to Chihiro”.", style = MaterialTheme.typography.bodyMedium)
        } else if (!busy && entries.isEmpty() && hits.isEmpty() && issues.isEmpty()) item {
            Text("Nenhum resultado. Tente outro nome ou um título mais curto.", style = MaterialTheme.typography.bodyMedium)
        }
        if (entries.isNotEmpty()) item { Text("Fichas de anime", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        items(entries, key = { "anime:${it.id}" }) { anime ->
            val interaction = remember { MutableInteractionSource() }
            Card(onClick = { onOpen(anime) }, modifier = Modifier.fillMaxWidth().lumePress(interaction), interactionSource = interaction) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnimePoster(anime, Modifier.size(62.dp, 84.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(anime.titleFor(query), fontWeight = FontWeight.Bold)
                        if (anime.titleFor(query) != anime.romaji)
                            Text(anime.romaji, style = MaterialTheme.typography.bodySmall)
                        Text(listOfNotNull(formatLabel(anime.format), anime.year?.toString()).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                    }
                    Text("›", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        if (hits.isNotEmpty()) item { Text("Resultados do Acervo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        items(hits, key = { "file:${it.path}" }) { hit ->
            val interaction = remember { MutableInteractionSource() }
            Card(onClick = { onHit(hit) }, modifier = Modifier.fillMaxWidth().lumePress(interaction), interactionSource = interaction) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(hit.name, fontWeight = FontWeight.SemiBold)
                    Text(hit.path.replace("/", " › "), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (!connected && entries.isNotEmpty()) item {
            Text("Conecte o Acervo para ver os arquivos disponíveis.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun AnimeOverview(
    anime: DiscoveryAnime, title: String = anime.titleForPortuguese(), short: Boolean = false,
    onLink: (String) -> Unit, onDetails: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var expanded by remember(anime.id, short) { mutableStateOf(!short) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AnimePoster(anime, Modifier.size(91.dp, 132.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("FICHA DO ANIME", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (title != anime.romaji) Text(anime.romaji, style = MaterialTheme.typography.bodySmall)
                    anime.score?.let { score ->
                        Text("★ " + String.format(java.util.Locale.forLanguageTag("pt-BR"), "%.1f / 10", score / 10.0) + " · AniList",
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(listOfNotNull(formatLabel(anime.format), anime.year?.toString(), anime.duration?.let { "$it min" },
                        anime.episodes?.takeIf { it > 1 }?.let { "$it episódios" }).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium)
                    if (anime.studios.isNotEmpty()) Text(anime.studios.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (anime.genres.isNotEmpty()) Text(anime.genres.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            val synopsis = remember(anime.description) {
                anime.description?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                    ?.takeIf(String::isNotBlank)
            }
            if (synopsis != null) {
                Text("Sinopse · AniList", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(synopsis, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (short) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Recolher sinopse" else "Ler sinopse completa") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                anime.trailer?.let(::youtubeVideoId)?.let { id ->
                    FilledTonalButton(onClick = { openClip(context, Clip.Trailer("Trailer", id)) }) { Text("▶  Trailer") }
                }
                anime.malUrl?.let { url -> TextButton(onClick = { onLink(url) }) { Text("MyAnimeList") } }
                onDetails?.let { TextButton(onClick = it) { Text("Ver ficha") } }
            }
        }
    }
}

@Composable
internal fun AnimeThemeVideos(anime: DiscoveryAnime) {
    val context = LocalContext.current
    var clips by remember(anime.id) { mutableStateOf<List<AnimeThemeClip>?>(null) }
    LaunchedEffect(anime.id) {
        clips = try { AnimeThemesApi().clips(anime) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
    }
    if (clips.isNullOrEmpty()) return
    Card {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Aberturas e encerramentos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("AnimeThemes", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                clips.orEmpty().forEach { clip ->
                    FilledTonalButton(onClick = { openClip(context, Clip.Direct(clip.label, clip.url, clip.audioUrl)) }) { Text("▶ ${clip.label}") }
                }
            }
        }
    }
}

@Composable
internal fun AnimeEditorialSections(anime: DiscoveryAnime, discovery: AnimeDiscovery, onRecommendation: (DiscoveryAnime) -> Unit) {
    var editorial by remember(anime.id) { mutableStateOf<AnimeEditorial?>(null) }
    var failed by remember(anime.id) { mutableStateOf(false) }
    var attempts by remember(anime.id) { mutableIntStateOf(0) }
    var castOpen by remember(anime.id) { mutableStateOf(false) }
    LaunchedEffect(anime.id, attempts) {
        failed = false
        try { editorial = discovery.editorial(anime.id) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    var selectedCast by remember(anime.id) { mutableStateOf<AnimeCast?>(null) }
    selectedCast?.let { cast ->
        AlertDialog(onDismissRequest = { selectedCast = null }, title = { Text(cast.name) }, text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CoverArt(cast.image, Modifier.size(104.dp, 128.dp))
                cast.voice?.let { voice ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        cast.voiceImage?.let { CoverArt(it, Modifier.size(54.dp, 66.dp)) }
                        Column {
                            Text("Voz original · japonês", style = MaterialTheme.typography.labelMedium)
                            Text(voice, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(cast.description?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                    ?.takeIf { it.isNotBlank() } ?: "O AniList não informou uma descrição.")
            }
        }, confirmButton = { TextButton(onClick = { selectedCast = null }) { Text("Fechar") } })
    }
    val sections = editorial
    if (sections == null && !failed) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (failed) TextButton(onClick = { attempts++ }) { Text("Tentar carregar elenco e recomendações") }
            if (!sections?.recommendations.isNullOrEmpty()) {
                Text("Recomendações", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Toque em um título para abrir no Acervo.", style = MaterialTheme.typography.bodySmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(sections!!.recommendations, key = { it.id }) { item ->
                        Card(onClick = { onRecommendation(item) }, modifier = Modifier.width(112.dp)) {
                            AnimePoster(item, Modifier.fillMaxWidth().aspectRatio(0.72f))
                            Text(item.titleForPortuguese(), Modifier.padding(8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            if (!sections?.cast.isNullOrEmpty()) {
                TextButton(onClick = { castOpen = !castOpen }) { Text(if (castOpen) "Recolher elenco" else "Personagens e vozes") }
                if (castOpen) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(sections!!.cast) { cast ->
                        Card(onClick = { selectedCast = cast }, modifier = Modifier.width(100.dp)) {
                            CoverArt(cast.image, Modifier.fillMaxWidth().aspectRatio(0.85f))
                            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(cast.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                                cast.voice?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AnimeDetailDialog(
    anime: DiscoveryAnime, title: String, media: AnimeFiles, connected: Boolean,
    onClose: () -> Unit, onLink: (String) -> Unit, onFolder: (String) -> Unit, onFile: (String, AniFile) -> Unit,
    saved: WatchTitle?, onSave: () -> Unit, onManage: (WatchTitle) -> Unit
) {
    AlertDialog(onDismissRequest = onClose, title = { Text("Anime e arquivos") },
        text = {
            LazyColumn(Modifier.heightIn(max = 540.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { AnimeOverview(anime, title, onLink = onLink) }
                item { AnimeThemeVideos(anime) }
                item {
                    if (saved == null) Button(onClick = onSave) { Text("+  Quero assistir") }
                    else FilledTonalButton(onClick = { onManage(saved) }) { Text("${saved.status.label} · Editar progresso") }
                }
                item { Text("No seu Acervo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                when {
                    !connected -> item { Text("Conecte o Acervo para consultar os arquivos.") }
                    media.busy -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    media.error -> item { Text("Não foi possível consultar o Acervo. Abra a ficha novamente para tentar.") }
                    media.folders.isEmpty() -> item { Text("Nenhuma pasta correspondente foi encontrada.") }
                    else -> {
                        items(media.folders, key = { it }) { path ->
                            OutlinedButton(onClick = { onFolder(path) }) {
                                Text("Abrir pasta · ${path.substringAfterLast('/')}")
                            }
                        }
                        items(media.files, key = { it.name }) { file ->
                            OutlinedButton(onClick = { onFile(media.folders.first(), file) }, Modifier.fillMaxWidth()) {
                                Text(if (file.isDirectory) "› ${file.name}" else "▶ ${file.name}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fechar") } }
    )
}

private fun formatLabel(format: String?) = when (format) {
    "MOVIE" -> "Filme"
    "TV", "TV_SHORT" -> "Série"
    "SPECIAL" -> "Especial"
    "OVA", "ONA" -> format
    else -> null
}
