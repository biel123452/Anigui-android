@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.twicestans.anigui.android.ui

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.random.Random

/** A manual preview; the same timeline also runs during downloads and TV sessions. */
@Composable
internal fun RetroDemo(onClose: () -> Unit) {
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var showEvents by rememberSaveable { mutableStateOf(false) }
    var lighting by rememberSaveable { mutableStateOf(JourneyLighting.APP) }
    val elapsed = rememberSaveable { mutableLongStateOf(0L) }
    val controller = remember { RetroJourneyController(Random.nextInt()) }
    val scene by remember { derivedStateOf { retroLandscape(elapsed.longValue).current } }

    fun showScene(index: Int) {
        controller.cancelEvent()
        elapsed.longValue = Math.floorMod(index, RetroSceneCount).toLong() * RetroSceneDurationMs
    }

    fun tryVehicle(vehicle: JourneyVehicle) {
        controller.cancelEvent()
        if (vehicle == JourneyVehicle.TRAIN) {
            elapsed.longValue = RetroOriginalSceneCount * RetroSceneDurationMs
            controller.seek(elapsed.longValue)
        }
        controller.requestVehicle(vehicle, atWater = vehicle == JourneyVehicle.TRAIN)
        playing = true
    }

    Dialog(
        onDismissRequest = { if (fullscreen) fullscreen = false else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window, fullscreen) {
            if (window == null) return@DisposableEffect onDispose { }
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            val oldBehavior = controller.systemBarsBehavior
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            if (fullscreen) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                controller.systemBarsBehavior = oldBehavior
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (fullscreen) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                RetroWaitAnimation(animate = playing, elapsedState = elapsed,
                    modifier = Modifier.align(Alignment.Center), showCaption = false, randomize = false,
                    controller = controller, lighting = lighting)
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = .80f)).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Cenário ${scene + 1} / $RetroSceneCount", color = Color.White,
                        modifier = Modifier.padding(start = 8.dp))
                    TextButton(onClick = { fullscreen = false }) { Text("Sair da tela cheia", color = Color.White) }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = .85f)).padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    DemoControls(scene, playing, ::showScene, { playing = !playing }, white = true)
                    DemoLighting(lighting, { lighting = it }, white = true)
                    DemoGroups(scene, ::showScene, white = true)
                }
            }
        } else {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).padding(16.dp),
                contentAlignment = Alignment.Center) {
                Card(Modifier.fillMaxWidth().widthIn(max = 720.dp)) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Demonstração da jornada", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Cenário ${scene + 1} / $RetroSceneCount · acompanhe a caminhada ou escolha outro lugar.",
                            style = MaterialTheme.typography.bodySmall)
                        RetroWaitAnimation(animate = playing, elapsedState = elapsed, randomize = false, controller = controller, lighting = lighting)
                        DemoControls(scene, playing, ::showScene, { playing = !playing }, white = false)
                        DemoLighting(lighting, { lighting = it }, white = false)
                        DemoGroups(scene, ::showScene, white = false)
                        TextButton(onClick = { showEvents = !showEvents }) {
                            Text(if (showEvents) "Ocultar eventos e clima" else "Experimentar eventos e clima")
                        }
                        if (showEvents) {
                            Text("Veículos", style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("Ônibus" to JourneyVehicle.BUS, "Conversível" to JourneyVehicle.CONVERTIBLE,
                                    "Trem na água" to JourneyVehicle.TRAIN).forEach { (label, kind) ->
                                    TextButton(onClick = { tryVehicle(kind) }) { Text(label) }
                                }
                            }
                            Text("Clima", style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("Limpo" to JourneyWeather.CLEAR, "Nublado" to JourneyWeather.CLOUDY,
                                    "Chuva" to JourneyWeather.RAIN, "Tempestade" to JourneyWeather.STORM,
                                    "Entardecer" to JourneyWeather.SUNSET).forEach { (label, weather) ->
                                    TextButton(onClick = { controller.requestWeather(weather) }) { Text(label) }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onClose) { Text("Fechar") }
                            FilledTonalButton(onClick = { fullscreen = true }) { Text("Tela cheia") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoControls(scene: Int, playing: Boolean, showScene: (Int) -> Unit, toggle: () -> Unit, white: Boolean) {
    val color = if (white) Color.White else MaterialTheme.colorScheme.primary
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
        verticalArrangement = Arrangement.Center) {
        TextButton(onClick = { showScene(scene - 1) }) { Text("Anterior", color = color) }
        Text("${scene + 1} / $RetroSceneCount", Modifier.align(Alignment.CenterVertically), color = color)
        TextButton(onClick = { showScene(scene + 1) }) { Text("Próximo", color = color) }
        TextButton(onClick = toggle) { Text(if (playing) "Pausar" else "Continuar", color = color) }
    }
}

@Composable
private fun DemoGroups(scene: Int, showScene: (Int) -> Unit, white: Boolean) {
    val color = if (white) Color.White else MaterialTheme.colorScheme.primary
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        listOf("Originais" to 0, "Anime" to 50, "Cinema" to 150, "Destaques" to 250,
            "Pop · anime" to 255, "Pop · games" to 256, "Pop · filmes" to 257).forEach { (label, start) ->
            val selected = when (start) {
                0 -> scene < 50
                50 -> scene in 50..149
                150 -> scene in 150..249
                250 -> scene in 250..254
                else -> scene >= 255 && (scene - 255) % 3 == start - 255
            }
            TextButton(onClick = { showScene(start) }) {
                Text(if (selected) "• $label" else label, color = color)
            }
        }
    }
}

@Composable
private fun DemoLighting(lighting: JourneyLighting, select: (JourneyLighting) -> Unit, white: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        JourneyLighting.entries.forEach { choice ->
            FilterChip(selected = lighting == choice, onClick = { select(choice) }, label = {
                Text(choice.label, color = if (white && lighting != choice) Color.White else Color.Unspecified)
            })
        }
    }
}
