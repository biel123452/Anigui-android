package moe.twicestans.anigui.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.roundToInt

private fun tint(weather: JourneyWeather): Color = when (weather) {
    JourneyWeather.CLEAR -> Color.Transparent
    JourneyWeather.CLOUDY -> Color(0x335C687B)
    JourneyWeather.RAIN -> Color(0x4443566F)
    JourneyWeather.STORM -> Color(0x77515A76)
    JourneyWeather.SUNSET -> Color(0x33EC8C6A)
}

internal fun DrawScope.drawWeatherTint(weather: WeatherSnapshot) {
    val a = tint(weather.previous)
    val b = tint(weather.current)
    drawRect(a.copy(alpha = a.alpha * (1 - weather.blend)), size = Size(308f, 132f))
    drawRect(b.copy(alpha = b.alpha * weather.blend), size = Size(308f, 132f))
    if (weather.lightning > 0f) {
        drawRect(Color.White.copy(alpha = .24f * weather.lightning), size = Size(308f, 132f))
        val x = 155f + ((weather.clockMs / 11_000) % 4) * 24
        val bolt = Color(0xFFFFF2D1).copy(alpha = .95f * weather.lightning)
        val points = listOf(Offset(x, 0f), Offset(x - 5, 11f), Offset(x + 2, 12f),
            Offset(x - 6, 27f), Offset(x - 2, 27f), Offset(x - 15, 45f))
        points.zipWithNext { a1, b1 -> drawLine(bolt, a1, b1, strokeWidth = 1f) }
        drawLine(bolt, Offset(x - 5, 11f), Offset(x - 14, 19f), strokeWidth = 1f)
        drawLine(bolt, Offset(x - 14, 19f), Offset(x - 17, 26f), strokeWidth = 1f)
        drawLine(bolt, Offset(x - 6, 27f), Offset(x + 4, 34f), strokeWidth = 1f)
    }
}

internal fun DrawScope.drawRain(weather: WeatherSnapshot) {
    if (weather.rain <= .01f) return
    val count = (50 * weather.rain).roundToInt()
    val color = Color(0xFFCEECF1).copy(alpha = .58f * weather.rain)
    val t = weather.clockMs
    for (i in 0 until count) {
        val y = ((i * 43L + t / 16) % 127).toFloat()
        val x = ((i * 73L + t / 55) % 320 - 8).toFloat()
        drawLine(color, Offset(x, y), Offset(x - 2, y + 4), strokeWidth = 1f)
        if (y > 120) drawLine(color, Offset(x - 2, 127f), Offset(x + 1, 127f), strokeWidth = 1f)
    }
}

internal fun DrawScope.drawUmbrella(openness: Float, walkerX: Int) {
    if (openness <= .02f) return
    val x = walkerX + 9f
    val frame = (openness * 5).toInt().coerceIn(0, 4)
    val hand = RetroWalkerY + 18f
    val y = RetroWalkerY + listOf(13f, 6f, -2f, -5f, -5f)[frame]
    val span = listOf(0, 0, 3, 7, 10)[frame]
    drawLine(Color(0xFF5A383D), Offset(x, y), Offset(x + 1, hand), strokeWidth = 1f)
    if (span == 0) {
        drawRect(Color(0xFFB84B54), Offset(x - 1, y), Size(2f, 5f))
        return
    }
    for (i in -span..span) {
        val height = (4 * (1f - kotlin.math.abs(i).toFloat() / (span + 1))).roundToInt()
        drawRect(Color(0xFFB84B54), Offset(x + i, y - height), Size(1f, (height + 2).toFloat()))
    }
    drawLine(Color(0xFFFFB8A4), Offset(x - span, y + 2), Offset(x + span, y + 2), strokeWidth = 1f)
}
