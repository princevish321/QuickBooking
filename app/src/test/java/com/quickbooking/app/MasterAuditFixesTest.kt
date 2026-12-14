package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.TrainSelection
import com.quickbooking.app.ui.webview.QBNetDiag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Master audit (2026-12-11) regression guards:
 *  - QBNetDiag: HTTP status -> A-H category; 403 is never "session expired".
 *  - QBNetDiag redaction: no query/fragment/userinfo/host detail in output.
 *  - ProfileStore: failed decode must refuse writes instead of clobbering
 *    every saved form with an empty list.
 *  - TrainSelection: PT picked quota + nearby segment survive a pick.
 */
class MasterAuditFixesTest {

    private class IdentityCipher : TextCipher {
        override fun encrypt(plainText: String): String = plainText
        override fun decrypt(cipherText: String): String {
            if (cipherText == "CORRUPT") throw IllegalStateException("bad decrypt")
            return cipherText
        }
    }

    // ---- QBNetDiag classification ----

    @Test
    fun httpStatusClassificationIsDistinct() {
        assertEquals(QBNetDiag.Category.E, QBNetDiag.classifyHttp(401))
        assertEquals(QBNetDiag.Category.F, QBNetDiag.classifyHttp(403))
        assertEquals(QBNetDiag.Category.F, QBNetDiag.classifyHttp(429))
        assertEquals(QBNetDiag.Category.G, QBNetDiag.classifyHttp(404))
        assertEquals(QBNetDiag.Category.D, QBNetDiag.classifyHttp(503))
        assertEquals(QBNetDiag.Category.D, QBNetDiag.classifyHttp(408))
        assertEquals(QBNetDiag.Category.H, QBNetDiag.classifyHttp(500))
        assertEquals(QBNetDiag.Category.H, QBNetDiag.classifyHttp(200))
    }

    @Test
    fun webErrorClassificationIsDistinct() {
        // WebResourceError codes: -8 timeout, -2 host lookup, -11 SSL, -9 redirect loop, -15 too many requests
        assertEquals(QBNetDiag.Category.D, QBNetDiag.classifyError(-8))
        assertEquals(QBNetDiag.Category.D, QBNetDiag.classifyError(-2))
        assertEquals(QBNetDiag.Category.D, QBNetDiag.classifyError(-11))
        assertEquals(QBNetDiag.Category.G, QBNetDiag.classifyError(-9))
        assertEquals(QBNetDiag.Category.F, QBNetDiag.classifyError(-15))
        assertEquals(QBNetDiag.Category.H, QBNetDiag.classifyError(null))
    }

    @Test
    fun diagnosticDestinationNeverLeaksQueryOrSecrets() {
        val url = "https://user:pass@www.irctc.co.in/nget/train-search?session=SECRETTOKEN&x=1#frag"
        val dest = QBNetDiag.destinationForLog(url)
        assertEquals("irctc:train-search", dest)
        assertFalse(dest.contains("SECRETTOKEN"))
        assertFalse(dest.contains("user"))
        assertFalse(dest.contains("pass"))
        assertFalse(dest.contains("?"))
        assertFalse(dest.contains("#"))
        assertEquals("edgesuite:other", QBNetDiag.destinationForLog("https://www.foo.edgesuite.net/blocked?z=9"))
        assertEquals("blank:blank", QBNetDiag.destinationForLog(null))
        val line = QBNetDiag.format(
            event = "received_http_error", slotMode = true,
            category = QBNetDiag.classifyHttp(403), httpStatus = 403, url = url
        )
        assertFalse(line.contains("SECRETTOKEN"))
        assertTrue(line.contains("cat=F"))
        assertTrue(line.contains("http=403"))
    }

    // ---- Viewport: plan-derived grid scale (single authority) ----

