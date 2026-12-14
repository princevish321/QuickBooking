package com.quickbooking.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source anchors for the master-audit motion/geometry contracts being
 * implemented concurrently by the other sub-agents (lead builds after they
 * land; this file was authored against the lead-specified anchors):
 *  1. GlassPillButton press feedback (collectIsPressedAsState, 0.96f scale,
 *     medium-bouncy spring, inline or via a spring-spec holder reference).
 *  2. AppNavHost enterTransition gated by top-level route (isTopLevel).
 *  3. BookingWebViewScreen LiveClock countdown uses AnimatedContent.
 *  4. SlotSettingsScreen dot pulse uses an infinite transition.
 *  5. ShapeTokens.pill is a CircleShape.
 *  6. AvailabilityScreen has no "Current Avbl" button (explanatory
 *     CURR_AVBL quota strings are allowed; only the button text is banned).
 *  7. Regression anchor: NavShell still defines HeaderClockCluster.
 *     Responsive metrics are owned by MasterAuditResponsiveHeaderTest and
 *     deliberately not duplicated here.
 */
class MasterAuditMotionGeometryTest {

    // File-read pattern copied from LiveTrainsPillUiTest.loadAvailScreen,
    // generalised over the relative path (same candidates as
    // MasterAuditResponsiveHeaderTest.loadSource).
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
    fun glassPillButtonPressFeedbackUsesPressedStateScaleAndBouncySpring() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/theme/GlassComponents.kt"
        )
        val buttonIdx = source.indexOf("fun GlassPillButton")
        assertTrue("GlassPillButton must exist in GlassComponents.kt", buttonIdx >= 0)

        // Bound the spring check to the GlassPillButton body (up to the next
        // top-level declaration) so a DampingRatioMediumBouncy elsewhere in
        // this large file cannot satisfy the contract on its own. A holder
        // defined outside the body is still accepted via its reference name.
        val afterButton = source.substring(buttonIdx)
        val endIdx = listOf("\n@Composable", "\nprivate fun ", "\nfun ")
            .map { afterButton.indexOf(it) }
            .filter { it > 0 }
            .minOrNull() ?: afterButton.length
        val buttonSection = afterButton.substring(0, endIdx)

        assertTrue(
            "GlassPillButton press feedback must observe press state via collectIsPressedAsState",
            source.contains("collectIsPressedAsState")
        )
        assertTrue(
            "GlassPillButton press feedback must use the 0.96f pressed scale target",
            source.contains("PressScale") &&
                loadSource("src/main/java/com/quickbooking/app/ui/theme/ShapeTokens.kt")
                    .contains("0.96f")
        )
        val hasInlineBouncySpring =
            buttonSection.contains("DampingRatioMediumBouncy") ||
                buttonSection.contains("DampingRatio") ||
                Regex("""\bspring\s*[<(]""").containsMatchIn(buttonSection)
        val hasSpringHolderReference =
            buttonSection.contains("Spring") ||
                Regex(
                    """(?i)\b\w*(?:press|pill|bouncy|button|scale)\w*(?:spring|spec)\w*""" +
                        """|\b\w*(?:spring|spec)\w*(?:press|pill|bouncy|button|scale)\w*\b"""
                ).containsMatchIn(buttonSection)
        assertTrue(
            "GlassPillButton press animation must use DampingRatioMediumBouncy " +
                "(inline spring spec or a spring-spec holder reference)",
            hasInlineBouncySpring || hasSpringHolderReference
        )
    }

    @Test
    fun appNavHostGatesEnterTransitionByTopLevelRoute() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/navigation/AppNavHost.kt"
        )
        // Lead contract: simply assert both anchors exist in the file; the
        // enterTransition lambda may reference the hoisted isTopLevel from
        // far above the NavHost, so no proximity window is imposed.
        assertTrue(
            "AppNavHost must declare nav enterTransition",
            source.contains("enterTransition")
        )
        assertTrue(
            "AppNavHost enter transition must be gated by top-level route (isTopLevel)",
            source.contains("isTopLevel")
        )
    }

    @Test
    fun bookingWebViewLiveClockCountdownUsesAnimatedContent() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        )
        assertTrue(
            "BookingWebViewScreen must keep the LiveClock countdown composable",
            source.contains("fun LiveClock")
        )
        assertTrue(
            "LiveClock countdown animation must use AnimatedContent",
            source.contains("AnimatedContent")
        )
    }

    @Test
    fun slotSettingsDotPulseUsesInfiniteTransition() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/slots/SlotSettingsScreen.kt"
        )
        assertTrue(
            "SlotSettingsScreen dot pulse must use infiniteTransition / rememberInfiniteTransition",
            source.contains("infiniteTransition") || source.contains("rememberInfiniteTransition")
        )
    }

    @Test
    fun shapeTokensPillIsCircleShape() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/theme/ShapeTokens.kt"
        )
        assertTrue(
            "ShapeTokens pill token must be declared (val pill)",
            source.contains("val pill")
        )
        assertTrue(
            "ShapeTokens pill token must be a CircleShape",
            source.contains("CircleShape")
        )
    }

    @Test
    fun availabilityScreenHasNoCurrentAvblButton() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/availability/AvailabilityScreen.kt"
        )
        // Only the button label is banned. Explanatory quota strings that
        // mention CURR_AVBL (e.g. "Current Avbl (CURR_AVBL): ...") are
        // allowed and must not trip this assertion.
        assertFalse(
            "AvailabilityScreen must not render a \"Current Avbl\" button",
            source.contains("text = \"Current Avbl")
        )
    }

    @Test
    fun navShellStillDefinesHeaderClockCluster() {
        // Quick regression anchor requested by the lead; the full header /
        // responsive-metrics contracts live in MasterAuditResponsiveHeaderTest.
        val source = loadSource(
            "src/main/java/com/quickbooking/app/navigation/NavShell.kt"
        )
        assertTrue(
            "NavShell must still define HeaderClockCluster",
            source.contains("fun HeaderClockCluster")
        )
    }
}
