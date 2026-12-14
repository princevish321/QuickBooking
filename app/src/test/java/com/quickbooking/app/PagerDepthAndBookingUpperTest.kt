package com.quickbooking.app

import com.quickbooking.app.ui.theme.pagerAlphaFor
import com.quickbooking.app.ui.theme.pagerDepthScaleFor
import com.quickbooking.app.ui.theme.pagerParallaxFor
import com.quickbooking.app.ui.webview.bookingRouteSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards for the pager-depth + booking-upper contract:
 *  1. Pure pager helpers in ui.theme.ShapeTokens.kt:
 *     - [pagerDepthScaleFor]: 1f + (0.93f - 1f) * clampedAbs(offset)
 *     - [pagerAlphaFor]: 1f + (0.72f - 1f) * clampedAbs(offset)
 *     - [pagerParallaxFor]: -offset.coerceIn(-1, 1) * 0.05f
 *  2. [bookingRouteSummary] quota normalization: verbose quota labels
 *     ("GENERAL (GN)", "GENERAL", "PREMIUM TATKAL (PT)", "PREMIUM TATKAL")
 *     collapse to their short codes ("GN" / "PT").
 *  3. Source anchors: pager hosts read getOffsetDistanceInPages and feed
 *     pagerDepthScaleFor; BookingWebViewScreen no longer marquees its
 *     clock status line and keeps 8.dp spacers; MainActivity /
 *     SlotActivities re-apply theme system bars from onCreate + onResume.
 */
class PagerDepthAndBookingUpperTest {

    private fun assertFloat(label: String, expected: Float, actual: Float) {
        assertEquals(label, expected, actual, 0.0001f)
    }

    // ---- 1a. pagerDepthScaleFor ----

    @Test
    fun pagerDepthScaleForValues() {
        assertFloat("scale at 0", 1.0f, pagerDepthScaleFor(0f))
        assertFloat("scale at 0.25", 0.9825f, pagerDepthScaleFor(0.25f))
        assertFloat("scale at -0.25", 0.9825f, pagerDepthScaleFor(-0.25f))
        assertFloat("scale at 0.5", 0.965f, pagerDepthScaleFor(0.5f))
        assertFloat("scale at -0.5", 0.965f, pagerDepthScaleFor(-0.5f))
        assertFloat("scale at 1", 0.93f, pagerDepthScaleFor(1f))
        assertFloat("scale at -1", 0.93f, pagerDepthScaleFor(-1f))
    }

    @Test
    fun pagerDepthScaleForClampsBeyondOnePage() {
        assertFloat("scale at 2 must clamp to the 1-page value", 0.93f, pagerDepthScaleFor(2f))
        assertFloat("scale at -2 must clamp to the 1-page value", 0.93f, pagerDepthScaleFor(-2f))
    }

    // ---- 1b. pagerAlphaFor ----

    @Test
    fun pagerAlphaForValues() {
        assertFloat("alpha at 0", 1.0f, pagerAlphaFor(0f))
        assertFloat("alpha at 0.25", 0.93f, pagerAlphaFor(0.25f))
        assertFloat("alpha at -0.25", 0.93f, pagerAlphaFor(-0.25f))
        assertFloat("alpha at 0.5", 0.86f, pagerAlphaFor(0.5f))
        assertFloat("alpha at -0.5", 0.86f, pagerAlphaFor(-0.5f))
        assertFloat("alpha at 1", 0.72f, pagerAlphaFor(1f))
        assertFloat("alpha at -1", 0.72f, pagerAlphaFor(-1f))
    }

    @Test
    fun pagerAlphaForClampsBeyondOnePage() {
        assertFloat("alpha at 2 must clamp to the 1-page value", 0.72f, pagerAlphaFor(2f))
        assertFloat("alpha at -2 must clamp to the 1-page value", 0.72f, pagerAlphaFor(-2f))
    }

    // ---- 1c. pagerParallaxFor ----

    @Test
    fun pagerParallaxForValues() {
        assertFloat("parallax at 0", 0f, pagerParallaxFor(0f))
        assertFloat("parallax at 0.25", -0.0125f, pagerParallaxFor(0.25f))
        assertFloat("parallax at -0.25", 0.0125f, pagerParallaxFor(-0.25f))
        assertFloat("parallax at 0.5", -0.025f, pagerParallaxFor(0.5f))
        assertFloat("parallax at -0.5", 0.025f, pagerParallaxFor(-0.5f))
        assertFloat("parallax at 1", -0.05f, pagerParallaxFor(1f))
        assertFloat("parallax at -1", 0.05f, pagerParallaxFor(-1f))
    }

