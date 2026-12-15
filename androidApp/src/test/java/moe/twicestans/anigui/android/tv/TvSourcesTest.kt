package moe.twicestans.anigui.android.tv

import kotlinx.coroutines.runBlocking
import moe.twicestans.anigui.android.data.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class TvSourcesTest {
    private val movie = StremioTitle("tt1234567", StremioKind.Movie, "Filme", "https://images.metahub.space/poster/small/tt1234567/img", "2020", "Sinopse")
    private val series = StremioTitle("tt7654321", StremioKind.Series, "Série", null, "2020", "")
    private val episode = StremioEpisode("tt7654321:1:2", 1, 2, "Chegada")
    private val stream = TorrentioSource("1080p", "Legenda " + "x".repeat(800), "https://torrentio.strem.fun/resolve/example".toHttpUrlOrNull()!!, 1234567890)
    private var available = true
    private var fetched = ""
    private var discovered: Pair<StremioKind, StremioShelf>? = null
    private val acervo = TvLibrary({ path ->
        DirectoryListing(path, null, listOf(AniFile("E01.mkv", false, 10, "", "mkv"), AniFile("E02.mkv", false, 10, "", "mkv")))
    }, { listOf(SearchHit("E01.mkv", "anime/E01.mkv", "file")) })
    private val library = TvSources(acervo,
        downloads = { if (available) listOf(TvDownloadItem(8, "Episódio 01.mkv", "Minha obra", "content://downloads/8")) else emptyList() },
        catalog = { kind, _ -> if (kind == StremioKind.Movie) listOf(movie) else listOf(series) },
        details = { StremioDetails(it, listOf(episode), listOf("geFtxCSz8xI")) },
        sources = { kind, id -> fetched = "${kind.id}/$id"; listOf(stream) },
        resolve = { "https://cdn.download.real-debrid.com/file.mkv" },
        recommendations = { kind, shelf ->
            discovered = kind to shelf
            listOf(if (kind == StremioKind.Series) series else movie)
        }
    )
    private fun first(obj: JSONObject) = obj.getJSONArray("items").getJSONObject(0)
    @Test fun titleDetailsAndSourcesAreSeparateAndKeepMetadata() = runBlocking<Unit> {
        val title = first(library.search("stremio", "filme"))
        assertEquals(movie.poster, title.getString("poster"))
        assertEquals("movie", title.getString("kind"))
        val info = library.titleDetails("stremio", title.getString("id"))
        assertEquals("Sinopse", info.getString("description"))
        assertEquals("geFtxCSz8xI", info.getJSONArray("trailers").getString(0))
        assertEquals("", fetched)
        val result = first(library.browse("stremio", title.getString("id")))
        assertEquals("movie/tt1234567", fetched)
        assertEquals(stream.detail, result.getString("detail"))
        assertEquals(1234567890L, result.getLong("sizeBytes"))
        assertFalse(result.toString().contains("torrentio.strem.fun"))
        assertThrows(IOException::class.java) { runBlocking { library.titleDetails("downloads", title.getString("id")) } }
    }
    @Test fun downloadsSearchByWorkAndRecheckBeforeOpening() = runBlocking<Unit> {
        val item = first(library.search("downloads", "MINHA OBRA"))
        assertFalse(item.toString().contains("content://"))
        val selected = library.select("downloads", item.getString("id")) as TvSourceSelection.Direct
        assertEquals("content://downloads/8", selected.selection.url)
        available = false
        assertThrows(IOException::class.java) { runBlocking { library.select("downloads", item.getString("id")) } }
        assertThrows(IOException::class.java) { runBlocking { library.select("downloads", "8") } }
    }
    @Test fun seriesSelectsExactEpisodeAndResolvesOnlyOnOpening() = runBlocking<Unit> {
        val results = library.search("stremio", "série").getJSONArray("items")
        val title = results.getJSONObject(1)
        val ep = first(library.browse("stremio", title.getString("id")))
        val result = first(library.browse("stremio", ep.getString("id")))
        assertEquals("series/tt7654321:1:2", fetched)
        assertFalse(result.toString().contains("torrentio.strem.fun"))
        assertFalse(result.getBoolean("folder"))
        val selected = library.select("stremio", result.getString("id")) as TvSourceSelection.Direct
        assertEquals("https://cdn.download.real-debrid.com/file.mkv", selected.selection.url)
    }
    @Test fun acervoKeepsItsOrderedQueue() = runBlocking<Unit> {
        val item = first(library.search("acervo", "anime"))
        val selected = library.select("acervo", item.getString("id")) as TvSourceSelection.Acervo
        assertEquals("E01.mkv", selected.queue.items[selected.queue.index].title)
        assertEquals("E02.mkv", selected.queue.next?.title)
    }
    @Test fun blankQueryLoadsSelectedDiscoveryShelfWithoutResolvingSources() = runBlocking<Unit> {
        val page = library.search("stremio", "", "series", "Animation")
        assertEquals(StremioKind.Series to StremioShelf.Animation, discovered)
        assertEquals("Stremio · Animação", page.getString("title"))
        val title = first(page)
        assertEquals("series", title.getString("kind"))
        assertEquals(series.name, library.titleDetails("stremio", title.getString("id")).getString("name"))
        assertEquals("", fetched)
        assertEquals(1, library.search("stremio", "filme", "movie").getJSONArray("items").length())
    }

    @Test fun sourceIdsCannotCrossCategoriesAndOneLetterSearchIsRejected() = runBlocking<Unit> {
        val item = first(library.search("downloads", ""))
        assertThrows(IOException::class.java) { runBlocking { library.browse("stremio", item.getString("id")) } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { library.search("stremio", "a") } }
    }
}
