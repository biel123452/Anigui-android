package moe.twicestans.anigui.android.ui

import org.junit.Assert.*
import org.junit.Test

class JourneyGaitTest {
    @Test fun sequenceSpeedsUpThenStopsBeforeWalkingAgain() {
        val gait = JourneyGaitController(true)
        repeat(180) { gait.advance(JourneyFrameMs) }
        assertEquals(JourneyGait.RUN, gait.snapshot().gait)
        repeat(70) { gait.advance(JourneyFrameMs) }
        assertTrue(gait.advance(JourneyFrameMs) > 1.8)
        repeat(73) { gait.advance(JourneyFrameMs) }
        assertEquals(JourneyGait.REST, gait.snapshot().gait)
        repeat(120) { gait.advance(JourneyFrameMs) }
        assertEquals(0.0, gait.advance(JourneyFrameMs), 0.0)
        assertFalse(gait.allowsVehicle)
        repeat(71) { gait.advance(JourneyFrameMs) }
        assertEquals(JourneyGait.WALK, gait.snapshot().gait)
    }

    @Test fun automaticRestStopsScrollAfterTheFasterRun() {
        val c = RetroJourneyController(7, automatic = true)
        val walking = c.advance(1_000, false)
        assertEquals(1_000 * JourneyWalkSpeed, walking.scrollMs, .001)
        c.advance(10_000, false)
        val running = c.advance(1_000, false)
        assertEquals(JourneyGait.RUN, running.gait.gait)
        c.advance(4_500, false)
        val stopped = c.snapshot()
        val next = c.advance(1_000, false)
        assertEquals(JourneyGait.REST, next.gait.gait)
        assertEquals(stopped.scrollMs, next.scrollMs, .00001)
    }

    @Test fun explicitLightingOverridesTheAppTheme() {
        assertTrue(JourneyLighting.APP.isDark(true))
        assertFalse(JourneyLighting.APP.isDark(false))
        assertFalse(JourneyLighting.DAY.isDark(true))
        assertTrue(JourneyLighting.NIGHT.isDark(false))
    }

    @Test fun largeAndSmallStepsConverge() {
        val a = JourneyGaitController(true)
        val b = JourneyGaitController(true)
        a.advance(7_500.0)
        b.advance(7_500.0)
        val whole = a.advance(1_000.0) * 1_000
        val parts = (1..24).sumOf { b.advance(JourneyFrameMs) * JourneyFrameMs }
        assertEquals(whole, parts, .01)
        assertEquals(a.snapshot().frame, b.snapshot().frame)
    }
}
