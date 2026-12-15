package moe.twicestans.anigui.android.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class AniThemeTest {
    @Test fun selectedModeAndSystemThemeControlBackground() {
        val light = aniColorScheme("light", "coral", false)
        val dark = aniColorScheme("dark", "coral", false)
        val amoled = aniColorScheme("amoled", "coral", false)
        assertNotEquals(light.background, dark.background)
        assertEquals(Color.Black, amoled.background)
        assertEquals(light.background, aniColorScheme("system", "coral", false).background)
        assertEquals(dark.background, aniColorScheme("system", "coral", true).background)
    }

    @Test fun sceneModeFollowsChosenOrSystemTheme() {
        assertFalse(aniIsDark("light", true))
        assertTrue(aniIsDark("dark", false))
        assertTrue(aniIsDark("amoled", false))
        assertFalse(aniIsDark("system", false))
        assertTrue(aniIsDark("system", true))
    }

    @Test fun accentChangesPrimaryAndInvalidValueFallsBack() {
        for (mode in listOf("light", "dark", "amoled")) {
            assertNotEquals(aniColorScheme(mode, "coral", false).primary,
                aniColorScheme(mode, "indigo", false).primary)
            assertEquals(aniColorScheme(mode, "coral", false).primary,
                aniColorScheme(mode, "unknown", false).primary)
        }
    }
}
