package moe.twicestans.lumetelatv

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.twicestans.anigui.android.data.*
import moe.twicestans.anigui.android.tv.*
import moe.twicestans.lumetela.preview.TvPairWire
import org.json.JSONObject
import java.io.IOException

internal enum class StudioMode(val label: String, val description: String) {
    Phone("Pelo celular", "O Estúdio do celular procura as fontes e prepara o vídeo."),
    Standalone("Independente", "A TV busca e reproduz pela internet, mesmo com o celular desligado."),
    Hybrid("Híbrido", "A TV tenta primeiro. Se a reprodução falhar, tenta usar o Estúdio para converter.")
}

internal class DirectPlayback(val title: String, val url: String, val cookie: String = "", val acervoPath: String? = null) {
    fun fallbackData(request: String): JSONObject = JSONObject().put("title", title).put("request", request)
        .put("expires", System.currentTimeMillis() / 1000 + 60).apply {
            if (acervoPath != null) put("source", "acervo").put("path", acervoPath)
            else put("source", "stremio").put("url", url)
        }
}

/** Uses the same catalog and title resolution as the phone, with this TV's own credentials. */
internal class StandaloneStudio(context: Context) {
    private val secrets = DebridTokenStore(context)
    private val account = AniService(context)
    val hasAcervo get() = account.savedSession() != null
    val hasTorrentio get() = TorrentioConfig.parse(secrets.readTorrentio().orEmpty()) != null
    val paired get() = secrets.readTvKey() != null

    private val cinema = StremioDebridApi()
    private val artwork = AcervoArtworkLookup(AnimeDiscovery(), cinema)
    private val themeApi = AnimeThemesApi()
    private fun torrentio() = secrets.readTorrentio()?.let(TorrentioConfig::parse)
        ?: throw IOException("Pareie a TV com um celular configurado no Torrentio.")

    private val sources = TvSources(TvLibrary(account::list, account::search),
        downloads = { emptyList() },
        catalog = { kind, query -> cinema.catalog(kind, StremioShelf.Popular, query) },
        recommendations = { kind, shelf -> cinema.catalog(kind, shelf) },
        details = cinema::details,
        sources = { kind, id -> cinema.sources(torrentio(), kind, id) },
        resolve = { cinema.resolve(torrentio(), it) },
        artwork = artwork::find,
        themes = {
            try { themeApi.clips(it) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
        })

    suspend fun command(action: String, data: JSONObject): JSONObject {
        val source = data.optString("source")
        val id = data.optString("id")
        return when (action) {
            "search" -> sources.search(source, data.optString("query"), data.optString("kind"), data.optString("shelf"))
            "browse" -> sources.browse(source, id)
            "details" -> sources.titleDetails(source, id)
            "artwork" -> sources.tileArtwork(source, id)
            else -> throw IOException("A ação não está disponível neste modo.")
        }
    }

    suspend fun open(source: String, id: String): DirectPlayback = when (val choice = sources.select(source, id)) {
        is TvSourceSelection.Acervo -> {
            val item = choice.queue.items[choice.queue.index]
            DirectPlayback(item.title, account.streamUrl(item.remotePath), account.sessionCookie(), item.remotePath)
        }
        is TvSourceSelection.Direct -> DirectPlayback(choice.selection.title, choice.selection.url)
    }

    suspend fun pair(client: StudioClient, session: String, rawCode: String) {
        val code = TvPairWire.code(rawCode) ?: throw IOException("Confira os 32 caracteres do código.")
        val response = client.command(session, "pair", JSONObject().put("proof", TvPairWire.proof(code, session)))
        val data = try { JSONObject(TvPairWire.open(code, "pair/$session", response.getString("data"))) }
            catch (_: Exception) { throw IOException("O código não corresponde à resposta do celular.") }
        val key = data.optString("deviceKey").takeIf { it.matches(Regex("[a-f0-9]{32}")) }
            ?: throw IOException("O celular não enviou uma chave válida.")
        withContext(Dispatchers.IO) {
            val acervo = data.optString("acervo").takeIf { it.isNotBlank() }
            val torrentio = data.optString("torrentio").takeIf { it.isNotBlank() }?.let {
                TorrentioConfig.parse(it) ?: throw IOException("Configuração do Torrentio inválida.")
            }
            if (acervo != null) account.importSession(acervo) else account.signOut()
            if (torrentio != null) secrets.saveTorrentio(torrentio.manifest.toString()) else secrets.clearTorrentio()
            secrets.saveTvKey(key)
        }
    }

    suspend fun forget() = withContext(Dispatchers.IO) {
        account.signOut()
        secrets.clearTorrentio()
        secrets.clearTvKey()
    }

    suspend fun requestConversion(client: StudioClient, session: String, media: DirectPlayback, request: String) {
        val key = withContext(Dispatchers.IO) { secrets.readTvKey() }
            ?: throw IOException("Pareie esta TV antes de usar o modo híbrido.")
        val encrypted = TvPairWire.seal(key, "hybrid/$session", media.fallbackData(request).toString())
        client.command(session, "hybrid", JSONObject().put("data", encrypted))
    }
}
