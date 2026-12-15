package moe.twicestans.anigui.android.data

import android.app.DownloadManager
import org.junit.Assert.*
import org.junit.Test

class AndroidDownloadStatusTest {
    @Test fun activeDownloadsIncludeQueuedAndPausedButNotFinishedOrFailed() {
        assertTrue(AndroidDownloads.isActive(DownloadManager.STATUS_RUNNING))
        assertTrue(AndroidDownloads.isActive(DownloadManager.STATUS_PENDING))
        assertTrue(AndroidDownloads.isActive(DownloadManager.STATUS_PAUSED))
        assertFalse(AndroidDownloads.isActive(DownloadManager.STATUS_SUCCESSFUL))
        assertFalse(AndroidDownloads.isActive(DownloadManager.STATUS_FAILED))
    }
}
