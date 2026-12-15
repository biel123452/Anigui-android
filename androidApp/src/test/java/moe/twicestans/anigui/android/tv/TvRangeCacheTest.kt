package moe.twicestans.anigui.android.tv

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class TvRangeCacheTest {
    @get:Rule val temp = TemporaryFolder()
    private val data = ByteArray(19) { it.toByte() }

    @Test fun overlappingReadersAndALaterVideoPassShareTheSameOriginBytes() {
        val meter = TvIoMeter(true, 0)
        val fetched = mutableListOf<String>()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        val file = File(temp.root, "cache")
        try {
            TvRangeCache(file, data.size.toLong(), 32, meter, { true }, { request, type ->
                fetched += requireNotNull(request.range)
                if (fetched.size == 1) {
                    entered.countDown()
                    check(release.await(3, TimeUnit.SECONDS))
                }
                fixture(request, type, meter)
            }, blockBytes = 8).use { cache ->
                val captions = executor.submit<ByteArray> { read(cache, "bytes=0-11") }
                check(entered.await(3, TimeUnit.SECONDS))
                val video = executor.submit<ByteArray> { read(cache, "bytes=4-") }
                release.countDown()
                assertArrayEquals(data.copyOfRange(0, 12), captions.get(3, TimeUnit.SECONDS))
                assertArrayEquals(data.copyOfRange(4, 19), video.get(3, TimeUnit.SECONDS))
                assertArrayEquals(data, read(cache, null))
                assertEquals(listOf("bytes=0-7", "bytes=8-15", "bytes=16-18"), fetched)
                val io = meter.sample(1_000)
                assertEquals(19L, io.received)
                assertEquals(19L, io.writeRate)
                check(io.reused >= 19)
            }
            assertFalse(file.exists())
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun remainingBlocksStayUsableWhenTheBudgetIsSmallerThanTheSource() {
        val meter = TvIoMeter(true, 0)
        val file = File(temp.root, "cache")
        TvRangeCache(file, data.size.toLong(), 8, meter, { true },
            { request, type -> fixture(request, type, meter) }, blockBytes = 8).use { cache ->
            assertArrayEquals(data, read(cache, null))
            assertArrayEquals(data, read(cache, null))
            assertEquals(8L, file.length())
            assertEquals(38L, meter.sample(1_000).received)
        }
    }

    @Test fun truncatedBlocksAreRetriedWithoutBeingCached() {
        val meter = TvIoMeter(true, 0)
        var first = true
        TvRangeCache(File(temp.root, "cache"), data.size.toLong(), 16, meter, { true }, { request, type ->
            fixture(request, type, meter).let {
                if (!first) it else {
                    first = false
                    it.copy(body = ByteArrayInputStream(byteArrayOf(99)))
                }
            }
        }, blockBytes = 8).use { cache ->
            assertThrows(IOException::class.java) { read(cache, "bytes=2-3") }
            assertArrayEquals(byteArrayOf(2, 3), read(cache, "bytes=2-3"))
        }
    }

    @Test fun publishedSegmentsContributeToWriteRateOnlyOnceAcrossPruning() {
        val meter = TvIoMeter(false, 0)
        val first = File(temp.root, "part-000000.ts").apply { writeBytes(ByteArray(20)) }
        assertEquals(20L, meter.sample(1_000, temp.root).writeRate)
        first.delete()
        File(temp.root, "part-000001.ts").writeBytes(ByteArray(50))
        assertEquals(25L, meter.sample(3_000, temp.root).writeRate)
        assertEquals(0L, meter.sample(4_000, temp.root).writeRate)
        assertEquals(null, meter.sample(4_001, temp.root).receiveRate)
    }

    private fun read(cache: TvSource, range: String?) =
        cache.read(TvRequest(false, "/", range), "video/mp4").use { response ->
            // TvHttp applies the declared content length when relaying the stream.
            response.body!!.readNBytes(response.length!!.toInt())
        }

    private fun fixture(request: TvRequest, type: String, meter: TvIoMeter) =
        tvSeekable(request, data.size.toLong(), type) { offset ->
            meter.fromNetwork(ByteArrayInputStream(data, offset.toInt(), data.size - offset.toInt()))
        }
}
