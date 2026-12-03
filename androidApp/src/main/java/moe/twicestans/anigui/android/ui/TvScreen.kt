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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.twicestans.anigui.android.tv.*
import kotlin.math.roundToInt

@Composable
internal fun TvScreen(
    state: TvState, onPick: (String, String) -> Unit, onTestCloud: () -> Unit, onStop: () -> Unit
) {
    val context = LocalContext.current
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPick("Vídeo do celular", uri.toString())
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ANIGUI NA REDE LOCAL", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                Text("Estúdio de TV", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text("Assista no celular ou prepare o vídeo para a TV pelo navegador no mesmo Wi-Fi.",
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        if (state.phase in setOf(TvPhase.Idle, TvPhase.Error)) {
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { videoPicker.launch(arrayOf("video/*", "application/octet-stream")) }) {
                Text("Selecionar vídeo no celular")
            }
            OutlinedButton(onClick = onTestCloud) { Text("Testar com vídeo da nuvem") }
            Text("O teste usa um vídeo público, sem precisar entrar no Acervo.", style = MaterialTheme.typography.bodySmall)
            Text("Também dá para enviar um título do Acervo, Downloads ou Player.")
        } else {
            Text(state.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            when (state.phase) {
                TvPhase.Preparing -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(state.message ?: "Lendo as faixas e o formato do vídeo…")
                }
                TvPhase.Configure -> state.media?.let { media -> TvConfiguration(media) }
                else -> {
                    state.url?.let { url ->
                        Card {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Abra este link na TV", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                SelectionContainer { Text(url, color = MaterialTheme.colorScheme.primary) }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = {
                                        context.getSystemService(ClipboardManager::class.java)
                                            .setPrimaryClip(ClipData.newPlainText("AniGUI TV", url))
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
                        TvPhase.Encoding -> {
                            val duration = state.media?.durationMs ?: 0
                            if (duration > 0) LinearProgressIndicator(
                                progress = { (state.encodedMs.toFloat() / duration).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            ) else LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(if (state.hasHls) "Trechos disponíveis enquanto o celular converte."
                                else state.message ?: "Preparando os primeiros segundos…")
                            if (duration > 0) Text("${tvTime(state.encodedMs)} de ${tvTime(duration)}")
                        }
                        TvPhase.Original -> Text("Enviando o arquivo original. A TV ainda precisa aceitar seu codec e suas legendas.")
                        TvPhase.Finalizing -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("A transmissão está pronta. Montando a cópia MP4.")
                        }
                        TvPhase.Ready -> Text(state.message ?: "Conversão concluída · ${tvDurationLabel(state.encodedMs)}" +
                            if (state.hasMp4) " · MP4 disponível." else ".")
                        TvPhase.Incomplete -> Text(state.message.orEmpty(), color = MaterialTheme.colorScheme.error)
                        else -> Unit
                    }
                }
            }
            OutlinedButton(onClick = onStop) { Text(if (state.phase == TvPhase.Configure) "Voltar" else "Encerrar sessão de TV") }
        }
    }
}

