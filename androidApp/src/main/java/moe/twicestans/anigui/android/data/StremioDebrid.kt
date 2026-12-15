package moe.twicestans.anigui.android.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal enum class StremioKind(val id: String) { Movie("movie"), Series("series") }
internal enum class StremioShelf(val label: String, val id: String, val genre: String? = null) {
    Popular("Populares", "top"), Featured("Bem avaliados", "imdbRating"), Animation("Animação", "top", "Animation")
}

internal data class StremioTitle(
    val id: String, val kind: StremioKind, val name: String, val poster: String?, val year: String,
    val description: String, val background: String? = null,
    val runtime: String = "", val rating: String = "", val genres: List<String> = emptyList()
)
internal data class StremioEpisode(val id: String, val season: Int, val number: Int, val name: String)
internal data class StremioDetails(val title: StremioTitle, val episodes: List<StremioEpisode>, val trailers: List<String> = emptyList())

private val imdbId = Regex("tt[0-9]{7,12}")
private val episodeId = Regex("tt[0-9]{7,12}:[0-9]{1,5}:[0-9]{1,5}")
private val cinemeta = "https://v3-cinemeta.strem.io/".toHttpUrlOrNull()!!
private const val TorrentioHost = "torrentio.strem.fun"
internal const val TorrentioSettings = "https://torrentio.strem.fun/"

private fun HttpUrl.safeHttps() =
    isHttps && port == 443 && username.isEmpty() && password.isEmpty() && fragment == null

internal fun isCinemetaPoster(raw: String): Boolean = raw.toHttpUrlOrNull()?.let {
    it.safeHttps() && it.host == "images.metahub.space" && it.encodedPath.startsWith("/poster/") && it.query == null
} == true

internal fun isCinemetaBackground(raw: String): Boolean = raw.toHttpUrlOrNull()?.let {
    it.safeHttps() && it.host == "images.metahub.space" && it.query == null &&
        Regex("/background/(?:small|medium|large)/tt[0-9]{7,12}/img").matches(it.encodedPath)
} == true

internal class TorrentioConfig private constructor(val manifest: HttpUrl, private val token: String) {
    internal fun requestUrl(kind: StremioKind, id: String): HttpUrl =
        manifest.newBuilder().removePathSegment(1).addPathSegment("stream").addPathSegment(kind.id)
            .addPathSegment("$id.json").build()

    internal fun acceptsResolver(url: HttpUrl): Boolean {
        if (!url.safeHttps() || url.host != TorrentioHost || url.query != null) return false
        val path = url.pathSegments
        val start = if (path.firstOrNull() == "resolve") 1 else 0
        return path.getOrNull(start) == "realdebrid" && path.getOrNull(start + 1) == token &&
            path.size >= start + 5
    }

    internal fun safeLabel(raw: String, fallback: String, limit: Int): String =
        raw.replace(token, "•••", ignoreCase = true).take(limit).trim().ifBlank { fallback }

    internal fun mediaUrl(url: HttpUrl): String? = url.takeIf {
        it.safeHttps() && (it.host == "download.real-debrid.com" || it.host.endsWith(".download.real-debrid.com")) &&
            !it.toString().contains(token, ignoreCase = true) &&
            it.pathSegments.none { part -> part.contains(token, ignoreCase = true) } &&
            it.query?.contains(token, ignoreCase = true) != true
    }?.toString()

    companion object {
        fun parse(raw: String): TorrentioConfig? {
            val value = raw.trim().takeIf { it.length in 30..4096 } ?: return null
            val https = if (value.startsWith("stremio://", ignoreCase = true)) "https://" + value.substring(10) else value
            val url = https.toHttpUrlOrNull()?.takeIf {
                it.safeHttps() && it.host == TorrentioHost && it.query == null &&
                    it.pathSegments.size == 2 && it.pathSegments.last() == "manifest.json"
            } ?: return null
            val config = url.pathSegments.first()
            val tokens = config.split('|').filter { it.startsWith("realdebrid=") }
            val key = tokens.singleOrNull()?.substringAfter('=')?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{16,256}")) }
                ?: return null
            return TorrentioConfig(url, key)
        }
    }
}

