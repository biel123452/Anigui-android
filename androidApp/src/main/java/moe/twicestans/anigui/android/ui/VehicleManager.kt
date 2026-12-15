package moe.twicestans.anigui.android.ui

import kotlin.random.Random

internal enum class JourneyVehicle(val topSpeed: Double, val travelMs: Long) {
    BUS(5.6, 15_000), CONVERTIBLE(9.0, 14_000), TRAIN(5.0, 18_000)
}

/** Independent random source for vehicle selection and the interval between events. */
internal class VehicleManager(seed: Int) {
    private val random = Random(seed)

    fun nextDelayMs(): Long = random.nextLong(25_000, 55_001)

    fun choose(atWater: Boolean): JourneyVehicle {
        val choices = if (atWater) JourneyVehicle.entries else listOf(JourneyVehicle.BUS, JourneyVehicle.CONVERTIBLE)
        return choices[random.nextInt(choices.size)]
    }
}
