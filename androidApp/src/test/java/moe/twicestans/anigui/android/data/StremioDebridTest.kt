package moe.twicestans.anigui.android.data

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class StremioDebridTest {
    private val secret = "fixture-real-debrid-key"
    private val manifest = "https://torrentio.strem.fun/providers=example|realdebrid=$secret/manifest.json"
    private val config get() = requireNotNull(TorrentioConfig.parse(manifest))
    private val resolver = "https://torrentio.strem.fun/resolve/realdebrid/$secret/hash/null/2/example.mkv"
    private val direct = "https://ams1.download.real-debrid.com/d/fixture/example.mkv"
    private val calls = mutableListOf<Request>()
    private fun api(reply: (Request) -> Response) = StremioDebridApi(
        OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
            val request = chain.request()
            calls += request
            reply(request)
        }.build()
    )

    private fun response(req: Request, json: String = "{}", code: Int = 200, location: String? = null): Response =
        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("Fixture")
            .body(json.toResponseBody("application/json".toMediaType()))
            .apply { location?.let { header("Location", it) } }.build()

    @Test fun importsOnlyConfiguredTorrentioOverTrustedHttps() {
        assertNotNull(TorrentioConfig.parse(manifest.replace("https://", "stremio://")))
        assertNotNull(TorrentioConfig.parse(manifest.replace("|", "%7C")))
        assertNull(TorrentioConfig.parse(manifest.replace("torrentio.strem.fun", "torrentio.strem.fun.example")))
        assertNull(TorrentioConfig.parse(manifest.replace("realdebrid", "premiumize")))
        assertNull(TorrentioConfig.parse(manifest.replace("https://", "http://")))
        assertNull(TorrentioConfig.parse(manifest + "?redirect=elsewhere"))
        assertNull(TorrentioConfig.parse("https://torrentio.strem.fun/manifest.json"))
    }

    @Test fun recommendationsUseOfficialCatalogCdnInsteadOfRedirecting() = runBlocking {
        val api = api { req ->
            assertNull(req.header("Authorization"))
            assertEquals("cinemeta-catalogs.strem.io", req.url.host)
            response(req, """{"metas":[{"id":"tt1234567","name":"Filme","type":"movie"}]}""")
        }
        assertEquals("Filme", api.catalog(StremioKind.Movie, StremioShelf.Popular).single().name)
        api.catalog(StremioKind.Movie, StremioShelf.Featured, skip = 50)
        api.catalog(StremioKind.Movie, StremioShelf.Animation, skip = 50)
        assertEquals(listOf("/top/catalog/movie/top.json", "/imdbRating/catalog/movie/imdbRating/skip=50.json",
            "/top/catalog/movie/top/genre=Animation&skip=50.json"), calls.map { it.url.encodedPath })
    }

    @Test fun matchesArtworkToUnambiguousTitleAndYear() {
        fun movie(id: String, title: String, year: String) =
            StremioTitle(id, StremioKind.Movie, title, null, year, "")
        val original = movie("tt0083658", "Blade Runner", "1982")
        val remake = movie("tt1234567", "Blade Runner", "2001")
        val sequel = movie("tt1856101", "Blade Runner 2049", "2017")
        val titles = listOf(original, remake, sequel)
        assertNull(findCinemetaArtworkMatch("Blade Runner", titles))
        assertNull(findCinemetaArtworkMatch("Blade Runner (2020)", titles))
        assertEquals(original, findCinemetaArtworkMatch("Blade Runner (1982)", titles))
        assertEquals(sequel, findCinemetaArtworkMatch("Blade Runner 2049", titles))
        assertTrue(isCinemetaBackground("https://images.metahub.space/background/medium/tt1856101/img"))
        assertFalse(isCinemetaBackground("https://images.metahub.space.example/background/medium/tt1856101/img"))
    }

    @Test fun movieDetailsUseFullArtworkAndPreserveCatalogSynopsis() = runBlocking {
        val poster = "https://images.metahub.space/poster/small/tt0384537/img"
        val backdrop = "https://images.metahub.space/background/medium/tt0384537/img"
        val catalog = StremioTitle("tt0384537", StremioKind.Movie, "Silent Hill", poster, "2006", "Sinopse do catálogo")
        val details = api { req -> response(req, """
            {"meta":{"id":"tt0384537","type":"movie","name":"Silent Hill","background":"$backdrop",
            "runtime":"125 min","imdbRating":"6.5","genres":["Horror","Mystery"],
            "trailers":[{"source":"1mfnhu8sO5k"}]}}
        """.trimIndent()) }.details(catalog)
        assertEquals(poster, details.title.poster)
        assertEquals(backdrop, details.title.background)
        assertEquals(catalog.description, details.title.description)
        assertEquals("125 min", details.title.runtime)
        assertEquals("6.5", details.title.rating)
        assertEquals(listOf("Horror", "Mystery"), details.title.genres)
        assertEquals(listOf("1mfnhu8sO5k"), details.trailers)
    }

    @Test fun catalogsUseCinemetaAndSeriesUseExactEpisodeIdentifiers() = runBlocking {
        val api = api { req ->
            assertEquals("v3-cinemeta.strem.io", req.url.host)
            assertNull(req.header("Authorization"))
            when (req.url.pathSegments.first()) {
                "catalog" -> {
                    assertEquals(listOf("catalog", "series", "top", "search=A&B / ação&skip=50.json"), req.url.pathSegments)
                    assertNull(req.url.query)
                    response(req, """{"metas":[{"name":"Série","id":"tt1234567","type":"series","poster":"https://images.metahub.space/poster/small/tt1234567/img"},{"name":"Inválido","id":"other","type":"series"}]}""")
                }
                "meta" -> response(req, """{"meta":{"name":"Série","id":"tt1234567","type":"series","description":"Sinopse completa","trailers":[{"source":"geFtxCSz8xI"},{"source":"https://bad"}],"trailerStreams":[{"ytId":"geFtxCSz8xI"},{"ytId":"dZOaI_Fn5o4"}],"videos":[{"id":"tt1234567:2:3","season":2,"episode":3},{"id":"tt9876543:1:1","season":1,"episode":1},{"id":"tt1234567:1:9","season":1,"episode":9,"name":"Final"}]}}""")
                else -> error("Unexpected route")
            }
        }
        val item = api.catalog(StremioKind.Series, StremioShelf.Featured, "A&B / ação", 50).single()
        assertNotNull(item.poster)
        val details = api.details(item)
        assertEquals(listOf("tt1234567:1:9", "tt1234567:2:3"), details.episodes.map { it.id })
        assertEquals("Sinopse completa", details.title.description)
        assertEquals(listOf("geFtxCSz8xI", "dZOaI_Fn5o4"), details.trailers)
    }

    @Test fun presentsOnlyCachedSourcesAndResolvesToMediaWithoutAddonCredential() = runBlocking {
        val api = api { req ->
            assertNull(req.header("Authorization"))
            assertEquals("torrentio.strem.fun", req.url.host)
            when {
                req.url.pathSegments.last() == "manifest.json" ->
                    response(req, """{"id":"com.stremio.torrentio.addon"}""")
                req.url.pathSegments.last() == "tt1234567:1:9.json" -> {
                    assertEquals("stream", req.url.pathSegments[1])
                    assertEquals("series", req.url.pathSegments[2])
                    response(req, """{"streams":[
                        {"name":"[RD+] Torrentio 1080p","title":"release $secret","url":"$resolver","behaviorHints":{"videoSize":1234567890}},
                        {"name":"[RD download] Torrentio","url":"$resolver"},
                        {"name":"[RD+] Other","url":"https://other.example/movie.mp4"},
                        {"name":"Torrent","infoHash":"hash"}
                    ]}""")
                }
                else -> {
                    assertEquals(resolver, req.url.toString())
                    assertEquals("bytes=0-0", req.header("Range"))
                    response(req, code = 302, location = direct)
                }
            }
        }
        api.checkConfig(config)
        val source = api.sources(config, StremioKind.Series, "tt1234567:1:9").single()
        assertEquals(1234567890L, source.sizeBytes)
        assertFalse(source.detail.contains(secret))
        val media = api.resolve(config, source)
        assertEquals(direct, media)
        assertFalse(media.contains(secret))
        assertEquals(3, calls.size)
    }

    @Test fun rejectsAddonNoticeAndExternalRedirectWithoutFollowingThem() {
        val locations = listOf("/messages/downloading.mp4", "https://untrusted.example/movie.mkv",
            "https://ams1.download.real-debrid.com/d/$secret/movie.mkv")
        for (location in locations) {
            val api = api { req -> response(req, code = 302, location = location) }
            val source = TorrentioSource("Fonte", "", okhttp3.HttpUrl.Builder().scheme("https")
                .host("torrentio.strem.fun").encodedPath("/realdebrid/$secret/hash/null/2/example.mkv").build())
            val failure = assertThrows(IOException::class.java) { runBlocking { api.resolve(config, source) } }
            assertFalse(failure.message.orEmpty().contains(secret))
        }
        assertEquals(locations.size, calls.size)
    }
}
