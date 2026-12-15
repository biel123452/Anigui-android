package moe.twicestans.anigui.android.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.twicestans.anigui.android.data.AniService
import moe.twicestans.anigui.android.data.DebridTokenStore
import moe.twicestans.anigui.android.tv.TvPairing

@Composable
internal fun PairTvControls(session: String) {
    if (session.isBlank()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var show by remember(session) { mutableStateOf(false) }
    var code by remember(session) { mutableStateOf<String?>(null) }
    var includeLibrary by remember(session) { mutableStateOf(true) }
    var busy by remember(session) { mutableStateOf(false) }
    var error by remember(session) { mutableStateOf<String?>(null) }
    var hasPair by remember(session) { mutableStateOf(false) }
    var confirmRevoke by remember(session) { mutableStateOf(false) }
    LaunchedEffect(session) {
        while (true) {
            hasPair = withContext(Dispatchers.IO) { DebridTokenStore(context).readTvKey() != null }
            delay(2500)
        }
    }
    LaunchedEffect(code) { if (code != null) { delay(300_000); code = null; error = "O código expirou." } }
    DisposableEffect(session) { onDispose { TvPairing.cancel(session) } }
    fun close() { TvPairing.cancel(session); show = false; code = null; error = null }
    OutlinedButton(onClick = { show = true }) { Text("Parear aplicativo da TV") }
    if (hasPair) TextButton(onClick = { confirmRevoke = true }) { Text("Desvincular conversão híbrida") }
    if (confirmRevoke) AlertDialog(onDismissRequest = { confirmRevoke = false },
        title = { Text("Desvincular esta TV do celular?") },
        text = { Text("Isso impede novas conversões híbridas. Para apagar o login e o Torrentio guardados na TV, use Esquecer pareamento na própria TV.") },
        confirmButton = { TextButton(onClick = {
            confirmRevoke = false
            scope.launch { withContext(Dispatchers.IO) { DebridTokenStore(context).clearTvKey() }; hasPair = false }
        }) { Text("Desvincular") } },
        dismissButton = { TextButton(onClick = { confirmRevoke = false }) { Text("Cancelar") } })
    if (show) AlertDialog(onDismissRequest = { if (!busy) close() },
        title = { Text("Parear LumeTela TV") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (code == null) {
                    Text("A TV recebe as configurações do Torrentio deste celular, quando houver. Para o Acervo, confirme o Discord uma vez para criar uma sessão própria da TV.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Checkbox(includeLibrary, { includeLibrary = it }, enabled = !busy)
                        Text("Autorizar o Acervo na TV")
                    }
                    if (busy) CircularProgressIndicator()
                } else {
                    Text("Na TV, abra Ajustes → Modos e pareamento. Use este código uma vez, nos próximos cinco minutos.")
                    SelectionContainer { Text(code.orEmpty().chunked(8).joinToString("-"), style = MaterialTheme.typography.titleMedium) }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (code == null) TextButton(enabled = !busy, onClick = {
                busy = true; error = null
                scope.launch {
                    try {
                        val raw = if (includeLibrary) AniService(context).login(saveOnDevice = false) { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.raw else null
                        val config = withContext(Dispatchers.IO) { DebridTokenStore(context).readTorrentio() }
                        code = TvPairing.offer(session, raw, config)
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Não foi possível criar o código. Autorize o Acervo ou configure o Torrentio." }
                    finally { busy = false }
                }
            }) { Text("Gerar código") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = ::close) { Text("Fechar") } })
}
