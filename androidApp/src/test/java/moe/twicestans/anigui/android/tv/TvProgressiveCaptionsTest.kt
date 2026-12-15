package moe.twicestans.anigui.android.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvProgressiveCaptionsTest {
    @Test fun sparseSubtitlesKeepTheirTimingAndText() {
        val feed = TvSrtFeed()
        listOf("1", "00:00:01,250 --> 00:00:03,000", "<i>Olá</i>", "",
            "2", "00:00:14,000 --> 00:00:16,010", "Linha --> texto", "Mais uma linha", "")
            .forEach(feed::line)
        assertEquals(listOf(
            TvLiveCue(1250, 3000, "Olá"),
            TvLiveCue(14000, 16010, "Linha --> texto\nMais uma linha")
        ), feed.cues)
    }

    @Test fun decodeClockUsesItsTimeBaseAndCannotRunBackwards() {
        val clock = TvCaptionClock()
        assertEquals(Long.MIN_VALUE, clock.untilMs)
        clock.line("#tb 0: 1/90000")
        clock.line("0, 90000, 135000, 3750, 14, 0x0123")
        clock.line("0, 45000, 90000, 3750, 14, 0x0123")
        assertEquals(1000, clock.untilMs)
    }

    @Test fun experimentalBurnInMapsOneVideoAndRetainsSessionHls() {
        val subtitle = TvTrack(2, 0, "ASS", "ass")
        val media = TvMedia(320, 180, 24.0, 19000, emptyList(), listOf(subtitle), "video/x-matroska")
        val options = TvOptions(TvProfile.Light, 720, 2500, 24, 160, null, subtitle, null, false,
            transport = TvTransport.Dlna, keepRecording = false, progressiveCaptions = true)
        val base = "http://127.0.0.1:9888/"
        val args = tvTranscodeArgs(base + "source", media, options, java.io.File("."), base + "overlay")
        assertEquals("[v]", args[args.indexOf("-map") + 1])
        assertTrue("-sn" in args)
        assertTrue(args.contains("event"))
        assertTrue(args.none { it.contains("delete_segments") })
    }
}
