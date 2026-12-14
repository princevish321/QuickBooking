package com.quickbooking.app

import com.quickbooking.app.ui.slots.SlotLabelFormatter
import com.quickbooking.app.ui.slots.SlotLabelMode
import com.quickbooking.app.ui.slots.SlotNetworkOrchestrator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards for the ID-Label slot-header update (spec round "user-ID labels"):
 *  1. SlotLabelFormatter (pure): bound + non-blank IRCTC User ID +
 *     ID_LABEL -> the user ID replaces "T1"/"T2" on every surface; unbound /
 *     blank-ID slots keep "T3"/"T4" in BOTH modes; SLOT_NUMBER reproduces
 *     the legacy wording exactly ("T1 • test", "T1 • Active", "T3").
 *  2. tileLine dedupe: identity == secondary renders once; subtitlePrefix
 *     emits "@<id>" only in ID_LABEL for a bound slot with a distinct id.
 *  3. SlotNetworkOrchestrator.tileIdentityText keeps its legacy 3-arg
 *     behaviour (default SLOT_NUMBER + null ID) and delegates the new
 *     optional irctcUserId/mode params to the formatter.
 *  4. Source anchors: the four surfaces actually call the formatter
 *     (grid tile header, Slots launcher card, checklist rows, expanded
 *     subtitle), SlotLabelPrefs defaults to ID_LABEL, BookingUiState
 *     carries irctcUserId, and the grid header keeps its scrollable pill
 *     cluster with an end spacer (no mid-word right-edge clip).
 *
 * Load-source helper replicated from GridCloseAndBindTest.
 */
class SlotLabelFormatterTest {

