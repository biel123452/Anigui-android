package moe.twicestans.anigui.android.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class AndroidDownload(
    val id: Long,
    val title: String,
    val status: Int,
    val downloaded: Long,
    val total: Long,
    val reason: Int,
    val uri: Uri?,
    val work: String? = null
)

object AndroidDownloads {
    internal fun isActive(status: Int) = status in setOf(
        DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED
    )

    private fun groups(context: Context) = context.getSharedPreferences("download_works", Context.MODE_PRIVATE)

    fun enqueue(context: Context, url: String, cookie: String, name: String, workPath: String?): Long {
        val work = downloadWorkName(workPath?.substringAfterLast('/'))
        val folder = downloadWorkFolder(workPath)
        val safeName = downloadUniqueFileName(name, UUID.randomUUID().toString())
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: throw IOException("O armazenamento de downloads não está disponível.")
        val directory = File(base, folder)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Não foi possível criar a pasta da obra.")
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setDescription("LumeTela · salvando para assistir offline")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "$folder/$safeName")
            .addRequestHeader("Cookie", cookie)
            .addRequestHeader("User-Agent", "LumeTela-Android/1.0")
        val id = manager(context).enqueue(request)
        if (work != null) groups(context).edit().putString(id.toString(), work).apply()
        return id
    }

    fun assignWork(context: Context, id: Long, title: String) {
        val safe = downloadWorkName(title)
        groups(context).edit().apply {
            putString(id.toString(), safe.orEmpty())
        }.apply()
    }

    fun query(context: Context): List<AndroidDownload> {
        val manager = manager(context)
        val cursor = manager.query(DownloadManager.Query()) ?: return emptyList()
        cursor.use { c ->
            val rows = mutableListOf<AndroidDownload>()
            while (c.moveToNext()) {
                val id = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
                rows += AndroidDownload(
                    id = id,
                    title = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: "Download",
                    status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    downloaded = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                    uri = manager.getUriForDownloadedFile(id),
                    work = if (groups(context).contains(id.toString()))
                        groups(context).getString(id.toString(), null)?.takeIf { it.isNotBlank() }
                    else downloadWorkFromUrl(c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_URI)))
                )
            }
            return rows
        }
    }

    /** Export the existing download without another network request. */
    internal suspend fun export(context: Context, id: Long, destination: Uri) {
        val resolver = context.contentResolver
        var saved = false
        try {
            manager(context).openDownloadedFile(id).let { descriptor ->
                android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                    val expected = descriptor.statSize
                    var copied = 0L
                    val buffer = ByteArray(128 * 1024)
                    val output = resolver.openOutputStream(destination, "w") ?: throw IOException()
                    output.use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            copied += read
                        }
                        if (copied == 0L || (expected >= 0 && copied != expected)) throw IOException()
                    }
                }
            }
            saved = true
        } finally {
            if (!saved) runCatching { android.provider.DocumentsContract.deleteDocument(resolver, destination) }
        }
    }

    fun remove(context: Context, vararg ids: Long) {
        if (ids.isEmpty()) return
        val downloads = manager(context)
        downloads.remove(*ids)
        val remaining: Set<Long> = downloads.query(DownloadManager.Query().setFilterById(*ids))?.use { c ->
            buildSet<Long> { while (c.moveToNext()) add(c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))) }
        } ?: return
        val editor = groups(context).edit()
        ids.filterNot { it in remaining }.forEach { editor.remove(it.toString()) }
        editor.apply()
    }

    private fun manager(context: Context): DownloadManager =
        context.getSystemService(DownloadManager::class.java)
}

internal fun downloadWorkName(title: String?): String? = title
    ?.replace(Regex("[\\p{Cntrl}]"), " ")?.trim()?.take(120)?.takeIf { it.isNotBlank() }

private fun downloadPathPart(value: String): String =
    value.replace(Regex("[^\\p{L}\\p{N} ._()\\-]"), "_").trim(' ', '.').take(45).ifBlank { "Outros" }

internal fun downloadWorkFolder(path: String?): String {
    if (path.isNullOrBlank()) return "Outros"
    val label = downloadPathPart(downloadWorkName(path.substringAfterLast('/')) ?: return "Outros")
    val hash = MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
        .take(4).joinToString("") { "%02x".format(it.toInt() and 255) }
    return "$label-$hash"
}

internal fun downloadUniqueFileName(name: String, token: String): String {
    val namePart = name.replace('\\', '_').replace('/', '_').replace(Regex("[\\p{Cntrl}]"), "_")
        .trim(' ', '.').ifBlank { "video" }
    val ext = namePart.substringAfterLast('.', "").takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) }
    val stem = if (ext != null) namePart.dropLast(ext.length + 1) else namePart
    val suffix = token.replace(Regex("[^A-Za-z0-9-]"), "").take(36).ifBlank { "download" }
    return (stem.take(45).ifBlank { "video" } + " - " + suffix + (ext?.let { ".$it" } ?: ""))
}

internal fun downloadWorkFromUrl(source: String?): String? {
    val url = source?.toHttpUrlOrNull() ?: return null
    val base = CLOUD.toHttpUrlOrNull() ?: return null
    if (url.scheme != base.scheme || url.host != base.host || url.port != base.port ||
        url.encodedPath != "/api/download") return null
    val folder = url.queryParameter("path")?.let(::animeFolder) ?: return null
    return downloadWorkName(folder.substringAfterLast('/'))
}
