package moe.twicestans.anigui.android.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class DiscoveryAnime(
    val id: Int,
    val malId: Int?,
    val romaji: String,
    val english: String?,
    val native: String?,
    val synonyms: List<String>,
    val description: String?,
    val cover: String?,
    val trailer: String?,
    val format: String?,
    val year: Int?,
    val score: Int?,
    val episodes: Int? = null,
    val banner: String? = null,
    val studios: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val duration: Int? = null
) {
    val title get() = english ?: romaji
    val aliases get() = listOfNotNull(romaji, english, native) + synonyms
    val malUrl get() = malId?.let { "https://myanimelist.net/anime/$it" }

    fun titleFor(query: String) =
        aliases.firstOrNull { animeTitleKey(it) == animeTitleKey(query) } ?: title

    fun titleForPortuguese() = when (id) {
        199 -> titleFor("A Viagem de Chihiro")
        else -> title
    }
}

private val marks = Regex("\\p{M}+")
private val otherTitleChars = Regex("[^\\p{L}\\p{N}]+")
internal fun animeTitleKey(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKD).replace(marks, "")
        .lowercase(Locale.ROOT).replace(otherTitleChars, " ").trim()

private val alphabetPath = Regex("(?:letra [a-z]|[a-z]|0 9|numeros|outros)")
private val listRoot = setOf("anime", "animes", "filmes", "movies")
internal fun animeFolder(path: String): String? {
    val parts = path.trim('/').split('/').filter { it.isNotBlank() }
    val root = parts.indexOfFirst { animeTitleKey(it) in listRoot }
    if (root < 0) return null
    val firstTitle = (root + 1 until parts.size).firstOrNull { !alphabetPath.matches(animeTitleKey(parts[it])) }
        ?: return null
    val name = parts[firstTitle]
    if (name.substringAfterLast('.', "").lowercase() in searchFileExtensions) return null
    return parts.take(firstTitle + 1).joinToString("/")
}

