package moe.twicestans.lumetelatv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Proxy
import java.util.concurrent.TimeUnit

internal class StudioClient(val origin: String, http: OkHttpClient = OkHttpClient()) {
    init { require(studioOrigin(origin) == origin) }

    // No redirects, proxies or automatic retries: a selection/next command must never be replayed.
    private val client = http.newBuilder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()
    private val libraryClient = client.newBuilder().readTimeout(30, TimeUnit.SECONDS).build()

    private fun readBounded(input: InputStream, limit: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (out.size() + count > limit) throw IOException("Resposta muito grande do Estúdio.")
            out.write(buffer, 0, count)
        }
        return out.toString("UTF-8")
    }

    suspend fun status(): StudioStatus = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url("$origin/status").get().build()).execute().use { response ->
                if (response.code != 200) throw IOException("O Estúdio não respondeu.")
                val text = response.body?.byteStream()?.use { readBounded(it, 65_536) } ?: throw IOException("Resposta vazia.")
                parseStudioStatus(JSONObject(text))
            }
        } catch (_: Exception) {
            throw IOException("Não foi possível conectar ao Estúdio. Confira o IP e o Wi-Fi.")
        }
    }

    suspend fun command(session: String, action: String, payload: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
        require(session.matches(Regex("[a-z0-9]{12}")) && action in setOf("next", "prepare", "browse", "search", "select", "configure", "details", "artwork", "pair", "hybrid"))
        val data = payload?.toString()?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        require(data.size <= 16_384)
        val type = if (payload != null) "application/json; charset=utf-8".toMediaType() else null
        val request = Request.Builder().url("$origin/control/$session/$action")
            .header("Origin", origin).post(data.toRequestBody(type)).build()
        try {
            val network = if (action in setOf("browse", "search", "select", "details", "artwork", "pair", "hybrid")) libraryClient else client
            network.newCall(request).execute().use { response ->
                if (response.code != 200) {
                    val message = response.body?.byteStream()?.use { stream ->
                        runCatching { JSONObject(readBounded(stream, 4096)).optString("message") }.getOrNull()
                    }
                    throw IOException(message?.take(300)?.takeIf { it.isNotBlank() } ?: "A ação não está disponível nesta sessão.")
                }
                if (action in setOf("browse", "search", "details", "artwork", "pair")) {
                    val body = response.body?.byteStream()?.use { readBounded(it, 8 * 1024 * 1024) } ?: throw IOException("Resposta vazia.")
                    JSONObject(body)
                } else JSONObject()
            }
        } catch (e: IOException) { throw e }
        catch (_: Exception) { throw IOException("Não foi possível solicitar a ação. Confira o Estúdio.") }
    }
}
