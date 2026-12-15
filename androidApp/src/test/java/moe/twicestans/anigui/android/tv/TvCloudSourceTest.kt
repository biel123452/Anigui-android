package moe.twicestans.anigui.android.tv

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class TvCloudSourceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun stagesAnOriginThatIgnoresRangeWithOnlyOneDownload() = runBlocking {
        var calls = 0
        val source = source { request ->
            assertEquals("bytes=0-0", request.header("Range"))
            response(request, 200, data).also { calls++ }
        }
        val ready = source.prepare(temp.root, 100, 0) { _, _ -> }
        ready.read(TvRequest(false, "/input", "bytes=1-2"), "video/mp4").use {
            assertEquals(206, it.status)
            assertEquals("bytes 1-2/4", it.range)
            assertArrayEquals(byteArrayOf(20, 30), it.body!!.readNBytes(2))
        }
        assertEquals(1, calls)
    }

    @Test fun classicConversionDownloadsOnceAndReusesLocalBytesForBothPasses() = runBlocking {
        val requests = mutableListOf<String?>()
        val remote = source { request ->
            val range = request.header("Range")
            requests += range
            if (range == "bytes=0-0") response(request, 206, data.copyOf(1)).newBuilder()
                .header("Content-Range", "bytes 0-0/4").build()
            else response(request, 200, data)
        }
        val meter = TvIoMeter(true, 0)
        remote.meter = meter
        assertSame(remote, remote.prepare(temp.root, 100, 0) { _, _ -> fail("Probe should not download") })
        val copy = remote.downloadForConversion(temp.root, 100, 0) { _, _ -> }
        repeat(2) {
            copy.read(TvRequest(false, "/input", "bytes=0-"), "video/mp4").use { pass ->
                assertArrayEquals(data, pass.body!!.readNBytes(pass.length!!.toInt()))
            }
        }
        assertEquals(listOf("bytes=0-0", null), requests)
        assertEquals(4L, meter.sample(1_000).received)
        assertEquals(4L, meter.sample(1_000).writeRate)
    }

    @Test fun preparedEpisodeTransfersTheOriginalToLocalPlaybackAndCleansUp() = runBlocking {
        var downloads = 0
        val remote = source { request ->
            assertNull(request.header("Range"))
            response(request, 200, data).also { downloads++ }
        }
        val episode = TvPreparedEpisode.create(temp.root)
        try {
            val progress = mutableListOf<Pair<Long, Long?>>()
            episode.download(remote, 0) { bytes, total -> progress.add(bytes to total) }
            assertEquals(listOf(0L to 4L, 4L to 4L), progress)
            repeat(2) {
                episode.read(TvRequest(false, "/input", "bytes=1-2"), "video/mp4").use {
                    assertEquals(206, it.status)
                    assertArrayEquals(byteArrayOf(20, 30), it.body!!.readNBytes(2))
                }
            }
            assertEquals(1, downloads)
        } finally {
            episode.close()
        }
        assertFalse(episode.directory.exists())
    }

    @Test fun selectedVolumeCanHoldTheTemporaryCopyWhenInternalBudgetIsTooSmall() = runBlocking {
        val external = temp.newFile("sd-copy")
        val remote = source { request -> response(request, 200, data) }
        val staged = remote.prepare(temp.root, 2, 0, {
            object : TvCopyTarget {
                override fun open() = external.outputStream()
                override fun source(size: Long) = object : TvSource {
                    override fun read(request: TvRequest, mediaType: String) = tvFile(request, external, mediaType)
                }
                override fun delete() { external.delete() }
            }
        }) { _, _ -> }
        staged.read(TvRequest(false, "/", "bytes=1-2"), "video/mp4").use {
            assertArrayEquals(byteArrayOf(20, 30), it.body!!.readNBytes(2))
        }
        assertFalse(java.io.File(temp.root, "cloud-input").exists())
        remote.releaseTemporaryCopy()
        assertFalse(external.exists())
    }

    @Test fun largeOriginIsNotRejectedByTheFormerEightGiBCeiling() {
        val thirtyGiB = 30L * 1024 * 1024 * 1024
        org.junit.Assume.assumeTrue("Requires 31 GiB free to test a 30 GiB source", temp.root.usableSpace > thirtyGiB + 1024L * 1024 * 1024)
        val remote = source { request ->
            response(request, 200).newBuilder().body(object : okhttp3.ResponseBody() {
                override fun contentType() = "video/mp4".toMediaType()
                override fun contentLength() = thirtyGiB
                override fun source(): okio.BufferedSource = okio.Buffer().write(byteArrayOf(1, 2, 3))
            }).build()
        }
        var started = false
        val error = assertThrows(IOException::class.java) { runBlocking {
            remote.prepare(temp.root, Long.MAX_VALUE, 256L * 1024 * 1024) { _, _ -> started = true }
        } }
        assertTrue("The copy must start instead of hitting the previous cap", started)
        assertTrue(error.message.orEmpty().contains("incompleta"))
        assertFalse(java.io.File(temp.root, "cloud-input").exists())
    }

    @Test fun refusesToCacheAFileOverTheLimit() {
        val source = source { request -> response(request, 200, data) }
        assertThrows(IOException::class.java) { runBlocking {
            source.prepare(temp.root, 3, 0) { _, _ -> fail("Oversized response should not be copied") }
        } }
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun followsHttpsRedirectWithoutForwardingCookieAndRejectsWrongBytes() = runBlocking {
        val source = source { request ->
            if (request.url.host == "catalog.example") {
                assertEquals("catalog=test", request.header("Cookie"))
                response(request, 302).newBuilder().header("Location", "https://cdn.example/video.mp4").build()
            } else {
                assertEquals("cdn.example", request.url.host)
                assertNull(request.header("Cookie"))
                response(request, 206, data.copyOf(1)).newBuilder()
                    .header("Content-Range", "bytes 0-0/4").build()
            }
        }
        assertSame(source, source.prepare(temp.root, 100, 0) { _, _ -> fail("Range source must not be cached") })
        source.read(TvRequest(true, "/input", "bytes=1-2"), "video/mp4").use {
            assertEquals("bytes 1-2/4", it.range)
            assertNull(it.body)
        }
        source.read(TvRequest(false, "/input", "bytes=1-1"), "video/mp4").use {
            assertEquals(502, it.status)
            assertNull(it.body)
        }
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    private val data = byteArrayOf(10, 20, 30, 40)

    private fun source(handler: (Request) -> Response) = RemoteTvSource(
        "https://catalog.example/asset".toHttpUrl(), "catalog=test",
        OkHttpClient.Builder().followRedirects(false).addInterceptor { handler(it.request()) }.build()
    )

    private fun response(request: Request, status: Int, bytes: ByteArray = ByteArray(0)) =
        Response.Builder().request(request).code(status).protocol(Protocol.HTTP_1_1).message("Fixture")
            .body(bytes.toResponseBody("video/mp4".toMediaType())).build()
}