    private fun loadSource(rel: String): String {
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$rel")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate $rel for test")
    }

    private fun gridSource(): String = loadSource(
        "src/main/java/com/quickbooking/app/ui/slots/MultiSlotGridActivity.kt"
    )

    private fun slotsSource(): String = loadSource(
        "src/main/java/com/quickbooking/app/ui/slots/SlotSettingsScreen.kt"
    )

    private fun bookingSource(): String = loadSource(
        "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
    )

    /** Source window starting at [anchor]; fails loudly when absent. */
    private fun segmentAfter(source: String, anchor: String, length: Int): String {
        val idx = source.indexOf(anchor)
        assertTrue("source must contain anchor '$anchor'", idx >= 0)
        return source.substring(idx, minOf(source.length, idx + length))
    }

    /** Whitespace-insensitive view so arg-list spacing style cannot flake. */
    private fun compact(s: String): String = s.replace(Regex("\\s+"), "")

    // ---- 1. identityLabel ----

    @Test
    fun identityLabelShowsBoundIrctcUserIdInIdLabelMode() {
        assertEquals(
            "Mahavir095",
            SlotLabelFormatter.identityLabel(
                slot = 1, irctcUserId = "Mahavir095",
                bound = true, mode = SlotLabelMode.ID_LABEL
            )
        )
        // Trimmed, not re-formatted.
        assertEquals(
            "raj",
            SlotLabelFormatter.identityLabel(
                slot = 2, irctcUserId = "  raj  ",
                bound = true, mode = SlotLabelMode.ID_LABEL
            )
        )
    }

    @Test
    fun identityLabelKeepsSlotNumberWhenUnboundOrBlankId() {
        // Unbound: "T3"/"T4" fallback in BOTH modes.
        assertEquals(
            "T3",
            SlotLabelFormatter.identityLabel(
                slot = 3, irctcUserId = "ghost",
                bound = false, mode = SlotLabelMode.ID_LABEL
            )
        )
        assertEquals(
            "T4",
            SlotLabelFormatter.identityLabel(
                slot = 4, irctcUserId = null,
                bound = false, mode = SlotLabelMode.SLOT_NUMBER
            )
        )
        // Bound but blank/whitespace ID: slot number in ID_LABEL mode too.
        assertEquals(
            "T1",
            SlotLabelFormatter.identityLabel(
                slot = 1, irctcUserId = "   ",
                bound = true, mode = SlotLabelMode.ID_LABEL
            )
        )
        assertEquals(
            "T2",
            SlotLabelFormatter.identityLabel(
                slot = 2, irctcUserId = null,
                bound = true, mode = SlotLabelMode.ID_LABEL
            )
        )
    }

    @Test
    fun identityLabelSlotNumberModeAlwaysShowsSlotNumber() {
        assertEquals(
            "T1",
            SlotLabelFormatter.identityLabel(
                slot = 1, irctcUserId = "Mahavir095",
                bound = true, mode = SlotLabelMode.SLOT_NUMBER
            )
        )
    }

    // ---- 2. tileLine ----

    @Test
    fun tileLineIdLabelShowsUserIdDotFormName() {
        // Spec example: "[● irctc_user_id • test]" tile header.
        assertEquals(
            "Mahavir095 • test",
            SlotLabelFormatter.tileLine(
                slot = 1, irctcUserId = "Mahavir095",
                secondary = "test", bound = true, mode = SlotLabelMode.ID_LABEL
            )
        )
    }

    @Test
    fun tileLineSlotNumberModeKeepsLegacyWording() {
        assertEquals(
            "T1 • test",
            SlotLabelFormatter.tileLine(
                slot = 1, irctcUserId = "Mahavir095",
                secondary = "test", bound = true, mode = SlotLabelMode.SLOT_NUMBER
            )
        )
        assertEquals(
            "T1 • Active",
            SlotLabelFormatter.tileLine(
                slot = 1, irctcUserId = "", secondary = "",
                bound = true, mode = SlotLabelMode.SLOT_NUMBER
            )
        )
        // Unbound slots never grow a "• …" tail.
        assertEquals(
            "T3",
            SlotLabelFormatter.tileLine(
                slot = 3, irctcUserId = null, secondary = "",
                bound = false, mode = SlotLabelMode.SLOT_NUMBER
            )
        )
        assertEquals(
            "T3",
            SlotLabelFormatter.tileLine(
                slot = 3, irctcUserId = null, secondary = "",
                bound = false, mode = SlotLabelMode.ID_LABEL
            )
        )
    }

    @Test
    fun tileLineDedupesWhenUserIdEqualsFormName() {
        // username == form name: render the identity once, no "x • x".
        assertEquals(
            "test",
            SlotLabelFormatter.tileLine(
                slot = 1, irctcUserId = "test",
                secondary = "test", bound = true, mode = SlotLabelMode.ID_LABEL
            )
        )
        assertEquals(
            "Mahavir095",
            SlotLabelFormatter.tileLine(
                slot = 1, irctcUserId = "Mahavir095",
                secondary = "  ", bound = true, mode = SlotLabelMode.ID_LABEL
            )
        )
    }

    // ---- 2b. subtitlePrefix ----

    @Test
    fun subtitlePrefixAtIdOnlyForBoundDistinctIdInIdLabelMode() {
        // Spec example: "@irctc_user_id • test • BSB → TNA • TQ".
        assertEquals(
            "@Mahavir095",
            SlotLabelFormatter.subtitlePrefix(
                irctcUserId = "Mahavir095", bound = true,
                mode = SlotLabelMode.ID_LABEL, formName = "test"
            )
        )
        // Slot # mode: legacy subtitle (caller keeps formName + route).
        assertEquals(
            "",
            SlotLabelFormatter.subtitlePrefix(
                irctcUserId = "Mahavir095", bound = true,
                mode = SlotLabelMode.SLOT_NUMBER, formName = "test"
            )
        )
        // Unbound / blank id: no prefix.
        assertEquals(
            "",
            SlotLabelFormatter.subtitlePrefix(
                irctcUserId = "Mahavir095", bound = false,
                mode = SlotLabelMode.ID_LABEL, formName = "test"
            )
        )
        assertEquals(
            "",
            SlotLabelFormatter.subtitlePrefix(
                irctcUserId = "  ", bound = true,
                mode = SlotLabelMode.ID_LABEL, formName = "test"
            )
        )
        // id == form name: drop the duplicate prefix.
        assertEquals(
            "",
            SlotLabelFormatter.subtitlePrefix(
                irctcUserId = "test", bound = true,
                mode = SlotLabelMode.ID_LABEL, formName = "test"
            )
        )
    }

    // ---- 3. orchestrator delegation ----

    @Test
    fun tileIdentityTextLegacyThreeArgBehaviourUnchanged() {
        assertEquals(
            "T1 • test",
            SlotNetworkOrchestrator.tileIdentityText(1, "test", true)
        )
        assertEquals(
            "T1 • Active",
            SlotNetworkOrchestrator.tileIdentityText(1, "", true)
        )
        assertEquals(
            "T3",
            SlotNetworkOrchestrator.tileIdentityText(3, "", false)
        )
        assertEquals(
            "T2 • raj",
            SlotNetworkOrchestrator.tileIdentityText(2, "  raj  ", true)
        )
    }

    @Test
    fun tileIdentityTextDelegatesNewIdLabelParams() {
        assertEquals(
            "Mahavir095 • test",
            SlotNetworkOrchestrator.tileIdentityText(
                1, "test", true, "Mahavir095", SlotLabelMode.ID_LABEL
            )
        )
        // Null ID falls back to the slot number even in ID_LABEL mode.
        assertEquals(
            "T4 • test",
            SlotNetworkOrchestrator.tileIdentityText(
                4, "test", true, null, SlotLabelMode.ID_LABEL
            )
        )
    }

    // ---- 4. surface wiring (source anchors) ----

    @Test
    fun gridTileHeaderPassesIrctcUserIdAndLabelMode() {
        val segment = compact(segmentAfter(gridSource(), "tileIdentityText(", 400))
        assertTrue(
            "grid tile header must pass card.irctcUserId",
            segment.contains("card.irctcUserId")
        )
        assertTrue(
            "grid tile header must pass the collected labelMode",
            segment.contains("labelMode")
        )
        assertTrue(
            "grid must collect SlotLabelPrefs.modeFlow",
            compact(gridSource()).contains("SlotLabelPrefs.modeFlow.collectAsState()")
        )
    }

    @Test
    fun gridHeaderKeepsToggleAndEndSpacerForNoRightEdgeClip() {
        val source = gridSource()
        assertTrue(
            "grid header must offer the ID Label / Slot # toggle",
            source.contains("\"ID Label\"") && source.contains("\"Slot #\"")
        )
        val scrollIdx = source.indexOf("horizontalScroll(rememberScrollState())")
        assertTrue("grid header must scroll horizontally", scrollIdx >= 0)
        // End padding inside the scrollable cluster after the last pill.
        val spacerIdx = source.indexOf("Spacer(modifier = Modifier.width(10.dp))")
        assertTrue(
            "scrollable pill cluster must end with breathing-room padding",
            spacerIdx > scrollIdx
        )
    }

    @Test
    fun slotsScreenUsesIdentityLabelForLauncherAndChecklist() {
        val source = slotsSource()
        assertTrue(
            "Slots launcher card + picker rows must use SlotLabelFormatter.identityLabel (both call sites)",
            compact(slotsSource()).split("SlotLabelFormatter.identityLabel(").size - 1 >= 2
        )
        assertTrue(
            "Open-in-Slot picker rows must use identityLabel",
            compact(segmentAfter(source, "SlotPickerRow(", 1200))
                .contains("slotLabel=")
        )
        assertTrue(
            "checklist rows must follow SlotLabelPrefs.modeFlow",
            compact(source).contains("SlotLabelPrefs.modeFlow.collectAsState()")
        )
        assertTrue(
            "checklist selected rows show the IRCTC User ID pill in ID mode",
            source.contains("showUserIdPill")
        )
    }

    @Test
    fun expandedSubtitlePrefixWiredThroughLiveClock() {
        val source = bookingSource()
        assertTrue(
            "BookingUiState must expose irctcUserId",
            loadSource("src/main/java/com/quickbooking/app/ui/webview/WebLog.kt")
                .contains("val irctcUserId: String = \"\"")
        )
        val segment = compact(segmentAfter(source, "fun LiveClock", 900))
        assertTrue(
            "LiveClock must accept an identityPrefix",
            segment.contains("identityPrefix:String=\"\"")
        )
        assertTrue(
            "statusLine must lead with the identityPrefix when present",
            compact(segmentAfter(source, "val statusLine = buildString", 600))
                .contains("if(identityPrefix.isNotBlank())append(identityPrefix)")
        )
        assertTrue(
            "the LiveClock call site must pass SlotLabelFormatter.subtitlePrefix",
            compact(source).contains("identityPrefix=SlotLabelFormatter.subtitlePrefix(")
        )
    }

    @Test
    fun slotLabelPrefsDefaultsToIdLabel() {
        val prefs = loadSource(
            "src/main/java/com/quickbooking/app/ui/slots/SlotLabelPrefs.kt"
        )
        assertTrue(
            "SlotLabelPrefs must default to ID_LABEL when nothing saved",
            compact(prefs).contains("?:SlotLabelMode.ID_LABEL")
        )
        assertTrue(
            "SlotLabelPrefs must seed the shared flow with ID_LABEL",
            compact(prefs).contains("MutableStateFlow(SlotLabelMode.ID_LABEL)")
        )
        // The toggle must persist a choice (commit) and update the flow.
        assertTrue("save() must persist the mode", prefs.contains(".commit()"))
        // Init is wired where ThemePrefs is (main + slot processes).
        val nav = loadSource("src/main/java/com/quickbooking/app/navigation/NavShell.kt")
        assertTrue(
            "NavShell must init SlotLabelPrefs alongside ThemePrefs",
            nav.contains("SlotLabelPrefs.initFromPrefs(context)")
        )
        val slotActs = loadSource(
            "src/main/java/com/quickbooking/app/ui/slots/SlotActivities.kt"
        )
        assertTrue(
            "slot processes must refresh the label mode on resume",
            slotActs.contains("SlotLabelPrefs.refreshFromPrefs(this)")
        )
    }

    @Test
    fun emptyTilesKeepSlotNumberFallbackInBothModes() {
        // Empty tile text is mode-invariant: "T3 • Empty" + "+ Bind Form".
        // Anchor on the formatter call (first occurrence = the empty-tile
        // Text; line 619's dead `title` still uses the literal "T$slot").
        val segment = compact(segmentAfter(gridSource(), "SlotLabelFormatter.slotNumberLabel(card.slot)", 600))
        assertTrue(
            "empty tile must render the slot number (formatter slotNumberLabel)",
            segment.contains("SlotLabelFormatter.slotNumberLabel(card.slot)")
        )
        assertTrue(
            "empty tile must keep the + Bind Form action",
            segment.contains("+BindForm")
        )
        assertFalse(
            "empty tile must never show a user-ID label",
            segment.contains("irctcUserId")
        )
    }
}
