package moe.twicestans.anigui.android.tv

import org.junit.Assert.*
import org.junit.Test

class TvBlackScreenStateTest {
    @Test fun canUseBlackScreenDuringPreparationAndBothKindsOfActiveTransmission() {
        for (phase in listOf(TvPhase.Preparing, TvPhase.Encoding, TvPhase.Finalizing, TvPhase.Original, TvPhase.Ready))
            assertTrue("$phase", tvBlackScreenAvailable(phase))
        for (phase in listOf(TvPhase.Idle, TvPhase.Configure, TvPhase.Incomplete, TvPhase.Error))
            assertFalse("$phase", tvBlackScreenAvailable(phase))
    }

    @Test fun completionShowsControlsButBlackScreenCanBeReopenedForTheLiveSession() {
        assertTrue(tvBlackScreenShouldClose(TvPhase.Encoding, TvPhase.Ready))
        assertTrue(tvBlackScreenShouldClose(TvPhase.Finalizing, TvPhase.Ready))
        assertFalse(tvBlackScreenShouldClose(TvPhase.Ready, TvPhase.Ready))
        assertFalse(tvBlackScreenShouldClose(TvPhase.Original, TvPhase.Original))
        assertTrue(tvBlackScreenShouldClose(TvPhase.Original, TvPhase.Idle))
        assertTrue(tvBlackScreenShouldClose(TvPhase.Encoding, TvPhase.Incomplete))
    }
}
