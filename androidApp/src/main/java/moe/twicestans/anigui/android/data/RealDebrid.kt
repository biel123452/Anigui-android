package moe.twicestans.anigui.android.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class DebridAccount(val username: String, val type: String, val expires: String?)
internal data class DebridTorrent(val id: String, val name: String, val status: String, val progress: Int, val bytes: Long)
internal data class DebridDownload(val id: String, val name: String, val bytes: Long, val original: String?, val download: String?)
internal data class DebridFile(val id: Int, val path: String, val bytes: Long, val selected: Boolean, val link: String?) {
    val name get() = path.substringAfterLast('/').ifBlank { path }
    val playable get() = debridPlayable(name)
}
internal data class DebridDetail(val id: String, val name: String, val status: String, val files: List<DebridFile>, val linksMismatch: Boolean)
internal data class DebridPage<T>(val rows: List<T>, val hasMore: Boolean)

private val videoExtensions = setOf("mkv", "mp4", "m4v", "avi", "webm", "mov", "mpeg", "mpg", "ts", "m2ts")
internal fun debridPlayable(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in videoExtensions

internal fun debridSafeMediaUrl(value: String): String? = value.toHttpUrlOrNull()?.takeIf {
    it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
}?.toString()

private fun debridHosterLink(value: String): String? = value.toHttpUrlOrNull()?.takeIf {
    it.scheme in setOf("http", "https") && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
}?.toString()

internal fun debridValidMagnet(value: String): Boolean =
    value.length in 20..8192 && value.startsWith("magnet:?", ignoreCase = true) &&
        Regex("(?:[?&])xt=urn:btih:(?:[a-fA-F0-9]{40}|[a-zA-Z2-7]{32})(?:&|$)", RegexOption.IGNORE_CASE).containsMatchIn(value) &&
        value.none { it.isISOControl() }

private val debridClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).build()

