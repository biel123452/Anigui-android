package moe.twicestans.anigui.android.tv

import android.app.DownloadManager
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.twicestans.anigui.android.data.*
import java.io.IOException

internal fun createTvSources(context: Context): TvSources {
    val app = context.applicationContext
    val acervo = TvLibrary({ path -> AniService(app).list(path) }, { query -> AniService(app).search(query) })
    val stremio = StremioDebridApi()
    val artwork = AcervoArtworkLookup(AnimeDiscovery(), stremio)
    val animeThemes = AnimeThemesApi()
    fun config() = DebridTokenStore(app).readTorrentio()?.let(TorrentioConfig::parse)
        ?: throw IOException("Configure o Torrentio com Real-Debrid em Debrid → Descobrir no celular.")
    return TvSources(acervo,
        downloads = {
            withContext(Dispatchers.IO) {
                AndroidDownloads.query(app).filter { it.status == DownloadManager.STATUS_SUCCESSFUL &&
                    it.uri != null && debridPlayable(it.title) }.mapNotNull { item ->
                    val uri = item.uri ?: return@mapNotNull null
                    val available = runCatching { app.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } == true }
                        .getOrDefault(false)
                    if (available) TvDownloadItem(item.id, item.title, item.work, uri.toString()) else null
                }
            }
        },
        catalog = { kind, query -> stremio.catalog(kind, StremioShelf.Popular, query) },
        recommendations = { kind, shelf -> stremio.catalog(kind, shelf) },
        details = { stremio.details(it) },
        sources = { kind, id -> stremio.sources(withContext(Dispatchers.IO) { config() }, kind, id) },
        resolve = { item -> stremio.resolve(withContext(Dispatchers.IO) { config() }, item) },
        artwork = artwork::find,
        themes = { anime ->
            try { animeThemes.clips(anime) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
        }
    )
}
