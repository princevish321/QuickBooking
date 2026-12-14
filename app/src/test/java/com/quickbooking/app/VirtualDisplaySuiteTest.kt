package com.quickbooking.app

import com.quickbooking.app.ui.slots.SlotPreviewCapture
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * VirtualDisplay live-engine tests: [SlotPreviewCapture.purgePreview]
 * temp-file behaviour on the pure-JVM side (no Bitmap/WebView construction —
 * GridSuiteTest already pins frameHash/samplePixels blank-frame predicates
 * and BookingViewModel.markSessionStarted, so those are intentionally NOT
 * duplicated here).
 *
 * Freshness (preview stale when file mtime < snapshot.updatedAt - 15s) is
 * not tested here: as of writing, MultiSlotGridActivity exposes no pure
 * JVM-testable predicate for it (the logic is inline/private), so there is
 * no stable pure contract to pin without inventing an API.
 */
class VirtualDisplaySuiteTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun purgePreviewDeletesPreviewAndTmpAndReturnsTrue() {
        val dir = tempFolder.newFolder("preview")
        val outFile = File(dir, "slot_preview_2.jpg")
        val tmpFile = File(dir, "slot_preview_2.jpg.tmp")
        outFile.writeText("preview-bytes")
        tmpFile.writeText("partial-write")

        assertTrue(outFile.exists())
        assertTrue(tmpFile.exists())

        val result = SlotPreviewCapture.purgePreview(outFile)

        assertTrue(result)
        assertFalse("preview file should be gone after purge", outFile.exists())
        assertFalse("sibling .tmp file should be gone after purge", tmpFile.exists())
    }

    @Test
    fun purgePreviewIdempotentOnAbsentFiles() {
        val dir = tempFolder.newFolder("preview-absent")
        val outFile = File(dir, "slot_preview_2.jpg")
        val tmpFile = File(dir, "slot_preview_2.jpg.tmp")

        // First purge on files that were never created must not throw and
        // must not create anything. The Boolean return for the absent case
        // is intentionally not pinned: a delete()-based implementation
        // returns false for a path that does not exist, while an
        // isFile-guarded one returns true — both satisfy idempotency, which
        // is the contract that matters (files gone, no exception).
        SlotPreviewCapture.purgePreview(outFile)
        assertFalse(outFile.exists())
        assertFalse(tmpFile.exists())

        // Second purge (after a real purge) is likewise a safe no-op.
        outFile.writeText("preview-bytes")
        tmpFile.writeText("partial-write")
        SlotPreviewCapture.purgePreview(outFile)
        SlotPreviewCapture.purgePreview(outFile)
        assertFalse(outFile.exists())
        assertFalse(tmpFile.exists())
    }

    @Test
    fun purgePreviewDeletesOnlyTmpWhenPreviewAbsent() {
        val dir = tempFolder.newFolder("preview-tmp-only")
        val outFile = File(dir, "slot_preview_4.jpg")
        val tmpFile = File(dir, "slot_preview_4.jpg.tmp")
        tmpFile.writeText("orphaned-partial-write")

        // A crashed encode can leave only the .tmp behind; purge must still
        // clean it up. Return value not pinned (see absent-case note above).
        SlotPreviewCapture.purgePreview(outFile)

        assertFalse(outFile.exists())
        assertFalse("orphaned .tmp should be gone after purge", tmpFile.exists())
    }

    @Test
    fun purgePreviewDeletesPreviewWhenTmpAbsent() {
        val dir = tempFolder.newFolder("preview-no-tmp")
        val outFile = File(dir, "slot_preview_1.jpg")
        outFile.writeText("preview-bytes")

        SlotPreviewCapture.purgePreview(outFile)

        assertFalse("preview file should be gone after purge", outFile.exists())
        assertFalse(File(dir, "slot_preview_1.jpg.tmp").exists())
    }
}
