package moe.twicestans.anigui.android.data

import org.junit.Assert.*
import org.junit.Test

class DownloadOrganizationTest {
    @Test fun existingDownloadsAreGroupedOnlyWhenTheAcervoPathIdentifiesAnAnime() {
        val base = "https://nuvem.twicestans.moe/api/download?path="
        assertEquals("Serial Experiments Lain", downloadWorkFromUrl(base + "Animes%2FS%2FSerial%20Experiments%20Lain%2F1080p%2F01.mkv"))
        assertNull(downloadWorkFromUrl(base + "Series%2Funknown%2F01.mkv"))
        assertNull(downloadWorkFromUrl("https://example.org/api/download?path=Animes%2FS%2FSerial%20Experiments%20Lain%2F01.mkv"))
        assertNull(downloadWorkFromUrl("https://nuvem.twicestans.moe/api/files?path=Animes%2FS%2FSerial%20Experiments%20Lain"))
    }

    @Test fun foldersAreStableBoundedAndCannotEscapeTheDownloadsDirectory() {
        val path = "Animes/S/Serial Experiments Lain"
        assertEquals(downloadWorkFolder(path), downloadWorkFolder(path))
        assertNotEquals(downloadWorkFolder(path), downloadWorkFolder("Filmes/S/Serial Experiments Lain"))
        assertEquals("Outros", downloadWorkFolder(null))
        assertFalse(downloadWorkFolder("../..").contains('/'))
        assertTrue(downloadWorkFolder("Animes/" + "映".repeat(300)).toByteArray().size < 255)
        val name = downloadUniqueFileName("../" + "映".repeat(300) + ".mkv", "id-123")
        assertFalse(name.contains('/'))
        assertTrue(name.endsWith(" - id-123.mkv"))
        assertTrue(name.toByteArray().size < 255)
        assertNotEquals(downloadUniqueFileName("01.mkv", "id-1"), downloadUniqueFileName("01.mkv", "id-2"))
    }
}
