package moe.twicestans.anigui.android.ui

import kotlin.random.Random

internal enum class JourneyGuest(val strideMs: Long, val hover: Int = 0) {
    NO_FACE(190, 2), HAKU(150), DRAGON(160, 8), BOH(185), MOUSE_BIRD(170),
    SOOT(140), LIN(170), KASHIRA(160), RADISH(210), KAMAJI(190)
}

internal data class PartyFrame(val guests: List<JourneyGuest>, val timeMs: Double, val entrance: Float) {
    fun pose(guest: JourneyGuest): Int {
        val poseClock = (timeMs * JourneyActionPoses / 1000).toLong() * 1000 / JourneyActionPoses
        return (poseClock / guest.strideMs % 4).toInt()
    }
}

/** The party clock only runs while walking. The seating roster cannot change mid-event. */
internal class JourneyParty(seed: Int) {
    private val random = Random(seed)
    private var guests = choose()
    private var age = 0.0
    private var duration = nextDuration()

    private fun choose(): List<JourneyGuest> = JourneyGuest.entries
        .filter { it != JourneyGuest.KAMAJI }.shuffled(random)
        .distinctBy { guest ->
            when (guest) {
                JourneyGuest.DRAGON -> JourneyGuest.HAKU
                JourneyGuest.MOUSE_BIRD -> JourneyGuest.BOH
                else -> guest
            }
        }.take(random.nextInt(1, 4))

    private fun nextDuration() = random.nextInt(20_000, 45_001)

    fun advance(footMs: Double) {
        age += footMs
        while (age >= duration) {
            age -= duration
            val previous = guests
            do {
                guests = choose()
            } while (guests == previous)
            duration = nextDuration()
        }
    }

    fun snapshot(): PartyFrame {
        val progress = minOf(age / 2_400, (duration - age) / 2_400).coerceIn(0.0, 1.0)
        return PartyFrame(guests, age, (progress * progress * (3 - 2 * progress)).toFloat())
    }
}
