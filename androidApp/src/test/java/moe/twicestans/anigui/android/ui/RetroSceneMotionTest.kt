package moe.twicestans.anigui.android.ui

import org.junit.Assert.*
import org.junit.Test

class RetroSceneMotionTest {
    @Test fun trackingCameraAndLayerSpeedsRemainConsistent() {
        val first = retroParallax(1_000.0)
        val next = retroParallax(2_000.0)
        assertTrue(RetroWalkerX / 308f < .20f)
        assertTrue(next.sky > first.sky)
        assertTrue(next.far - first.far > next.sky - first.sky)
        assertTrue(next.middle - first.middle > next.far - first.far)
        assertTrue(next.foreground - first.foreground > next.middle - first.middle)
        assertEquals(12f, next.foreground - first.foreground, .001f)
        assertEquals(.5f, retroParallax(JourneyFrameMs).foreground, .001f)
        assertEquals(retroParallax(25.0), retroParallax(JourneyScrollLoopMs + 25))
        for (time in listOf(0L, 650L, 32_345L, 599_999L)) {
            assertEquals(retroLandscape(time), retroLandscape(time + RetroLoopMs))
        }
    }

    @Test fun fixedClockProduces24TicksPerSecondAt60And120Hz() {
        for (rate in listOf(60, 120)) {
            val clock = JourneyFrameClock()
            val ticks = (0..rate).sumOf { clock.steps(it * 1_000_000_000L / rate) }
            assertEquals(24, ticks)
            assertEquals(3, clock.steps(10_000_000_000L))
        }
    }

    @Test fun walkingChangesPoseEverySecondSimulationTickAcrossConsecutiveLoops() {
        val controller = RetroJourneyController(9, automatic = false)
        for (tick in 1..240) {
            val frame = controller.advance(JourneyFrameMs, false)
            assertEquals(tick / 2 % 12, frame.walkPose)
            assertEquals(tick * .5f, retroParallax(frame.scrollMs).foreground, .001f)
        }
    }

    @Test fun benchAndDisembarkingHaveTwelvePosesThenHold() {
        fun sample(phase: PlayerPhase, elapsed: Double, duration: Int, vehicle: JourneyVehicle) =
            journeyActorPose(PlayerSnapshot(phase, vehicle, (elapsed / duration).toFloat(), 0.0), 0)
        val ticks = (0..11).map { it * (1000.0 / 12) }
        val frames = (0..11).toList()
        assertEquals(frames, ticks.map { sample(PlayerPhase.WAITING, it, 6000, JourneyVehicle.BUS).frame })
        assertTrue(sample(PlayerPhase.WAITING, 3000.0, 6000, JourneyVehicle.BUS).seated)
        for (kind in JourneyVehicle.entries) {
            val down = ticks.map { sample(PlayerPhase.DISEMBARKING, it, 1800, kind) }
            assertEquals(frames.reversed(), down.map { it.frame })
            assertEquals(RetroWalkerX, down.last().x)
        }
    }

    @Test fun shuffledRouteContainsEverySceneAndIsRepeatable() {
        val order = retroJourneyOrder(42)
        assertEquals(RetroSceneCount, order.size)
        assertEquals((0 until RetroSceneCount).toSet(), order.toSet())
        assertEquals(order, retroJourneyOrder(42))
        assertNotEquals(order, retroJourneyOrder(43))
        assertNotEquals((0 until RetroSceneCount).toList(), order)
    }

    @Test fun eachLandscapeGroupKeepsTheWalkerAtTheSameGroundLevel() {
        assertEquals(RetroGroundY, RetroWalkerY + 25)
        for (scene in listOf(0, 249, 255, RetroSceneCount - 1)) {
            assertEquals(RetroGroundY.toFloat(), 112f + retroGroundOffset(scene), .001f)
        }
        for (scene in 250 until 255) {
            assertEquals(RetroGroundY.toFloat(), 126f + retroGroundOffset(scene), .001f)
        }
    }

    @Test fun allLandscapesAppearInOrderBeforeTheRouteWraps() {
        val visited = (0L until RetroLoopMs step RetroSceneDurationMs).map { start ->
            retroLandscape(start).current
        }
        assertEquals((0 until RetroSceneCount).toList(), visited)
        val end = retroLandscape(RetroLoopMs - 1)
        assertEquals(RetroSceneCount - 1, end.current)
        assertEquals(0, end.next)
        assertEquals(0, retroLandscape(RetroLoopMs).current)
    }

    @Test fun eachBandCoversTheViewportAndItsIncomingChunkDoesNotJumpAtWrap() {
        val order = (0 until RetroSceneCount).toList()
        for (depth in listOf(1f, JourneyMiddleDepth, JourneyFarDepth)) {
            val before = journeyChunks(RetroSceneDurationMs - 1, journeyChunkIds(0, order)).map { it.projected(depth) }
            val after = journeyChunks(RetroSceneDurationMs, journeyChunkIds(1, order)).map { it.projected(depth) }
            assertEquals(3, before.size)
            for ((left, right) in before.zipWithNext()) assertEquals(left.x + left.width, right.x, .001f)
            assertTrue(before.last().x + before.last().width >= 308f)
            assertEquals(before.last().sceneId, after[1].sceneId)
            assertEquals(before.last().x, after[1].x, .073f)
            assertEquals(before.last().width, after[1].width, 0f)
        }
    }

    @Test fun trainMovesAcrossTheLakeAndLoopsOffscreen() {
        assertEquals(100f, retroTrainX(0), .001f)
        assertEquals(120f, retroTrainX(1_000), .03f)
        assertEquals(100f, retroTrainX(RetroLoopMs), .001f)
        assertTrue(retroTrainX(10_950) > 319f)
        assertEquals(-160f, retroTrainX(11_000), .2f)
    }
}
