package moe.twicestans.anigui.android.tv

import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.Socket
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TvDlnaTest {
    @get:Rule val temp = TemporaryFolder()
    private val loopback = InetAddress.getByName("127.0.0.1")
    private val title = "Anime & filme — 千と千尋 <teste>"
    private val data = "0123456789".toByteArray()

    @Test fun discoversOnlyKnownDeviceTargets() {
        val dlna = device("http://192.168.1.42:8766")
        val search = "M-SEARCH * HTTP/1.1\r\nHost: 239.255.255.250:1900\r\n" +
            "Man: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n"
        assertEquals(TvSsdpSearch("ssdp:all", 2), tvSsdpSearch(search))
        assertNull(tvSsdpSearch(search.replace("239.255.255.250", "192.168.1.42")))
        assertNull(tvSsdpSearch(search.replace("MX: 2", "MX: 0")))
        val direct = search.replace("239.255.255.250", "192.168.1.42").replace("MX: 2\r\n", "")
        assertEquals(TvSsdpSearch("ssdp:all", 1), tvSsdpSearch(direct, "192.168.1.42"))
        assertNull(tvSsdpSearch(direct, "192.168.1.43"))
        val replies = tvSsdpReplies(dlna, "ssdp:all")
        assertEquals(5, replies.size)
        assertTrue(replies.all { it.contains("LOCATION: http://192.168.1.42:8766/dlna/device.xml\r\n") })
        assertEquals(emptyList<String>(), tvSsdpReplies(dlna, "urn:unknown"))
        assertTrue(tvSsdpReplies(dlna, dlna.uuid).single().contains("USN: ${dlna.uuid}\r\n"))
        assertTrue(tvSsdpReplies(dlna, "upnp:rootdevice").single().contains("${dlna.uuid}::upnp:rootdevice"))
    }

    @Test fun tvCanBrowseAndSeekWithoutAccessingOtherFiles() {
        lateinit var dlna: TvDlna
        TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }, requireLocalHost = true, allowDlna = true) {
            dlna.route(it)
        }.use { http ->
            val host = "127.0.0.1:${http.port}"
            dlna = device("http://$host")
            fun get(path: String, headers: String = "") =
                call(http, "GET $path HTTP/1.1\r\nHost: $host\r\n$headers\r\n")
            val description = parse(body(get("/dlna/device.xml")))
            assertEquals("LumeTela TV", description.getElementsByTagName("friendlyName").item(0).textContent)
            assertEquals(2, description.getElementsByTagName("service").length)
            val scpd = parse(body(get("/dlna/content.xml")))
            assertTrue(scpd.getElementsByTagName("action").length >= 4)

            val metadata = parse(body(call(http, soap(host, browse(flag = "BrowseMetadata")))))
            val root = parse(metadata.getElementsByTagName("Result").item(0).textContent)
            assertEquals("LumeTela TV", root.getElementsByTagName("dc:title").item(0).textContent)
            val page = parse(body(call(http, soap(host, browse()))))
            val item = parse(page.getElementsByTagName("Result").item(0).textContent)
            assertEquals(title, item.getElementsByTagName("dc:title").item(0).textContent)
            val res = item.getElementsByTagName("res").item(0)
            assertEquals("0:23:57.000", res.attributes.getNamedItem("duration").nodeValue)
            assertEquals("10", res.attributes.getNamedItem("size").nodeValue)
            val resource = java.net.URI(res.textContent).path
            val partial = get(resource, "Range: bytes=3-5\r\ngetcontentFeatures.dlna.org: 1\r\n")
            assertTrue(partial.startsWith("HTTP/1.1 206"))
            assertTrue(partial.contains("Content-Range: bytes 3-5/10\r\n"))
            assertTrue(partial.contains("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=1;"))
            assertEquals("345", body(partial))
            assertTrue(get("/dlna/video/guess").startsWith("HTTP/1.1 404"))
            assertTrue(get("/").startsWith("HTTP/1.1 404"))
            assertTrue(call(http, "GET /dlna/device.xml HTTP/1.0\r\n\r\n").startsWith("HTTP/1.1 200"))
            val head = call(http, "HEAD $resource HTTP/1.1\r\nHost: $host\r\n\r\n")
            assertTrue(head.contains("Content-Length: 10\r\n"))
            assertEquals("", body(head))
            val emptyPage = parse(body(call(http, soap(host, browse(index = 1)))))
            assertEquals("0", emptyPage.getElementsByTagName("NumberReturned").item(0).textContent)
            assertEquals("1", emptyPage.getElementsByTagName("TotalMatches").item(0).textContent)
            val connection = parse(body(call(http, soap(host, "<u:GetProtocolInfo xmlns:u=\"$connectionType\"/>",
                connectionType, "GetProtocolInfo", "/dlna/connection"))))
            assertTrue(connection.getElementsByTagName("Source").item(0).textContent.startsWith("http-get:*:video/mp4:"))
        }
    }

    @Test fun serverCanBeDiscoveredBeforeMediaIsAvailable() {
        var ready = false
        val video = TvDlnaVideo(title, TvDlnaLiveMime, null, 0, true) { TvResponse(503) }
        val dlna = TvDlna("http://127.0.0.1:8766", video, available = { ready })
        TvHttp(loopback, peerAllowed = { true }, allowDlna = true, serve = dlna::route).use { http ->
            val host = "127.0.0.1:${http.port}"
            assertTrue(tvSsdpReplies(dlna, "ssdp:all").isNotEmpty())
            assertTrue(call(http, "GET /dlna/device.xml HTTP/1.1\r\nHost: $host\r\n\r\n").contains("LumeTela TV"))
            fun result() = parse(body(call(http, soap(host, browse()))))
            val pre = result()
            assertEquals("0", pre.getElementsByTagName("TotalMatches").item(0).textContent)
            assertEquals("0", pre.getElementsByTagName("UpdateID").item(0).textContent)
            ready = true
            val post = result()
            assertEquals("1", post.getElementsByTagName("TotalMatches").item(0).textContent)
            assertEquals("1", post.getElementsByTagName("UpdateID").item(0).textContent)
        }
    }

    @Test fun malformedControlRequestsCannotReachMediaOrOpenXmlFiles() {
        val dlna = device("http://127.0.0.1:8766")
        TvHttp(loopback, peerAllowed = { true }, requireLocalHost = true, allowDlna = true, serve = dlna::route).use { http ->
            val host = "127.0.0.1:${http.port}"
            val dtd = "<!DOCTYPE s:Envelope [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
            val invalid = call(http, soap(host, browse().replace("<ObjectID>0", "<ObjectID>&x;"), prefix = dtd))
            assertTrue(invalid.startsWith("HTTP/1.1 500"))
            assertTrue(invalid.contains("<errorCode>402</errorCode>"))
            assertTrue(call(http, soap("other.example", browse())).startsWith("HTTP/1.1 400"))
            assertTrue(call(http, soap(host, browse(), path = "/")).startsWith("HTTP/1.1 400"))
            assertTrue(call(http, soap(host, browse()).replace("Content-Length:", "Transfer-Encoding: chunked\r\nContent-Length:"))
                .startsWith("HTTP/1.1 400"))
            val oversized = "POST /dlna/content HTTP/1.1\r\nHost: $host\r\nContent-Length: 16385\r\n\r\n"
            assertTrue(call(http, oversized).startsWith("HTTP/1.1 400"))
            val invalidFlag = call(http, soap(host, browse(flag = "Unknown")))
            assertTrue(invalidFlag.contains("<errorCode>402</errorCode>"))
        }
    }

    @Test fun liveResourceHasNoPrematureLengthAndInterruptedEncodingIsNotEof() {
        val live = TvDlnaLive(temp.root)
        val id = java.util.UUID.randomUUID()
        val dlna = TvDlna("http://127.0.0.1:8766", TvDlnaVideo(title, TvDlnaLiveMime, null, 0, true, live::serve), id)
        val resource = "/dlna/video/$id.ts"
        assertEquals(503, dlna.route(TvRequest(false, resource, null)).status)
        temp.newFile("part-000000.ts").writeText("first")
        TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }, requireLocalHost = true, allowDlna = true, serve = dlna::route).use { http ->
            val host = "127.0.0.1:${http.port}"
            val listing = parse(body(call(http, soap(host, browse()))))
            val item = parse(listing.getElementsByTagName("Result").item(0).textContent)
            val res = item.getElementsByTagName("res").item(0)
            assertNull(res.attributes.getNamedItem("size"))
            assertNull(res.attributes.getNamedItem("duration"))
            assertTrue(res.attributes.getNamedItem("protocolInfo").nodeValue.contains("video/mpeg:DLNA.ORG_OP=00"))
            val head = call(http, "HEAD $resource HTTP/1.1\r\nHost: $host\r\nRange: bytes=0-\r\n\r\n")
            assertTrue(head.startsWith("HTTP/1.1 200"))
            assertFalse(head.contains("Content-Length:"))
            assertFalse(head.contains("Accept-Ranges:"))
            Socket(loopback, http.port).use { socket ->
                socket.soTimeout = 2_000
                socket.getOutputStream().write("GET $resource HTTP/1.1\r\nHost: $host\r\n\r\n".toByteArray())
                val input = socket.getInputStream().buffered()
                val prefix = java.io.ByteArrayOutputStream()
                while (!prefix.toString("UTF-8").endsWith("5\r\nfirst\r\n")) {
                    val byte = input.read()
                    assertTrue(byte >= 0 && prefix.size() < 2000)
                    prefix.write(byte)
                }
                assertTrue(prefix.toString("UTF-8").contains("Transfer-Encoding: chunked"))
                live.finish(false)
                assertEquals(-1, input.read()) // Abrupt socket close: no final zero chunk.
            }
            assertEquals(503, dlna.route(TvRequest(false, resource, null)).status)
        }
    }

    @Test fun streamsBeforeConversionEndsAndContinuesPastTwelveSecondsWithBurnedSubtitle() {
        val binary = System.getenv("ANIGUI_TEST_FFMPEG")
        assumeTrue("Set ANIGUI_TEST_FFMPEG", !binary.isNullOrBlank())
        val ffmpeg = requireNotNull(binary)
        fun run(vararg args: String) {
            val log = temp.newFile()
            val process = ProcessBuilder(listOf(ffmpeg, "-v", "error", "-nostdin", "-y") + args)
                .redirectErrorStream(true).redirectOutput(log).start()
            try {
                assertTrue("FFmpeg did not finish", process.waitFor(25, TimeUnit.SECONDS))
                assertEquals(log.readText(), 0, process.exitValue())
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        }
        val source = temp.root.resolve("source.mkv")
        val caption = temp.root.resolve("test.ass").apply {
            writeText("""
                [Script Info]
                ScriptType: v4.00+
                PlayResX: 160
                PlayResY: 90

                [V4+ Styles]
                Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
                Style: Default,Arial,18,&H0000FF00,&H0000FF00,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,0,0,7,0,0,0,1

                [Events]
                Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                Dialogue: 0,0:00:13.00,0:00:15.00,Default,,0,0,0,,{\p1}m 0 0 l 100 0 100 40 0 40
            """.trimIndent() + "\n")
        }
        run("-f", "lavfi", "-i", "color=black:s=160x90:r=24:d=16", "-f", "lavfi", "-i",
            "sine=frequency=440:duration=16", "-i", caption.path, "-map", "0:v", "-map", "1:a", "-map", "2:s",
            "-c:v", "libx264", "-c:a", "flac", "-c:s", "ass", source.path)
        val media = TvMedia(160, 90, 24.0, 16_000, emptyList(), emptyList(), "video/x-matroska")
        TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }) { req -> tvFile(req, source, media.mimeType) }.use { server ->
            val opts = TvOptions(TvProfile.Light, 720, 2_500, 30, 160, TvTrack(1, 0, "FLAC", "flac"),
                TvTrack(2, 0, "ASS", "ass"), null, makeMp4 = false, transport = TvTransport.Dlna)
            val args = tvTranscodeArgs("http://127.0.0.1:${server.port}/input", media, opts, temp.root)
                .map { if (it == "h264_mediacodec") "libx264" else it }
            val command = args.toMutableList().apply { addAll(indexOf("-i"), listOf("-readrate", "2")) }
            val log = temp.newFile()
            val encoder = ProcessBuilder(listOf(ffmpeg) + command).redirectErrorStream(true).redirectOutput(log).start()
            val live = TvDlnaLive(temp.root)
            val id = java.util.UUID.randomUUID()
            val dlna = TvDlna("http://127.0.0.1:8766", TvDlnaVideo(title, TvDlnaLiveMime, null, 0, true, live::serve), id)
            try {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6)
                while (!live.available && encoder.isAlive && System.nanoTime() < deadline) Thread.sleep(25)
                assertTrue("No live output while converting: ${log.readText()}", live.available && encoder.isAlive)
                TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }, allowDlna = true, serve = dlna::route).use { http ->
                    val conn = URI("http://127.0.0.1:${http.port}/dlna/video/$id.ts").toURL().openConnection() as HttpURLConnection
                    try {
                        conn.readTimeout = 5_000
                        conn.setRequestProperty("Range", "bytes=0-")
                        assertEquals(200, conn.responseCode)
                        assertEquals("chunked", conn.getHeaderField("Transfer-Encoding"))
                        assertEquals("video/mpeg", conn.contentType)
                        conn.inputStream.use { stream ->
                            val first = stream.readNBytes(188)
                            assertEquals(188, first.size)
                            assertEquals(0x47.toByte(), first[0])
                            assertTrue("Playback did not start before conversion ended", encoder.isAlive)
                            assertTrue(encoder.waitFor(20, TimeUnit.SECONDS))
                            assertEquals(log.readText(), 0, encoder.exitValue())
                            assertTrue(tvReadPlaylist(temp.root).isComplete(16_000))
                            live.finish(true)
                            temp.root.resolve("received.ts").outputStream().use {
                                it.write(first)
                                stream.copyTo(it)
                            }
                        }
                    } finally {
                        live.finish(false)
                        conn.disconnect()
                    }
                }
            } finally {
                if (encoder.isAlive) encoder.destroyForcibly()
            }
        }
        val transported = temp.root.resolve("received.ts")
        val frame = temp.root.resolve("frame.rgb")
        run("-ss", "14", "-i", transported.path, "-map", "0:v:0", "-frames:v", "1", "-pix_fmt", "rgb24", "-f", "rawvideo", frame.path)
        val rgb = frame.readBytes()
        assertEquals(160 * 90 * 3, rgb.size)
        assertTrue((0 until rgb.size step 3).count { (rgb[it + 1].toInt() and 255) > 180 } > 100)
        run("-ss", "14", "-i", transported.path, "-map", "0:a:0", "-t", "0.50", "-f", "null", "-")

        // End the live session: the archive drops the downloaded source/sidecars but keeps
        // enough of the encoded output to later export the entire movie without re-encoding.
        tvPruneConversion(temp.root)
        assertFalse(source.exists())
        val mp4 = temp.root.resolve("saved.mp4")
        run(*tvMp4Args(temp.root, mp4).toTypedArray())
        run("-ss", "14", "-i", mp4.path, "-map", "0:v:0", "-frames:v", "1",
            "-pix_fmt", "rgb24", "-f", "rawvideo", frame.path)
        assertArrayEquals(rgb, frame.readBytes())
        run("-ss", "14", "-i", mp4.path, "-map", "0:a:0", "-t", "0.50", "-f", "null", "-")
    }

    private fun device(base: String) = TvDlna(base, TvDlnaVideo(title, "video/mp4", 10, 1_437_000, true) {
        tvSeekable(it, data.size.toLong(), "video/mp4") { offset -> ByteArrayInputStream(data.drop(offset.toInt()).toByteArray()) }
    })

    private fun call(http: TvHttp, request: String) = Socket(loopback, http.port).use {
        it.soTimeout = 3_000
        it.getOutputStream().write(request.toByteArray(Charsets.UTF_8))
        it.getInputStream().readBytes().toString(Charsets.UTF_8)
    }

    private fun body(response: String) = response.substringAfter("\r\n\r\n")
    private fun parse(xml: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))

    private fun browse(flag: String = "BrowseDirectChildren", index: Int = 0) =
        "<u:Browse xmlns:u=\"$contentType\"><ObjectID>0</ObjectID><BrowseFlag>$flag</BrowseFlag><Filter>*</Filter>" +
            "<StartingIndex>$index</StartingIndex><RequestedCount>0</RequestedCount><SortCriteria/></u:Browse>"

    private fun soap(
        host: String, payload: String, type: String = contentType, action: String = "Browse",
        path: String = "/dlna/content", prefix: String = ""
    ): String {
        val xml = "$prefix<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body>$payload</s:Body></s:Envelope>"
        return "POST $path HTTP/1.1\r\nHost: $host\r\nContent-Type: text/xml\r\nSOAPAction: \"$type#$action\"\r\n" +
            "Content-Length: ${xml.toByteArray().size}\r\n\r\n$xml"
    }

    private companion object {
        const val contentType = "urn:schemas-upnp-org:service:ContentDirectory:1"
        const val connectionType = "urn:schemas-upnp-org:service:ConnectionManager:1"
    }
}
