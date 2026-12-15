package moe.twicestans.anigui.android.data

import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import java.net.InetAddress
import kotlin.concurrent.thread
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class RealDebridTest {
    private val seen = mutableListOf<Request>()
    private val bodies = mutableListOf<String>()

    private fun api(handler: (Request) -> Pair<Int, String>): RealDebridApi {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            seen += req
            val sink = Buffer()
            req.body?.writeTo(sink)
            bodies += sink.readUtf8()
            val (code, body) = handler(req)
            Response.Builder().request(req).protocol(okhttp3.Protocol.HTTP_1_1).code(code).message("fixture")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }
        return RealDebridApi("synthetic-token", "https://api.real-debrid.test/rest/1.0/".toHttpUrl(),
            OkHttpClient.Builder().addInterceptor(interceptor).followRedirects(false).build())
    }

    @Test fun selectedFilesAreMappedBeforeFilteringVideoAndCanBeOpened() = runBlocking {
        val api = api { req ->
            when (req.url.encodedPath) {
                "/rest/1.0/user" -> 200 to """{"username":"fixture","type":"premium","expiration":"2027-01-01"}"""
                "/rest/1.0/torrents" -> 200 to """[{"id":"X1","filename":"Example","status":"downloaded","progress":100,"bytes":600}]"""
                "/rest/1.0/torrents/info/X1" -> 200 to """{
                  "id":"X1","filename":"Example","status":"downloaded",
                  "files":[{"id":7,"path":"/readme.txt","bytes":1,"selected":1},
                  {"id":8,"path":"/video.mkv","bytes":500,"selected":1},{"id":9,"path":"/skip.mkv","selected":0}],
                  "links":["https://host.example/readme","https://host.example/video"]}"""
                "/rest/1.0/unrestrict/link" -> 200 to """{"download":"https://cdn.example/video.mkv"}"""
                else -> error("unexpected path ${req.url.encodedPath}")
            }
        }
        assertEquals("fixture", api.account().username)
        assertEquals("Example", api.torrents(1).rows.single().name)
        val detail = api.detail("X1")
        assertFalse(detail.linksMismatch)
        assertEquals("https://host.example/readme", detail.files[0].link)
        assertEquals("https://host.example/video", detail.files[1].link)
        assertNull(detail.files[2].link)
        assertTrue(detail.files[1].playable)
        assertEquals("https://cdn.example/video.mkv", api.unrestrict(requireNotNull(detail.files[1].link)))
        assertEquals("link=https%3A%2F%2Fhost.example%2Fvideo", bodies.last())
        assertTrue(seen.all { it.header("Authorization") == "Bearer synthetic-token" && it.url.host == "api.real-debrid.test" })
        assertTrue(seen[1].url.queryParameter("page") == "1" && seen[1].url.queryParameter("limit") == "50")
    }

    @Test fun incompleteLinkListNeverMapsOneFileToAnother() = runBlocking {
        val api = api { 200 to """{"status":"downloaded","files":[{"id":1,"path":"/one.mp4","selected":1},
            {"id":2,"path":"/two.mp4","selected":1}],"links":["https://host.example/one"]}""" }
        val detail = api.detail("A")
        assertTrue(detail.linksMismatch)
        assertTrue(detail.files.all { it.link == null })
    }

    @Test fun magnetAndSelectionUseExplicitForms() = runBlocking {
        val hash = "0123456789abcdef0123456789abcdef01234567"
        val magnet = "magnet:?xt=urn:btih:$hash&dn=Example"
        assertTrue(debridValidMagnet(magnet))
        assertFalse(debridValidMagnet("magnet:?xt=urn:btih:bad"))
        val api = api { req ->
            if (req.url.encodedPath.endsWith("addMagnet")) 201 to """{"id":"a1"}""" else 204 to ""
        }
        assertEquals("a1", api.addMagnet(magnet))
        api.selectFiles("a1", setOf(8, 3))
        assertEquals("POST", seen[0].method)
        assertTrue(bodies[0].startsWith("magnet=magnet%3A%3Fxt%3Durn%3Abtih%3A"))
        assertEquals("/rest/1.0/torrents/selectFiles/a1", seen[1].url.encodedPath)
        assertEquals("files=3%2C8", bodies[1])
    }

    @Test fun invalidLinksAndServiceErrorsNeverExposeResponseOrCredentials() = runBlocking {
        assertNull(debridSafeMediaUrl("http://cdn.example/video"))
        assertNull(debridSafeMediaUrl("https://user:pass@cdn.example/video"))
        val api = api { 401 to """{"error":"synthetic-token"}""" }
        try { api.account(); fail("Expected auth failure") }
        catch (e: java.io.IOException) {
            assertTrue(requireNotNull(e.message).contains("Token inválido"))
            assertFalse(requireNotNull(e.message).contains("synthetic-token"))
        }
    }

    @Test fun returnsValidatedDownloadsAndRefusesRedirectsAndMalformedJson() = runBlocking {
        val downloads = api { 200 to """[
            {"id":"d1","filename":"Movie.mp4","filesize":10,"link":"http://host.example/file","download":"https://cdn.example/file"},
            {"id":"d2","filename":"Bad.mp4","download":"http://cdn.example/file"}]""" }.downloads(1)
        assertEquals(1, downloads.rows.size)
        assertEquals("http://host.example/file", downloads.rows.single().original)
        val redirect = api { 302 to """{"token":"synthetic-token"}""" }
        try { redirect.account(); fail("Expected redirect rejection") }
        catch (e: java.io.IOException) { assertTrue(requireNotNull(e.message).contains("HTTP 302")) }
        val malformed = api { 200 to "not json" }
        try { malformed.account(); fail("Expected parse failure") }
        catch (e: java.io.IOException) { assertEquals("Resposta inválida do Real-Debrid.", e.message) }
    }

    @Test fun talksToSyntheticHttpServiceWithAuthenticatedApiRequests() = runBlocking {
        val requests = CopyOnWriteArrayList<String>()
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true, name = "fixture-debrid") {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: java.io.IOException) { break }
                socket.use {
                    it.soTimeout = 3000
                    val reader = it.getInputStream().bufferedReader()
                    val request = reader.readLine() ?: return@use
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val line = reader.readLine() ?: return@use
                        if (line.isEmpty()) break
                        headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
                    }
                    val chars = CharArray(headers["content-length"]?.toIntOrNull() ?: 0)
                    var offset = 0
                    while (offset < chars.size) {
                        val n = reader.read(chars, offset, chars.size - offset)
                        if (n < 0) break
                        offset += n
                    }
                    val path = request.split(' ')[1].substringBefore('?')
                    requests.add("${request.substringBefore(' ')} $path ${headers["authorization"]} ${String(chars)}")
                    val json = when (path) {
                        "/rest/1.0/user" -> """{"username":"Local","type":"premium"}"""
                        "/rest/1.0/torrents" -> """[{"id":"x","filename":"Local video","status":"downloaded"}]"""
                        "/rest/1.0/torrents/info/x" -> """{"id":"x","filename":"Local video","status":"downloaded","files":[{"id":4,"path":"/episode.mp4","selected":1}],"links":["https://host.example/video"]}"""
                        "/rest/1.0/unrestrict/link" -> """{"download":"https://cdn.example/video.mp4"}"""
                        else -> "{}"
                    }.toByteArray()
                    it.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.size}\r\nConnection: close\r\n\r\n").toByteArray() + json)
                }
            }
        }
        try {
            val base = "http://127.0.0.1:${server.localPort}/rest/1.0/".toHttpUrl()
            val api = RealDebridApi("test-token", base)
            assertEquals("Local", api.account().username)
            assertEquals("x", api.torrents(1).rows.single().id)
            val video = api.detail("x").files.single()
            assertEquals("https://cdn.example/video.mp4", api.unrestrict(requireNotNull(video.link)))
            assertEquals(4, requests.size)
            assertTrue(requests.all { it.contains("Bearer test-token") })
            assertTrue(requests.last().contains("link=https%3A%2F%2Fhost.example%2Fvideo"))
        } finally {
            server.close()
            worker.join(2000)
        }
    }
}
