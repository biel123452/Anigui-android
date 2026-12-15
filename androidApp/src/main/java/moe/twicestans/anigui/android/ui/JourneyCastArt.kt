package moe.twicestans.anigui.android.ui

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun AssetManager.journeyCast(): Map<JourneyGuest, ImageBitmap> =
    JourneyGuest.entries.associateWith { guest ->
        open("journey_cast/${guest.name.lowercase(Locale.ROOT)}.png").use {
            checkNotNull(BitmapFactory.decodeStream(it)).asImageBitmap()
        }
    }

internal fun DrawScope.drawGuest(
    sheet: ImageBitmap, pose: Int, x: Int, y: Int, width: Int = 18, height: Int = 22
) {
    drawImage(sheet, srcOffset = IntOffset(pose * 26, 0), srcSize = IntSize(26, 28),
        dstOffset = IntOffset(x, y), dstSize = IntSize(width, height),
        filterQuality = FilterQuality.None)
}

internal fun DrawScope.drawJourneyParty(
    frame: JourneyFrame,
    cast: Map<JourneyGuest, ImageBitmap>,
    leaderX: Int,
    bench: Int?,
) {
    for ((index, guest) in frame.party.guests.withIndex().reversed()) {
        val seated = bench == 5
        val target = leaderX - 16 * (index + 1)
        // Enter and depart via the left edge, keeping the same ordering through the approach.
        val joined = when (frame.player.phase) {
            PlayerPhase.WALKING -> frame.party.entrance
            PlayerPhase.APPROACHING -> frame.party.entrance +
                (1f - frame.party.entrance) * frame.player.progress
            else -> 1f
        }
        val x = (-20 - 18 * index + (target + 20 + 18 * index) * joined).roundToInt()
        val y = if (seated) 105 else 106 - guest.hover
        val bob = if (seated || guest.hover == 0) 0
            else (sin(frame.party.timeMs / 1_600 * 2 * PI + index) * 2).roundToInt()
        val pose = when {
            seated -> 4
            bench != null -> bench % 4
            else -> frame.party.pose(guest)
        }
        drawGuest(cast.getValue(guest), pose, x, y + bob)
    }
}
