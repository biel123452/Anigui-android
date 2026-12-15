package moe.twicestans.anigui.android.ui

import kotlin.random.Random

internal enum class JourneyWeather(val rain: Float) {
    CLEAR(0f), CLOUDY(0f), RAIN(.48f), STORM(1f), SUNSET(0f)
}

internal data class WeatherSnapshot(
    val previous: JourneyWeather,
    val current: JourneyWeather,
    val blend: Float,
    val rain: Float,
    val umbrella: Float,
    val lightning: Float,
    val clockMs: Long,
)

/** Weather transitions and umbrella movement continue independently of scenery motion. */
internal class WeatherSystem(seed: Int, private val automatic: Boolean = true) {
    private val random = Random(seed)
    private var previous = JourneyWeather.CLEAR
    private var current = JourneyWeather.CLEAR
    private var transitionMs = 7_000L
    private var untilChange = random.nextLong(35_000, 75_001)
    private var clockMs = 0L
    private var umbrella = 0f
    private var pending: JourneyWeather? = null

    fun request(next: JourneyWeather) {
        if (next == current) { pending = null; return }
        if (transitionMs < 7_000) { pending = next; return }
        previous = current
        current = next
        transitionMs = 0
        untilChange = random.nextLong(35_000, 75_001)
    }

    fun advance(deltaMs: Long, onFoot: Boolean): WeatherSnapshot {
        require(deltaMs >= 0)
        var remaining = deltaMs
        while (remaining > 0) {
            val untilTransition = if (pending != null && transitionMs < 7_000) 7_000 - transitionMs else Long.MAX_VALUE
            val step = minOf(remaining, if (automatic) untilChange else Long.MAX_VALUE, untilTransition)
            clockMs += step
            transitionMs = (transitionMs + step).coerceAtMost(7_000)
            val mix = transitionMs / 7_000f
            val rain = previous.rain * (1 - mix) + current.rain * mix
            val target = if (onFoot && rain > .12f) 1f else 0f
            val movement = step / 800f
            umbrella = if (target > umbrella) (umbrella + movement).coerceAtMost(target)
                else (umbrella - movement).coerceAtLeast(target)
            remaining -= step
            if (transitionMs == 7_000L && pending != null) {
                val next = requireNotNull(pending)
                pending = null
                request(next)
            }
            if (automatic) {
                untilChange -= step
                if (untilChange == 0L) {
                    val choices = JourneyWeather.entries.filter { it != current }
                    request(choices[random.nextInt(choices.size)])
                }
            }
        }
        return snapshot()
    }

    fun snapshot(): WeatherSnapshot {
        val mix = transitionMs / 7_000f
        val rain = previous.rain * (1 - mix) + current.rain * mix
        val storm = (if (previous == JourneyWeather.STORM) 1 - mix else 0f) +
            (if (current == JourneyWeather.STORM) mix else 0f)
        val beat = clockMs % 11_000
        val flash = if (beat in 120..220 || beat in 340..400) storm else 0f
        return WeatherSnapshot(previous, current, mix, rain, umbrella, flash, clockMs)
    }
}
