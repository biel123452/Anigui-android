package moe.twicestans.anigui.android.tv

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

internal data class TvRequest(val head: Boolean, val path: String, val range: String?)

internal class TvResponse(
    val status: Int, val type: String = "text/plain; charset=utf-8", val length: Long? = 0,
    val range: String? = null, val seekable: Boolean = false, val body: InputStream? = null,
    val location: String? = null, val close: () -> Unit = {}
) : Closeable {
    override fun close() {
        try { body?.close() } finally { close.invoke() }
    }
}

internal fun tvBytes(bytes: ByteArray, type: String, head: Boolean = false) = TvResponse(
    200, type, bytes.size.toLong(), body = if (head) null else ByteArrayInputStream(bytes)
)

internal data class TvRange(val start: Long, val end: Long)

/** Parse a single HTTP range. Multipart ranges and malformed numbers are rejected. */
internal fun tvRange(header: String, size: Long): TvRange? {
    if (!header.startsWith("bytes=", ignoreCase = true) || size <= 0) return null
    val token = header.substring(6)
    if (!token.matches(Regex("[0-9]{0,19}-[0-9]{0,19}"))) return null
    val (start, end) = token.split('-', limit = 2)
    if (start.isEmpty()) {
        val suffix = end.toLongOrNull()?.takeIf { it > 0 } ?: return null
        return TvRange((size - suffix).coerceAtLeast(0), size - 1)
    }
    val from = start.toLongOrNull()?.takeIf { it < size } ?: return null
    val to = if (end.isEmpty()) size - 1 else (end.toLongOrNull() ?: return null).coerceAtMost(size - 1)
    return TvRange(from, to).takeIf { to >= from }
}

internal fun tvSeekable(req: TvRequest, size: Long, type: String, open: (Long) -> InputStream): TvResponse {
    val range = req.range?.let { tvRange(it, size) ?: return TvResponse(416, range = "bytes */$size", seekable = true) }
    return if (range == null) {
        TvResponse(200, type, size, seekable = true, body = if (req.head) null else open(0))
    } else {
        TvResponse(206, type, range.end - range.start + 1, "bytes ${range.start}-${range.end}/$size",
            seekable = true, body = if (req.head) null else open(range.start))
    }
}

internal fun tvFile(req: TvRequest, file: File, type: String): TvResponse {
    if (!file.isFile) return TvResponse(404)
    return tvSeekable(req, file.length(), type) { offset ->
        FileInputStream(file).also {
            try { it.channel.position(offset) } catch (e: Exception) { it.close(); throw e }
        }
    }
}

/** Only fixed routes; no keep-alive, bodies, query strings, directory listing, or arbitrary files. */
internal class TvHttp(
    address: InetAddress, port: Int = 0, private val peerAllowed: (InetAddress) -> Boolean,
    private val requireLocalHost: Boolean = false,
    private val serve: (TvRequest) -> TvResponse
) : Closeable {
    private val server = ServerSocket().also { socket ->
        try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(address, port), 16)
        } catch (e: IOException) {
            socket.close()
            throw e
        }
    }
    private val expectedHost = "${address.hostAddress}:${server.localPort}"
    val port: Int get() = server.localPort
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val workers = ThreadPoolExecutor(6, 6, 0, TimeUnit.SECONDS, ArrayBlockingQueue(8)) { work ->
        Thread(work, "anigui-tv-http").apply { isDaemon = true }
    }
    private val accept = thread(name = "anigui-tv-accept", isDaemon = true) {
        while (!server.isClosed) {
            val client = try { server.accept() } catch (_: java.io.IOException) { break }
            if (!peerAllowed(client.inetAddress)) {
                client.close()
                continue
            }
            clients.add(client)
            try {
                workers.execute {
                    try { client.use(::respond) } catch (_: Exception) { /* Client disconnected or request timed out. */ }
                    finally { clients.remove(client) }
                }
            } catch (_: RejectedExecutionException) {
                clients.remove(client)
                client.close()
            }
        }
    }

    private fun respond(client: Socket) {
        client.soTimeout = 5_000
        val input = BufferedInputStream(client.getInputStream())
        val output = BufferedOutputStream(client.getOutputStream())
        val request = try { readRequest(input) } catch (_: IllegalArgumentException) {
            send(output, TvResponse(400), head = true)
            return
        } ?: return
        val response = try { serve(request) } catch (_: Exception) { TvResponse(502) }
        send(output, response, request.head)
    }

    private fun readRequest(input: InputStream): TvRequest? {
        val requestLine = readLine(input, 1_024) ?: return null
        val parts = requestLine.split(' ')
        require(parts.size == 3 && parts[2] in listOf("HTTP/1.0", "HTTP/1.1"))
        require(parts[0] in listOf("GET", "HEAD") && parts[1].matches(Regex("/[A-Za-z0-9/_\\-.]*")))
        var range: String? = null
        var host: String? = null
        var budget = 12_288
        while (true) {
            val line = readLine(input, minOf(budget, 4_096)) ?: throw EOFException()
            if (line.isEmpty()) break
            budget -= line.length + 2
            require(budget > 0 && ':' in line)
            when (line.substringBefore(':').lowercase(Locale.ROOT)) {
                "host" -> {
                    require(host == null)
                    host = line.substringAfter(':').trim()
                }
                "range" -> {
                    require(range == null)
                    range = line.substringAfter(':').trim()
                }
                "content-length" -> require(line.substringAfter(':').trim() == "0")
                "transfer-encoding" -> throw IllegalArgumentException()
            }
        }
        require(!requireLocalHost || host == expectedHost)
        return TvRequest(parts[0] == "HEAD", parts[1], range)
    }

    private fun readLine(input: InputStream, maxLength: Int): String? {
        val line = ByteArrayOutputStream()
        while (line.size() <= maxLength) {
            val byte = input.read()
            if (byte == -1) return null
            if (byte == 13 && input.read() == 10) return line.toString(Charsets.US_ASCII.name())
            require(byte in 32..126 || byte == 9)
            line.write(byte)
        }
        throw IllegalArgumentException()
    }

    private fun send(output: BufferedOutputStream, response: TvResponse, head: Boolean) {
        response.use {
            val status = when (it.status) {
                200 -> "OK"
                206 -> "Partial Content"
                308 -> "Permanent Redirect"
                400 -> "Bad Request"
                404 -> "Not Found"
                416 -> "Range Not Satisfiable"
                503 -> "Service Unavailable"
                else -> "Bad Gateway"
            }
            val header = buildString {
                append("HTTP/1.1 ${it.status} $status\r\nConnection: close\r\n")
                append("Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n")
                append("Content-Security-Policy: default-src 'none'; style-src 'self'; script-src 'self'; connect-src 'self'; media-src 'self' blob:; frame-ancestors 'none'; base-uri 'none'\r\n")
                append("Content-Type: ${it.type}\r\n")
                it.length?.let { size -> append("Content-Length: $size\r\n") }
                it.range?.let { value -> append("Content-Range: $value\r\n") }
                it.location?.let { value -> append("Location: $value\r\n") }
                if (it.seekable) append("Accept-Ranges: bytes\r\n")
                append("\r\n")
            }
            output.write(header.toByteArray(Charsets.US_ASCII))
            if (!head) it.body?.let { body ->
                val buffer = ByteArray(64 * 1024)
                var remaining = it.length ?: Long.MAX_VALUE
                while (remaining > 0) {
                    val count = body.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
            output.flush()
        }
    }

    override fun close() {
        server.close()
        workers.shutdownNow()
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        accept.interrupt()
    }
}
