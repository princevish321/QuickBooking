package com.quickbooking.app.ui.webview

/**
 * Pure policy for the Tatkal high-load Book Now unlocker (stage 4/6).
 *
 * The JS engine (`qbStartHighLoadUnlockRetry` in AutoFillScript) implements
 * the loop itself — no page reload, session preserved — while this object
 * owns the numeric contract the loop mirrors: at most [MAX_ATTEMPTS]
 * surgical attempts, [MIN_DELAY_MS]..[MAX_DELAY_MS] apart, gated on the
 * high-load toast actually being present and the flow not having advanced.
 * The normal enabled-Book-Now path (350ms fast-retry) is untouched; this
 * policy only governs the high-load fallback.
 */
object TatkalHighLoadUnlocker {

    const val MAX_ATTEMPTS = 8
    const val MIN_DELAY_MS = 400L
    const val MAX_DELAY_MS = 650L
    const val FIRE_STAGGER_STEP_MS = 750L

    /**
     * Delay before attempt [attempt] (1-based) for a given deterministic
     * [jitterSeed]: MIN + floorMod(seed*31 + attempt*97, range), always
     * within [MIN_DELAY_MS]..[MAX_DELAY_MS] for any inputs.
     */
    fun retryDelayMs(attempt: Int, jitterSeed: Int): Long {
        val range = (MAX_DELAY_MS - MIN_DELAY_MS + 1L).toInt()
        val raw = jitterSeed * 31 + attempt * 97
        val mod = ((raw % range) + range) % range
        return (MIN_DELAY_MS + mod).coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
    }

    /** Whether another unlock attempt may be dispatched right now. */
    fun shouldAttempt(
        highLoadPresent: Boolean,
        attemptsUsed: Int,
        flowAdvanced: Boolean,
        halted: Boolean,
        paused: Boolean
    ): Boolean =
        highLoadPresent && attemptsUsed < MAX_ATTEMPTS &&
            !flowAdvanced && !halted && !paused

    /**
     * First-attempt stagger across slots on a shared Direct IP
     * (0 / 750 / 1500 / 2250ms). Isolated or single-slot runs fire at 0.
     */
    fun fireStaggerMs(slotIndex: Int, sharedDirect: Boolean): Long =
        if (sharedDirect && slotIndex > 1) {
            (slotIndex - 1) * FIRE_STAGGER_STEP_MS
        } else {
            0L
        }

    /**
     * Deterministic 0/750/1500/2250ms spread derived from train+class so
     * slots targeting different trains do not fire Book Now in the same
     * millisecond. Mirrored by `qbHighLoadStaggerMs` in AutoFillScript
     * (same weighted char-sum algorithm, charCodeAt == Char.code).
     */
    fun hashSpreadMs(trainNumber: String, travelClass: String): Long {
        val s = trainNumber + travelClass
        var h = 0L
        for (i in s.indices) {
            h += (i + 1) * s[i].code
        }
        val m = ((h % 4L) + 4L) % 4L
        return m * FIRE_STAGGER_STEP_MS
    }
}
