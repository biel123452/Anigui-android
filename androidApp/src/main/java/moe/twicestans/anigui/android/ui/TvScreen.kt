@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.twicestans.anigui.android.tv.*
import kotlin.math.roundToInt

@Composable
internal fun TvScreen(
    state: TvState, eco: Boolean, onPick: (String, String) -> Unit, onLink: (String) -> Unit, onTestCloud: () -> Unit,
    onStop: () -> Unit, onSource: suspend (TvSourceSelection) -> Unit, historyOnly: Boolean = false
) {
    val context = LocalContext.current
    val archive = remember(context) { TvArchive.get(context) }
    val history by archive.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val transmissionState = rememberSaveableStateHolder()
    var tab by rememberSaveable { mutableIntStateOf(if (historyOnly) 2 else 0) }
    var pendingSave by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var savedDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAuthorization by rememberSaveable { mutableStateOf<String?>(null) }
    var actionMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var linkDialog by rememberSaveable { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data?.takeIf { result.resultCode == android.app.Activity.RESULT_OK }
        val id = pendingSave
        pendingSave = null
        if (id != null && uri != null && !archive.save(id, uri)) actionMessage = "A conversão não está disponível para salvar."
    }
    val authorization = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingAuthorization
        pendingAuthorization = null
        val data = result.data
        val uri = data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && id != null && uri != null &&
            !archive.authorizeSaved(id, uri, data.flags)) {
            actionMessage = "Selecione o mesmo arquivo salvo e conceda acesso de escrita."
        }
    }
    fun authorizeEntry(entry: TvArchiveEntry) {
        pendingAuthorization = entry.id
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(entry.container.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        if (runCatching { authorization.launch(intent) }.isFailure) {
            pendingAuthorization = null
            actionMessage = "O seletor de arquivos do Android não está disponível."
        }
    }
    fun saveEntry(entry: TvArchiveEntry) {
        pendingSave = entry.id
        val destination = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(entry.container.mime)
            .putExtra(Intent.EXTRA_TITLE, tvExportName(entry.title, entry.container.extension))
        if (runCatching { save.launch(destination) }.isFailure) {
            pendingSave = null
            actionMessage = "O seletor de arquivos do Android não está disponível."
        }
    }
    if (pendingDelete != null) AlertDialog(
        onDismissRequest = { pendingDelete = null },
        title = { Text("Excluir a conversão?") },
        text = { Text("A cópia convertida será apagada. Se estiver em exibição, a sessão será encerrada. O arquivo original fica intacto.") },
        confirmButton = {
            TextButton(onClick = {
                val id = pendingDelete ?: return@TextButton
                pendingDelete = null
                if (archive.discard(id) && id == state.conversionId) onStop()
            }) { Text("Excluir conversão") }
        },
        dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancelar") } }
    )
    if (savedDelete != null) AlertDialog(
        onDismissRequest = { savedDelete = null },
        title = { Text("Excluir o arquivo salvo?") },
        text = { Text("O vídeo convertido será apagado da pasta escolhida. O arquivo original permanece intacto.") },
        confirmButton = { TextButton(onClick = {
            val id = savedDelete ?: return@TextButton
            savedDelete = null
            if (!archive.deleteSaved(id)) actionMessage = "O arquivo não está disponível para exclusão."
        }) { Text("Excluir arquivo") } },
        dismissButton = { TextButton(onClick = { savedDelete = null }) { Text("Cancelar") } }
    )
    if (linkDialog) TvLinkDialog(onClose = { linkDialog = false }, onOpen = {
        linkDialog = false
        tab = 0
        onLink(it)
    })
    Column(Modifier.fillMaxSize()) {
        if (!historyOnly) TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Transmissão") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Buscar") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Histórico") })
        }
        (actionMessage ?: history.message)?.let { message ->
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                    TextButton(onClick = {
                        actionMessage = null
                        archive.acknowledgeMessage()
                    }) { Text("Fechar") }
                }
            }
        }
        if (tab == 0) transmissionState.SaveableStateProvider("transmission") {
            TvTransmission(state, eco, onPick, { linkDialog = true }, onTestCloud, onStop) {
                val currentEntry = history.entries.firstOrNull { it.id == state.conversionId }
                TvCompletion(state, currentEntry, history.saving, ::saveEntry) { pendingDelete = it }
            }
        } else if (tab == 1) TvSearchPanel(onSource = { choice ->
            onSource(choice)
            tab = 0
        }) else TvHistoryScreen(
            history, ::saveEntry, { pendingDelete = it },
            onOpen = { entry ->
                val uri = entry.savedUri?.let(Uri::parse)
                if (uri != null) scope.launch {
                    val readable = withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false }
                            .getOrDefault(false)
                    }
                    val opened = readable && runCatching {
                        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, entry.container.mime)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(intent, "Abrir arquivo salvo"))
                    }.isSuccess
                    if (!opened) actionMessage = "O arquivo salvo não está mais acessível neste local."
                }
            },
            onShare = { entry ->
                val uri = entry.savedUri?.let(Uri::parse)
                if (uri != null) scope.launch {
                    val readable = withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false }
                            .getOrDefault(false)
                    }
                    val shared = readable && runCatching {
                        val intent = Intent(Intent.ACTION_SEND).setType(entry.container.mime)
                            .putExtra(Intent.EXTRA_STREAM, uri).apply {
                                clipData = ClipData.newRawUri("Vídeo", uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        context.startActivity(Intent.createChooser(intent, "Compartilhar vídeo"))
                    }.isSuccess
                    if (!shared) actionMessage = "O arquivo salvo não está acessível para compartilhar."
                }
            },
            onDeleteSaved = { savedDelete = it.id },
            onAuthorize = ::authorizeEntry,
            onRemoveRecord = { id -> if (!archive.removeRecord(id)) {
                if (archive.state.value.message == null) actionMessage = "Este registro não pode ser removido agora."
            } }
        )
    }
}