/** Only the API endpoint receives the private token; media URLs never receive it. */
internal class RealDebridApi(
    private val token: String,
    private val base: HttpUrl = requireNotNull("https://api.real-debrid.com/rest/1.0/".toHttpUrlOrNull()),
    private val client: OkHttpClient = debridClient
) {
    suspend fun account(): DebridAccount {
        val json = obj(request("user"))
        return DebridAccount(json.optString("username").take(100), json.optString("type").take(30),
            json.optString("expiration").takeIf { it.isNotBlank() }?.take(50))
    }

    suspend fun torrents(page: Int): DebridPage<DebridTorrent> {
        require(page > 0)
        val rows = arr(request("torrents", page = page))
        val result = (0 until rows.length()).mapNotNull { i ->
            val j = rows.optJSONObject(i) ?: return@mapNotNull null
            val id = safeId(j.optString("id")) ?: return@mapNotNull null
            DebridTorrent(id, j.optString("filename").take(500), j.optString("status").take(50),
                j.optInt("progress").coerceIn(0, 100), j.optLong("bytes").coerceAtLeast(0))
        }
        return DebridPage(result, rows.length() == PAGE_SIZE)
    }

    suspend fun downloads(page: Int): DebridPage<DebridDownload> {
        require(page > 0)
        val rows = arr(request("downloads", page = page))
        val result = (0 until rows.length()).mapNotNull { i ->
            val j = rows.optJSONObject(i) ?: return@mapNotNull null
            val id = safeId(j.optString("id")) ?: return@mapNotNull null
            val name = j.optString("filename").take(500)
            val original = debridHosterLink(j.optString("link"))
            val download = debridSafeMediaUrl(j.optString("download"))
            if (original == null && download == null) return@mapNotNull null
            DebridDownload(id, name, j.optLong("filesize").coerceAtLeast(0), original, download)
        }
        return DebridPage(result, rows.length() == PAGE_SIZE)
    }

    suspend fun detail(id: String): DebridDetail {
        require(safeId(id) != null)
        val j = obj(request("torrents", "info", id))
        val rows = j.optJSONArray("files") ?: JSONArray()
        val links = j.optJSONArray("links") ?: JSONArray()
        val selectedCount = (0 until rows.length()).count { rows.optJSONObject(it)?.optInt("selected") == 1 }
        val validLinks = selectedCount == links.length()
        var index = 0
        val files = (0 until rows.length()).mapNotNull { i ->
            val file = rows.optJSONObject(i) ?: return@mapNotNull null
            val selected = file.optInt("selected") == 1
            val link = if (selected) {
                val candidate = if (validLinks) links.optString(index) else ""
                index++
                debridHosterLink(candidate)
            } else null
            val number = file.optInt("id", -1)
            if (number < 0) null else DebridFile(number, file.optString("path").take(1000),
                file.optLong("bytes").coerceAtLeast(0), selected, link)
        }
        return DebridDetail(id, j.optString("filename").take(500), j.optString("status").take(50),
            files, !validLinks && j.optString("status") == "downloaded")
    }

    suspend fun unrestrict(link: String): String {
        val safe = debridHosterLink(link) ?: throw IOException("O link do arquivo não é válido.")
        val j = obj(request("unrestrict", "link", form = FormBody.Builder().add("link", safe).build()))
        return debridSafeMediaUrl(j.optString("download"))
            ?: throw IOException("O Real-Debrid não retornou um link de vídeo válido.")
    }

    suspend fun addMagnet(magnet: String): String {
        require(debridValidMagnet(magnet))
        val j = obj(request("torrents", "addMagnet", form = FormBody.Builder().add("magnet", magnet).build()))
        return safeId(j.optString("id")) ?: throw IOException("Não foi possível identificar o torrent criado.")
    }

    suspend fun selectFiles(id: String, ids: Set<Int>) {
        require(safeId(id) != null && ids.isNotEmpty() && ids.size <= 5000 && ids.all { it >= 0 })
        request("torrents", "selectFiles", id,
            form = FormBody.Builder().add("files", ids.sorted().joinToString(",")).build())
    }

    private suspend fun request(vararg path: String, page: Int? = null, form: FormBody? = null): String {
        val builder = base.newBuilder()
        path.forEach(builder::addPathSegment)
        if (page != null) builder.addQueryParameter("page", page.toString()).addQueryParameter("limit", PAGE_SIZE.toString())
        val request = Request.Builder().url(builder.build()).header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
        if (form != null) request.post(form)
        return client.newCall(request.build()).awaitDebrid()
    }

    private fun obj(raw: String) = try { JSONObject(raw) } catch (_: Exception) { throw IOException("Resposta inválida do Real-Debrid.") }
    private fun arr(raw: String) = try { JSONArray(raw) } catch (_: Exception) { throw IOException("Resposta inválida do Real-Debrid.") }

    companion object { const val PAGE_SIZE = 50 }
}

private fun safeId(id: String) = id.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,80}")) }

private suspend fun Call.awaitDebrid(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(IOException("Não foi possível conectar ao Real-Debrid. Confira sua rede."))
        }
        override fun onResponse(call: Call, response: Response) {
            try {
                response.use {
                    if (!it.isSuccessful) {
                        val message = when (it.code) {
                            401 -> "Token inválido ou expirado. Confira seu token no Real-Debrid."
                            403 -> "A conta não tem permissão para esta ação. Confira sua assinatura no Real-Debrid."
                            404 -> "Este item não está mais disponível no Real-Debrid."
                            429 -> "Muitas solicitações. Aguarde e tente novamente."
                            else -> "O Real-Debrid não concluiu a solicitação (HTTP ${it.code})."
                        }
                        throw IOException(message)
                    }
                    val source = it.body?.source() ?: return@use ""
                    val buffer = okio.Buffer()
                    var size = 0L
                    while (true) {
                        val n = source.read(buffer, 8192)
                        if (n == -1L) break
                        size += n
                        if (size > 2_000_000) throw IOException("Resposta do Real-Debrid excedeu o limite.")
                    }
                    buffer.readUtf8()
                }.let { if (continuation.isActive) continuation.resume(it) }
            } catch (e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }
    })
}
