package moe.twicestans.lumetelatv

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import okhttp3.ResponseBody.Companion.toResponseBody

class StudioProtocolTest {
    @Test fun themeBackdropsOnlyUseApprovedMediaHostAndSafeArtwork() {
        val details = parseStudioTitleDetails(JSONObject("""{"background":"https://s4.anilist.co/file/anilistcdn/media/anime/banner/test.jpg",
            "themes":[{"label":"Encerramento 1","url":"https://v.animethemes.moe/Chihiro-ED1.webm","audioUrl":"https://a.animethemes.moe/Chihiro-ED1.ogg"},
            {"label":"Link externo","url":"https://v.animethemes.moe.fake/ED1.webm"}]}"""))
        assertTrue(details.background.isNotEmpty())
        assertEquals("Encerramento 1", details.themes.single().label)
        assertEquals("https://a.animethemes.moe/Chihiro-ED1.ogg", details.themes.single().audioUrl)
        assertFalse(moe.twicestans.lumetela.preview.isAnimeThemeVideo("http://v.animethemes.moe/ED1.webm"))
        assertFalse(moe.twicestans.lumetela.preview.isAnimeThemeVideo("https://v.animethemes.moe/ED1.webm?token=secret"))
    }

    @Test fun trailerDelegatesFullscreenToTheAppAndRejectsInjectedIds() {
        val html = moe.twicestans.lumetela.preview.trailerHtml("1mfnhu8sO5k")
        assertTrue(html.contains("https://www.youtube-nocookie.com/embed/1mfnhu8sO5k?"))
        assertTrue(html.contains("fs=0"))
        assertFalse(html.contains("allowfullscreen"))
        assertThrows(IllegalArgumentException::class.java) {
            moe.twicestans.lumetela.preview.trailerHtml("<iframe>")
        }
    }

