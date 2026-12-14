package com.quickbooking.app.ui.webview

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure countdown helpers for a journey's booking window.
 *
 * IRCTC opens Tatkal booking one day before the journey (10:00 IST for AC
 * classes, 11:00 IST otherwise) and general booking 60 days before at 08:00 IST.
 */
object BookingCountdown {

    data class Target(val label: String, val epochMillis: Long)

    val IST: ZoneId = ZoneId.of("Asia/Kolkata")

    private val CLOCK_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.ENGLISH).withZone(IST)

    private val TATKAL_AC_OPENING: LocalTime = LocalTime.of(10, 0)
    private val TATKAL_NON_AC_OPENING: LocalTime = LocalTime.of(11, 0)
    private val GENERAL_OPENING: LocalTime = LocalTime.of(8, 0)

    private const val GENERAL_DAYS_BEFORE = 60L

    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 60L * SECONDS_PER_MINUTE
    private const val SECONDS_PER_DAY = 24L * SECONDS_PER_HOUR

    // Shared matrix with TatkalPreWarm/BookingOptions/AutoFillScript:
    // TQ/PT opens 11:00 only for SL/FC/2S; every other class (AC list,
    // EA/EV/VC/VS, blank) opens 10:00. (Previously blank/VS fell to
    // 11:00 here while every other subsystem used 10:00.)
    private val NON_AC_CLASSES = setOf("SL", "FC", "2S")
    private val TATKAL_QUOTA_CODES = setOf("TQ", "PT")

    fun targetFor(journeyDate: LocalDate, quota: String, travelClass: String): Target? {
        val normalizedQuota = normalize(quota)
        val normalizedClass = normalize(travelClass)

        if (isTatkal(normalizedQuota)) {
            val isAc = normalizedClass !in NON_AC_CLASSES
            val openingTime = if (isAc) TATKAL_AC_OPENING else TATKAL_NON_AC_OPENING
            return Target(
                label = if (isAc) "TATKAL AC" else "TATKAL",
                epochMillis = epochMillisAt(journeyDate.minusDays(1), openingTime)
            )
        }

        return Target(
            label = "GENERAL",
            epochMillis = epochMillisAt(journeyDate.minusDays(GENERAL_DAYS_BEFORE), GENERAL_OPENING)
        )
    }

    fun format(remainingMs: Long): String {
        if (remainingMs <= 0L) return "OPEN"

        val totalSeconds = remainingMs / 1_000L
        val days = totalSeconds / SECONDS_PER_DAY
        val hours = (totalSeconds % SECONDS_PER_DAY) / SECONDS_PER_HOUR
        val minutes = (totalSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        val seconds = totalSeconds % SECONDS_PER_MINUTE

        return if (days > 0L) {
            "T-%dd %02d:%02d:%02d".format(Locale.ROOT, days, hours, minutes, seconds)
        } else {
            "T-%02d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
        }
    }

    fun formatClock(epochMillis: Long): String =
        CLOCK_FORMAT.format(Instant.ofEpochMilli(epochMillis))

    private fun normalize(value: String): String = value.trim().uppercase(Locale.ROOT)

    private fun isTatkal(quota: String): Boolean =
        quota in TATKAL_QUOTA_CODES || quota.contains("TATKAL")

    private fun epochMillisAt(date: LocalDate, time: LocalTime): Long =
        ZonedDateTime.of(date, time, IST).toInstant().toEpochMilli()
}
