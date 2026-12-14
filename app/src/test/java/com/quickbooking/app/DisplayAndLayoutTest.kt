package com.quickbooking.app

import com.quickbooking.app.data.model.TatkalPreWarm
import com.quickbooking.app.ui.slots.AdaptiveGridLayout
import com.quickbooking.app.ui.slots.DisplayRefresh
import com.quickbooking.app.ui.slots.GridCardUi
import com.quickbooking.app.ui.slots.IdentityGuard
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure FPS mode-selection + adaptive split-layout math. No Android runtime
 * types are constructed (ModeInfo is a plain data class).
 */
class DisplayAndLayoutTest {

    private fun mode(id: Int, w: Int, h: Int, hz: Float) =
        DisplayRefresh.ModeInfo(id, w, h, hz)

    @Test
    fun selectBestModePicksMaxHzAtCurrentSize() {
        val modes = listOf(
            mode(1, 1080, 2400, 60f),
            mode(2, 1080, 2400, 90f),
            mode(3, 1080, 2400, 120f),
            mode(4, 720, 1600, 144f)
        )
        // 144 Hz exists only at the smaller size: must NOT be picked here.
        assertEquals(3, DisplayRefresh.selectBestMode(modes, 1080, 2400)?.modeId)
        assertEquals(120f, DisplayRefresh.selectBestMode(modes, 1080, 2400)?.refreshRate)
        assertEquals(4, DisplayRefresh.selectBestMode(modes, 720, 1600)?.modeId)
    }

    @Test
    fun selectBestModeFallsBackToAllModesWhenSizeUnmatched() {
        val modes = listOf(
            mode(1, 720, 1600, 60f),
            mode(2, 720, 1600, 144f),
            mode(3, 1080, 2400, 90f)
        )
        assertEquals(2, DisplayRefresh.selectBestMode(modes, 1440, 3200)?.modeId)
    }

    @Test
    fun selectBestModeTieBreaksToLowestIdAndHandlesEmpty() {
        val modes = listOf(mode(7, 1080, 2400, 120f), mode(3, 1080, 2400, 120f))
        assertEquals(3, DisplayRefresh.selectBestMode(modes, 1080, 2400)?.modeId)
        assertNull(DisplayRefresh.selectBestMode(emptyList(), 1080, 2400))
    }

    @Test
    fun selectBestModeCovers60OnlyDevices() {
        val modes = listOf(mode(1, 1080, 2400, 60f))
        assertEquals(60f, DisplayRefresh.selectBestMode(modes, 1080, 2400)?.refreshRate)
    }

    @Test
    fun adaptiveRowsForActiveCounts() {
        assertEquals(emptyList<Int>(), AdaptiveGridLayout.rowsFor(0, forceGrid = false))
        assertEquals(listOf(1), AdaptiveGridLayout.rowsFor(1, forceGrid = false))
        // 2 active: stacked full-width halves (one per row).
        assertEquals(listOf(1, 1), AdaptiveGridLayout.rowsFor(2, forceGrid = false))
        // 3 active: two on top, one full-width below.
        assertEquals(listOf(2, 1), AdaptiveGridLayout.rowsFor(3, forceGrid = false))
        assertEquals(listOf(2, 2), AdaptiveGridLayout.rowsFor(4, forceGrid = false))
        // Clamped above 4.
        assertEquals(listOf(2, 2), AdaptiveGridLayout.rowsFor(9, forceGrid = false))
    }

    @Test
    fun preWarmAutoGoIs095730ForAcAnd105730ForSleeper() {
        val ist = ZoneId.of("Asia/Kolkata")
        fun istEpoch(y: Int, mo: Int, d: Int, h: Int, mi: Int, sec: Int): Long =
            LocalDateTime.of(y, mo, d, h, mi, sec).atZone(ist).toInstant().toEpochMilli()

        // 09:00 IST, AC Tatkal opens 10:00, pre-warm auto-go 09:57:30.
        assertEquals(
            istEpoch(2026, 1, 15, 9, 57, 30),
            TatkalPreWarm.preWarmAutoGoEpochMs(
                istEpoch(2026, 1, 15, 9, 0, 0), 0L, "3A", "TQ", ist
            )
        )
        // Sleeper opens 11:00, auto-go 10:57:30.
        assertEquals(
            istEpoch(2026, 1, 15, 10, 57, 30),
            TatkalPreWarm.preWarmAutoGoEpochMs(
                istEpoch(2026, 1, 15, 9, 0, 0), 0L, "SL", "TQ", ist
            )
        )
        // Already inside the window (09:58): auto-go is now+30s (before open).
        val inside = istEpoch(2026, 1, 15, 9, 58, 0)
        assertEquals(
            inside + 30_000L,
            TatkalPreWarm.preWarmAutoGoEpochMs(inside, 0L, "3A", "TQ", ist)
        )
        // Server offset shifts the device-time answer 1:1.
        assertEquals(
            istEpoch(2026, 1, 15, 9, 57, 30) - 60_000L,
            TatkalPreWarm.preWarmAutoGoEpochMs(
                istEpoch(2026, 1, 15, 9, 0, 0), 60_000L, "3A", "TQ", ist
            )
        )
    }

    @Test
    fun proxyExitLabelDirectVsProxy() {
        assertEquals("Direct", GridCardUi.proxyExitLabel("Direct"))
        assertEquals("Direct", GridCardUi.proxyExitLabel(""))
        assertEquals("Direct", GridCardUi.proxyExitLabel("  direct "))
        assertEquals("Proxy • OK", GridCardUi.proxyExitLabel("HTTPS 1.2.3.4:8080"))
        assertEquals("Proxy • OK", GridCardUi.proxyExitLabel("SOCKS5 [2001:db8::1]:1080"))
    }

