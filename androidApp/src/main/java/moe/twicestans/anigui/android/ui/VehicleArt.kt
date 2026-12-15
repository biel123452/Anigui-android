package moe.twicestans.anigui.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.roundToInt

private val Ink = Color(0xFF252532)
private val Gold = Color(0xFFFFD995)
private val Skin = Color(0xFFF1BE97)
private val Hair = Color(0xFF50382F)

private fun DrawScope.block(x: Int, y: Int, w: Int, h: Int, color: Color) {
    if (w > 0 && h > 0) drawRect(color, Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()))
}

internal data class JourneyVehicleSprites(
    val bus: ImageBitmap, val car: ImageBitmap, val train: ImageBitmap,
    val shelter: ImageBitmap, val station: ImageBitmap, val catbus: ImageBitmap, val rival: ImageBitmap,
)

private fun DrawScope.art(image: ImageBitmap, x: Int, y: Int, alpha: Float = 1f, filter: ColorFilter? = null) {
    drawImage(image, srcSize = IntSize(image.width, image.height), dstOffset = IntOffset(x, y),
        dstSize = IntSize(image.width, image.height), alpha = alpha, colorFilter = filter, filterQuality = FilterQuality.None)
}

private fun trainWaterAlpha(state: PlayerSnapshot): Float = when (state.phase) {
    PlayerPhase.APPROACHING -> state.progress
    PlayerPhase.VEHICLE_LEAVING -> 1f - state.progress
    else -> 1f
}

/** Water and people are one layer, with every figure clipped below the waterline. */
internal fun DrawScope.drawTrainWater(frame: JourneyFrame, dark: Boolean) {
    if (frame.player.vehicle != JourneyVehicle.TRAIN) return
    val alpha = trainWaterAlpha(frame.player)
    fun fade(c: Color) = c.copy(alpha = c.alpha * alpha)
    val time = frame.weather.clockMs
    block(0, 115, 308, 17, fade(if (dark) Color(0xCC3B5277) else Color(0xCC668D9A)))
    block(0, 121, 308, 1, fade(Color(0xFF425E69))); block(0, 125, 308, 1, fade(Color(0xFF425E69)))
    for (i in 0..2) {
        val x = (148 + i * 63 - (frame.worldMs / 140 % 126).toInt() + 308) % 308
        // Only the upper parts of the figures rise above the water.
        clipRect(left = 0f, top = 0f, right = 308f, bottom = 119f) {
            block(x, 102, 5, 6, fade(Color(0xFF393A47))); block(x - 2, 108, 9, 15, fade(Color(0xFF41424E)))
            block(x + 1, 105, 2, 1, fade(Color(0xFFBDB2A3)))
        }
        block(x - 2, 119, 9, 8, fade(Color(0x55424352)))
        block(x - 4, 127, 13, 1, fade(Color(0x669DD3D0)))
    }
    for (i in 0..18) {
        val x = ((i * 43 + time / 160) % 308).toInt()
        val y = 117 + i * 7 % 15
        block(x, y, 3 + i % 7, 1, fade(Color(0x88CAE5D4)))
    }
}

/** A shallow water strip passes over shoes and wheels on the submerged track. */
internal fun DrawScope.drawTrainForeground(frame: JourneyFrame, dark: Boolean) {
    if (frame.player.vehicle != JourneyVehicle.TRAIN) return
    val alpha = trainWaterAlpha(frame.player)
    block(0, 124, 308, 8, (if (dark) Color(0xFF45618B) else Color(0xFF5A93AA)).copy(alpha = .4f * alpha))
    for (i in 0..9) {
        val x = ((i * 39 + frame.weather.clockMs / 240) % 308).toInt()
        block(x, 128 + i % 3, 5, 1, Color(0xFFCAE5D4).copy(alpha = .45f * alpha))
    }
}

