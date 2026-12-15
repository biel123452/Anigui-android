package moe.twicestans.anigui.android.data

import org.junit.Assert.*
import org.junit.Test

class AcervoEpisodesTest {
    private fun file(name: String, dir: Boolean = false) = AniFile(name, dir, 0, "", null)
    @Test fun sortsNumbersAndOnlyQueuesVideoFiles() {
        val files = listOf(file("Ep 10.mkv"), file("Ep 2.mkv"), file("Ep 01.mkv"),
            file("Legenda 03.srt"), file("Audio 04.flac"), file("Ep 0.mkv", true))
        assertEquals(listOf("Ep 01.mkv", "Ep 2.mkv", "Ep 10.mkv"), acervoVideoFiles(files).map { it.name })
    }
    @Test fun handlesLargeNumericRunsAndEqualNumbersDeterministically() {
        assertTrue(compareEpisodeNames("x 99999999999999999.mkv", "x 100000000000000000.mkv") < 0)
        assertNotEquals(0, compareEpisodeNames("x 01.mkv", "x 1.mkv"))
    }
}
