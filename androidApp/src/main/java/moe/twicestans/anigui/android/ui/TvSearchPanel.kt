@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package moe.twicestans.anigui.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.twicestans.anigui.android.tv.*

private data class TvSearchItem(val id: String, val name: String, val detail: String, val folder: Boolean, val playable: Boolean)

@Composable
internal fun TvSearchPanel(onSource: suspend (TvSourceSelection) -> Unit) {
    val context = LocalContext.current
    val library = remember(context) { createTvSources(context) }
    val scope = rememberCoroutineScope()
    var source by rememberSaveable { mutableStateOf("acervo") }
    var query by rememberSaveable { mutableStateOf("") }
    var entries by remember { mutableStateOf(emptyList<TvSearchItem>()) }
    var title by remember { mutableStateOf("") }
    var stack by remember { mutableStateOf(emptyList<Pair<String, List<TvSearchItem>>>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<TvSearchItem?>(null) }
    fun runSearch(folderId: String? = null) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                val result = if (folderId == null) library.search(source, query) else library.browse(source, folderId)
                val array = result.getJSONArray("items")
                val newEntries = (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let {
                    TvSearchItem(it.optString("id"), it.optString("name"), it.optString("detail"), it.optBoolean("folder"), it.optBoolean("playable"))
                } }
                if (folderId != null) stack = stack + (title to entries) else stack = emptyList()
                title = result.optString("title")
                entries = newEntries
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Não foi possível carregar esta fonte." }
            finally { busy = false }
        }
    }
    if (pending != null) AlertDialog(onDismissRequest = { if (!busy) pending = null },
        title = { Text("Abrir vídeo?") }, text = { Text("Ao trocar de vídeo, a sessão atual será interrompida.") },
        confirmButton = { TextButton(enabled = !busy, onClick = {
            val selected = pending ?: return@TextButton
            scope.launch {
                busy = true
                error = null
                try {
                    val choice = library.select(source, selected.id)
                    onSource(choice)
                    pending = null
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { pending = null; error = e.message ?: "Não foi possível abrir o vídeo." }
                finally { busy = false }
            }
        }) { Text("Abrir") } },
        dismissButton = { TextButton(enabled = !busy, onClick = { pending = null }) { Text("Cancelar") } })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        item {
            Text("Buscar vídeo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("acervo" to "Acervo", "downloads" to "Downloads", "stremio" to "Stremio").forEach { (id, label) ->
                    FilterChip(source == id, enabled = !busy, onClick = {
                        source = id; entries = emptyList(); stack = emptyList(); error = null; title = ""
                    }, label = { Text(label) })
                }
            }
            OutlinedTextField(query, { query = it.take(120) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Pesquisar em ${if (source == "acervo") "Acervo" else if (source == "downloads") "Downloads" else "Stremio"}") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                trailingIcon = { TextButton(enabled = !busy, onClick = { runSearch() }) { Text("Buscar") } })
            if (source == "stremio") Text("Filmes e séries do Cinemeta; fontes prontas do Torrentio configurado no celular.",
                style = MaterialTheme.typography.bodySmall)
            if (source == "downloads") Text("Somente downloads concluídos e acessíveis.", style = MaterialTheme.typography.bodySmall)
        }
        if (stack.isNotEmpty()) item {
            TextButton(enabled = !busy, onClick = {
                val previous = stack.last()
                title = previous.first; entries = previous.second; stack = stack.dropLast(1); error = null
            }) { Text("‹ Voltar") }
        }
        if (title.isNotBlank()) item { Text(title, style = MaterialTheme.typography.titleMedium) }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let { value -> item { Text(value, color = MaterialTheme.colorScheme.error) } }
        if (title.isNotEmpty() && entries.isEmpty() && !busy) item { Text("Nenhum item encontrado.") }
        items(entries, key = { it.id }) { item ->
            OutlinedCard(onClick = { if (item.folder) runSearch(item.id) else if (item.playable) pending = item },
                enabled = !busy && (item.folder || item.playable), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.name, fontWeight = FontWeight.SemiBold)
                    if (item.detail.isNotBlank()) Text(item.detail, style = MaterialTheme.typography.bodySmall)
                    Text(if (item.folder) "Abrir" else if (item.playable) "Selecionar" else "Arquivo não reproduzível",
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
