package moe.twicestans.anigui.android.tv

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit

internal data class TvSelection(val title: String, val url: String, val cookie: String = "")

internal interface TvSource {
    fun read(request: TvRequest, mediaType: String): TvResponse
    fun close() = Unit
}

internal fun tvSource(context: Context, selection: TvSelection): TvSource {
    val uri = Uri.parse(selection.url)
    return when (uri.scheme) {
        "content", "android.resource" -> ContentTvSource(context, uri)
        "https" -> RemoteTvSource(requireNotNull(selection.url.toHttpUrlOrNull()), selection.cookie)
        else -> error("Escolha um vídeo local ou um arquivo por HTTPS.")
    }
}

private class ContentTvSource(private val context: Context, private val uri: Uri) : TvSource {
    private val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        ?.takeIf { it >= 0 } ?: throw IOException("Copie o vídeo para a memória do celular e selecione o arquivo local.")

    override fun read(request: TvRequest, mediaType: String): TvResponse = tvSeekable(request, size, mediaType) { offset ->
        val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r")
            ?: throw IOException("Não foi possível abrir o vídeo.")
        val input = descriptor.createInputStream()
        try {
            // AutoCloseInputStream accounts for the asset's start offset; skip must be exact.
            var left = offset
            while (left > 0) {
                val skipped = input.skip(left)
                if (skipped > 0) left -= skipped
                else if (input.read() < 0) throw IOException("Não foi possível buscar no arquivo.")
                else left--
            }
            input
        } catch (e: Exception) {
            input.close()
            throw e
        }
    }
}

private val partialRange = Regex("bytes ([0-9]{1,19})-([0-9]{1,19})/([0-9]{1,19})")
private val unsatisfiedRange = Regex("""bytes \*/[0-9]{1,19}""")

