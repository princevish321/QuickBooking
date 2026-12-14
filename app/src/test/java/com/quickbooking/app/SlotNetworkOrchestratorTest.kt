package com.quickbooking.app

import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.ui.slots.GridCardUi
import com.quickbooking.app.ui.slots.SlotNetworkOrchestrator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Contract guards for [SlotNetworkOrchestrator] (ui.slots): deterministic
 * phase jitter on a shared Direct IP, launch-step equivalence with the
 * existing [GridCardUi.launchStaggerMs], distinct in-order proxy assignment,
 * isolated-status labelling, high-load backoff / auto-retry, and the grid
 * tile text derivations (identity / health / route with URL tokens stripped).
 *
 * Source anchors pin the production call sites that must delegate to the
 * orchestrator (SlotSettingsScreen, MultiSlotGridActivity,
 * BookingWebViewScreen, AutoFillScript, BookingViewModel).
 */
class SlotNetworkOrchestratorTest {

    // ---- Constants + jitter ----

    @Test
    fun constantsAndJitterIsDeterministicInRange() {
        assertEquals(1800L, SlotNetworkOrchestrator.PHASE_STEP_MS)
        assertEquals(400L, SlotNetworkOrchestrator.JITTER_MAX_MS)
        for (slot in 1..4) {
            for (stage in 1..4) {
                val first = SlotNetworkOrchestrator.jitterMs(slot, stage)
                val second = SlotNetworkOrchestrator.jitterMs(slot, stage)
                assertEquals(
                    "jitterMs($slot, $stage) must be deterministic",
                    first, second
                )
                assertTrue(
                    "jitterMs($slot, $stage)=$first must be in [0, 400]",
                    first in 0L..400L
                )
            }
        }
    }

    // ---- phaseOffsetMs ----

    @Test
    fun phaseOffsetIsZeroWhenNotSharedOrSlotOneOrStageOutOfRange() {
        // Not shared Direct: never phased.
        assertEquals(0L, SlotNetworkOrchestrator.phaseOffsetMs(2, 1, false))
        assertEquals(0L, SlotNetworkOrchestrator.phaseOffsetMs(4, 4, false))
        // Slot 1 is the reference slot.
        assertEquals(0L, SlotNetworkOrchestrator.phaseOffsetMs(1, 1, true))
        assertEquals(0L, SlotNetworkOrchestrator.phaseOffsetMs(1, 4, true))
        assertEquals(0L, SlotNetworkOrchestrator.phaseOffsetMs(0, 2, true))
        // Stages outside 1..4 are not phased.
        assertEquals(0L, SlotNetworkOrchestrator.phaseOffsetMs(2, 0, true))
        assertEquals(0L, SlotNetworkOrchestrator.phaseOffsetMs(3, 5, true))
        assertEquals(0L, SlotNetworkOrchestrator.phaseOffsetMs(4, -1, true))
    }

    @Test
    fun phaseOffsetSharedDirectRangesPerSlot() {
        for (stage in 1..4) {
            val slot2 = SlotNetworkOrchestrator.phaseOffsetMs(2, stage, true)
            assertTrue(
                "slot2 stage$stage offset $slot2 must be in [1800, 2200]",
                slot2 in 1800L..2200L
            )
            val slot3 = SlotNetworkOrchestrator.phaseOffsetMs(3, stage, true)
            assertTrue(
                "slot3 stage$stage offset $slot3 must be in [3600, 4000]",
                slot3 in 3600L..4000L
            )
            val slot4 = SlotNetworkOrchestrator.phaseOffsetMs(4, stage, true)
            assertTrue(
                "slot4 stage$stage offset $slot4 must be in [5400, 5800]",
                slot4 in 5400L..5800L
            )
        }
        // Offsets are derived from the per-slot/stage jitter, so they are
        // deterministic for repeat calls with the same inputs.
        assertEquals(
            SlotNetworkOrchestrator.phaseOffsetMs(3, 2, true),
            SlotNetworkOrchestrator.phaseOffsetMs(3, 2, true)
        )
    }

    // ---- effectiveLaunchStepMs ----