@Composable
private fun TvConfiguration(media: TvMedia) {
    var profile by rememberSaveable { mutableStateOf(TvProfile.Balanced) }
    var height by rememberSaveable { mutableIntStateOf(1080) }
    var mbps by rememberSaveable { mutableFloatStateOf(5.5f) }
    var fps by rememberSaveable { mutableIntStateOf(30) }
    var audioRate by rememberSaveable { mutableIntStateOf(160) }
    var audio by rememberSaveable { mutableStateOf(media.audio.firstOrNull()?.index) }
    var subtitle by rememberSaveable { mutableStateOf<Int?>(null) }
    var sidecar by rememberSaveable { mutableStateOf<String?>(null) }
    var subtitleInBrowser by rememberSaveable { mutableStateOf(false) }
    val selectedTrack = media.subtitles.find { it.index == subtitle }
    val canUseBrowser = sidecar == null && selectedTrack?.canBurn == true && !selectedTrack.isBitmap
    var mp4 by rememberSaveable { mutableStateOf(true) }
    var started by rememberSaveable { mutableStateOf(false) }
    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            sidecar = uri.toString()
            subtitle = null
        }
    }
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Qualidade na TV", style = MaterialTheme.typography.titleMedium)
            val fpsLabel = media.fps.takeIf { it.isFinite() && it > 0 }
                ?.let { " · ${String.format(java.util.Locale.getDefault(), "%.1f", it)} fps" }.orEmpty()
            Text("Fonte: ${media.width} × ${media.height}$fpsLabel")
            ChoiceRow(TvProfile.entries.map { it to it.label }, profile) { profile = it }
            if (profile == TvProfile.Original) {
                Text("Preserva os bytes do arquivo. Para gravar uma legenda na imagem, selecione um perfil de conversão.")
            } else {
                if (profile == TvProfile.Custom) {
                    Text("Resolução máxima")
                    ChoiceRow(listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 1440 to "1440p", 2160 to "2160p", 0 to "Fonte"), height) { height = it }
                    Text("Taxa de vídeo: ${String.format(java.util.Locale.getDefault(), "%.1f", mbps)} Mb/s")
                    Slider(value = mbps, onValueChange = { mbps = it }, valueRange = 0.5f..35f, steps = 68,
                        modifier = Modifier.fillMaxWidth())
                    Text("Limite de quadros")
                    ChoiceRow(listOf(24, 30, 60).map { it to "$it fps" }, fps) { fps = it }
                    Text("Taxa do áudio")
                    ChoiceRow(listOf(96, 128, 160, 192, 256, 320).map { it to "$it kb/s" }, audioRate) { audioRate = it }
                } else {
                    Text("H.264 + AAC estéreo · até ${profile.maxFps} fps · ${profile.bitrate / 1000f} Mb/s de vídeo")
                }
                Text("Ao gravar uma legenda, o vídeo é recodificado. Desempenho e resolução máxima dependem do celular.")
            }
        }
    }
    if (profile != TvProfile.Original) {
        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Áudio e legenda", style = MaterialTheme.typography.titleMedium)
                val audioTrack = media.audio.find { it.index == audio }
                val textTrack = selectedTrack
                OptionMenu("Áudio: ${audioTrack?.label ?: "sem áudio"}",
                    listOf(null to "Sem áudio") + media.audio.map { it.index to it.label }) { audio = it }
                OptionMenu("Legenda: ${if (sidecar != null) "arquivo escolhido" else textTrack?.label ?: "nenhuma"}",
                    listOf(null to "Nenhuma") + media.subtitles.filter { it.canBurn }.map { it.index to it.label }) {
                    subtitle = it
                    sidecar = null
                }
                if (canUseBrowser) {
                    Text("Como mostrar a legenda", style = MaterialTheme.typography.titleSmall)
                    ChoiceRow(listOf(false to "Gravar na imagem", true to "Legenda na TV"), subtitleInBrowser) {
                        subtitleInBrowser = it
                    }
                    Text(if (subtitleInBrowser)
                        "Modo rápido: o player da TV mostra o texto conforme recebe o vídeo. Efeitos ASS podem se perder."
                    else "Mantém os efeitos ASS. Para começar mais cedo, escolha Legenda na TV.",
                        style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = { subtitlePicker.launch(arrayOf("*/*")) }) { Text("Usar arquivo ASS, SSA, SRT ou VTT") }
                if (media.subtitles.any { !it.canBurn }) {
                    Text("Algumas faixas deste vídeo têm formato não suportado para gravar na imagem.", style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Gerar MP4 ao terminar")
                        Text(if (canUseBrowser && subtitleInBrowser) "O MP4 fica sem legenda. A faixa aparece na transmissão."
                            else "Pode ocupar mais espaço no celular.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = mp4, onCheckedChange = { mp4 = it })
                }
            }
        }
    }
    Button(onClick = {
        started = TvStudio.encode(TvOptions(profile, if (profile == TvProfile.Custom) height else profile.height,
            if (profile == TvProfile.Custom) (mbps * 1000).roundToInt() else profile.bitrate,
            if (profile == TvProfile.Custom) fps else profile.maxFps, if (profile == TvProfile.Custom) audioRate else 160,
            media.audio.find { it.index == audio }, selectedTrack, sidecar, mp4, canUseBrowser && subtitleInBrowser))
    }, enabled = !started, modifier = Modifier.fillMaxWidth()) {
        Text(if (profile == TvProfile.Original) "Compartilhar original" else "Iniciar transmissão")
    }
    Text("Use uma rede de confiança. Aparelhos na mesma rede podem abrir a sessão enquanto ela estiver ativa.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun tvTime(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}
