package moe.twicestans.anigui.android.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal const val TvCaptionWidth = 384
internal const val TvCaptionHeight = 216
internal const val TvCaptionFps = 12
private const val CaptionLookaheadMs = 3_000
private const val CaptionStallMs = 30_000
private const val CaptionFileLimit = 96L * 1024 * 1024

internal suspend fun runTvEncoding(
    source: String, media: TvMedia, opts: TvOptions, directory: File, progress: AtomicLong
): TvEncodeResult = startTvEncoder(directory, progress) { encoderInput ->
    val failure = AtomicReference<TvEncodeFailure?>()
    val success = runTvEncodingAttempt(source, media, opts, directory, progress, encoderInput, failure)
    TvEncodeResult(success, failure.get().takeUnless { success })
}

private suspend fun runTvEncodingAttempt(
    source: String, media: TvMedia, opts: TvOptions, directory: File, progress: AtomicLong,
    encoderInput: TvEncoderInput, failure: AtomicReference<TvEncodeFailure?>
): Boolean = coroutineScope {
    if (!opts.progressiveCaptions) return@coroutineScope runFfmpeg(
        tvTranscodeArgs(source, media, opts, directory, encoderInput = encoderInput), progress, failure)

    val clock = File(directory, "caption-clock.txt")
    val cues = File(directory, "caption-live.srt")
    val finished = AtomicReference<Boolean?>()
    val failed = AtomicBoolean()
    val stopped = AtomicBoolean()
    val claimed = AtomicBoolean()
    val loopback = InetAddress.getByName("127.0.0.1")
    val path = "/${UUID.randomUUID()}/overlay"
    val extractor = async {
        val success = runFfmpeg(tvProgressiveCaptionArgs(source, requireNotNull(opts.subtitle), clock, cues), null)
        finished.set(success)
        success
    }
    try {
        TvHttp(loopback, peerAllowed = { it.isLoopbackAddress }) { request ->
            if (request.head || request.path != path || !claimed.compareAndSet(false, true)) TvResponse(404)
            else TvResponse(200, "application/octet-stream", length = null, live = true,
                body = TvCaptionFrames(clock, cues, finished, failed, stopped))
        }.use { server ->
            val url = "http://127.0.0.1:${server.port}$path"
            val encoded = runFfmpeg(tvTranscodeArgs(source, media, opts, directory, url, encoderInput), progress, failure)
            encoded && (claimed.get() && !failed.get() && extractor.await() && !failed.get()).also { complete ->
                if (!complete) failure.compareAndSet(null, TvEncodeFailure.Captions)
            }
        }
    } finally {
        stopped.set(true)
        withContext(NonCancellable) {
            extractor.cancelAndJoin()
            clock.delete()
            cues.delete()
        }
    }
}

/** Only consume complete lines; FFmpeg may still be writing the last one. */
private class CaptionTail(private val file: File) : AutoCloseable {
    private var reader: RandomAccessFile? = null

    fun read(finished: Boolean, line: (String) -> Unit) {
        if (!file.exists()) return
        if (file.length() > CaptionFileLimit) throw IOException("Progressive subtitle cache limit exceeded")
        val input = reader ?: RandomAccessFile(file, "r").also { reader = it }
        while (input.filePointer < input.length()) {
            val start = input.filePointer
            val value = input.readLine() ?: break
            val end = input.filePointer
            input.seek(end - 1)
            val last = input.read()
            if (last != '\n'.code && !finished) {
                input.seek(start)
                break
            }
            line(value.toByteArray(Charsets.ISO_8859_1).toString(Charsets.UTF_8))
        }
    }

    override fun close() { reader?.close() }
}

internal data class TvLiveCue(val startMs: Long, val endMs: Long, val text: String)

internal class TvSrtFeed {
    val cues = mutableListOf<TvLiveCue>()
    private val lines = mutableListOf<String>()
    private var times: Pair<Long, Long>? = null

    fun line(value: String) {
        if (value.isBlank()) { flush(); return }
        if (times == null && value.contains(" --> ")) {
            val start = tvSrtTime(value.substringBefore(" --> "))
            val end = tvSrtTime(value.substringAfter(" --> ").substringBefore(' '))
            times = if (start != null && end != null && end > start) start to end else null
        } else if (times != null && lines.size < 10) lines.add(value.take(640))
    }

