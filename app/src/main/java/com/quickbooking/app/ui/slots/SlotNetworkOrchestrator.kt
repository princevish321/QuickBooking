package com.quickbooking.app.ui.slots

import com.quickbooking.app.data.model.ProxyConfig

object SlotNetworkOrchestrator {
    const val PHASE_STEP_MS = 1800L
    const val JITTER_MAX_MS = 400L
    const val IP_ISSUE_TTL_MS = 300_000L
    const val IP_ISSUE_STALE_MS = 15_000L

    /** Effective IP-issue text for display: blank when stale/expired.
     *  Rules: blank stays blank; snapshot older than IP_ISSUE_STALE_MS means the
     *  slot process is dead -> ""; otherwise the issue expires IP_ISSUE_TTL_MS
     *  after it was first reported (issueSinceMs, falling back to snapshot time
     *  for legacy snapshots without the timestamp). */
    fun effectiveIpIssue(ipIssue: String, issueSinceMs: Long, snapshotUpdatedAtMs: Long, nowMs: Long): String {
        if (ipIssue.isBlank()) return ""
        if (snapshotUpdatedAtMs > 0L && nowMs - snapshotUpdatedAtMs > IP_ISSUE_STALE_MS) return ""
        val since = when {
            issueSinceMs > 0L -> issueSinceMs
            snapshotUpdatedAtMs > 0L -> snapshotUpdatedAtMs
            else -> 0L
        }
        if (since > 0L && nowMs - since > IP_ISSUE_TTL_MS) return ""
        return ipIssue
    }

    /** Deterministic bounded jitter 0..400ms for (slot, stage). */
    fun jitterMs(slotIndex: Int, stageIndex: Int): Long {
        val raw = slotIndex * 37 + stageIndex * 91
        return (((raw % 401) + 401) % 401).toLong().coerceIn(0L, JITTER_MAX_MS)
    }

    /** Phase offset so slots on one shared Direct IP never hit the same
     *  stage in the same millisecond. Stages 1..4 only (Init/Login/Search/
     *  Select); slot 1 and isolated/single layouts get 0. */
    fun phaseOffsetMs(slotIndex: Int, stageIndex: Int, sharedDirect: Boolean): Long =
        if (!sharedDirect || slotIndex <= 1 || stageIndex !in 1..4) 0L
        else (slotIndex - 1) * PHASE_STEP_MS + jitterMs(slotIndex, stageIndex)

    /** Launch step (ms per slot index). MUST exactly match the existing
     *  GridCardUi.launchStaggerMs values for non-isolated cases:
     *  shared+preWarm 13000, shared 9000, preWarm 5000, else 2500.
     *  Isolated (every slot on its own proxy) needs only 600ms activity spacing. */
    fun effectiveLaunchStepMs(sharedDirect: Boolean, preWarmChecked: Boolean, isolated: Boolean): Long = when {
        isolated -> 600L
        sharedDirect && preWarmChecked -> 13_000L
        sharedDirect -> 9_000L
        preWarmChecked -> 5_000L
        else -> 2_500L
    }

    /** Assign distinct pool proxies (in pool order) to the given slots that
     *  lack one; slots beyond pool size map to null (stay Direct). */
    fun proxyAssignment(slotsLackingProxy: List<Int>, pool: List<ProxyConfig>): Map<Int, ProxyConfig?> =
        slotsLackingProxy.mapIndexed { idx, slot -> slot to pool.getOrNull(idx) }.toMap()

    fun isolatedStatusText(activeSlots: Int, isolatedSlots: Int): String = when {
        activeSlots <= 0 -> "No active slots"
        isolatedSlots >= activeSlots -> "Proxies: $isolatedSlots/$activeSlots Isolated"
        isolatedSlots > 0 -> "Mixed: $isolatedSlots/$activeSlots isolated"
        else -> "Shared Direct IP"
    }

    /** Backoff for the ONE bounded keep-session retry on a transient
     *  IRCTC high-load toast: 2.5s first, 4.5s afterwards. */
    fun highLoadBackoffMs(attempt: Int): Long = if (attempt <= 1) 2_500L else 4_500L

    /** At most ONE automatic keep-session retry, and never when the
     *  Client-IP/503 flagged-IP modal is present (that path stays
     *  user-directed via the IP Fixer overlay). */
    fun shouldAutoRetryHighLoad(autoRetriesUsed: Int, isClientIpIssue: Boolean): Boolean =
        autoRetriesUsed < 1 && !isClientIpIssue

    /** Spec label: Direct stays Direct, anything proxied becomes Proxy-<slot>
     *  (never a raw exit IP in tile chrome). */
    fun networkLabelFor(proxyExit: String, slot: Int): String =
        if (proxyExit.isBlank() || proxyExit.equals("Direct", ignoreCase = true)) "Direct" else "Proxy-$slot"

    /** Tile header identity. Delegates to [SlotLabelFormatter.tileLine]: with
     *  the default (null ID, [SlotLabelMode.SLOT_NUMBER]) it reproduces the
     *  legacy wording exactly; passing a bound IRCTC User ID + [SlotLabelMode.ID_LABEL]
     *  shows the user ID instead of "T1"/"T2". */
    fun tileIdentityText(
        slot: Int,
        formName: String,
        bound: Boolean,
        irctcUserId: String? = null,
        mode: SlotLabelMode = SlotLabelMode.SLOT_NUMBER
    ): String = SlotLabelFormatter.tileLine(slot, irctcUserId, formName, bound, mode)

    fun tileHealthText(pingMs: Long, networkLabel: String): String =
        if (networkLabel.equals("Direct", ignoreCase = true)) {
            if (pingMs > 0) "${pingMs}ms" else ""
        } else {
            if (pingMs > 0) "${pingMs}ms \u2022 $networkLabel" else networkLabel
        }

    /** Clean footer route text: strips URL fragments (/nget/...), absolute
     *  URLs and stray latency tokens so raw paths never leak into tiles. */
    fun tileRouteText(route: String, networkLabel: String): String {
        val clean = route.split(Regex("\\s+"))
            .map { it.trim() }
            .filter { tok -> tok.isNotEmpty() && !tok.startsWith("/") && !tok.contains("://") && !tok.contains("/nget/", ignoreCase = true) && !Regex("^\\d+ms$").matches(tok) }
            .joinToString(" ")
            .trim()
        // Keep only the station-pair segment ("BSB \u2192 TNA") before any
        // " \u2022 date/class" suffix so the footer pill stays compact and
        // never starves the weighted stage text beside it.
        val stationPair = clean.split(" \u2022 ").firstOrNull()?.takeIf { it.contains("\u2192") }
        return when {
            stationPair != null -> stationPair
            clean.isNotEmpty() -> clean
            else -> networkLabel
        }
    }
}
