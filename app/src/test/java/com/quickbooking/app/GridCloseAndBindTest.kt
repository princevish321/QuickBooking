package com.quickbooking.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards for the grid close-and-bind contract:
 *  1. MultiSlotGridViewModel.markClosing(slot): stamps closedAt[slot], writes
 *     the "close" command file, unbinds via
 *     slotConfigs.save(cfg.copy(formId = "", formName = "")), calls
 *     SlotStatusBus.clear(appContext, slot), immediately copies the card to
 *     (closing=false, bound=false, formName="", ipIssue=""), then refresh().
 *  2. isClosing(slot) reworked: in-memory closedAt only,
 *     `System.currentTimeMillis() - at < 10_000L` — NO file.exists/readText
 *     check against the close-command file.
 *  3. VM adds savedForms() = profiles.profiles.value and
 *     bindAndLaunch(slot, profile) { closedAt.remove(slot);
 *     slotConfigs.bindForm(...); SlotLaunch.intent(...,
 *     staggerMs=0, preWarm=false); refresh() }.
 *  4. SlotActivities close poller: before finish() it calls
 *     SlotStatusBus.clear(this@BookingSlotActivityBase, slotIndex).
 *  5. Grid header: inner Row with
 *     Modifier.horizontalScroll(rememberScrollState()) containing the pills
 *     after the fixed back arrow; the isolated-status Text no longer carries
 *     weight(1f, fill = false).
 *  6. Bind sheet: ModalBottomSheet in MultiSlotGridScreen, bindTargetSlot
 *     state, sheet title "Bind a form to T…".
 *
 * Pure-logic note: neither SlotNetworkOrchestrator nor GridCardUi gained a
 * pure close-state helper this round (checked both production files — the
 * "Closing…" footer text remains inline composable logic in
 * MultiSlotGridActivity, not a GridCardUi derivation), so there is no new
 * pure helper to unit-test here; the close state is pinned by the scoped
 * source anchors above instead. Load-source helper replicated from
 * MasterAuditPagerCockpitTest.
 */
class GridCloseAndBindTest {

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

    /** Source window starting at [anchor]; fails loudly when absent. */
    private fun segmentAfter(source: String, anchor: String, length: Int): String {
        val idx = source.indexOf(anchor)
        assertTrue("source must contain anchor '$anchor'", idx >= 0)
        return source.substring(idx, minOf(source.length, idx + length))
    }

    /** Whitespace-insensitive view so arg-list spacing style cannot flake. */
    private fun compact(s: String): String = s.replace(Regex("\\s+"), "")

    // ---- 1. markClosing ----

    @Test
    fun markClosingStampsClosedAtAndWritesCloseCommand() {
        val segment = compact(segmentAfter(gridSource(), "fun markClosing", 2000))
        assertTrue(
            "markClosing must stamp closedAt[slot]",
            segment.contains("closedAt[slot]=")
        )
        assertTrue(
            "markClosing must write the \"close\" command",
            segment.contains("\"close\"")
        )
    }

    @Test
    fun markClosingUnbindsFormAndClearsStatusBus() {
        val source = gridSource()
        val segment = compact(segmentAfter(source, "fun markClosing", 2000))
        assertTrue(
            "markClosing must unbind via slotConfigs.save(cfg.copy(...))",
            segment.contains("slotConfigs.save(") && segment.contains("cfg.copy(")
        )
        assertTrue(
            "markClosing unbind copy must clear formId",
            segment.contains("formId=\"\"")
        )
        assertTrue(
            "markClosing unbind copy must clear formName",
            segment.contains("formName=\"\"")
        )
        assertTrue(
            "markClosing must clear the slot status snapshot for (appContext, slot)",
            segment.contains("SlotStatusBus.clear(appContext,slot)")
        )
        assertTrue(
            "MultiSlotGridActivity must call SlotStatusBus.clear",
            source.contains("SlotStatusBus.clear")
        )
    }

    @Test
    fun markClosingImmediatelyResetsCardThenRefreshes() {
        val segment = compact(segmentAfter(gridSource(), "fun markClosing", 2000))
        assertTrue(
            "markClosing must immediately reset closing=false",
            segment.contains("closing=false")
        )
        assertTrue(
            "markClosing must immediately reset bound=false",
            segment.contains("bound=false")
        )
        assertTrue(
            "markClosing must immediately reset formName=\"\"",
            segment.contains("formName=\"\"")
        )
        assertTrue(
            "markClosing must immediately reset ipIssue=\"\"",
            segment.contains("ipIssue=\"\"")
        )
        // Order pinned by the contract: stamp first, immediate copy next,
        // refresh() last (so the card never sits in a stuck closing state).
        val stampIdx = segment.indexOf("closedAt[slot]=")
        val copyIdx = segment.indexOf("closing=false")
        val refreshIdx = segment.indexOf("refresh()")
        assertTrue("markClosing must stamp closedAt[slot] before the card copy", stampIdx >= 0 && copyIdx > stampIdx)
        assertTrue("markClosing must refresh() after the immediate card copy", refreshIdx > copyIdx)
    }

    // ---- 2. isClosing (in-memory only) ----

