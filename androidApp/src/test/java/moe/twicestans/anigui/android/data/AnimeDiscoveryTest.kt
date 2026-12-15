package moe.twicestans.anigui.android.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

class AnimeDiscoveryTest {
    private val chihiro = DiscoveryAnime(
        199, 199, "Sen to Chihiro no Kamikakushi", "Spirited Away", "千と千尋の神隠し",
        listOf("A Viagem de Chihiro"), null, null, null, "MOVIE", 2001, 91
    )

    @Test fun matchesPortugueseRomanizedAndNativeAliasesButRejectsUnrelatedVersions() {
        assertTrue(chihiro.matchFolder("A VIAGEM DE CHÍHIRO"))
        assertTrue(chihiro.matchFolder("Sen to Chihiro no"))
        assertTrue(chihiro.matchFolder("千と千尋の神隠し"))
        assertFalse(chihiro.matchFolder("Sen to Chihiro"))
        assertFalse(chihiro.matchFolder("Spirited Away 2"))
        assertFalse(chihiro.matchFolder("Chihiro"))
        assertEquals("A Viagem de Chihiro", chihiro.titleFor("a viagem de chíhiro"))
        assertEquals("https://myanimelist.net/anime/199", chihiro.malUrl)
    }

    @Test fun findsAbbreviatedJapaneseFolderFromFileAndDropsDuplicateEditions() = runBlocking {
        val queries = mutableListOf<String>()
        val hits = findAnimeFolders(chihiro) { query ->
            queries.add(query)
            if (query == "Sen to Chihiro no") listOf(
                SearchHit("Spirited Away 720p.mkv", "Animes/Letra S/Sen to Chihiro no/Spirited Away 720p.mkv", "file"),
                SearchHit("Edição Dublada", "Animes/Letra S/Sen to Chihiro no/Edição Dublada", "directory"),
                SearchHit("Spirited Away 2", "Animes/Letra S/Spirited Away 2", "directory")
            ) else emptyList()
        }
        assertEquals(listOf("Sen to Chihiro no Kamikakushi", "Sen to Chihiro no"), queries)
        assertEquals(listOf("Animes/Letra S/Sen to Chihiro no"), hits)
        assertNull(animeFolder("Animes/Letra S"))
    }

    @Test fun recommendationKeepsAliasesForAcervoLookupAndFiltersAdultTitles() = runBlocking {
        val api = AnimeDiscovery(OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"data":{"Media":{"recommendations":{"nodes":[
                    {"mediaRecommendation":{"id":431,"isAdult":false,"title":{"romaji":"Howl no Ugoku Shiro","english":"Howl's Moving Castle"}}},
                    {"mediaRecommendation":{"id":999,"isAdult":true,"title":{"romaji":"Filtered"}}}
                ]}}}}""".toResponseBody()).build()
        }.build())
        val recommendation = api.editorial(199).recommendations.single()
        assertEquals(431, recommendation.id)
        val folder = "Animes/Letra H/Howl no Ugoku Shiro"
        assertEquals(listOf(folder), findAnimeFolders(recommendation) { query ->
            if (query == recommendation.romaji) listOf(SearchHit("Howl no Ugoku Shiro", folder, "directory"))
            else emptyList()
        })
    }

    @Test fun animeThemesOnlyShowsMatchingNonSpoilerOpeningAndEndingVideos() {
        val fixture = org.json.JSONObject("""{"data":{"filterAnimeByExternalSite":[
          {"title":{"romaji":"Sen to Chihiro no Kamikakushi"},"themes":[
            {"type":"ED","entries":[{"nsfw":false,"spoiler":false,"videos":{"nodes":[
              {"link":"https://v.animethemes.moe/SenToChihiroNoKamikakushi-ED1.webm","resolution":1038,"size":73412132,"audio":{"link":"https://a.animethemes.moe/SenToChihiroNoKamikakushi-ED1.ogg"}},
              {"link":"https://v.animethemes.moe.evil.example/ED.webm","resolution":720,"size":1}
            ]}}]},
            {"type":"OP","entries":[{"nsfw":false,"spoiler":true,"videos":{"nodes":[
              {"link":"https://v.animethemes.moe/OP1.webm","resolution":720,"size":100}
            ]}}]}
          ]}
        ]}}""")
        val clips = parseAnimeThemeClips(fixture, chihiro)
        assertEquals("Encerramento 1", clips.single().label)
        assertEquals("https://a.animethemes.moe/SenToChihiroNoKamikakushi-ED1.ogg", clips.single().audioUrl)
        val untrusted = org.json.JSONObject(fixture.toString().replace(
            "https://a.animethemes.moe/", "https://a.animethemes.moe.fake/"))
        assertNull(parseAnimeThemeClips(untrusted, chihiro).single().audioUrl)
        assertTrue(parseAnimeThemeClips(fixture, chihiro.copy(romaji = "Outro", english = null,
            native = null, synonyms = emptyList())).isEmpty())
    }

    @Test fun supportsActualAniListPortraitPathsAndOnlyRecognizesYouTubeWatchUrls() {
        assertTrue(isDiscoveryCharacter("https://s4.anilist.co/file/anilistcdn/character/large/b385-pKGCy3oYWxRa.png"))
        assertTrue(isDiscoveryCharacter("https://s4.anilist.co/file/anilistcdn/staff/large/n95088-BHyqnkadBEqi.png"))
        assertFalse(isDiscoveryCharacter("https://s4.anilist.co.other.example/file/anilistcdn/character/large/portrait.png"))
        assertFalse(isDiscoveryCharacter("https://s4.anilist.co/file/anilistcdn/character/large/portrait.png?private=1"))
        assertEquals("geFtxCSz8xI", moe.twicestans.lumetela.preview.youtubeVideoId("https://www.youtube.com/watch?v=geFtxCSz8xI"))
        assertNull(moe.twicestans.lumetela.preview.youtubeVideoId("https://www.youtube.com.example/watch?v=geFtxCSz8xI"))
    }

    @Test fun distinguishesFilesFromFoldersAndKeepsPathsOutOfPublicLookups() {
        assertTrue(SearchHit("Edição Dublada", "Animes/Edição Dublada", "directory").isFolder())
        assertTrue(SearchHit("Spirited Away.mp4", "Animes/Spirited Away.mp4", "file").isPlayableFile())
        assertFalse(SearchHit("Legenda.srt", "Animes/Legenda.srt", "file").isPlayableFile())
        assertFalse(isPublicAnimeQuery("Animes/Filme"))
        assertFalse(isPublicAnimeQuery("Spirited Away.mkv"))
        assertTrue(isPublicAnimeQuery("A Viagem de Chihiro"))
        assertTrue(isDiscoveryCover("https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/example.jpg"))
        assertFalse(isDiscoveryCover("https://s4.anilist.co.evil.invalid/file/anilistcdn/media/anime/cover/medium/example.jpg"))
        assertFalse(isDiscoveryCover("http://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/example.jpg"))
    }
}