private fun DrawScope.passenger(x: Int, y: Int, hairWind: Boolean, time: Long) {
    block(x, y + 1, 6, 5, Hair); block(x + 1, y + 3, 5, 5, Skin)
    block(x, y + 8, 7, 6, Color(0xFFE9E4CE)); block(x, y + 10, 7, 2, Color(0xFF73A991))
    if (hairWind) {
        val flutter = ((time / 180) % 2).toInt()
        block(x - 5 - flutter, y + 2, 5, 2, Hair)
        block(x - 3 - flutter, y + 4, 3, 2, Hair)
    }
}

private fun DrawScope.wheel(x: Int, y: Int, distance: Double) {
    for (dy in -5..5) for (dx in -5..5) {
        val r = dx * dx + dy * dy
        if (r <= 26) block(x + dx, y + dy, 1, 1, when {
            r > 21 -> Ink
            r > 12 -> Color(0xFF423B46)
            else -> Color(0xFF8C838A)
        })
    }
    val angle = distance * JourneyGroundPxPerMs / 5
    repeat(5) { spoke ->
        val a = angle + spoke * 1.256637
        block(x + (cos(a) * 3).roundToInt(), y + (sin(a) * 3).roundToInt(), 1, 1, Color(0xFFE2CDC1))
    }
    block(x, y, 1, 1, Ink)
}

/** The six poses keep the scenery stationary while the group walks to the bench and sits. */
internal fun busBenchPose(state: PlayerSnapshot): Int? =
    if (state.vehicle == JourneyVehicle.BUS && state.phase == PlayerPhase.WAITING)
        minOf((state.progress * 25).toInt(), ((1f - state.progress) * 28).toInt(), 5)
    else null

