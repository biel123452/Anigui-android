package moe.twicestans.anigui.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal val themeChoices = listOf("system" to "Sistema", "light" to "Claro", "dark" to "Escuro", "amoled" to "AMOLED")

@Composable
internal fun AppSettings(
    theme: String, onTheme: (String) -> Unit, accent: String, onAccent: (String) -> Unit,
    haptics: Boolean, onHaptics: (Boolean) -> Unit, eco: Boolean, onEco: (Boolean) -> Unit,
    base: String, onBase: (String) -> Boolean, bridgeStatus: String, testing: Boolean, onTest: () -> Unit,
    signedIn: Boolean, onSignOut: () -> Unit
) {
    var draft by rememberSaveable(base) { mutableStateOf(base) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var hapticTested by remember { mutableStateOf(false) }
    val feedback = LocalHapticFeedback.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Ajustes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        SettingsCard("Aparência") {
            ChoiceRow(themeChoices, theme, onTheme)
            Text("Cor de destaque")
            ChoiceRow(accents.map { it.key to it.value.first }, accent, onAccent)
        }
        SettingsCard("Toque e movimento") {
            SettingSwitch("Feedback tátil", haptics) { onHaptics(it); hapticTested = false }
            OutlinedButton(enabled = haptics, onClick = {
                feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                hapticTested = true
            }) { Text("Testar feedback tátil") }
            if (hapticTested) Text("Pulso solicitado. A vibração segue os ajustes do aparelho.", style = MaterialTheme.typography.bodySmall)
            SettingSwitch("Modo econômico", eco, onEco)
            Text("Reduz transições, efeitos de toque e atualizações em segundo plano.", style = MaterialTheme.typography.bodySmall)
        }
        SettingsCard("Ponte com servidor Rust ARM") {
            Text(bridgeStatus)
            OutlinedTextField(
                draft, { draft = it; invalid = false }, Modifier.fillMaxWidth(), label = { Text("URL base da API") },
                placeholder = { Text("https://servidor.exemplo/api") }, singleLine = true, isError = invalid,
                supportingText = {
                    Text(if (invalid) "Use HTTPS, sem credenciais, parâmetros ou fragmento." else "Deixe em branco para usar só a demonstração no catálogo.")
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { invalid = !onBase(draft.trim()) }) { Text("Salvar") }
                OutlinedButton(onClick = onTest, enabled = !testing && draft == base && base.isNotBlank()) { Text("Testar conexão") }
            }
        }
        SettingsCard("Sessão do Anitsu") {
            Text(if (signedIn) "Discord conectado. Sessão protegida pelo Android Keystore." else "Nenhuma sessão. Entre pelo Acervo.")
            if (signedIn) {
                var confirm by rememberSaveable { mutableStateOf(false) }
                OutlinedButton(onClick = { confirm = true }) { Text("Sair da conta") }
                if (confirm) AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text("Sair do AniGUI?") },
                    text = { Text("A sessão local do Anitsu será apagada.") },
                    confirmButton = { TextButton(onClick = { confirm = false; onSignOut() }) { Text("Sair") } },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } }
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = change, modifier = Modifier)
    }
}
