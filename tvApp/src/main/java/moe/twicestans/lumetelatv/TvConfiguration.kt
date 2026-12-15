package moe.twicestans.lumetelatv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp

@Composable
internal fun TvConfigurationScreen(status: StudioStatus, busy: Boolean, error: String?, onBack: () -> Unit,
                                   onStart: (StudioOptions) -> Unit) {
    val config = status.configuration ?: return
    var value by remember(status.session) { mutableStateOf(defaultStudioOptions(config)) }
    var bitrate by remember(status.session) { mutableStateOf(value.bitrate.toString()) }
    var dialog by remember(status.session) { mutableStateOf<ChoiceDialog?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(status.session) { withFrameNanos { }; first.requestFocus() }
    LaunchedEffect(busy, error) { if (!busy && error != null) { withFrameNanos { }; first.requestFocus() } }
    BackHandler(enabled = dialog == null, onBack = onBack)
    fun choices(vararg pairs: Pair<String, String>) = pairs.map { TvChoice(it.first, it.second) }
    fun choose(title: String, list: List<TvChoice>, selected: String, set: (String) -> Unit) {
        dialog = ChoiceDialog(title, list, selected, set)
    }
    val profiles = choices("Light" to "Leve · 720p", "Balanced" to "Equilibrado · 1080p", "Detail" to "Alta qualidade", "Custom" to "Personalizado") +
        (if (config.canCopy) choices("CopyVideo" to "Preservar vídeo") else emptyList()) + choices("Original" to "Original")
    val heights = choices("0" to "Igual à fonte", "480" to "480p", "720" to "720p", "1080" to "1080p", "1440" to "1440p", "2160" to "2160p")
    val frames = choices("0" to "Igual à fonte", "24" to "Até 24 fps", "30" to "Até 30 fps", "60" to "Até 60 fps")
    val audio = listOf(TvChoice("-1", "Sem áudio")) + config.audio.map { TvChoice(it.id.toString(), it.label) }
    val subs = listOf(TvChoice("-1", "Nenhuma")) + config.subtitles.map { TvChoice(it.id.toString(), it.label) }
    val bitmapSubtitle = config.subtitles.firstOrNull { it.id == value.subtitle }?.bitmap == true
    val captions = if (bitmapSubtitle) choices("burn" to "Gravar na imagem")
        else choices("browser" to "Legenda na TV", "burn" to "Gravar na imagem", "progressive" to "Gravar aos poucos")
    val formats = choices("Aac" to "AAC", "Ac3" to "AC-3", "Flac" to "FLAC", "Source" to "Igual à fonte")
    val channels = choices("0" to "Igual à fonte", "1" to "Mono", "2" to "Estéreo", "6" to "5.1", "8" to "7.1")
    val rates = listOf(96,128,160,192,224,256,320,384,448,512,576,640).map { TvChoice(it.toString(), "$it kb/s") }
    val containers = choices("Mp4" to "MP4", "Mkv" to "MKV", "Ts" to "MPEG-TS")
    fun label(list: List<TvChoice>, selected: Any) = list.firstOrNull { it.value == selected.toString() }?.label ?: selected.toString()
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TvScreenTitle("Preparar transmissão", status.title)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TvButton("Qualidade: ${label(profiles, value.profile)}", Modifier.weight(1f).focusRequester(first)) {
                    choose("Qualidade", profiles, value.profile) { value = value.copy(profile = it) }
                }
                TvButton("Quadros: ${label(frames, value.fps)}", Modifier.weight(1f)) {
                    choose("Quadros por segundo", frames, value.fps.toString()) { value = value.copy(fps = it.toInt()) }
                }
                TvButton("Resolução: ${label(heights, value.height)}", Modifier.weight(1f), enabled = value.profile == "Custom") {
                    choose("Resolução máxima", heights, value.height.toString()) { value = value.copy(height = it.toInt()) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TvButton("Áudio: ${label(audio, value.audio)}", Modifier.weight(1f)) {
                    choose("Faixa de áudio", audio, value.audio.toString()) { value = value.copy(audio = it.toInt()) }
                }
                TvButton("Legenda: ${label(subs, value.subtitle)}", Modifier.weight(1f)) {
                    choose("Faixa de legenda", subs, value.subtitle.toString()) {
                        val id = it.toInt()
                        value = value.copy(subtitle = id, captionMode = if (config.subtitles.firstOrNull { sub -> sub.id == id }?.bitmap == true) "burn" else value.captionMode)
                    }
                }
                TvButton("Modo: ${label(captions, value.captionMode)}", Modifier.weight(1f), enabled = value.subtitle != -1) {
                    choose("Exibição da legenda", captions, value.captionMode) { value = value.copy(captionMode = it) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TvButton("Áudio salvo: ${label(formats, value.audioFormat)}", Modifier.weight(1f)) {
                    choose("Formato do áudio salvo", formats, value.audioFormat) { value = value.copy(audioFormat = it) }
                }
                TvButton("Canais: ${label(channels, value.channels)}", Modifier.weight(1f)) {
                    choose("Canais do áudio salvo", channels, value.channels.toString()) { value = value.copy(channels = it.toInt()) }
                }
                TvButton("Áudio: ${label(rates, value.audioRate)}", Modifier.weight(1f)) {
                    choose("Bitrate do áudio salvo", rates, value.audioRate.toString()) { value = value.copy(audioRate = it.toInt()) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TvButton("Arquivo: ${label(containers, value.container)}", Modifier.weight(1f)) {
                    choose("Formato do arquivo salvo", containers, value.container) { value = value.copy(container = it) }
                }
                TvButton("Vídeo da fonte: ${if (value.sourceBitrate) "Sim" else "Não"}", Modifier.weight(1f), enabled = config.hasVideoRate) {
                    value = value.copy(sourceBitrate = !value.sourceBitrate)
                }
                TvButton("Áudio da fonte: ${if (value.sourceAudio) "Sim" else "Não"}", Modifier.weight(1f)) {
                    value = value.copy(sourceAudio = !value.sourceAudio)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TvButton("Guardar: ${if (value.keep) "Sim" else "Não"}", Modifier.weight(1f)) { value = value.copy(keep = !value.keep) }
                TvButton("MP4 no site: ${if (value.mp4) "Sim" else "Não"}", Modifier.weight(1f)) { value = value.copy(mp4 = !value.mp4) }
                OutlinedTextField(bitrate, { bitrate = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f),
                    enabled = value.profile == "Custom", singleLine = true, label = { Text("Vídeo kb/s") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Text("O áudio ao vivo é AAC estéreo. Os formatos de áudio e arquivo valem para a conversão salva.", style = MaterialTheme.typography.bodySmall)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvButton("Iniciar transmissão", enabled = !busy && (bitrate.toIntOrNull() ?: 0) in 500..35000) {
                onStart(value.copy(bitrate = bitrate.toInt()))
            }
            TvButton("Voltar", enabled = !busy, onClick = onBack)
        }
    }
    dialog?.let { TvChoiceDialog(it) { dialog = null } }
}