internal class TorrentioSource(val label: String, val detail: String, internal val url: HttpUrl, val sizeBytes: Long = 0)

private val stremioClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .connectTimeout(10, TimeUnit.SECONDS).callTimeout(35, TimeUnit.SECONDS)
    .retryOnConnectionFailure(false).build()

internal class StremioDebridApi(private val client: OkHttpClient = stremioClient) {
    suspend fun catalog(kind: StremioKind, shelf: StremioShelf, search: String = "", skip: Int = 0): List<StremioTitle> {
        require(skip >= 0)
        val query = search.trim().take(100)
        val section = if (query.isEmpty()) shelf.id else "top"
        val extras = listOfNotNull(
            query.takeIf { it.isNotEmpty() }?.let { "search=" + encodeExtra(it) },
            shelf.genre?.takeIf { query.isEmpty() }?.let { "genre=" + encodeExtra(it) },
            skip.takeIf { it > 0 }?.let { "skip=$it" }
        ).joinToString("&")
        // Public shelves are hosted on Cinemeta's catalog CDN; search stays on the addon.
        val base = if (query.isNotEmpty()) cinemeta.newBuilder()
            else cinemeta.newBuilder().host("cinemeta-catalogs.strem.io").addPathSegment(section)
        val url = base.addPathSegment("catalog").addPathSegment(kind.id).apply {
            if (extras.isEmpty()) addPathSegment("$section.json")
            else addPathSegment(section).addEncodedPathSegment("$extras.json")
        }.build()
        val items = json(url, "Cinemeta").optJSONArray("metas") ?: throw IOException("Catálogo do Cinemeta indisponível.")
        return items.objects(100).mapNotNull { title(it, kind) }.distinctBy { it.id }
    }

    suspend fun details(item: StremioTitle): StremioDetails {
        require(imdbId.matches(item.id))
        val json = json(cinemeta.newBuilder().addPathSegment("meta").addPathSegment(item.kind.id)
            .addPathSegment("${item.id}.json").build(), "Cinemeta").optJSONObject("meta")
            ?: throw IOException("Ficha indisponível no Cinemeta.")
        val found = title(json, item.kind)?.takeIf { it.id == item.id }
        val result = found?.copy(
            poster = found.poster ?: item.poster,
            year = found.year.ifBlank { item.year },
            description = found.description.ifBlank { item.description },
            background = found.background ?: item.background,
            runtime = found.runtime.ifBlank { item.runtime },
            rating = found.rating.ifBlank { item.rating },
            genres = found.genres.ifEmpty { item.genres }
        ) ?: item
        val episodes = if (item.kind == StremioKind.Series) json.optJSONArray("videos").objects(25000).mapNotNull {
            val id = it.optString("id")
            val season = it.optInt("season", -1)
            val number = it.optInt("episode", -1)
            if (season < 0 || number < 1 || id != "${item.id}:$season:$number" || !episodeId.matches(id)) null
            else StremioEpisode(id, season, number, it.clean("title", 180).ifBlank { it.clean("name", 180) })
        }.distinctBy { it.id }.sortedWith(compareBy<StremioEpisode> { it.season }.thenBy { it.number }) else emptyList()
        val trailers = (json.optJSONArray("trailers").objects(30).map { it.optString("source") } +
            json.optJSONArray("trailerStreams").objects(30).map { it.optString("ytId") })
            .filter { it.matches(Regex("[A-Za-z0-9_-]{11}")) }.distinct().take(10)
        return StremioDetails(result, episodes, trailers)
    }

    suspend fun checkConfig(config: TorrentioConfig) {
        if (json(config.manifest, "Torrentio").optString("id") != "com.stremio.torrentio.addon")
            throw IOException("O link não corresponde ao addon Torrentio.")
    }

