package com.quickbooking.app

import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.SlotConfig
import com.quickbooking.app.ui.home.BatteryFix
import com.quickbooking.app.ui.home.TatkalCheck
import com.quickbooking.app.ui.slots.IrctcCheck
import com.quickbooking.app.ui.webview.NtpClockSync
import com.quickbooking.app.ui.webview.WebViewAutoFit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewsAndTatkalFixTest {

    // ---------- Viewport auto-fit scale (pane / 1280 desktop layout) ----------

    @Test
    fun viewportScale_quadrant_and_stacked() {
        assertEquals(35, WebViewAutoFit.overviewScalePercent(354, 591, 810, 1772))
        assertEquals(58, WebViewAutoFit.overviewScalePercent(748, 591, 810, 1772))
        assertEquals(100, WebViewAutoFit.overviewScalePercent(810, 1772, 810, 1772))
        // Tiny pane floors at 35.
        assertEquals(35, WebViewAutoFit.overviewScalePercent(120, 200, 810, 1772))
    }

    @Test
    fun autoFitPlan_quadrant_flags() {
        val plan = WebViewAutoFit.planForPane(354, 591, 810, 1772)
        assertEquals(35, plan.initialScalePercent)
        assertTrue(plan.useWideViewPort)
        assertTrue(plan.loadWithOverviewMode)
        assertTrue(plan.supportZoom)
        assertTrue(plan.builtInZoomControls)
        assertFalse(plan.displayZoomControls)
    }

    // ---------- Fix Battery intent chain ----------

    @Test
    fun batteryChain_order_and_uris() {
        val specs = BatteryFix.intentSpecs("com.quickbooking.app")
        assertEquals(3, specs.size)
        assertEquals(
            android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            specs[0].first
        )
        assertEquals("package:com.quickbooking.app", specs[0].second)
        assertEquals(
            android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
            specs[1].first
        )
        assertNull(specs[1].second)
        assertEquals(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            specs[2].first
        )
        assertEquals("package:com.quickbooking.app", specs[2].second)
    }


    // ---------- Latency green-state evaluation ----------

    private fun proxyCfg(slot: Int) = SlotConfig(
        slot = slot,
        formId = "f$slot",
        proxy = ProxyConfig(host = "1.2.3.4", port = 8080)
    )

    @Test
    fun latency_direct_green_under_800ms() {
        val item = TatkalCheck.latencyItem(
            listOf(SlotConfig(slot = 1, formId = "f1") to null),
            directLatencyMs = 165L
        )
        assertEquals(true, item.ok)
        assertEquals("Direct Network: 165ms", item.detail)
    }

    @Test
    fun latency_direct_slow_or_unreachable_not_green() {
        val slow = TatkalCheck.latencyItem(
            listOf(SlotConfig(slot = 1, formId = "f1") to null),
            directLatencyMs = 900L
        )
        assertEquals(false, slow.ok)
        val dead = TatkalCheck.latencyItem(
            listOf(SlotConfig(slot = 1, formId = "f1") to null),
            directLatencyMs = null
        )
        assertEquals(false, dead.ok)
        assertEquals("Direct Network: unreachable ⚠", dead.detail)
    }

    @Test
    fun latency_proxy_green_under_800ms() {
        val item = TatkalCheck.latencyItem(
            listOf(
                proxyCfg(1) to IrctcCheck(ok = true, blocked = false, latencyMs = 240L, detail = ""),
                proxyCfg(2) to IrctcCheck(ok = true, blocked = false, latencyMs = 310L, detail = "")
            )
        )
        assertEquals(true, item.ok)
        assertEquals("T1 Proxy: 240ms • T2 Proxy: 310ms", item.detail)
    }

    @Test
    fun latency_proxy_slow_or_failed_not_green() {
        val slow = TatkalCheck.latencyItem(
            listOf(proxyCfg(1) to IrctcCheck(true, false, 950L, ""))
        )
        assertEquals(false, slow.ok)
        val failed = TatkalCheck.latencyItem(
            listOf(proxyCfg(1) to IrctcCheck(false, false, null, "timeout"))
        )
        assertEquals(false, failed.ok)
    }

    // ---------- Auto-assign decision ----------

    @Test
    fun autoAssignDecision_by_saved_count() {
        assertEquals(
            TatkalCheck.AutoAssignAction.TOAST_AND_OPEN_SLOTS,
            TatkalCheck.autoAssignAction(0)
        )
        assertEquals(
            TatkalCheck.AutoAssignAction.ASSIGN_AND_RECHECK,
            TatkalCheck.autoAssignAction(3)
        )
    }

    // ---------- Device clock green status ----------

    @Test
    fun clockItem_backend_calibrated_is_green() {
        val item = TatkalCheck.clockItem(9000L, NtpClockSync.Source.IRCTC_BACKEND)
        assertEquals(true, item.ok)
        assertEquals("IRCTC Clock Calibrated (+9.0s)", item.detail)
        assertEquals(com.quickbooking.app.ui.home.TatkalFix.NONE, item.fix)
    }

    @Test
    fun clockItem_manual_trim_calibrated_is_green() {
        val item = TatkalCheck.clockItem(8500L, NtpClockSync.Source.MANUAL_TRIM)
        assertEquals(true, item.ok)
        assertEquals("IRCTC Clock Calibrated (+8.5s)", item.detail)
    }

    @Test
    fun clockItem_cdn_large_offset_not_green() {
        val item = TatkalCheck.clockItem(9000L, NtpClockSync.Source.CDN_FALLBACK)
        assertEquals(false, item.ok)
    }

}
