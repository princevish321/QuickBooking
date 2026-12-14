package com.quickbooking.app

import com.quickbooking.app.ui.theme.responsiveMetricsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Master-audit guards for two concurrent contracts:
 *  1. responsiveMetricsFor(widthDp, heightDp): compact (<380dp wide),
 *     expanded (>=600dp wide) and compact-height (<700dp tall) tiers,
 *     each with its horizontal margin / card spacing / control height.
 *  2. Unified header: AppNavHost no longer hosts the ClockHeaderRow strip
 *     (shared theme state via modeFlow instead), NavShell defines
 *     HeaderClockCluster, and every top-level screen renders it. The
 *     HomeScreen front card keeps its "Edit" / "Book Now" pills.
 *
 * Assumption (lead to reconcile): the contract pins the dp *values* of
 * horizontalMargin/cardSpacing/controlHeight but not their Kotlin type,
 * so they may be Int or Compose Dp. [assertDpEquals] normalises either
 * representation to its number and pins the values only.
 */
class MasterAuditResponsiveHeaderTest {

    // ---- 1. responsiveMetricsFor ----

    private fun assertDpEquals(expectedDp: Int, actual: Any, label: String) {
        val text = actual.toString().trim()
        val match = Regex("""^-?\d+(?:\.\d+)?""").find(text)
        assertTrue("$label should start with a numeric dp value, was '$text'", match != null)
        assertEquals(label, expectedDp.toDouble(), match!!.value.toDouble(), 0.001)
    }

    @Test
    fun compact360x640UsesCompactTier() {
        val m = responsiveMetricsFor(360, 640)
        assertEquals(360, m.widthDp)
        assertEquals(640, m.heightDp)
        assertTrue("360dp width must be compact", m.isCompactWidth)
        assertFalse("360dp width must not be expanded", m.isExpandedWidth)
        assertTrue("640dp height must be compactHeight", m.isCompactHeight)
        assertDpEquals(12, m.horizontalMargin, "compact horizontalMargin")
        assertDpEquals(8, m.cardSpacing, "compact cardSpacing")
        assertDpEquals(40, m.controlHeight, "compact controlHeight")
    }

    @Test
    fun standard411x915UsesStandardTier() {
        val m = responsiveMetricsFor(411, 915)
        assertEquals(411, m.widthDp)
        assertEquals(915, m.heightDp)
        assertFalse("411dp width must not be compact", m.isCompactWidth)
        assertFalse("411dp width must not be expanded", m.isExpandedWidth)
        assertFalse("915dp height must not be compactHeight", m.isCompactHeight)
        assertDpEquals(16, m.horizontalMargin, "standard horizontalMargin")
        assertDpEquals(12, m.cardSpacing, "standard cardSpacing")
        assertDpEquals(44, m.controlHeight, "standard controlHeight")
    }

    @Test
    fun expanded800x1280UsesExpandedTier() {
        val m = responsiveMetricsFor(800, 1280)
        assertEquals(800, m.widthDp)
        assertEquals(1280, m.heightDp)
        assertFalse("800dp width must not be compact", m.isCompactWidth)
        assertTrue("800dp width must be expanded", m.isExpandedWidth)
        assertFalse("1280dp height must not be compactHeight", m.isCompactHeight)
        assertDpEquals(24, m.horizontalMargin, "expanded horizontalMargin")
        assertDpEquals(12, m.cardSpacing, "expanded cardSpacing")
        assertDpEquals(46, m.controlHeight, "expanded controlHeight")
    }

    @Test
    fun width380IsStandardNotCompact() {
        val m = responsiveMetricsFor(380, 915)
        assertFalse("380dp width is the first standard width, not compact", m.isCompactWidth)
        assertFalse("380dp width must not be expanded", m.isExpandedWidth)
        assertDpEquals(16, m.horizontalMargin, "380dp horizontalMargin")
        assertDpEquals(12, m.cardSpacing, "380dp cardSpacing")
        assertDpEquals(44, m.controlHeight, "380dp controlHeight")
    }

    @Test
    fun width379IsCompact() {
        val m = responsiveMetricsFor(379, 915)
        assertTrue("379dp width must be compact", m.isCompactWidth)
        assertFalse("379dp width must not be expanded", m.isExpandedWidth)
        assertDpEquals(12, m.horizontalMargin, "379dp horizontalMargin")
        assertDpEquals(8, m.cardSpacing, "379dp cardSpacing")
        assertDpEquals(40, m.controlHeight, "379dp controlHeight")
    }