    @Test
    fun pagerParallaxForClampsBeyondOnePage() {
        assertFloat("parallax at 2 must clamp to the 1-page value", -0.05f, pagerParallaxFor(2f))
        assertFloat("parallax at -2 must clamp to the 1-page value", 0.05f, pagerParallaxFor(-2f))
    }

    // ---- 2. bookingRouteSummary quota normalization ----

    @Test
    fun bookingRouteSummaryNormalizesVerboseGeneralQuota() {
        assertEquals("BVI → VTA • GN", bookingRouteSummary("BVI", "VTA", "GENERAL (GN)"))
        assertEquals("BVI → VTA • GN", bookingRouteSummary("BVI", "VTA", "GENERAL"))
    }

    @Test
    fun bookingRouteSummaryNormalizesVerbosePremiumTatkalQuota() {
        assertEquals("BVI → VTA • PT", bookingRouteSummary("BVI", "VTA", "PREMIUM TATKAL (PT)"))
        assertEquals("BVI → VTA • PT", bookingRouteSummary("BVI", "VTA", "PREMIUM TATKAL"))
    }

    @Test
    fun bookingRouteSummaryShortCodesAndBlankQuotaUnchanged() {
        assertEquals("BVI → VTA • GN", bookingRouteSummary("BVI", "VTA", "GN"))
        assertEquals("BVI → VTA • PT", bookingRouteSummary("BVI", "VTA", "PT"))
        assertEquals("BVI → VTA", bookingRouteSummary("BVI", "VTA", ""))
        assertEquals("BVI → VTA", bookingRouteSummary("BVI", "VTA", "  "))
    }

    // ---- 3. Source anchors ----
    // loadSource replicated exactly from MasterAuditPagerCockpitTest.

    private fun loadSource(rel: String): String {
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$rel")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate $rel for test")
    }

    private fun occurrenceCount(source: String, needle: String): Int =
        source.split(needle).size - 1

    @Test
    fun appNavHostPagerUsesOffsetDistanceAndDepthScale() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/navigation/AppNavHost.kt"
        )
        assertTrue(
            "AppNavHost pager must read getOffsetDistanceInPages",
            source.contains("getOffsetDistanceInPages")
        )
        assertTrue(
            "AppNavHost pager must apply pagerDepthScaleFor",
            source.contains("pagerDepthScaleFor")
        )
    }

    @Test
    fun formEditorPagerUsesOffsetDistanceAndDepthScale() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/profile/FormEditorScreen.kt"
        )
        assertTrue(
            "FormEditorScreen pager must read getOffsetDistanceInPages",
            source.contains("getOffsetDistanceInPages")
        )
        assertTrue(
            "FormEditorScreen pager must apply pagerDepthScaleFor",
            source.contains("pagerDepthScaleFor")
        )
    }

    @Test
    fun bookingWebViewScreenHasNoBasicMarquee() {
        // The only .basicMarquee() usage in this file was the LiveClock
        // status line (statusLine Text); it must be gone. Legit marquee
        // usages in other files (slots bars) are out of scope here.
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        )
        assertFalse(
            "BookingWebViewScreen must not use .basicMarquee() (LiveClock marquee removal)",
            source.contains(".basicMarquee()")
        )
    }

    @Test
    fun bookingWebViewScreenHasAtLeastTwo8DpSpacers() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        )
        val count = occurrenceCount(
            source, "Spacer(modifier = Modifier.height(8.dp))"
        )
        assertTrue(
            "BookingWebViewScreen must contain Spacer(height(8.dp)) at least twice " +
                "(top gap + header/HUD gap), found $count",
            count >= 2
        )
    }

    @Test
    fun mainActivityAppliesThemeSystemBarsInOnCreateAndOnResume() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/MainActivity.kt"
        )
        // Count call sites (with "(") so the import line is not counted:
        // onCreate + onResume must both apply the theme system bars.
        val calls = occurrenceCount(source, "applyThemeSystemBars(")
        assertTrue(
            "MainActivity must call applyThemeSystemBars at least twice " +
                "(onCreate + onResume), found $calls call(s)",
            calls >= 2
        )
    }

    @Test
    fun slotActivitiesApplyThemeSystemBarsAtLeastTwice() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/slots/SlotActivities.kt"
        )
        val calls = occurrenceCount(source, "applyThemeSystemBars(")
        assertTrue(
            "SlotActivities must call applyThemeSystemBars at least twice " +
                "(onCreate + onResume), found $calls call(s)",
            calls >= 2
        )
    }
}
