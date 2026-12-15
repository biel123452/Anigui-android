package moe.twicestans.anigui.android.ui

import kotlin.random.Random

internal const val RetroOriginalSceneCount = 250
internal const val RetroFeaturedSceneCount = 5
internal const val RetroPopStart = RetroOriginalSceneCount + RetroFeaturedSceneCount
internal const val RetroSceneCount = 1_255
internal const val RetroFrameCount = 12
internal const val RetroSpriteTicks = 2
internal const val RetroWalkPeriodMs = 1_000L
internal const val RetroSceneDurationMs = 72_000L
internal const val RetroLoopMs = RetroSceneDurationMs * RetroSceneCount
internal const val RetroTileWidth = 640
internal const val RetroWalkerX = 58
internal const val RetroWalkerY = 101
internal const val RetroGroundY = 126

internal data class RetroLandscape(val current: Int, val next: Int)
internal data class JourneyChunk(val sceneId: Int, val x: Float, val width: Float) {
    fun projected(depth: Float): JourneyChunk = copy(x = x * depth, width = width * depth)
}

internal const val JourneyChunkWidth = 864f
internal const val JourneyFarDepth = .375f
internal const val JourneyMiddleDepth = .625f
internal const val JourneyStitchWidth = 60f

internal fun journeyChunkIds(position: Int, order: List<Int>): List<Int> =
    (-1..1).map { order[Math.floorMod(position + it, order.size)] }

internal fun journeyChunkPosition(worldMs: Long): Float =
    Math.floorMod(worldMs, RetroSceneDurationMs).toFloat() / RetroSceneDurationMs

internal fun journeyChunks(worldMs: Long, ids: List<Int>): List<JourneyChunk> {
    val origin = -journeyChunkPosition(worldMs) * JourneyChunkWidth
    return ids.mapIndexed { i, sceneId -> JourneyChunk(sceneId, origin + (i - 1) * JourneyChunkWidth, JourneyChunkWidth) }
}
internal data class RetroParallax(val sky: Float, val far: Float, val middle: Float, val foreground: Float)

/** Every scene appears exactly once before the next pass through the same shuffled route. */
internal fun retroJourneyOrder(seed: Int): List<Int> =
    (0 until RetroSceneCount).shuffled(Random(seed))

internal fun retroGroundOffset(scene: Int): Float =
    if (scene in RetroOriginalSceneCount until RetroPopStart) 0f else 14f

internal const val JourneyFps = 24
internal const val JourneyFrameMs = 1000.0 / JourneyFps
internal const val JourneyGroundPxPerMs = 0.5 / JourneyFrameMs
internal const val JourneyScrollLoopMs = 1_280_000.0

/** Separate from the scene loop so reshuffling scenery never jumps the pixel grid. */
internal fun retroParallax(scrollMs: Double): RetroParallax {
    val ground = ((scrollMs % JourneyScrollLoopMs + JourneyScrollLoopMs) % JourneyScrollLoopMs) * JourneyGroundPxPerMs
    return RetroParallax((ground / 8).toFloat(), (ground / 4).toFloat(), (ground / 2).toFloat(), ground.toFloat())
}

/** Converts display timestamps to exact 1/24 s simulation ticks; drops prolonged catch-up. */
internal class JourneyFrameClock {
    private var previous: Long? = null
    private var credit = 0L

    fun steps(nowNanos: Long): Int {
        val old = previous
        previous = nowNanos
        if (old == null) return 0
        credit += (nowNanos - old).coerceIn(0, 125_000_000) * JourneyFps
        val steps = (credit / 1_000_000_000).toInt()
        credit %= 1_000_000_000
        return steps
    }
}

internal fun retroLandscape(elapsedMs: Long): RetroLandscape {
    val elapsed = Math.floorMod(elapsedMs, RetroLoopMs)
    val current = (elapsed / RetroSceneDurationMs).toInt()
    return RetroLandscape(current, (current + 1) % RetroSceneCount)
}

internal fun retroTrainX(elapsedMs: Long): Float {
    val phase = Math.floorMod(elapsedMs, RetroLoopMs).toDouble()
    return ((phase * 480.0 * 3768 / RetroLoopMs + 260) % 480 - 160).toFloat()
}

internal const val JourneyActionPoses = JourneyFps / RetroSpriteTicks

/** A one-second action at 12 Hz, held in its final pose if waiting lasts longer. */
internal fun journeyActionPose(ms: Double): Int =
    (ms * JourneyActionPoses / 1000.0 + 1e-5).toInt().coerceIn(0, JourneyActionPoses - 1)

internal const val JourneyActorWidth = 24
internal const val JourneyActorHeight = 32

internal data class JourneyActorPose(val strip: Int, val frame: Int, val x: Int) {
    val seated: Boolean get() = strip == 1 && frame == JourneyActionPoses - 1
}

internal fun journeyActorPose(state: PlayerSnapshot, walkPose: Int): JourneyActorPose {
    val p = state.progress.toDouble()
    if (state.phase == PlayerPhase.WAITING && state.vehicle == JourneyVehicle.BUS) {
        val pose = journeyActionPose(minOf(p, 1.0 - p) * 6_000)
        // Move over the shelter's actual bench, whose top is y=119.
        return JourneyActorPose(1, pose, RetroWalkerX - (12 * pose / 11))
    }
    val vehicle = state.vehicle
    if (vehicle != null && state.phase == PlayerPhase.DISEMBARKING) {
        val pose = JourneyActionPoses - journeyActionPose(p * 1_800) - 1
        val doorDelta = when (vehicle) {
            JourneyVehicle.BUS -> 2
            JourneyVehicle.CONVERTIBLE -> 3
            JourneyVehicle.TRAIN -> 1
        }
        val strip = when (vehicle) {
            JourneyVehicle.BUS -> 2
            JourneyVehicle.CONVERTIBLE -> 3
            JourneyVehicle.TRAIN -> 4
        }
        return JourneyActorPose(strip, pose, RetroWalkerX + doorDelta * pose / 11)
    }
    return JourneyActorPose(0, if (state.walking) walkPose else 2, RetroWalkerX)
}
