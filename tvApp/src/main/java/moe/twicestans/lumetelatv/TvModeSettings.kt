package moe.twicestans.lumetelatv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class TvPairStatus(val paired: Boolean, val acervo: Boolean, val torrentio: Boolean)
internal data class HybridAttempt(val request: String, val position: Long)

@Composable
internal fun TvSettingsMenu(onModes: () -> Unit, onJourney: () -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; first.requestFocus() }
    AlertDialog(onDismissRequest = onClose, title = { Text("Ajustes") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton("Modos e pareamento", Modifier.fillMaxWidth().focusRequester(first), onClick = onModes)
            TvButton("Jornada pixelada", Modifier.fillMaxWidth(), onClick = onJourney)
        } }, confirmButton = { TvButton("Voltar", onClick = onClose) })
}

@Composable
internal fun TvModeDialog(mode: StudioMode, pairing: TvPairStatus?, client: StudioClient?, session: String,
    standalone: StandaloneStudio, onMode: (StudioMode) -> Unit, onPairChanged: () -> Unit,
    onAddress: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var forget by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos { }; first.requestFocus() }
    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text("Modos e pareamento") },
        modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth(.9f),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        text = {
            Row(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    StudioMode.entries.forEach { choice ->
                        TvButton(if (mode == choice) "${choice.label} · ativo" else choice.label,
                            Modifier.fillMaxWidth().then(if (mode == choice) Modifier.focusRequester(first) else Modifier),
                            enabled = !busy, onClick = { onMode(choice) })
                        Text(choice.description, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Configurar com o celular", style = MaterialTheme.typography.titleMedium)
                    Text("Acervo: ${if (pairing?.acervo == true) "autorizado" else "sem login"} · Torrentio: ${if (pairing?.torrentio == true) "configurado" else "sem configuração"}",
                        color = MaterialTheme.colorScheme.secondary)
                    Text("No celular: Estúdio de TV → Ativar site da TV → Parear aplicativo da TV.",
                        style = MaterialTheme.typography.bodySmall)
                    if (client != null && session.isNotBlank()) {
                        OutlinedTextField(code, { code = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Código temporário") }, enabled = !busy)
                        TvButton("Importar configuração", enabled = !busy && code.count { it.isLetterOrDigit() } == 32, onClick = {
                            busy = true; message = ""
                            scope.launch {
                                try {
                                    standalone.pair(client, session, code); code = ""; onPairChanged()
                                    message = "TV pareada. Escolha um dos três modos."
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { message = "Não foi possível parear. Confira o código ou gere outro no celular." }
                                finally { busy = false }
                            }
                        })
                    } else Text("Conecte o Estúdio pelo IP para importar a configuração.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvButton("Configurar IP", enabled = !busy, onClick = onAddress)
                        if (pairing?.paired == true) TvButton("Esquecer", enabled = !busy, onClick = { forget = true })
                    }
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }, confirmButton = { TvButton("Voltar", enabled = !busy, onClick = onClose) })
    if (forget) AlertDialog(onDismissRequest = { forget = false }, title = { Text("Esquecer pareamento?") },
        text = { Text("A sessão do Acervo e a configuração do Torrentio serão removidas desta TV.") },
        confirmButton = { TvButton("Esquecer", onClick = {
            forget = false; busy = true
            scope.launch {
                try { standalone.forget(); onPairChanged(); message = "Configuração removida desta TV." }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { message = "Não foi possível apagar a configuração." }
                finally { busy = false }
            }
        }) }, dismissButton = { TvButton("Cancelar", onClick = { forget = false }) })
}

@Composable
internal fun LocalStudioHome(mode: StudioMode, pairing: TvPairStatus?, error: String?, onSearch: () -> Unit, onSettings: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; first.requestFocus() }
    Row(Modifier.fillMaxSize().studioBackdrop().padding(horizontal = 36.dp, vertical = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(30.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1.45f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("LUMETELA TV", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge)
            Text("O que vamos assistir?", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text(mode.description)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                TvButton("Buscar vídeos", Modifier.focusRequester(first), onClick = onSearch)
                TvButton("Ajustes", onClick = onSettings)
            }
        }
        PairingPanel(mode.label,
            if (pairing?.paired == true)
                "Acervo: ${if (pairing.acervo) "autorizado" else "sem login"} · Torrentio: ${if (pairing.torrentio) "configurado" else "sem configuração"}"
            else "Pareie com o celular em Ajustes para trazer o Acervo e o Torrentio.",
            "", Modifier.weight(1f))
    }
}
