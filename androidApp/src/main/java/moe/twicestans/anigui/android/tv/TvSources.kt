package moe.twicestans.anigui.android.tv

import moe.twicestans.anigui.android.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.io.IOException

internal data class TvDownloadItem(val id: Long, val title: String, val work: String?, val uri: String)
internal sealed class TvSourceSelection {
    data class Acervo(val queue: TvQueue) : TvSourceSelection()
    data class Direct(val selection: TvSelection) : TvSourceSelection()
}

internal class TvSources(
    private val acervo: TvLibrary,
    private val downloads: suspend () -> List<TvDownloadItem>,
    private val catalog: suspend (StremioKind, String) -> List<StremioTitle>,
    private val details: suspend (StremioTitle) -> StremioDetails,
    private val sources: suspend (StremioKind, String) -> List<TorrentioSource>,
    private val resolve: suspend (TorrentioSource) -> String,
    private val artwork: suspend (String) -> AcervoArtwork? = { null },
    private val themes: suspend (DiscoveryAnime) -> List<AnimeThemeClip> = { emptyList() },
    private val recommendations: suspend (StremioKind, StremioShelf) -> List<StremioTitle> = { _, _ -> emptyList() }
) {
    private sealed class Entry {
        data class Download(val id: Long) : Entry()
        data class Title(val item: StremioTitle) : Entry()
        data class Episode(val title: StremioTitle, val item: StremioEpisode) : Entry()
        data class Stream(val name: String, val item: TorrentioSource) : Entry()
    }
    private val random = SecureRandom()
    private val ids = object : LinkedHashMap<String, Entry>(100, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 12000
    }
    private fun remember(entry: Entry): String = synchronized(ids) {
        val id = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        ids[id] = entry
        id
    }
    private fun entry(id: String) = synchronized(ids) { ids[id] }
        ?: throw IOException("Item expirou. Pesquise novamente.")
    private fun json(name: String, entry: Entry, folder: Boolean, detail: String = "") =
        JSONObject().put("id", remember(entry)).put("name", name.take(300)).put("folder", folder)
            .put("playable", !folder).put("detail", detail.take(4000))
    private fun result(title: String, rows: List<JSONObject>) =
        JSONObject().put("title", title).put("items", JSONArray(rows)).put("parent", "").put("hasParent", false)

    suspend fun search(source: String, query: String, kind: String = "", shelf: String = ""): JSONObject {
        val text = query.trim().take(120)
        return when (source) {
            "acervo" -> if (text.isEmpty()) acervo.browse("") else acervo.search(text)
            "downloads" -> result("Downloads concluídos", downloads().filter {
                it.title.contains(text, true) || it.work?.contains(text, true) == true
            }.map { json(it.title, Entry.Download(it.id), false, it.work.orEmpty()) })
            "stremio" -> {
                require(text.isEmpty() || text.length >= 2) { "Digite ao menos duas letras para buscar no Stremio." }
                val selectedKind = StremioKind.entries.firstOrNull { it.id == kind }
                val selectedShelf = StremioShelf.entries.firstOrNull { it.name.equals(shelf, ignoreCase = true) }
                    ?: StremioShelf.Popular
                val titles = when {
                    text.isEmpty() -> recommendations(selectedKind ?: StremioKind.Movie, selectedShelf)
                    selectedKind != null -> catalog(selectedKind, text)
                    else -> catalog(StremioKind.Movie, text) + catalog(StremioKind.Series, text)
                }
                result("Stremio · ${if (text.isEmpty()) selectedShelf.label else "resultados"}", titles.distinctBy { it.kind to it.id }.map {
                    json(it.name, Entry.Title(it), true, if (it.kind == StremioKind.Movie) "Filme" else "Série")
                        .put("kind", it.kind.id).put("poster", it.poster.orEmpty()).put("year", it.year)
                })
            }
            else -> throw IOException("Escolha Acervo, Downloads ou Stremio.")
        }
    }

    suspend fun tileArtwork(source: String, id: String): JSONObject {
        val path = when (source) {
            "acervo" -> acervo.artworkPath(id)
            "downloads" -> (entry(id) as? Entry.Download)?.let { selected ->
                downloads().firstOrNull { it.id == selected.id }?.work?.takeIf(::isPublicAnimeQuery)
            }
            else -> null
        }
        val art = path?.takeIf { it.isNotBlank() }?.let { artwork(it) }
        return JSONObject().put("poster", art?.cover.orEmpty()).put("background", art?.background.orEmpty())
    }

    suspend fun titleDetails(source: String, id: String): JSONObject {
        if (source == "acervo") {
            val path = acervo.titlePath(id)
            val art = artwork(path)
            val anime = art?.anime
            val media = if (anime == null) emptyList() else themes(anime)
            return JSONObject().put("name", anime?.titleForPortuguese() ?: art?.cinema?.name ?: path.substringAfterLast('/'))
                .put("poster", art?.cover.orEmpty()).put("background", art?.background.orEmpty())
                .put("year", anime?.year?.toString() ?: art?.cinema?.year.orEmpty())
                .put("description", anime?.description
                    ?: art?.cinema?.description.orEmpty())
                .put("trailers", JSONArray(listOfNotNull(anime?.trailer?.substringAfterLast("v="))))
                .put("themes", JSONArray(media.map { JSONObject().put("label", it.label).put("url", it.url).put("audioUrl", it.audioUrl) }))
        }
        if (source != "stremio") throw IOException("Esta fonte não possui ficha.")
        val item = (entry(id) as? Entry.Title)?.item ?: throw IOException("Escolha um título.")
        val info = details(item)
        return JSONObject().put("name", info.title.name).put("poster", info.title.poster.orEmpty())
            .put("year", info.title.year).put("description", info.title.description)
            .put("background", info.title.background.orEmpty())
            .put("trailers", JSONArray(info.trailers))
    }

    suspend fun browse(source: String, id: String): JSONObject {
        if (source == "acervo") return acervo.browse(id)
        if (source != "stremio") throw IOException("Esta fonte não possui pastas.")
        return when (val item = entry(id)) {
            is Entry.Title -> if (item.item.kind == StremioKind.Movie) streamList(item.item.name, item.item.kind, item.item.id)
                else result(item.item.name, details(item.item).episodes.map { episode ->
                    val label = "T${episode.season} · E${episode.number}" +
                        episode.name.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                    json(label, Entry.Episode(item.item, episode), true, "Ver fontes")
                })
            is Entry.Episode -> streamList("${item.title.name} · T${item.item.season} E${item.item.number}",
                StremioKind.Series, item.item.id)
            else -> throw IOException("Este item não é uma pasta.")
        }
    }

    private suspend fun streamList(name: String, kind: StremioKind, id: String): JSONObject =
        result(name, sources(kind, id).map { json(it.label, Entry.Stream(name, it), false, it.detail).put("sizeBytes", it.sizeBytes) })

    suspend fun pairedAcervo(path: String): TvQueue = acervo.selectionPath(path)

    suspend fun select(source: String, id: String): TvSourceSelection = when (source) {
        "acervo" -> TvSourceSelection.Acervo(acervo.selection(id))
        "downloads" -> {
            val chosen = entry(id) as? Entry.Download ?: throw IOException("Escolha um download.")
            val current = downloads().firstOrNull { it.id == chosen.id }
                ?: throw IOException("O download não está mais disponível.")
            TvSourceSelection.Direct(TvSelection(current.title, current.uri))
        }
        "stremio" -> {
            val chosen = entry(id) as? Entry.Stream ?: throw IOException("Escolha uma fonte para o vídeo.")
            TvSourceSelection.Direct(TvSelection(chosen.name, resolve(chosen.item)))
        }
        else -> throw IOException("Fonte inválida.")
    }
}
