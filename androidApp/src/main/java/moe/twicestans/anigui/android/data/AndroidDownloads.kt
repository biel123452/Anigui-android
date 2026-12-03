package moe.twicestans.anigui.android.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import java.io.File

data class AndroidDownload(
    val id: Long,
    val title: String,
    val status: Int,
    val downloaded: Long,
    val total: Long,
    val reason: Int,
    val uri: Uri?
)

object AndroidDownloads {
    fun enqueue(context: Context, url: String, cookie: String, name: String): Long {
        val safeName = File(name.replace('\\', '_').replace('/', '_')).name
            .replace(Regex("[\\u0000-\\u001F]"), "_")
            .ifBlank { "anigui-download" }
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setDescription("AniGUI · salvando para assistir offline")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeName)
            .addRequestHeader("Cookie", cookie)
            .addRequestHeader("User-Agent", "AniGUI-Android/1.0")
        return manager(context).enqueue(request)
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
                    uri = manager.getUriForDownloadedFile(id)
                )
            }
            return rows
        }
    }

    fun remove(context: Context, vararg ids: Long) { if (ids.isNotEmpty()) manager(context).remove(*ids) }

    private fun manager(context: Context): DownloadManager =
        context.getSystemService(DownloadManager::class.java)
}
