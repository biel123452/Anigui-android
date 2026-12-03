@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.twicestans.anigui.android.data.*

@Composable
internal fun WatchDashboard(
    titles: List<WatchTitle>, onList: (WatchStatus?) -> Unit, onDiscover: () -> Unit,
    onResume: (WatchTitle) -> Unit, onManage: (WatchTitle) -> Unit
) {
    val recent = titles.filter { it.status == WatchStatus.Watching || it.status == WatchStatus.Paused }
        .sortedWith(compareByDescending<WatchTitle> { it.bookmark != null }.thenByDescending { it.updated }).take(3)
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("SEU DIÁRIO", color = MaterialTheme.colorScheme.tertiary,
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        Text(if (recent.isEmpty()) "Minha Lista" else "Continue assistindo",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        if (titles.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Monte a sua fila", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Toque em Quero assistir na ficha de um anime. Depois, marque os episódios e retome seus vídeos por aqui.")
                    FilledTonalButton(onClick = onDiscover) { Text("Encontrar um anime") }
                }
            }
        } else {
            recent.forEach { entry -> WatchTitleCard(entry, onResume, onManage) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onList(null) }) { Text("Abrir Minha Lista") }
                val planned = titles.count { it.status == WatchStatus.Planned }
                if (planned > 0) TextButton(onClick = { onList(WatchStatus.Planned) }) { Text("Quero ver · $planned") }
            }
        }
    }
}

@Composable
internal fun WatchlistScreen(
    titles: List<WatchTitle>, initial: WatchStatus?, onSearch: () -> Unit,
    onAdd: (String, Int?) -> Unit, onResume: (WatchTitle) -> Unit, onManage: (WatchTitle) -> Unit
) {
    var status by rememberSaveable { mutableStateOf(initial) }
    var filter by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    val matching = titles.filter { (status == null || it.status == status) &&
        animeTitleKey(it.title).contains(animeTitleKey(filter)) }.sortedByDescending { it.updated }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SEU DIÁRIO DE ANIMES", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelSmall)
                Text("Minha Lista", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text("${titles.size} salvos · ${titles.sumOf { it.watched.size }} episódios marcados",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = onSearch) { Text("Buscar anime") }
                    OutlinedButton(onClick = { adding = true }) { Text("Adicionar manualmente") }
                }
                ChoiceRow(listOf(null to "Todos") + WatchStatus.entries.map { it to watchLabel(it) }, status) { status = it }
                if (titles.isNotEmpty()) OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(),
                    label = { Text("Filtrar minha lista") }, singleLine = true)
            }
        }
        if (matching.isEmpty()) item {
            Text(if (titles.isEmpty()) "Salve um anime para começar." else "Nenhum título neste filtro.")
        }
        items(matching, key = { it.id }) { WatchTitleCard(it, onResume, onManage) }
    }
    if (adding) AddWatchDialog(onDismiss = { adding = false }, onAdd = { label, total ->
        onAdd(label, total)
        filter = ""
        status = null
        adding = false
    })
}

