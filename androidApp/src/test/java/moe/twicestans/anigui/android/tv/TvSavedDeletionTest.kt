package moe.twicestans.anigui.android.tv

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class TvSavedDeletionTest {
    private val saved = TvArchiveEntry("entry", "video", 0, 1000, TvTransport.Web, false,
        status = TvArchiveStatus.Saved, savedUri = "content://example/document/1")

    @Test fun marksDeletedOnlyAfterTheProviderConfirmsDeletion() {
        val result = tvDeleteSaved(saved) { uri -> assertEquals(saved.savedUri, uri); true }
        assertEquals(TvArchiveStatus.Discarded, result?.status)
        assertNull(result?.savedUri)
        assertNull(tvDeleteSaved(saved) { false })
        assertNull(tvDeleteSaved(saved) { throw IOException("offline") })
        assertEquals(TvArchiveStatus.Saved, saved.status)
        assertNotNull(saved.savedUri)
    }

    @Test fun refusesPendingEntriesAndNonContentUrisWithoutDeleting() {
        var calls = 0
        fun delete(@Suppress("UNUSED_PARAMETER") uri: String): Boolean { calls++; return true }
        assertNull(tvDeleteSaved(saved.copy(status = TvArchiveStatus.Pending), ::delete))
        assertNull(tvDeleteSaved(saved.copy(savedUri = "file:///private/video.mp4"), ::delete))
        assertNull(tvDeleteSaved(saved.copy(savedUri = null), ::delete))
        assertEquals(0, calls)
    }
}
