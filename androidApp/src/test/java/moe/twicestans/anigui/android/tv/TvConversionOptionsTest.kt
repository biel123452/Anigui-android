package moe.twicestans.anigui.android.tv

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TvConversionOptionsTest {
    @get:Rule val temp = TemporaryFolder()
    private val audio = TvTrack(2, 0, "Japonês", "flac", 531_000, 6)
    private val media = TvMedia(1920, 1080, 59.94, 90_000, listOf(audio), listOf(), "video/x-matroska",
        videoCodec = "hevc", videoBitrateBps = 4_211_391)
    private val opts = TvOptions(TvProfile.Light, 720, 2_500, 30, 256, audio, null, null, false)

    @Test fun sourceBitrateAndAudioQualityReachEncoderInBothTransportModes() {
        for (mode in TvTransport.entries) {
            val settings = opts.copy(keepSourceBitrate = true, transport = mode)
            val args = tvTranscodeArgs("http://127.0.0.1:8080/input", media, settings, temp.root)
            assertEquals("4211391", args[args.indexOf("-b:v") + 1])
            assertEquals("256k", args[args.indexOf("-b:a") + 1])
            assertEquals("2", args[args.indexOf("-ac") + 1])
            assertEquals(1280 to 720, tvTargetResolution(media, settings))
        }
        assertEquals(2_500_000L, tvTargetBitrate(media, opts))
        assertThrows(IllegalArgumentException::class.java) {
            tvTargetBitrate(media.copy(videoBitrateBps = null), opts.copy(keepSourceBitrate = true))
        }
    }

    @Test fun readsReportedTrackRateWithoutFallingBackToContainerRate() {
        assertEquals(3_401_123L, tvReadBitrate("N/A", "0", "3401123"))
        assertEquals(612_345L, tvReadBitrate("612345", "834000"))
        assertNull(tvReadBitrate("N/A", "-1", "2147483648", null))
    }

    @Test fun archiveWithAReadyMp4RemovesPrivateSourceAndRedundantSegments() {
        val dir = temp.newFolder()
        val mp4 = dir.resolve("video.mp4").apply { writeText("ready video") }
        for (name in listOf("cloud-input", "caption.srt", "live.m3u8", "part-000000.ts")) dir.resolve(name).writeText("temp")
        tvPruneConversion(dir)
        assertEquals(listOf("video.mp4"), dir.list().orEmpty().sorted())
        assertEquals("ready video", mp4.readText())
    }

    @Test fun producesAndExportsRequestedAudioAndContainerWithHostFfmpeg() {
        val ffmpeg = System.getenv("ANIGUI_TEST_FFMPEG")
        assumeTrue("Set ANIGUI_TEST_FFMPEG", !ffmpeg.isNullOrBlank())
        val binary = requireNotNull(ffmpeg)
        fun run(args: List<String>): String {
            val log = temp.newFile()
            val process = ProcessBuilder(args).redirectErrorStream(true).redirectOutput(log).start()
            try {
                assertTrue("command timed out", process.waitFor(30, TimeUnit.SECONDS))
                assertEquals(log.readText(), 0, process.exitValue())
                return log.readText()
            } finally { if (process.isAlive) process.destroyForcibly() }
        }
        val source = temp.root.resolve("source.mkv")
        run(listOf(binary, "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=black:s=320x180:r=24:d=5",
            "-f", "lavfi", "-i", "anullsrc=r=48000:cl=5.1", "-t", "5", "-map", "0:v", "-map", "1:a",
            "-c:v", "libx264", "-c:a", "flac", source.path))
        val fixture = media.copy(width = 320, height = 180, fps = 24.0, durationMs = 5000)
        val originalAudio = audio.copy(index = 1, channels = 6, bitrateBps = 256_000)
        val scenarios = listOf(
            Triple(TvContainer.Mp4, TvAudioFormat.Aac, 2),
            Triple(TvContainer.Mkv, TvAudioFormat.Flac, 6),
            Triple(TvContainer.Mkv, TvAudioFormat.Source, 0),
            Triple(TvContainer.Ts, TvAudioFormat.Ac3, 6)
        )
        TvHttp(InetAddress.getByName("127.0.0.1"), peerAllowed = { it.isLoopbackAddress }) {
            tvFile(it, source, "video/x-matroska")
        }.use { server ->
            for ((container, format, channels) in scenarios) {
                val dir = temp.newFolder()
                val settings = opts.copy(audioTrack = originalAudio, audioFormat = format, audioChannels = channels,
                    keepAudioBitrate = format == TvAudioFormat.Source, container = container, audioKbps = 256)
                assertNull(tvAudioProblem(settings))
                val args = tvTranscodeArgs("http://127.0.0.1:${server.port}/input", fixture, settings, dir)
                    .map { if (it == "h264_mediacodec") "libx264" else it }
                run(listOf(binary) + args)
                assertTrue(tvReadPlaylist(dir).isComplete(5000))
                assertTrue(dir.resolve(TvArchiveAudio).length() > 0)
                tvPruneConversion(dir, separateAudio = true)
                val target = dir.resolve("saved.${container.extension}")
                run(listOf(binary) + tvExportArgs(dir, target, container, separateAudio = true))
                val codec = if (format == TvAudioFormat.Source) "flac" else format.name.lowercase()
                val probe = run(listOf("ffprobe", "-v", "error", "-select_streams", "a:0",
                    "-show_entries", "stream=codec_name,channels", "-of", "csv=p=0", target.path))
                assertTrue("expected $codec with ${if (channels == 0) 6 else channels} channels: $probe",
                    probe.trim().lines().any { it == "$codec,${if (channels == 0) 6 else channels}" })
                run(listOf(binary, "-v", "error", "-i", target.path, "-map", "0:a:0", "-f", "null", "-"))
            }
        }
    }

    @Test fun silentNonMp4ExportKeepsSegmentsEvenWhenAWebsiteMp4Exists() {
        val dir = temp.newFolder()
        listOf("video.mp4", "live.m3u8", "part-000000.ts", "cloud-input").forEach { dir.resolve(it).writeText("x") }
        tvPruneConversion(dir, needsSegments = true)
        assertEquals(listOf("live.m3u8", "part-000000.ts"), dir.list().orEmpty().sorted())
    }

    @Test fun rejectsIncompatibleOrUnavailableAudioChoices() {
        assertNotNull(tvAudioProblem(opts.copy(audioFormat = TvAudioFormat.Flac, container = TvContainer.Mp4)))
        assertNotNull(tvAudioProblem(opts.copy(audioFormat = TvAudioFormat.Ac3, audioChannels = 8)))
        assertNotNull(tvAudioProblem(opts.copy(audioFormat = TvAudioFormat.Aac, audioChannels = 1, audioKbps = 640)))
        assertNotNull(tvAudioProblem(opts.copy(audioTrack = audio.copy(bitrateBps = null), keepAudioBitrate = true)))
        assertNull(tvAudioProblem(opts.copy(audioFormat = TvAudioFormat.Source, audioChannels = 0,
            keepAudioBitrate = true, container = TvContainer.Mkv)))
    }
}
