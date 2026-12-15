@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    var advanced by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var demo by rememberSaveable { mutableStateOf(false) }
    val feedback = LocalHapticFeedback.current
    val activeTheme = themeChoices.firstOrNull { it.first == theme }?.second ?: "Sistema"
    val activeAccent = accents[accent]?.first ?: "Coral"
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("DO SEU JEITO", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text("Ajustes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Aparência, conforto e conexões em um só lugar.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        SettingsCard("Sua aparência") {
            Text("Prévia · $activeTheme · $activeAccent", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(38.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center) { Text("▶", color = MaterialTheme.colorScheme.onPrimary) }
                    Column {
                        Text("LumeTela", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("Sua próxima sessão", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text("Tema", style = MaterialTheme.typography.titleSmall)
            ChoiceRow(themeChoices, theme, onTheme)
            Text("Sistema acompanha o aparelho. AMOLED usa fundo preto.", style = MaterialTheme.typography.bodySmall)
            Text("Cor de destaque", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                accents.forEach { (key, value) ->
                    FilterChip(selected = accent == key, onClick = { onAccent(key) },
                        leadingIcon = { Box(Modifier.size(14.dp).clip(CircleShape).background(value.second)) },
                        label = { Text(value.first) })
                }
            }
            TextButton(onClick = { onTheme("system"); onAccent("coral") }) { Text("Restaurar aparência padrão") }
        }
        SettingsCard("Conforto") {
            SettingSwitch("Feedback tátil", "Vibra em ações compatíveis, conforme os ajustes do aparelho.", haptics) {
                onHaptics(it); hapticTested = false
            }
            OutlinedButton(enabled = haptics, onClick = {
                feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                hapticTested = true
            }) { Text("Testar vibração") }
            if (hapticTested) Text("Pulso solicitado ao aparelho.", style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            SettingSwitch("Modo econômico", "Reduz efeitos e animações e atualiza downloads com menos frequência.", eco, onEco)
        }
        SettingsCard("Jornada pixelada") {
            Text("Veja os cenários e a caminhada que aparecem durante downloads e transmissões.",
                style = MaterialTheme.typography.bodySmall)
            FilledTonalButton(onClick = { demo = true }) { Text("Ver demonstração") }
        }
        SettingsCard("Conta do Acervo") {
            Text(if (signedIn) "Discord conectado neste aparelho." else "Nenhuma sessão. Entre pelo Acervo.")
            if (signedIn) OutlinedButton(onClick = { confirm = true }) { Text("Sair da conta") }
        }
        SettingsCard("Conexão avançada") {
            Text("Ponte Rust para links do catálogo e exportação M3U.", style = MaterialTheme.typography.bodySmall)
            Text(bridgeStatus, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Ocultar conexão" else "Configurar conexão") }
            if (advanced) {
                OutlinedTextField(
                    draft, { draft = it; invalid = false }, Modifier.fillMaxWidth(), label = { Text("URL base da API") },
                    placeholder = { Text("https://servidor.exemplo/api") }, singleLine = true, isError = invalid,
                    supportingText = {
                        Text(if (invalid) "Use HTTPS, sem credenciais, parâmetros ou fragmento." else "Em branco, o catálogo usa a demonstração.")
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { invalid = !onBase(draft.trim()) }) { Text("Salvar") }
                    OutlinedButton(onClick = onTest, enabled = !testing && draft == base && base.isNotBlank()) { Text("Testar conexão") }
                }
            }
        }
    }
    if (demo) RetroDemo(onClose = { demo = false })
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Sair do LumeTela?") },
        text = { Text("A sessão local do Anitsu será apagada.") },
        confirmButton = { TextButton(onClick = { confirm = false; onSignOut() }) { Text("Sair") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } }
    )
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun SettingSwitch(label: String, summary: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = change)
    }
}
