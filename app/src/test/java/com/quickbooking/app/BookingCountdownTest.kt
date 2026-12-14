package com.quickbooking.app

import com.quickbooking.app.ui.webview.BookingCountdown
import com.quickbooking.app.ui.webview.BookingCountdown.IST
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class BookingCountdownTest {

    private val journeyDate: LocalDate = LocalDate.of(2026, 3, 15)

    private fun epochAt(date: LocalDate, time: LocalTime): Long =
        ZonedDateTime.of(date, time, IST).toInstant().toEpochMilli()

    private fun targetFor(quota: String, travelClass: String): BookingCountdown.Target =
        requireNotNull(BookingCountdown.targetFor(journeyDate, quota, travelClass)) {
            "Expected a target for quota='$quota', class='$travelClass'"
        }

    @Test
    fun tatkalAcOpensAt10IstTheDayBeforeJourney() {
        val target = targetFor("TATKAL", "3A")

        assertEquals("TATKAL AC", target.label)
        assertEquals(epochAt(journeyDate.minusDays(1), LocalTime.of(10, 0)), target.epochMillis)
    }

    @Test
    fun tatkalSleeperOpensAt11Ist() {
        val target = targetFor("TATKAL", "SL")

        assertEquals("TATKAL", target.label)
        assertEquals(epochAt(journeyDate.minusDays(1), LocalTime.of(11, 0)), target.epochMillis)
    }

    @Test
    fun premiumTatkalUsesSameRulesAsTatkal() {
        val regularAc = targetFor("TATKAL", "2A")
        val premiumAc = targetFor("PREMIUM TATKAL", "2A")

        assertEquals(regularAc.label, premiumAc.label)
        assertEquals(regularAc.epochMillis, premiumAc.epochMillis)

        val premiumSleeper = targetFor("PT", "SL")
        assertEquals("TATKAL", premiumSleeper.label)
        assertEquals(
            epochAt(journeyDate.minusDays(1), LocalTime.of(11, 0)),
            premiumSleeper.epochMillis
        )
    }

    @Test
    fun generalOpens60DaysBeforeAt8Ist() {
        val target = targetFor("GENERAL", "SL")

        assertEquals("GENERAL", target.label)
        assertEquals(epochAt(journeyDate.minusDays(60), LocalTime.of(8, 0)), target.epochMillis)
    }

    @Test
    fun unknownQuotaFallsBackToGeneral() {
        val target = targetFor("LADIES", "3A")

        assertEquals("GENERAL", target.label)
        assertEquals(epochAt(journeyDate.minusDays(60), LocalTime.of(8, 0)), target.epochMillis)
    }

    @Test
    fun blankClassWithTatkalBehavesAsAc() {
        // Shared matrix (Models/TatkalPreWarm/JS): only SL/FC/2S open 11:00;
        // blank/other classes align to the 10:00 AC opening.
        val target = targetFor("TATKAL", "   ")

        assertEquals("TATKAL AC", target.label)
        assertEquals(epochAt(journeyDate.minusDays(1), LocalTime.of(10, 0)), target.epochMillis)
    }

    @Test
    fun quotaAndClassAreNormalized() {
        val target = targetFor("  premium tatkal ", " 3a ")

        assertEquals("TATKAL AC", target.label)
        assertEquals(epochAt(journeyDate.minusDays(1), LocalTime.of(10, 0)), target.epochMillis)
    }

    @Test
    fun formatReturnsOpenWhenCountdownHasPassed() {
        assertEquals("OPEN", BookingCountdown.format(0))
        assertEquals("OPEN", BookingCountdown.format(-1_000))
    }

    @Test
    fun formatUnderADayKeepsHoursMinutesSeconds() {
        assertEquals("T-00:00:45", BookingCountdown.format(45_000))
        assertEquals("T-01:02:03", BookingCountdown.format(3_723_000))
    }

    @Test
    fun formatUsesDaysAt24HoursOrMore() {
        assertEquals("T-1d 00:00:00", BookingCountdown.format(86_400_000))
        assertEquals("T-1d 01:01:01", BookingCountdown.format(90_061_000))
    }

    @Test
    fun formatClockRendersIstWithAmPm() {
        assertEquals(
            "10:00:05 AM",
            BookingCountdown.formatClock(Instant.parse("2026-01-15T04:30:05Z").toEpochMilli())
        )
        assertEquals(
            "09:15:30 PM",
            BookingCountdown.formatClock(Instant.parse("2026-01-15T15:45:30Z").toEpochMilli())
        )
    }
}
