package moe.twicestans.anigui.android.ui

import org.junit.Assert.*
import org.junit.Test

class JourneyStateMachineTest {
    @Test fun realGroundDisplacementIsFasterForEachVehicleThanOnFoot() {
        val walker = RetroJourneyController(7, automatic = false).advance(1_000, true)
        val walkingPx = retroParallax(walker.scrollMs).foreground
        for (kind in JourneyVehicle.entries) {
            val c = RetroJourneyController(7, automatic = false)
            assertTrue(c.requestVehicle(kind, true))
            val start = c.advance(16_100, true)
            val end = c.advance(1_000, true)
            assertEquals(PlayerPhase.RIDING, start.player.phase)
            assertEquals(kind.topSpeed * walkingPx,
                (retroParallax(end.scrollMs).foreground - retroParallax(start.scrollMs).foreground).toDouble(), .001)
        }
    }

    @Test fun busStopsDepartsWithPassengerAndLeavesBeforeWalking() {
        val c = RetroJourneyController(42, automatic = false)
        assertTrue(c.requestVehicle(JourneyVehicle.BUS, atWater = false))
        c.advance(3_500, false)
        assertEquals(PlayerPhase.BRAKING_TO_STOP, c.snapshot().player.phase)
        val beforeBrake = c.worldMs
        c.advance(2_000, false)
        assertEquals(1_000L, c.worldMs - beforeBrake)
        assertEquals(PlayerPhase.WAITING, c.snapshot().player.phase)
        val stopped = c.worldMs
        val waitFrame = c.advance(5_000, false)
        assertEquals(stopped, c.worldMs)
        assertEquals(0.0, waitFrame.player.speed, 0.0)
        c.advance(1_000, false)
        assertEquals(PlayerPhase.ACCELERATING_VEHICLE, c.snapshot().player.phase)
        assertTrue(c.snapshot().player.passenger)
        assertFalse(c.snapshot().player.onFoot)
        val rideStart = c.snapshot().scrollMs
        val cruise = c.advance(3_000, false)
        assertEquals((JourneyDepartureSpeed + JourneyVehicle.BUS.topSpeed) * 1_500,
            cruise.scrollMs - rideStart, .001)
        assertEquals(PlayerPhase.RIDING, c.snapshot().player.phase)
        assertEquals(JourneyVehicle.BUS.topSpeed, c.snapshot().player.speed, .001)
        c.advance(JourneyVehicle.BUS.travelMs + 3_500, false)
        assertEquals(PlayerPhase.DISEMBARKING, c.snapshot().player.phase)
        val stopAgain = c.worldMs
        c.advance(1_800 + 2_500, false)
        assertEquals(stopAgain, c.worldMs)
        assertEquals(PlayerPhase.RESUMING_WALK, c.snapshot().player.phase)
        c.advance(2_000, false)
        assertEquals(PlayerPhase.WALKING, c.snapshot().player.phase)
        assertEquals(1_000L, c.worldMs - stopAgain)
    }

    @Test fun carReachesCruisingSpeedWithoutAdvancingWalkingFrames() {
        val c = RetroJourneyController(7, automatic = false)
        assertTrue(c.requestVehicle(JourneyVehicle.CONVERTIBLE, false))
        c.advance(3_500 + 2_000 + 6_000 + 3_000, false)
        assertEquals(PlayerPhase.RIDING, c.snapshot().player.phase)
        assertEquals(JourneyVehicle.CONVERTIBLE.topSpeed, c.snapshot().player.speed, .001)
        val foot = c.snapshot().footMs
        val from = c.worldMs
        c.advance(4_000, false)
        assertEquals(36_000L, c.worldMs - from)
        assertEquals(foot, c.snapshot().footMs)
    }

    @Test fun trainRequiresWaterAndPassengerIsSeatedDuringRide() {
        val c = RetroJourneyController(11, automatic = false)
        assertFalse(c.requestVehicle(JourneyVehicle.TRAIN, false))
        assertTrue(c.requestVehicle(JourneyVehicle.TRAIN, true))
        c.advance(3_500 + 2_000 + 6_000 + 3_000, true)
        assertEquals(PlayerPhase.RIDING, c.snapshot().player.phase)
        assertEquals(JourneyVehicle.TRAIN.topSpeed, c.snapshot().player.speed, .001)
        assertTrue(c.snapshot().player.passenger)
        assertFalse(c.snapshot().player.onFoot)
        assertEquals(JourneyVehicle.TRAIN, c.snapshot().player.vehicle)
    }

