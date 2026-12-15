package moe.twicestans.anigui.android.tv

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class TvStreamingTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun siteWithoutVideoPublishesSessionButNoMediaRoutes() {
        val session = "abcdefghijkl"
        val state = TvState(TvPhase.Browsing, sessionId = session)
        TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }) { req ->
            tvRoute(req, "/", "", state, "application/octet-stream",
                { _, _ -> error("No original video") }, null) { "Estúdio".toByteArray() }
        }.use { server ->
            request(server, "/").useConnection { assertEquals("Estúdio", inputStream.bufferedReader().readText()) }
            request(server, "/status").useConnection {
                val status = org.json.JSONObject(inputStream.bufferedReader().readText())
                assertEquals(session, status.getString("session"))
                assertEquals("Browsing", status.getString("phase"))
                assertFalse(status.getBoolean("ready"))
                assertFalse(status.getBoolean("mp4"))
            }
            listOf("/original", "/media/$session/live.m3u8", "/media/$session/video.mp4").forEach { path ->
                request(server, path).useConnection { assertEquals(404, responseCode) }
            }
        }
    }

    @Test fun rangeRequestsCanSeekWithoutLeakingAdjacentBytes() {
        val source = temp.newFile("sample.mp4").apply { writeBytes(ByteArray(100) { it.toByte() }) }
        val prefix = "/tvTestKey/"
        TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }) { req ->
            tvRoute(req, prefix, "sample", TvState(TvPhase.Original), "video/mp4",
                { request, mime -> tvFile(request, source, mime) }, temp.root) { error("No assets requested") }
        }.use { server ->
            request(server, prefix + "original", range = "bytes=5-13").useConnection {
                assertEquals(206, responseCode)
                assertEquals("bytes 5-13/100", getHeaderField("Content-Range"))
                assertEquals(9, contentLength)
                assertArrayEquals(ByteArray(9) { (it + 5).toByte() }, inputStream.readBytes())
            }
            request(server, prefix + "original", method = "HEAD").useConnection {
                assertEquals(200, responseCode)
                assertEquals(100, contentLength)
                assertEquals("bytes", getHeaderField("Accept-Ranges"))
                assertEquals(-1, inputStream.read())
            }
            request(server, prefix + "original", range = "bytes=101-").useConnection {
                assertEquals(416, responseCode)
                assertEquals("bytes */100", getHeaderField("Content-Range"))
            }
        }
    }

    @Test fun tvRoutesExposeOnlyTheActiveSessionAndSelectedOutput() {
        val source = temp.newFile("private.mp4").apply { writeText("private data") }
        val directory = temp.newFolder("tv").apply { resolve("part-000000.ts").writeText("segment") }
        val prefix = "/tvTestKey/"
        TvHttp(loopback, peerAllowed = { true }) { req ->
            tvRoute(req, prefix, "sample", TvState(TvPhase.Encoding), "video/mp4",
                { request, mime -> tvFile(request, source, mime) }, directory) { name -> name.toByteArray() }
        }.use { server ->
            request(server, "/other/part-000000.ts").useConnection { assertEquals(404, responseCode) }
            request(server, prefix + "original").useConnection { assertEquals(404, responseCode) }
            request(server, prefix + "part-000000.ts.tmp").useConnection { assertEquals(404, responseCode) }
            request(server, prefix + "part-000000.ts").useConnection { assertEquals("segment", inputStream.bufferedReader().readText()) }
            request(server, prefix.dropLast(1)).useConnection {
                assertEquals(308, responseCode)
                assertEquals(prefix, getHeaderField("Location"))
            }
        }
    }

    @Test fun fixedAddressOpensRootAndRejectsAHostAlias() {
        fun server(port: Int) = TvHttp(loopback, port, peerAllowed = { it.isLoopbackAddress }, requireLocalHost = true) { req ->
            tvRoute(req, "/", "test", TvState(TvPhase.Encoding), "video/mp4",
                { _, _ -> error("Original is not available") }, temp.root) { "Local TV".toByteArray() }
        }
        val port = server(0).use {
            request(it, "/").useConnection { assertEquals("Local TV", inputStream.bufferedReader().readText()) }
            request(it, "/input").useConnection { assertEquals(404, responseCode) }
            Socket(loopback, it.port).use { socket ->
                socket.soTimeout = 3000
                socket.getOutputStream().write("GET / HTTP/1.1\r\nHost: unrelated.example\r\n\r\n".toByteArray())
                assertEquals("HTTP/1.1 400 Bad Request", socket.getInputStream().bufferedReader().readLine())
            }
            it.port
        }
        server(port).use {
            request(it, "/").useConnection { assertEquals(200, responseCode) }
        }
    }

    @Test fun acceptsOnlyPeersInTheWifiSubnet() {
        val phone = InetAddress.getByName("192.168.31.10")
        assertTrue(sameSubnet(phone, InetAddress.getByName("192.168.31.70"), 25))
        assertFalse(sameSubnet(phone, InetAddress.getByName("192.168.31.170"), 25))
        assertFalse(sameSubnet(phone, InetAddress.getByName("192.168.32.10"), 24))
        assertFalse(sameSubnet(phone, InetAddress.getByName("::1"), 24))
    }

    @Test fun suffixAndLargeRangesAvoidOverflow() {
        assertEquals(TvRange(8, 9), tvRange("bytes=-2", 10))
        assertEquals(TvRange(0, 9), tvRange("bytes=0-9223372036854775807", 10))
        assertNull(tvRange("bytes=0-9223372036854775808", 10))
        assertNull(tvRange("bytes=9-8", 10))
        assertNull(tvRange("bytes=0-1,4-7", 10))
    }

    @Test fun reportedSuccessNeedsAllSegmentsAndAnActualFullDuration() {
        val folder = temp.newFolder("completion")
        val short = buildString {
            append("#EXTM3U\n#EXT-X-PLAYLIST-TYPE:EVENT\n")
            repeat(6) {
                val name = "part-%06d.ts".format(it)
                folder.resolve(name).writeText("segment")
                append("#EXTINF:2.000000,\n$name\n")
            }
        }
        val playlist = folder.resolve("live.m3u8")
        playlist.writeText(short)
        assertFalse(tvReadPlaylist(folder).isComplete(12_000))
        playlist.appendText("#EXT-X-ENDLIST\n")
        val result = tvReadPlaylist(folder)
        assertEquals(12_000, result.durationMs)
        assertTrue(result.isComplete(12_040))
        assertFalse(result.isComplete(1_437_000))
        folder.resolve("part-000004.ts").delete()
        assertFalse(tvReadPlaylist(folder).isComplete(12_000))
    }

    @Test fun finalRoutesUseSessionScopedVodAndRefuseInterruptedPlayback() {
        val folder = temp.newFolder("vod")
        folder.resolve("live.m3u8").writeText("#EXTM3U\n#EXT-X-PLAYLIST-TYPE:EVENT\n#EXTINF:2,\npart-000000.ts\n#EXT-X-ENDLIST\n")
        folder.resolve("master.m3u8").writeText("#EXTM3U\n#EXT-X-MEDIA:URI=\"live_vtt.m3u8\"\nlive.m3u8\n")
        val base = "/media/abcdefghjkmn/"
        val session = TvState(TvPhase.Ready, encodedMs = 2_000, hasHls = true, subtitleInBrowser = true, sessionId = "abcdefghjkmn")
        fun route(path: String, state: TvState = session) = tvRoute(TvRequest(false, path, null), "/", "sample",
            state, "video/mp4", { _, _ -> error("Original not available") }, folder) { byteArrayOf() }
        route(base + "vod.m3u8").use {
            assertEquals(200, it.status)
            val text = it.body!!.bufferedReader().readText()
            assertTrue(text.contains("#EXT-X-PLAYLIST-TYPE:VOD"))
            assertFalse(text.contains("#EXT-X-PLAYLIST-TYPE:EVENT"))
        }
        route(base + "vod-master.m3u8").use {
            val text = it.body!!.bufferedReader().readText()
            assertTrue(text.contains("vod_vtt.m3u8"))
            assertTrue(text.contains("\nvod.m3u8\n"))
        }
        assertEquals(404, route("/media/oldsession00/live.m3u8").status)
        assertEquals(404, route(base + "vod.m3u8", session.copy(phase = TvPhase.Encoding)).status)
        assertEquals(404, route(base + "live.m3u8", session.copy(phase = TvPhase.Incomplete)).status)
    }

    @Test fun ffmpegResumesACloudReadThatDropsAfterTheOpening() {
        val binary = System.getenv("ANIGUI_TEST_FFMPEG")
        assumeTrue("Set ANIGUI_TEST_FFMPEG to run this integration test", !binary.isNullOrBlank())
        val ffmpeg = requireNotNull(binary)
        val fixture = temp.newFolder("reconnect")
        val source = fixture.resolve("remote.mkv")
        ffmpeg(ffmpeg, "-y", "-f", "lavfi", "-i", "testsrc2=s=320x180:r=24:d=36",
            "-f", "lavfi", "-i", "sine=f=440:r=48000:d=36", "-c:v", "libx264", "-preset", "ultrafast",
            "-c:a", "flac", source.path)
        val bytes = source.readBytes()
        val cutoff = bytes.size / 3
        val dropped = AtomicBoolean(false)
        val resumed = AtomicBoolean(false)
        TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }) { req ->
            val size = bytes.size.toLong()
            val range = req.range?.let { tvRange(it, size) } ?: TvRange(0, size - 1)
            tvSeekable(req, size, "video/x-matroska") { start ->
                if (start == cutoff.toLong()) resumed.set(true)
                val end = if (start == 0L && dropped.compareAndSet(false, true)) cutoff else (range.end + 1).toInt()
                ByteArrayInputStream(bytes, start.toInt(), end - start.toInt())
            }
        }.use { input ->
            val video = media.copy(durationMs = 36_000)
            val args = tvTranscodeArgs("http://127.0.0.1:${input.port}/input", video,
                opts.copy(audioTrack = TvTrack(1, 0, "FLAC", "flac")), fixture)
                .map { if (it == "h264_mediacodec") "libx264" else it }
            ffmpeg(ffmpeg, *args.toTypedArray())
        }
        assertTrue("Expected a new HTTP request at the byte after the drop", dropped.get() && resumed.get())
        assertTrue(tvReadPlaylist(fixture).isComplete(36_000))
    }

    @Test fun bitmapTrackUsesDecodedOverlayAndNoSeparateSubtitleStream() {
        val img = TvTrack(5, 2, "PGS", "hdmv_pgs_subtitle")
        val args = tvTranscodeArgs("http://127.0.0.1:8766/id/input", media, opts.copy(subtitle = img), temp.root)
        assertTrue(args[args.indexOf("-filter_complex") + 1].startsWith("[0:V:0][0:5]overlay=eof_action=pass"))
        assertTrue("-sn" in args)
        assertTrue("h264_mediacodec" in args)
    }

    @Test fun styledAssIsBurnedFromSelectedTrackAndRemuxedToMp4() {
        val ffmpeg = System.getenv("ANIGUI_TEST_FFMPEG")
        assumeTrue("Set ANIGUI_TEST_FFMPEG to run this integration test", !ffmpeg.isNullOrBlank())
        val folder = temp.newFolder("encode")
        val first = folder.resolve("red.ass").apply { writeText(ass("0000FF")) }
        val second = folder.resolve("green.ass").apply { writeText(ass("00FF00")) }
        val source = folder.resolve("source.mkv")
        val attachment = folder.resolve("attachment.bin").apply { writeText("attachment fixture") }
        ffmpeg(requireNotNull(ffmpeg), "-y", "-f", "lavfi", "-i", "color=c=black:s=320x180:r=24:d=9",
            "-i", first.path, "-i", second.path, "-map", "0:v", "-map", "1:s", "-map", "2:s",
            "-c:v", "libx264", "-c:s", "ass", "-attach", attachment.path,
            "-metadata:s:t:0", "mimetype=application/octet-stream", source.path)
        val out = temp.newFolder("encoded")
        TvHttp(loopback, peerAllowed = { true }) { req -> tvFile(req, source, "video/x-matroska") }.use { server ->
            val styled = opts.copy(subtitle = TvTrack(2, 1, "ASS", "ass"))
            val url = "http://127.0.0.1:${server.port}/test/input"
            val extracted = folder.resolve("selected.mkv")
            ffmpeg(ffmpeg, *tvExtractSubtitleArgs(url, requireNotNull(styled.subtitle), extracted).toTypedArray())
            val args = tvTranscodeArgs(url, media, styled.copy(sidecar = extracted.path), out)
                .map { if (it == "h264_mediacodec") "libx264" else it }.toMutableList()
            args.add(args.indexOf("-i"), "-re")
            val (encoder, log) = runFfmpeg(ffmpeg, args)
            val prefix = "/tvTestKey/"
            try {
                TvHttp(loopback, peerAllowed = { true }) { req ->
                    tvRoute(req, prefix, "sample", TvState(TvPhase.Encoding), "video/mp4",
                        { _, _ -> error("Original is not available while encoding") }, out) { error("No assets requested") }
                }.use { lan ->
                    val playlist = out.resolve("live.m3u8")
                    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
                    while (!playlist.exists() && encoder.isAlive && System.nanoTime() < deadline) Thread.sleep(30)
                    assertTrue("No HLS playlist was published while encoding: ${log.readText()}", encoder.isAlive && playlist.exists())
                    request(lan, prefix + "live.m3u8").useConnection {
                        val manifest = inputStream.bufferedReader().readText()
                        assertTrue(manifest.contains("part-000000.ts"))
                        assertFalse(manifest.contains("#EXT-X-ENDLIST"))
                    }
                    request(lan, prefix + "part-000000.ts").useConnection {
                        assertTrue(inputStream.readBytes().isNotEmpty())
                    }
                }
                awaitFfmpeg(encoder, log)
            } finally {
                if (encoder.isAlive) encoder.destroyForcibly()
            }
        }
        assertTrue(out.resolve("live.m3u8").readText().contains("#EXT-X-ENDLIST"))
        assertTrue(out.listFiles()!!.count { it.extension == "ts" } >= 2)
        ffmpeg(ffmpeg, *tvMp4Args(out).toTypedArray())
        val frame = folder.resolve("frame.rgb")
        ffmpeg(ffmpeg, "-ss", "1", "-i", out.resolve("finish.tmp").path, "-frames:v", "1",
            "-pix_fmt", "rgb24", "-f", "rawvideo", "-y", frame.path)
        val bytes = frame.readBytes()
        assertEquals(320 * 180 * 3, bytes.size)
        val colors = bytes.asList().chunked(3)
        assertTrue(colors.count { (it[1].toInt() and 255) > 130 && (it[0].toInt() and 255) < 80 } > 1_000)
        assertTrue(colors.none { (it[0].toInt() and 255) > 160 && (it[1].toInt() and 255) < 65 })
    }

    @Test fun hdrBurnInPublishesHlsWithoutZscaleAndSupportsNv12() {
        val binary = System.getenv("ANIGUI_TEST_FFMPEG")
        assumeTrue("Set ANIGUI_TEST_FFMPEG to run this integration test", !binary.isNullOrBlank())
        val ffmpeg = requireNotNull(binary)
        val folder = temp.newFolder("hdr-burn")
        val subtitle = folder.resolve("styled.ass").apply { writeText(ass("00FF00")) }
        val source = folder.resolve("source.mkv")
        ffmpeg(ffmpeg, "-y", "-f", "lavfi", "-i", "color=c=black:s=320x180:r=24000/1001:d=5",
            "-i", subtitle.path, "-map", "0:v", "-map", "1:s", "-c:v", "libx264", "-pix_fmt", "yuv420p10le",
            "-color_primaries", "bt2020", "-color_trc", "smpte2084", "-colorspace", "bt2020nc", "-c:s", "ass", source.path)
        val out = temp.newFolder("hdr-hls")
        TvHttp(loopback, peerAllowed = { true }) { req -> tvFile(req, source, "video/x-matroska") }.use { input ->
            val url = "http://127.0.0.1:${input.port}/input"
            val track = TvTrack(1, 0, "ASS", "ass")
            val extracted = folder.resolve("captions.mkv")
            ffmpeg(ffmpeg, *tvExtractSubtitleArgs(url, track, extracted).toTypedArray())
            val args = tvTranscodeArgs(url, media.copy(fps = 24000.0 / 1001, hdrTransfer = "smpte2084"),
                opts.copy(maxFps = 0, subtitle = track, sidecar = extracted.path), out,
                encoderInput = TvEncoderInput.Semiplanar)
            assertTrue(args.none { "zscale" in it })
            assertEquals("nv12", args[args.indexOf("-pix_fmt") + 1])
            ffmpeg(ffmpeg, *args.map { if (it == "h264_mediacodec") "libx264" else it }.toTypedArray())
        }
        assertTrue(tvReadPlaylist(out).isComplete(5_000))
        val frame = folder.resolve("frame.rgb")
        ffmpeg(ffmpeg, "-ss", "1", "-i", out.resolve("live.m3u8").path, "-frames:v", "1",
            "-pix_fmt", "rgb24", "-f", "rawvideo", "-y", frame.path)
        val bytes = frame.readBytes()
        assertEquals(320 * 180 * 3, bytes.size)
        val green = bytes.indices.step(3).count { i ->
            (bytes[i + 1].toInt() and 255) > 130 && (bytes[i].toInt() and 255) < 80
        }
        assertTrue("The ASS styling should be visible in HLS pixels", green > 1_000)
    }

    @Test fun streamsSparseTextSubtitlesAndVideoTogetherBeforeEndOfInput() {
        val binary = System.getenv("ANIGUI_TEST_FFMPEG")
        assumeTrue("Set ANIGUI_TEST_FFMPEG to run this integration test", !binary.isNullOrBlank())
        val ffmpeg = requireNotNull(binary)
        val fixture = temp.newFolder("quick")
        val subtitle = fixture.resolve("styled.ass").apply {
            val drawing = ass("00FF00")
            writeText(drawing.lines().dropLast(1).joinToString("\n") + "\n" +
                "Dialogue: 0,0:00:08.00,0:00:10.00,Default,,0,0,0,,Legenda tardia\n")
        }
        val source = fixture.resolve("source.mkv")
        ffmpeg(ffmpeg, "-y", "-f", "lavfi", "-i", "color=c=black:s=320x180:r=24:d=11",
            "-i", subtitle.path, "-map", "0:v", "-map", "1:s", "-c:v", "libx264", "-c:s", "ass", source.path)
        val out = temp.newFolder("quick-out")
        val fast = opts.copy(subtitle = TvTrack(1, 0, "Styled", "ass"), subtitleInBrowser = true)
        TvHttp(loopback, peerAllowed = { true }) { request -> tvFile(request, source, "video/x-matroska") }.use { input ->
            val args = tvTranscodeArgs("http://127.0.0.1:${input.port}/input", media.copy(durationMs = 11_000), fast, out)
                .map { if (it == "h264_mediacodec") "libx264" else it }.toMutableList()
            args.add(args.indexOf("-i"), "-re")
            val (encoder, log) = runFfmpeg(ffmpeg, args)
            try {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(7)
                val master = out.resolve("master.m3u8")
                while (!master.exists() && encoder.isAlive && System.nanoTime() < deadline) Thread.sleep(30)
                assertTrue("Video blocked by the first caption: ${log.readText()}", master.exists() && encoder.isAlive)
                assertTrue(master.readText().contains("TYPE=SUBTITLES"))
                assertFalse(out.resolve("live.m3u8").readText().contains("#EXT-X-ENDLIST"))
                TvHttp(loopback, peerAllowed = { true }) { req ->
                    val state = TvState(TvPhase.Encoding, subtitleInBrowser = true)
                    tvRoute(req, "/", "sample", state, "video/mp4",
                        { _, _ -> error("Original is not available") }, out) { error("Unexpected asset") }
                }.use { public ->
                    request(public, "/live_vtt.m3u8").useConnection { assertEquals(200, responseCode) }
                    request(public, "/live0.vtt").useConnection {
                        assertTrue(contentType.startsWith("text/vtt"))
                        assertTrue(inputStream.bufferedReader().readText().startsWith("WEBVTT\nX-TIMESTAMP-MAP="))
                    }
                    request(public, "/source.mkv").useConnection { assertEquals(404, responseCode) }
                }
                awaitFfmpeg(encoder, log)
            } finally {
                if (encoder.isAlive) encoder.destroyForcibly()
            }
        }
        assertTrue(out.resolve("live.m3u8").readText().contains("#EXT-X-ENDLIST"))
        assertFalse(out.resolve("live.m3u8").readText().contains("#EXT-X-DISCONTINUITY"))
        assertTrue(out.listFiles()!!.any { it.extension == "vtt" && it.readText().contains("Legenda tardia") })
        ffmpeg(ffmpeg, *tvMp4Args(out).toTypedArray())
        assertTrue(out.resolve("finish.tmp").length() > 0)
    }

    private val loopback get() = InetAddress.getByName("127.0.0.1")
    private val media get() = TvMedia(320, 180, 24.0, 9000, emptyList(), emptyList(), "video/x-matroska")
    private val opts get() = TvOptions(TvProfile.Light, 720, 2500, 30, 160, null, null, null, true)

    @Test fun temporaryStreamingKeepsTheEntireSessionForSiteAndDlna() {
        val binary = System.getenv("ANIGUI_TEST_FFMPEG")
        assumeTrue("Set ANIGUI_TEST_FFMPEG", !binary.isNullOrBlank())
        val ffmpeg = requireNotNull(binary)
        val source = temp.root.resolve("source.mp4")
        ffmpeg(ffmpeg, "-y", "-f", "lavfi", "-i", "testsrc2=s=96x64:r=24:d=12",
            "-c:v", "libx264", source.path)
        val out = temp.newFolder()
        TvHttp(loopback, peerAllowed = { true }) { req -> tvFile(req, source, "video/mp4") }.use { input ->
            val args = tvTranscodeArgs("http://127.0.0.1:${input.port}/input", media, opts.copy(keepRecording = false), out)
                .map { if (it == "h264_mediacodec") "libx264" else it }
            assertTrue(args.contains("event"))
            assertFalse(args.any { it.contains("delete_segments") })
            ffmpeg(ffmpeg, *args.toTypedArray())
        }
        assertTrue(out.resolve("part-000000.ts").exists())
        assertTrue(out.resolve("live.m3u8").readText().contains("part-000000.ts"))
        assertTrue(out.listFiles()!!.count { it.extension == "ts" } >= 5)
        assertFalse(out.resolve(TvArchiveAudio).exists())
        assertFalse(out.resolve("video.mp4").exists())
        assertTrue(tvLiveResult(out, rolling = false, encodedMs = 12_000).isComplete(12_000))
        assertFalse(tvLiveResult(out, rolling = false, encodedMs = 12_000).isComplete(60_000))
        val live = TvDlnaLive(out, rolling = false)
        assertTrue(live.available)
        live.finish(true)
        val first = out.resolve("part-000000.ts").readBytes()
        live.serve(TvRequest(false, "/", null)).use { response ->
            assertArrayEquals(first, response.body!!.readNBytes(first.size))
        }
    }

    @Test fun subtitleProgressDoesNotDoubleCountRetriesOrSeeks() {
        val progress = TvReadProgress()
        fun consume(start: Long, end: Long) {
            val data = ByteArray((end - start + 1).toInt())
            progress.wrap(TvResponse(206, length = data.size.toLong(), range = "bytes $start-$end/100",
                body = data.inputStream())).use { it.body!!.readBytes() }
        }
        consume(90, 99)
        assertEquals(10, tvProgressPercent(progress.snapshot().bytes, progress.snapshot().total))
        consume(0, 19)
        consume(10, 20)
        assertEquals(31, tvProgressPercent(progress.snapshot().bytes, progress.snapshot().total))
        assertNull(tvProgressPercent(1, null))
    }

    private fun request(server: TvHttp, path: String, range: String? = null, method: String = "GET") =
        (URI("http://127.0.0.1:${server.port}$path").toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = method
            connectTimeout = 3_000
            readTimeout = 3_000
            range?.let { setRequestProperty("Range", it) }
        }

    private fun HttpURLConnection.useConnection(block: HttpURLConnection.() -> Unit) {
        try { block() } finally { disconnect() }
    }

    private fun ffmpeg(binary: String, vararg args: String) {
        val (encoder, log) = runFfmpeg(binary, args.toList())
        awaitFfmpeg(encoder, log)
    }

    private fun runFfmpeg(binary: String, args: List<String>): Pair<Process, File> {
        val log = Files.createTempFile(temp.root.toPath(), "ffmpeg-", ".log").toFile()
        val process = ProcessBuilder(listOf(binary, "-v", "error", "-nostdin") + args)
            .redirectErrorStream(true).redirectOutput(log).start()
        return process to log
    }

    private fun awaitFfmpeg(process: Process, log: File) {
        if (!process.waitFor(25, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            fail("FFmpeg integration timed out")
        }
        assertEquals(log.readText(), 0, process.exitValue())
    }

    private fun ass(color: String) = """
        [Script Info]
        ScriptType: v4.00+
        PlayResX: 320
        PlayResY: 180

        [V4+ Styles]
        Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
        Style: Default,DejaVu Sans,20,&H00FFFFFF,&H00000000,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,0,0,7,0,0,0,1

        [Events]
        Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
        Dialogue: 0,0:00:00.10,0:00:08.00,Default,,0,0,0,,{\an7\pos(20,20)\1c&H$color&\p1}m 0 0 l 80 0 l 80 50 l 0 50
    """.trimIndent()
}