    @Test
    fun gridViewportInitialScaleDerivesFromPlanAndClamps() {
        val derived = com.quickbooking.app.ui.webview.IrctcBrowserStealthConfig
            .viewportJs(grid = true, gridInitialScale = 0.36f)
        assertTrue(derived.contains("initial-scale=0.36"))
        val clamped = com.quickbooking.app.ui.webview.IrctcBrowserStealthConfig
            .viewportJs(grid = true, gridInitialScale = 2.0f)
        assertTrue(clamped.contains("initial-scale=1.00"))
        val legacy = com.quickbooking.app.ui.webview.IrctcBrowserStealthConfig
            .viewportJs(grid = true)
        assertTrue(legacy.contains("initial-scale=0.48"))
    }

    // ---- Adaptive layout modes (2x2 default / auto / 4x4 logical) ----

    @Test
    fun layoutModesRowShapes() {
        val layout = com.quickbooking.app.ui.slots.AdaptiveGridLayout
        assertEquals("grid", layout.DEFAULT_GRID_MODE)
        assertEquals(listOf(2, 2), layout.rowsForMode("grid", 4))
        assertEquals(listOf(4, 4, 4, 4), layout.rowsForMode(layout.MODE_GRID4, 4))
        assertEquals(listOf(1, 1), layout.rowsForMode("auto", 2))
        assertEquals(listOf(2, 1), layout.rowsForMode("auto", 3))
        assertEquals(listOf(2, 2), layout.rowsForMode("auto", 4))
    }

    // ---- ProfileStore load-failure clobber guard ----

    @Test
    fun corruptPrimaryAndBackupRefusesWritesInsteadOfClobbering() = runBlocking {
        val blob = InMemoryBlobStore(
            mapOf(
                "profiles_v1" to "CORRUPT",
                "profiles_v1_backup" to "CORRUPT"
            )
        )
        val store = ProfileStore(blob, IdentityCipher(), Dispatchers.IO)
        store.awaitLoad()
        assertTrue("load failure must be flagged", store.loadFailed.value)
        val result = store.upsert(BookingProfile(id = "p1", name = "Should Not Save"))
        assertNull("upsert must be refused while loadFailed", result)
        assertFalse(store.delete("p1"))
        assertTrue(store.all().isEmpty())
        // Stored bytes untouched (no empty-list overwrite of primary).
        assertEquals("CORRUPT", blob.read("profiles_v1"))
    }

    @Test
    fun freshInstallAllowsWrites() = runBlocking {
        val store = ProfileStore(InMemoryBlobStore(), IdentityCipher(), Dispatchers.IO)
        store.awaitLoad()
        assertFalse(store.loadFailed.value)
        val saved = store.upsert(BookingProfile(id = "fresh", name = "Fresh"))
        assertNotNull(saved)
        assertEquals("Fresh", store.get("fresh")?.name)
    }

    // ---- TrainSelection: PT quota + nearby segment ----

    @Test
    fun ptQuotaAndNearbySegmentSurvivePick() {
        val journey = Journey(
            fromCode = "LNL", fromName = "LONAVALA",
            toCode = "TNA", toName = "THANE",
            date = "16-12-2026", travelClass = "SL", quota = "GENERAL (GN)"
        )
        val sel = SelectedTrain(
            number = "12126", name = "PUNE INTERCITY", travelClass = "SL",
            fare = "₹180", status = "WL 5",
            fromCode = "PNVL", fromName = "PANVEL",
            toCode = "TNA", toName = "THANE"
        )
        val updated = TrainSelection.apply(journey, sel, pickedDate = "16-12-2026", pickedQuota = "PT")
        assertEquals("Premium Tatkal quota must win over form quota", "PREMIUM TATKAL (PT)", updated.quota)
        assertEquals("PNVL", updated.fromCode)
        assertEquals("PANVEL", updated.fromName)
        assertEquals("12126", updated.trainNumber)
        assertEquals("₹180", updated.selectedTrain?.fare)
        // Null pickedQuota keeps form quota (byte-identical legacy behaviour).
        val legacy = TrainSelection.apply(journey, sel, pickedDate = "16-12-2026", pickedQuota = null)
        assertEquals("GENERAL (GN)", legacy.quota)
    }
}
