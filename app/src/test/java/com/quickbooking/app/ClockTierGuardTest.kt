package com.quickbooking.app

import com.quickbooking.app.ui.webview.IrctcPageClock
import com.quickbooking.app.ui.webview.NtpClockSync
import com.quickbooking.app.ui.webview.NtpClockSync.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier guard for the IRCTC clock calibration: a Tier-3 CDN/SNTP reading
 * (e.g. Akamai edge Date, +0.4s) must NEVER overwrite a Tier-1 IRCTC
 * backend offset (+8.0s) or a Tier-2 manual trim.
 */
class ClockTierGuardTest {

    @Test
    fun cdn_never_overwrites_backend_or_trim() {
        assertFalse(NtpClockSync.canOverwrite(Source.IRCTC_BACKEND, Source.CDN_FALLBACK))
        assertFalse(NtpClockSync.canOverwrite(Source.MANUAL_TRIM, Source.CDN_FALLBACK))
    }

    @Test
    fun cdn_allowed_only_when_nothing_better_recorded() {
        assertTrue(NtpClockSync.canOverwrite(null, Source.CDN_FALLBACK))
        assertTrue(NtpClockSync.canOverwrite(Source.CDN_FALLBACK, Source.CDN_FALLBACK))
    }

    @Test
    fun backend_and_trim_always_land() {
        for (stored in listOf(null, Source.IRCTC_BACKEND, Source.MANUAL_TRIM, Source.CDN_FALLBACK)) {
            assertTrue(NtpClockSync.canOverwrite(stored, Source.IRCTC_BACKEND))
            assertTrue(NtpClockSync.canOverwrite(stored, Source.MANUAL_TRIM))
        }
    }

    @Test
    fun persistedLine_5field_parses_source() {
        val cal = NtpClockSync.parsePersistedLine("8000|1700000000000|123456|1700000001000|IRCTC_BACKEND")
        assertEquals(8000L, cal?.offsetMs)
        assertEquals(1700000001000L, cal?.calibratedAtWallMs)
        assertEquals(Source.IRCTC_BACKEND, cal?.source)

        val trim = NtpClockSync.parsePersistedLine("-500|1700000000000|123456|1700000002000|manual_trim")
        assertEquals(Source.MANUAL_TRIM, trim?.source)
        assertEquals(-500L, trim?.offsetMs)
    }

    @Test
    fun persistedLine_legacy_defaults_to_cdn() {
        // 4-field (pre-tier): calibratedAt present, source defaults to CDN.
        val four = NtpClockSync.parsePersistedLine("400|1700000000000|123456|1700000009000")
        assertEquals(Source.CDN_FALLBACK, four?.source)
        assertEquals(1700000009000L, four?.calibratedAtWallMs)

        // 3-field legacy: calibratedAt defaults to the wall field.
        val three = NtpClockSync.parsePersistedLine("400|1700000000000|123456")
        assertEquals(Source.CDN_FALLBACK, three?.source)
        assertEquals(1700000000000L, three?.calibratedAtWallMs)
        assertEquals(400L, three?.offsetMs)
    }

    @Test
    fun persistedLine_6field_includes_trim() {
        val cal = NtpClockSync.parsePersistedLine(
            "8000|1700000000000|123456|1700000001000|IRCTC_BACKEND|500"
        )
        assertEquals(8000L, cal?.baseOffsetMs)
        assertEquals(500L, cal?.manualTrimMs)
        assertEquals(8500L, cal?.offsetMs)
        assertEquals(Source.IRCTC_BACKEND, cal?.source)
    }

    @Test
    fun persistedLine_legacy5field_trim_defaults_zero() {
        val cal = NtpClockSync.parsePersistedLine(
            "8000|1700000000000|123456|1700000001000|IRCTC_BACKEND"
        )
        assertEquals(8000L, cal?.offsetMs)
        assertEquals(0L, cal?.manualTrimMs)
    }

    @Test
    fun clampedTrim_bounds_to_pm10s() {
        assertEquals(500L, NtpClockSync.clampedTrim(0L, 500L))
        assertEquals(-500L, NtpClockSync.clampedTrim(0L, -500L))
        assertEquals(1000L, NtpClockSync.clampedTrim(500L, 500L))
        assertEquals(10_000L, NtpClockSync.clampedTrim(9_800L, 500L))
        assertEquals(-10_000L, NtpClockSync.clampedTrim(-9_800L, -500L))
    }

    @Test
    fun effectiveOffset_is_base_plus_trim() {
        val cal = NtpClockSync.Calibration(
            baseOffsetMs = 8000L,
            manualTrimMs = 500L,
            calibratedAtWallMs = 1700000001000L,
            source = Source.IRCTC_BACKEND
        )
        assertEquals(8500L, cal.offsetMs)
        val trimmedDown = cal.copy(manualTrimMs = NtpClockSync.clampedTrim(cal.manualTrimMs, -500L))
        assertEquals(8000L, trimmedDown.offsetMs)
    }

    @Test
    fun apiSampleConsistencyGate() {
        // No established base: any sane API sample may establish one.
        assertTrue(IrctcPageClock.apiSampleConsistent(400L, null))
        // Agreeing samples refine the backend base.
        assertTrue(IrctcPageClock.apiSampleConsistent(8_100L, 7_900L))
        assertTrue(IrctcPageClock.apiSampleConsistent(7_900L, 7_900L))
        // CDN-cached API echo (+0.4s) far from backend base (+8s): rejected.
        assertFalse(IrctcPageClock.apiSampleConsistent(400L, 7_900L))
        assertFalse(IrctcPageClock.apiSampleConsistent(-1_200L, 8_000L))
    }


    @Test
    fun persistedLine_garbage_is_null() {
        assertNull(NtpClockSync.parsePersistedLine(""))
        assertNull(NtpClockSync.parsePersistedLine("not-a-number|1|2"))
        assertNull(NtpClockSync.parsePersistedLine("|1|2"))
    }
}
