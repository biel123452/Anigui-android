package moe.twicestans.anigui.android.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal enum class TvArchiveStatus { Pending, Saved, Discarded }

internal data class TvArchiveEntry(
    val id: String, val title: String, val time: Long, val duration: Long, val transport: TvTransport,
    val browserSubtitles: Boolean, val status: TvArchiveStatus = TvArchiveStatus.Pending, val savedUri: String? = null,
    val container: TvContainer = TvContainer.Mp4, val separateAudio: Boolean = false,
    val volume: String? = null
)

internal data class TvArchiveState(
    val entries: List<TvArchiveEntry> = emptyList(), val saving: String? = null, val deleting: String? = null, val message: String? = null
)

/** Keeps completed conversions in private storage until the user exports or discards them. */
internal class TvArchive private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val resolver = context.contentResolver
    private val prefs = context.getSharedPreferences("tv_archive", Context.MODE_PRIVATE)
    private val root = File(context.filesDir, "tv-conversions")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow(TvArchiveState(entries = readEntries()))
    val state = mutable.asStateFlow()
    private var active: String? = null
    private var activeVolume: String? = null

    private fun externalRoots(): Map<String, File> {
        val manager = appContext.getSystemService(android.os.storage.StorageManager::class.java)
        return appContext.getExternalFilesDirs(null).filterNotNull().mapNotNull { dir ->
            val volume = manager.getStorageVolume(dir)
            val uuid = volume?.uuid?.takeIf { volume.state == android.os.Environment.MEDIA_MOUNTED }
            uuid?.uppercase(java.util.Locale.ROOT)?.let { it to File(dir, "tv-conversions") }
        }.toMap()
    }

    private fun rootFor(volume: String?): File? =
        if (volume == null) root else externalRoots()[volume.uppercase(java.util.Locale.ROOT)]


    init {
        scope.launch {
            // A killed process may leave an incomplete download or mux with no history entry.
            synchronized(this@TvArchive) {
                val keep = mutable.value.entries.filter { it.status == TvArchiveStatus.Pending }.map { it.id }.toSet()
                (listOf(root) + externalRoots().values).forEach { base -> tvCleanUnfinished(base, keep, active) }
                mutable.value.entries.filter { it.id in keep && it.id != active && it.id != mutable.value.saving }.forEach { entry ->
                    rootFor(entry.volume)?.let { base -> tvPruneConversion(File(base, entry.id), entry.separateAudio, entry.container != TvContainer.Mp4) }
                }
            }
        }
    }

    fun usesExternalWorkspace(dir: File): Boolean = dir.parentFile != root

    @Synchronized fun startSession(): File {
        val folder = TvDestination.current(appContext)
        val volume = folder?.takeIf { it.authority == "com.android.externalstorage.documents" }
            ?.let { runCatching { DocumentsContract.getTreeDocumentId(it).substringBefore(':') }.getOrNull() }
            ?.takeUnless { it.equals("primary", true) }?.uppercase(java.util.Locale.ROOT)
        val base = tvSelectWorkspace(root, externalRoots(), volume)
        if (!base.isDirectory && !base.mkdirs()) throw IOException("Não foi possível preparar o espaço de conversão no local escolhido.")
        val dir = File(base, UUID.randomUUID().toString())
        if (!dir.mkdir()) throw IOException("Não foi possível criar a sessão de conversão.")
        active = dir.name
        activeVolume = volume
        return dir
    }

    @Synchronized fun complete(dir: File, state: TvState, opts: TvOptions) {
        val entry = TvArchiveEntry(dir.name, state.title, System.currentTimeMillis(), state.encodedMs,
            state.transport, state.subtitleInBrowser, container = opts.container, separateAudio = opts.audioTrack != null, volume = activeVolume)
        update(listOf(entry) + mutable.value.entries, clearMessage = false)
    }

    @Synchronized fun release(dir: File, preserveTemporary: Boolean = false) {
        if (active == dir.name) { active = null; activeVolume = null }
        if (mutable.value.entries.none { it.id == dir.name }) {
            if (!preserveTemporary) dir.deleteRecursively()
        } else clean(dir.name)
    }

    @Synchronized fun discard(id: String): Boolean {
        val current = mutable.value
        val entry = current.entries.find { it.id == id && it.status == TvArchiveStatus.Pending } ?: return false
        if (current.saving == id || current.deleting == id) return false
        if (rootFor(entry.volume) == null) {
            mutable.value = current.copy(message = "Reconecte o cartão SD para excluir a conversão.")
            return false
        }
        replace(entry.copy(status = TvArchiveStatus.Discarded))
        scope.launch { synchronized(this@TvArchive) { clean(id) } }
        return true
    }

    @Synchronized fun deleteSaved(id: String): Boolean {
        val current = mutable.value
        val entry = current.entries.find { it.id == id && it.status == TvArchiveStatus.Saved && it.savedUri != null }
            ?: return false
        if (current.saving != null || current.deleting != null) return false
        mutable.value = current.copy(deleting = id, message = null)
        scope.launch {
            val deleted = tvDeleteSaved(entry) { value -> DocumentsContract.deleteDocument(resolver, Uri.parse(value)) }
            synchronized(this@TvArchive) {
                if (deleted != null) replace(deleted)
                mutable.value = mutable.value.copy(deleting = null,
                    message = if (deleted != null) "Arquivo convertido excluído."
                    else "Não foi possível excluir o arquivo salvo. Autorize o acesso novamente ou use o gerenciador de arquivos.")
            }
        }
        return true
    }

    @Synchronized fun removeRecord(id: String): Boolean {
        val current = mutable.value
        val entry = current.entries.find { it.id == id } ?: return false
        if (entry.status == TvArchiveStatus.Pending || current.saving == id || current.deleting == id) return false
        if (active == id) {
            mutable.value = current.copy(message = "Encerre a sessão de TV antes de remover este registro.")
            return false
        }
        update(current.entries.filterNot { it.id == id }, clearMessage = true)
        mutable.value = mutable.value.copy(message = "Registro removido do histórico.")
        return true
    }

    @Synchronized fun authorizeSaved(id: String, uri: Uri, flags: Int): Boolean {
        val entry = mutable.value.entries.find { it.id == id && it.status == TvArchiveStatus.Saved } ?: return false
        val old = entry.savedUri?.let(Uri::parse) ?: return false
        if (uri.scheme != "content" || old.authority != uri.authority) return false
        val same = old == uri || runCatching {
            DocumentsContract.isDocumentUri(appContext, old) && DocumentsContract.isDocumentUri(appContext, uri) &&
                DocumentsContract.getDocumentId(old) == DocumentsContract.getDocumentId(uri)
        }.getOrDefault(false)
        val grants = flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        if (!same || grants and Intent.FLAG_GRANT_WRITE_URI_PERMISSION == 0) return false
        if (runCatching { resolver.takePersistableUriPermission(uri, grants) }.isFailure) return false
        replace(entry.copy(savedUri = uri.toString()))
        mutable.value = mutable.value.copy(message = "Acesso ao arquivo autorizado.")
        return true
    }

    fun save(id: String, uri: Uri): Boolean =
        uri.scheme == "content" && export(id, uri) { uri }

    fun saveInFolder(id: String, folder: Uri): Boolean = export(id, null) { entry ->
        TvDestination.create(resolver, folder, entry.container.mime, tvExportName(entry.title, entry.container.extension))
    }

    @Synchronized private fun export(id: String, pendingFile: Uri?, destination: (TvArchiveEntry) -> Uri): Boolean {
        val current = mutable.value
        val entry = current.entries.find { it.id == id && it.status == TvArchiveStatus.Pending } ?: return false
        if (current.saving != null || current.deleting != null) return false
        mutable.value = current.copy(saving = id, message = null)
        scope.launch {
            val base = rootFor(entry.volume)
            val dir = File(base ?: root, id)
            val existing = File(dir, "video.mp4")
            val temporary = File(dir, "archive-export.${entry.container.extension}")
            var message = "${entry.container.label} salvo."
            var saved = false
            var created = pendingFile
            try {
                if (base == null) throw IOException("O cartão SD da conversão não está disponível.")
                val file = if (!entry.separateAudio && entry.container == TvContainer.Mp4 && existing.isFile && existing.length() > 0) existing else {
                    val segments = dir.listFiles()?.filter { tvPart.matches(it.name) }?.sumOf { it.length() } ?: 0
                    val audioBytes = if (entry.separateAudio) File(dir, TvArchiveAudio).length() else 0L
                    if (segments <= 0 || (entry.separateAudio && audioBytes <= 0) ||
                        dir.usableSpace < segments + audioBytes + 64L * 1024 * 1024) throw IOException(
                        "Sem espaço para montar o arquivo ou a cópia temporária não está mais disponível."
                    )
                    if (!runFfmpeg(tvExportArgs(dir, temporary, entry.container, entry.separateAudio), null) || temporary.length() == 0L) {
                        throw IOException("Não foi possível montar o arquivo. A conversão foi mantida no histórico.")
                    }
                    temporary
                }
                val uri = destination(entry).also { created = it }
                resolver.openOutputStream(uri, "w")?.use { out ->
                    file.inputStream().use { input ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                        }
                    }
                } ?: throw IOException()
                if (runCatching {
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }.isFailure) {
                    runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                saved = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = if (base == null) "Reconecte o cartão SD onde a conversão foi preparada e tente novamente."
                    else "Não foi possível salvar o arquivo. Confira o espaço e tente outro local. A conversão continua no histórico."
            } finally {
                if (base != null) temporary.delete()
                if (!saved) created?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
                synchronized(this@TvArchive) {
                    if (saved) replace(entry.copy(status = TvArchiveStatus.Saved, savedUri = created.toString()))
                    mutable.value = mutable.value.copy(saving = null, message = message)
                    clean(id)
                }
            }
        }
        return true
    }

    @Synchronized fun acknowledgeMessage() { mutable.value = mutable.value.copy(message = null) }

    private fun replace(entry: TvArchiveEntry) = update(
        mutable.value.entries.map { if (it.id == entry.id) entry else it }, clearMessage = true
    )

    private fun update(entries: List<TvArchiveEntry>, clearMessage: Boolean) {
        val json = JSONArray()
        entries.forEach { item ->
            json.put(JSONObject().put("id", item.id).put("title", item.title).put("time", item.time)
                .put("duration", item.duration).put("transport", item.transport.name).put("captions", item.browserSubtitles)
                .put("status", item.status.name).put("uri", item.savedUri)
                .put("container", item.container.name).put("separateAudio", item.separateAudio).put("volume", item.volume))
        }
        prefs.edit { putString("items", json.toString()) }
        mutable.value = mutable.value.copy(entries = entries, message = if (clearMessage) null else mutable.value.message)
    }

    private fun readEntries(): List<TvArchiveEntry> {
        val json = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until json.length()).mapNotNull { position ->
            val item = json.optJSONObject(position) ?: return@mapNotNull null
            val id = item.optString("id")
            if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) return@mapNotNull null
            val mode = TvTransport.entries.find { it.name == item.optString("transport") } ?: return@mapNotNull null
            val status = TvArchiveStatus.entries.find { it.name == item.optString("status") } ?: return@mapNotNull null
            TvArchiveEntry(id, item.optString("title"), item.optLong("time"), item.optLong("duration"), mode,
                item.optBoolean("captions"), status, item.optString("uri").takeIf { it.startsWith("content://") },
                TvContainer.entries.find { it.name == item.optString("container", "Mp4") } ?: TvContainer.Mp4,
                item.optBoolean("separateAudio", false),
                item.optString("volume").takeIf { it.matches(Regex("[A-Za-z0-9-]{1,64}")) })
        }
    }

    private fun clean(id: String) {
        if (id == active || id == mutable.value.saving) return
        val entry = mutable.value.entries.firstOrNull { it.id == id }
        val base = rootFor(entry?.volume) ?: return
        val dir = File(base, id)
        if (mutable.value.entries.any { it.id == id && it.status == TvArchiveStatus.Pending }) mutable.value.entries.first { it.id == id }.let { entry ->
            tvPruneConversion(dir, entry.separateAudio, entry.container != TvContainer.Mp4)
        }
        else dir.deleteRecursively()
    }

    companion object {
        private var instance: TvArchive? = null
        @Synchronized fun get(context: Context): TvArchive = instance ?: TvArchive(context.applicationContext)
            .also { instance = it }
    }
}