    @Test fun bigTicksAndSmallTicksIntegrateToTheSameDistance() {
        val a = RetroJourneyController(9, automatic = false)
        val b = RetroJourneyController(9, automatic = false)
        assertTrue(a.requestVehicle(JourneyVehicle.CONVERTIBLE, true))
        assertTrue(b.requestVehicle(JourneyVehicle.CONVERTIBLE, true))
        a.advance(20_000, true)
        repeat(2_000) { b.advance(10, true) }
        assertEquals(a.worldMs.toDouble(), b.worldMs.toDouble(), 1.0)
        assertEquals(a.snapshot().player.phase, b.snapshot().player.phase)
    }

    @Test fun weatherTransitionsGraduallyAndFoldsUmbrellaInVehicle() {
        val weather = WeatherSystem(4, automatic = false)
        weather.request(JourneyWeather.RAIN)
        val beginning = weather.snapshot()
        assertEquals(0f, beginning.rain, .001f)
        val midpoint = weather.advance(3_500, true)
        assertEquals(.24f, midpoint.rain, .001f)
        assertTrue(midpoint.umbrella > 0)
        weather.advance(3_500, true)
        assertEquals(.48f, weather.snapshot().rain, .001f)
        weather.advance(800, false)
        assertEquals(0f, weather.snapshot().umbrella, .001f)
        weather.request(JourneyWeather.CLEAR)
        weather.advance(7_000, true)
        assertEquals(0f, weather.snapshot().rain, .001f)
    }

    @Test fun weatherRequestsDuringATransitionWaitForItToFinish() {
        val weather = WeatherSystem(8, automatic = false)
        weather.request(JourneyWeather.RAIN)
        weather.advance(3_500, true)
        weather.request(JourneyWeather.STORM)
        val halfway = weather.snapshot()
        assertEquals(JourneyWeather.RAIN, halfway.current)
        assertEquals(.24f, halfway.rain, .001f)
        val queued = weather.advance(3_500, true)
        assertEquals(JourneyWeather.STORM, queued.current)
        assertEquals(.48f, queued.rain, .001f)
        assertEquals(1f, weather.advance(7_000, true).rain, .001f)
        assertTrue(weather.advance(8_120, true).lightning > 0f)
    }

    @Test fun automaticVehicleSelectionNeverStartsATrainOnDryLand() {
        val vehicles = VehicleManager(123)
        repeat(1_000) { assertNotEquals(JourneyVehicle.TRAIN, vehicles.choose(false)) }
        val choices = (0 until 200).map { vehicles.choose(true) }.toSet()
        assertEquals(JourneyVehicle.entries.toSet(), choices)
        repeat(100) { assertTrue(vehicles.nextDelayMs() in 25_000..55_000) }
    }

    @Test fun automaticEventsBeginAndEventuallyReturnToWalking() {
        val controller = RetroJourneyController(123, automatic = true)
        val phases = mutableSetOf<PlayerPhase>()
        repeat(2_000) {
            val frame = controller.advance(100, atWater = false)
            phases += frame.player.phase
            assertNotEquals(JourneyVehicle.TRAIN, frame.player.vehicle)
        }
        assertTrue(PlayerPhase.APPROACHING in phases)
        assertTrue(PlayerPhase.WAITING in phases)
        assertTrue(PlayerPhase.RIDING in phases)
        assertTrue(PlayerPhase.WALKING in phases)
    }

    @Test fun sceneryAndFeetStayStillAtStopThenAllVehiclesDepartFasterThanRunning() {
        for (kind in JourneyVehicle.entries) {
            val c = RetroJourneyController(14, automatic = false)
            assertTrue(c.requestVehicle(kind, true))
            c.advance(3_500 + 2_000, true)
            val stopped = c.snapshot()
            val lastWaiting = c.advance(5_999, true)
            assertEquals(PlayerPhase.WAITING, lastWaiting.player.phase)
            assertEquals(retroParallax(stopped.scrollMs), retroParallax(lastWaiting.scrollMs))
            val departed = c.advance(1, true)
            assertEquals(PlayerPhase.ACCELERATING_VEHICLE, departed.player.phase)
            assertTrue(departed.player.passenger)
            assertEquals(stopped.footMs, departed.footMs)
            val next = c.advance(500, true)
            val travel = retroParallax(next.scrollMs).foreground - retroParallax(departed.scrollMs).foreground
            assertTrue(travel > 500 * JourneyGroundPxPerMs * JourneyRunSpeed)
        }
    }
}
