package moe.twicestans.anigui.android.tv

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class TvVideoFidelityTest {
    @get:Rule val temp = TemporaryFolder()
    private val audio = TvTrack(1, 0, "Áudio", "flac")
    private val source = TvMedia(3840, 2160, 24000.0 / 1001, 3200, listOf(audio), emptyList(),
        "video/x-matroska", "smpte2084", "hevc", primaries = "bt2020", transfer = "smpte2084",
        matrix = "bt2020nc", range = "tv", pixelFormat = "yuv420p10le", videoBits = 10)
    private val opts = TvOptions(TvProfile.Light, 720, 2500, 0, 128, audio, null, null, false)

    @Test fun filterAndEncoderKeepSourceCadenceWithoutForcingAnIntegerRate() {
        val film = source.copy(fps = 12.0, hdrTransfer = null, transfer = "bt709", primaries = "bt709",
            matrix = "bt709", range = "pc")
        for (fps in listOf(12.0, 24000.0 / 1001)) {
            val args = tvTranscodeArgs("http://127.0.0.1/input", film.copy(fps = fps), opts, temp.root)
            assertEquals("passthrough", args[args.indexOf("-fps_mode") + 1])
            assertEquals("-1", args[args.indexOf("-enc_time_base") + 1])
            assertTrue(args.none { it.contains("fps=") || it == "-r" })
            assertTrue(args[args.indexOf("-vf") + 1].contains("out_range=pc"))
            assertEquals("bt709", args[args.indexOf("-colorspace") + 1])
        }
    }

    @Test fun copyPreservesOnlyEligibleCodecsAndDoesNotAcceptBurnIn() {
        assertEquals(10, tvBitDepth(null, "p010le"))
        assertEquals(10, tvBitDepth("0", "yuv420p10le"))
        val copy = opts.copy(profile = TvProfile.CopyVideo)
        val args = tvTranscodeArgs("http://127.0.0.1/input", source, copy, temp.root)
        assertEquals("copy", args[args.indexOf("-c:v") + 1])
        assertTrue(args.none { it in setOf("-vf", "-force_key_frames", "-color_trc") })
        assertTrue(args[args.indexOf("-bsf:v") + 1].contains("transfer_characteristics=16"))
        assertEquals(3840 to 2160, tvTargetResolution(source, copy))
        assertFalse(tvCanCopyVideo(source.copy(dolbyVision = true)))
        assertThrows(IllegalArgumentException::class.java) {
            tvTranscodeArgs("http://127.0.0.1/input", source, copy.copy(sidecar = "/private/test.ass"), temp.root)
        }
    }

    @Test fun fourKHevcCopyKeepsTenBitPqCadenceAndDecodedFramesAcrossArchiveExport() {
        val ffmpeg = System.getenv("ANIGUI_TEST_FFMPEG")
        assumeTrue("Host FFmpeg not configured", !ffmpeg.isNullOrBlank())
        val input = temp.root.resolve("reference.mkv")
        run(requireNotNull(ffmpeg), "-v", "error", "-y", "-f", "lavfi", "-i",
            "color=c=navy:s=3840x2160:r=24000/1001:d=3.2,format=yuv420p10le",
            "-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo:d=3.2", "-c:v", "libx265", "-preset", "ultrafast",
            "-x265-params", "pools=2:frame-threads=1:log-level=error:keyint=24:scenecut=0:colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc",
            "-color_primaries", "bt2020", "-color_trc", "smpte2084", "-colorspace", "bt2020nc", "-color_range", "tv",
            "-c:a", "flac", input.path)
        val originalTags = run("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
            "stream=color_transfer,color_primaries", "-of", "default=nw=1", input.path)
        assertTrue("Input fixture must signal PQ and BT.2020: $originalTags",
            "color_transfer=smpte2084" in originalTags && "color_primaries=bt2020" in originalTags)
        val directory = temp.newFolder()
        val loopback = InetAddress.getByName("127.0.0.1")
        TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }) { tvFile(it, input, "video/x-matroska") }.use { server ->
            run(ffmpeg, *tvTranscodeArgs("http://127.0.0.1:${server.port}/input", source,
                opts.copy(profile = TvProfile.CopyVideo, transport = TvTransport.Dlna), directory).toTypedArray())
        }
        val output = directory.resolve("saved.mp4")
        run(ffmpeg, *tvExportArgs(directory, output, TvContainer.Mp4, separateAudio = true).toTypedArray())
        val probe = run("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
            "stream=codec_name,width,height,pix_fmt,color_transfer,color_primaries,color_space,r_frame_rate",
            "-of", "default=nw=1", output.path)
        for (value in listOf("codec_name=hevc", "width=3840", "height=2160", "pix_fmt=yuv420p10le",
            "color_transfer=smpte2084", "color_primaries=bt2020", "color_space=bt2020nc", "r_frame_rate=24000/1001")) {
            assertTrue(probe, value in probe.lines())
        }
        fun pixels(path: String) = run(ffmpeg, "-v", "error", "-i", path, "-map", "0:v:0",
            "-pix_fmt", "yuv420p10le", "-f", "hash", "pipe:1").trim()
        assertEquals(pixels(input.path), pixels(output.path))
    }

    private fun run(vararg args: String): String {
        val log = temp.newFile()
        val process = ProcessBuilder(*args).redirectErrorStream(true).redirectOutput(log).start()
        try {
            assertTrue("command timed out: ${log.readText()}", process.waitFor(90, TimeUnit.SECONDS))
            assertEquals(log.readText(), 0, process.exitValue())
            return log.readText()
        } finally { if (process.isAlive) process.destroyForcibly() }
    }
}
