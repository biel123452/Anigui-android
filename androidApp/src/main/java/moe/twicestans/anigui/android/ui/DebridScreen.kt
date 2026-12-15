@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.twicestans.anigui.android.data.*
import java.util.Locale

@Composable
internal fun DebridScreen(trending: List<DiscoveryAnime>, onPlay: (String, String) -> Unit) {
    var discover by rememberSaveable { mutableStateOf(true) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = if (discover) 0 else 1) {
            Tab(discover, onClick = { discover = true }, text = { Text("Descobrir") })
            Tab(!discover, onClick = { discover = false }, text = { Text("Minha nuvem") })
        }
        Box(Modifier.weight(1f)) {
            if (discover) StremioDebridScreen(onPlay)
            else DebridCloud(trending, onPlay)
        }
    }
}

@Composable
private fun DebridCloud(trending: List<DiscoveryAnime>, onPlay: (String, String) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val store = remember(context) { DebridTokenStore(context) }
        var api by remember { mutableStateOf<RealDebridApi?>(null) }
        var ready by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var account by remember { mutableStateOf<DebridAccount?>(null) }
        var torrents by remember { mutableStateOf<List<DebridTorrent>>(emptyList()) }
        var downloads by remember { mutableStateOf<List<DebridDownload>>(emptyList()) }
        var torrentPage by remember { mutableIntStateOf(1) }
        var downloadPage by remember { mutableIntStateOf(1) }
        var moreTorrents by remember { mutableStateOf(false) }
        var moreDownloads by remember { mutableStateOf(false) }
        var detail by remember { mutableStateOf<DebridDetail?>(null) }
        var query by rememberSaveable { mutableStateOf("") }
        var message by remember { mutableStateOf<String?>(null) }
        var linkDialog by remember { mutableStateOf(false) }
        var magnetDialog by remember { mutableStateOf(false) }
        var tokenDialog by remember { mutableStateOf(false) }
        var logoutDialog by remember { mutableStateOf(false) }
        var selected by remember(detail?.id) { mutableStateOf(setOf<Int>()) }

        suspend fun refresh(client: RealDebridApi) {
            val user = client.account()
            val freshTorrents = client.torrents(1)
            val freshDownloads = client.downloads(1)
            account = user
            torrents = freshTorrents.rows
            downloads = freshDownloads.rows
            torrentPage = 1
            downloadPage = 1
            moreTorrents = freshTorrents.hasMore
            moreDownloads = freshDownloads.hasMore
        }

        fun runWork(block: suspend () -> Unit) {
            if (busy) return
            scope.launch {
                busy = true
                message = null
                try { block() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { message = e.message ?: "Não foi possível concluir a ação. Tente novamente." }
                finally { busy = false }
            }
        }

        LaunchedEffect(store) {
            try {
                val token = withContext(Dispatchers.IO) { store.read() }
                if (!token.isNullOrBlank()) {
                    val client = RealDebridApi(token)
                    api = client
                    busy = true
                    refresh(client)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.message ?: "Não foi possível abrir o Real-Debrid." }
            finally { busy = false; ready = true }
        }

        BackHandler(enabled = detail != null) { detail = null }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (!ready) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else if (api == null) DebridConnect(onConnect = { tokenDialog = true })
            else if (detail != null) {
                DebridDetailScreen(requireNotNull(detail), selected, busy,
                    onBack = { detail = null },
                    onSelect = { id, value -> selected = if (value) selected + id else selected - id },
                    onStart = {
                        val current = requireNotNull(detail)
                        runWork {
                            requireNotNull(api).selectFiles(current.id, selected)
                            selected = emptySet()
                            detail = requireNotNull(api).detail(current.id)
                            refresh(requireNotNull(api))
                            message = "Arquivos enviados ao Real-Debrid. Atualize para acompanhar o preparo."
                        }
                    },
                    onPlay = { file -> runWork {
                        val link = file.link ?: throw java.io.IOException("Este arquivo ainda não está disponível.")
                        onPlay(file.name, requireNotNull(api).unrestrict(link))
                    } })
            } else DebridHome(
                account, torrents, downloads, trending, query, busy, moreTorrents, moreDownloads,
                onQuery = { query = it },
                onRefresh = { runWork { refresh(requireNotNull(api)) } },
                onTorrent = { torrent -> runWork { detail = requireNotNull(api).detail(torrent.id) } },
                onDownload = { row -> runWork {
                    val direct = row.original?.let { requireNotNull(api).unrestrict(it) } ?: row.download
                    onPlay(row.name, direct ?: throw java.io.IOException("Este link não está disponível."))
                } },
                onMoreTorrents = { runWork {
                    val page = requireNotNull(api).torrents(torrentPage + 1)
                    torrents = (torrents + page.rows).distinctBy { it.id }
                    torrentPage++
                    moreTorrents = page.hasMore
                } },
                onMoreDownloads = { runWork {
                    val page = requireNotNull(api).downloads(downloadPage + 1)
                    downloads = (downloads + page.rows).distinctBy { it.id }
                    downloadPage++
                    moreDownloads = page.hasMore
                } },
                onMagnet = { magnetDialog = true }, onLink = { linkDialog = true },
                onLogout = { logoutDialog = true }
            )
        }

        message?.let { value ->
            AlertDialog(onDismissRequest = { message = null }, title = { Text("Real-Debrid") },
                text = { Text(value) }, confirmButton = { TextButton(onClick = { message = null }) { Text("Entendi") } })
        }
        if (tokenDialog) DebridTokenDialog(busy, onClose = { tokenDialog = false }, onConnect = { token ->
            runWork {
                val client = RealDebridApi(token)
                val user = client.account()
                withContext(Dispatchers.IO) { store.save(token) }
                api = client
                account = user
                tokenDialog = false
                refresh(client)
            }
        }, onTokenPage = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://real-debrid.com/apitoken"))) }
                .onFailure { message = "Não foi possível abrir a página do token." }
        })
        if (logoutDialog) AlertDialog(onDismissRequest = { logoutDialog = false },
            title = { Text("Desconectar Real-Debrid?") },
            text = { Text("O token será removido deste aparelho. Seus arquivos continuarão na conta.") },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                logoutDialog = false
                runWork {
                    withContext(Dispatchers.IO) { store.clear() }
                    api = null
                    account = null
                    torrents = emptyList()
                    downloads = emptyList()
                    detail = null
                }
            }) { Text("Desconectar") } },
            dismissButton = { TextButton(onClick = { logoutDialog = false }) { Text("Cancelar") } })
        if (magnetDialog) DebridEntryDialog("Adicionar magnet", "Cole um link magnet do seu arquivo.",
            "magnet:?xt=urn:btih:…", "Adicionar", busy, ::debridValidMagnet,
            onClose = { magnetDialog = false }, onSubmit = { magnet ->
                runWork {
                    val id = requireNotNull(api).addMagnet(magnet)
                    magnetDialog = false
                    detail = requireNotNull(api).detail(id)
                    refresh(requireNotNull(api))
                }
            })
        if (linkDialog) DebridEntryDialog("Abrir link", "Cole o link de um arquivo hospedado compatível com o Real-Debrid.",
            "https://…", "Preparar vídeo", busy, { it.length <= 4096 && (it.startsWith("https://") || it.startsWith("http://")) },
            onClose = { linkDialog = false }, onSubmit = { link ->
                runWork {
                    val direct = requireNotNull(api).unrestrict(link)
                    linkDialog = false
                    onPlay("Vídeo do Real-Debrid", direct)
                }
            })
}

