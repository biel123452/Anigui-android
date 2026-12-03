package moe.twicestans.anigui.android.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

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
