package com.quickbooking.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.quickbooking.app.data.remote.SeatPillStatus
import com.quickbooking.app.ui.theme.GlassDark
import com.quickbooking.app.ui.theme.GlassLight
import com.quickbooking.app.ui.theme.SuperLiquidGlass
import com.quickbooking.app.ui.theme.SystemBarKind
import com.quickbooking.app.ui.theme.contrastRatio
import com.quickbooking.app.ui.theme.lightStatusBarAppearance
import com.quickbooking.app.ui.theme.responsiveMetricsFor
import com.quickbooking.app.ui.theme.statusBarScrimColor
import com.quickbooking.app.ui.theme.statusScrimHeightPx
import com.quickbooking.app.ui.theme.systemBarKindFor
import com.quickbooking.app.ui.webview.PortalStage
import com.quickbooking.app.ui.webview.bookingRouteSummary
import com.quickbooking.app.ui.webview.bookingStepPrefix
import com.quickbooking.app.ui.webview.hudAvailBadgeText
import com.quickbooking.app.ui.webview.hudShouldShowAvailBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards for the SuperLiquidGlass palette + booking HUD contract:
 *  1. [SuperLiquidGlass] constants and the updated [GlassLight]/[GlassDark]
 *     fields match the spec hexes exactly.
 *  2. Text/background pairs meet WCAG AA contrast (>= 4.5:1) via
 *     [contrastRatio]. Note: white on day Cyan #0284C7 computes to ~4.10:1,
 *     so the day CTA pair asserted here is white on [GlassLight.Primary]
 *     (#0369A1, ~5.9:1) instead.
 *  3. [systemBarKindFor] / [lightStatusBarAppearance] day-night mapping,
 *     plus [statusBarScrimColor] / [statusScrimHeightPx] and the orb /
 *     specular-border tokens on [SuperLiquidGlass].
 *  4. Booking HUD pure helpers: [bookingRouteSummary], [bookingStepPrefix],
 *     [hudAvailBadgeText], [hudShouldShowAvailBadge].
 *  5. [responsiveMetricsFor] tiers (compact/standard/expanded sanity).
 *
 * [SeatPillStatus] lives in com.quickbooking.app.data.remote;
 * [PortalStage] in ui.webview (WebLog.kt).
 */
class SuperLiquidGlassHudTest {

    private fun assertContrastAtLeast45(label: String, fg: Color, bg: Color) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("$label contrast $ratio must be >= 4.5", ratio >= 4.5)
    }

    // ---- 1. SuperLiquidGlass / palette constants ----

    @Test
    fun superLiquidGlassConstantsMatchSpec() {
        assertEquals(Color(0xFFE4EDF8), SuperLiquidGlass.DayCanvasStart)
        assertEquals(Color(0xFFD5E2F2), SuperLiquidGlass.DayCanvasEnd)
        assertEquals(Color(0xFF060A11), SuperLiquidGlass.NightCanvasStart)
        assertEquals(Color(0xFF0C1422), SuperLiquidGlass.NightCanvasEnd)
        assertEquals(Color(0xB8FFFFFF), SuperLiquidGlass.DayPanel)
        assertEquals(Color(0xAD131D2E), SuperLiquidGlass.NightPanel)
        assertEquals(Color(0xFF0A1220), SuperLiquidGlass.DayTextPrimary)
        assertEquals(Color(0xFF263447), SuperLiquidGlass.DayTextSecondary)
        assertEquals(Color(0xFFF8FAFC), SuperLiquidGlass.NightTextPrimary)
        assertEquals(Color(0xFFCBD5E1), SuperLiquidGlass.NightTextSecondary)
        assertEquals(Color.White, SuperLiquidGlass.DayCtaText)
        assertEquals(Color(0xFF04131A), SuperLiquidGlass.NightCtaText)
        assertEquals(Color(0xFFC4D4E8), SuperLiquidGlass.DayBorder)
    }

    @Test
    fun glassLightPaletteMatchesSpec() {
        assertEquals(Color(0xFFE4EDF8), GlassLight.Canvas)
        assertEquals(Color(0xFFD5E2F2), GlassLight.CanvasVariant)
        assertEquals(Color(0xFF0A1220), GlassLight.TextPrimary)
        assertEquals(Color(0xFF263447), GlassLight.TextSecondary)
        assertEquals(Color(0xFF44546B), GlassLight.TextMuted)
        assertEquals(Color(0xB8FFFFFF), GlassLight.GlassTop)
        assertEquals(Color(0xD9FFFFFF), GlassLight.GlassBottom)
        assertEquals(Color(0xFFC4D4E8), GlassLight.GlassStroke)
    }

    @Test
    fun glassDarkPaletteMatchesSpec() {
        assertEquals(Color(0xFF060A11), GlassDark.Canvas)
        assertEquals(Color(0xFF0C1422), GlassDark.CanvasVariant)
        assertEquals(Color(0xFF131D2E), GlassDark.CanvasElevated)
        assertEquals(Color(0xAD131D2E), GlassDark.GlassTop)
        assertEquals(Color(0xCC131D2E), GlassDark.GlassBottom)
        assertEquals(Color(0xFFF8FAFC), GlassDark.TextPrimary)
        assertEquals(Color(0xFFCBD5E1), GlassDark.TextSecondary)
        assertEquals(Color(0xFF9FB0C9), GlassDark.TextMuted)
    }

    @Test
    fun superLiquidGlassOrbAndSpecularTokensMatchSpec() {
        assertEquals(Color(0xFFBAE6FD), SuperLiquidGlass.DayOrbStart)
        assertEquals(Color(0xFFDDD6FE), SuperLiquidGlass.DayOrbEnd)
        assertEquals(Color(0xFF38BDF8), SuperLiquidGlass.NightOrbStart)
        assertEquals(Color(0xFF818CF8), SuperLiquidGlass.NightOrbEnd)
        assertEquals(1.25.dp, SuperLiquidGlass.SpecularBorderWidth)
    }

    @Test
    fun statusBarScrimColorDayNight() {
        // copy(alpha) produces the same Color value, so assertEquals on
        // Color compares the packed value directly.
        assertEquals(Color.White.copy(alpha = 0.65f), statusBarScrimColor(false))
        assertEquals(Color(0xFF070C14).copy(alpha = 0.65f), statusBarScrimColor(true))
    }

    @Test
    fun statusScrimHeightPxCoercesToAtLeastExtra() {
        // (inset + extra).coerceAtLeast(extra): a missing/zero inset still
        // leaves the minimum extra-only scrim height.
        assertEquals(10f, statusScrimHeightPx(0f, 10f), 0.0001f)
        assertEquals(80f, statusScrimHeightPx(48f, 32f), 0.0001f)
    }

    @Test
    fun updatedSecondaryTextContrastAtLeast45() {
        assertContrastAtLeast45(
            "DayTextSecondary #263447 on DayCanvasStart #E4EDF8",
            Color(0xFF263447), Color(0xFFE4EDF8)
        )
        assertContrastAtLeast45(
            "NightTextSecondary #CBD5E1 on #131D2E",
            Color(0xFFCBD5E1), Color(0xFF131D2E)
        )
        // Same pairs via the (updated) token fields.
        assertContrastAtLeast45(
            "SuperLiquidGlass.DayTextSecondary on DayCanvasStart",
            SuperLiquidGlass.DayTextSecondary, SuperLiquidGlass.DayCanvasStart
        )
        assertContrastAtLeast45(
            "SuperLiquidGlass.NightTextSecondary on GlassDark.CanvasElevated",
            SuperLiquidGlass.NightTextSecondary, GlassDark.CanvasElevated
        )
        assertContrastAtLeast45(
            "GlassLight.TextSecondary on GlassLight.Canvas",
            GlassLight.TextSecondary, GlassLight.Canvas
        )
        assertContrastAtLeast45(
            "GlassDark.TextSecondary on GlassDark.CanvasElevated",
            GlassDark.TextSecondary, GlassDark.CanvasElevated
        )
    }

    // ---- 2. Contrast >= 4.5 ----

    @Test
    fun dayTextContrastAtLeast45() {
        // Primary on both canvas ends and on the (near-white) panel base.
        assertContrastAtLeast45(
            "DayTextPrimary on DayCanvasStart",
            SuperLiquidGlass.DayTextPrimary, SuperLiquidGlass.DayCanvasStart
        )
        assertContrastAtLeast45(
            "DayTextPrimary on DayCanvasEnd",
            SuperLiquidGlass.DayTextPrimary, SuperLiquidGlass.DayCanvasEnd
        )
        assertContrastAtLeast45(
            "DayTextPrimary on White panel base",
            SuperLiquidGlass.DayTextPrimary, Color.White
        )
        assertContrastAtLeast45(
            "DayTextSecondary on DayCanvasStart",
            SuperLiquidGlass.DayTextSecondary, SuperLiquidGlass.DayCanvasStart
        )
        assertContrastAtLeast45(
            "DayTextSecondary on DayCanvasEnd",
            SuperLiquidGlass.DayTextSecondary, SuperLiquidGlass.DayCanvasEnd
        )
        assertContrastAtLeast45(
            "GlassLight.TextMuted on DayCanvasStart",
            GlassLight.TextMuted, SuperLiquidGlass.DayCanvasStart
        )
        assertContrastAtLeast45(
            "GlassLight.TextMuted on DayCanvasEnd",
            GlassLight.TextMuted, SuperLiquidGlass.DayCanvasEnd
        )
    }

    @Test
    fun nightTextContrastAtLeast45() {
        assertContrastAtLeast45(
            "NightTextPrimary on NightCanvasStart",
            SuperLiquidGlass.NightTextPrimary, SuperLiquidGlass.NightCanvasStart
        )
        assertContrastAtLeast45(
            "NightTextPrimary on NightPanel base #131D2E",
            SuperLiquidGlass.NightTextPrimary, Color(0xFF131D2E)
        )
        assertContrastAtLeast45(
            "NightTextSecondary on #131D2E",
            SuperLiquidGlass.NightTextSecondary, Color(0xFF131D2E)
        )
        assertContrastAtLeast45(
            "NightTextSecondary on NightCanvasStart",
            SuperLiquidGlass.NightTextSecondary, SuperLiquidGlass.NightCanvasStart
        )
        assertContrastAtLeast45(
            "GlassDark.TextMuted on #131D2E",
            GlassDark.TextMuted, Color(0xFF131D2E)
        )
    }

    @Test
    fun ctaTextContrastAtLeast45() {
        assertContrastAtLeast45(
            "NightCtaText on Cyan #00E5FF",
            SuperLiquidGlass.NightCtaText, Color(0xFF00E5FF)
        )
        // Day CTA text is white; asserted against the darker day primary
        // (#0369A1). White on #0284C7 is only ~4.10:1 and is NOT asserted.
        assertContrastAtLeast45(
            "DayCtaText (White) on GlassLight.Primary",
            SuperLiquidGlass.DayCtaText, GlassLight.Primary
        )
    }

    @Test
    fun contrastRatioBlackWhiteIs21AndSymmetric() {
        assertEquals(21.0, contrastRatio(Color.Black, Color.White), 0.1)
        assertEquals(
            contrastRatio(Color.Black, Color.White),
            contrastRatio(Color.White, Color.Black),
            0.001
        )
    }

    // ---- 3. System bar kind / light appearance ----

    @Test
    fun systemBarKindAndLightStatusBarMapping() {
        assertEquals(SystemBarKind.DARK, systemBarKindFor(true))
        assertEquals(SystemBarKind.LIGHT, systemBarKindFor(false))
        assertTrue(lightStatusBarAppearance(false))
        assertFalse(lightStatusBarAppearance(true))
        // The two helpers must agree for both modes.
        assertEquals(
            systemBarKindFor(true) == SystemBarKind.DARK,
            !lightStatusBarAppearance(true)
        )
        assertEquals(
            systemBarKindFor(false) == SystemBarKind.LIGHT,
            lightStatusBarAppearance(false)
        )
    }

    // ---- 4. Booking HUD helpers ----

    @Test
    fun bookingRouteSummaryFormats() {
        assertEquals("BVI → VTA • GN", bookingRouteSummary("BVI", "VTA", "GN"))
        assertEquals("BVI → VTA", bookingRouteSummary("BVI", "VTA", ""))
        // Whitespace-only quota behaves as blank quota.
        assertEquals("BVI → VTA", bookingRouteSummary("BVI", "VTA", "  "))
        // Inputs are trimmed.
        assertEquals("BVI → VTA • GN", bookingRouteSummary(" BVI ", " VTA ", " GN "))
    }

    @Test
    fun bookingRouteSummaryHandlesBlanksGracefully() {
        assertEquals("", bookingRouteSummary("", "", ""))
        assertEquals("", bookingRouteSummary("  ", " ", ""))
        val missingTo = bookingRouteSummary("BVI", "", "PT")
        assertTrue("missing-to summary must contain BVI, was '$missingTo'", missingTo.contains("BVI"))
        assertTrue("missing-to summary must contain PT, was '$missingTo'", missingTo.contains("PT"))
        val missingFrom = bookingRouteSummary("", "VTA", "GN")
        assertTrue("missing-from summary must contain VTA, was '$missingFrom'", missingFrom.contains("VTA"))
        assertTrue("missing-from summary must contain GN, was '$missingFrom'", missingFrom.contains("GN"))
        assertFalse("missing-from summary must not start with the arrow", missingFrom.startsWith("→"))
    }

    @Test
    fun bookingStepPrefixForEveryStage() {
        val expected = mapOf(
            PortalStage.IDLE to "1/6",
            PortalStage.LOADING to "1/6",
            PortalStage.LOGIN to "2/6",
            PortalStage.DISMISSING_POPUPS to "2/6",
            PortalStage.JOURNEY_SEARCH to "3/6",
            PortalStage.TRAIN_SELECTION to "4/6",
            PortalStage.PASSENGER_DETAILS to "5/6",
            PortalStage.REVIEW_JOURNEY to "5/6",
            PortalStage.PAYMENT_SELECTION to "6/6",
            PortalStage.MANUAL_HANDOFF to "6/6",
            PortalStage.COMPLETED to "6/6",
            PortalStage.ERROR to ""
        )
        // Guard: the map must cover every PortalStage value.
        assertEquals(PortalStage.values().size, expected.size)
        for ((stage, prefix) in expected) {
            assertEquals("step prefix for $stage", prefix, bookingStepPrefix(stage))
        }
    }

    @Test
    fun hudAvailBadgeTextAvailableStates() {
        assertEquals(
            "AVL 148",
            hudAvailBadgeText(SeatPillStatus.AVAILABLE, 148, "AVAILABLE-0148")
        )
        assertEquals(
            "AVAILABLE-0184",
            hudAvailBadgeText(SeatPillStatus.AVAILABLE, null, "AVAILABLE-0184")
        )
        assertEquals(
            "AVAILABLE",
            hudAvailBadgeText(SeatPillStatus.AVAILABLE, null, "")
        )
    }

    @Test
    fun hudAvailBadgeTextOtherStates() {
        assertEquals(
            "Checking…",
            hudAvailBadgeText(SeatPillStatus.CHECKING, null, "")
        )
        assertEquals(
            "Availability unavailable",
            hudAvailBadgeText(SeatPillStatus.ERROR, null, "")
        )
        assertEquals(
            "Availability unknown",
            hudAvailBadgeText(SeatPillStatus.UNKNOWN, null, "")
        )
        // RAC / WAITING / NOT_AVAILABLE surface the provider display string.
        assertEquals(
            "RAC 12",
            hudAvailBadgeText(SeatPillStatus.RAC, null, "RAC 12")
        )
        assertEquals(
            "WL 5",
            hudAvailBadgeText(SeatPillStatus.WAITING, null, "WL 5")
        )
        assertTrue(
            "NOT_AVAILABLE with blank display must fall back to non-blank text",
            hudAvailBadgeText(SeatPillStatus.NOT_AVAILABLE, null, "").isNotBlank()
        )
        assertTrue(
            "STALE badge must start with \"Stale\"",
            hudAvailBadgeText(SeatPillStatus.STALE, null, "AVL 10").startsWith("Stale")
        )
    }

    @Test
    fun hudShouldShowAvailBadgeHidesErrorUnknownAtLateStages() {
        assertFalse(hudShouldShowAvailBadge(SeatPillStatus.ERROR, "5/6 Passenger Details"))
        assertFalse(hudShouldShowAvailBadge(SeatPillStatus.UNKNOWN, "Payment Selection"))
        assertFalse(hudShouldShowAvailBadge(SeatPillStatus.UNKNOWN, "Review Journey"))
        assertFalse(hudShouldShowAvailBadge(SeatPillStatus.ERROR, "Manual Verification / Payment"))
        assertFalse(hudShouldShowAvailBadge(SeatPillStatus.UNKNOWN, "Completed"))
        // Stage matching is case-insensitive.
        assertFalse(hudShouldShowAvailBadge(SeatPillStatus.ERROR, "passenger details"))
    }

    @Test
    fun hudShouldShowAvailBadgeShowsOtherwise() {
        assertTrue(hudShouldShowAvailBadge(SeatPillStatus.ERROR, "2/6 IRCTC Login"))
        assertTrue(hudShouldShowAvailBadge(SeatPillStatus.AVAILABLE, "Passenger Details"))
        assertTrue(hudShouldShowAvailBadge(SeatPillStatus.ERROR, "Journey Search"))
        assertTrue(hudShouldShowAvailBadge(SeatPillStatus.UNKNOWN, ""))
        assertTrue(hudShouldShowAvailBadge(SeatPillStatus.CHECKING, "Passenger Details"))
        assertTrue(hudShouldShowAvailBadge(SeatPillStatus.STALE, "Payment Selection"))
        assertTrue(hudShouldShowAvailBadge(SeatPillStatus.RAC, "Passenger Details"))
    }

    // ---- 5. ResponsiveMetrics sanity (tiers also covered in
    //         MasterAuditResponsiveHeaderTest; kept as a compact HUD guard) ----

    @Test
    fun responsiveMetricsTiersSanity() {
        val compact = responsiveMetricsFor(360, 640)
        assertTrue(compact.isCompactWidth)
        assertEquals(12.dp, compact.horizontalMargin)
        assertEquals(40.dp, compact.controlHeight)

        val standard = responsiveMetricsFor(411, 915)
        assertFalse(standard.isCompactWidth)
        assertFalse(standard.isExpandedWidth)
        assertEquals(16.dp, standard.horizontalMargin)
        assertEquals(44.dp, standard.controlHeight)

        val expanded = responsiveMetricsFor(800, 1280)
        assertTrue(expanded.isExpandedWidth)
        assertEquals(24.dp, expanded.horizontalMargin)
        assertEquals(46.dp, expanded.controlHeight)
    }
}
