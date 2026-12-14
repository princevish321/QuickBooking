package com.quickbooking.app

import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.ui.availability.centeredDateIndex
import com.quickbooking.app.ui.home.FormHealth
import com.quickbooking.app.ui.rehearsal.nextOccurrenceEpochMs
import com.quickbooking.app.ui.slots.ActiveSlotSet
import com.quickbooking.app.ui.slots.activeSlotKeyFromProcessName
import com.quickbooking.app.ui.slots.duplicateUserIdWarning
import com.quickbooking.app.ui.webview.NtpClockSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Sub-agent 4 contracts: FormHealth readiness, rehearsal simulated clock,
 * SA3 duplicate-UserID warning + centeredDateIndex (both landed), and the
 * MultiSlotActiveService active-slot set. Plain JUnit, pure logic only.
 */
class ReliabilityRehearsalSecurityTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 10)
    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")

    private fun profile(
        date: String = "11-12-2026",
        passengers: List<Passenger> = listOf(Passenger(name = "Asha Rao", age = 30)),
        username: String = "asha1",
        password: String = "secret",
        loginManually: Boolean = false
    ): BookingProfile = BookingProfile(
        journey = Journey(
            date = date,
            username = username,
            password = password,
            loginManually = loginManually
        ),
        passengers = passengers
    )

    // --- FormHealth -------------------------------------------------------

    @Test
    fun formHealth_pastDate_notReady() {
        val health = FormHealth.evaluate(profile(date = "09-12-2026"), today)
        assertFalse(health.ready)
        assertEquals(listOf("Date is in the past"), health.reasons)
    }

    @Test
    fun formHealth_todayAndFuture_notPastReason() {
        assertTrue(FormHealth.evaluate(profile(date = "10-12-2026"), today).ready)
        assertTrue(FormHealth.evaluate(profile(date = "11-12-2026"), today).ready)
    }

    @Test
    fun formHealth_invalidDate_notReady() {
        val health = FormHealth.evaluate(profile(date = "31-02-2026"), today)
        assertFalse(health.ready)
        assertTrue(health.reasons.contains("Date is in the past"))
    }

    @Test
    fun formHealth_noPassengers() {
        val health = FormHealth.evaluate(profile(passengers = emptyList()), today)
        assertFalse(health.ready)
        assertEquals(listOf("No passengers added"), health.reasons)
    }

    @Test
    fun formHealth_incompletePassenger() {
        val incomplete = listOf(
            Passenger(name = "", age = 30),
            Passenger(name = "   ", age = 30),
            Passenger(name = "Asha", age = null),
            Passenger(name = "Asha", age = 0),
            Passenger(name = "Asha", age = -1)
        )
        for (passenger in incomplete) {
            val health = FormHealth.evaluate(
                profile(passengers = listOf(Passenger(name = "Ok", age = 40), passenger)),
                today
            )
            assertFalse("passenger=$passenger", health.ready)
            assertEquals(listOf("Passenger details incomplete"), health.reasons)
        }
    }

    @Test
    fun formHealth_missingCredentials() {
        for ((user, pass) in listOf("" to "secret", "asha1" to "", " " to " ")) {
            val health = FormHealth.evaluate(profile(username = user, password = pass), today)
            assertFalse(health.ready)
            assertEquals(listOf("Missing IRCTC username/password"), health.reasons)
        }
    }

    @Test
    fun formHealth_manualLogin_skipsStoredCredentials() {
        val health = FormHealth.evaluate(
            profile(username = "", password = "", loginManually = true),
            today
        )
        assertTrue(health.ready)
    }

    @Test
    fun formHealth_readyProfile() {
        val health = FormHealth.evaluate(profile(), today)
        assertTrue(health.ready)
        assertTrue(health.reasons.isEmpty())
        assertEquals(health.reasons.isEmpty(), health.ready)
    }

    // --- Simulated offset + next occurrence -------------------------------

    @Test
    fun simulatedOffsetFor_math() {
        assertEquals(6_000L, NtpClockSync.simulatedOffsetFor(10_000L, 4_000L))
        assertEquals(-6_000L, NtpClockSync.simulatedOffsetFor(4_000L, 10_000L))
        assertEquals(0L, NtpClockSync.simulatedOffsetFor(7_500L, 7_500L))
    }

    private fun epochAt(date: LocalDate, hour: Int, minute: Int, second: Int): Long =
        ZonedDateTime.of(date, java.time.LocalTime.of(hour, minute, second), ist)
            .toInstant().toEpochMilli()

    @Test
    fun nextOccurrence_futureToday_staysToday() {
        val now = epochAt(today, 9, 0, 0)
        assertEquals(
            epochAt(today, 9, 59, 50),
            nextOccurrenceEpochMs(now, 9, 59, 50)
        )
    }

    @Test
    fun nextOccurrence_pastToday_rollsToTomorrow() {
        val now = epochAt(today, 10, 0, 0)
        assertEquals(
            epochAt(today.plusDays(1), 9, 59, 50),
            nextOccurrenceEpochMs(now, 9, 59, 50)
        )
        // Late evening target already gone -> tomorrow.
        assertEquals(
            epochAt(today.plusDays(1), 7, 59, 50),
            nextOccurrenceEpochMs(epochAt(today, 23, 30, 0), 7, 59, 50)
        )
    }

    @Test
    fun nextOccurrence_sixtySecondGuard() {
        // 61s and exactly 60s ahead: today. 50s ahead: inside guard -> tomorrow.
        assertEquals(
            epochAt(today, 9, 59, 50),
            nextOccurrenceEpochMs(epochAt(today, 9, 58, 49), 9, 59, 50)
        )
        assertEquals(
            epochAt(today, 9, 59, 50),
            nextOccurrenceEpochMs(epochAt(today, 9, 58, 50), 9, 59, 50)
        )
        assertEquals(
            epochAt(today.plusDays(1), 9, 59, 50),
            nextOccurrenceEpochMs(epochAt(today, 9, 59, 0), 9, 59, 50)
        )
    }

    // --- SA3 contracts (landed) -------------------------------------------

    @Test
    fun duplicateUserIdWarning_cases() {
        assertNull(duplicateUserIdWarning(emptyList()))
        assertNull(duplicateUserIdWarning(listOf("asha", "ravi", "meena")))
        assertNull(duplicateUserIdWarning(listOf("", "  ", "asha")))
        val warning = duplicateUserIdWarning(listOf("Asha", "ravi", " asha "))
        assertEquals(
            "Same IRCTC ID selected on multiple slots — IRCTC may block simultaneous logins",
            warning
        )
        assertTrue(duplicateUserIdWarning(listOf("x", "y", "X")) != null)
    }

    @Test
    fun centeredDateIndex_cases() {
        assertEquals(0, centeredDateIndex(0, 10))
        assertEquals(5, centeredDateIndex(5, 10))
        assertEquals(9, centeredDateIndex(9, 10))
        // Clamped into range.
        assertEquals(9, centeredDateIndex(15, 10))
        assertEquals(0, centeredDateIndex(-3, 10))
        // Empty/negative counts degrade to 0.
        assertEquals(0, centeredDateIndex(3, 0))
        assertEquals(0, centeredDateIndex(3, -5))
    }

    // --- MultiSlotActiveService slot set -----------------------------------

    @Test
    fun activeSlotKeyFromProcessName_cases() {
        assertEquals("slot1", activeSlotKeyFromProcessName("com.quickbooking.app:slot1"))
        assertEquals("slot4", activeSlotKeyFromProcessName("com.quickbooking.app:slot4"))
        assertEquals("main", activeSlotKeyFromProcessName("com.quickbooking.app"))
        assertEquals("main", activeSlotKeyFromProcessName(null))
        assertEquals("main", activeSlotKeyFromProcessName("  "))
        assertEquals("main", activeSlotKeyFromProcessName("com.quickbooking.app:"))
    }

    @Test
    fun activeSlotSet_stopsOnlyWhenLastRemoved() {
        val set = ActiveSlotSet()
        assertTrue(set.isEmpty)
        // Slot-process birth + slot-activity start are the same key: idempotent.
        set.add("slot1")
        set.add("slot1")
        set.add("slot2")
        assertFalse(set.remove("slot1"))
        assertTrue(set.contains("slot2"))
        assertFalse(set.isEmpty)
        assertTrue(set.remove("slot2"))
        assertTrue(set.isEmpty)
        // Removing an absent slot when already empty reports empty.
        assertTrue(set.remove("slot9"))
        // Blank key is the stable "main" session.
        set.add("")
        assertTrue(set.contains("main"))
        assertTrue(set.remove(""))
    }
}