/** Preserve the history and URI if a provider refuses or fails deletion. */
internal fun tvDeleteSaved(entry: TvArchiveEntry, delete: (String) -> Boolean): TvArchiveEntry? {
    val uri = entry.savedUri?.takeIf { it.startsWith("content://") }
    if (entry.status != TvArchiveStatus.Saved || uri == null) return null
    return if (runCatching { delete(uri) }.getOrDefault(false))
        entry.copy(status = TvArchiveStatus.Discarded, savedUri = null) else null
}

/** Keep just what the MP4 exporter needs after the live connection has closed. */
internal fun tvPruneConversion(dir: File, separateAudio: Boolean = false, needsSegments: Boolean = false) {
    val mp4 = File(dir, "video.mp4").let { it.isFile && it.length() > 0 }
    dir.listFiles()?.filterNot {
        if (separateAudio || needsSegments) (separateAudio && it.name == TvArchiveAudio) || it.name == "live.m3u8" || tvPart.matches(it.name)
        else if (mp4) it.name == "video.mp4" else it.name == "live.m3u8" || tvPart.matches(it.name)
    }?.forEach { it.deleteRecursively() }
}

/** A missing removable volume is never replaced with a different volume. */
internal fun tvSelectWorkspace(internal: File, volumes: Map<String, File>, volume: String?): File =
    if (volume == null) internal else volumes[volume.uppercase(java.util.Locale.ROOT)]
        ?: throw IOException("O cartão SD selecionado não está disponível para a conversão. Reconecte-o ou escolha outro local.")

/** Only remove unfinished sessions with app-generated IDs, never files chosen by the user. */
internal fun tvCleanUnfinished(root: File, keep: Set<String>, active: String?) {
    root.listFiles()?.filter { it.name !in keep && it.name != active }?.forEach {
        if (runCatching { UUID.fromString(it.name).toString() }.getOrNull() == it.name) it.deleteRecursively()
    }
}

internal fun tvHasMuxSpace(available: Long, size: Long, reserve: Long) =
    available >= reserve && size <= available - reserve
