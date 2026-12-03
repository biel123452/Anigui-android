package moe.twicestans.anigui.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uTest {
    @Test fun importsActualUrlsInOrderAndKeepsUtf8Titles() {
        val episodes = M3u.read("\uFEFF#EXTM3U\r\n#EXTINF:23,Abertura, versão HQ\r\nhttps://example.com/a.mp4?token=123\r\n" +
            "# comentário\r\nhttps://example.com/live.m3u8\r\n")
        assertEquals(listOf("Abertura, versão HQ", "live.m3u8"), episodes.map { it.title })
        assertEquals(listOf("https://example.com/a.mp4?token=123", "https://example.com/live.m3u8"), episodes.map { it.url })
    }

    @Test fun unsupportedEntryDoesNotLeakItsTitleToFollowingEntry() {
        val episodes = M3u.read("#EXTM3U\n#EXTINF:-1,Local\nfile:///sdcard/private.mp4\nhttps://example.com/normal.mp4")
        assertEquals("normal.mp4", episodes.single().title)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAnHlsManifestAsAQueue() {
        M3u.read("#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXTINF:5,\nhttps://example.com/segment.ts")
    }

    @Test fun exportRoundTripsAndOmitsAuthenticatedRemotePaths() {
        val public = Episode("Exemplo\n#EXTINF:10,ruído", url = "https://example.com/a.mp4")
        val remote = Episode("Privado", remotePath = "pasta/privado.mkv")
        val anime = catalog.first().episode(3)
        val (result, count) = M3u.write(Playlist("test", "mista", listOf(public, remote, anime)), bridgeUrl("https://example.com/api/"))
        assertEquals(2, count)
        assertFalse(result.contains("privado.mkv"))
        assertFalse(result.contains("\n#EXTINF:10,"))
        val parsed = M3u.read(result)
        assertEquals(listOf("https://example.com/a.mp4", "https://example.com/api/stream/${anime.animeId}/3.mp4"),
            parsed.map { it.url })
    }

    @Test fun checksTrustBoundaryBetweenAnitsuAndUserMedia() {
        assertNull(mediaUrl("http://192.168.1.8/video.mp4"))
        assertNull(mediaUrl("https://user:pass@example.com/video.mp4"))
        assertNull(bridgeUrl("https://example.com/api?token=3"))
        assertTrue(bridgeUrl("https://example.com/api")?.isHttps == true)
    }

    @Test(expected = IllegalArgumentException::class)
    fun boundsNumberOfTracksInUntrustedImport() {
        M3u.read((1..1001).joinToString("\n") { "https://example.com/$it.mp4" })
    }
}