    suspend fun sources(config: TorrentioConfig, kind: StremioKind, id: String): List<TorrentioSource> {
        require(if (kind == StremioKind.Movie) imdbId.matches(id) else episodeId.matches(id))
        val streams = json(config.requestUrl(kind, id), "Torrentio").optJSONArray("streams")
            ?: throw IOException("O Torrentio não retornou uma lista de fontes.")
        return streams.objects(250).mapNotNull {
            val name = it.clean("name", 180)
            val url = it.optString("url").toHttpUrlOrNull()
            if (url == null || !name.startsWith("[RD+]", ignoreCase = true) ||
                (!config.acceptsResolver(url) && config.mediaUrl(url) == null)) null
            else TorrentioSource(config.safeLabel(name.removePrefix("[RD+]"), "Real-Debrid", 120),
                config.safeLabel(it.clean("description", 4000).ifBlank { it.clean("title", 4000) }, "Fonte em cache", 4000), url,
                (it.optJSONObject("behaviorHints")?.optLong("videoSize", 0) ?: 0).coerceAtLeast(0))
        }.distinctBy { it.url }
    }

    /** Keep the resolver URL (which embeds a credential) away from Media3 and the TV source. */
    suspend fun resolve(config: TorrentioConfig, source: TorrentioSource): String {
        config.mediaUrl(source.url)?.let { return it }
        if (!config.acceptsResolver(source.url)) throw IOException("Fonte do Real-Debrid inválida.")
        val location = redirect(source.url)
        return location?.let(source.url::resolve)?.let(config::mediaUrl)
            ?: throw IOException("O Real-Debrid não entregou um arquivo pronto. Escolha outra fonte ou confira sua assinatura.")
    }

    private suspend fun redirect(url: HttpUrl): String? = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(Request.Builder().url(url).header("Range", "bytes=0-0").build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(IOException("Não foi possível abrir a fonte no Torrentio."))
            }
            override fun onResponse(call: Call, response: Response) {
                val location = response.use { if (it.code in setOf(301, 302, 303, 307, 308)) it.header("Location") else null }
                continuation.resume(location)
            }
        })
    }

    private suspend fun json(url: HttpUrl, provider: String): JSONObject = try {
        JSONObject(client.readPublic(Request.Builder().url(url).build(), 8 * 1024 * 1024).toString(Charsets.UTF_8))
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) {
        throw IOException("Não foi possível consultar o $provider. Confira a conexão e tente novamente.")
    }

    private fun title(json: JSONObject, kind: StremioKind): StremioTitle? {
        val id = json.optString("imdb_id").takeIf(imdbId::matches) ?: json.optString("id")
        val name = json.clean("name", 180)
        if (!imdbId.matches(id) || name.isEmpty() || json.optString("type", kind.id) != kind.id) return null
        return StremioTitle(id, kind, name, json.optString("poster").takeIf(::isCinemetaPoster),
            json.clean("releaseInfo", 40).ifBlank { json.clean("year", 40) }, json.clean("description", 8000),
            json.optString("background").takeIf(::isCinemetaBackground),
            json.clean("runtime", 40), json.clean("imdbRating", 8).takeIf { it.toDoubleOrNull()?.let { rating -> rating in 0.0..10.0 } == true }.orEmpty(),
            json.optJSONArray("genres")?.let { genres ->
                (0 until minOf(genres.length(), 6)).mapNotNull { genres.optString(it).trim().take(30).takeIf(String::isNotBlank) }
            }.orEmpty())
    }

    private fun encodeExtra(value: String) = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    private fun JSONObject.clean(key: String, limit: Int) = optString(key, "").trim().take(limit)
    private fun JSONArray?.objects(limit: Int) = if (this == null) emptyList() else
        (0 until minOf(length(), limit)).mapNotNull(::optJSONObject)
}
