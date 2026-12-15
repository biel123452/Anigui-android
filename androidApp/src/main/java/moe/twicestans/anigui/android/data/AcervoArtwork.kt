package moe.twicestans.anigui.android.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class AcervoArtwork(
    val cover: String?,
    val background: String?,
    val anime: DiscoveryAnime? = null,
    val cinema: StremioTitle? = null
) {
    companion object {
        fun fromAnime(anime: DiscoveryAnime) = AcervoArtwork(anime.cover, anime.banner, anime)
    }
}

private val trailingYear = Regex("""\s*[\[(](\d{4})[)\]]\s*$""")

internal fun findCinemetaArtworkMatch(folder: String, titles: List<StremioTitle>): StremioTitle? {
    val year = trailingYear.find(folder)?.groupValues?.get(1)
    val key = animeTitleKey(folder.replace(trailingYear, ""))
    if (key.isBlank()) return null
    return titles.singleOrNull {
        animeTitleKey(it.name) == key && (year == null || it.year.take(4) == year)
    }
}

internal class AcervoArtworkLookup(
    private val anime: AnimeDiscovery,
    private val cinema: StremioDebridApi = StremioDebridApi()
) {
    private val lock = Mutex()
    private val cache = LinkedHashMap<String, AcervoArtwork?>()

    suspend fun find(path: String): AcervoArtwork? = lock.withLock {
        if (cache.containsKey(path)) return@withLock cache[path]
        val folder = path.substringAfterLast('/')
        if (!isPublicAnimeQuery(folder) || folder.length < 2) return@withLock null
        val films = path.split('/').any { animeTitleKey(it) in setOf("filmes", "movies") }
        var failed = false
        suspend fun <T> attempt(load: suspend () -> T): T? = try {
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            null
        }

        val animeMatch = if (films) null else attempt { anime.forFolder(folder) }
        val animeArtwork = animeMatch?.let { AcervoArtwork.fromAnime(it) }
        val art = if (animeArtwork?.cover != null || animeArtwork?.background != null) animeArtwork else {
            val query = folder.replace(trailingYear, "").trim()
            val kinds = if (films) listOf(StremioKind.Movie, StremioKind.Series)
                else listOf(StremioKind.Series, StremioKind.Movie)
            var cinemaArtwork: AcervoArtwork? = null
            for (kind in kinds) {
                val results = attempt { cinema.catalog(kind, StremioShelf.Popular, query) }.orEmpty()
                val match = findCinemetaArtworkMatch(folder, results) ?: continue
                if (match.poster != null || match.background != null) {
                    val large = match.poster?.replace("/poster/small/", "/poster/large/")
                    cinemaArtwork = AcervoArtwork(large, match.background, animeMatch, match)
                    break
                }
            }
            cinemaArtwork ?: animeArtwork ?: if (films) {
                attempt { anime.forFolder(query) }?.takeIf { match ->
                    val year = trailingYear.find(folder)?.groupValues?.get(1)
                    year == null || match.year?.toString() == year
                }?.let { AcervoArtwork.fromAnime(it) }
            } else null
        }
        if (!failed) {
            if (cache.size >= 192) cache.remove(cache.keys.first())
            cache[path] = art
        }
        art
    }
}
