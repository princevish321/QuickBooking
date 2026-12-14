package com.quickbooking.app

import com.quickbooking.app.ui.webview.TatkalHighLoadUnlocker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Contract tests for the Tatkal high-load Book Now unlocker policy
 * ([TatkalHighLoadUnlocker], package com.quickbooking.app.ui.webview):
 * at most 8 surgical attempts, 400..650ms apart (deterministic jitter),
 * gated on the high-load toast being present with the flow not advanced,
 * not halted and not paused, plus the 0/750/1500/2250ms first-fire
 * stagger across shared-Direct slots and the train+class hash spread.
 *
 * JS-side anchors for the mirrored AutoFillScript engine live in
 * [TatkalHighLoadUnlockerSourceAnchorsTest] at the bottom of this file.
 */
class TatkalHighLoadUnlockerTest {

    // ---- Constants ----

    @Test
    fun constantsHaveExactContractValues() {
        assertEquals("MAX_ATTEMPTS must be 8", 8, TatkalHighLoadUnlocker.MAX_ATTEMPTS)
        assertEquals("MIN_DELAY_MS must be 400", 400L, TatkalHighLoadUnlocker.MIN_DELAY_MS)
        assertEquals("MAX_DELAY_MS must be 650", 650L, TatkalHighLoadUnlocker.MAX_DELAY_MS)
        assertEquals(
            "FIRE_STAGGER_STEP_MS must be 750",
            750L, TatkalHighLoadUnlocker.FIRE_STAGGER_STEP_MS
        )
    }

    // ---- retryDelayMs ----

    @Test
    fun retryDelayMsStaysInBoundsForAttemptsAndSeeds() {
        val seeds = listOf(-1000, -1, 0, 1, 7, 42, 999, 123456)
        for (attempt in 1..8) {
            for (seed in seeds) {
                val delay = TatkalHighLoadUnlocker.retryDelayMs(attempt, seed)
                assertTrue(
                    "retryDelayMs(attempt=$attempt, seed=$seed) must be in [400,650], was $delay",
                    delay in 400L..650L
                )
            }
        }
    }

    @Test
    fun retryDelayMsIsDeterministic() {
        val cases = listOf(
            1 to 0, 1 to -1, 2 to 42, 8 to 123456, 5 to -1000, 3 to 999
        )
        for ((attempt, seed) in cases) {
            assertEquals(
                "retryDelayMs($attempt, $seed) must be deterministic",
                TatkalHighLoadUnlocker.retryDelayMs(attempt, seed),
                TatkalHighLoadUnlocker.retryDelayMs(attempt, seed)
            )
        }
    }

    @Test
    fun retryDelayMsAttemptOneSeedZeroIsExactly497() {
        // Formula: 400 + floorMod(0*31 + 1*97, 251) = 400 + 97 = 497.
        assertEquals(
            "attempt 1 / seed 0 must be 400 + floorMod(97, 251) = 497",
            497L,
            TatkalHighLoadUnlocker.retryDelayMs(1, 0)
        )
    }

    // ---- shouldAttempt ----

    @Test
    fun shouldAttemptAllowsWhenHighLoadPresentAndUnderCap() {
        assertTrue(
            "high-load present, 0 attempts used must attempt",
            TatkalHighLoadUnlocker.shouldAttempt(
                highLoadPresent = true, attemptsUsed = 0,
                flowAdvanced = false, halted = false, paused = false
            )
        )
        assertTrue(
            "high-load present, 7 attempts used (just under cap) must attempt",
            TatkalHighLoadUnlocker.shouldAttempt(
                highLoadPresent = true, attemptsUsed = 7,
                flowAdvanced = false, halted = false, paused = false
            )
        )
    }

    @Test
    fun shouldAttemptBlocksAtCapAndWhenHighLoadAbsent() {
        assertFalse(
            "8 attempts used (at cap) must not attempt",
            TatkalHighLoadUnlocker.shouldAttempt(
                highLoadPresent = true, attemptsUsed = 8,
                flowAdvanced = false, halted = false, paused = false
            )
        )
        assertFalse(
            "no high-load toast must not attempt",
            TatkalHighLoadUnlocker.shouldAttempt(
                highLoadPresent = false, attemptsUsed = 0,
                flowAdvanced = false, halted = false, paused = false
            )
        )
    }

