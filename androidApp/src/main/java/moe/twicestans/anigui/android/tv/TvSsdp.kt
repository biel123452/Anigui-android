package moe.twicestans.anigui.android.tv

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.PriorityQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random

private const val GroupHost = "239.255.255.250"
private const val Port = 1900
private const val Server = "Android/1.0 UPnP/1.0 LumeTela/1.0"
private const val MaxAge = 180
private const val MaxPacket = 4_096

internal data class TvSsdpSearch(val target: String, val mx: Int)

internal fun tvSsdpSearch(message: String, localHost: String? = null): TvSsdpSearch? {
    val lines = message.lineSequence().toList()
    if (!lines.firstOrNull().orEmpty().trim().equals("M-SEARCH * HTTP/1.1", ignoreCase = true) ||
        !message.endsWith('\n')) return null
    val headers = mutableMapOf<String, String>()
    for (line in lines.drop(1).takeWhile { it.isNotEmpty() }) {
        val separator = line.indexOf(':')
        if (separator <= 0) return null
        val key = line.substring(0, separator).trim().lowercase(Locale.ROOT)
        if (headers.put(key, line.substring(separator + 1).trim()) != null) return null
    }
    val host = headers["host"]
    val unicast = localHost != null && host == "$localHost:$Port"
    if ((host != "$GroupHost:$Port" && !unicast) ||
        !headers["man"]?.removeSurrounding("\"").equals("ssdp:discover", ignoreCase = true)) return null
    val target = headers["st"] ?: return null
    val mx = if (unicast && headers["mx"] == null) 1
        else headers["mx"]?.toIntOrNull()?.takeIf { it > 0 }?.coerceAtMost(5) ?: return null
    return TvSsdpSearch(target, mx)
}

internal fun tvSsdpReplies(device: TvDlna, target: String): List<String> =
    device.targets.filter { target.equals(it, ignoreCase = true) || target.equals("ssdp:all", ignoreCase = true) }.map {
        "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=$MaxAge\r\nEXT:\r\nLOCATION: ${device.location}\r\n" +
            "SERVER: $Server\r\nST: $it\r\nUSN: ${device.usn(it)}\r\n\r\n"
    }

private fun TvDlna.usn(target: String) = if (target == uuid) uuid else "$uuid::$target"

internal class TvSsdp(
    private val device: TvDlna, address: InetAddress, private val peerAllowed: (InetAddress) -> Boolean,
    bindNetwork: (MulticastSocket) -> Unit = {}
) : Closeable {
    private val localHost = address.hostAddress
    private val answers = java.util.concurrent.atomic.AtomicInteger()
    val searchReplies: Int get() = answers.get()
    private val group = InetSocketAddress(InetAddress.getByName(GroupHost), Port)
    private val socket = MulticastSocket(null).also {
        try {
            val wifi = NetworkInterface.getByInetAddress(address) ?: throw IOException("Wi-Fi indisponível")
            it.reuseAddress = true
            it.bind(InetSocketAddress(Port))
            bindNetwork(it)
            it.networkInterface = wifi
            it.timeToLive = 2
            it.soTimeout = 200
            it.joinGroup(group, wifi)
        } catch (e: Exception) {
            it.close()
            throw e
        }
    }
    @Volatile private var closed = false
    private val worker = thread(name = "anigui-tv-ssdp", isDaemon = true, block = ::listen)

    private data class Reply(val deadline: Long, val destination: InetSocketAddress, val messages: List<String>)
    private fun timeMs() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

    private fun listen() {
        val pending = PriorityQueue(compareBy<Reply> { it.deadline })
        val lastSearch = mutableMapOf<Pair<InetAddress, String>, Long>()
        val packet = DatagramPacket(ByteArray(MaxPacket + 1), MaxPacket + 1)
        var announceAt = timeMs()
        var announcements = 0
        while (!closed) {
            val now = timeMs()
            if (now >= announceAt) {
                announce(alive = true)
                announceAt = now + when (announcements++) { 0 -> 1_000; 1 -> 2_000; else -> 25_000 }
            }
            while (pending.peek()?.deadline?.let { it <= now } == true) {
                val reply = pending.remove()
                val sent = reply.messages.map { send(it, reply.destination) }.any { it }
                if (sent) answers.incrementAndGet()
            }
            packet.length = packet.data.size
            try {
                socket.receive(packet)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: IOException) {
                break
            }
            if (closed || packet.length > MaxPacket || !peerAllowed(packet.address) || pending.size >= 24) continue
            val search = tvSsdpSearch(String(packet.data, packet.offset, packet.length, Charsets.US_ASCII), localHost) ?: continue
            val replies = tvSsdpReplies(device, search.target)
            if (replies.isEmpty()) continue
            val received = timeMs()
            lastSearch.entries.removeAll { received - it.value >= 1_000 }
            val key = packet.address to search.target
            if (lastSearch.size >= 48 || key in lastSearch) continue
            lastSearch[key] = received
            pending += Reply(received + Random.nextLong(search.mx * 800L), InetSocketAddress(packet.address, packet.port), replies)
        }
    }

    @Synchronized
    private fun send(message: String, destination: InetSocketAddress, onClose: Boolean = false): Boolean {
        if (closed && !onClose) return false
        val bytes = message.toByteArray(Charsets.US_ASCII)
        return runCatching { socket.send(DatagramPacket(bytes, bytes.size, destination)) }.isSuccess
    }

    fun refresh() = announce(alive = true)

    private fun announce(alive: Boolean) {
        for (target in device.targets) {
            val headers = if (alive) "CACHE-CONTROL: max-age=$MaxAge\r\nLOCATION: ${device.location}\r\nSERVER: $Server\r\n" else ""
            val subtype = if (alive) "ssdp:alive" else "ssdp:byebye"
            send("NOTIFY * HTTP/1.1\r\nHOST: $GroupHost:$Port\r\n${headers}NT: $target\r\n" +
                "NTS: $subtype\r\nUSN: ${device.usn(target)}\r\n\r\n", group, onClose = !alive)
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        announce(alive = false)
        socket.close()
        worker.interrupt()
    }
}
