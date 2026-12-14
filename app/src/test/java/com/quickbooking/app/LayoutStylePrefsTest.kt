package com.quickbooking.app

import com.quickbooking.app.ui.theme.LayoutPrefs
import com.quickbooking.app.ui.theme.LayoutStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JUnit + source-anchor coverage for the persistent LayoutStyle core
 * (no Android runtime: the suite has no SharedPreferences fake or Robolectric,
 * so the persistence round-trip is pinned by source anchors on LayoutPrefs
 * instead of a fake Context).
 *
 * 1. [LayoutStyle.fromKey] / [LayoutStyle.fromName] fallbacks and exact
 *    keys/labels/subtitles.
 * 2. [LayoutPrefs] mirrored contract: "qb_layout" / "layout_style", flow
 *    defaulting to AURORA_GLASS.
 * 3. Wiring anchors: Theme provides LocalLayoutStyle, AppNavHost collects
 *    layoutFlow and passes it to QuickBookingTheme, QuickBookingApp inits
 *    LayoutPrefs next to ThemePrefs, BackupScreen selector, NavShell
 *    compact clock + sliding bottom-bar indicator.
 */
class LayoutStylePrefsTest {

    // ---- 1. LayoutStyle enum ----

    @Test
    fun entries_exactKeysLabelsSubtitlesInOrder() {
        assertEquals(4, LayoutStyle.entries.size)
        assertEquals(LayoutStyle.AURORA_GLASS, LayoutStyle.entries[0])
        assertEquals(LayoutStyle.BENTO_EXPRESS, LayoutStyle.entries[1])
        assertEquals(LayoutStyle.COCKPIT_PRO, LayoutStyle.entries[2])
        assertEquals(LayoutStyle.RAIL_PASS, LayoutStyle.entries[3])

        assertEquals("aurora_glass", LayoutStyle.AURORA_GLASS.key)
        assertEquals("Aurora Glass", LayoutStyle.AURORA_GLASS.label)
        assertEquals(
            "Elevated Super Liquid Glass with soft depth",
            LayoutStyle.AURORA_GLASS.subtitle
        )

        assertEquals("bento_express", LayoutStyle.BENTO_EXPRESS.key)
        assertEquals("Bento Express", LayoutStyle.BENTO_EXPRESS.label)
        assertEquals("2-column hero + 2x2 quick tools grid", LayoutStyle.BENTO_EXPRESS.subtitle)

        assertEquals("cockpit_pro", LayoutStyle.COCKPIT_PRO.key)
        assertEquals("Cockpit Pro", LayoutStyle.COCKPIT_PRO.label)
        assertEquals(
            "High-contrast telemetry strip for T1–T4 slots",
            LayoutStyle.COCKPIT_PRO.subtitle
        )

        assertEquals("rail_pass", LayoutStyle.RAIL_PASS.key)
        assertEquals("RailPass", LayoutStyle.RAIL_PASS.label)
        assertEquals(
            "Boarding-pass ticket cards with perforated stubs",
            LayoutStyle.RAIL_PASS.subtitle
        )
    }

    @Test
    fun fromKey_roundTripsEveryKey() {
        for (style in LayoutStyle.entries) {
            assertEquals(style, LayoutStyle.fromKey(style.key))
        }
    }

    @Test
    fun fromKey_unknownNullBlankFallBackToAuroraGlass() {
        assertEquals(LayoutStyle.AURORA_GLASS, LayoutStyle.fromKey(null))
        assertEquals(LayoutStyle.AURORA_GLASS, LayoutStyle.fromKey(""))
        assertEquals(LayoutStyle.AURORA_GLASS, LayoutStyle.fromKey("nope"))
        assertEquals(LayoutStyle.AURORA_GLASS, LayoutStyle.fromKey("AURORA_GLASS"))
    }

    @Test
    fun fromName_matchesEnumNameCaseInsensitivelyWithFallback() {
        assertEquals(LayoutStyle.BENTO_EXPRESS, LayoutStyle.fromName("BENTO_EXPRESS"))
        assertEquals(LayoutStyle.COCKPIT_PRO, LayoutStyle.fromName("cockpit_pro"))
        assertEquals(LayoutStyle.RAIL_PASS, LayoutStyle.fromName("Rail_Pass"))
        assertEquals(LayoutStyle.AURORA_GLASS, LayoutStyle.fromName(null))
        assertEquals(LayoutStyle.AURORA_GLASS, LayoutStyle.fromName("unknown"))
    }

    // ---- 2. LayoutPrefs defaults ----

    @Test
    fun layoutFlow_defaultsToAuroraGlass() {
        assertEquals(LayoutStyle.AURORA_GLASS, LayoutPrefs.layoutFlow.value)
    }

    // ---- 3. Source anchors (pattern from MasterAuditResponsiveHeaderTest) ----

