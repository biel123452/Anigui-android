package moe.twicestans.anigui.android.tv

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.util.UUID

internal enum class TvPrefetchPhase { Downloading, Ready, Failed }

internal data class TvPrefetchStatus(
    val phase: TvPrefetchPhase,
    val bytes: Long = 0,
    val total: Long? = null,
    val message: String? = null
)

/** Owns a private workspace on the same volume as the active conversion. */
internal class TvPreparedEpisode private constructor(val directory: File) : TvSource {
    private val file = File(directory, "cloud-input")
    suspend fun download(origin: RemoteTvSource, minimumFree: Long, onCopy: (Long, Long?) -> Unit) {
        try {
            origin.downloadForConversion(directory, Long.MAX_VALUE, minimumFree, onCopy = onCopy)
            currentCoroutineContext().ensureActive()
            if (!file.isFile || file.length() <= 0) throw IOException("A cópia do próximo episódio ficou incompleta.")
            origin.transferTemporaryCopy()
        } finally {
            origin.close()
        }
    }
    override fun read(request: TvRequest, mediaType: String) = tvFile(request, file, mediaType)
    override fun close() { directory.deleteRecursively() }

    companion object {
        fun create(volume: File): TvPreparedEpisode {
            // UUID lets the archive's existing startup sweep remove abandoned copies.
            val directory = File(volume, UUID.randomUUID().toString())
            if (!directory.mkdir()) throw IOException("Não foi possível reservar espaço para o próximo episódio.")
            return TvPreparedEpisode(directory)
        }
    }
}
