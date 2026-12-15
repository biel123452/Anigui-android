package moe.twicestans.anigui.android.ui

internal enum class PlayerPhase {
    WALKING, APPROACHING, BRAKING_TO_STOP, WAITING,
    ACCELERATING_VEHICLE, RIDING, BRAKING_VEHICLE, DISEMBARKING,
    VEHICLE_LEAVING, RESUMING_WALK
}

internal data class PlayerSnapshot(
    val phase: PlayerPhase,
    val vehicle: JourneyVehicle?,
    val progress: Float,
    val speed: Double,
) {
    val onFoot: Boolean get() = when (phase) {
        PlayerPhase.WALKING, PlayerPhase.APPROACHING, PlayerPhase.BRAKING_TO_STOP,
        PlayerPhase.WAITING, PlayerPhase.VEHICLE_LEAVING, PlayerPhase.RESUMING_WALK -> true
        PlayerPhase.DISEMBARKING -> true
        else -> false
    }
    val walking: Boolean get() = phase.isWalking()
    val passenger: Boolean get() = vehicle != null && !onFoot && phase != PlayerPhase.VEHICLE_LEAVING
}

internal data class PlayerMotion(val worldMs: Double, val footMs: Double)

private fun PlayerPhase.isWalking(): Boolean = when (this) {
    PlayerPhase.WALKING, PlayerPhase.APPROACHING, PlayerPhase.BRAKING_TO_STOP, PlayerPhase.RESUMING_WALK -> true
    else -> false
}

/** All changes of speed are integrated here, so a stop freezes every scenery layer. */
internal const val JourneyDepartureSpeed = 2.1

internal class PlayerStateMachine(seed: Int, private val automatic: Boolean = true) {
    private val vehicles = VehicleManager(seed)
    private var untilEvent = vehicles.nextDelayMs().toDouble()
    private var phase = PlayerPhase.WALKING
    private var vehicle: JourneyVehicle? = null
    private var phaseMs = 0.0

    fun request(kind: JourneyVehicle, atWater: Boolean): Boolean {
        if (phase != PlayerPhase.WALKING || (kind == JourneyVehicle.TRAIN && !atWater)) return false
        vehicle = kind
        phase = PlayerPhase.APPROACHING
        phaseMs = 0.0
        return true
    }

    fun cancel() {
        vehicle = null
        phase = PlayerPhase.WALKING
        phaseMs = 0.0
        untilEvent = vehicles.nextDelayMs().toDouble()
    }

    private fun duration(): Long = when (phase) {
        PlayerPhase.WALKING -> Long.MAX_VALUE
        PlayerPhase.APPROACHING -> 3_500
        PlayerPhase.BRAKING_TO_STOP -> 2_000
        PlayerPhase.WAITING -> 6_000
        PlayerPhase.ACCELERATING_VEHICLE -> 3_000
        PlayerPhase.RIDING -> requireNotNull(vehicle).travelMs
        PlayerPhase.BRAKING_VEHICLE -> 3_500
        PlayerPhase.DISEMBARKING -> 1_800
        PlayerPhase.VEHICLE_LEAVING -> 2_500
        PlayerPhase.RESUMING_WALK -> 2_000
    }

    private fun ease(t: Double) = t * t * (3 - 2 * t)

    private fun speedAt(at: Double): Double {
        val t = if (phase == PlayerPhase.WALKING) 0.0 else at.toDouble() / duration()
        val target = vehicle?.topSpeed ?: 1.0
        return when (phase) {
            PlayerPhase.WALKING, PlayerPhase.APPROACHING -> 1.0
            PlayerPhase.BRAKING_TO_STOP -> 1.0 - ease(t)
            PlayerPhase.ACCELERATING_VEHICLE -> JourneyDepartureSpeed + (target - JourneyDepartureSpeed) * ease(t)
            PlayerPhase.RIDING -> target
            PlayerPhase.BRAKING_VEHICLE -> target * (1.0 - ease(t))
            PlayerPhase.RESUMING_WALK -> ease(t)
            else -> 0.0
        }.coerceAtLeast(0.0)
    }

    fun snapshot(): PlayerSnapshot = PlayerSnapshot(phase, vehicle,
        if (phase == PlayerPhase.WALKING) 0f else ((phaseMs / duration()).toFloat()).coerceIn(0f, 1f),
        speedAt(phaseMs))

    fun advance(deltaMs: Double, atWater: Boolean, allowAutomatic: Boolean = true): PlayerMotion {
        require(deltaMs >= 0)
        var remaining = deltaMs
        var world = 0.0
        var foot = 0.0
        while (remaining > 0) {
            val interval = if (phase == PlayerPhase.WALKING && automatic && allowAutomatic) untilEvent else duration() - phaseMs
            val step = minOf(remaining, interval)
            // Simpson integration is exact for the cubic easing.
            val area = (speedAt(phaseMs) + 4 * speedAt(phaseMs + step / 2) +
                speedAt(phaseMs + step)) * step / 6
            world += area
            if (phase.isWalking()) foot += area
            phaseMs += step
            remaining -= step
            if (phase == PlayerPhase.WALKING && automatic && allowAutomatic) {
                untilEvent -= step
                if (untilEvent <= 0.0) {
                    phaseMs = 0.0
                    request(vehicles.choose(atWater), atWater)
                }
            } else if (phase != PlayerPhase.WALKING && phaseMs >= duration()) {
                nextPhase()
            }
        }
        return PlayerMotion(world, foot)
    }

    private fun nextPhase() {
        phaseMs = 0.0
        phase = when (phase) {
            PlayerPhase.APPROACHING -> PlayerPhase.BRAKING_TO_STOP
            PlayerPhase.BRAKING_TO_STOP -> PlayerPhase.WAITING
            PlayerPhase.WAITING -> PlayerPhase.ACCELERATING_VEHICLE
            PlayerPhase.ACCELERATING_VEHICLE -> PlayerPhase.RIDING
            PlayerPhase.RIDING -> PlayerPhase.BRAKING_VEHICLE
            PlayerPhase.BRAKING_VEHICLE -> PlayerPhase.DISEMBARKING
            PlayerPhase.DISEMBARKING -> PlayerPhase.VEHICLE_LEAVING
            PlayerPhase.VEHICLE_LEAVING -> PlayerPhase.RESUMING_WALK
            PlayerPhase.RESUMING_WALK -> PlayerPhase.WALKING
            PlayerPhase.WALKING -> PlayerPhase.WALKING
        }
        if (phase == PlayerPhase.RESUMING_WALK) vehicle = null
        if (phase == PlayerPhase.WALKING) untilEvent = vehicles.nextDelayMs().toDouble()
    }
}