private val searchFileExtensions = setOf("mkv", "mp4", "webm", "avi", "mov", "m4v", "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "ass", "ssa", "srt", "vtt")
internal fun isPublicAnimeQuery(query: String): Boolean =
    '/' !in query && '\\' !in query && query.substringAfterLast('.', "").lowercase(Locale.ROOT) !in searchFileExtensions

internal fun SearchHit.isFolder(): Boolean =
    kind.lowercase(Locale.ROOT) in setOf("directory", "dir", "folder", "pasta") ||
        (kind.isBlank() && name.substringAfterLast('.', "").lowercase(Locale.ROOT) !in searchFileExtensions)

internal fun SearchHit.isPlayableFile(): Boolean =
    !isFolder() && AniFile(name, false, 0, "", null).isPlayable

/** Be conservative: a sequel or an edition with extra words is not automatically the same title. */
internal fun DiscoveryAnime.matchFolder(folder: String): Boolean {
    val value = animeTitleKey(folder)
    if (value.isBlank()) return false
    val words = value.split(' ')
    return aliases.any { alias ->
        val key = animeTitleKey(alias)
        val aliasWords = key.split(' ')
        value == key || (words.size >= 4 && aliasWords.size - words.size in 1..2 &&
            key.startsWith("$value ") && value.length * 100 >= key.length * 58)
    }
}

internal fun DiscoveryAnime.acervoQueries(): List<String> = buildList {
    add(romaji)
    // The remote directory can be abbreviated (e.g. "Sen to Chihiro no").
    val words = romaji.split(Regex("\\s+"))
    if (words.size >= 5) add(words.take(4).joinToString(" "))
    english?.let(::add)
    native?.let(::add)
}.filter { it.length >= 2 }.distinctBy(::animeTitleKey).take(4)

internal suspend fun findAnimeFolders(
    anime: DiscoveryAnime, lookup: suspend (String) -> List<SearchHit>
): List<String> {
    val folders = linkedSetOf<String>()
    for (query in anime.acervoQueries()) {
        lookup(query).forEach { hit ->
            val folder = animeFolder(hit.path) ?: hit.path.trim('/').takeIf { hit.isFolder() && it.isNotBlank() }
            if (folder != null && anime.matchFolder(folder.substringAfterLast('/'))) folders.add(folder)
        }
        // A canonical or truncated title folder contains its editions and files.
        if (folders.isNotEmpty()) break
    }
    return folders.take(5)
}

internal data class AnimeCast(val name: String, val image: String?, val voice: String?,
    val description: String? = null, val voiceImage: String? = null)
internal data class AnimeEditorial(val cast: List<AnimeCast>, val recommendations: List<DiscoveryAnime>)

internal class AnimeDiscovery(private val client: OkHttpClient = publicAnimeClient) {
    private val lock = Mutex()
    private var lastRequestAt = 0L
    private val cache = LinkedHashMap<String, Pair<Long, List<DiscoveryAnime>>>()

    suspend fun trending(): List<DiscoveryAnime> = get(
        "trending", "query { Page(perPage: 12) { media(type: ANIME, isAdult: false, sort: TRENDING_DESC) { $fields } } }",
        JSONObject(), 30 * 60_000L
    )

    suspend fun search(query: String): List<DiscoveryAnime> {
        val title = query.trim().take(140)
        if (title.length < 2) return emptyList()
        return get(
            "search:${animeTitleKey(title)}",
            "query(\$title: String!) { Page(perPage: 12) { media(type: ANIME, isAdult: false, search: \$title) { $fields } } }",
            JSONObject().put("title", title), 15 * 60_000L
        )
    }

    suspend fun forFolder(title: String): DiscoveryAnime? =
        search(title).singleOrNull { it.matchFolder(title) }

    suspend fun editorial(id: Int): AnimeEditorial {
        val query = """
            query(${'$'}id: Int!) {
              Media(id: ${'$'}id, type: ANIME) {
                characters(perPage: 8, sort: [ROLE, FAVOURITES_DESC]) {
                  edges { node { name { full } image { large } description(asHtml: false) } voiceActors(language: JAPANESE) { name { full } image { large } } }
                }
                recommendations(perPage: 8, sort: RATING_DESC) {
                  nodes { mediaRecommendation { isAdult $fields } }
                }
              }
            }
        """.trimIndent()
        val json = request(query, JSONObject().put("id", id))
        val media = json.optJSONObject("data")?.optJSONObject("Media")
            ?: throw IOException("O AniList não retornou os detalhes do anime.")
        val edges = media.optJSONObject("characters")?.optJSONArray("edges") ?: JSONArray()
        val cast = (0 until minOf(edges.length(), 8)).mapNotNull { index ->
            val edge = edges.optJSONObject(index) ?: return@mapNotNull null
            val node = edge.optJSONObject("node") ?: return@mapNotNull null
            val name = node.optJSONObject("name")?.stringValue("full") ?: return@mapNotNull null
            val voice = edge.optJSONArray("voiceActors")?.optJSONObject(0)
            AnimeCast(name, node.optJSONObject("image")?.stringValue("large")?.takeIf(::isDiscoveryCharacter),
                voice?.optJSONObject("name")?.stringValue("full"), node.stringValue("description")?.take(8000),
                voice?.optJSONObject("image")?.stringValue("large")?.takeIf(::isDiscoveryCharacter))
        }
        val nodes = media.optJSONObject("recommendations")?.optJSONArray("nodes") ?: JSONArray()
        val recommendations = JSONArray()
        for (index in 0 until minOf(nodes.length(), 8)) {
            val row = nodes.optJSONObject(index)?.optJSONObject("mediaRecommendation") ?: continue
            if (!row.optBoolean("isAdult", true) && row.optInt("id") != id) recommendations.put(row)
        }
        return AnimeEditorial(cast, parseDiscovery(recommendations))
    }

    private suspend fun request(query: String, variables: JSONObject): JSONObject {
        val body = JSONObject().put("query", query).put("variables", variables)
        val request = Request.Builder().url("https://graphql.anilist.co")
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return JSONObject(client.readPublic(request, 512 * 1024).toString(Charsets.UTF_8))
    }

    private suspend fun get(key: String, query: String, variables: JSONObject, ttl: Long): List<DiscoveryAnime> =
        lock.withLock {
            val now = System.nanoTime() / 1_000_000
            val previous = cache[key]
            if (previous != null && now - previous.first < ttl) return@withLock previous.second
            delay((900 - (now - lastRequestAt)).coerceAtLeast(0))
            lastRequestAt = System.nanoTime() / 1_000_000
            try {
                val json = request(query, variables)
                val data = json.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
                    ?: throw IOException("O AniList não retornou resultados desta vez.")
                val results = parseDiscovery(data)
                if (cache.size >= 128) cache.remove(cache.keys.first())
                cache[key] = (System.nanoTime() / 1_000_000) to results
                results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                previous?.second ?: throw IOException("O catálogo do AniList está indisponível. Tente novamente em instantes.", e)
            }
        }

    private companion object {
        const val fields = "id idMal title { romaji english native } synonyms description(asHtml: false) " +
            "coverImage { extraLarge large medium } bannerImage trailer { id site } format seasonYear averageScore episodes duration genres studios(isMain: true) { nodes { name } }"
    }
}

private fun JSONObject.stringValue(key: String) = optString(key).takeIf { !isNull(key) && it.isNotBlank() }

internal fun parseDiscovery(data: JSONArray): List<DiscoveryAnime> = (0 until data.length()).mapNotNull { i ->
    val row = data.optJSONObject(i) ?: return@mapNotNull null
    val id = row.optInt("id").takeIf { it > 0 } ?: return@mapNotNull null
    val titles = row.optJSONObject("title") ?: return@mapNotNull null
    val romaji = titles.stringValue("romaji") ?: return@mapNotNull null
    val synonyms = row.optJSONArray("synonyms") ?: JSONArray()
    val cover = row.optJSONObject("coverImage")
    val trailer = row.optJSONObject("trailer")
    val yt = trailer?.stringValue("id")
        ?.takeIf { trailer.optString("site").equals("youtube", true) && Regex("[A-Za-z0-9_-]{11}").matches(it) }
    DiscoveryAnime(
        id, row.optInt("idMal").takeIf { it > 0 }, romaji, titles.stringValue("english"), titles.stringValue("native"),
        (0 until minOf(50, synonyms.length())).mapNotNull { idx -> synonyms.optString(idx).takeIf { !synonyms.isNull(idx) } },
        row.stringValue("description")?.take(8000),
        listOf("extraLarge", "large", "medium").firstNotNullOfOrNull { cover?.stringValue(it)?.takeIf(::isDiscoveryCover) },
        yt?.let { "https://www.youtube.com/watch?v=$it" }, row.stringValue("format"),
        row.optInt("seasonYear").takeIf { it > 0 }, row.optInt("averageScore").takeIf { it in 1..100 },
        row.optInt("episodes").takeIf { it in 1..MaxTrackedEpisode },
        row.stringValue("bannerImage")?.takeIf(::isDiscoveryBanner),
        row.optJSONObject("studios")?.optJSONArray("nodes")?.let { studios ->
            (0 until minOf(4, studios.length())).mapNotNull { studios.optJSONObject(it)?.stringValue("name") }
        }.orEmpty(),
        row.optJSONArray("genres")?.let { genres ->
            (0 until minOf(6, genres.length())).mapNotNull { genres.optString(it).takeIf(String::isNotBlank) }
        }.orEmpty(),
        row.optInt("duration").takeIf { it > 0 }
    )
}.distinctBy { it.id }

internal fun isDiscoveryCover(text: String): Boolean = text.toHttpUrlOrNull()?.let {
    it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
        it.host in setOf("s4.anilist.co", "s3.anilist.co") && it.encodedPath.startsWith("/file/anilistcdn/media/anime/")
} == true

internal fun isDiscoveryCharacter(text: String): Boolean = text.toHttpUrlOrNull()?.let {
    it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
        it.host in setOf("s4.anilist.co", "s3.anilist.co") &&
        it.query == null && it.fragment == null &&
        Regex("/file/anilistcdn/(?:character|staff)/(?:large|medium)/[A-Za-z0-9._-]+").matches(it.encodedPath)
} == true

internal fun isDiscoveryBanner(text: String): Boolean = text.toHttpUrlOrNull()?.let {
    it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
        it.host in setOf("s4.anilist.co", "s3.anilist.co") &&
        it.encodedPath.startsWith("/file/anilistcdn/media/anime/banner/")
} == true

internal val publicAnimeClient = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false)
    .connectTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).build()

internal suspend fun OkHttpClient.readPublic(request: Request, limit: Int): ByteArray =
    suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val bytes = response.use {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val input = it.body?.source() ?: throw IOException("Resposta vazia.")
                        if (input.request(limit + 1L)) throw IOException("Resposta grande demais.")
                        input.readByteArray()
                    }
                    continuation.resume(bytes)
                } catch (e: IOException) {
                    continuation.resumeWithException(e)
                }
            }
        })
    }
