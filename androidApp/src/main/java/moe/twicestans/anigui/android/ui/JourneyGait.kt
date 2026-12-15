package moe.twicestans.anigui.android.ui

import kotlin.math.pow

internal const val JourneyWalkSpeed = 1.02
internal const val JourneyRunSpeed = 1.98

internal enum class JourneyGait { WALK, RUN, REST }
internal data class JourneyGaitFrame(val gait: JourneyGait, val frame: Int)

/** Uses the approved preview's 24 Hz clock and the same 7.5/6/8 second sequence. */
internal class JourneyGaitController(private val enabled: Boolean) {
    private var gait = JourneyGait.WALK
    private var age = 0.0
    private var speed = if (enabled) JourneyWalkSpeed else 1.0
    private var walkClock = 0.0
    private var runClock = 0.0

    fun resetForVehicle() {
        gait = JourneyGait.WALK
        age = 0.0
        speed = if (enabled) JourneyWalkSpeed else 1.0
    }

    val allowsVehicle: Boolean get() = gait != JourneyGait.REST

    fun snapshot(): JourneyGaitFrame = when (gait) {
        JourneyGait.WALK -> JourneyGaitFrame(gait, (walkClock / JourneyFrameMs).toInt().mod(40))
        JourneyGait.RUN -> JourneyGaitFrame(gait, (runClock / JourneyFrameMs).toInt().mod(24))
        JourneyGait.REST -> JourneyGaitFrame(gait, (age / JourneyFrameMs).toInt().coerceIn(0, 191))
    }

    /** Returns average normalized speed, including acceleration and braking. */
    fun advance(deltaMs: Double): Double {
        if (!enabled) {
            walkClock += deltaMs
            return 1.0
        }
        if (deltaMs <= 0) return speed
        var remaining = deltaMs
        var distance = 0.0
        while (remaining > 0.00001) {
            val duration = when (gait) { JourneyGait.WALK -> 7_500.0; JourneyGait.RUN -> 6_000.0; JourneyGait.REST -> 8_000.0 }
            val untilTransition = duration - age
            val step = minOf(remaining, JourneyFrameMs, untilTransition)
            val target = when (gait) { JourneyGait.WALK -> JourneyWalkSpeed; JourneyGait.RUN -> JourneyRunSpeed; JourneyGait.REST -> 0.0 }
            val next = target + (speed - target) * .9.pow(step / JourneyFrameMs)
            distance += (speed + next) * .5 * step
            speed = if (gait == JourneyGait.REST && next < .016) 0.0 else next
            age += step
            if (gait == JourneyGait.WALK) walkClock = (walkClock + step * 1.12) % (40 * JourneyFrameMs)
            if (gait == JourneyGait.RUN) runClock = (runClock + step * 1.06) % (24 * JourneyFrameMs)
            remaining -= step
            if (age >= duration - .00001) {
                gait = when (gait) { JourneyGait.WALK -> JourneyGait.RUN; JourneyGait.RUN -> JourneyGait.REST; JourneyGait.REST -> JourneyGait.WALK }
                age = 0.0
            }
        }
        return distance / deltaMs
    }
}