    @Test
    fun isClosingUsesInMemoryClosedAtTenSecondWindow() {
        val source = gridSource()
        assertTrue(
            "MultiSlotGridActivity must use the 10_000L closing window",
            source.contains("10_000L")
        )
        // Next 400 chars after the isClosing declaration only: the old
        // file-based body (File(closeCommandName).readText) must be gone.
        val segment = segmentAfter(source, "private fun isClosing", 400)
        assertTrue(
            "isClosing must read the in-memory closedAt map",
            segment.contains("closedAt")
        )
        assertTrue(
            "isClosing must compare against System.currentTimeMillis()",
            segment.contains("System.currentTimeMillis()")
        )
        assertTrue(
            "isClosing must use the 10_000L window",
            segment.contains("10_000L")
        )
        assertFalse(
            "isClosing must not touch files (no File() in its body)",
            segment.contains("File(")
        )
        assertFalse(
            "isClosing must not read the close-command file",
            segment.contains("closeCommandName")
        )
        assertFalse(
            "isClosing must not readText the close-command file",
            segment.contains("readText")
        )
    }

    // ---- 3. bindAndLaunch + savedForms ----

    @Test
    fun bindAndLaunchRemovesClosingBindsFormAndLaunchesUnstaggered() {
        val segment = compact(segmentAfter(gridSource(), "fun bindAndLaunch", 1400))
        assertTrue(
            "bindAndLaunch must clear the closing stamp via closedAt.remove(slot)",
            segment.contains("closedAt.remove(slot)")
        )
        assertTrue(
            "bindAndLaunch must bind via slotConfigs.bindForm(...)",
            segment.contains("slotConfigs.bindForm(")
        )
        assertTrue(
            "bindAndLaunch must launch via SlotLaunch.intent(...)",
            segment.contains("SlotLaunch.intent(")
        )
        assertTrue(
            "bindAndLaunch must launch with staggerMs=0",
            segment.contains("staggerMs=0")
        )
        assertTrue(
            "bindAndLaunch must launch with preWarm=false",
            segment.contains("preWarm=false")
        )
        assertTrue(
            "bindAndLaunch must refresh() after binding",
            segment.contains("refresh()")
        )
    }

    @Test
    fun savedFormsReturnsProfilesValue() {
        val source = gridSource()
        assertTrue(
            "MultiSlotGridViewModel must expose savedForms()",
            source.contains("savedForms()")
        )
        val segment = compact(segmentAfter(source, "fun savedForms", 300))
        assertTrue(
            "savedForms() must return profiles.profiles.value",
            segment.contains("profiles.profiles.value")
        )
    }

    // ---- 4. Grid header scroll ----

    @Test
    fun gridHeaderPillsScrollHorizontallyAfterFixedBackArrow() {
        val source = gridSource()
        assertTrue(
            "grid header must scroll horizontally",
            compact(source).contains("horizontalScroll(rememberScrollState())")
        )
        val backIdx = source.indexOf("\"←\"")
        // Call-site anchor (not the import) so the order check is meaningful.
        val scrollIdx = source.indexOf("horizontalScroll(rememberScrollState())")
        assertTrue("grid header must keep the fixed back arrow", backIdx >= 0)
        assertTrue(
            "scrollable pill row must come after the fixed back arrow",
            scrollIdx > backIdx
        )
    }

    @Test
    fun gridHeaderIsolatedStatusTextHasNoFillWeight() {
        val segment = compact(segmentAfter(gridSource(), "isolatedStatusText(", 700))
        assertFalse(
            "isolated-status Text must no longer carry weight(1f, fill = false)",
            segment.contains("weight(1f,fill=false)")
        )
    }

    // ---- 5. Bind sheet ----

    @Test
    fun bindSheetIsModalBottomSheetKeyedByBindTargetSlot() {
        val source = gridSource()
        assertTrue(
            "bind sheet must be a ModalBottomSheet",
            source.contains("ModalBottomSheet")
        )
        assertTrue(
            "bind sheet must be keyed by bindTargetSlot state",
            source.contains("bindTargetSlot")
        )
        // Call-site anchor (skips the import) so the sheet body is in window.
        val segment = segmentAfter(source, "ModalBottomSheet(", 1400)
        assertTrue(
            "bind sheet must track bindTargetSlot",
            segment.contains("bindTargetSlot")
        )
        assertTrue(
            "bind sheet title must start with \"Bind a form to T\"",
            segment.contains("\"Bind a form to T")
        )
    }

    // ---- 6. SlotActivities close poller ----

    @Test
    fun slotActivityClosePollerClearsStatusBusBeforeFinish() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/slots/SlotActivities.kt"
        )
        assertTrue(
            "SlotActivities must call SlotStatusBus.clear",
            source.contains("SlotStatusBus.clear")
        )
        val segment = segmentAfter(source, "if (isClose)", 500)
        val clearIdx = segment.indexOf("SlotStatusBus.clear")
        val finishIdx = segment.indexOf("finish()")
        assertTrue(
            "close poller must clear the status bus for this slotIndex",
            segment.contains("slotIndex")
        )
        assertTrue(
            "close poller must clear the status bus before finish()",
            clearIdx >= 0 && finishIdx > clearIdx
        )
    }

    // ---- 7. Global anchor checklist (contract tokens) ----

    @Test
    fun gridSourceContainsCloseAndBindAnchors() {
        val source = gridSource()
        assertTrue("source must contain closedAt", source.contains("closedAt"))
        assertTrue(
            "source must contain SlotStatusBus.clear",
            source.contains("SlotStatusBus.clear")
        )
        assertTrue(
            "source must contain the unbind copy formId = \"\"",
            source.contains("formId = \"\"")
        )
        assertTrue("source must contain 10_000L", source.contains("10_000L"))
        assertTrue("source must contain bindAndLaunch", source.contains("bindAndLaunch"))
        assertTrue("source must contain savedForms()", source.contains("savedForms()"))
        assertTrue("source must contain horizontalScroll", source.contains("horizontalScroll"))
        assertTrue("source must contain ModalBottomSheet", source.contains("ModalBottomSheet"))
        assertTrue("source must contain bindTargetSlot", source.contains("bindTargetSlot"))
    }
}
