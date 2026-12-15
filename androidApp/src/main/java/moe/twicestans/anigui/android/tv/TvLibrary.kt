package moe.twicestans.anigui.android.tv

import moe.twicestans.anigui.android.data.AniFile
import moe.twicestans.anigui.android.data.DirectoryListing
import moe.twicestans.anigui.android.data.SearchHit
import moe.twicestans.anigui.android.data.acervoVideoFiles
import moe.twicestans.anigui.android.data.animeFolder
import moe.twicestans.anigui.android.data.isFolder
import moe.twicestans.anigui.android.data.isPlayableFile
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Opaque, session-local references: the browser never supplies a source URL or cookie. */
internal class TvLibrary(
    private val list: suspend (String) -> DirectoryListing,
    private val lookup: suspend (String) -> List<SearchHit>
) {
    private data class Entry(val path: String, val folder: Boolean, val playable: Boolean)
    private val random = SecureRandom()
    private val entries = object : LinkedHashMap<String, Entry>(100, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 12000
    }
    private fun remember(entry: Entry): String = synchronized(entries) {
        val bytes = ByteArray(16).also(random::nextBytes)
        val id = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
        entries[id] = entry
        id
    }
    private fun entry(id: String): Entry = synchronized(entries) {
        entries[id] ?: throw IllegalArgumentException("Item expirou. Abra a pasta novamente.")
    }
    private fun validChild(name: String) = name.isNotBlank() && name != "." && name != ".." && !name.contains('/') && !name.contains('\\')
    private fun join(parent: String, name: String) = listOf(parent.trim('/'), name).filter { it.isNotBlank() }.joinToString("/")
    private fun jsonItem(name: String, path: String, folder: Boolean, playable: Boolean, size: Long = 0): JSONObject =
        JSONObject().put("name", name).put("folder", folder).put("playable", playable).put("size", size)
            .put("id", remember(Entry(path, folder, playable))).apply {
                if (folder && animeFolder(path) == path) put("kind", "acervo-title")
            }

    fun titlePath(id: String): String {
        val chosen = entry(id)
        require(chosen.folder && animeFolder(chosen.path) == chosen.path) { "Escolha uma obra do Acervo." }
        return chosen.path
    }

    fun artworkPath(id: String): String? = animeFolder(entry(id).path)

    suspend fun browse(id: String): JSONObject {
        val path = if (id.isEmpty()) "" else entry(id).let { require(it.folder); it.path }
        val listing = list(path)
        val parent = listing.parent?.let { remember(Entry(it, true, false)) }.orEmpty()
        val items = JSONArray()
        listing.files.filter { validChild(it.name) }.sortedWith(compareBy<AniFile> { !it.isDirectory }.thenComparator { a, b ->
            moe.twicestans.anigui.android.data.compareEpisodeNames(a.name, b.name)
        }).forEach { item ->
            items.put(jsonItem(item.name, join(path, item.name), item.isDirectory, item.isPlayable, item.size))
        }
        return JSONObject().put("title", if (path.isEmpty()) "Acervo" else path.substringAfterLast('/'))
            .put("parent", parent).put("hasParent", path.isNotEmpty()).put("items", items)
    }

    suspend fun search(query: String): JSONObject {
        require(query.trim().length in 2..120) { "Digite ao menos duas letras para buscar." }
        val items = JSONArray()
        val parents = mutableMapOf<String, List<AniFile>>()
        val seen = mutableSetOf<String>()
        for (hit in lookup(query.trim())) {
            val path = hit.path.trim('/')
            if (path.isEmpty() || !seen.add(path) || path.split('/').any { !validChild(it) }) continue
            if (hit.isFolder() || hit.isPlayableFile()) {
                items.put(jsonItem(hit.name, path, hit.isFolder(), hit.isPlayableFile()))
                continue
            }
            // Search can label directories as files. Verify against the authoritative parent listing.
            val parent = path.substringBeforeLast('/', "")
            if (parent !in parents && parents.size >= 5) continue
            val listing = parents.getOrPut(parent) {
                try { kotlinx.coroutines.withTimeoutOrNull(2_000) { list(parent).files }.orEmpty() }
                catch (error: kotlinx.coroutines.CancellationException) { throw error }
                catch (_: Exception) { emptyList() }
            }
            val child = listing.firstOrNull { it.name == path.substringAfterLast('/') } ?: continue
            if (child.isDirectory || child.isPlayable) items.put(
                jsonItem(child.name, path, child.isDirectory, child.isPlayable, child.size))
        }
        return JSONObject().put("title", "Resultados da busca").put("parent", "").put("hasParent", true).put("items", items)
    }

    suspend fun selection(id: String): TvQueue {
        val chosen = entry(id)
        require(!chosen.folder && chosen.playable)
        return selectionPath(chosen.path)
    }

    suspend fun selectionPath(path: String): TvQueue {
        require(path.length in 1..2000 && path.split('/').all(::validChild)) { "Caminho inválido no Acervo." }
        val parent = path.substringBeforeLast('/', "")
        val listing = list(parent).files
        val files = acervoVideoFiles(listing).filter { validChild(it.name) }
        val queue = files.map { TvQueueItem(it.name, join(parent, it.name)) }
        val index = queue.indexOfFirst { it.remotePath == path }
        if (index < 0) {
            val audio = listing.firstOrNull { join(parent, it.name) == path && it.isPlayable && !it.isDirectory }
                ?: throw IllegalArgumentException("O arquivo não está mais disponível nesta pasta.")
            return TvQueue(listOf(TvQueueItem(audio.name, path)), 0)
        }
        return TvQueue(queue, index)
    }
}