    private fun loadSource(rel: String): String {
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$rel")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate $rel for test")
    }

    private fun mainSource(rel: String): String = loadSource(
        "src/main/java/com/quickbooking/app/$rel"
    )

    @Test
    fun layoutPrefsSource_pinsPrefsNameKeyAndSaveContract() {
        val source = mainSource("ui/theme/LayoutPrefs.kt")
        assertTrue(source.contains("\"qb_layout\""))
        assertTrue(source.contains("\"layout_style\""))
        assertTrue(source.contains("MutableStateFlow(LayoutStyle.AURORA_GLASS)"))
        assertTrue(source.contains("fun initFromPrefs(context: Context)"))
        assertTrue(source.contains("LayoutStyle.fromKey(raw)"))
        assertTrue(source.contains(".putString(KEY, style.key)"))
        assertTrue(source.contains("_layoutFlow.value = style"))
    }

    @Test
    fun themeSource_providesLocalLayoutStyleWithAuroraDefault() {
        val source = mainSource("ui/theme/Theme.kt")
        assertTrue(
            source.contains(
                "val LocalLayoutStyle = staticCompositionLocalOf { LayoutStyle.AURORA_GLASS }"
            )
        )
        assertTrue(
            source.contains("layoutStyle: LayoutStyle = LayoutStyle.AURORA_GLASS")
        )
        assertTrue(source.contains("LocalLayoutStyle provides layoutStyle"))
    }

    @Test
    fun appNavHost_collectsLayoutFlowAndPassesToQuickBookingTheme() {
        val source = mainSource("navigation/AppNavHost.kt")
        assertTrue(source.contains("LayoutPrefs.layoutFlow.collectAsState()"))
        assertTrue(
            source.contains("QuickBookingTheme(mode = themeMode, layoutStyle = layoutStyle)")
        )
        assertTrue(source.contains("LayoutPrefs.initFromPrefs(context)"))
    }

    @Test
    fun quickBookingApp_initsLayoutPrefsNextToThemePrefs() {
        val source = mainSource("QuickBookingApp.kt")
        val themeIdx = source.indexOf("ThemePrefs.initFromPrefs(this)")
        val layoutIdx = source.indexOf("LayoutPrefs.initFromPrefs(this)")
        assertTrue("ThemePrefs.initFromPrefs(this) must be present", themeIdx >= 0)
        assertTrue("LayoutPrefs.initFromPrefs(this) must be present", layoutIdx >= 0)
        assertTrue(
            "LayoutPrefs.initFromPrefs(this) must sit right after ThemePrefs",
            layoutIdx > themeIdx && layoutIdx - themeIdx < 80
        )
    }

    @Test
    fun backupScreen_appearanceCardHasLayoutStyleSelector() {
        val source = mainSource("ui/backup/BackupScreen.kt")
        assertTrue(source.contains("\"Layout Style\""))
        assertTrue(source.contains("LayoutStyle.entries"))
        assertTrue(source.contains("style.label"))
        assertTrue(source.contains("style.subtitle"))
        assertTrue(source.contains("LayoutPrefs.layoutFlow.collectAsState()"))
        assertTrue(source.contains("LayoutPrefs.save(context, style)"))
    }

    @Test
    fun navShell_compactClockAndSlidingIndicator() {
        val source = mainSource("navigation/NavShell.kt")
        // Compact-width truncation safety in HeaderClockCluster.
        assertTrue(source.contains("rememberResponsiveMetrics()"))
        assertTrue(source.contains("metrics.isCompactWidth"))
        assertTrue(source.contains("TextOverflow.Ellipsis"))
        // Sliding bottom-bar indicator over the five preserved tabs.
        assertTrue(source.contains("BoxWithConstraints"))
        assertTrue(source.contains("animateDpAsState"))
        assertTrue(source.contains("spring(dampingRatio = 0.8f)"))
        assertTrue(source.contains("tabWidth * selectedIndex"))
        for (label in listOf("\"Book\"", "\"Slots\"", "\"Trains\"", "\"Vault\"", "\"Settings\"")) {
            assertTrue("NavShell must keep tab $label", source.contains(label))
        }
        assertTrue(source.contains("BouncyIcon"))
    }

    @Test
    fun changedFiles_haveNoBlurOrRenderEffect() {
        val files = listOf(
            "ui/theme/LayoutStyle.kt",
            "ui/theme/LayoutPrefs.kt",
            "ui/theme/Theme.kt",
            "navigation/AppNavHost.kt",
            "navigation/NavShell.kt",
            "ui/backup/BackupScreen.kt",
            "QuickBookingApp.kt"
        )
        for (rel in files) {
            val source = mainSource(rel)
            assertFalse("$rel must not use Modifier.blur", source.contains(".blur("))
            assertFalse("$rel must not use RenderEffect", source.contains("RenderEffect"))
        }
    }
}