    @Test
    fun shouldAttemptBlocksWhenAdvancedHaltedOrPaused() {
        assertFalse(
            "flow already advanced must not attempt",
            TatkalHighLoadUnlocker.shouldAttempt(
                highLoadPresent = true, attemptsUsed = 0,
                flowAdvanced = true, halted = false, paused = false
            )
        )
        assertFalse(
            "halted must not attempt",
            TatkalHighLoadUnlocker.shouldAttempt(
                highLoadPresent = true, attemptsUsed = 0,
                flowAdvanced = false, halted = true, paused = false
            )
        )
        assertFalse(
            "paused must not attempt",
            TatkalHighLoadUnlocker.shouldAttempt(
                highLoadPresent = true, attemptsUsed = 0,
                flowAdvanced = false, halted = false, paused = true
            )
        )
    }

    // ---- fireStaggerMs ----

    @Test
    fun fireStaggerMsSharedDirectStaggersAfterFirstSlot() {
        assertEquals(
            "slot 1 on shared Direct fires immediately",
            0L, TatkalHighLoadUnlocker.fireStaggerMs(1, sharedDirect = true)
        )
        assertEquals(
            "slot 2 on shared Direct staggers by one step",
            750L, TatkalHighLoadUnlocker.fireStaggerMs(2, sharedDirect = true)
        )
        assertEquals(
            "slot 3 on shared Direct staggers by two steps",
            1500L, TatkalHighLoadUnlocker.fireStaggerMs(3, sharedDirect = true)
        )
        assertEquals(
            "slot 4 on shared Direct staggers by three steps",
            2250L, TatkalHighLoadUnlocker.fireStaggerMs(4, sharedDirect = true)
        )
    }

    @Test
    fun fireStaggerMsNonSharedDirectNeverStaggers() {
        assertEquals(
            "slot 4 off shared Direct must not stagger",
            0L, TatkalHighLoadUnlocker.fireStaggerMs(4, sharedDirect = false)
        )
        assertEquals(
            "slot 1 off shared Direct must not stagger",
            0L, TatkalHighLoadUnlocker.fireStaggerMs(1, sharedDirect = false)
        )
    }

    // ---- hashSpreadMs ----

    @Test
    fun hashSpreadMsStaysInStaggerStepsForSeveralInputs() {
        val allowed = setOf(0L, 750L, 1500L, 2250L)
        val inputs = listOf(
            "22178" to "SL",
            "12933" to "2S",
            "11010" to "3A",
            "12951" to "2S",
            "22625" to "SL",
            "" to "",
            "22178" to "",
            "" to "SL"
        )
        for ((trainNumber, travelClass) in inputs) {
            val spread = TatkalHighLoadUnlocker.hashSpreadMs(trainNumber, travelClass)
            assertTrue(
                "hashSpreadMs(\"$trainNumber\", \"$travelClass\") must be in {0,750,1500,2250}, was $spread",
                spread in allowed
            )
        }
    }

    @Test
    fun hashSpreadMsIsDeterministic() {
        val inputs = listOf("22178" to "SL", "12933" to "2S", "11010" to "3A")
        for ((trainNumber, travelClass) in inputs) {
            assertEquals(
                "hashSpreadMs(\"$trainNumber\", \"$travelClass\") must be deterministic",
                TatkalHighLoadUnlocker.hashSpreadMs(trainNumber, travelClass),
                TatkalHighLoadUnlocker.hashSpreadMs(trainNumber, travelClass)
            )
        }
    }

