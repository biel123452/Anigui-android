@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.twicestans.anigui.android.data.*
import java.io.ByteArrayOutputStream

@Composable
internal fun PlaylistsScreen(
    library: LocalLibrary, baseUrl: String, notify: (String) -> Unit,
    onPlay: (List<Episode>, Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<Playlist?>(null) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val contents = context.contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(8192)
                        val bytes = ByteArrayOutputStream()
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            require(bytes.size() + count <= M3u.MaxBytes) { "O arquivo deve ter até 1 MB." }
                            bytes.write(buffer, 0, count)
                        }
                        bytes.toString(Charsets.UTF_8.name())
                    } ?: error("Não foi possível abrir o arquivo.")
                    val label = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    (label?.substringBeforeLast('.')?.take(80)?.takeIf { it.isNotBlank() } ?: "Playlist importada") to M3u.read(contents)
                }
            }.onSuccess { (title, episodes) ->
                library.createPlaylist(title, episodes)
                notify("${episodes.size} faixas HTTPS importadas.")
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) notify(it.message ?: "Falha ao importar.") }
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.apple.mpegurl")) { uri ->
        val playlist = library.playlists.find { it.id == exportId }
        exportId = null
        if (uri != null && playlist != null) scope.launch {
            val (text, count) = M3u.write(playlist, bridgeUrl(baseUrl))
            if (count == 0) {
                notify("Nenhuma faixa exportável.")
                return@launch
            }
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: error("Não foi possível gravar o arquivo.")
                }
            }.onSuccess {
                val skipped = playlist.episodes.size - count
                notify(if (skipped == 0) "$count faixas exportadas." else "$count faixas exportadas; $skipped sem link compartilhável.")
            }.onFailure { if (it !is kotlinx.coroutines.CancellationException) notify(it.message ?: "Falha ao exportar.") }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Playlists", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { editId = null; name = ""; editing = true }) { Text("Nova playlist") }
                OutlinedButton(onClick = { importFile.launch(arrayOf("*/*")) }) { Text("Importar M3U") }
            }
        }
        if (library.playlists.isEmpty()) item {
            Text("Crie uma fila com títulos do Catálogo, arquivos do Acervo ou URLs HTTPS de uma playlist M3U.")
        }
        library.playlists.forEach { pl ->
            item(key = "playlist:${pl.id}") {
                Card {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(pl.name, style = MaterialTheme.typography.titleLarge)
                        Text("${pl.episodes.size} na fila", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalButton(onClick = { onPlay(pl.episodes, 0) }, enabled = pl.episodes.isNotEmpty()) { Text("Tocar fila") }
                            TextButton(onClick = {
                                if (M3u.write(pl, bridgeUrl(baseUrl)).second == 0) notify("Adicione um link HTTPS ou configure a ponte para exportar.")
                                else {
                                    exportId = pl.id
                                    exportFile.launch(pl.name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_") + ".m3u8")
                                }
                            }) { Text("Exportar") }
                            TextButton(onClick = { editId = pl.id; name = pl.name; editing = true }) { Text("Renomear") }
                            TextButton(onClick = { toDelete = pl }) { Text("Excluir") }
                        }
                    }
                }
            }
            items(pl.episodes.size, key = { "episode:${pl.id}:$it" }) { i ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}. ${pl.episodes[i].title}", Modifier.weight(1f), maxLines = 2)
                    TextButton(onClick = { onPlay(pl.episodes, i) }) { Text("Tocar") }
                    TextButton(onClick = { library.removeEpisode(pl.id, i) }) { Text("Remover") }
                }
            }
        }
    }
    if (editing) NameDialog(if (editId == null) "Nova playlist" else "Renomear playlist", name, { name = it }, { editing = false }) { value ->
        val id = editId
        if (id == null) library.createPlaylist(value) else library.renamePlaylist(id, value)
        editing = false
    }
    toDelete?.let { pl ->
        AlertDialog(
            onDismissRequest = { toDelete = null }, title = { Text("Excluir ${pl.name}?") },
            text = { Text("Os vídeos e downloads serão mantidos.") },
            confirmButton = { TextButton(onClick = { library.deletePlaylist(pl.id); toDelete = null }) { Text("Excluir") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
internal fun AddToPlaylistDialog(library: LocalLibrary, episode: Episode, onDismiss: () -> Unit, onAdded: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    if (creating) {
        NameDialog("Nova playlist", name, { name = it }, onDismiss) {
            library.createPlaylist(it, listOf(episode))
            onAdded()
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss, title = { Text("Adicionar à playlist") },
            text = {
                Column {
                    Text(episode.title)
                    LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(library.playlists, key = { it.id }) { pl ->
                            TextButton(onClick = { library.addEpisode(pl.id, episode); onAdded() }) { Text(pl.name) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { creating = true }) { Text("Nova playlist") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun NameDialog(title: String, name: String, onName: (String) -> Unit, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(name, { onName(it.take(80)) }, label = { Text("Nome") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
internal fun PlayerHome(onUrl: (String) -> Unit, onDemo: () -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Player", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Abra um vídeo ou uma transmissão HLS por URL HTTPS, ou experimente a demonstração sem internet.")
        OutlinedTextField(
            url, { url = it; invalid = false }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("URL HTTPS") },
            isError = invalid, supportingText = { if (invalid) Text("Informe uma URL HTTPS válida, sem usuário ou senha.") }
        )
        Button(onClick = {
            val parsed = mediaUrl(url)
            if (parsed != null) onUrl(parsed.toString()) else invalid = true
        }) { Text("Carregar URL") }
        FilledTonalButton(onClick = onDemo) { Text("Demo offline") }
    }
}

@Composable
internal fun AboutScreen() {
    val heap = remember { Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / (1024 * 1024) } }
    val refresh = LocalContext.current.getSystemService(android.view.WindowManager::class.java)
    @Suppress("DEPRECATION") val hz = refresh.defaultDisplay.refreshRate.toInt()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Sobre o LumeTela", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Cliente Android independente para organizar e reproduzir seu acervo.")
        Text("Catálogo local · Minha Lista · Playlists · Downloads · Media3 · Discord")
        Text("Android ${Build.VERSION.RELEASE} · Tela de $hz Hz")
        Text("Memória usada pelo app ao abrir esta tela: $heap MB (heap Java).")
        Text("A demonstração é um vídeo de teste incluído no app. O LumeTela não distribui episódios.")
    }
}

@Composable
internal fun <T> ChoiceRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val haptic = LocalHapticFeedback.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected == value, onClick = {
                if (value != selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(value)
            }, label = { Text(label) })
        }
    }
}

@Composable
internal fun <T> OptionMenu(label: String, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) { Text(label) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = { expanded = false; onSelect(value) })
            }
        }
    }
}
