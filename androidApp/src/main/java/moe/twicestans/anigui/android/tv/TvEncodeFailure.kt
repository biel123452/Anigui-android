package moe.twicestans.anigui.android.tv

import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

internal enum class TvEncoderInput(val pixelFormat: String) { Planar("yuv420p"), Semiplanar("nv12") }

internal enum class TvEncodeFailure(val message: String) {
    EncoderStartup("O encoder H.264 do Android não aceitou a configuração. Tente o perfil Leve; no Site local, Legenda na TV também permite usar Preservar vídeo quando disponível."),
    Captions("O motor não conseguiu abrir ou renderizar a legenda. Tente outra faixa, um arquivo de legenda separado ou Legenda na TV no Site local."),
    VideoFilter("O motor não conseguiu aplicar um filtro de vídeo. No Site local, tente o perfil Preservar vídeo com Legenda na TV quando disponível."),
    Storage("O motor não conseguiu gravar os trechos. Confira o espaço livre e se o cartão SD ainda está conectado."),
    Arguments("O motor do Android rejeitou um parâmetro da conversão (TV-ARG)."),
    Source("A leitura do vídeo foi interrompida. Confira a conexão com a origem ou abra um arquivo já baixado.")
}

internal data class TvEncodeResult(val success: Boolean, val failure: TvEncodeFailure?)

internal fun tvEncodeFailure(line: String): TvEncodeFailure? {
    val message = line.lowercase(Locale.ROOT)
    return when {
        "invalid time base" in message || "unrecognized option" in message || "option not found" in message ->
            TvEncodeFailure.Arguments
        "mediacodec configure failed" in message || "mediacodec failed to start" in message ->
            TvEncodeFailure.EncoderStartup
        ("[parsed_subtitles_" in message || "[parsed_ass_" in message) &&
            listOf("unable to open", "unable to locate", "could not", "failed", "no such file").any(message::contains) ->
            TvEncodeFailure.Captions
        "no such filter" in message || "unsupported input transfer" in message ->
            TvEncodeFailure.VideoFilter
        "no space left on device" in message ||
            ("[hls " in message && "failed to open file" in message) ->
            TvEncodeFailure.Storage
        ("[http " in message || "[tcp " in message) &&
            listOf("server returned", "connection timed out", "connection refused", "stream ends prematurely")
                .any(message::contains) -> TvEncodeFailure.Source
        else -> null
    }
}

internal suspend fun startTvEncoder(
    directory: File, progress: AtomicLong, attempt: suspend (TvEncoderInput) -> TvEncodeResult
): TvEncodeResult {
    val first = attempt(TvEncoderInput.Planar)
    // Never replace a stream the TV could already have started. The retry retains the
    // selected subtitles and source timestamps and only changes the MediaCodec pixel layout.
    if (first.success || first.failure != TvEncodeFailure.EncoderStartup || progress.get() > 0 ||
        directory.list()?.none { it.endsWith(".m3u8") || it.endsWith(".ts") } != true) return first
    return attempt(TvEncoderInput.Semiplanar)
}