@Composable
private fun TvTransmission(
    state: TvState, eco: Boolean, onPick: (String, String) -> Unit, onLink: () -> Unit,
    onTestCloud: () -> Unit, onStop: () -> Unit, completion: @Composable () -> Unit
) {
    val context = LocalContext.current
    var folder by remember { mutableStateOf(TvDestination.current(context)) }
    var folderError by remember { mutableStateOf<String?>(null) }
    var blackScreen by remember { mutableStateOf(false) }
    val canDimScreen = tvBlackScreenAvailable(state.phase)
    var previousPhase by remember { mutableStateOf(state.phase) }
    LaunchedEffect(state.phase) {
        if (tvBlackScreenShouldClose(previousPhase, state.phase)) {
            blackScreen = false
        }
        previousPhase = state.phase
    }
    if (blackScreen && canDimScreen) BlackScreen { blackScreen = false }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            if (TvDestination.choose(context, uri)) {
                folder = uri
                folderError = null
            } else folderError = "O Android não autorizou o acesso à pasta. Selecione outra pasta."
        }
    }
    val canStartSite = state.phase in setOf(TvPhase.Idle, TvPhase.Error)
    val isPickingSource = canStartSite || state.phase == TvPhase.Browsing
    val isConfiguring = state.phase == TvPhase.Configure
    val internalFree = remember(state.phase) { context.filesDir.usableSpace }
    val folderFree by produceState<Long?>(null, folder, state.phase) {
        value = withContext(Dispatchers.IO) { folder?.let { TvDestination.freeBytes(context, it) } }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPick("Vídeo do celular", uri.toString())
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("LUMETELA NA REDE LOCAL", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                Text("Estúdio de TV", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text("Assista no celular ou envie para a TV pelo site local ou pela biblioteca DLNA, no mesmo Wi-Fi.",
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        if (canStartSite || state.phase == TvPhase.Browsing) Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Site da TV", style = MaterialTheme.typography.titleMedium)
                Text("Navegue pelo Acervo, Downloads e Stremio na TV antes de escolher o que assistir.")
                if (state.phase == TvPhase.Browsing) {
                    state.url?.let { url ->
                        SelectionContainer { Text(url, color = MaterialTheme.colorScheme.primary) }
                        FilledTonalButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("LumeTela TV", url))
                        }) { Text("Copiar endereço") }
                    }
                    PairTvControls(state.sessionId.orEmpty())
                    OutlinedButton(onClick = { TvPairing.cancel(state.sessionId.orEmpty()); onStop() }) { Text("Desativar site da TV") }
                } else Button(onClick = { TvStudio.startSite(context) }) { Text("Ativar site da TV") }
            }
        }
        if (isPickingSource || isConfiguring) Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Onde salvar o vídeo final", style = MaterialTheme.typography.titleMedium)
                Text(folder?.let(TvDestination::label) ?: "Escolher depois no Histórico")
                Text("Livre na memória interna: ${tvSpace(internalFree)}")
                if (folder != null) Text(folderFree?.let { "Livre na pasta selecionada: ${tvSpace(it)}" }
                    ?: "O Android não informou o espaço livre desta pasta.")
                state.sourceBytes?.let {
                    Text("Original: ${tvSpace(it)} · cópia temporária e reserva: ${tvSpace(it + 256L * 1024 * 1024)}",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (isConfiguring) state.workingFree?.let {
                    val volume = if (state.workingOnSd) "cartão SD ou USB" else "memória interna"
                    Text("Arquivos temporários: $volume · ${tvSpace(it)} livres.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Text(if (isConfiguring) "Você pode mudar a pasta do vídeo final agora. Para mudar o local dos temporários, selecione a pasta antes de abrir o vídeo."
                    else "Escolha uma subpasta do cartão SD para usar o cartão também para os arquivos temporários.",
                    style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = {
                        if (runCatching { folderPicker.launch(folder) }.isFailure)
                            folderError = "O seletor de pastas do Android não está disponível."
                    }) { Text("Escolher pasta ou cartão SD") }
                    if (folder != null) TextButton(onClick = {
                        TvDestination.choose(context, null)
                        folder = null
                        folderError = null
                    }) { Text("Escolher depois") }
                }
                folderError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        if (isPickingSource) {
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { videoPicker.launch(arrayOf("video/*", "application/octet-stream")) }) {
                Text("Selecionar vídeo no celular")
            }
            FilledTonalButton(onClick = onLink) { Text("Abrir vídeo por link") }
            OutlinedButton(onClick = onTestCloud) { Text("Testar com vídeo da nuvem") }
            Text("O teste usa um vídeo público, sem precisar entrar no Acervo.", style = MaterialTheme.typography.bodySmall)
            Text("Também dá para enviar um título do Acervo, Downloads ou Player.")
        } else {
            Text(state.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (state.dlnaDiscoverable) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("DLNA · LumeTela TV", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (state.dlnaAvailable) "Abra Fontes, Mídia ou Rede na TV e selecione LumeTela TV."
                            else "LumeTela TV já está anunciado. O vídeo aparece quando os primeiros trechos estiverem prontos.")
                        Text(if (state.dlnaSearchReplies == 0)
                            "Nenhuma busca respondida ainda. Atualize as fontes da TV. Redes de convidados podem bloquear a descoberta."
                            else "${state.dlnaSearchReplies} busca(s) de mídia respondida(s) na rede.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            when (state.phase) {
                TvPhase.Preparing -> {
                    TvStageProgress(state)
                    if (state.canUseFastCaptions) FilledTonalButton(onClick = TvStudio::useFastCaptions) {
                        Text("Começar com legenda na TV")
                    }
                }
                TvPhase.Configure -> {
                    state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    state.media?.let { media -> key(state.sessionId) { TvConfiguration(media, folder) } }
                }
                else -> {
                    val dlna = state.transport == TvTransport.Dlna
                    if (state.phase == TvPhase.Ready) completion()
                    state.url?.let { url ->
                        Card {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Abra este link na TV", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                SelectionContainer { Text(url, color = MaterialTheme.colorScheme.primary) }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = {
                                        context.getSystemService(ClipboardManager::class.java)
                                            .setPrimaryClip(ClipData.newPlainText("LumeTela TV", url))
                                    }) { Text("Copiar") }
                                    OutlinedButton(onClick = {
                                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
                                        context.startActivity(Intent.createChooser(send, "Compartilhar endereço da TV"))
                                    }) { Text("Compartilhar") }
                                }
                            }
                        }
                    }
                    when (state.phase) {
                        TvPhase.Encoding -> TvStageProgress(state)
                        TvPhase.Original -> Text(if (dlna) "Original disponível. A TV precisa aceitar o formato e os codecs do arquivo."
                            else "Enviando o arquivo original. A TV ainda precisa aceitar seu codec e suas legendas.")
                        TvPhase.Finalizing -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("A transmissão está pronta. Montando a cópia MP4.")
                            TvConversionDetails(state)
                        }
                        TvPhase.Incomplete -> Text(state.message.orEmpty(), color = MaterialTheme.colorScheme.error)
                        else -> Unit
                    }
                }
            }
            state.nextTitle?.let { next ->
                FilledTonalButton(onClick = { TvStudio.requestNext() }) { Text("Próximo episódio") }
                Text(next, style = MaterialTheme.typography.bodySmall)
            }
            if (canDimScreen) {
                FilledTonalButton(onClick = { blackScreen = true }) { Text("Tela preta · economizar bateria") }
                if (!blackScreen) RetroWaitAnimation(animate = !eco)
                Text("Toque na tela preta ou use Voltar para retornar. Ao terminar a conversão ou ocorrer um erro, os controles reaparecem.",
                    style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onStop) { Text(if (state.phase == TvPhase.Configure) "Voltar" else "Encerrar sessão de TV") }
        }
    }
}

