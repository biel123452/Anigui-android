package moe.twicestans.anigui.android.tv

import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

internal data class TvIoDetails(
    val remote: Boolean, val received: Long = 0, val reused: Long = 0,
    val receiveRate: Long? = null, val writeRate: Long? = null, val readRate: Long? = null
)

internal class TvIoMeter(private val remote: Boolean, startedAt: Long) {
    private val network = AtomicLong()
    private val reused = AtomicLong()
    private val localRead = AtomicLong()
    private val written = AtomicLong()
    private var nextPart = 0
    private val outputLengths = mutableMapOf<String, Long>()
    private var previousNetwork = 0L
    private var previousRead = 0L
    private var previousWritten = 0L
    private var previousTime = startedAt
    private var receiveRate: Long? = null
    private var readRate: Long? = null
    private var writeRate: Long? = null

    fun reuse(bytes: Int) { reused.addAndGet(bytes.toLong()) }
    fun readStorage(bytes: Int) { localRead.addAndGet(bytes.toLong()) }
    fun write(bytes: Long) { written.addAndGet(bytes) }

    fun fromNetwork(input: InputStream): InputStream = counted(input, network)
    fun fromStorage(input: InputStream): InputStream = counted(input, localRead)

    private fun counted(input: InputStream, counter: AtomicLong): InputStream = object : FilterInputStream(input) {
        override fun read(): Int = `in`.read().also { if (it >= 0) counter.incrementAndGet() }
        override fun read(bytes: ByteArray, off: Int, len: Int) =
            `in`.read(bytes, off, len).also { if (it > 0) counter.addAndGet(it.toLong()) }
    }

    /** FFmpeg writes directly to disk. Count published segments and visible file growth once. */
    @Synchronized fun sample(now: Long, directory: File? = null): TvIoDetails {
        directory?.listFiles()?.let { files ->
            var lastPart = nextPart - 1
            files.forEach { file ->
                val name = file.name
                if (tvPart.matches(name)) {
                    val part = name.substringAfter("part-").substringBefore('.').toInt()
                    if (part >= nextPart) write(file.length())
                    lastPart = maxOf(part, lastPart)
                }
            }
            nextPart = lastPart + 1
            listOf(TvArchiveAudio, "captions.mkv", "finish.tmp").forEach { name ->
                val length = File(directory, name).length()
                val previous = outputLengths[name] ?: 0
                if (length > previous) { write(length - previous); outputLengths[name] = length }
            }
        }
        val received = network.get()
        val bytesRead = localRead.get()
        val bytesWritten = written.get()
        val interval = now - previousTime
        if (interval >= 1_000) {
            receiveRate = if (remote) (received - previousNetwork) * 1_000 / interval else null
            writeRate = (bytesWritten - previousWritten) * 1_000 / interval
            readRate = if (bytesRead > 0) (bytesRead - previousRead) * 1_000 / interval else null
            previousNetwork = received
            previousRead = bytesRead
            previousWritten = bytesWritten
            previousTime = now
        }
        return TvIoDetails(remote, received, reused.get(), receiveRate, writeRate, readRate)
    }
}
