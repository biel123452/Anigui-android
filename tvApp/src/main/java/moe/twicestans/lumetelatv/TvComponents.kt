package moe.twicestans.lumetelatv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.twicestans.anigui.android.ui.LocalAniDark
import moe.twicestans.anigui.android.ui.RetroWaitAnimation

@Composable
internal fun TvButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true,
                      selected: Boolean = false, compact: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.045f else 1f, label = "foco TV")
    Button(onClick = onClick, enabled = enabled,
        modifier = modifier.heightIn(min = if (compact) 36.dp else 44.dp).zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale; shadowElevation = if (focused) 9.dp.toPx() else 0f },
        interactionSource = source, shape = RoundedCornerShape(14.dp),
        border = BorderStroke(2.dp, if (focused) Color(0xFFEAFFFA) else Color.Transparent),
        colors = ButtonDefaults.buttonColors(
            containerColor = when { focused -> MaterialTheme.colorScheme.secondary; selected -> MaterialTheme.colorScheme.primaryContainer; else -> MaterialTheme.colorScheme.surfaceContainerHigh },
            contentColor = when { focused -> MaterialTheme.colorScheme.onSecondary; selected -> MaterialTheme.colorScheme.onPrimaryContainer; else -> MaterialTheme.colorScheme.onSurface }
        ), contentPadding = PaddingValues(horizontal = 14.dp, vertical = if (compact) 3.dp else 8.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun TvScreenTitle(title: String, subtitle: String) {
    Column {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun TvJourney(modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalAniDark provides true) {
        RetroWaitAnimation(modifier = modifier, showCaption = false)
    }
}

internal data class TvChoice(val value: String, val label: String)
internal data class ChoiceDialog(val title: String, val choices: List<TvChoice>, val selected: String, val choose: (String) -> Unit)

@Composable
internal fun TvChoiceDialog(dialog: ChoiceDialog, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    AlertDialog(onDismissRequest = onClose, title = { Text(dialog.title) }, text = {
        LazyColumn(Modifier.widthIn(min = 260.dp, max = 480.dp).heightIn(max = 240.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(dialog.choices) { index, choice ->
                if (index == 0) LaunchedEffect(dialog) { withFrameNanos { }; first.requestFocus() }
                TvButton(choice.label, Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(first) else Modifier),
                    selected = choice.value == dialog.selected) { dialog.choose(choice.value); onClose() }
            }
        }
    }, confirmButton = { TextButton(onClick = onClose) { Text("Cancelar") } })
}

@Composable
internal fun JourneySettings(enabled: Boolean, onEnabled: (Boolean) -> Unit, onClose: () -> Unit) {
    var preview by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    val previewFocus = remember { FocusRequester() }
    AlertDialog(onDismissRequest = onClose, title = { Text("Ajustes da TV") }, text = {
        Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (enabled && preview) {
                LaunchedEffect(Unit) { withFrameNanos { }; previewFocus.requestFocus() }
                TvJourney(Modifier.widthIn(max = 320.dp))
                TvButton("Fechar demonstração", Modifier.focusRequester(previewFocus)) { preview = false }
            } else {
                LaunchedEffect(Unit) { withFrameNanos { }; focus.requestFocus() }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(if (focused) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .focusRequester(focus).toggleable(value = enabled, onValueChange = onEnabled, role = Role.Switch,
                        interactionSource = interaction, indication = LocalIndication.current).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Jornada pixelada", fontWeight = FontWeight.Bold)
                        Text("Exibir enquanto o vídeo é preparado.", style = MaterialTheme.typography.bodyMedium)
                    }
                    Switch(checked = enabled, onCheckedChange = null)
                }
                TvButton("Experimentar jornada", enabled = enabled) { preview = true }
            }
        }
    }, confirmButton = { TextButton(onClick = onClose) { Text("Concluído") } })
}
