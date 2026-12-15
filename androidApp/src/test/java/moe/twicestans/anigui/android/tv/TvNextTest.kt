package moe.twicestans.anigui.android.tv

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.Socket
import java.io.File

class TvNextTest {
    private val audio = TvTrack(2, 1, "2 · jpn · FLAC", "flac", 900000, 2)
    private val subtitle = TvTrack(4, 1, "2 · por · ASS", "ass")
    private val options = TvOptions(TvProfile.Balanced, 1080, 5500, 0, 160, audio, subtitle, null, true,
        transport = TvTransport.Web, keepRecording = true)
    private fun media(a: List<TvTrack>, s: List<TvTrack>) = TvMedia(1280, 720, 23.976, 10000, a, s, "video/x-matroska")
    @Test fun queueHasNoNextAtEnd() {
        val q = TvQueue(listOf(TvQueueItem("01", "a/01"), TvQueueItem("02", "a/02")), 0)
        assertEquals("02", q.next?.title)
        assertNull(q.advance().next)
    }
    @Test fun mapsSelectedTracksToNewStreamIndicesAndKeepsSettings() {
        val a = audio.copy(index = 5); val sub = subtitle.copy(index = 6)
        val mapped = tvNextOptions(options, media(listOf(a), listOf(sub)))!!
        assertEquals(options.copy(audioTrack = a, subtitle = sub), mapped)
    }
    @Test fun mismatchedOrMissingTracksAndSidecarsRequireReview() {
        assertNull(tvNextOptions(options, media(listOf(audio), emptyList())))
        assertNull(tvNextOptions(options, media(listOf(audio.copy(label = "2 · eng · FLAC")), listOf(subtitle))))
        assertNull(tvNextOptions(options.copy(sidecar = "content://subtitle"), media(listOf(audio), listOf(subtitle))))
        assertNull(tvNextOptions(options.copy(keepSourceBitrate = true), media(listOf(audio), listOf(subtitle))))
    }
    @Test fun onlySameOriginCanPostEpisodeCommands() {
        val addr = InetAddress.getByName("127.0.0.1")
        var calls = 0
        val server = TvHttp(addr, peerAllowed = { true }, requireLocalHost = true) { req ->
            if (req.post) { calls++; TvResponse(200) } else TvResponse(404)
        }
        server.use {
            fun send(command: String, method: String, origin: String?): Int {
                Socket(addr, server.port).use { socket ->
                    val host = "127.0.0.1:${server.port}"
                    val headers = "$method /control/abcdefghijkl/$command HTTP/1.1\r\nHost: $host\r\n" +
                        (origin?.let { "Origin: $it\r\n" } ?: "") + "Content-Length: 0\r\n\r\n"
                    socket.getOutputStream().write(headers.toByteArray())
                    return socket.getInputStream().bufferedReader().readLine().split(' ')[1].toInt()
                }
            }
            for (command in listOf("next", "prepare")) {
                assertEquals(400, send(command, "POST", "http://evil.example"))
                assertEquals(400, send(command, "POST", null))
                assertEquals(404, send(command, "GET", null))
                assertEquals(200, send(command, "POST", "http://127.0.0.1:${server.port}"))
            }
            assertEquals(400, send("unknown", "POST", "http://127.0.0.1:${server.port}"))
            assertEquals(2, calls)
        }
    }
}