@Composable
private fun DebridConnect(onConnect: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.background)))
        .padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("LUMETELA  /  REAL-DEBRID", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Text("Sua nuvem,\nà sua maneira.", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(12.dp))
        Text("Acesse seus torrents e downloads, escolha um vídeo e assista no celular ou na TV.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) { Text("Conectar Real-Debrid") }
        Spacer(Modifier.height(10.dp))
        Text("Seu token privado fica criptografado neste aparelho.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DebridTokenDialog(busy: Boolean, onClose: () -> Unit, onConnect: (String) -> Unit, onTokenPage: () -> Unit) {
    var token by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text("Conectar Real-Debrid") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cole seu API Token privado. Ele é guardado com o Android Keystore.")
                OutlinedTextField(token, { token = it.take(512) }, Modifier.fillMaxWidth(),
                    label = { Text("API Token") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                TextButton(onClick = onTokenPage) { Text("Abrir página para obter o token") }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(enabled = !busy && token.trim().isNotEmpty() && token.trim().none { it.isWhitespace() },
            onClick = { onConnect(token.trim()) }) { Text("Conectar") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancelar") } })
}

@Composable
private fun DebridEntryDialog(
    title: String, explanation: String, placeholder: String, submit: String, busy: Boolean,
    valid: (String) -> Boolean, onClose: () -> Unit, onSubmit: (String) -> Unit
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(explanation)
                OutlinedTextField(value, { value = it.take(8192) }, Modifier.fillMaxWidth(),
                    placeholder = { Text(placeholder) }, minLines = 2, maxLines = 4,
                    isError = value.isNotBlank() && !valid(value.trim()))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(enabled = !busy && valid(value.trim()), onClick = { onSubmit(value.trim()) }) { Text(submit) } },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancelar") } })
}

@Composable
private fun DebridHome(
    account: DebridAccount?, torrents: List<DebridTorrent>, downloads: List<DebridDownload>,
    trending: List<DiscoveryAnime>, query: String,
    busy: Boolean, moreTorrents: Boolean, moreDownloads: Boolean, onQuery: (String) -> Unit,
    onRefresh: () -> Unit, onTorrent: (DebridTorrent) -> Unit, onDownload: (DebridDownload) -> Unit,
    onMoreTorrents: () -> Unit, onMoreDownloads: () -> Unit, onMagnet: () -> Unit, onLink: () -> Unit,
    onLogout: () -> Unit
) {
    val matchingTorrents = torrents.filter { it.name.contains(query.trim(), ignoreCase = true) }
    val matchingDownloads = downloads.filter { debridPlayable(it.name) && it.name.contains(query.trim(), ignoreCase = true) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.background)))
                .padding(horizontal = 20.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("SUA NUVEM  /  REAL-DEBRID", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onLogout, enabled = !busy) { Text("Sair") }
                }
                Text("Sua próxima\nsessão começa aqui.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text(account?.username?.takeIf { it.isNotBlank() }?.let { "Conectado como $it" } ?: "Sua biblioteca pessoal",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = onMagnet, enabled = !busy) { Text("+ Magnet") }
                    FilledTonalButton(onClick = onLink, enabled = !busy) { Text("Abrir link") }
                    OutlinedButton(onClick = onRefresh, enabled = !busy) { Text("Atualizar") }
                }
            }
        }
        item {
            OutlinedTextField(query, onQuery, Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }, label = { Text("Buscar na biblioteca carregada") },
                singleLine = true)
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) }
        item {
            DebridSectionHeader("SUA COLEÇÃO", "Torrents", "${matchingTorrents.size} carregados")
        }
        if (matchingTorrents.isNotEmpty()) item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(matchingTorrents, key = { it.id }) { torrent ->
                    DebridPoster(torrent.name, statusLabel(torrent.status, torrent.progress), debridCover(torrent.name, trending), onClick = { onTorrent(torrent) }, enabled = !busy)
                }
            }
        } else item {
            Text(if (query.isBlank()) "Seus torrents aparecem aqui. Adicione um magnet para começar."
                else "Nenhum torrent carregado corresponde à busca.", Modifier.padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (moreTorrents) item {
            OutlinedButton(onClick = onMoreTorrents, enabled = !busy, modifier = Modifier.padding(horizontal = 20.dp)) {
                Text("Carregar mais torrents")
            }
        }
        item { DebridSectionHeader("PRONTOS PARA ASSISTIR", "Downloads", "${matchingDownloads.size} vídeos carregados") }
        if (matchingDownloads.isNotEmpty()) item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(matchingDownloads, key = { it.id }) { file ->
                    DebridPoster(file.name, debridSize(file.bytes), debridCover(file.name, trending), onClick = { onDownload(file) }, enabled = !busy)
                }
            }
        } else item {
            Text("Os vídeos gerados pela sua conta aparecem aqui.", Modifier.padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (moreDownloads) item {
            OutlinedButton(onClick = onMoreDownloads, enabled = !busy, modifier = Modifier.padding(horizontal = 20.dp)) {
                Text("Carregar mais downloads")
            }
        }
        item {
            Text("A busca filtra os itens já carregados. Alguns vídeos podem precisar de um player externo ou de conversão para a TV.",
                Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DebridSectionHeader(eyebrow: String, title: String, count: String) {
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(eyebrow, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(count, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun DebridPoster(name: String, description: String, cover: String?, onClick: () -> Unit, enabled: Boolean) {
    val colors = listOf(
        listOf(Color(0xFF3A225F), Color(0xFF7359A4)),
        listOf(Color(0xFF2E254D), Color(0xFF53718A)),
        listOf(Color(0xFF492953), Color(0xFF9B5987)),
        listOf(Color(0xFF30214C), Color(0xFF7352B3))
    )
    Card(onClick = onClick, enabled = enabled, modifier = Modifier.width(148.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Box(Modifier.fillMaxWidth().height(150.dp).background(Brush.linearGradient(colors[(name.hashCode() and Int.MAX_VALUE) % colors.size])),
            contentAlignment = Alignment.Center) {
            if (cover != null) CoverArt(cover, Modifier.fillMaxSize())
            Surface(shape = RoundedCornerShape(24.dp), color = Color.Black.copy(alpha = 0.35f)) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.padding(14.dp).size(28.dp), tint = Color.White)
            }
        }
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(name, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(description, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun DebridDetailScreen(
    detail: DebridDetail, selected: Set<Int>, busy: Boolean, onBack: () -> Unit,
    onSelect: (Int, Boolean) -> Unit, onStart: () -> Unit, onPlay: (DebridFile) -> Unit
) {
    val waiting = detail.status == "waiting_files_selection"
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TextButton(onClick = onBack, enabled = !busy) { Text("‹  Voltar à biblioteca") }
            Text(detail.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(statusLabel(detail.status, 0), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Text(if (waiting) "Escolha os arquivos que deseja preparar no Real-Debrid."
                else "Selecione um vídeo disponível para assistir.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (detail.linksMismatch) item {
            Text("A lista de links está incompleta. Atualize a biblioteca e tente novamente.",
                color = MaterialTheme.colorScheme.error)
        }
        if (detail.files.isEmpty()) item {
            Text("Os arquivos ainda não estão disponíveis. Volte e atualize a biblioteca.")
        }
        items(detail.files, key = { it.id }) { file ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (waiting) Checkbox(checked = file.id in selected, onCheckedChange = { onSelect(file.id, it) }, enabled = !busy)
                    Column(Modifier.weight(1f)) {
                        Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(listOf(debridSize(file.bytes), if (file.playable) "Vídeo" else "Arquivo").joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!waiting && detail.status == "downloaded" && file.playable && file.link != null)
                        IconButton(onClick = { onPlay(file) }, enabled = !busy) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Reproduzir ${file.name}")
                        }
                }
            }
        }
        if (waiting) item {
            Button(onClick = onStart, enabled = selected.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Preparar ${selected.size} arquivo(s)")
            }
        }
    }
}

private fun debridSize(bytes: Long): String = when {
    bytes <= 0 -> "Tamanho desconhecido"
    bytes >= 1_000_000_000 -> String.format(Locale.getDefault(), "%.1f GB", bytes / 1_000_000_000.0)
    else -> String.format(Locale.getDefault(), "%.0f MB", bytes / 1_000_000.0)
}

private fun statusLabel(status: String, progress: Int): String = when (status) {
    "downloaded" -> "Pronto"
    "waiting_files_selection" -> "Escolher arquivos"
    "queued" -> "Na fila"
    "downloading" -> "Preparando · $progress%"
    "magnet_conversion" -> "Lendo magnet"
    "compressing", "uploading" -> "Preparando arquivos"
    "error", "magnet_error", "virus", "dead" -> "Não disponível · $status"
    else -> "Estado: $status"
}


/** Reuse only an exact title from metadata already loaded on the home screen. */
private fun debridCover(name: String, titles: List<DiscoveryAnime>): String? {
    val normalized = animeTitleKey(name)
    if (normalized.isBlank()) return null
    return titles.firstOrNull { anime ->
        anime.aliases.any { alias ->
            val key = animeTitleKey(alias)
            key.length >= 3 && normalized == key
        }
    }?.cover
}
