package moe.twicestans.anigui.android.tv

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicLong

class TvEncoderStartupTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun retriesOnlyMediaCodecStartupAndNeverReplacesPublishedVideo() = runBlocking {
        val attempts = mutableListOf<TvEncoderInput>()
        suspend fun run(failure: TvEncodeFailure, progress: Long = 0): TvEncodeResult {
            attempts.clear()
            return startTvEncoder(temp.root, AtomicLong(progress)) {
                attempts += it
                if (it == TvEncoderInput.Planar) TvEncodeResult(false, failure)
                else TvEncodeResult(true, null)
            }
        }
        assertEquals(TvEncodeResult(true, null), run(TvEncodeFailure.EncoderStartup))
        assertEquals(listOf(TvEncoderInput.Planar, TvEncoderInput.Semiplanar), attempts)
        assertEquals(TvEncodeResult(false, TvEncodeFailure.Captions), run(TvEncodeFailure.Captions))
        assertEquals(listOf(TvEncoderInput.Planar), attempts)
        assertEquals(TvEncodeResult(false, TvEncodeFailure.EncoderStartup), run(TvEncodeFailure.EncoderStartup, 200))
        assertEquals(listOf(TvEncoderInput.Planar), attempts)
        temp.newFile("live.m3u8")
        assertEquals(TvEncodeResult(false, TvEncodeFailure.EncoderStartup), run(TvEncodeFailure.EncoderStartup))
        assertEquals(listOf(TvEncoderInput.Planar), attempts)
    }

    @Test fun identifiesSpecificFailuresWithoutSurfacingNativePaths() {
        assertEquals(TvEncodeFailure.EncoderStartup, tvEncodeFailure("[h264_mediacodec @ 0x1] MediaCodec configure failed, -22"))
        assertEquals(TvEncodeFailure.Captions, tvEncodeFailure("[Parsed_subtitles_0 @ 0x2] Unable to open /private/captions.mkv"))
        assertEquals(TvEncodeFailure.Storage, tvEncodeFailure("[hls @ 0x3] Failed to open file '/private/part-000000.ts.tmp'"))
        assertEquals(TvEncodeFailure.Source, tvEncodeFailure("[http @ 0x4] Stream ends prematurely at 212"))
        assertEquals(TvEncodeFailure.VideoFilter, tvEncodeFailure("[AVFilterGraph @ 0x5] No such filter: 'zscale'"))
        assertNull(tvEncodeFailure("Error initializing output stream"))
    }
}