    @Test
    fun hashSpreadMs22178SlMatchesExplicitCharSum() {
        // s = "22178SL"; h = Σ (i+1)*s[i].code (i 0-based):
        //   1*'2'(50) + 2*'2'(50) + 3*'1'(49) + 4*'7'(55) + 5*'8'(56)
        //     + 6*'S'(83) + 7*'L'(76)
        //   = 50 + 100 + 147 + 220 + 280 + 498 + 532 = 1827
        // 1827 mod 4 = 3 -> 3 * 750 = 2250.
        val h = 1 * 50 + 2 * 50 + 3 * 49 + 4 * 55 + 5 * 56 + 6 * 83 + 7 * 76
        assertEquals("explicit char sum for 22178SL must be 1827", 1827, h)
        val expected = (h % 4) * 750L
        assertEquals("1827 mod 4 = 3 must spread to 2250", 2250L, expected)
        assertEquals(
            "hashSpreadMs(22178, SL) must match the explicit char-sum algorithm",
            expected,
            TatkalHighLoadUnlocker.hashSpreadMs("22178", "SL")
        )
    }

    @Test
    fun hashSpreadMs12933TwoSMatchesExplicitCharSum() {
        // s = "129332S"; h = Σ (i+1)*s[i].code (i 0-based):
        //   1*'1'(49) + 2*'2'(50) + 3*'9'(57) + 4*'3'(51) + 5*'3'(51)
        //     + 6*'2'(50) + 7*'S'(83)
        //   = 49 + 100 + 171 + 204 + 255 + 300 + 581 = 1660
        // 1660 mod 4 = 0 -> 0 * 750 = 0.
        val h = 1 * 49 + 2 * 50 + 3 * 57 + 4 * 51 + 5 * 51 + 6 * 50 + 7 * 83
        assertEquals("explicit char sum for 129332S must be 1660", 1660, h)
        val expected = (h % 4) * 750L
        assertEquals("1660 mod 4 = 0 must spread to 0", 0L, expected)
        assertEquals(
            "hashSpreadMs(12933, 2S) must match the explicit char-sum algorithm",
            expected,
            TatkalHighLoadUnlocker.hashSpreadMs("12933", "2S")
        )
    }

    @Test
    fun hashSpreadMsEmptyStringsIsZero() {
        // Empty concatenation sums to h = 0 -> (0 mod 4) * 750 = 0.
        assertEquals(
            "empty train and class must spread to 0",
            0L, TatkalHighLoadUnlocker.hashSpreadMs("", "")
        )
    }
}

/**
 * Source anchors for the JS engine in AutoFillScript.kt that mirrors the
 * Kotlin policy above: the high-load toast detector/dismisser, the
 * retry-loop entry point, its 8-attempt cap constant and the
 * PrimeFaces `p-toast-message-error` selector. File-read pattern copied
 * from MasterAuditPagerCockpitTest.loadSource.
 */
class TatkalHighLoadUnlockerSourceAnchorsTest {

    private fun loadSource(rel: String): String {
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$rel")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate $rel for test")
    }

    private fun loadAutoFillScript(): String = loadSource(
        "src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt"
    )

    @Test
    fun autoFillScriptDefinesQbHighLoadToastVisible() {
        assertTrue(
            "AutoFillScript must define qbHighLoadToastVisible",
            loadAutoFillScript().contains("qbHighLoadToastVisible")
        )
    }

    @Test
    fun autoFillScriptDefinesQbDismissHighLoadToast() {
        assertTrue(
            "AutoFillScript must define qbDismissHighLoadToast",
            loadAutoFillScript().contains("qbDismissHighLoadToast")
        )
    }

    @Test
    fun autoFillScriptDefinesQbStartHighLoadUnlockRetry() {
        assertTrue(
            "AutoFillScript must define qbStartHighLoadUnlockRetry",
            loadAutoFillScript().contains("qbStartHighLoadUnlockRetry")
        )
    }

    @Test
    fun autoFillScriptDefinesQbHighLoadMaxAttempts8() {
        assertTrue(
            "AutoFillScript must define QB_HIGHLOAD_MAX_ATTEMPTS = 8",
            loadAutoFillScript().contains("QB_HIGHLOAD_MAX_ATTEMPTS = 8")
        )
    }

    @Test
    fun autoFillScriptReferencesPToastMessageError() {
        assertTrue(
            "AutoFillScript must reference the p-toast-message-error selector",
            loadAutoFillScript().contains("p-toast-message-error")
        )
    }
}
