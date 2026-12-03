@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.Html
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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

private val posters = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

@Composable
private fun AnimePoster(anime: DiscoveryAnime, modifier: Modifier = Modifier) = CoverArt(anime.cover, modifier)

@Composable
internal fun CoverArt(url: String?, modifier: Modifier = Modifier) {
    val image by produceState<Bitmap?>(null, url) {
        value = url?.let(posters::get)
        if (value != null || url == null || !isDiscoveryCover(url)) return@produceState
        try {
            val bytes = publicAnimeClient.readPublic(Request.Builder().url(url).build(), 2 * 1024 * 1024)
            val decoded = withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val width = bounds.outWidth
                val height = bounds.outHeight
                if (width !in 1..8000 || height !in 1..8000) null else {
                    var sample = 1
                    while (maxOf(width, height) / sample > 720) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample })
                }
            }
            if (decoded != null) posters.put(url, decoded)
            value = decoded
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { /* The title remains usable without its poster. */ }
    }
    Box(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("ANI", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Black)
    }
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
                Card(onClick = { onOpen(anime) }, modifier = Modifier.width(132.dp),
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
            Card(onClick = { onOpen(anime) }, modifier = Modifier.fillMaxWidth()) {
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
            Card(onClick = { onHit(hit) }, modifier = Modifier.fillMaxWidth()) {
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
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AnimePoster(anime, Modifier.size(82.dp, 114.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("FICHA DO ANIME", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (title != anime.romaji) Text(anime.romaji, style = MaterialTheme.typography.bodySmall)
                    Text(listOfNotNull(formatLabel(anime.format), anime.year?.toString(), anime.score?.let { "★ $it%" })
                        .joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                }
            }
            val synopsis = remember(anime.description) {
                anime.description?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                    ?.takeIf(String::isNotBlank)
            }
            if (synopsis != null) {
                Text("Sinopse · AniList", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(synopsis, maxLines = if (short) 4 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                anime.trailer?.let { url -> FilledTonalButton(onClick = { onLink(url) }) { Text("▶  Trailer") } }
                anime.malUrl?.let { url -> TextButton(onClick = { onLink(url) }) { Text("MyAnimeList") } }
                onDetails?.let { TextButton(onClick = it) { Text("Ver ficha") } }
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
