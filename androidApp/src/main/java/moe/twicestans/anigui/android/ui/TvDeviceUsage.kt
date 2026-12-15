package moe.twicestans.anigui.android.ui

import android.os.BatteryManager
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private data class TvDeviceSample(val time: Long, val cpu: Long, val pss: Long, val battery: Int?)
private const val SampleIntervalMs = 5_000L

@Composable
internal fun TvDeviceUsage() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Ocultar uso do celular" else "Mostrar uso do celular")
    }
    if (!expanded) return
    val battery = LocalContext.current.getSystemService(BatteryManager::class.java)
    val usage by produceState<String?>(null, battery) {
        suspend fun sample() = withContext(Dispatchers.IO) {
            TvDeviceSample(SystemClock.elapsedRealtime(), Process.getElapsedCpuTime(), Debug.getPss(),
                battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 })
        }
        var previous = sample()
        while (true) {
            delay(SampleIntervalMs)
            val current = sample()
            val cpu = 100.0 * (current.cpu - previous.cpu).coerceAtLeast(0L) /
                (current.time - previous.time).coerceAtLeast(1L)
            run {
                val cpuLabel = String.format(Locale.getDefault(), "%.0f%%", cpu)
                val ram = String.format(Locale.getDefault(), "%.1f MiB", current.pss / 1024.0)
                val level = current.battery?.let { "$it%" } ?: "indisponível"
                value = "CPU do app: $cpuLabel (100% = 1 núcleo)\nRAM do app: $ram\nBateria do aparelho: $level"
            }
            previous = current
        }
    }
    Column {
        Text(usage ?: "Medindo o uso do celular…")
        Text("GPU e consumo de bateria por app não são informados pelo Android neste painel.",
            style = MaterialTheme.typography.bodySmall)
    }
}
