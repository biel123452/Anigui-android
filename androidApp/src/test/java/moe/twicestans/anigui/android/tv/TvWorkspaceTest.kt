package moe.twicestans.anigui.android.tv

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TvWorkspaceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun selectionStaysOnTheSameRemovableVolumeAndCannotFallBack() {
        val internal = temp.newFolder("internal")
        val card = temp.newFolder("card")
        val volumes = mapOf("A2B3-C4D5" to card)
        assertEquals(internal, tvSelectWorkspace(internal, volumes, null))
        assertEquals(card, tvSelectWorkspace(internal, volumes, "a2b3-c4d5"))
        assertThrows(IOException::class.java) { tvSelectWorkspace(internal, emptyMap(), "a2b3-c4d5") }
    }

    @Test fun pendingSessionsAndUnrelatedFilesSurviveCleanupOnEitherVolume() {
        val root = temp.newFolder("card")
        val keep = UUID.randomUUID().toString()
        val active = UUID.randomUUID().toString()
        val old = UUID.randomUUID().toString()
        for (id in listOf(keep, active, old)) File(root, id).mkdir()
        File(root, "other-user-data").mkdir()
        tvCleanUnfinished(root, setOf(keep), active)
        assertTrue(File(root, keep).isDirectory)
        assertTrue(File(root, active).isDirectory)
        assertTrue(File(root, "other-user-data").isDirectory)
        assertFalse(File(root, old).exists())
    }

    @Test fun temporarySessionIsRetainedWhileActiveAndCleanedAfterClosing() {
        val root = temp.newFolder("temporary-session")
        val id = UUID.randomUUID().toString()
        val session = File(root, id).apply { mkdir() }
        val first = File(session, "part-000000.ts").apply { writeText("first") }
        tvCleanUnfinished(root, emptySet(), id)
        assertTrue(first.exists())
        tvCleanUnfinished(root, emptySet(), null)
        assertFalse(session.exists())
    }

    @Test fun thirtyGiBRetainedOutputIsAllowedWhenSpaceForMuxAndReserveExists() {
        val gib = 1024L * 1024 * 1024
        val output = 30L * gib
        assertTrue(tvHasMuxSpace(40L * gib, output, 256L * 1024 * 1024))
        assertFalse(tvHasMuxSpace(30L * gib, output, 256L * 1024 * 1024))
        val dir = temp.newFolder("sparse")
        val segment = File(dir, "part-000000.ts")
        RandomAccessFile(segment, "rw").use { it.setLength(output) }
        val manifest = File(dir, "live.m3u8").apply { writeText("manifest") }
        tvPruneConversion(dir, needsSegments = true)
        assertEquals(output, segment.length())
        assertTrue(manifest.exists())
    }
}