@Composable
private fun WatchTitleCard(entry: WatchTitle, onResume: (WatchTitle) -> Unit, onManage: (WatchTitle) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                CoverArt(entry.cover, Modifier.size(49.dp, 66.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(watchLabel(entry.status), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium)
                    Text(entry.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(progressLabel(entry), style = MaterialTheme.typography.bodySmall)
                }
            }
            entry.total?.let { total ->
                LinearProgressIndicator(progress = { (entry.watched.size.toFloat() / total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth())
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(onClick = { onResume(entry) }) {
                    Text(if (entry.bookmark != null) "Retomar" else "Encontrar vídeo")
                }
                TextButton(onClick = { onManage(entry) }) { Text("Episódios e status") }
            }
        }
    }
}

@Composable
internal fun WatchEditor(
    entry: WatchTitle, onClose: () -> Unit, onStatus: (WatchStatus) -> Unit,
    onWatch: (Int, Boolean) -> Unit, onThrough: (Int) -> Unit, onRemove: () -> Unit
) {
    val span = 20
    var start by rememberSaveable(entry.id) { mutableIntStateOf(((entry.next ?: 1) - 1) / span * span + 1) }
    var until by rememberSaveable(entry.id) { mutableStateOf("") }
    var remove by rememberSaveable(entry.id) { mutableStateOf(false) }
    val through = until.toIntOrNull()?.takeIf { it in 1..entry.limit }
    val visibleEnd = entry.total ?: maxOf(20, entry.watched.maxOrNull()?.plus(1) ?: 1, start + span - 1).coerceAtMost(entry.limit)
    if (remove) {
        AlertDialog(onDismissRequest = { remove = false }, title = { Text("Remover da Minha Lista?") },
            text = { Text("Isso apaga os episódios marcados e a posição salva deste título.") },
            dismissButton = { TextButton(onClick = { remove = false }) { Text("Cancelar") } },
            confirmButton = { TextButton(onClick = onRemove) { Text("Remover") } })
    } else AlertDialog(onDismissRequest = onClose, title = { Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            LazyColumn(Modifier.heightIn(max = 540.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(progressLabel(entry), fontWeight = FontWeight.SemiBold)
                    OptionMenu("Status: ${watchLabel(entry.status)}", WatchStatus.entries.map { it to watchLabel(it) }, onStatus)
                }
                item {
                    OutlinedTextField(until, { until = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(),
                        label = { Text("Marcar até o episódio") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    TextButton(enabled = through != null, onClick = {
                        through?.let(onThrough)
                        until = ""
                    }) { Text("Marcar em sequência") }
                }
                item {
                    Text("Episódios · $start–${minOf(start + span - 1, visibleEnd)}",
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    FlowRow {
                        TextButton(enabled = start > 1, onClick = { start -= span }) { Text("Anteriores") }
                        TextButton(enabled = start + span <= entry.limit, onClick = { start += span }) { Text("Próximos") }
                    }
                }
                items((start..minOf(start + span - 1, visibleEnd)).toList(), key = { it }) { number ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Episódio $number", Modifier.weight(1f))
                        Checkbox(number in entry.watched, onCheckedChange = { onWatch(number, it) },
                            modifier = Modifier.semantics { contentDescription = "Episódio $number assistido" })
                    }
                }
                item { TextButton(onClick = { remove = true }) { Text("Remover da lista") } }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fechar") } })
}

@Composable
private fun AddWatchDialog(onDismiss: () -> Unit, onAdd: (String, Int?) -> Unit) {
    var label by rememberSaveable { mutableStateOf("") }
    var totalText by rememberSaveable { mutableStateOf("") }
    val total = totalText.toIntOrNull()?.takeIf { it in 1..MaxTrackedEpisode }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Adicionar à Minha Lista") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(label, { label = it.take(180) }, label = { Text("Nome do anime") }, singleLine = true)
                OutlinedTextField(totalText, { totalText = it.filter(Char::isDigit).take(4) },
                    label = { Text("Total de episódios (opcional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        confirmButton = { Button(enabled = label.isNotBlank() && (totalText.isBlank() || total != null),
            onClick = { onAdd(label, total) }) { Text("Salvar") } })
}

internal fun watchLabel(status: WatchStatus): String =
    if (status == WatchStatus.Planned) "Quero assistir" else status.label

private fun progressLabel(entry: WatchTitle): String {
    val count = if (entry.total != null) "${entry.watched.size}/${entry.total} vistos" else "${entry.watched.size} vistos"
    val point = entry.bookmark
    val next = entry.next
    return when {
        point != null -> "$count · ${if (point.episode.number > 0) "Ep. ${point.episode.number}" else "Vídeo"} em ${watchTime(point.positionMs)}"
        next != null && entry.status != WatchStatus.Completed -> "$count · Próximo: ep. $next"
        else -> count
    }
}

private fun watchTime(positionMs: Long): String {
    val seconds = positionMs / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