    @Test
    fun effectiveLaunchStepMatchesGridCardLaunchStaggerWhenNotIsolated() {
        // Non-isolated must equal GridCardUi.launchStaggerMs for all 4 combos.
        for (shared in listOf(false, true)) {
            for (warm in listOf(false, true)) {
                assertEquals(
                    "non-isolated shared=$shared warm=$warm must equal launchStaggerMs",
                    GridCardUi.launchStaggerMs(shared, warm),
                    SlotNetworkOrchestrator.effectiveLaunchStepMs(shared, warm, false)
                )
            }
        }
        // Exact pinned values (same numbers as launchStaggerMs).
        assertEquals(13_000L, SlotNetworkOrchestrator.effectiveLaunchStepMs(true, true, false))
        assertEquals(9_000L, SlotNetworkOrchestrator.effectiveLaunchStepMs(true, false, false))
        assertEquals(5_000L, SlotNetworkOrchestrator.effectiveLaunchStepMs(false, true, false))
        assertEquals(2_500L, SlotNetworkOrchestrator.effectiveLaunchStepMs(false, false, false))
    }

    @Test
    fun effectiveLaunchStepIsolatedIs600RegardlessOfFlags() {
        for (shared in listOf(false, true)) {
            for (warm in listOf(false, true)) {
                assertEquals(
                    "isolated shared=$shared warm=$warm must be 600",
                    600L,
                    SlotNetworkOrchestrator.effectiveLaunchStepMs(shared, warm, true)
                )
            }
        }
    }

    // ---- proxyAssignment ----

    @Test
    fun proxyAssignmentAssignsDistinctProxiesInOrder() {
        val pool = (1..3).map { ProxyConfig(host = "h$it", port = 8080) }
        val assignment = SlotNetworkOrchestrator.proxyAssignment(listOf(2, 3, 4), pool)
        assertEquals(mapOf(2 to pool[0], 3 to pool[1], 4 to pool[2]), assignment)
        // Each assigned proxy is used by at most one slot.
        val assigned = assignment.values.filterNotNull()
        assertEquals("assigned proxies must be distinct", assigned.size, assigned.toSet().size)
    }

    @Test
    fun proxyAssignmentOverflowSlotsAndEmptyPoolGetNull() {
        val pool = listOf(ProxyConfig(host = "h1", port = 8080))
        assertEquals(
            mapOf(1 to pool[0], 2 to null, 3 to null),
            SlotNetworkOrchestrator.proxyAssignment(listOf(1, 2, 3), pool)
        )
        assertEquals(
            mapOf(2 to null, 4 to null),
            SlotNetworkOrchestrator.proxyAssignment(listOf(2, 4), emptyList())
        )
    }

    @Test
    fun proxyAssignmentEmptySlotsReturnsEmptyMap() {
        val pool = listOf(ProxyConfig(host = "h1", port = 8080))
        assertEquals(
            emptyMap<Int, ProxyConfig?>(),
            SlotNetworkOrchestrator.proxyAssignment(emptyList(), pool)
        )
        assertEquals(
            emptyMap<Int, ProxyConfig?>(),
            SlotNetworkOrchestrator.proxyAssignment(emptyList(), emptyList())
        )
    }

    // ---- isolatedStatusText ----

    @Test
    fun isolatedStatusNoActiveAndAllIsolated() {
        assertEquals("No active slots", SlotNetworkOrchestrator.isolatedStatusText(0, 0))
        assertEquals("Proxies: 4/4 Isolated", SlotNetworkOrchestrator.isolatedStatusText(4, 4))
        // isolated >= active branch first: "Proxies: $isolated/$active Isolated".
        assertEquals("Proxies: 4/2 Isolated", SlotNetworkOrchestrator.isolatedStatusText(2, 4))
    }

    @Test
    fun isolatedStatusMixedAndSharedDirect() {
        assertEquals("Mixed: 2/4 isolated", SlotNetworkOrchestrator.isolatedStatusText(4, 2))
        assertEquals("Shared Direct IP", SlotNetworkOrchestrator.isolatedStatusText(4, 0))
    }

    // ---- High-load backoff / auto-retry ----

    @Test
    fun highLoadBackoffMsAttempts() {
        assertEquals(2500L, SlotNetworkOrchestrator.highLoadBackoffMs(1))
        assertEquals(4500L, SlotNetworkOrchestrator.highLoadBackoffMs(2))
        assertEquals(4500L, SlotNetworkOrchestrator.highLoadBackoffMs(5))
    }

    @Test
    fun shouldAutoRetryHighLoadOnlyFirstNonClientIpAttempt() {
        assertTrue(SlotNetworkOrchestrator.shouldAutoRetryHighLoad(0, false))
        assertFalse(SlotNetworkOrchestrator.shouldAutoRetryHighLoad(1, false))
        assertFalse(SlotNetworkOrchestrator.shouldAutoRetryHighLoad(0, true))
        assertFalse(SlotNetworkOrchestrator.shouldAutoRetryHighLoad(2, true))
    }

    // ---- Tile text derivations ----

