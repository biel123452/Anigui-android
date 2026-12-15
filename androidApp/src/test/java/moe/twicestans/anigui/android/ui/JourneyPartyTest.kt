package moe.twicestans.anigui.android.ui

import org.junit.Assert.*
import org.junit.Test

class JourneyPartyTest {
    @Test fun seededPartiesRotateAndAllTravelersCanAppear() {
        val seen = mutableSetOf<JourneyGuest>()
        val party = JourneyParty(44)
        val other = JourneyParty(44)
        repeat(300) {
            val initial = party.snapshot()
            val guests = initial.guests
            assertTrue(guests.size in 1..3)
            assertEquals(guests.size, guests.distinct().size)
            assertFalse(JourneyGuest.KAMAJI in guests)
            assertFalse(JourneyGuest.HAKU in guests && JourneyGuest.DRAGON in guests)
            seen.addAll(guests)
            party.advance(46_000.0)
            other.advance(46_000.0)
            assertEquals(other.snapshot(), party.snapshot())
        }
        assertEquals(JourneyGuest.entries.filter { it != JourneyGuest.KAMAJI }.toSet(), seen)
    }

    @Test fun sameGuestsRemainDuringWaitBoardingAndVehicleRide() {
        for (vehicle in JourneyVehicle.entries) {
            val c = RetroJourneyController(44, automatic = false)
            val before = c.advance(17_000, true).party
            assertTrue(c.requestVehicle(vehicle, atWater = true))
            repeat(280) {
                val frame = c.advance(100, true)
                assertEquals(before, frame.party)
            }
            assertTrue(c.snapshot().player.passenger)
        }
    }
}
