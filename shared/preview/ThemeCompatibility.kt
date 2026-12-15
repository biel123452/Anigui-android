package moe.twicestans.lumetela.preview

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.TimeUnit

internal data class ThemeCompatibility(val origin: String, val session: String, val id: String) {
    suspend fun prepare(audio: Boolean): String? = withTimeoutOrNull(65_000) {
        val host = Regex("http://([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3})\\.([0-9]{1,3}):8766").matchEntire(origin)
            ?: return@withTimeoutOrNull null
        val ip = host.groupValues.drop(1).map(String::toInt)
        if (ip.any { it > 255 } || !(ip[0] == 10 || ip[0] == 192 && ip[1] == 168 || ip[0] == 172 && ip[1] in 16..31) ||
            !session.matches(Regex("[a-z0-9]{12}")) || !id.matches(Regex("[a-f0-9]{32}"))) return@withTimeoutOrNull null
        val mode = if (audio) "audio" else "video"
        val req = Request.Builder().url("$origin/control/$session/theme").header("Origin", origin)
            .post(JSONObject().put("id", id).put("mode", mode).toString().toRequestBody("application/json".toMediaType())).build()
        while (true) {
            val status = withContext(Dispatchers.IO) {
                runCatching { themeHttp.newCall(req).execute().use { it.code } }.getOrDefault(0)
            }
            if (status == 200) break
            if (status != 503) return@withTimeoutOrNull null
            delay(1200)
        }
        "$origin/theme/$session/$id/$mode.${if (audio) "m4a" else "mp4"}"
    }
}

private val themeHttp = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
    .callTimeout(5, TimeUnit.SECONDS).build()