internal fun DrawScope.drawJourneyVehicle(frame: JourneyFrame, sprites: JourneyVehicleSprites, catbus: Boolean,
    cast: Map<JourneyGuest, ImageBitmap>, dark: Boolean,
) {
    val state = frame.player
    val kind = state.vehicle ?: return
    val p = state.progress
    val phase = state.phase
    val filter = if (dark) JourneyNightActors else null
    val stopX = RetroWalkerX - 44
    val stopDistance = when (phase) {
        PlayerPhase.APPROACHING -> (54f - 42f * p)
        PlayerPhase.BRAKING_TO_STOP -> 24f * (.5f - p + p * p * p - p * p * p * p / 2)
        PlayerPhase.BRAKING_VEHICLE -> 42f * kind.topSpeed.toFloat() *
            ((1 - p) * (1 - p) * (1 - p) * (1 + p) / 2)
        PlayerPhase.WAITING, PlayerPhase.DISEMBARKING -> 0f
        else -> null
    }
    if (stopDistance != null && kind != JourneyVehicle.CONVERTIBLE) {
        art(if (kind == JourneyVehicle.TRAIN) sprites.station else sprites.shelter,
            stopX + stopDistance.roundToInt(), 81, filter = filter)
        if (kind == JourneyVehicle.TRAIN && (frame.worldMs / RetroSceneDurationMs) % 3L == 0L) {
            val pose = ((frame.weather.clockMs / 190) % 4).toInt()
            drawGuest(cast.getValue(JourneyGuest.KAMAJI), pose, stopX + stopDistance.roundToInt() + 43, 101, 22, 26)
        }
    }

    val parked = when (kind) {
        JourneyVehicle.BUS -> RetroWalkerX
        JourneyVehicle.CONVERTIBLE -> RetroWalkerX - 28
        JourneyVehicle.TRAIN -> RetroWalkerX - 12
    }
    val x = when (phase) {
        PlayerPhase.WAITING -> (-140 + (parked + 140) * ((p - .4f) / .6f).coerceIn(0f, 1f)).roundToInt()
        PlayerPhase.VEHICLE_LEAVING -> (parked + (320 - parked) * p).roundToInt()
        PlayerPhase.APPROACHING, PlayerPhase.BRAKING_TO_STOP, PlayerPhase.WALKING, PlayerPhase.RESUMING_WALK -> return
        else -> parked
    }
    val open = phase == PlayerPhase.DISEMBARKING
    val wheelDistance = frame.scrollMs + (x - parked) / JourneyGroundPxPerMs
    when (kind) {
        JourneyVehicle.BUS -> {
            art(if (catbus && dark) sprites.catbus else sprites.bus, x, 89, filter = filter)
            if (dark) headlight(x + 91, 114)
            if (open) {
                block(x + 9, 104, 10, 16, Ink)
                block(x + 10, 118, 8, 1, Gold)
            }
            wheel(x + 19, 123, wheelDistance); wheel(x + 78, 123, wheelDistance)
            if (state.passenger) {
                passenger(x + 12, 98, false, frame.weather.clockMs)
                frame.party.guests.forEachIndexed { i, guest ->
                    drawGuest(cast.getValue(guest), 4, x + 25 + 15 * i, 101, 10, 12)
                }
            }
        }
        JourneyVehicle.CONVERTIBLE -> {
            art(sprites.car, x, 98, filter = filter)
            if (dark) headlight(x + 79, 117)
            wheel(x + 16, 123, wheelDistance); wheel(x + 68, 123, wheelDistance)
            if (state.passenger) {
                passenger(x + 36, 98, true, frame.weather.clockMs)
                frame.party.guests.forEachIndexed { i, guest ->
                    drawGuest(cast.getValue(guest), 4, x + 7 + i * 8, 95 + i % 2, 9, 13)
                }
            }
            if (state.speed > 2) {
                for (i in 0..8) {
                    val streakX = Math.floorMod(i * 61L - frame.weather.clockMs / 4, 308L).toInt()
                    block(streakX, 78 + i * 5, 7 + i % 4, 1, Color(0x66FFDED0))
                }
                val beat = frame.weather.clockMs % 12_000
                if (beat in 2_000L..4_400L) {
                    val rivalX = ((beat - 2_000) / 8).toInt() - 60
                    scale(.58f, .58f, pivot = Offset(rivalX.toFloat(), 103f)) {
                        art(sprites.rival, rivalX, 74, filter = filter)
                    }
                }
            }
        }
        JourneyVehicle.TRAIN -> {
            clipRect(top = 126f, bottom = 132f) {
                scale(1f, -1f, pivot = Offset(0f, 126f)) { art(sprites.train, x, 86, .38f, filter) }
            }
            art(sprites.train, x, 86, filter = filter)
            if (dark) {
                headlight(x + sprites.train.width - 6, 116)
                for (i in 0..3) block(x + 29 + i * 18, 107, 11, 5, Color(0x44FFCF8B))
            }
            if (open) {
                block(x + 21, 102, 7, 20, Ink)
                block(x + 21, 121, 7, 1, Gold)
            }
            if (state.passenger) {
                passenger(x + 33, 99, false, frame.weather.clockMs)
                frame.party.guests.forEachIndexed { i, guest ->
                    drawGuest(cast.getValue(guest), 4, x + 47 + 18 * i, 101, 12, 12)
                }
            }
        }
    }
}

/** Near-field detail travels at the actual integrated speed, making acceleration visible. */
internal fun DrawScope.drawRideGroundMotion(frame: JourneyFrame, foreground: Float) {
    val strength = ((frame.player.speed - 1.0) / 2).toFloat().coerceIn(0f, 1f)
    if (frame.player.vehicle == null || strength <= 0f) return
    val water = frame.player.vehicle == JourneyVehicle.TRAIN
    val color = (if (water) Color(0xFFBEDEDD) else Color(0xFFE8C49B)).copy(alpha = .72f * strength)
    // 640 pixels divides the wrapped foreground travel exactly, including the close lane.
    val offset = foreground.toInt() % 32
    for (x in -32..320 step 32) {
        block(x - offset, 130, if (water) 12 else 9, 1, color)
        block(x + 16 - offset, 128, 3, 1, color.copy(alpha = color.alpha * .6f))
    }
}

private fun DrawScope.headlight(x: Int, y: Int) {
    // An illuminated lamp and stepped beam keep the silhouette legible at night.
    block(x + 2, y, 21, 4, Color(0x27FFE5A6))
    block(x + 2, y + 1, 14, 2, Color(0x50FFE5A6))
    block(x, y, 3, 3, Gold)
}
