@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import moe.twicestans.anigui.android.tv.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun TvLinkDialog(onClose: () -> Unit, onOpen: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val url = text.trim().toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Abrir vídeo por link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Cole um link HTTPS que abra o próprio arquivo, como MP4 ou MKV.")
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Link do vídeo") },
                    placeholder = { Text("https://…") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    singleLine = true, isError = text.isNotBlank() && url == null)
                Text("Links de páginas, como YouTube, não abrem neste modo.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = url != null, onClick = { url?.let { onOpen(it.toString()) } }) { Text("Ler vídeo") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } }
    )
}

@Composable
internal fun TvCompletion(
    state: TvState, entry: TvArchiveEntry?, saving: String?,
    onSave: (TvArchiveEntry) -> Unit, onDiscard: (String) -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (state.temporary) "Transmissão concluída" else "Conversão concluída", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("${tvDurationLabel(state.encodedMs)} de vídeo · ${tvTransportLabel(state.transport)}")
            state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (entry != null) TvArchiveActions(entry, saving, onSave, onDiscard)
            if (entry?.status == TvArchiveStatus.Pending) {
                Text("Escolha a pasta e o nome ao tocar em Salvar em…. Você também pode salvar pelo Histórico.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun TvHistoryScreen(
    history: TvArchiveState, onSave: (TvArchiveEntry) -> Unit, onDiscard: (String) -> Unit,
    onOpen: (TvArchiveEntry) -> Unit, onShare: (TvArchiveEntry) -> Unit,
    onDeleteSaved: (TvArchiveEntry) -> Unit, onAuthorize: (TvArchiveEntry) -> Unit, onRemoveRecord: (String) -> Unit
) {
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Histórico de conversões", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(if (history.entries.isEmpty()) "As conversões concluídas aparecem aqui."
                else "Gerencie os vídeos convertidos e os registros do histórico.",
                modifier = Modifier.padding(top = 4.dp))
        }
        items(history.entries, key = { it.id }) { entry ->
            Card {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${tvTransportLabel(entry.transport)} · ${tvDurationLabel(entry.duration)} · ${format.format(Date(entry.time))}",
                        style = MaterialTheme.typography.bodySmall)
                    if (history.deleting == entry.id) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Excluindo arquivo…")
                    } else {
                        TvArchiveActions(entry, history.saving, onSave, onDiscard)
                        if (entry.status == TvArchiveStatus.Saved && entry.savedUri != null) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onOpen(entry) }) { Text("Abrir") }
                                OutlinedButton(onClick = { onShare(entry) }) { Text("Compartilhar") }
                                OutlinedButton(enabled = history.saving == null && history.deleting == null,
                                    onClick = { onDeleteSaved(entry) }) { Text("Excluir arquivo") }
                                TextButton(onClick = { onAuthorize(entry) }) { Text("Autorizar arquivo") }
                            }
                        }
                        if (entry.status != TvArchiveStatus.Pending) TextButton(
                            onClick = { onRemoveRecord(entry.id) }
                        ) { Text("Remover do histórico") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvArchiveActions(
    entry: TvArchiveEntry, saving: String?, onSave: (TvArchiveEntry) -> Unit, onDiscard: (String) -> Unit
) {
    when {
        saving == entry.id -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Salvando o arquivo…")
        }
        entry.status == TvArchiveStatus.Pending -> {
            Text("Pendente · cópia no celular", style = MaterialTheme.typography.labelMedium)
            if (entry.browserSubtitles) Text("A legenda exibida no navegador não acompanha o arquivo salvo.",
                style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(enabled = saving == null, onClick = { onSave(entry) }) { Text("Salvar em… (${entry.container.label})") }
                OutlinedButton(onClick = { onDiscard(entry.id) }) { Text("Excluir conversão") }
            }
        }
        entry.status == TvArchiveStatus.Saved -> Text("${entry.container.label} salvo", style = MaterialTheme.typography.labelMedium)
        else -> Text("Conversão excluída", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun TvComparison(media: TvMedia, opts: TvOptions) {
    val original = opts.profile == TvProfile.Original
    val copyVideo = opts.profile == TvProfile.CopyVideo
    val track = opts.audioTrack
    val inputTrack = if (original) media.audio.firstOrNull() else track ?: media.audio.firstOrNull()
    val inputAudio = inputTrack?.let {
        listOfNotNull(it.codec.uppercase(Locale.ROOT), it.channels?.let { n -> "$n canais" },
            it.bitrateBps?.let(::tvRate)).joinToString(" · ")
    } ?: "Sem áudio"
    val fps = media.fps.takeIf { it.isFinite() && it > 0 }
    val sourceRes = (media.width to media.height).takeIf { media.width > 0 && media.height > 0 }
    val sourceVideo = videoInfo(media.videoCodec.uppercase(Locale.ROOT), sourceRes, fps, media.videoBitrateBps)
    val summary = if (original) "Arquivo original · ${tvTransportLabel(opts.transport)}" else
        if (opts.transport == TvTransport.Web) "Site local · HLS" else "DLNA ao vivo · MPEG-TS"
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Resumo antes de iniciar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(summary, style = MaterialTheme.typography.labelLarge)
            HorizontalDivider()
            Text("Antes · fonte", style = MaterialTheme.typography.titleSmall)
            Text("$sourceVideo · ${tvColorLabel(media)}")
            Text("Áudio: $inputAudio")
            Text("Legendas: ${media.subtitles.size} faixa(s) embutida(s)")
            HorizontalDivider()
            Text("Depois · transmissão", style = MaterialTheme.typography.titleSmall)
            if (original) Text("Vídeo, áudio e legendas originais. O suporte depende da TV.")
            else {
                val bitrate = if (copyVideo) media.videoBitrateBps else tvTargetBitrate(media, opts)
                val codec = if (copyVideo) media.videoCodec.uppercase(Locale.ROOT) else "H.264"
                Text(videoInfo(codec, tvTargetResolution(media, opts), tvOutputFps(media, opts), bitrate))
                if (copyVideo) Text("Vídeo copiado · ${tvColorLabel(media)}")
                else {
                    Text("Saída recodificada: 8 bits.")
                    if (opts.maxFps == 0) Text("Cadência da fonte, sem forçar FPS.")
                }
                if (!copyVideo && media.hdrTransfer != null) Text("Cores da saída: SDR (BT.709)")
                Text("Ao vivo: " + if (track == null) "Sem áudio" else "AAC estéreo · ${opts.audioKbps.coerceAtMost(320)} kb/s")
                if (!opts.keepRecording) Text("Só transmitir · trechos temporários até encerrar; sem histórico.")
                if (opts.keepRecording) {
                Text("Arquivo: ${opts.container.label}")
                val outputAudioRate = when {
                    track == null -> 0L
                    tvCopySourceAudio(opts) -> track.bitrateBps
                    tvAudioEncoder(opts) == "flac" -> null
                    opts.keepAudioBitrate -> track.bitrateBps
                    else -> opts.audioKbps * 1_000L
                }
                if (media.durationMs > 0 && outputAudioRate != null && bitrate != null) {
                    val bytes = (bitrate + outputAudioRate).toDouble() * media.durationMs / 8_000.0
                    Text(String.format(Locale.getDefault(), "Tamanho estimado: %.0f MB · pode variar", bytes / 1_000_000.0),
                        style = MaterialTheme.typography.bodySmall)
                }
                if (track != null) {
                    val copy = tvCopySourceAudio(opts)
                    val format = if (opts.audioFormat == TvAudioFormat.Source) track.codec.uppercase(Locale.ROOT) else opts.audioFormat.label
                    val channels = if (opts.audioChannels == 0) track.channels else opts.audioChannels
                    val rate = if (copy) "original sem recodificar" else if (tvAudioEncoder(opts) == "flac") "sem perda"
                        else if (opts.keepAudioBitrate && track.bitrateBps != null) "${tvRate(track.bitrateBps)} (alvo)"
                        else "${opts.audioKbps} kb/s (alvo)"
                    Text("Áudio salvo: $format · ${channels ?: "?"} canais · $rate")
                }
                }
                Text("Legenda: " + when {
                    opts.subtitleInBrowser -> "No navegador (WebVTT)"
                    opts.progressiveCaptions -> "Gravada aos poucos (texto simples)"
                    opts.subtitle != null || opts.sidecar != null -> "Gravada na imagem"
                    else -> "Nenhuma"
                })
                Text(if (opts.keepSourceBitrate) "O bitrate da fonte é o alvo do encoder. A taxa final pode variar."
                    else if (copyVideo) "O ritmo e os dados de cor vêm da faixa de vídeo original."
                    else "Resolução e bitrate são estimativas da saída.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

internal fun tvRate(bps: Long): String = if (bps >= 1_000_000)
    String.format(Locale.getDefault(), "%.2f Mb/s", bps / 1_000_000.0)
else String.format(Locale.getDefault(), "%.0f kb/s", bps / 1_000.0)

private fun videoInfo(codec: String, dimensions: Pair<Int, Int>?, fps: Double?, bitrate: Long?) =
    listOfNotNull(codec, dimensions?.let { "${it.first} × ${it.second}" },
        fps?.let { String.format(Locale.getDefault(), "%.3f fps", it) },
        bitrate?.let(::tvRate) ?: "bitrate não informado").joinToString(" · ")

private fun tvTransportLabel(mode: TvTransport) = if (mode == TvTransport.Dlna) "DLNA" else "Site local"