    @Test fun catalogMetadataAndSourceSizesArePresentedSafely() {
        val page = parseStudioPage(JSONObject("""{"items":[{"id":"0123456789abcdef0123456789abcdef","name":"Filme","folder":true,"kind":"movie","poster":"https://images.metahub.space/poster/small/tt1234567/img","year":"2020","detail":"Filme"}]}"""))
        val title = page.items.single()
        assertEquals("movie", title.kind)
        assertTrue(safePoster(title.poster))
        assertFalse(safePoster("http://images.metahub.space/poster/x"))
        assertFalse(safePoster("https://images.metahub.space.evil.example/poster/x"))
        assertFalse(safePoster("https://images.metahub.space/poster/x?secret=1"))
        val details = parseStudioTitleDetails(JSONObject("""{"description":"Sinopse","trailers":["geFtxCSz8xI","https://invalid","geFtxCSz8xI"]}"""))
        assertEquals("Sinopse", details.description)
        assertEquals(listOf("geFtxCSz8xI"), details.trailers)
        assertEquals("1,23 GB", sourceSize(title.copy(sizeBytes = 1_230_000_000)))
        assertEquals("5.2 GiB", sourceSize(title.copy(detail = "Filme\n💾 5.2 GiB")))
        assertNull(sourceSize(title.copy(detail = "1080p")))
    }
    @Test fun remoteControlsToggleOnlyOnceAndSeekWithinVideo() {
        for (key in listOf(23, 66, 160, 85)) {
            assertEquals(RemoteAction.TOGGLE, remoteAction(key, 0))
            assertEquals(RemoteAction.NONE, remoteAction(key, 1))
        }
        assertEquals(RemoteAction.SEEK_BACK, remoteAction(21, 2))
        assertEquals(RemoteAction.SEEK_FORWARD, remoteAction(22, 0))
        assertEquals(RemoteAction.NONE, remoteAction(4, 0))
        assertEquals(0, seekTarget(4_000, 100_000, -10_000))
        assertEquals(100_000, seekTarget(95_000, 100_000, 10_000))
        assertEquals(15_000, seekTarget(5_000, -1, 10_000))
    }
    @Test fun nativeOptionsPreserveServerDefaultsAndSendAllConversionFields() {
        val state = JSONObject().put("phase", "Configure").put("session", "abcdefghijkl")
            .put("webConfigure", true).put("canCopy", true).put("hasVideoRate", true)
            .put("audioTracks", org.json.JSONArray().put(JSONObject().put("id", 3).put("label", "Japonês")))
            .put("subtitleTracks", org.json.JSONArray().put(JSONObject().put("id", 5).put("label", "Português")))
            .put("defaults", JSONObject().put("profile", "Custom").put("height", 720).put("bitrate", 2500)
                .put("fps", 0).put("audio", 3).put("subtitle", 5).put("browser", false).put("keep", false))
        val config = requireNotNull(parseStudioStatus(state).configuration)
        val options = defaultStudioOptions(config)
        val request = options.json()
        assertEquals("Custom", request.getString("profile"))
        assertEquals(720, request.getInt("height"))
        assertEquals(2500, request.getInt("bitrate"))
        assertEquals(3, request.getInt("audio"))
        assertEquals(5, request.getInt("subtitle"))
        assertFalse(request.getBoolean("browser"))
        assertFalse(request.getBoolean("keep"))
        for (field in listOf("fps", "audioFormat", "channels", "audioRate", "container", "sourceBitrate", "sourceAudio", "mp4", "progressive")) {
            assertTrue(field, request.has(field))
        }
    }
    @Test fun nativeLibraryUsesOpaqueIdsAndAllSourcesUseSameEntryFormat() {
        val good = "0123456789abcdef0123456789abcdef"
        val page = parseStudioPage(JSONObject().put("title", "Acervo").put("items", org.json.JSONArray()
            .put(JSONObject().put("id", good).put("name", "Episódio 1").put("playable", true))
            .put(JSONObject().put("id", "../../private").put("name", "inválido"))))
        assertEquals("Acervo", page.title)
        assertEquals(1, page.items.size)
        assertEquals(good, page.items.single().id)
        assertTrue(page.items.single().playable)
    }
    @Test fun journeyAppearsOnlyDuringActivePreparationBeforePlayback() {
        val data = JSONObject().put("session", "abcdefghijkl").put("phase", "Preparing")
        val preparing = parseStudioStatus(data)
        assertTrue(shouldShowJourney(true, true, preparing))
        assertFalse(shouldShowJourney(false, true, preparing))
        assertFalse(shouldShowJourney(true, false, preparing))
        assertFalse(shouldShowJourney(true, true, null))
        for (phase in listOf("Encoding", "Finalizing")) {
            data.put("phase", phase)
            assertTrue(phase, shouldShowJourney(true, true, parseStudioStatus(data)))
            data.put("ready", true)
            assertFalse(phase, shouldShowJourney(true, true, parseStudioStatus(data)))
            data.put("ready", false)
        }
        for (phase in listOf("Configure", "Original", "Ready", "Error", "Incomplete")) {
            data.put("phase", phase)
            assertFalse(phase, shouldShowJourney(true, true, parseStudioStatus(data)))
        }
        data.put("phase", "Preparing").put("session", "")
        assertFalse(shouldShowJourney(true, true, parseStudioStatus(data)))
    }
    @Test fun acceptsOnlyPrivatePhoneAddressesAndStudioPort() {
        assertEquals("http://192.168.1.42:8766", studioOrigin("192.168.1.42"))
        assertEquals("http://172.16.0.2:8766", studioOrigin("http://172.16.0.2:8766/"))
        for (input in listOf("127.0.0.1", "8.8.8.8", "172.32.1.1", "192.168.01.2",
            "https://192.168.1.1", "http://192.168.1.1:80", "http://user@192.168.1.2",
            "192.168.1.2/path", "192.168.1.256", "192.168.1.2?x=1", "example.com")) {
            assertNull(input, studioOrigin(input))
        }
    }
    @Test fun preventsNavigationToOtherHostsAndCredentials() {
        val origin = "http://192.168.1.2:8766"
        assertTrue(sameStudioOrigin(origin, "$origin/media/abcdefghijkl/live.m3u8"))
        assertFalse(sameStudioOrigin(origin, "http://192.168.1.3:8766/"))
        assertFalse(sameStudioOrigin(origin, "http://192.168.1.2:80/"))
        assertFalse(sameStudioOrigin(origin, "http://user@192.168.1.2:8766/"))
        assertFalse(sameStudioOrigin(origin, "https://192.168.1.2:8766/"))
    }
    @Test fun selectsTheCorrectLiveAndCompletedStreams() {
        val data = JSONObject().put("session", "abcdefghijkl").put("phase", "Encoding").put("ready", true)
        assertEquals("media/abcdefghijkl/live.m3u8", parseStudioStatus(data).media)
        data.put("subtitleInBrowser", true)
        assertEquals("media/abcdefghijkl/master.m3u8", parseStudioStatus(data).media)
        data.put("published", 30000)
        assertEquals("media/abcdefghijkl/vod-master.m3u8", parseStudioStatus(data).media)
        data.put("phase", "Original")
        assertEquals("media/abcdefghijkl/original", parseStudioStatus(data).media)
        data.put("session", "../../secret")
        assertNull(parseStudioStatus(data).media)
    }
    @Test fun reportsPreparationAndConfiguration() {
        val state = JSONObject().put("phase", "Configure").put("session", "abcdefghijkl")
            .put("prefetch", JSONObject().put("phase", "Downloading").put("bytes", 50).put("total", 100))
        val status = parseStudioStatus(state)
        assertTrue(status.needsConfiguration)
        assertTrue(status.preparingNext)
        assertEquals("Preparando: 50%", status.preparationText)
        assertNull(status.media)
    }
}

