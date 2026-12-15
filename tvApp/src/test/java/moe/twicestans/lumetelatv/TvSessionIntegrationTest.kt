package moe.twicestans.lumetelatv

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class TvSessionIntegrationTest {
    @Test fun nativeClientSearchesSelectsConfiguresAndRequestsNextOverHttp() = runBlocking {
        val origin = "http://192.168.1.42:8766"
        val id = "0123456789abcdef0123456789abcdef"
        val seen = CopyOnWriteArrayList<String>()
        val failure = AtomicReference<Throwable?>(null)
        var session = "aaaaaaaaaaaa"
        var phase = "Original"
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: java.io.IOException) { break }
                socket.use {
                    try {
                        it.soTimeout = 5000
                        val input = BufferedInputStream(it.getInputStream())
                        fun line(): String {
                            val bytes = ByteArrayOutputStream()
                            while (true) {
                                val byte = input.read()
                                if (byte < 0 || byte == 10) break
                                if (byte != 13) bytes.write(byte)
                            }
                            return bytes.toString("UTF-8")
                        }
                        val parts = line().split(' ')
                        val headers = mutableMapOf<String, String>()
                        while (true) {
                            val header = line()
                            if (header.isEmpty()) break
                            headers[header.substringBefore(':').lowercase()] = header.substringAfter(':').trim()
                        }
                        val size = headers["content-length"]?.toInt() ?: 0
                        val body = ByteArray(size)
                        var read = 0
                        while (read < size) { val n = input.read(body, read, size - read); check(n > 0); read += n }
                        val path = parts[1]
                        val action = path.substringAfterLast('/')
                        check(path == "/status" || (parts[0] == "POST" && headers["origin"] == origin && path.startsWith("/control/$session/"))) {
                            "Requisição inesperada: ${parts[0]} $path, origem ${headers["origin"]}"
                        }
                        var reply = ""
                        if (path == "/status") {
                            val data = JSONObject().put("session", session).put("phase", phase).put("ready", phase == "Encoding")
                            if (phase == "Configure") data.put("webConfigure", true)
                                .put("audioTracks", org.json.JSONArray().put(JSONObject().put("id", 3).put("label", "Japonês")))
                                .put("subtitleTracks", org.json.JSONArray().put(JSONObject().put("id", 5).put("label", "Português")))
                            reply = data.toString()
                        } else {
                            seen.add(action)
                            when (action) {
                                "search" -> {
                                    val payload = JSONObject(String(body, Charsets.UTF_8))
                                    check(payload.getString("source") == "stremio" && payload.getString("query") == "anime")
                                    reply = JSONObject().put("title", "Resultados").put("items", org.json.JSONArray().put(
                                        JSONObject().put("id", id).put("name", "Episódio").put("playable", true))).toString()
                                }
                                "select" -> {
                                    check(JSONObject(String(body, Charsets.UTF_8)).getString("id") == id)
                                    session = "bbbbbbbbbbbb"; phase = "Configure"
                                }
                                "details" -> {
                                    val payload = JSONObject(String(body, Charsets.UTF_8))
                                    check(payload.getString("source") == "stremio" && payload.getString("id") == id)
                                    reply = JSONObject().put("name", "Filme").put("description", "Sinopse")
                                        .put("trailers", org.json.JSONArray().put("geFtxCSz8xI")).toString()
                                }
                                "configure" -> {
                                    val payload = JSONObject(String(body, Charsets.UTF_8))
                                    check(payload.getInt("audio") == 3 && payload.getInt("subtitle") == 5 && !payload.getBoolean("browser"))
                                    phase = "Encoding"
                                }
                                "next" -> { session = "cccccccccccc"; phase = "Original" }
                            }
                        }
                        val bytes = reply.toByteArray(Charsets.UTF_8)
                        it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray() + bytes)
                    } catch (e: Throwable) { failure.set(e); e.printStackTrace() }
                }
            }
        }
        try {
            val http = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                chain.proceed(request.newBuilder().url("http://127.0.0.1:${server.localPort}${request.url.encodedPath}").build())
            }.build()
            val client = StudioClient(origin, http)
            val initial = client.status()
            assertEquals("media/aaaaaaaaaaaa/original", initial.media)
            val page = parseStudioPage(client.command(initial.session, "search", JSONObject().put("source", "stremio").put("query", "anime")))
            assertEquals("Episódio", page.items.single().name)
            val details = parseStudioTitleDetails(client.command(initial.session, "details", JSONObject().put("source", "stremio").put("id", id)))
            assertEquals("Sinopse", details.description)
            assertEquals(listOf("geFtxCSz8xI"), details.trailers)
            client.command(initial.session, "select", JSONObject().put("source", "stremio").put("id", id))
            val config = client.status()
            assertEquals("bbbbbbbbbbbb", config.session)
            assertNotNull(config.configuration)
            client.command(config.session, "configure", StudioOptions(audio = 3, subtitle = 5, captionMode = "burn").json())
            val ready = client.status()
            assertEquals("media/bbbbbbbbbbbb/live.m3u8", ready.media)
            client.command(ready.session, "prepare")
            client.command(ready.session, "next")
            assertEquals("media/cccccccccccc/original", client.status().media)
            assertEquals(listOf("search", "details", "select", "configure", "prepare", "next"), seen)
            assertNull(failure.get())
        } finally { server.close(); worker.join(1000) }
    }
}