internal class RemoteTvSource(
    private val upstream: HttpUrl, private val cookie: String,
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
) : TvSource {
    init {
        if (!upstream.isHttps || upstream.username.isNotEmpty() || upstream.password.isNotEmpty()) {
            throw IOException("Use um link direto HTTPS sem usuário e senha no endereço.")
        }
    }

    /**
     * A successful one-byte GET confirms that FFmpeg can seek. For providers ignoring
     * Range, keep the same response and copy it once instead of repeatedly restarting it.
     */
    suspend fun prepare(directory: File, cacheLimit: Long, minimumFree: Long, onCopy: () -> Unit): TvSource {
        val response = try { fetch("bytes=0-0") } catch (_: IOException) {
            throw IOException("Não foi possível conectar à origem na nuvem. Verifique a internet e tente novamente.")
        }
        response.use {
            val body = response.body ?: throw IOException("A origem na nuvem não enviou um arquivo.")
            val contentType = body.contentType()
            val looksLikePage = contentType?.let {
                it.subtype in setOf("html", "xhtml+xml", "json") || it.subtype.endsWith("+json")
            } ?: false
            if (response.code in setOf(401, 403)) {
                throw IOException("A origem recusou o acesso. Renove sua sessão no Acervo ou confira o link.")
            }
            if (looksLikePage || !isIdentity(response)) {
                throw IOException("O endereço não retornou o vídeo. Use um link direto HTTPS, como MP4 ou MKV.")
            }
            if (response.code == 206 && matchingRange(response, "bytes=0-0") != null) return this
            if (response.code != 200) {
                throw IOException("A origem não enviou um vídeo legível (HTTP ${response.code}). Confira o link ou baixe pelo Acervo.")
            }

            val limit = minOf(cacheLimit, directory.usableSpace - minimumFree)
            val tooLarge = "Não há espaço para copiar este vídeo. Tente um arquivo menor ou um link que permita leitura por trechos."
            val expected = body.contentLength()
            val incomplete = "A cópia do vídeo da nuvem ficou incompleta. Tente novamente."
            if (limit <= 0 || expected > limit) throw IOException(tooLarge)
            onCopy()
            val destination = File(directory, "cloud-input")
            val context = currentCoroutineContext()
            var copied = 0L
            try {
                body.byteStream().use { input ->
                    destination.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            context.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            copied += count
                            if (copied > limit) throw IOException(tooLarge)
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (copied == 0L || (expected >= 0 && copied != expected)) {
                    throw IOException(incomplete)
                }
            } catch (e: Exception) {
                destination.delete()
                if (e is IOException && e.message !in setOf(tooLarge, incomplete)) {
                    throw IOException("A cópia do vídeo da nuvem foi interrompida. Verifique a conexão e o espaço no celular.")
                }
                throw e
            }
            return object : TvSource {
                override fun read(request: TvRequest, mediaType: String) = tvFile(request, destination, mediaType)
            }
        }
    }

    override fun read(request: TvRequest, mediaType: String): TvResponse {
        if (request.range != null && !request.range.matches(Regex("bytes=[0-9]{0,19}-[0-9]{0,19}", RegexOption.IGNORE_CASE))) {
            return TvResponse(416)
        }
        val fetchRange = if (request.head) "bytes=0-0" else request.range
        val response = fetch(fetchRange)
        val body = response.body
        val size = body?.contentLength()?.takeIf { it >= 0 }
        val header = response.header("Content-Range")
        if (isIdentity(response)) {
            if (response.code == 206 && fetchRange != null) {
                val total = matchingRange(response, fetchRange)
                if (total != null) {
                    if (!request.head) return TvResponse(206, mediaType, size, header, seekable = true,
                        body = body?.byteStream(), close = response::close)
                    response.close()
                    return tvSeekable(request, total, mediaType) { error("HEAD has no stream") }
                }
            } else if (response.code == 200 && fetchRange == null && body != null) {
                return TvResponse(200, mediaType, size, seekable = true,
                    body = body.byteStream(), close = response::close)
            } else if (response.code == 416 && !request.head && header != null && unsatisfiedRange.matches(header)) {
                response.close()
                return TvResponse(416, range = header, seekable = true)
            }
        }
        response.close()
        return TvResponse(502)
    }

    private fun matchingRange(response: Response, requested: String): Long? {
        val (start, end, total) = response.header("Content-Range")?.let(partialRange::matchEntire)?.destructured
            ?: return null
        val size = total.toLongOrNull() ?: return null
        val selected = tvRange(requested, size) ?: return null
        if (selected.start != start.toLongOrNull() || selected.end != end.toLongOrNull() ||
            response.body?.contentLength() != selected.end - selected.start + 1) return null
        return size
    }

    private fun isIdentity(response: Response) =
        response.header("Content-Encoding")?.equals("identity", ignoreCase = true) != false

    private fun fetch(range: String?): Response {
        var target = upstream
        repeat(5) {
            val request = Request.Builder().url(target).header("Accept-Encoding", "identity")
            range?.let { request.header("Range", it) }
            if (cookie.isNotBlank() && target.host == upstream.host && target.port == upstream.port) {
                request.header("Cookie", cookie)
            }
            val response = client.newCall(request.build()).execute()
            if (response.code !in setOf(301, 302, 303, 307, 308)) return response
            val next = response.use { it.header("Location")?.let(target::resolve) }
            if (next == null || !next.isHttps || next.username.isNotEmpty() || next.password.isNotEmpty()) {
                throw IOException("Redirecionamento inválido.")
            }
            target = next
        }
        throw IOException("Muitos redirecionamentos.")
    }

    override fun close() {
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
    }
}

internal fun sameSubnet(address: InetAddress, peer: InetAddress, prefix: Int): Boolean {
    val a = address.address
    val b = peer.address
    if (a.size != 4 || b.size != 4 || prefix !in 1..32) return false
    return a.indices.all { i ->
        val bits = (prefix - 8 * i).coerceIn(0, 8)
        val mask = (0xff shl (8 - bits)) and 0xff
        (a[i].toInt() and mask) == (b[i].toInt() and mask)
    }
}
