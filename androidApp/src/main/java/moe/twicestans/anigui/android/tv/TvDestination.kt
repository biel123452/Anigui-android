package moe.twicestans.anigui.android.tv

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

internal object TvDestination {
    private fun prefs(context: Context) = context.getSharedPreferences("tv_destination", Context.MODE_PRIVATE)

    fun current(context: Context): Uri? = prefs(context).getString("folder", null)?.let(Uri::parse)?.takeIf { uri ->
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission }
    }

    fun choose(context: Context, uri: Uri?): Boolean {
        val previous = current(context)
        if (uri != null) {
            if (uri.scheme != "content" || !DocumentsContract.isTreeUri(uri)) return false
            if (runCatching {
                context.contentResolver.takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }.isFailure) return false
        }
        prefs(context).edit().putString("folder", uri?.toString()).apply()
        // Prior folders can still be needed by saved history entries.
        return uri != previous || uri != null
    }

    fun label(uri: Uri): String = runCatching {
        DocumentsContract.getTreeDocumentId(uri).let { id ->
            val path = id.substringAfter(':', "").substringAfterLast('/')
            val volume = if (id.startsWith("primary:")) "Memória interna" else "Cartão SD ou USB"
            if (uri.authority != "com.android.externalstorage.documents") "Pasta selecionada"
            else if (path.isBlank()) volume else "$volume · $path"
        }
    }.getOrDefault("Pasta selecionada")

    fun create(resolver: ContentResolver, tree: Uri, mime: String, name: String): Uri =
        DocumentsContract.createDocument(resolver,
            DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), mime, name)
            ?: throw IOException("Não foi possível criar um arquivo na pasta selecionada.")

    fun freeBytes(context: Context, folder: Uri): Long? = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 30 || folder.authority != "com.android.externalstorage.documents") return null
        val id = DocumentsContract.getTreeDocumentId(folder).substringBefore(':')
        val manager = context.getSystemService(android.os.storage.StorageManager::class.java)
        manager.storageVolumes.firstOrNull { volume -> if (id == "primary") volume.isPrimary else volume.uuid.equals(id, true) }
            ?.directory?.usableSpace?.takeIf { it > 0 }
    }.getOrNull()

    fun workingCopy(context: Context, folder: Uri?): TvCopyTargetFactory? {
        if (folder?.authority != "com.android.externalstorage.documents" ||
            DocumentsContract.getTreeDocumentId(folder).startsWith("primary:")) return null
        val resolver = context.contentResolver
        return {
            val uri = create(resolver, folder, "application/octet-stream", ".lumetela-${UUID.randomUUID()}.tmp")
            object : TvCopyTarget {
                override fun freeBytes() = TvDestination.freeBytes(context, folder)
                override fun open(): OutputStream =
                    resolver.openOutputStream(uri, "w") ?: throw IOException("Não foi possível gravar no cartão.")
                override fun source(size: Long): TvSource = object : TvSource {
                    override fun read(request: TvRequest, mediaType: String) =
                        tvSeekable(request, size, mediaType) { offset ->
                            val descriptor = resolver.openFileDescriptor(uri, "r")
                                ?: throw IOException("Não foi possível ler a cópia no cartão.")
                            ParcelFileDescriptor.AutoCloseInputStream(descriptor).also { input ->
                                try { input.channel.position(offset) } catch (e: Exception) { input.close(); throw e }
                            }
                        }
                }
                override fun delete() { runCatching { DocumentsContract.deleteDocument(resolver, uri) } }
            }
        }
    }
}

internal fun tvExportName(title: String, extension: String): String {
    val base = title.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").trim(' ', '.').take(80).ifBlank { "Vídeo" }
    val stem = base.substringBeforeLast(".").takeIf {
        base.substringAfterLast(".").lowercase() in setOf("mkv", "mp4", "avi", "webm", "ts") && it.isNotBlank()
    } ?: base
    return "$stem - LumeTela.$extension"
}