class StudioClientTest {
    private fun client(requests: MutableList<okhttp3.Request>, code: Int = 200): StudioClient {
        val http = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests.add(request)
            val text = when {
                request.url.encodedPath == "/status" -> """{"phase":"Original","session":"abcdefghijkl"}"""
                request.url.encodedPath.endsWith("search") -> """{"title":"Acervo","items":[]}"""
                else -> ""
            }
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(code).message("fixture").body(text.toResponseBody()).build()
        }.build()
        return StudioClient("http://192.168.1.42:8766", http)
    }
    private fun body(request: okhttp3.Request): JSONObject {
        val buffer = okio.Buffer()
        requireNotNull(request.body).writeTo(buffer)
        return JSONObject(buffer.readUtf8())
    }
    @Test fun nextAndPreparePreserveStudioOriginAndSession() = kotlinx.coroutines.runBlocking<Unit> {
        val requests = mutableListOf<okhttp3.Request>()
        val origin = "http://192.168.1.42:8766"
        val client = client(requests)
        assertEquals("media/abcdefghijkl/original", client.status().media)
        client.command("abcdefghijkl", "prepare")
        client.command("abcdefghijkl", "next")
        assertEquals(listOf("/status", "/control/abcdefghijkl/prepare", "/control/abcdefghijkl/next"),
            requests.map { it.url.encodedPath })
        assertEquals(listOf("POST", "POST"), requests.drop(1).map { it.method })
        assertTrue(requests.drop(1).all { it.header("Origin") == origin })
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { client.command("../bad", "next") }
        }
    }
    @Test fun nativeSearchSelectionAndConfigurationUseJsonAndSameOrigin() = kotlinx.coroutines.runBlocking<Unit> {
        val requests = mutableListOf<okhttp3.Request>()
        val origin = "http://192.168.1.42:8766"
        val client = client(requests)
        val page = client.command("abcdefghijkl", "search", JSONObject().put("source", "acervo").put("query", "anime"))
        assertEquals("Acervo", page.getString("title"))
        client.command("abcdefghijkl", "select", JSONObject().put("source", "downloads").put("id", "0123456789abcdef0123456789abcdef"))
        client.command("abcdefghijkl", "configure", StudioOptions(audio = 3, subtitle = 5).json())
        assertEquals(listOf("/control/abcdefghijkl/search", "/control/abcdefghijkl/select", "/control/abcdefghijkl/configure"), requests.map { it.url.encodedPath })
        assertTrue(requests.all { it.header("Origin") == origin && it.body?.contentType().toString().startsWith("application/json") })
        assertEquals("anime", body(requests[0]).getString("query"))
        assertEquals("downloads", body(requests[1]).getString("source"))
        assertEquals(5, body(requests[2]).getInt("subtitle"))
    }
    @Test fun refusesRedirectsAndUnrelatedCommands() = kotlinx.coroutines.runBlocking<Unit> {
        val client = client(mutableListOf(), 302)
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            kotlinx.coroutines.runBlocking { client.status() }
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { client.command("abcdefghijkl", "delete") }
        }
    }
}