    fun flush() {
        times?.let { (start, end) ->
            val text = lines.joinToString("\n").replace(Regex("</?[ibuf](?:ont)?(?:\\s+[^>]*)?>", RegexOption.IGNORE_CASE), "")
            if (text.isNotBlank()) cues.add(TvLiveCue(start, end, text))
        }
        times = null
        lines.clear()
    }
}

internal fun tvSrtTime(value: String): Long? {
    val parts = value.trim().split(':', ',').map { it.toLongOrNull() ?: return null }
    if (parts.size != 4 || parts[0] !in 0..100 || parts[1] !in 0..59 ||
        parts[2] !in 0..59 || parts[3] !in 0..999) return null
    return ((parts[0] * 60 + parts[1]) * 60 + parts[2]) * 1000 + parts[3]
}

internal class TvCaptionClock {
    private var numerator = 0L
    private var denominator = 1L
    var untilMs = Long.MIN_VALUE
        private set

    fun line(value: String) {
        if (value.startsWith("#tb 0: ")) {
            val base = value.substringAfter(": ").split('/')
            numerator = base.firstOrNull()?.toLongOrNull()?.coerceAtLeast(0) ?: 0
            denominator = base.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(1) ?: 1
        } else if (!value.startsWith("#") && numerator > 0) {
            // Decode timestamps are monotonic even when the source uses B-frames.
            val dts = value.split(',', limit = 3).getOrNull(1)?.trim()?.toLongOrNull() ?: return
            val ms = (dts.toDouble() * numerator * 1000 / denominator).toLong()
            untilMs = maxOf(untilMs, ms)
        }
    }
}

private class TvCaptionFrames(
    clock: File, cues: File, private val finished: AtomicReference<Boolean?>,
    private val failed: AtomicBoolean, private val stopped: AtomicBoolean
) : InputStream() {
    private val clockTail = CaptionTail(clock)
    private val cueTail = CaptionTail(cues)
    private val clockState = TvCaptionClock()
    private val feed = TvSrtFeed()
    private val bitmap = Bitmap.createBitmap(TvCaptionWidth, TvCaptionHeight, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val buffer = ByteBuffer.allocate(bitmap.byteCount)
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 15f
        setShadowLayer(2.5f, 0f, 1f, Color.BLACK)
    }
    private val one = ByteArray(1)
    private var frame = 0L
    private var offset = bitmap.byteCount
    private var previous: String? = null

    override fun read(): Int = if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255

    override fun read(bytes: ByteArray, start: Int, size: Int): Int {
        if (size == 0) return 0
        if (offset == bitmap.byteCount && !nextFrame()) return -1
        val count = minOf(size, bitmap.byteCount - offset)
        buffer.array().copyInto(bytes, start, offset, offset + count)
        offset += count
        return count
    }

    private fun nextFrame(): Boolean {
        val position = frame * 1000 / TvCaptionFps
        val deadline = System.nanoTime() + CaptionStallMs * 1_000_000L
        try {
            while (!stopped.get()) {
                val result = finished.get()
                if (result == false) throw IOException("Subtitle extraction failed")
                clockTail.read(result != null, clockState::line)
                cueTail.read(result != null, feed::line)
                if (result == true) {
                    feed.flush()
                    if (position > clockState.untilMs + 500) return false
                    break
                }
                if (clockState.untilMs >= position + CaptionLookaheadMs) break
                if (System.nanoTime() > deadline) throw IOException("Subtitle stream stalled")
                Thread.sleep(20)
            }
            if (stopped.get()) return false
        } catch (error: Exception) {
            if (!stopped.get()) failed.set(true)
            throw IOException("Cannot render progressive subtitles", error)
        }
        feed.cues.removeAll { it.endMs <= position }
        val text = feed.cues.asSequence().filter { it.startMs <= position }.take(3).joinToString("\n") { it.text }
        if (text != previous) {
            previous = text
            bitmap.eraseColor(Color.TRANSPARENT)
            if (text.isNotEmpty()) {
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, TvCaptionWidth - 28)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(5).setIncludePad(false).build()
                canvas.save()
                canvas.translate(14f, (TvCaptionHeight - layout.height - 12).coerceAtLeast(0).toFloat())
                layout.draw(canvas)
                canvas.restore()
            }
            buffer.clear()
            bitmap.copyPixelsToBuffer(buffer)
        }
        offset = 0
        frame++
        return true
    }

    override fun close() {
        try { clockTail.close() } finally {
            try { cueTail.close() } finally { bitmap.recycle() }
        }
    }
}
