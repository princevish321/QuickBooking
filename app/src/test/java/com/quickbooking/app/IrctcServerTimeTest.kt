package com.quickbooking.app

import com.quickbooking.app.data.model.TatkalPreWarm
import com.quickbooking.app.ui.webview.BookingCountdown
import com.quickbooking.app.ui.webview.IrctcPageClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Deterministic contract tests for the IRCTC server-clock changes:
 * bracket header form (`10-Dec-2026 [18:28:42]`), bare pill delta
 * format (`+8.0s` / `±0.1s`, no parentheses), and the corrected-time
 * Tatkal trigger math (`irctcTime = deviceTime + offsetMs`).
 *
 * Pure seams only (no Android Context / Robolectric): [IrctcPageClock]
 * parsing/formatting, [TatkalPreWarm] window math and
 * [BookingCountdown] targets.
 */
class IrctcServerTimeTest {

    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")

    private fun epochOf(
        y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int
    ): Long = LocalDateTime.of(y, mo, d, h, mi, s).atZone(ist).toInstant().toEpochMilli()

    /** 2026-12-10 18:28:42 IST — the IRCTC header reading used below. */
    private val serverReadingMs: Long = epochOf(2026, 12, 10, 18, 28, 42)

    /** Device clock exactly 8s behind IRCTC: 18:28:34 IST. */
    private val deviceNowMs: Long = epochOf(2026, 12, 10, 18, 28, 34)

    // ---------- Bracket header form ----------

    @Test
    fun parse_bracketFormWithSpace_offsetIsExactlyPlus8s() {
        val parsed = IrctcPageClock.parseHeaderClockText("10-Dec-2026 [18:28:42]", deviceNowMs)
        assertNotNull(parsed)
        assertEquals(serverReadingMs, parsed)
        assertEquals(8_000L, IrctcPageClock.offsetFromPageTime(parsed!!, deviceNowMs))
    }

    @Test
    fun parse_bracketFormWithoutSpace() {
        val parsed = IrctcPageClock.parseHeaderClockText("10-Dec-2026[18:28:42]", deviceNowMs)
        assertNotNull(parsed)
        assertEquals(serverReadingMs, parsed)
        assertEquals(8_000L, IrctcPageClock.offsetFromPageTime(parsed!!, deviceNowMs))
    }

    @Test
    fun parse_bracketForm_dateComesFromTextNotDeviceNow() {
        // Device "today" is Dec 11; the bracket form must still yield Dec 10
        // (a time-only fallback anchored to deviceNow would give Dec 11).
        val nextDayDeviceNow = epochOf(2026, 12, 11, 9, 0, 0)
        assertEquals(
            serverReadingMs,
            IrctcPageClock.parseHeaderClockText("10-Dec-2026 [18:28:42]", nextDayDeviceNow)
        )
        assertEquals(
            serverReadingMs,
            IrctcPageClock.parseHeaderClockText("10-Dec-2026[18:28:42]", nextDayDeviceNow)
        )
    }

    @Test
    fun parse_bracketForm_embeddedInHeaderText() {
        assertEquals(
            serverReadingMs,
            IrctcPageClock.parseHeaderClockText("IRCTC 10-Dec-2026 [18:28:42] IST", deviceNowMs)
        )
    }

    // ---------- Bare delta / pill format ----------

    @Test
    fun formatDelta_bareFormatAndBoundaries() {
        assertNull(IrctcPageClock.formatDelta(null))
        // |ms| <= 150 -> bare ±0.1s (no parentheses).
        assertEquals("±0.1s", IrctcPageClock.formatDelta(0L))
        assertEquals("±0.1s", IrctcPageClock.formatDelta(150L))
        assertEquals("±0.1s", IrctcPageClock.formatDelta(-150L))
        assertEquals("±0.1s", IrctcPageClock.formatDelta(-149L))
        // Just past the boundary: one decimal, signed, bare.
        assertEquals("+0.2s", IrctcPageClock.formatDelta(151L))
        assertEquals("-0.2s", IrctcPageClock.formatDelta(-151L))
        assertEquals("+8.0s", IrctcPageClock.formatDelta(8_000L))
        assertEquals("-0.5s", IrctcPageClock.formatDelta(-500L))
        assertEquals("+1.8s", IrctcPageClock.formatDelta(1_800L))
        assertEquals("-1.2s", IrctcPageClock.formatDelta(-1_200L))
        assertEquals("+0.4s", IrctcPageClock.formatDelta(443L))
    }

