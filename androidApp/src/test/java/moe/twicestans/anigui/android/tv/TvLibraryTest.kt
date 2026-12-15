package moe.twicestans.anigui.android.tv

import org.json.JSONObject
import kotlinx.coroutines.runBlocking
import moe.twicestans.anigui.android.data.AniFile
import moe.twicestans.anigui.android.data.DirectoryListing
import moe.twicestans.anigui.android.data.SearchHit
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.Socket

class TvLibraryTest {
    private val audio = TvTrack(3, 0, "Japanese", "aac", 160000, 2)
    private val subtitle = TvTrack(5, 0, "Português", "ass")
    private val media = TvMedia(1920, 1080, 23.976, 20000, listOf(audio), listOf(subtitle), "video/mp4", videoCodec = "h264", videoBitrateBps = 4000000)
    private fun payload() = JSONObject().put("profile", "Balanced").put("height", 1080).put("bitrate", 5500)
        .put("fps", 0).put("audio", 3).put("subtitle", 5).put("audioFormat", "Aac")
        .put("channels", 2).put("audioRate", 160).put("container", "Mp4")
        .put("keep", true).put("mp4", true).put("browser", false)
    @Test fun convertsOnlySelectedProbedTracksAndKeepsDestination() {
        val options = tvWebOptions(media, payload(), "content://folder")
        assertEquals(audio, options.audioTrack)
        assertEquals(subtitle, options.subtitle)
        assertEquals("content://folder", options.saveFolder)
        assertFalse(options.subtitleInBrowser)
        assertEquals(TvTransport.Web, options.transport)
    }
    @Test fun rejectsMissingTracksAndUnsupportedCopyBurn() {
        assertThrows(IllegalArgumentException::class.java) { tvWebOptions(media, payload().put("subtitle", 900), null) }
        assertThrows(IllegalArgumentException::class.java) { tvWebOptions(media, payload().put("profile", "CopyVideo"), null) }
        assertThrows(IllegalArgumentException::class.java) { tvWebOptions(media.copy(videoCodec = "vp9"), payload().put("profile", "CopyVideo"), null) }
        assertThrows(IllegalArgumentException::class.java) { tvWebOptions(media, payload().put("profile", "Custom").put("bitrate", 999999), null) }
    }
    @Test fun libraryUsesOpaqueIdsAndBuildsNaturallyOrderedEpisodeQueue() = runBlocking {
        val files = listOf(AniFile("Episode 10.mkv", false, 1, "", "mkv"),
            AniFile("Episode 2.mkv", false, 1, "", "mkv"), AniFile("notes.txt", false, 1, "", "txt"))
        val library = TvLibrary({ path -> DirectoryListing(path, null, files) },
            { listOf(SearchHit("Episode 2.mkv", "series/Episode 2.mkv", "file")) })
        val result = library.search("Episode")
        val item = result.getJSONArray("items").getJSONObject(0)
        val id = item.getString("id")
        assertFalse(result.toString().contains("series/Episode"))
        val queue = library.selection(id)
        assertEquals("Episode 2.mkv", queue.items[queue.index].title)
        assertEquals("Episode 10.mkv", queue.next?.title)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { library.selection("series/Episode 2.mkv") } }
        Unit
    }
    @Test fun pairedSelectionValidatesAgainstThePhoneLibrary() = runBlocking {
        val folder = "Animes/Chihiro"
        val files = listOf(AniFile("Chihiro.mkv", false, 1, "", "mkv"),
            AniFile("Trilha.m4a", false, 1, "", "m4a"), AniFile("Sinopse.txt", false, 1, "", "txt"))
        val library = TvLibrary({ path -> DirectoryListing(path, null, if (path == folder) files else emptyList()) },
            { emptyList() })
        assertEquals("$folder/Chihiro.mkv", library.selectionPath("$folder/Chihiro.mkv").items.single().remotePath)
        assertEquals("Trilha.m4a", library.selectionPath("$folder/Trilha.m4a").items.single().title)
        for (name in listOf("../Chihiro.mkv", "Sinopse.txt", "Removido.mkv", "Outra pasta/Chihiro.mkv")) {
            assertThrows(IllegalArgumentException::class.java) { runBlocking { library.selectionPath("$folder/$name") } }
        }
    }
    @Test fun artworkUsesRegisteredTitleParentAndSkipsAlphabetFolders() = runBlocking {
        val library = TvLibrary({ path -> DirectoryListing(path, null, emptyList()) }, {
            listOf(SearchHit("E01.mkv", "Animes/Letra S/Spirited Away/E01.mkv", "file"),
                SearchHit("Letra S", "Animes/Letra S", "folder"))
        })
        val results = library.search("Spirited").getJSONArray("items")
        assertEquals("Animes/Letra S/Spirited Away", library.artworkPath(results.getJSONObject(0).getString("id")))
        assertNull(library.artworkPath(results.getJSONObject(1).getString("id")))
        assertThrows(IllegalArgumentException::class.java) { library.artworkPath("Animes/Letra S/Spirited Away") }
        Unit
    }
    @Test fun searchRecoversMislabeledChihiroFolderAndOpensItsFicha() = runBlocking {
        val title = "Sen to Chihiro no Kamikakushi"
        val path = "Animes/Letra S/$title"
        val library = TvLibrary({ parent ->
            DirectoryListing(parent, null, when (parent) {
                "Animes/Letra S" -> listOf(AniFile(title, true, 0, "", null))
                path -> listOf(AniFile("Chihiro.mkv", false, 100, "", "mkv"))
                else -> emptyList()
            })
        }, { listOf(SearchHit(title, path, "file"), SearchHit("Não existe", "Animes/Letra S/Não existe", "file")) })
        val rows = library.search("chihiro").getJSONArray("items")
        assertEquals(1, rows.length())
        val hit = rows.getJSONObject(0)
        assertEquals("acervo-title", hit.getString("kind"))
        assertEquals(path, library.titlePath(hit.getString("id")))
        assertTrue(library.browse(hit.getString("id")).getJSONArray("items").getJSONObject(0).getBoolean("playable"))
    }

    @Test fun compatibleThemeOnlyAllowsKnownProvidersAndTakesAudioFromOgg() {
        val audio = "https://a.animethemes.moe/SenToChihiroNoKamikakushi-ED1.ogg"
        val args = tvThemeArgs(audio, java.io.File("example.m4a"), "audio", "h264_mediacodec")
        assertTrue(args.containsAll(listOf("-vn", "aac", "0:a:0")))
        assertThrows(IllegalArgumentException::class.java) {
            tvThemeArgs("http://127.0.0.1/clip", java.io.File("example.mp4"), "video", "h264_mediacodec")
        }
    }

    @Test fun samsungEntryServesTheSameSiteOnlyAtThePublicRoot() {
        val state = TvState(TvPhase.Browsing, sessionId = "abcdefghijkl")
        fun route(path: String, head: Boolean = false) =
            tvRoute(TvRequest(head, path, null), "/", "", state, "video/mp4",
                { _, _ -> error("No source exists") }, null) { asset ->
                assertEquals("index.html", asset)
                "LumeTela".toByteArray()
            }
        val home = route("/").use { it.body?.readBytes() }
        route("/samsung").use {
            assertEquals(200, it.status)
            assertEquals("text/html; charset=utf-8", it.type)
            assertArrayEquals(home, it.body?.readBytes())
        }
        route("/samsung", head = true).use { assertNull(it.body); assertEquals(200, it.status) }
        route("/media/abcdefghijkl/samsung").use { assertEquals(404, it.status) }
    }

    @Test fun acceptsOnlySameOriginAndBoundedBodies() {
        val address = InetAddress.getByName("127.0.0.1")
        var received = ""
        val server = TvHttp(address, peerAllowed = { true }, requireLocalHost = true) { request ->
            received = String(request.body ?: ByteArray(0))
            TvResponse(200)
        }
        server.use {
            fun post(origin: String, body: String, action: String = "search"): Int = Socket(address, server.port).use { socket ->
                val bytes = body.toByteArray()
                val headers = "POST /control/abcdefghijkl/$action HTTP/1.1\r\nHost: 127.0.0.1:${server.port}\r\nOrigin: $origin\r\nContent-Length: ${bytes.size}\r\n\r\n"
                socket.getOutputStream().write(headers.toByteArray() + bytes)
                socket.getInputStream().bufferedReader().readLine().split(' ')[1].toInt()
            }
            assertEquals(400, post("http://evil.example", "{}"))
            assertEquals(400, post("http://127.0.0.1:${server.port}", "x".repeat(16385)))
            assertEquals(200, post("http://127.0.0.1:${server.port}", "{\"query\":\"anime\"}"))
            assertEquals("{\"query\":\"anime\"}", received)
            assertEquals(400, post("http://evil.example", "{}", "artwork"))
            assertEquals(200, post("http://127.0.0.1:${server.port}", "{}", "artwork"))
            for (action in listOf("pair", "hybrid")) {
                assertEquals(400, post("http://evil.example", "{}", action))
                assertEquals(200, post("http://127.0.0.1:${server.port}", "{}", action))
            }
        }
    }
}
