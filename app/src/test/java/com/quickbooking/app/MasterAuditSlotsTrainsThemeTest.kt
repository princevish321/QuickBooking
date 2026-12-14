package com.quickbooking.app

import com.quickbooking.app.data.local.SlotStatusBus
import com.quickbooking.app.data.local.SlotStatusSnapshot
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.SlotStatus
import com.quickbooking.app.data.model.TrainSelection
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.ui.theme.lightStatusBarAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Master-audit guards for three concurrent contracts:
 *  1. [SlotStatusBus.reconciledStatus]: a missing slot snapshot reconciles to
 *     IDLE, a fresh snapshot keeps its status, and a snapshot older than
 *     `staleAfterMs` (strictly older — exactly at the boundary is still
 *     fresh) reconciles back to IDLE.
 *  2. [lightStatusBarAppearance]: the status-bar appearance flag is the
 *     inverse of the dark theme (light bar on the light theme only).
 *  3. Live Trains Premium Tatkal (PT): the public quota mapping /
 *     [TrainSelection] behaviour, plus source anchors pinning the PT
 *     eligibility gate on the class tile and the Watch-before-Select bottom
 *     action order with the 34dp-tall Select pill. The labels asserted here
 *     are unique to `ClassTile` in AvailabilityScreen.kt today.
 */
class MasterAuditSlotsTrainsThemeTest {

    /** Fixed clock so staleness arithmetic is deterministic. */
    private val nowMs = 1_700_000_000_000L

    private fun snapshot(status: SlotStatus, updatedAt: Long): SlotStatusSnapshot =
        SlotStatusSnapshot(slot = 1, status = status, updatedAt = updatedAt)

    // ---- 1. SlotStatusBus.reconciledStatus ----

    @Test
    fun reconciledNullSnapshotIsIdle() {
        assertEquals(SlotStatus.IDLE, SlotStatusBus.reconciledStatus(null, nowMs))
    }

    @Test
    fun reconciledFreshRunningSnapshotStaysRunning() {
        val fresh = snapshot(SlotStatus.RUNNING, updatedAt = nowMs)
        assertEquals(SlotStatus.RUNNING, SlotStatusBus.reconciledStatus(fresh, nowMs))
    }

    @Test
    fun reconciledStaleRunningSnapshotIsIdle() {
        // Default staleAfterMs is 15_000; one millisecond past it is stale.
        val stale = snapshot(SlotStatus.RUNNING, updatedAt = nowMs - 15_001L)
        assertEquals(SlotStatus.IDLE, SlotStatusBus.reconciledStatus(stale, nowMs))
    }

    @Test
    fun reconciledSnapshotExactlyAtStaleBoundaryStaysRunning() {
        // Age == staleAfterMs is NOT stale: only age > staleAfterMs expires.
        val boundary = snapshot(SlotStatus.RUNNING, updatedAt = nowMs - 15_000L)
        assertEquals(SlotStatus.RUNNING, SlotStatusBus.reconciledStatus(boundary, nowMs))
    }

    @Test
    fun reconciledCustomStaleAfterMsIsRespected() {
        val snap = snapshot(SlotStatus.RUNNING, updatedAt = nowMs - 10_000L)
        // 10s old: stale under a 5s window, fresh under a 20s window.
        assertEquals(SlotStatus.IDLE, SlotStatusBus.reconciledStatus(snap, nowMs, 5_000L))
        assertEquals(SlotStatus.RUNNING, SlotStatusBus.reconciledStatus(snap, nowMs, 20_000L))
    }

    // ---- 2. lightStatusBarAppearance ----

    @Test
    fun lightStatusBarAppearanceIsFalseInDarkTheme() {
        assertFalse(lightStatusBarAppearance(true))
    }

    @Test
    fun lightStatusBarAppearanceIsTrueInLightTheme() {
        assertTrue(lightStatusBarAppearance(false))
    }

    // ---- 3. Live Trains PT: public behaviour ----

    @Test
    fun premiumTatkalQuotaResolvesToPtCode() {
        assertEquals("PT", quotaCode("PREMIUM TATKAL (PT)"))
    }

    @Test
    fun trainSelectionApplyPickedPtSetsPremiumTatkalQuota() {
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
        assertEquals("PREMIUM TATKAL (PT)", updated.quota)
    }

    // ---- 3b. Live Trains PT: AvailabilityScreen source anchors ----

    private fun loadAvailScreen(): String {
        val rel = "src/main/java/com/quickbooking/app/ui/availability/AvailabilityScreen.kt"
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$rel")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate AvailabilityScreen.kt for test")
    }

    @Test
    fun premiumTatkalEligibilityGatesClassTile() {
        val source = loadAvailScreen()
        assertTrue("Premium Tatkal must be present in AvailabilityScreen", source.contains("Premium Tatkal"))
        val classTileIdx = source.indexOf("fun ClassTile(")
        assertTrue("ClassTile not found", classTileIdx >= 0)
        val gatingIdx = source.indexOf("isPremiumTatkalEligible", classTileIdx)
        assertTrue("ClassTile must gate PT via isPremiumTatkalEligible", gatingIdx >= 0)
    }

    @Test
    fun classTileWatchPrecedesSelectWith34dpMinHeight() {
        val source = loadAvailScreen()
        val classTileIdx = source.indexOf("fun ClassTile(")
        assertTrue("ClassTile not found", classTileIdx >= 0)
        // Intended final structure is a shared bottom Row with Watch first,
        // then Select; assert the Watch -> Select ordering (which must hold
        // before and after that layout merge) rather than the Row nesting.
        val watchIdx = source.indexOf("\"Watch\"")
        val selectIdx = source.indexOf("\"Select\"")
        assertTrue("Watch action not found", watchIdx >= 0)
        assertTrue("Select action not found", selectIdx >= 0)
        assertTrue("Watch must precede Select in ClassTile", watchIdx > classTileIdx && selectIdx > watchIdx)
        // Select pill keeps its 34dp minimum touch height (whitespace-tolerant).
        val heightMatch = Regex("""heightIn\s*\(\s*min\s*=\s*34\s*\.\s*dp\s*\)""").find(source)
        assertTrue("Select must declare heightIn(min = 34.dp)", heightMatch != null)
        assertTrue(
            "34dp height must belong to the Select pill",
            heightMatch!!.range.first < selectIdx
        )
    }
}