    @Test
    fun networkLabelForDirectAndProxySlots() {
        assertEquals("Direct", SlotNetworkOrchestrator.networkLabelFor("Direct", 1))
        assertEquals("Direct", SlotNetworkOrchestrator.networkLabelFor("", 2))
        assertEquals("Proxy-3", SlotNetworkOrchestrator.networkLabelFor("1.2.3.4", 3))
        assertEquals("Proxy-4", SlotNetworkOrchestrator.networkLabelFor("Proxy • OK", 4))
    }

    @Test
    fun tileIdentityTextBoundUnboundAndTrim() {
        assertEquals("T1 • test", SlotNetworkOrchestrator.tileIdentityText(1, "test", true))
        assertEquals("T1 • Active", SlotNetworkOrchestrator.tileIdentityText(1, "", true))
        assertEquals("T3", SlotNetworkOrchestrator.tileIdentityText(3, "", false))
        assertEquals("T2 • raj", SlotNetworkOrchestrator.tileIdentityText(2, "  raj  ", true))
    }

    @Test
    fun tileHealthTextPingAndFallback() {
        assertEquals("887ms", SlotNetworkOrchestrator.tileHealthText(887L, "Direct"))
        assertEquals("", SlotNetworkOrchestrator.tileHealthText(-1L, "Direct"))
        assertEquals("", SlotNetworkOrchestrator.tileHealthText(0L, "Direct"))
        assertEquals("481ms • Proxy-1", SlotNetworkOrchestrator.tileHealthText(481L, "Proxy-1"))
        assertEquals("Proxy-2", SlotNetworkOrchestrator.tileHealthText(-1L, "Proxy-2"))
    }

    @Test
    fun tileRouteTextBasicEmptyAndPingStripped() {
        assertEquals(
            "BVI → VTA",
            SlotNetworkOrchestrator.tileRouteText("BVI → VTA", "Direct")
        )
        assertEquals(
            "BSB → TNA",
            SlotNetworkOrchestrator.tileRouteText("BSB → TNA • 14 Dec • SL (TQ)", "Direct")
        )
        assertEquals("Direct", SlotNetworkOrchestrator.tileRouteText("", "Direct"))
        assertEquals(
            "Proxy-2",
            SlotNetworkOrchestrator.tileRouteText(
                "https://www.irctc.co.in/nget/train-search", "Proxy-2"
            )
        )
        assertEquals(
            "BVI → VTA",
            SlotNetworkOrchestrator.tileRouteText("BVI → VTA 887ms", "Direct")
        )
    }

    // ---- effectiveIpIssue (IP-issue TTL / stale-snapshot expiry) ----

    @Test
    fun effectiveIpIssueConstants() {
        assertEquals(300_000L, SlotNetworkOrchestrator.IP_ISSUE_TTL_MS)
        assertEquals(15_000L, SlotNetworkOrchestrator.IP_ISSUE_STALE_MS)
    }

    @Test
    fun effectiveIpIssueShownWhenFreshAndWithinTtl() {
        val now = 1_000_000_000L
        assertEquals(
            "1.2.3.4",
            SlotNetworkOrchestrator.effectiveIpIssue(
                "1.2.3.4", now - 60_000L, now - 1_000L, now
            )
        )
        // Legacy snapshot (since=0) falls back to snapshot time: still shown.
        assertEquals(
            "1.2.3.4",
            SlotNetworkOrchestrator.effectiveIpIssue(
                "1.2.3.4", 0L, now - 1_000L, now
            )
        )
    }

    @Test
    fun effectiveIpIssueHiddenWhenSnapshotStale() {
        val now = 1_000_000_000L
        assertEquals(
            "",
            SlotNetworkOrchestrator.effectiveIpIssue(
                "1.2.3.4", now - 60_000L, now - 20_000L, now
            )
        )
        // Legacy since=0 with an old snapshot: hidden by the stale rule.
        assertEquals(
            "",
            SlotNetworkOrchestrator.effectiveIpIssue(
                "1.2.3.4", 0L, now - 400_000L, now
            )
        )
    }

    @Test
    fun effectiveIpIssueHiddenWhenExpiredAndBoundaryStillShown() {
        val now = 1_000_000_000L
        // Expired: strictly more than TTL elapsed.
        assertEquals(
            "",
            SlotNetworkOrchestrator.effectiveIpIssue(
                "1.2.3.4", now - 300_001L, now - 1_000L, now
            )
        )
        // Boundary: exactly TTL elapsed is still shown (rule is > TTL).
        assertEquals(
            "1.2.3.4",
            SlotNetworkOrchestrator.effectiveIpIssue(
                "1.2.3.4", now - 300_000L, now - 1_000L, now
            )
        )
    }

