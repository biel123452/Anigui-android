package moe.twicestans.anigui.android.tv

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Only the conversion's private input uses this cache. A block is published after the
 * validated fetch completes, so simultaneous readers never start a second fetch for it.
 */
internal class TvRangeCache(
    private val file: File, private val size: Long, budget: Long, private val meter: TvIoMeter,
    private val canGrow: () -> Boolean, private val upstream: (TvRequest, String) -> TvResponse,
    private val blockBytes: Int = 1024 * 1024
) : TvSource, Closeable {
    private val maxSlots = (budget / blockBytes).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    private data class Block(val slot: Int, val firstReader: Any)
    private val blocks = LinkedHashMap<Long, Block>(16, .75f, true)
    private val free = ArrayDeque<Int>()
    private val disk = RandomAccessFile(file, "rw")
    private val scratch = ByteArray(blockBytes)
    private var slots = 0
    private val closed = AtomicBoolean()
    private var memoryBlock = -1L
    private var sizeInMemory = 0
    private var memoryReader: Any? = null

    init { require(size > 0 && blockBytes > 0 && maxSlots > 0) }

    override fun read(request: TvRequest, mediaType: String) = tvSeekable(request, size, mediaType) { offset ->
        object : InputStream() {
            private val reader = Any()
            private var position = offset
            private val one = ByteArray(1)
            override fun read(): Int = if (read(one, 0, 1) == -1) -1 else one[0].toInt() and 255
            override fun read(bytes: ByteArray, off: Int, len: Int): Int {
                val count = readBlock(reader, position, bytes, off, len, mediaType)
                if (count > 0) position += count
                return count
            }
        }
    }

    @Synchronized private fun readBlock(reader: Any, position: Long, output: ByteArray, off: Int, len: Int, mediaType: String): Int {
        if (len == 0) return 0
        if (position >= size) return -1
        if (closed.get()) throw IOException("O cache da sessão foi fechado.")
        val block = position / blockBytes
        val from = block * blockBytes
        val within = (position - from).toInt()
        val count = minOf(len.toLong(), blockBytes - within.toLong(), size - position).toInt()
        val cached = blocks[block]
        if (memoryBlock == block && within + count <= sizeInMemory) {
            scratch.copyInto(output, off, within, within + count)
            if (memoryReader !== reader) meter.reuse(count)
            return count
        }
        if (cached != null) {
            disk.seek(cached.slot.toLong() * blockBytes + within)
            disk.readFully(output, off, count)
            meter.readStorage(count)
            if (cached.firstReader !== reader) meter.reuse(count)
            return count
        }

        val length = minOf(blockBytes.toLong(), size - from).toInt()
        val end = from + length - 1
        memoryBlock = -1L
        upstream(TvRequest(false, "/", "bytes=$from-$end"), mediaType).use { response ->
            val input = response.body
            if (response.status != 206 || response.range != "bytes $from-$end/$size" || input == null)
                throw IOException("A origem mudou ou não entregou o trecho solicitado.")
            var read = 0
            while (read < length) {
                if (closed.get()) throw IOException("O cache da sessão foi fechado.")
                val n = input.read(scratch, read, length - read)
                if (n < 0) throw IOException("O trecho recebido está incompleto.")
                read += n
            }
        }
        memoryBlock = block
        sizeInMemory = length
        memoryReader = reader
        // If free space fell after conversion started, recycle a slot instead of growing.
        val canAllocate = slots < maxSlots && canGrow()
        val slot = when {
            free.isNotEmpty() && canGrow() -> free.removeFirst()
            canAllocate -> slots++
            else -> blocks.entries.iterator().let { iterator ->
                if (!iterator.hasNext()) null else iterator.next().value.slot.also { iterator.remove() }
            }
        }
        if (slot != null) {
            try {
                disk.seek(slot.toLong() * blockBytes)
                disk.write(scratch, 0, length)
                blocks[block] = Block(slot, reader)
                meter.write(length.toLong())
            } catch (_: IOException) {
                // Keep the current block in memory if storage is temporarily unavailable.
                free.addLast(slot)
            }
        }
        scratch.copyInto(output, off, within, within + count)
        return count
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(this) {
            try { disk.close() } finally { file.delete() }
        }
    }
}
