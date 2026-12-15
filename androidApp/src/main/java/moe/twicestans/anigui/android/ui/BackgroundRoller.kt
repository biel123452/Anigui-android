package moe.twicestans.anigui.android.ui

/** The scene clock represents distance travelled; it cannot advance while stopped. */
internal class BackgroundRoller(private val loopMs: Long = RetroLoopMs) {
    private var world = 0.0
    private var animTick = 0.0
    var scrollMs = 0.0
        private set

    val worldMs: Long get() = world.toLong()
    val walkPose: Int get() = ((animTick * RetroFrameCount / RetroWalkPeriodMs + 1e-8).toInt()) % RetroFrameCount
    val footMs: Long get() = (animTick + 0.0000001).toLong() % RetroWalkPeriodMs

    fun seek(positionMs: Long) {
        world = Math.floorMod(positionMs, loopMs).toDouble()
        scrollMs = world % JourneyScrollLoopMs
    }

    fun advance(motion: PlayerMotion) {
        require(motion.worldMs >= 0 && motion.footMs >= 0)
        world = (world + motion.worldMs) % loopMs
        scrollMs = (scrollMs + motion.worldMs) % JourneyScrollLoopMs
        animTick = (animTick + motion.footMs) % RetroWalkPeriodMs
    }
}

internal data class JourneyFrame(val player: PlayerSnapshot, val weather: WeatherSnapshot,
    val worldMs: Long, val footMs: Long, val scrollMs: Double, val walkPose: Int, val party: PartyFrame,
    val gait: JourneyGaitFrame)

/** One owner for a journey, including the settings demo when it enters full screen. */
internal class RetroJourneyController(seed: Int, automatic: Boolean = true, sceneCount: Int = RetroSceneCount) {
    private val party = JourneyParty(seed xor 0x2aba3)
    private val gait = JourneyGaitController(automatic)
    private val player = PlayerStateMachine(seed, automatic)
    private val weather = WeatherSystem(seed xor 0x47c85, automatic)
    private val roller = BackgroundRoller(sceneCount * RetroSceneDurationMs)

    val worldMs: Long get() = roller.worldMs
    fun seek(positionMs: Long) = roller.seek(positionMs)
    fun cancelEvent() = player.cancel()
    fun requestVehicle(vehicle: JourneyVehicle, atWater: Boolean): Boolean =
        player.request(vehicle, atWater)
    fun requestWeather(value: JourneyWeather) = weather.request(value)

    private var weatherRemainder = 0.0

    fun advance(deltaMs: Long, atWater: Boolean): JourneyFrame = advance(deltaMs.toDouble(), atWater)

    fun advance(deltaMs: Double, atWater: Boolean, arrived: Boolean = false): JourneyFrame {
        if (!arrived) {
            val previous = player.snapshot().phase
            val motion = player.advance(deltaMs, atWater, allowAutomatic = gait.allowsVehicle)
            val stillWalking = previous == PlayerPhase.WALKING && player.snapshot().phase == PlayerPhase.WALKING
            val multiplier = if (stillWalking) gait.advance(deltaMs) else {
                gait.resetForVehicle()
                1.0
            }
            roller.advance(PlayerMotion(motion.worldMs * multiplier, motion.footMs * multiplier))
            if (previous == PlayerPhase.WALKING && player.snapshot().phase == PlayerPhase.WALKING)
                party.advance(motion.footMs * multiplier)
        }
        val state = if (arrived) PlayerSnapshot(PlayerPhase.WAITING, null, 0f, 0.0) else player.snapshot()
        weatherRemainder += deltaMs
        val wholeMs = weatherRemainder.toLong()
        weatherRemainder -= wholeMs
        val climate = weather.advance(wholeMs, state.onFoot)
        return JourneyFrame(state, climate, roller.worldMs, roller.footMs, roller.scrollMs, roller.walkPose, party.snapshot(), gait.snapshot())
    }

    fun snapshot(): JourneyFrame = JourneyFrame(player.snapshot(), weather.snapshot(), roller.worldMs, roller.footMs, roller.scrollMs, roller.walkPose, party.snapshot(), gait.snapshot())
}
