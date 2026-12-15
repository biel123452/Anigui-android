package moe.twicestans.anigui.android.tv

import java.io.FilterInputStream
import java.util.TreeMap

/** Counts distinct bytes actually read, even when the demuxer seeks or retries a range. */
internal class TvReadProgress {
    private val ranges = TreeMap<Long, Long>()
    private var read = 0L
    private var size: Long? = null
    private var activity = 0L
    data class Snapshot(val bytes: Long, val total: Long?, val activity: Long)

    @Synchronized fun snapshot() = Snapshot(read, size, activity)

    fun wrap(response: TvResponse): TvResponse {
        val input = response.body ?: return response
        if (response.status !in setOf(200, 206)) return response
        val start = response.range?.substringAfter("bytes ")?.substringBefore('-')?.toLongOrNull() ?: 0
        val total = (if (response.status == 206) response.range?.substringAfter('/')?.toLongOrNull() else response.length)
            ?.takeIf { it > 0 }
        synchronized(this) { if (total != null) size = total }
        return response.copy(body = object : FilterInputStream(input) {
            private var position = start
            private fun count(n: Int) {
                if (n <= 0) return
                add(position, position + n)
                position += n
            }
            override fun read(): Int = `in`.read().also { if (it >= 0) count(1) }
            override fun read(bytes: ByteArray, off: Int, len: Int): Int = `in`.read(bytes, off, len).also(::count)
        })
    }

    @Synchronized private fun add(from: Long, to: Long) {
        activity++
        var start = from
        var end = to
        val before = ranges.floorEntry(start)
        if (before != null && before.value >= start) {
            start = before.key
            end = maxOf(end, before.value)
            read -= before.value - before.key
            ranges.remove(before.key)
        }
        while (true) {
            val next = ranges.ceilingEntry(start) ?: break
            if (next.key > end) break
            read -= next.value - next.key
            end = maxOf(end, next.value)
            ranges.remove(next.key)
        }
        ranges[start] = end
        read += end - start
    }
}


internal fun tvProgressPercent(done: Long, total: Long?): Int? =
    total?.takeIf { it > 0 }?.let { (done.toDouble() / it * 100).toInt().coerceIn(0, 100) }