@Composable
private fun TvConfiguration(media: TvMedia, folder: Uri?) {
    var transport by rememberSaveable { mutableStateOf(TvTransport.Web) }
    val dlna = transport == TvTransport.Dlna
    val originalAvailable = !dlna || tvCanShareOriginalDlna(media.mimeType)
    var profile by rememberSaveable { mutableStateOf(TvProfile.Balanced) }
    var height by rememberSaveable { mutableIntStateOf(1080) }
    var mbps by rememberSaveable { mutableFloatStateOf(5.5f) }
    var keepBitrate by rememberSaveable { mutableStateOf(false) }
    var fps by rememberSaveable { mutableIntStateOf(0) }
    val copyVideo = profile == TvProfile.CopyVideo
    var audioRate by rememberSaveable { mutableIntStateOf(160) }
    var audioFormat by rememberSaveable { mutableStateOf(TvAudioFormat.Aac) }
    var audioChannels by rememberSaveable { mutableIntStateOf(2) }
    var audioSourceRate by rememberSaveable { mutableStateOf(false) }
    var container by rememberSaveable { mutableStateOf(TvContainer.Mp4) }
    var audio by rememberSaveable { mutableStateOf(media.audio.firstOrNull()?.index) }
    var subtitle by rememberSaveable { mutableStateOf<Int?>(null) }
    var sidecar by rememberSaveable { mutableStateOf<String?>(null) }
    var subtitleInBrowser by rememberSaveable { mutableStateOf(true) }
    var progressiveCaptions by rememberSaveable { mutableStateOf(false) }
    var keepRecording by rememberSaveable { mutableStateOf(true) }
    val selectedTrack = media.subtitles.find { it.index == subtitle }
    val audioTrack = media.audio.find { it.index == audio }
    val canUseBrowser = !dlna && sidecar == null && selectedTrack?.canBurn == true && !selectedTrack.isBitmap
    val canProgress = !copyVideo && profile != TvProfile.Original && sidecar == null &&
        selectedTrack?.canBurn == true && !selectedTrack.isBitmap && !(canUseBrowser && subtitleInBrowser)
    var mp4 by rememberSaveable { mutableStateOf(true) }
    var started by rememberSaveable { mutableStateOf(false) }
    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            sidecar = uri.toString()
            subtitle = null
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Como assistir na TV", style = MaterialTheme.typography.titleMedium)
            ChoiceRow(listOf(TvTransport.Web to "Site local", TvTransport.Dlna to "DLNA"), transport) {
                transport = it
                if (it == TvTransport.Dlna && profile == TvProfile.Original && !tvCanShareOriginalDlna(media.mimeType)) {
                    profile = TvProfile.Light
                }
            }
            Text(if (dlna) "Abra LumeTela TV nas fontes de mídia. O vídeo convertido começa assim que os primeiros trechos ficam prontos."
                else "Abra o endereço do celular no navegador da TV. Você pode assistir enquanto o vídeo é convertido.",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Qualidade na TV", style = MaterialTheme.typography.titleMedium)
            val fpsLabel = media.fps.takeIf { it.isFinite() && it > 0 }
                ?.let { " · ${String.format(java.util.Locale.getDefault(), "%.3f", it)} fps" }.orEmpty()
            Text("Fonte: ${media.width} × ${media.height}$fpsLabel · ${tvColorLabel(media)}")
            ChoiceRow(TvProfile.entries.filter {
                (originalAvailable || it != TvProfile.Original) && (it != TvProfile.CopyVideo || tvCanCopyVideo(media))
            }
                .map { it to if (it == TvProfile.CopyVideo && media.videoBits == 10) "Preservar vídeo de 10 bits" else it.label }, profile) { profile = it }
            if (profile == TvProfile.Original) {
                Text("Preserva os bytes do arquivo. Para gravar uma legenda na imagem, selecione um perfil de conversão.")
            } else if (copyVideo) {
                Text("Conserva a faixa de vídeo, incluindo resolução, FPS e cor. A TV precisa aceitar o codec original. Não grava legendas na imagem.")
            } else {
                if (media.videoBits != null && media.videoBits > 8)
                    Text("A saída recodificada em H.264 usa 8 bits. Para manter ${media.videoBits} bits da fonte, preserve a faixa ou envie o Original.",
                        style = MaterialTheme.typography.bodySmall)
                if (media.hdrTransfer != null || media.dolbyVision)
                    Text("H.264 converte HDR para SDR quando detectado. Para manter as cores da fonte, escolha Original ou Preservar vídeo (quando disponível).",
                        style = MaterialTheme.typography.bodySmall)
                if (profile == TvProfile.Custom) {
                    Text("Resolução máxima")
                    ChoiceRow(listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 1440 to "1440p", 2160 to "2160p", 0 to "Fonte"), height) { height = it }
                }
                Text("Quadros por segundo")
                ChoiceRow(listOf(0 to "Igual à fonte") + listOf(24, 30, 60).map { it to "Até $it fps" }, fps) { fps = it }
                val knownBitrate = media.videoBitrateBps
                if (knownBitrate != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Usar o bitrate de vídeo da fonte")
                            Text("${tvRate(knownBitrate)} como alvo. O vídeo ainda é recodificado.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = keepBitrate, onCheckedChange = { keepBitrate = it })
                    }
                } else Text("A fonte não informou o bitrate da faixa de vídeo.", style = MaterialTheme.typography.bodySmall)
                if (profile == TvProfile.Custom && (!keepBitrate || knownBitrate == null)) {
                    Text("Taxa de vídeo: ${tvRate((mbps * 1_000_000).roundToInt().toLong())}")
                    Slider(value = mbps, onValueChange = { mbps = it }, valueRange = 0.5f..35f, steps = 68,
                        modifier = Modifier.fillMaxWidth())
                }
                Text("Ao gravar uma legenda, o vídeo é recodificado. Desempenho e resolução máxima dependem do celular.")
            }
        }
    }
    if (profile != TvProfile.Original) {
        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Guardar conversão para salvar depois")
                        Text(if (keepRecording) "Mantém a gravação no Histórico."
                            else "Só transmitir: mantém todos os trechos temporariamente até encerrar a sessão. Pode precisar de bastante espaço.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = keepRecording, onCheckedChange = { keepRecording = it })
                }
                Text("Áudio e legenda", style = MaterialTheme.typography.titleMedium)
                val textTrack = selectedTrack
                OptionMenu("Áudio: ${audioTrack?.label ?: "sem áudio"}",
                    listOf(null to "Sem áudio") + media.audio.map { it.index to it.label }) {
                    audio = it
                    val chosen = media.audio.find { track -> track.index == it }
                    if (chosen?.channels == null && audioChannels == 0) audioChannels = 2
                    if (chosen?.bitrateBps == null && !(audioFormat == TvAudioFormat.Source && audioChannels == 0)) audioSourceRate = false
                }
                if (audioTrack != null && keepRecording) {
                    Text("Áudio do arquivo salvo", style = MaterialTheme.typography.titleSmall)
                    OptionMenu("Formato: ${audioFormat.label}", TvAudioFormat.entries.map { it to it.label }) { audioFormat = it }
                    OptionMenu("Canais: ${if (audioChannels == 0) "mesmos da fonte (${audioTrack.channels})" else "$audioChannels"}",
                        (if (audioTrack.channels != null) listOf(0 to "Mesmos da fonte · ${audioTrack.channels}") else emptyList()) +
                            listOf(1 to "Mono · 1", 2 to "Estéreo · 2", 6 to "Surround · 5.1", 8 to "Surround · 7.1")) { audioChannels = it }
                    val useSourceAudioRate = audioSourceRate &&
                        (audioTrack.bitrateBps != null || (audioFormat == TvAudioFormat.Source && audioChannels == 0))
                    val copySource = audioFormat == TvAudioFormat.Source && audioChannels == 0 && useSourceAudioRate
                    val encoder = when (audioFormat) {
                        TvAudioFormat.Flac -> "flac"
                        TvAudioFormat.Source -> audioTrack.codec
                        else -> audioFormat.name.lowercase()
                    }
                    val lossless = encoder == "flac"
                    val canKeep = audioTrack.bitrateBps != null || (audioFormat == TvAudioFormat.Source && audioChannels == 0)
                    if (canKeep && (!lossless || (audioFormat == TvAudioFormat.Source && audioChannels == 0))) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (audioFormat == TvAudioFormat.Source && audioChannels == 0) "Copiar áudio original"
                            else "Mesmo bitrate da fonte") + (audioTrack.bitrateBps?.let { " · ${tvRate(it)}" } ?: ""),
                            Modifier.weight(1f))
                        Switch(checked = useSourceAudioRate, onCheckedChange = { audioSourceRate = it })
                    }
                    if (!lossless && !useSourceAudioRate && !copySource) OptionMenu("Bitrate do áudio: $audioRate kb/s",
                        listOf(96, 128, 160, 192, 224, 256, 320, 384, 448, 512, 576, 640).map { it to "$it kb/s" }) { audioRate = it }
                    Text(if (lossless) "FLAC é sem perda: o tamanho varia com o áudio."
                        else "Bitrate é uma meta; ao converter o formato não é possível garantir a mesma qualidade.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Na transmissão ao vivo, a TV recebe AAC estéreo. As opções acima valem para o arquivo salvo.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (keepRecording) {
                    Text("Formato do arquivo salvo", style = MaterialTheme.typography.titleSmall)
                    ChoiceRow(TvContainer.entries.map { it to it.label }, container) { container = it }
                    Text("MP4: mais compatível. MKV: aceita mais formatos de áudio. MPEG-TS: útil para TV, com mais sobrecarga.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (copyVideo) Text(if (dlna) "Pelo DLNA, a faixa de vídeo é enviada sem legenda gravada."
                    else "No Site local, textos embutidos podem aparecer como legenda do navegador.",
                    style = MaterialTheme.typography.bodySmall)
                if (!copyVideo || !dlna) {
                    OptionMenu("Legenda: ${if (sidecar != null) "arquivo escolhido" else textTrack?.label ?: "nenhuma"}",
                        listOf(null to "Nenhuma") + media.subtitles.filter { it.canBurn && (!copyVideo || !it.isBitmap) }.map { it.index to it.label }) {
                        subtitle = it
                        sidecar = null
                    }
                    if (dlna && (sidecar != null || textTrack != null)) {
                        Text("A legenda escolhida fica gravada na imagem. Legendas com muitos efeitos podem atrasar o início.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (canUseBrowser && !copyVideo) {
                        Text("Como mostrar a legenda", style = MaterialTheme.typography.titleSmall)
                        ChoiceRow(listOf(false to "Gravar na imagem", true to "Legenda na TV"), subtitleInBrowser) {
                            subtitleInBrowser = it
                        }
                        Text(if (subtitleInBrowser)
                            "Modo rápido: o player da TV mostra o texto conforme recebe o vídeo. Efeitos ASS podem se perder."
                        else if (progressiveCaptions) "Grava o texto aos poucos durante a conversão."
                        else "Mantém os efeitos ASS. O celular precisa extrair a faixa primeiro.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (canProgress) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Gravar aos poucos (experimental)")
                            Text("Não espera extrair a faixa inteira. Usa texto simples, sem fontes e efeitos ASS.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = progressiveCaptions, onCheckedChange = { progressiveCaptions = it })
                    }
                    if (!copyVideo) OutlinedButton(onClick = { subtitlePicker.launch(arrayOf("*/*")) }) { Text("Usar arquivo ASS, SSA, SRT ou VTT") }
                    if (media.subtitles.any { !it.canBurn }) {
                        Text("Algumas faixas deste vídeo têm formato não suportado para gravar na imagem.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!dlna && keepRecording) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Disponibilizar MP4 no site da TV")
                        Text(if ((canUseBrowser && subtitleInBrowser) || (copyVideo && !dlna && selectedTrack != null && !selectedTrack.isBitmap)) "O MP4 fica sem legenda. A faixa aparece na transmissão."
                            else "Gera uma cópia para a TV. Você também pode salvar pelo Histórico.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = mp4, onCheckedChange = { mp4 = it })
                }
            }
        }
    }
    val outputSubtitle = if (copyVideo) selectedTrack?.takeIf { !dlna && !it.isBitmap && it.canBurn } else selectedTrack
    val browserCaption = if (copyVideo) outputSubtitle != null else canUseBrowser && subtitleInBrowser
    val options = TvOptions(profile, if (profile == TvProfile.Custom) height else profile.height,
        if (profile == TvProfile.Custom) (mbps * 1000).roundToInt() else profile.bitrate,
        fps, audioRate,
        audioTrack, outputSubtitle, sidecar.takeUnless { copyVideo }, !dlna && mp4 && keepRecording, browserCaption, transport,
        keepBitrate && media.videoBitrateBps != null && profile != TvProfile.Original && !copyVideo,
        audioFormat, if (audioChannels == 0 && audioTrack?.channels == null) 2 else audioChannels,
        audioSourceRate && (audioTrack?.bitrateBps != null || (audioFormat == TvAudioFormat.Source && audioChannels == 0)),
        container, keepRecording, progressiveCaptions = canProgress && progressiveCaptions, saveFolder = if (keepRecording) folder?.toString() else null)
    val problem = if (profile != TvProfile.Original && keepRecording) tvAudioProblem(options) else null
    TvComparison(media, options)
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(onClick = { started = TvStudio.encode(options) }, enabled = !started && problem == null, modifier = Modifier.fillMaxWidth()) {
        Text(when {
            dlna && profile == TvProfile.Original -> "Disponibilizar original por DLNA"
            dlna -> "Iniciar transmissão DLNA"
            profile == TvProfile.Original -> "Compartilhar original"
            else -> "Iniciar transmissão"
        })
    }
    Text("Use uma rede de confiança. Aparelhos na mesma rede podem abrir a sessão enquanto ela estiver ativa.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TvStageProgress(state: TvState) {
    val preparing = state.phase == TvPhase.Preparing
    val total = if (preparing) state.totalBytes else state.media?.durationMs
    val done = if (preparing) state.bytesRead else state.encodedMs
    val percent = tvProgressPercent(done, total)
    if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
    Text(if (preparing) state.message ?: "Lendo o formato e as faixas do vídeo…"
        else when {
            state.dlnaAvailable || state.hasHls -> "Já dá para assistir. O celular continua convertendo."
            else -> "Preparando os primeiros trechos para a TV…"
        })
    if (preparing && done > 0) {
        val read = String.format(java.util.Locale.getDefault(), "%.1f MB", done / 1_000_000.0)
        Text(if (percent == null) "$read lidos do vídeo" else "$percent% · $read lidos do vídeo")
    }
    if (!preparing && total != null && total > 0) Text("${tvTime(done)} de ${tvTime(total)} · ${percent ?: 0}%")
    TvConversionDetails(state)
    TvDeviceUsage()
    if (state.elapsedMs >= 1_000) Text("Nesta etapa: ${tvTime(state.elapsedMs)}", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun TvConversionDetails(state: TvState) {
    val io = state.io ?: return
    fun data(bytes: Long) = String.format(java.util.Locale.getDefault(), "%.1f MB", bytes / 1_000_000.0)
    fun rate(bytes: Long?) = bytes?.let { data(it) + "/s" } ?: "medindo…"
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Detalhes da conversão", style = MaterialTheme.typography.titleSmall)
            if (io.remote) {
                Text("Da nuvem: ${rate(io.receiveRate)} · ${data(io.received)} recebidos")
                if (io.reused > 0) Text("Reaproveitados do cache: ${data(io.reused)}")
            } else Text("Origem: arquivo local")
            io.readRate?.let { Text("Leitura local: ${rate(it)}") }
            Text("Gravação no celular: ${rate(io.writeRate)}")
            if (state.phase == TvPhase.Encoding) {
                Text(state.conversionPlan ?: "Vídeo: H.264 via MediaCodec", style = MaterialTheme.typography.bodySmall)
                if (state.elapsedMs >= 1_000 && state.encodedMs > 0)
                    Text("Ritmo médio: " + String.format(java.util.Locale.getDefault(), "%.2f×", state.encodedMs.toDouble() / state.elapsedMs),
                        style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun tvTime(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}
