package com.quickbooking.app

import com.quickbooking.app.data.model.TatkalPreWarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Guards for the 1/6 Init-stall fix contracts:
 *  1. [TatkalPreWarm.isJourneyWindowPending]: journey-aware pre-warm pending.
 *     Pending is true only while the server clock is still ahead of
 *     (this journey's tatkal opening - LEAD_MINUTES). Regression: the old
 *     generic isWithinWindow (+60min cap) deferred launches AFTER open+60min
 *     to tomorrow's window, freezing 1/6 Init even though tatkal booking for
 *     this journey was already open all day.
 *  2. Existing TatkalPreWarm behaviour untouched: one smoke assert each for
 *     isWithinWindow / preWarmAutoGoEpochMs (full boundary coverage lives in
 *     FeatureSuiteTest; the journey-aware pending is a different function and
 *     does not conflict with those expectations).
 *  3. Source anchors: BookingViewModel's journey-aware isPreWarmPending plus
 *     the one-shot Init watchdog (pageOkAtMs stamped in the "page_ok" branch);
 *     AutoFillScript's paused-branch modal dismissal, unpaused fast-dismiss
 *     loop, and trim()+ACCEPT welcome-button matching; SlotActivities' slot
 *     payload awaitLoad gate.
 */
class InitStallFixTest {

    private val journeyOpenMs = 1_700_000_000_000L
    private val leadMs = TatkalPreWarm.LEAD_MINUTES * 60_000L

    // ---- 1. isJourneyWindowPending table (fixed open instant) ----

    @Test
    fun journeyPendingOneMsBeforeLeadBoundaryIsTrue() {
        assertTrue(
            "open-3min-1ms is still before the lead boundary: pending",
            TatkalPreWarm.isJourneyWindowPending(journeyOpenMs - leadMs - 1L, journeyOpenMs)
        )
    }

    @Test
    fun journeyPendingExactlyAtLeadBoundaryIsFalse() {
        assertFalse(
            "exactly open-3min reaches the lead boundary (strict <): not pending",
            TatkalPreWarm.isJourneyWindowPending(journeyOpenMs - leadMs, journeyOpenMs)
        )
    }

    @Test
    fun journeyPendingInsideLeadIsFalse() {
        assertFalse(
            "open-1min is inside the lead-in: not pending",
            TatkalPreWarm.isJourneyWindowPending(journeyOpenMs - 60_000L, journeyOpenMs)
        )
    }

    @Test
    fun journeyPendingAtOpenIsFalse() {
        assertFalse(
            "at the opening instant: not pending",
            TatkalPreWarm.isJourneyWindowPending(journeyOpenMs, journeyOpenMs)
        )
    }

    @Test
    fun journeyPendingTwoHoursAfterOpenIsFalseRegressionOldCap() {
        // Regression: the old open+60min isWithinWindow cap treated
        // open+2h as "not within window" and deferred to tomorrow. The
        // journey-aware check must say not-pending (inject now) because
        // tatkal for this journey opened 2h ago and stays open all day.
        assertFalse(
            "open+2h must not defer (old +60min cap regression)",
            TatkalPreWarm.isJourneyWindowPending(journeyOpenMs + 2L * 3_600_000L, journeyOpenMs)
        )
    }

    @Test
    fun journeyPendingDayBeforeOpenIsTrue() {
        assertTrue(
            "open-24h is still pending",
            TatkalPreWarm.isJourneyWindowPending(journeyOpenMs - 24L * 3_600_000L, journeyOpenMs)
        )
    }

    @Test
    fun journeyPendingDayAndLeadBeforeOpenIsTrue() {
        assertTrue(
            "open-3min-24h is still pending",
            TatkalPreWarm.isJourneyWindowPending(journeyOpenMs - leadMs - 24L * 3_600_000L, journeyOpenMs)
        )
    }

    // ---- 2. Existing TatkalPreWarm behaviour untouched (smoke) ----

    private val kolkata: ZoneId = ZoneId.of("Asia/Kolkata")
    private val testDate: LocalDate = LocalDate.of(2026, 12, 22)

    private fun epochMs(hour: Int, minute: Int, second: Int = 0): Long =
        testDate.atTime(hour, minute, second).atZone(kolkata).toInstant().toEpochMilli()

    @Test
    fun existingIsWithinWindowSmokeUnchanged() {
        // 3A/TQ at Asia/Kolkata: window [09:57, 11:00) — see FeatureSuiteTest
        // for the full boundary table; here only pin that the helper is intact.
        assertFalse(TatkalPreWarm.isWithinWindow(epochMs(9, 50), 0L, "3A", "TQ", kolkata))
        assertTrue(TatkalPreWarm.isWithinWindow(epochMs(9, 57), 0L, "3A", "TQ", kolkata))
    }

    @Test
    fun existingPreWarmAutoGoSmokeUnchanged() {
        // 30s after the 09:57 pre-warm start for 3A/TQ.
        assertEquals(
            epochMs(9, 57, 30),
            TatkalPreWarm.preWarmAutoGoEpochMs(epochMs(9, 50), 0L, "3A", "TQ", kolkata)
        )
        assertEquals(3, TatkalPreWarm.LEAD_MINUTES)
    }

    // ---- 3. Source anchors ----
    // File-read pattern copied from MasterAuditPagerCockpitTest.loadSource.

    private fun loadSource(rel: String): String {
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$rel")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate $rel for test")
    }

    @Test
    fun featureModelsDefinesJourneyWindowPendingHelper() {
        val source = loadSource("src/main/java/com/quickbooking/app/data/model/FeatureModels.kt")
        assertTrue(
            "TatkalPreWarm must define isJourneyWindowPending(serverNowMs, journeyOpenEpochMs)",
            source.contains("fun isJourneyWindowPending(serverNowMs: Long, journeyOpenEpochMs: Long): Boolean")
        )
    }

    @Test
    fun bookingViewModelPendingUsesJourneyHelperAndCountdownTarget() {
        val source = loadSource("src/main/java/com/quickbooking/app/ui/webview/BookingViewModel.kt")
        assertTrue(
            "isPreWarmPending must use the journey-aware helper",
            source.contains("isJourneyWindowPending")
        )
        assertTrue(
            "journey opening must come from BookingCountdown.targetFor(journeyDate, ...)",
            source.contains("BookingCountdown.targetFor")
        )
    }

    @Test
    fun bookingViewModelInitWatchdogAnchors() {
        val source = loadSource("src/main/java/com/quickbooking/app/ui/webview/BookingViewModel.kt")
        assertTrue(
            "Init watchdog log text must be present",
            source.contains("Init watchdog")
        )
        assertTrue(
            "watchdog must be one-shot via initWatchdogUsed",
            source.contains("initWatchdogUsed")
        )
        assertTrue(
            "pageOkAtMs must track the last good page finish",
            source.contains("pageOkAtMs")
        )
        val pageOkBranch = source.indexOf("\"page_ok\" ->")
        val stamp = source.indexOf("pageOkAtMs = System.currentTimeMillis()")
        assertTrue(
            "pageOkAtMs must be stamped inside the \"page_ok\" branch",
            pageOkBranch >= 0 && stamp > pageOkBranch
        )
    }

    @Test
    fun autoFillFastDismissCountAndTrimMatching() {
        val source = loadSource("src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt")
        val count = source.split("fastDismissWelcomeOnce").size - 1
        assertTrue(
            "fastDismissWelcomeOnce must appear at least 3 times " +
                "(definition + fast loop + paused branch), was $count",
            count >= 3
        )
        assertTrue(
            "welcome-button matching in fastDismissWelcomeOnce must trim before comparing",
            source.contains("trim() === wanted")
        )
    }

    @Test
    fun autoFillRunTickPausedBranchDismissesModals() {
        val source = loadSource("src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt")
        val runTickIdx = source.indexOf("async function runTick()")
        assertTrue("runTick must exist in AutoFillScript", runTickIdx >= 0)
        val pausedArea = source.substring(runTickIdx, minOf(source.length, runTickIdx + 800))
        assertTrue(
            "runTick must have a window.__qbPaused branch",
            pausedArea.contains("window.__qbPaused")
        )
        assertTrue(
            "paused branch must call fastDismissWelcomeOnce (ePausedDismiss guard)",
            pausedArea.contains("ePausedDismiss") && pausedArea.contains("fastDismissWelcomeOnce()")
        )
        assertTrue(
            "paused branch must call dismissLanguageModal",
            pausedArea.contains("dismissLanguageModal()")
        )
        val langCount = source.split("dismissLanguageModal").size - 1
        assertTrue(
            "dismissLanguageModal must appear at least twice (definition + a call site), was $langCount",
            langCount >= 2
        )
    }

    @Test
    fun autoFillFastDismissLoopNoLongerSkipsWhilePaused() {
        val source = loadSource("src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt")
        assertTrue(
            "fast-dismiss loop must run while paused (halted-only gate)",
            source.contains("if (!S.halted) fastDismissWelcomeOnce()")
        )
        assertFalse(
            "fast-dismiss loop must not skip on window.__qbPaused anymore",
            source.contains("if (!window.__qbPaused && !S.halted) fastDismissWelcomeOnce()")
        )
    }

    @Test
    fun slotActivitiesAwaitLoadGatePresent() {
        val source = loadSource("src/main/java/com/quickbooking/app/ui/slots/SlotActivities.kt")
        assertTrue(
            "SlotActivities slot payload gate must awaitLoad the slot configs",
            source.contains("slotConfigs.awaitLoad()")
        )
    }
}
