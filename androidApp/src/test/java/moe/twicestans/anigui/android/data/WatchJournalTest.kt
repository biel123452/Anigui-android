package moe.twicestans.anigui.android.data

import org.junit.Assert.*
import org.junit.Test

class WatchJournalTest {
    @Test fun episodeGapsStayOpenAndRemovingACheckReopensTheShow() {
        val planned = WatchTitle("demo", "Série", 3)
        val scattered = planned.withWatched(setOf(1, 3, 4), 1)
        assertEquals(setOf(1, 3), scattered.watched)
        assertEquals(2, scattered.next)
        assertEquals(WatchStatus.Watching, scattered.status)
        val completed = scattered.withWatched(scattered.watched + 2, 2)
        assertEquals(WatchStatus.Completed, completed.status)
        assertNull(completed.next)
        assertEquals(WatchStatus.Watching, completed.withWatched(setOf(2, 3), 3).status)
    }

    @Test fun manualCompletionChecksKnownEpisodesWithoutInventingUnknownOnes() {
        val show = WatchTitle("demo", "Série", 3, status = WatchStatus.Paused)
        assertEquals(setOf(1, 2, 3), show.withStatus(WatchStatus.Completed, 1).watched)
        val stillAiring = WatchTitle("demo2", "Série 2", watched = setOf(1, 3))
            .withStatus(WatchStatus.Completed, 2)
        assertEquals(WatchStatus.Completed, stillAiring.status)
        assertEquals(setOf(1, 3), stillAiring.watched)
        assertTrue(show.withWatched(setOf(1), 3).status == WatchStatus.Paused)
    }

    @Test fun existingListStatusAndCountsMigrateToExactEpisodes() {
        val legacy = catalog.first { it.id == "lain" }
        val migrated = migrateWatchTitle(legacy, WatchStatus.Paused, 3)
        assertEquals("lain", migrated.id)
        assertEquals(setOf(1, 2, 3), migrated.watched)
        assertEquals(4, migrated.next)
        assertEquals(WatchStatus.Paused, migrated.status)
        assertEquals(13, migrateWatchTitle(legacy, WatchStatus.Completed, 999).watched.size)
    }

    @Test fun resumePointBelongsToExactFileAndIsClearedWhenItsEpisodeIsChecked() {
        val ep = Episode("episódio", "show", 3, remotePath = "Animes/Edição A/03.mkv")
        val entry = WatchTitle("show", "Série", 12, bookmark = WatchBookmark(ep, 724_000))
        assertEquals(724_000L, entry.positionFor(ep))
        assertEquals(0L, entry.positionFor(ep.copy(remotePath = "Animes/Edição B/03.mkv")))
        assertEquals(0L, entry.positionFor(ep.copy(remotePath = null)))
        assertNotNull(entry.withWatched(setOf(2), 1).bookmark)
        assertNull(entry.withWatched(setOf(3), 2).bookmark)
    }

    @Test fun fileNamesDoNotMistakeResolutionsYearsBatchesOrSeasonsForEpisodes() {
        assertEquals(1, trackedEpisodeNumber("[Elite] Serial Experiments Lain - 01 [BD 1080p AAC-FLAC] [419E776F].mkv", 13))
        assertEquals(7, trackedEpisodeNumber("S01E07 - Lain.mkv", 13))
        assertEquals(4, trackedEpisodeNumber("Episódio 04.mkv", null))
        assertNull(trackedEpisodeNumber("Lain - 01-02 [1080p].mkv", 13))
        assertNull(trackedEpisodeNumber("Lain S02E03.mkv", 13))
        assertNull(trackedEpisodeNumber("Lain 1080p.mkv", null))
        assertNull(trackedEpisodeNumber("2001 - A Viagem de Chihiro.mkv", null))
        assertNull(trackedEpisodeNumber("Lain - 14.mkv", 13))
    }
}