    @Test
    fun width600IsExpanded() {
        val m = responsiveMetricsFor(600, 915)
        assertTrue("600dp width is the first expanded width", m.isExpandedWidth)
        assertFalse("600dp width must not be compact", m.isCompactWidth)
        assertDpEquals(24, m.horizontalMargin, "600dp horizontalMargin")
        assertDpEquals(12, m.cardSpacing, "600dp cardSpacing")
        assertDpEquals(46, m.controlHeight, "600dp controlHeight")
    }

    @Test
    fun width599IsNeitherCompactNorExpanded() {
        val m = responsiveMetricsFor(599, 915)
        assertFalse("599dp width must not be expanded", m.isExpandedWidth)
        assertFalse("599dp width must not be compact", m.isCompactWidth)
        assertDpEquals(16, m.horizontalMargin, "599dp horizontalMargin")
        assertDpEquals(12, m.cardSpacing, "599dp cardSpacing")
        assertDpEquals(44, m.controlHeight, "599dp controlHeight")
    }

    @Test
    fun height700IsNotCompactHeight() {
        val m = responsiveMetricsFor(411, 700)
        assertFalse("700dp height is the first standard height, not compactHeight", m.isCompactHeight)
    }

    @Test
    fun height699IsCompactHeight() {
        val m = responsiveMetricsFor(411, 699)
        assertTrue("699dp height must be compactHeight", m.isCompactHeight)
    }

    @Test
    fun virtualScreen364x797IsCompactWidth() {
        // Virtual display: 810px at 356dpi is ~364dp wide, so it lands in
        // the compact-width tier despite looking like a standard phone.
        val m = responsiveMetricsFor(364, 797)
        assertEquals(364, m.widthDp)
        assertEquals(797, m.heightDp)
        assertTrue("364dp (810px @356dpi virtual screen) must be compactWidth", m.isCompactWidth)
    }

    // ---- 2. Unified header source anchors ----
    // File-read pattern copied from LiveTrainsPillUiTest.loadAvailScreen,
    // generalised over the relative path.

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
    fun appNavHostHasNoClockHeaderRowStripButSharesModeFlow() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/navigation/AppNavHost.kt"
        )
        assertFalse(
            "AppNavHost must not host the ClockHeaderRow strip any more",
            source.contains("ClockHeaderRow(")
        )
        assertTrue(
            "AppNavHost must carry the shared theme state (modeFlow)",
            source.contains("modeFlow")
        )
    }

    @Test
    fun navShellDefinesHeaderClockCluster() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/navigation/NavShell.kt"
        )
        assertTrue(
            "NavShell must define HeaderClockCluster",
            source.contains("fun HeaderClockCluster")
        )
    }

    private fun assertRendersHeaderClockCluster(rel: String, label: String) {
        val source = loadSource(rel)
        assertTrue("$label must render HeaderClockCluster(", source.contains("HeaderClockCluster("))
    }

    @Test
    fun homeScreenRendersHeaderClockCluster() {
        assertRendersHeaderClockCluster(
            "src/main/java/com/quickbooking/app/ui/home/HomeScreen.kt",
            "HomeScreen"
        )
    }

    @Test
    fun slotSettingsScreenRendersHeaderClockCluster() {
        assertRendersHeaderClockCluster(
            "src/main/java/com/quickbooking/app/ui/slots/SlotSettingsScreen.kt",
            "SlotSettingsScreen"
        )
    }

    @Test
    fun availabilityScreenRendersHeaderClockCluster() {
        assertRendersHeaderClockCluster(
            "src/main/java/com/quickbooking/app/ui/availability/AvailabilityScreen.kt",
            "AvailabilityScreen"
        )
    }

    @Test
    fun pnrVaultScreenRendersHeaderClockCluster() {
        assertRendersHeaderClockCluster(
            "src/main/java/com/quickbooking/app/ui/vault/PnrVaultScreen.kt",
            "PnrVaultScreen"
        )
    }

    @Test
    fun backupScreenRendersHeaderClockCluster() {
        assertRendersHeaderClockCluster(
            "src/main/java/com/quickbooking/app/ui/backup/BackupScreen.kt",
            "BackupScreen"
        )
    }

    @Test
    fun formEditorScreenRendersHeaderClockCluster() {
        assertRendersHeaderClockCluster(
            "src/main/java/com/quickbooking/app/ui/profile/FormEditorScreen.kt",
            "FormEditorScreen"
        )
    }

    @Test
    fun homeScreenFrontCardHasEditAndBookNowPills() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/home/HomeScreen.kt"
        )
        assertTrue("HomeScreen front card must keep the \"Edit\" pill", source.contains("\"Edit\""))
        assertTrue(
            "HomeScreen front card must keep the \"Book Now\" pill",
            source.contains("\"Book Now\"")
        )
    }
}
