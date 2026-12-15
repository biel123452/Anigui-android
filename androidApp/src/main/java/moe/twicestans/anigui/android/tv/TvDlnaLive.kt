package moe.twicestans.anigui.android.tv

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Joins the encoder's atomically published MPEG-TS segments into one continuous TV response. */
internal class TvDlnaLive(private val directory: File, private val rolling: Boolean = false) {
    private enum class End { Encoding, Complete, Failed }
    @Volatile private var end = End.Encoding

    private fun firstSegment(): Int? = if (rolling) tvFirstSegment(directory) else 0
    val available: Boolean get() = end != End.Failed && firstSegment()?.let { segment(it).isReady() } == true
    fun finish(complete: Boolean) { end = if (complete) End.Complete else End.Failed }

    fun serve(request: TvRequest): TvResponse =
        firstSegment()?.takeIf { end != End.Failed && segment(it).isReady() }?.let { first ->
            TvResponse(200, TvDlnaLiveMime, length = null, live = true,
                body = if (request.head) null else LiveInput(first))
        } ?: TvResponse(503) // Range starts a fresh stream from the retained window.

    private fun segment(index: Int) = File(directory, String.format(Locale.ROOT, "part-%06d.ts", index))
    private fun File.isReady() = isFile && length() > 0

    private inner class LiveInput(private var next: Int) : InputStream() {
        private var active: FileInputStream? = null

        override fun read(): Int {
            val byte = ByteArray(1)
            return if (read(byte, 0, 1) == 1) byte[0].toInt() and 255 else -1
        }

        override fun read(bytes: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val started = System.nanoTime()
            while (true) {
                // Read the producer state before checking for another segment so a concurrent
                // final rename cannot be missed once we observe Complete.
                val terminal = end
                if (terminal == End.Failed) throw IOException("Encoding interrupted")
                if (active == null) {
                    val file = segment(next)
                    if (!file.isReady()) {
                        if (rolling && (firstSegment() ?: next) > next) throw IOException("Live window moved ahead")
                        if (terminal == End.Complete) return -1
                        if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(45)) throw IOException("No new segment")
                        Thread.sleep(60)
                        continue
                    }
                    active = FileInputStream(file)
                    next++
                }
                val current = requireNotNull(active)
                val read = current.read(bytes, off, len)
                if (read != -1) return read
                current.close()
                active = null
            }
        }

        override fun close() { active?.close() }
    }
}

internal const val TvDlnaLiveMime = "video/mpeg"