    @Test
    fun formatPillClock_bareDeltaSuffix() {
        val corrected = epochOf(2026, 12, 10, 18, 28, 42)
        assertEquals("18:28:42 +8.0s", IrctcPageClock.formatPillClock(corrected, 8_000L))
        assertEquals("18:28:42 ±0.1s", IrctcPageClock.formatPillClock(corrected, 100L))
        assertEquals("18:28:42 -1.2s", IrctcPageClock.formatPillClock(corrected, -1_200L))
        assertEquals("18:28:42", IrctcPageClock.formatPillClock(corrected, null))
    }

    // ---------- Trigger math: correctedNow = deviceNow + offset ----------

    @Test
    fun correctedNow_atLocal095949_isIrctc095957() {
        val offsetMs = 8_000L
        val local095949 = epochOf(2026, 12, 10, 9, 59, 49)
        val correctedNow = local095949 + offsetMs

        // IRCTC instant 09:59:57 is reached on the device clock at 09:59:49.
        assertEquals(epochOf(2026, 12, 10, 9, 59, 57), correctedNow)
        assertEquals(epochOf(2026, 12, 10, 9, 59, 57) - offsetMs, local095949)

        // The corrected instant renders as 09:59:57 IST (pill + countdown clock).
        assertEquals("09:59:57 +8.0s", IrctcPageClock.formatPillClock(correctedNow, offsetMs))
        assertEquals("09:59:57 AM", BookingCountdown.formatClock(correctedNow))

        // Three corrected seconds remain before the 10:00 AC Tatkal opening.
        val target = BookingCountdown.targetFor(LocalDate.of(2026, 12, 11), "TQ", "3A")
        assertNotNull(target)
        assertEquals(epochOf(2026, 12, 10, 10, 0, 0), target!!.epochMillis)
        assertEquals("T-00:00:03", BookingCountdown.format(target.epochMillis - correctedNow))
        // Device-side trigger instant for the 10:00 opening is local 09:59:52.
        assertEquals(
            epochOf(2026, 12, 10, 9, 59, 52),
            target.epochMillis - offsetMs
        )
    }

    @Test
    fun tatkalPreWarm_windowStartDeviceEpoch_subtractsOffset() {
        val offsetMs = 8_000L
        val zone = IrctcPageClock.IST_ZONE
        val nowDevice = epochOf(2026, 12, 10, 9, 0, 0)

        // AC Tatkal opens 10:00 IRCTC; pre-warm starts 09:57:00 IRCTC.
        // On a device clock 8s behind, that instant occurs at device 09:56:52.
        val windowStartDevice = TatkalPreWarm.nextWindowStartDeviceEpochMs(
            nowDevice, offsetMs, "3A", "TQ", zone
        )
        assertEquals(epochOf(2026, 12, 10, 9, 56, 52), windowStartDevice)
        assertEquals(epochOf(2026, 12, 10, 9, 57, 0), windowStartDevice + offsetMs)

        // Auto-go (window start + 30s, server side) maps the same way.
        val autoGoDevice = TatkalPreWarm.preWarmAutoGoEpochMs(
            nowDevice, offsetMs, "3A", "TQ", zone
        )
        assertEquals(epochOf(2026, 12, 10, 9, 57, 22), autoGoDevice)
        assertEquals(epochOf(2026, 12, 10, 9, 57, 30), autoGoDevice + offsetMs)
    }

    @Test
    fun tatkalPreWarm_negativeOffset_shiftsDeviceInstantLater() {
        // Device 5s ahead of IRCTC: pre-warm start (09:57:00 IRCTC) occurs
        // on the device clock at 09:57:05.
        val windowStartDevice = TatkalPreWarm.nextWindowStartDeviceEpochMs(
            epochOf(2026, 12, 10, 9, 0, 0), -5_000L, "3A", "TQ", IrctcPageClock.IST_ZONE
        )
        assertEquals(epochOf(2026, 12, 10, 9, 57, 5), windowStartDevice)
        assertEquals(epochOf(2026, 12, 10, 9, 57, 0), windowStartDevice - 5_000L)
    }
}
