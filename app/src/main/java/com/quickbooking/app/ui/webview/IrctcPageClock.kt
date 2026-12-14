package com.quickbooking.app.ui.webview

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * IRCTC's own website clock is the Tatkal authority: booking windows open
 * on IRCTC server time, not the phone's (possibly skewed) local clock.
 * This object parses the live IST timestamp rendered inside IRCTC's page
 * header (see AutoFillScript's `irctcClock` bridge event) and formats the
 * top-bar pill as `HH:MM:SS +1.8s` / `HH:MM:SS ±0.1s` so the exact delta
 * between the phone clock and IRCTC's clock is always visible.
 *
 * Offset semantics match the rest of the app: `irctcTime = deviceTime +
 * offsetMs`.
 */
object IrctcPageClock {

    val IST_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

    private val PILL_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)

    private const val MAX_SANE_OFFSET_MS = 6L * 3_600_000L

    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )

    // DD-MMM-YYYY [HH:MM:SS] (bracket form, space before [ optional)
    private val RE_NAME_BRACKET = Regex(
        """(\d{1,2})[- ]([A-Za-z]{3,9})[- ](\d{4})\s*\[\s*(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?\s*]"""
    )
    // DD-MMM-YYYY HH:MM:SS [AM/PM]  (also "Thu, 10 Dec 2026 17:52:35")
    private val RE_NAME = Regex(
        """(\d{1,2})[- ]([A-Za-z]{3,9})[- ](\d{4})[,\s]+(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?"""
    )
    // DD/MM/YYYY HH:MM:SS [AM/PM] (Indian day-first convention)
    private val RE_NUMERIC = Regex(
        """(\d{1,2})[-/](\d{1,2})[-/](\d{4})[,\s]+(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?"""
    )
    // YYYY-MM-DD HH:MM:SS [AM/PM]
    private val RE_ISO = Regex(
        """(\d{4})-(\d{1,2})-(\d{1,2})[ T](\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?"""
    )
    // HH:MM:SS [AM/PM] (header-only; anchored to the IST date of deviceNowMs)
    private val RE_TIME_ONLY = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?"""
    )

    /**
     * Extracts an IRCTC header timestamp from [raw] text and returns its
     * epoch ms (IST), or null when no valid date/time is present.
     * Time-only strings anchor to the IST calendar date of [deviceNowMs].
     */
    fun parseHeaderClockText(raw: String, deviceNowMs: Long = System.currentTimeMillis()): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        RE_NAME_BRACKET.find(text)?.let { m ->
            val month = MONTHS[m.groupValues[2].lowercase(Locale.ENGLISH).take(3)]
                ?: MONTHS[m.groupValues[2].lowercase(Locale.ENGLISH)]
            if (month != null) {
                buildEpochMs(
                    year = m.groupValues[3].toInt(),
                    month = month,
                    day = m.groupValues[1].toInt(),
                    hour = m.groupValues[4].toInt(),
                    minute = m.groupValues[5].toInt(),
                    second = m.groupValues[6].toInt(),
                    amPm = m.groupValues.getOrNull(7).orEmpty()
                )?.let { return it }
            }
        }

        RE_NAME.find(text)?.let { m ->
            val month = MONTHS[m.groupValues[2].lowercase(Locale.ENGLISH).take(3)]
                ?: MONTHS[m.groupValues[2].lowercase(Locale.ENGLISH)]
            if (month != null) {
                buildEpochMs(
                    year = m.groupValues[3].toInt(),
                    month = month,
                    day = m.groupValues[1].toInt(),
                    hour = m.groupValues[4].toInt(),
                    minute = m.groupValues[5].toInt(),
                    second = m.groupValues[6].toInt(),
                    amPm = m.groupValues.getOrNull(7).orEmpty()
                )?.let { return it }
            }
        }

        RE_NUMERIC.find(text)?.let { m ->
            var a = m.groupValues[1].toInt()
            var b = m.groupValues[2].toInt()
            // Indian day-first, unless only month-first can be valid.
            if (a > 12 && b <= 12) {
                // day=a, month=b (already)
            } else if (b > 12 && a <= 12) {
                val tmp = a; a = b; b = tmp
            }
            buildEpochMs(
                year = m.groupValues[3].toInt(),
                month = b,
                day = a,
                hour = m.groupValues[4].toInt(),
                minute = m.groupValues[5].toInt(),
                second = m.groupValues[6].toInt(),
                amPm = m.groupValues.getOrNull(7).orEmpty()
            )?.let { return it }
        }

        RE_ISO.find(text)?.let { m ->
            buildEpochMs(
                year = m.groupValues[1].toInt(),
                month = m.groupValues[2].toInt(),
                day = m.groupValues[3].toInt(),
                hour = m.groupValues[4].toInt(),
                minute = m.groupValues[5].toInt(),
                second = m.groupValues[6].toInt(),
                amPm = m.groupValues.getOrNull(7).orEmpty()
            )?.let { return it }
        }

        RE_TIME_ONLY.find(text)?.let { m ->
            val date = Instant.ofEpochMilli(deviceNowMs).atZone(IST_ZONE).toLocalDate()
            buildEpochMs(
                year = date.year,
                month = date.monthValue,
                day = date.dayOfMonth,
                hour = m.groupValues[1].toInt(),
                minute = m.groupValues[2].toInt(),
                second = m.groupValues[3].toInt(),
                amPm = m.groupValues.getOrNull(4).orEmpty()
            )?.let { return it }
        }

        return null
    }

    private fun buildEpochMs(
        year: Int, month: Int, day: Int,
        hour: Int, minute: Int, second: Int,
        amPm: String
    ): Long? {
        var h = hour
        val ap = amPm.trim().uppercase(Locale.ENGLISH)
        if (ap == "AM" || ap == "PM") {
            if (h !in 1..12) return null
            h = when {
                ap == "AM" && h == 12 -> 0
                ap == "PM" && h == 12 -> 12
                ap == "PM" -> h + 12
                else -> h
            }
        } else if (h !in 0..23) {
            return null
        }
        if (minute !in 0..59 || second !in 0..59) return null
        val dateTime = try {
            LocalDateTime.of(year, month, day, h, minute, second)
        } catch (_: Exception) {
            return null
        }
        return dateTime.atZone(IST_ZONE).toInstant().toEpochMilli()
    }

    /** `irctcOffsetMs = irctcPageTimeMs - deviceNowMs` (same sampling instant). */
    fun offsetFromPageTime(pageMs: Long, deviceNowMs: Long): Long = pageMs - deviceNowMs

    /**
     * API-sample consistency gate (pure): an NGET `timeStamp` sample may
     * refine an established backend base only when it agrees within ±2s;
     * with no base yet every sane sample may establish one. Protects the
     * Tier-1 backend offset from CDN-cached API timestamps (~device time).
     */
    fun apiSampleConsistent(apiOffsetMs: Long, backendBaseMs: Long?): Boolean =
        backendBaseMs == null || abs(apiOffsetMs - backendBaseMs) <= 2_000L

    /** Sanity bound: a header mis-parse must never yank the Tatkal trigger hours away. */
    fun isSaneOffset(offsetMs: Long): Boolean = abs(offsetMs) <= MAX_SANE_OFFSET_MS

    /**
     * Bare signed delta for the pill (no parentheses): `±0.1s` within
     * 150 ms of the phone clock, otherwise `+X.Xs`/`-X.Xs` with one decimal.
     * Null offset (never synced) → null.
     */
    fun formatDelta(offsetMs: Long?): String? {
        if (offsetMs == null) return null
        val absMs = abs(offsetMs)
        if (absMs <= 150L) return "±0.1s"
        val sign = if (offsetMs >= 0) "+" else "-"
        return "$sign${String.format(Locale.US, "%.1f", absMs / 1000.0)}s"
    }

    /**
     * Top-pill clock text (without the ⏱ glyph): corrected IST time plus
     * the real offset delta, e.g. `17:52:37 +1.8s` or `17:52:35 ±0.1s`.
     */
    fun formatPillClock(correctedMs: Long, offsetMs: Long?): String {
        val time = Instant.ofEpochMilli(correctedMs).atZone(IST_ZONE).format(PILL_FMT)
        val delta = formatDelta(offsetMs)
        return if (delta != null) "$time $delta" else time
    }

    /** Local date helper for tests/callers anchoring time-only strings. */
    fun istDateOf(epochMs: Long): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(IST_ZONE).toLocalDate()
}

/** One IRCTC page-clock observation: measured offset + when it was
 *  received (elapsed-realtime domain, for freshness checks). */
data class IrctcPageClockSample(
    val offsetMs: Long,
    val receivedElapsedMs: Long,
    /** True for NGET API `timeStamp` samples (can be CDN-cached, hence
     *  consistency-gated in the VM); false for DOM bracket-clock samples. */
    val fromApi: Boolean = false
)