    @Test
    fun identityGuardResetsOnlyOnActualUsernameChange() {
        // First run (nothing stored): adopt without wiping.
        assertEquals(false, IdentityGuard.shouldResetCookies("", "Mahavir095"))
        assertEquals(false, IdentityGuard.shouldResetCookies(null, "Mahavir095"))
        // Same user: keep session.
        assertEquals(false, IdentityGuard.shouldResetCookies("Mahavir095", "Mahavir095"))
        assertEquals(false, IdentityGuard.shouldResetCookies("Mahavir095", " Mahavir095 "))
        // Changed user: wipe previous account's cookies/storage.
        assertEquals(true, IdentityGuard.shouldResetCookies("raahulvis", "Mahavir095"))
        // Blank current (unbound form): never wipe.
        assertEquals(false, IdentityGuard.shouldResetCookies("raahulvis", ""))
    }

    @Test
    fun duplicateExitIpsDetectsSharedIpCollisions() {
        assertEquals(
            setOf("103.124.206.103"),
            GridCardUi.duplicateExitIps(
                mapOf(1 to "103.124.206.103", 2 to "103.124.206.103", 3 to "49.37.1.9", 4 to "")
            )
        )
        assertEquals(
            emptySet<String>(),
            GridCardUi.duplicateExitIps(mapOf(1 to "1.1.1.1", 2 to "2.2.2.2"))
        )
        assertEquals(
            emptySet<String>(),
            GridCardUi.duplicateExitIps(mapOf(1 to "", 2 to ""))
        )
        assertEquals(
            true,
            GridCardUi.isSharedIp(mapOf(1 to "9.9.9.9", 2 to " 9.9.9.9 "))
        )
    }

    @Test
    fun launchStaggerSeparatesStaggerFromPause() {
        // Shared Direct IP, Pre-Warm UNCHECKED: stagger 9s, NEVER pause.
        assertEquals(9_000L, GridCardUi.launchStaggerMs(sharedDirect = true, preWarmChecked = false))
        assertEquals(false, GridCardUi.effectivePreWarm(preWarmChecked = false))
        // Shared Direct + explicit Pre-Warm: warm pause with 13s stagger.
        assertEquals(13_000L, GridCardUi.launchStaggerMs(sharedDirect = true, preWarmChecked = true))
        assertEquals(true, GridCardUi.effectivePreWarm(preWarmChecked = true))
        // Explicit Pre-Warm alone: 5s stagger + pause.
        assertEquals(5_000L, GridCardUi.launchStaggerMs(sharedDirect = false, preWarmChecked = true))
        assertEquals(true, GridCardUi.effectivePreWarm(preWarmChecked = true))
        // Normal launch: 2.5s stagger, no pause.
        assertEquals(2_500L, GridCardUi.launchStaggerMs(sharedDirect = false, preWarmChecked = false))
        assertEquals(false, GridCardUi.effectivePreWarm(preWarmChecked = false))
    }

    @Test
    fun footerActionTextPausedBlockedAndSteps() {
        assertEquals(true, GridCardUi.isPaused("Auto-fill paused — manual mode"))
        assertEquals(false, GridCardUi.isPaused("Searching LNL → TNA"))
        // Paused (Warm & Ready) beats the bare step counter.
        assertEquals(
            "Warm & Ready • Tap Go",
            GridCardUi.footerActionText(1, "Loading IRCTC Portal", false, "RUNNING", paused = true, alert = "")
        )
        // Blocked beats paused.
        assertEquals(
            "Blocked (403) • Tap Retry",
            GridCardUi.footerActionText(2, "Logging in", false, "RUNNING", paused = true, alert = "HTTP 403 blocked")
        )
        // Running: truthful per-step label.
        assertEquals(
            "5/6 Passengers",
            GridCardUi.footerActionText(5, "Filling passenger details", false, "RUNNING", paused = false, alert = "")
        )
        assertEquals(
            "2/6 Login",
            GridCardUi.footerActionText(2, "Logging in (raahulvis)", false, "RUNNING", paused = false, alert = "")
        )
    }

    @Test
    fun openMinutesMatrixMatchesSpecWindows() {
        // General: 08:00 regardless of class.
        assertEquals(480, TatkalPreWarm.openMinutes("SL", "GENERAL (GN)"))
        assertEquals(480, TatkalPreWarm.openMinutes("3A", "GENERAL (GN)"))
        // Tatkal/PT AC classes: 10:00.
        for (cls in listOf("1A", "2A", "3A", "3E", "CC", "EC")) {
            assertEquals("$cls TQ", 600, TatkalPreWarm.openMinutes(cls, "TATKAL (TQ)"))
            assertEquals("$cls PT", 600, TatkalPreWarm.openMinutes(cls, "PREMIUM TATKAL (PT)"))
        }
        // Tatkal/PT Non-AC: 11:00.
        for (cls in listOf("SL", "2S")) {
            assertEquals("$cls TQ", 660, TatkalPreWarm.openMinutes(cls, "TATKAL (TQ)"))
            assertEquals("$cls PT", 660, TatkalPreWarm.openMinutes(cls, "PREMIUM TATKAL (PT)"))
        }
    }

    @Test
    fun forcedGridAlways2x2() {
        assertEquals(listOf(2, 2), AdaptiveGridLayout.rowsFor(0, forceGrid = true))
        assertEquals(listOf(2, 2), AdaptiveGridLayout.rowsFor(2, forceGrid = true))
        assertEquals(listOf(2, 2), AdaptiveGridLayout.rowsFor(4, forceGrid = true))
    }
}
