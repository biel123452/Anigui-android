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
        val ready = source.prepare(temp.root, 100, 0) {}
        ready.read(TvRequest(false, "/input", "bytes=1-2"), "video/mp4").use {
            assertEquals(206, it.status)
            assertEquals("bytes 1-2/4", it.range)
            assertArrayEquals(byteArrayOf(20, 30), it.body!!.readNBytes(2))
        }
        assertEquals(1, calls)
    }

    @Test fun refusesToCacheAFileOverTheLimit() {
        val source = source { request -> response(request, 200, data) }
        assertThrows(IOException::class.java) { runBlocking {
            source.prepare(temp.root, 3, 0) { fail("Oversized response should not be copied") }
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
        assertSame(source, source.prepare(temp.root, 100, 0) { fail("Range source must not be cached") })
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
