package com.quickbooking.app

import com.quickbooking.app.ui.slots.AdaptiveGridLayout
import com.quickbooking.app.ui.webview.IrctcPageClock
import com.quickbooking.app.ui.webview.IrctcServerClock
import com.quickbooking.app.ui.webview.WebViewAutoFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class IrctcClockAndAutoFitTest {

    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")

    private fun epochOf(
        y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int
    ): Long = LocalDateTime.of(y, mo, d, h, mi, s).atZone(ist).toInstant().toEpochMilli()

    // 2026-12-10 10:00:00 UTC == 15:30 IST (anchor "today" for time-only parses)
    private val deviceNowMs: Long = epochOf(2026, 12, 10, 15, 30, 0)

    // ---------- IrctcPageClock.parseHeaderClockText ----------

    @Test
    fun parse_ddMmmYyyy_24h() {
        assertEquals(
            epochOf(2026, 12, 10, 17, 52, 35),
            IrctcPageClock.parseHeaderClockText("10-Dec-2026 17:52:35", deviceNowMs)
        )
    }

    @Test
    fun parse_ddMmmYyyy_12h_pm() {
        assertEquals(
            epochOf(2026, 12, 10, 17, 52, 35),
            IrctcPageClock.parseHeaderClockText("10-Dec-2026 05:52:35 PM", deviceNowMs)
        )
    }

    @Test
    fun parse_embedded_in_longer_header_text() {
        assertEquals(
            epochOf(2026, 12, 10, 17, 52, 35),
            IrctcPageClock.parseHeaderClockText(
                "Thu, 10 Dec 2026 17:52:35 IST | Welcome", deviceNowMs
            )
        )
    }

    @Test
    fun parse_numeric_day_first() {
        assertEquals(
            epochOf(2026, 12, 10, 17, 52, 35),
            IrctcPageClock.parseHeaderClockText("10/12/2026 17:52:35", deviceNowMs)
        )
    }

    @Test
    fun parse_iso() {
        assertEquals(
            epochOf(2026, 12, 10, 17, 52, 35),
            IrctcPageClock.parseHeaderClockText("2026-12-10 17:52:35", deviceNowMs)
        )
    }

    @Test
    fun parse_time_only_anchors_to_ist_date_of_device_now() {
        assertEquals(
            epochOf(2026, 12, 10, 17, 52, 35),
            IrctcPageClock.parseHeaderClockText("17:52:35", deviceNowMs)
        )
        assertEquals(
            epochOf(2026, 12, 10, 17, 52, 35),
            IrctcPageClock.parseHeaderClockText("05:52:35 PM", deviceNowMs)
        )
    }

    @Test
    fun parse_12am_is_midnight() {
        assertEquals(
            epochOf(2026, 12, 10, 0, 5, 9),
            IrctcPageClock.parseHeaderClockText("12:05:09 AM", deviceNowMs)
        )
    }

    @Test
    fun parse_invalid_inputs_return_null_or_time_only() {
        assertNull(IrctcPageClock.parseHeaderClockText("", deviceNowMs))
        assertNull(IrctcPageClock.parseHeaderClockText("no clock here", deviceNowMs))
        assertNull(IrctcPageClock.parseHeaderClockText("25:99:99", deviceNowMs))
        // Invalid full date degrades to the (trustworthy, header-scoped) time-only match.
        val degraded = IrctcPageClock.parseHeaderClockText("32-Dec-2026 17:52:35", deviceNowMs)
        assertNotNull(degraded)
        assertEquals(epochOf(2026, 12, 10, 17, 52, 35), degraded)
    }

    @Test
    fun offset_math_and_sanity() {
        assertEquals(500L, IrctcPageClock.offsetFromPageTime(100_000L, 99_500L))
        assertEquals(-250L, IrctcPageClock.offsetFromPageTime(99_750L, 100_000L))
        assertTrue(IrctcPageClock.isSaneOffset(5L * 3_600_000L))
        assertTrue(IrctcPageClock.isSaneOffset(-5L * 3_600_000L))
        assertFalse(IrctcPageClock.isSaneOffset(7L * 3_600_000L))
    }

    // ---------- Pill formatting ----------

    @Test
    fun formatDelta_boundaries() {
        assertNull(IrctcPageClock.formatDelta(null))
        assertEquals("±0.1s", IrctcPageClock.formatDelta(0L))
        assertEquals("±0.1s", IrctcPageClock.formatDelta(150L))
        assertEquals("±0.1s", IrctcPageClock.formatDelta(-149L))
        assertEquals("+0.2s", IrctcPageClock.formatDelta(151L))
        assertEquals("+1.8s", IrctcPageClock.formatDelta(1_800L))
        assertEquals("-1.2s", IrctcPageClock.formatDelta(-1_200L))
        assertEquals("+0.4s", IrctcPageClock.formatDelta(443L))
    }

    @Test
    fun formatPillClock_shows_time_and_real_delta() {
        val corrected = epochOf(2026, 12, 10, 17, 52, 37)
        assertEquals("17:52:37 +1.8s", IrctcPageClock.formatPillClock(corrected, 1_800L))
        assertEquals("17:52:37 ±0.1s", IrctcPageClock.formatPillClock(corrected, 100L))
        assertEquals("17:52:37", IrctcPageClock.formatPillClock(corrected, null))
        assertEquals("17:52:37 -1.2s", IrctcPageClock.formatPillClock(corrected, -1_200L))
    }

    // ---------- IrctcServerClock.computeOffset (RTT midpoint) ----------

    @Test
    fun dateHeaderOffset_uses_request_midpoint_plus_half_second() {
        // serverDate 1_000_000, window [999_000, 999_200] -> midpoint 999_100
        assertEquals(
            1_400L,
            IrctcServerClock.computeOffset(
                serverDateMs = 1_000_000L,
                requestStartMs = 999_000L,
                responseEndMs = 999_200L
            )
        )
        assertNull(IrctcServerClock.computeOffset(0L, 1L, 2L))
    }

    // ---------- WebViewAutoFit plan ----------

    @Test
    fun autoFitPlan_fullscreen_is_100_with_zoom_enabled() {
        val plan = WebViewAutoFit.planForPane(810, 1772, 810, 1772)
        assertEquals(100, plan.initialScalePercent)
        assertTrue(plan.useWideViewPort)
        assertTrue(plan.loadWithOverviewMode)
        assertTrue(plan.supportZoom)
        assertTrue(plan.builtInZoomControls)
        assertFalse(plan.displayZoomControls)
    }

    @Test
    fun autoFitPlan_quadrant_uses_pane_over_1280() {
        val plan = WebViewAutoFit.planForPane(354, 591, 810, 1772)
        assertEquals(35, plan.initialScalePercent)
        assertTrue(plan.useWideViewPort)
        assertTrue(plan.loadWithOverviewMode)
        assertTrue(plan.supportZoom)
        assertTrue(plan.builtInZoomControls)
        assertFalse(plan.displayZoomControls)
    }

    @Test
    fun overviewScale_degenerate_inputs_return_100() {
        assertEquals(100, WebViewAutoFit.overviewScalePercent(0, 0, 810, 1772))
        assertEquals(100, WebViewAutoFit.overviewScalePercent(354, 591, 0, 0))
        assertEquals(35, WebViewAutoFit.overviewScalePercent(405, 886, 810, 1772))
    }

    // ---------- Default grid layout ----------

    @Test
    fun defaultGridMode_is_forced_4grid() {
        assertEquals("grid", AdaptiveGridLayout.DEFAULT_GRID_MODE)
        assertEquals(
            listOf(2, 2),
            AdaptiveGridLayout.rowsFor(2, forceGrid = AdaptiveGridLayout.DEFAULT_GRID_MODE == "grid")
        )
        // Auto Split remains one tap away (not the default).
        assertEquals(listOf(1, 1), AdaptiveGridLayout.rowsFor(2, forceGrid = false))
    }
}