    @Test
    fun effectiveIpIssueBlankStaysBlank() {
        val now = 1_000_000_000L
        assertEquals(
            "",
            SlotNetworkOrchestrator.effectiveIpIssue("", now - 60_000L, now - 1_000L, now)
        )
        assertEquals(
            "",
            SlotNetworkOrchestrator.effectiveIpIssue("  ", now - 60_000L, now - 1_000L, now)
        )
    }

    @Test
    fun tileRouteTextStripsUrlAndPathTokens() {
        val withPath = SlotNetworkOrchestrator.tileRouteText(
            "BVI → VTA /nget/train-search", "Direct"
        )
        assertTrue(
            "route with a path token must start with BVI, was: $withPath",
            withPath.startsWith("BVI")
        )
        assertEquals(
            "Proxy-2",
            SlotNetworkOrchestrator.tileRouteText(
                "https://www.irctc.co.in/nget/train-search", "Proxy-2"
            )
        )
        // No case may leak a raw URL path into the tile text.
        val cases = listOf(
            "BVI → VTA" to "Direct",
            "BVI → VTA /nget/train-search" to "Direct",
            "https://www.irctc.co.in/nget/train-search" to "Proxy-2",
            "" to "Direct",
            "BVI → VTA 887ms" to "Direct"
        )
        for ((route, label) in cases) {
            val result = SlotNetworkOrchestrator.tileRouteText(route, label)
            assertFalse(
                "tileRouteText(\"$route\", \"$label\") must not contain /nget/, was: $result",
                result.contains("/nget/")
            )
        }
    }

    // ---- Source anchors ----
    // File-read pattern copied from MasterAuditPagerCockpitTest.loadSource.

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
    fun slotSettingsScreenDelegatesLaunchStepAndProxyAssignment() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/slots/SlotSettingsScreen.kt"
        )
        assertTrue(
            "SlotSettingsScreen must use SlotNetworkOrchestrator.effectiveLaunchStepMs",
            source.contains("SlotNetworkOrchestrator.effectiveLaunchStepMs")
        )
        assertTrue(
            "SlotSettingsScreen must use proxyAssignment",
            source.contains("proxyAssignment")
        )
    }

    @Test
    fun multiSlotGridActivityUsesTileTextsAndSpaceBetween() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/slots/MultiSlotGridActivity.kt"
        )
        assertTrue(
            "MultiSlotGridActivity must use tileIdentityText",
            source.contains("tileIdentityText")
        )
        assertTrue(
            "MultiSlotGridActivity must use tileRouteText",
            source.contains("tileRouteText")
        )
        assertTrue(
            "MultiSlotGridActivity tile rows must use Arrangement.SpaceBetween",
            source.contains("Arrangement.SpaceBetween")
        )
    }

    @Test
    fun highLoadAnchorsInWebViewAutoFillAndViewModel() {
        val webView = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        )
        assertTrue(
            "BookingWebViewScreen must use highLoadBackoffMs",
            webView.contains("highLoadBackoffMs")
        )
        val autoFill = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt"
        )
        assertTrue(
            "AutoFillScript must surface high_load",
            autoFill.contains("high_load")
        )
        val viewModel = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingViewModel.kt"
        )
        assertTrue(
            "BookingViewModel must surface high_load",
            viewModel.contains("high_load")
        )
        assertTrue(
            "BookingViewModel must gate auto-retry via shouldAutoRetryHighLoad",
            viewModel.contains("shouldAutoRetryHighLoad")
        )
    }

    @Test
    fun ipIssueExpirySourceAnchors() {
        val slotStatusBus = loadSource(
            "src/main/java/com/quickbooking/app/data/local/SlotStatusBus.kt"
        )
        assertTrue(
            "SlotStatusBus must persist ipissuesince",
            slotStatusBus.contains("ipissuesince")
        )
        val viewModel = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingViewModel.kt"
        )
        assertTrue(
            "BookingViewModel must expose ipIssueSinceMs",
            viewModel.contains("ipIssueSinceMs")
        )
        val multiSlotGrid = loadSource(
            "src/main/java/com/quickbooking/app/ui/slots/MultiSlotGridActivity.kt"
        )
        assertTrue(
            "MultiSlotGridActivity must use effectiveIpIssue",
            multiSlotGrid.contains("effectiveIpIssue")
        )
        assertTrue(
            "MultiSlotGridActivity must track ipIssueClearedAt",
            multiSlotGrid.contains("ipIssueClearedAt")
        )
        val webView = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        )
        assertTrue(
            "BookingWebViewScreen must pass ipIssueSinceMs",
            webView.contains("ipIssueSinceMs")
        )
    }
}
