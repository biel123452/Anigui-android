package moe.twicestans.anigui.android.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import moe.twicestans.anigui.android.R

/** Audio resources exist only while the user has the radio on and the journey is active. */
@Composable
internal fun JourneyRadio(context: Context, active: Boolean, readFrame: () -> JourneyFrame) {
    if (!active) return
    val latest = rememberUpdatedState(readFrame)
    val pool = remember {
        SoundPool.Builder().setMaxStreams(4)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).build()
    }
    val samples = remember(pool) {
        intArrayOf(R.raw.journey_radio, R.raw.journey_rain, R.raw.journey_step, R.raw.journey_rail)
            .map { pool.load(context, it, 1) }
    }
    DisposableEffect(pool) { onDispose { pool.release() } }
    LaunchedEffect(pool) {
        var music = 0
        var rain = 0
        var lastPose = -1
        var lastRail = -1L
        while (true) {
            val frame = latest.value()
            if (music == 0) music = pool.play(samples[0], .24f, .24f, 2, -1, 1f)
            if (frame.weather.rain > .02f) {
                val level = frame.weather.rain * .16f
                if (rain == 0) rain = pool.play(samples[1], level, level, 1, -1, 1f)
                else pool.setVolume(rain, level, level)
            } else if (rain != 0) {
                pool.stop(rain)
                rain = 0
            }
            val pose = frame.walkPose
            if (frame.player.walking && pose != lastPose && (pose == 0 || pose == 6)) {
                pool.play(samples[2], .2f, .2f, 1, 0, 1f)
            }
            lastPose = pose
            val rail = frame.weather.clockMs / 650
            if (frame.player.vehicle == JourneyVehicle.TRAIN && frame.player.speed > 0 && rail != lastRail) {
                pool.play(samples[3], .2f, .2f, 1, 0, 1f)
            }
            lastRail = rail
            delay(35)
        }
    }
}
