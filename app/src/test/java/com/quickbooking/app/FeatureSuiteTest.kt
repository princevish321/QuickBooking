package com.quickbooking.app

import com.quickbooking.app.data.local.BackupCodec
import com.quickbooking.app.data.model.AlternateQuota
import com.quickbooking.app.data.model.BackupClassOrder
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.IrctcPing
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.MasterPassenger
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PingLevel
import com.quickbooking.app.data.model.PinnedSeatDrop
import com.quickbooking.app.data.model.PnrRecord
import com.quickbooking.app.data.model.SeatDropPolicy
import com.quickbooking.app.data.model.TatkalPreWarm
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.model.quotaDisplayName
import com.quickbooking.app.data.remote.parsePnrHtml
import com.quickbooking.app.data.remote.parsePnrJson
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Pins the feature-suite contracts (pre-warm/dry-run/backup classes,
 * CURR_AVBL quota, encrypted backup codec, PNR parsers, payload mapping).
 *
 * Boundary note (verified against data/model/FeatureModels.kt):
 * TatkalPreWarm AC tatkal (3A/TQ) opens 10:00 with LEAD_MINUTES=3, so the
 * pre-warm window starts 09:57. 09:56 is therefore still BEFORE the window
 * (isWithinWindow=false, next start = today 09:57); 09:57/09:58 are within.
 */
class FeatureSuiteTest {

    private val kolkata: ZoneId = ZoneId.of("Asia/Kolkata")
    private val testDate: LocalDate = LocalDate.of(2026, 12, 22)

    private fun epochMs(date: LocalDate, hour: Int, minute: Int): Long =
        date.atTime(hour, minute).atZone(kolkata).toInstant().toEpochMilli()

    private fun assertThrowsException(block: () -> Unit) {
        try {
            block()
            fail("Expected an exception but none was thrown")
        } catch (expected: Exception) {
            // Wrong password / tampered / garbage input must fail closed.
        }
    }

    private fun tamperedEnvelope(envelope: String): String {
        val dataIdx = envelope.indexOf("data")
        val approxDataStart = if (dataIdx >= 0) {
            val colon = envelope.indexOf(':', dataIdx)
            val quote = if (colon >= 0) envelope.indexOf('"', colon + 1) else -1
            if (quote >= 0) quote + 3 else envelope.length / 2
        } else {
            envelope.length / 2
        }
        val idx = approxDataStart.coerceIn(0, envelope.lastIndex)
        val replacement = if (envelope[idx] == 'A') 'B' else 'A'
        return envelope.substring(0, idx) + replacement + envelope.substring(idx + 1)
    }

    // ---------------------------------------------------------------- IrctcPing

    @Test
    fun irctcPingThresholdsGoodOkSlowUnknown() {
        assertEquals(PingLevel.GOOD, IrctcPing.levelFor(0L))
        assertEquals(PingLevel.GOOD, IrctcPing.levelFor(1L))
        assertEquals(PingLevel.GOOD, IrctcPing.levelFor(119L))
        assertEquals(PingLevel.OK, IrctcPing.levelFor(120L))
        assertEquals(PingLevel.OK, IrctcPing.levelFor(350L))
        assertEquals(PingLevel.SLOW, IrctcPing.levelFor(351L))
        assertEquals(PingLevel.SLOW, IrctcPing.levelFor(10_000L))
        assertEquals(PingLevel.UNKNOWN, IrctcPing.levelFor(null))
        assertEquals(PingLevel.UNKNOWN, IrctcPing.levelFor(-1L))
    }

    @Test
    fun irctcPingLabels() {
        assertEquals("0ms", IrctcPing.label(0L))
        assertEquals("119ms", IrctcPing.label(119L))
        assertEquals("120ms", IrctcPing.label(120L))
        assertEquals("350ms", IrctcPing.label(350L))
        assertEquals("351ms", IrctcPing.label(351L))
        // Unknown label is "<em-dash U+2014> ms" (4 chars), for both null and negative.
        val unknownNull = IrctcPing.label(null)
        assertEquals(4, unknownNull.length)
        assertEquals(0x2014, unknownNull[0].code)
        assertTrue(unknownNull.endsWith(" ms"))
        assertEquals(unknownNull, IrctcPing.label(-1L))
    }

    // ------------------------------------------------------------ TatkalPreWarm

    @Test
    fun tatkalOpenMinutesMatrixAndLead() {
        assertEquals(3, TatkalPreWarm.LEAD_MINUTES)
        // Tatkal/Premium Tatkal AC opens 10:00 = 600.
        assertEquals(600, TatkalPreWarm.openMinutes("3A", "TQ"))
        assertEquals(600, TatkalPreWarm.openMinutes("3A", "PT"))
        assertEquals(600, TatkalPreWarm.openMinutes("3E", "TATKAL (TQ)"))
        assertEquals(600, TatkalPreWarm.openMinutes("1A", "PREMIUM TATKAL (PT)"))
        // Tatkal Non-AC (SL/FC/2S) opens 11:00 = 660.
        assertEquals(660, TatkalPreWarm.openMinutes("SL", "TQ"))
        assertEquals(660, TatkalPreWarm.openMinutes("FC", "TQ"))
        assertEquals(660, TatkalPreWarm.openMinutes("2S", "PT"))
        // Everything else (GN / blank / CURR_AVBL) opens 08:00 = 480.
        assertEquals(480, TatkalPreWarm.openMinutes("3E", "GN"))
        assertEquals(480, TatkalPreWarm.openMinutes("SL", "GN"))
        assertEquals(480, TatkalPreWarm.openMinutes("SL", "GENERAL (GN)"))
        assertEquals(480, TatkalPreWarm.openMinutes("3A", ""))
        assertEquals(480, TatkalPreWarm.openMinutes("3A", "CURR_AVBL"))

        assertTrue(TatkalPreWarm.isTatkalWindow("3A", "TQ"))
        assertTrue(TatkalPreWarm.isTatkalWindow("SL", "PT"))
        assertTrue(TatkalPreWarm.isTatkalWindow("SL", "PREMIUM TATKAL (PT)"))
        assertFalse(TatkalPreWarm.isTatkalWindow("3A", "GN"))
        assertFalse(TatkalPreWarm.isTatkalWindow("3A", "CURR_AVBL"))
        assertFalse(TatkalPreWarm.isTatkalWindow("3A", ""))
    }

    @Test
    fun tatkalWindowStartEpochMsAcNonAcAndGeneral() {
        val anyTimeThatDay = epochMs(testDate, 0, 0)
        assertEquals(
            epochMs(testDate, 9, 57),
            TatkalPreWarm.windowStartEpochMs(anyTimeThatDay, "3A", "TQ", kolkata)
        )
        assertEquals(
            epochMs(testDate, 9, 57),
            TatkalPreWarm.windowStartEpochMs(anyTimeThatDay, "2A", "PT", kolkata)
        )
        assertEquals(
            epochMs(testDate, 10, 57),
            TatkalPreWarm.windowStartEpochMs(anyTimeThatDay, "SL", "TQ", kolkata)
        )
        assertEquals(
            epochMs(testDate, 10, 57),
            TatkalPreWarm.windowStartEpochMs(anyTimeThatDay, "2S", "PT", kolkata)
        )
        assertEquals(
            epochMs(testDate, 7, 57),
            TatkalPreWarm.windowStartEpochMs(anyTimeThatDay, "SL", "GN", kolkata)
        )
        // Same-day instant later in the morning still derives today's start.
        assertEquals(
            epochMs(testDate, 9, 57),
            TatkalPreWarm.windowStartEpochMs(epochMs(testDate, 9, 50), "3A", "TQ", kolkata)
        )
    }

    @Test
    fun tatkalPreWarmWindowBoundariesAtFixedZone() {
        // 3A/TQ: window [09:57, 11:00) -- open 10:00, lead 3m, +60m tail exclusive.
        // 09:56 is one minute BEFORE the 09:57 start, hence false (see class note).
        assertFalse(TatkalPreWarm.isWithinWindow(epochMs(testDate, 9, 50), 0L, "3A", "TQ", kolkata))
        assertFalse(TatkalPreWarm.isWithinWindow(epochMs(testDate, 9, 56), 0L, "3A", "TQ", kolkata))
        assertTrue(TatkalPreWarm.isWithinWindow(epochMs(testDate, 9, 57), 0L, "3A", "TQ", kolkata))
        assertTrue(TatkalPreWarm.isWithinWindow(epochMs(testDate, 9, 58), 0L, "3A", "TQ", kolkata))
        assertTrue(TatkalPreWarm.isWithinWindow(epochMs(testDate, 10, 0), 0L, "3A", "TQ", kolkata))
        assertTrue(TatkalPreWarm.isWithinWindow(epochMs(testDate, 10, 59), 0L, "3A", "TQ", kolkata))
        assertFalse(TatkalPreWarm.isWithinWindow(epochMs(testDate, 11, 0), 0L, "3A", "TQ", kolkata))
        assertFalse(TatkalPreWarm.isWithinWindow(epochMs(testDate, 11, 30), 0L, "3A", "TQ", kolkata))

        // SL/TQ: window [10:57, 12:00) -- open 11:00, lead 3m, +60m tail exclusive.
        assertFalse(TatkalPreWarm.isWithinWindow(epochMs(testDate, 10, 56), 0L, "SL", "TQ", kolkata))
        assertTrue(TatkalPreWarm.isWithinWindow(epochMs(testDate, 10, 57), 0L, "SL", "TQ", kolkata))
        assertTrue(TatkalPreWarm.isWithinWindow(epochMs(testDate, 11, 0), 0L, "SL", "TQ", kolkata))
        assertTrue(TatkalPreWarm.isWithinWindow(epochMs(testDate, 11, 59), 0L, "SL", "TQ", kolkata))
        assertFalse(TatkalPreWarm.isWithinWindow(epochMs(testDate, 12, 0), 0L, "SL", "TQ", kolkata))
    }

    @Test
    fun tatkalNextWindowStartBeforeAfterAndTomorrow() {
        // Before today's start (offset 0): today 09:57 device time.
        assertEquals(
            epochMs(testDate, 9, 57),
            TatkalPreWarm.nextWindowStartDeviceEpochMs(epochMs(testDate, 9, 50), 0L, "3A", "TQ", kolkata)
        )
        assertEquals(
            epochMs(testDate, 9, 57),
            TatkalPreWarm.nextWindowStartDeviceEpochMs(epochMs(testDate, 9, 56), 0L, "3A", "TQ", kolkata)
        )
        // Already inside the window: immediate (returns nowMs unchanged).
        assertEquals(
            epochMs(testDate, 9, 58),
            TatkalPreWarm.nextWindowStartDeviceEpochMs(epochMs(testDate, 9, 58), 0L, "3A", "TQ", kolkata)
        )
        assertEquals(
            epochMs(testDate, 10, 59),
            TatkalPreWarm.nextWindowStartDeviceEpochMs(epochMs(testDate, 10, 59), 0L, "3A", "TQ", kolkata)
        )
        // At/after open+60m (11:00 for 3A/TQ): tomorrow 09:57.
        val tomorrowAc = testDate.plusDays(1).atTime(9, 57).atZone(kolkata).toInstant().toEpochMilli()
        assertEquals(
            tomorrowAc,
            TatkalPreWarm.nextWindowStartDeviceEpochMs(epochMs(testDate, 11, 0), 0L, "3A", "TQ", kolkata)
        )
        assertEquals(
            tomorrowAc,
            TatkalPreWarm.nextWindowStartDeviceEpochMs(epochMs(testDate, 11, 30), 0L, "3A", "TQ", kolkata)
        )
        // Non-AC SL/TQ: before 10:57 -> today 10:57; after 12:00 -> tomorrow 10:57.
        assertEquals(
            epochMs(testDate, 10, 57),
            TatkalPreWarm.nextWindowStartDeviceEpochMs(epochMs(testDate, 10, 50), 0L, "SL", "TQ", kolkata)
        )
        val tomorrowNonAc = testDate.plusDays(1).atTime(10, 57).atZone(kolkata).toInstant().toEpochMilli()
        assertEquals(
            tomorrowNonAc,
            TatkalPreWarm.nextWindowStartDeviceEpochMs(epochMs(testDate, 12, 30), 0L, "SL", "TQ", kolkata)
        )
    }

    @Test
    fun tatkalNextWindowStartAppliesServerOffset() {
        // Server 5m ahead of device: device 09:50 == server 09:55 (before start),
        // so the 09:57 server start is 09:52 on the device clock.
        assertEquals(
            epochMs(testDate, 9, 52),
            TatkalPreWarm.nextWindowStartDeviceEpochMs(
                epochMs(testDate, 9, 50), 5 * 60_000L, "3A", "TQ", kolkata
            )
        )
        // Device 09:53 with server +5m == server 09:58 (inside window): immediate now.
        assertEquals(
            epochMs(testDate, 9, 53),
            TatkalPreWarm.nextWindowStartDeviceEpochMs(
                epochMs(testDate, 9, 53), 5 * 60_000L, "3A", "TQ", kolkata
            )
        )
        // Server 5m behind device: device 09:50 == server 09:45, so the
        // 09:57 server start maps back to 10:02 on the device clock.
        assertEquals(
            epochMs(testDate, 10, 2),
            TatkalPreWarm.nextWindowStartDeviceEpochMs(
                epochMs(testDate, 9, 50), -5 * 60_000L, "3A", "TQ", kolkata
            )
        )
        // isWithinWindow follows the same server-adjusted clock.
        assertTrue(
            TatkalPreWarm.isWithinWindow(epochMs(testDate, 9, 53), 5 * 60_000L, "3A", "TQ", kolkata)
        )
        assertFalse(
            TatkalPreWarm.isWithinWindow(epochMs(testDate, 9, 51), 5 * 60_000L, "3A", "TQ", kolkata)
        )
    }

    // --------------------------------------------------------- BackupClassOrder

    @Test
    fun backupClassOrderParseCsvUppercasesDedupsAndDropsBlanks() {
        assertEquals(listOf("3E", "SL"), BackupClassOrder.parseCsv("3E, SL,3e,,"))
        assertEquals(emptyList<String>(), BackupClassOrder.parseCsv(""))
        assertEquals(emptyList<String>(), BackupClassOrder.parseCsv(null))
        assertEquals(emptyList<String>(), BackupClassOrder.parseCsv(",,"))
        assertEquals(emptyList<String>(), BackupClassOrder.parseCsv("   "))
        // Semicolon / space / newline are separators too; first occurrence wins.
        val newline = 10.toChar()
        assertEquals(
            listOf("3A", "2A", "1A"),
            BackupClassOrder.parseCsv("3a;2a 1a" + newline + "3A")
        )
        assertEquals(listOf("SL"), BackupClassOrder.parseCsv("sl,SL,Sl"))
    }

    @Test
    fun backupClassOrderOrderedClassesAndNextAfterChain() {
        assertEquals(
            listOf("3A", "3E", "SL"),
            BackupClassOrder.orderedClasses("3A", "3E,SL,3A,XX")
        )
        assertEquals(
            listOf("3A", "3E", "SL"),
            BackupClassOrder.orderedClasses("3a", "3e,sl")
        )
        assertEquals(listOf("SL", "3E"), BackupClassOrder.orderedClasses("", "SL,3E"))
        assertEquals(listOf("SL"), BackupClassOrder.orderedClasses("SL", ""))
        assertEquals(listOf("3A"), BackupClassOrder.orderedClasses("3A", null))

        val ordered = listOf("3A", "3E", "SL")
        assertEquals("3E", BackupClassOrder.nextAfter("3A", ordered))
        assertEquals("SL", BackupClassOrder.nextAfter("3E", ordered))
        assertNull(BackupClassOrder.nextAfter("SL", ordered))
        // Case-insensitive lookup; unknown current falls back to the first entry.
        assertEquals("3E", BackupClassOrder.nextAfter("3a", ordered))
        assertEquals("3A", BackupClassOrder.nextAfter("XX", ordered))
        assertNull(BackupClassOrder.nextAfter("SL", emptyList()))
    }

    @Test
    fun backupClassOrderUnavailableStatusDetection() {
        assertTrue(BackupClassOrder.isUnavailableStatus("Not Available"))
        assertTrue(BackupClassOrder.isUnavailableStatus("not available"))
        assertTrue(BackupClassOrder.isUnavailableStatus("REGRET"))
        assertTrue(BackupClassOrder.isUnavailableStatus("WL 12"))
        assertTrue(BackupClassOrder.isUnavailableStatus("GNWL 4"))
        assertTrue(BackupClassOrder.isUnavailableStatus("WL12"))
        assertTrue(BackupClassOrder.isUnavailableStatus("NO MORE BOOKING"))

        assertFalse(BackupClassOrder.isUnavailableStatus("AVL 27"))
        assertFalse(BackupClassOrder.isUnavailableStatus("AVAILABLE-27"))
        assertFalse(BackupClassOrder.isUnavailableStatus("RAC 3"))
        assertFalse(BackupClassOrder.isUnavailableStatus("CURR_AVBL-0054"))
        assertFalse(BackupClassOrder.isUnavailableStatus(""))
        assertFalse(BackupClassOrder.isUnavailableStatus(null))
    }

    // ------------------------------------------------------------ SeatDropPolicy

    @Test
    fun seatDropPolicyConfirmedSeatDetection() {
        assertTrue(SeatDropPolicy.isConfirmedSeat("AVAILABLE-27"))
        assertTrue(SeatDropPolicy.isConfirmedSeat("CURR_AVBL-0054"))
        assertTrue(SeatDropPolicy.isConfirmedSeat("AVL 27"))
        assertTrue(SeatDropPolicy.isConfirmedSeat("available 9"))

        assertFalse(SeatDropPolicy.isConfirmedSeat("WL 12"))
        assertFalse(SeatDropPolicy.isConfirmedSeat("GNWL 4"))
        assertFalse(SeatDropPolicy.isConfirmedSeat("RAC 3"))
        assertFalse(SeatDropPolicy.isConfirmedSeat("Not Available"))
        assertFalse(SeatDropPolicy.isConfirmedSeat("REGRET"))
        assertFalse(SeatDropPolicy.isConfirmedSeat("CHECK"))
        assertFalse(SeatDropPolicy.isConfirmedSeat(""))
        assertFalse(SeatDropPolicy.isConfirmedSeat(null))
    }

    @Test
    fun seatDropPolicyNotifyOnlyOnTransitionIntoConfirmed() {
        assertTrue(SeatDropPolicy.shouldNotify("WL 12", "AVAILABLE-27"))
        assertTrue(SeatDropPolicy.shouldNotify(null, "AVL 27"))
        assertTrue(SeatDropPolicy.shouldNotify("RAC 3", "CURR_AVBL-0054"))
        assertTrue(SeatDropPolicy.shouldNotify("Not Available", "AVAILABLE-1"))

        assertFalse(SeatDropPolicy.shouldNotify("AVAILABLE-27", "AVAILABLE-9"))
        assertFalse(SeatDropPolicy.shouldNotify("AVL 27", "CURR_AVBL-0054"))
        assertFalse(SeatDropPolicy.shouldNotify("WL 12", "WL 5"))
        assertFalse(SeatDropPolicy.shouldNotify(null, "WL 12"))
        assertFalse(SeatDropPolicy.shouldNotify(null, null))
        assertFalse(SeatDropPolicy.shouldNotify("WL 12", null))
        assertFalse(SeatDropPolicy.shouldNotify("AVAILABLE-27", "Not Available"))
    }

    @Test
    fun seatDropPolicyPinnableStatuses() {
        // Per FeatureModels: pinnable only for WL / Not Available / REGRET /
        // RAC / CHECK / blank; a confirmed-seat status is not pinnable.
        assertTrue(SeatDropPolicy.isPinnable("WL 40"))
        assertTrue(SeatDropPolicy.isPinnable("GNWL 4"))
        assertTrue(SeatDropPolicy.isPinnable("Not Available"))
        assertTrue(SeatDropPolicy.isPinnable("REGRET"))
        assertTrue(SeatDropPolicy.isPinnable("RAC 3"))
        assertTrue(SeatDropPolicy.isPinnable("CHECK"))
        assertTrue(SeatDropPolicy.isPinnable(""))
        assertTrue(SeatDropPolicy.isPinnable(null))

        assertFalse(SeatDropPolicy.isPinnable("AVAILABLE-9"))
        assertFalse(SeatDropPolicy.isPinnable("AVL 27"))
        assertFalse(SeatDropPolicy.isPinnable("CURR_AVBL-0054"))
    }

    // ------------------------------------------------------------ AlternateQuota

    @Test
    fun alternateQuotaSuggestionsAndLabels() {
        assertEquals(listOf("PT", "CURR_AVBL"), AlternateQuota.suggestions("GN"))
        assertEquals(listOf("PT", "CURR_AVBL"), AlternateQuota.suggestions("GENERAL (GN)"))
        assertEquals(listOf("PT", "CURR_AVBL"), AlternateQuota.suggestions("TQ"))
        assertEquals(listOf("PT", "CURR_AVBL"), AlternateQuota.suggestions("TATKAL (TQ)"))
        assertEquals(listOf("PT", "CURR_AVBL"), AlternateQuota.suggestions(""))
        assertEquals(emptyList<String>(), AlternateQuota.suggestions("PT"))
        assertEquals(emptyList<String>(), AlternateQuota.suggestions("PREMIUM TATKAL (PT)"))
        assertEquals(listOf("PT"), AlternateQuota.suggestions("CURR_AVBL"))
        assertEquals(listOf("PT"), AlternateQuota.suggestions("CURRENT AVAILABLE"))
        assertEquals(listOf("PT"), AlternateQuota.suggestions("current available"))

        assertEquals("Premium Tatkal", AlternateQuota.label("PT"))
        assertEquals("Premium Tatkal", AlternateQuota.label("PREMIUM TATKAL (PT)"))
        assertEquals("Current Avbl", AlternateQuota.label("CURR_AVBL"))
        assertEquals("Current Avbl", AlternateQuota.label("CURRENT AVAILABLE"))
        assertEquals("Current Avbl", AlternateQuota.label("curr_avbl"))
        assertEquals("GN", AlternateQuota.label("GN"))
        assertEquals("TQ", AlternateQuota.label("TQ"))
        assertEquals("LD", AlternateQuota.label(" ld "))
    }

    // ----------------------------------------------------------- quotaCode CURR

    @Test
    fun quotaCodeCurrentAvailableVariantsAndDisplayName() {
        assertEquals("CURR_AVBL", quotaCode("CURR_AVBL"))
        assertEquals("CURR_AVBL", quotaCode("CURRENT AVAILABLE"))
        assertEquals("CURR_AVBL", quotaCode("curr_avbl"))
        assertEquals("CURR_AVBL", quotaCode("current available"))
        assertEquals("CURR_AVBL", quotaCode("CURRENT AVAILABLE (CURR_AVBL)"))
        assertEquals("CURR_AVBL", quotaCode("  CURRENT AVAILABLE  "))

        assertEquals("CURRENT AVAILABLE (CURR_AVBL)", quotaDisplayName("CURR_AVBL"))
        assertEquals("CURRENT AVAILABLE (CURR_AVBL)", quotaDisplayName("CURRENT AVAILABLE"))
        assertEquals("CURRENT AVAILABLE (CURR_AVBL)", quotaDisplayName("curr_avbl"))

        // Neighbouring quotas unchanged.
        assertEquals("TATKAL (TQ)", quotaDisplayName("TATKAL (TQ)"))
        assertEquals("GENERAL (GN)", quotaDisplayName("GN"))
        assertEquals("GENERAL (GN)", quotaDisplayName(""))
    }

    // ------------------------------------------------------------- MasterPassenger

    @Test
    fun masterPassengerRoundTripPreservesBookingFields() {
        val passenger = Passenger(
            name = "Asha Rao",
            age = 34,
            gender = "Female",
            berth = "Lower",
            meal = "Veg",
            nationality = "India",
            dobOnly = false,
            dob = "",
            idType = "Aadhaar ID",
            idNumber = "XXXX1234",
            concession = "Avail Concession",
            optBerth = false,
            bedRoll = true,
            bookIfBerth = true
        )
        val master = MasterPassenger.fromPassenger(passenger)
        assertEquals("Asha Rao", master.label)
        assertEquals("Asha Rao", master.displayLabel())

        val back = master.toPassenger()
        assertEquals(passenger.name, back.name)
        assertEquals(passenger.age, back.age)
        assertEquals(passenger.gender, back.gender)
        assertEquals(passenger.berth, back.berth)
        assertEquals(passenger.meal, back.meal)
        assertEquals(passenger.idType, back.idType)
        assertEquals(passenger.idNumber, back.idNumber)
        assertEquals(passenger.concession, back.concession)
        assertEquals(passenger.nationality, back.nationality)
        assertEquals(passenger.dobOnly, back.dobOnly)
        assertEquals(passenger.dob, back.dob)
        assertEquals(passenger.optBerth, back.optBerth)
        assertEquals(passenger.bedRoll, back.bedRoll)
        assertEquals(passenger.bookIfBerth, back.bookIfBerth)
        // Card fields were left at defaults in the source, so full equality holds too.
        assertEquals(passenger, back)

        // Explicit label wins for display, booking fields still come from the passenger.
        val labelled = MasterPassenger.fromPassenger(passenger, "Mom")
        assertEquals("Mom", labelled.label)
        assertEquals("Mom", labelled.displayLabel())
        assertEquals("Asha Rao", labelled.name)
        assertEquals(passenger, labelled.toPassenger())

        // Null age survives the round trip.
        val noAge = Passenger(name = "Kid", age = null, gender = "Male")
        val noAgeBack = MasterPassenger.fromPassenger(noAge).toPassenger()
        assertNull(noAgeBack.age)
        assertEquals("Kid", noAgeBack.name)
    }

    @Test
    fun masterPassengerDirectToPassengerMapping() {
        val master = MasterPassenger(
            label = "Self",
            name = "Ravi Kumar",
            age = 41,
            gender = "Male",
            berth = "Upper",
            meal = "Non Veg",
            nationality = "India",
            dobOnly = true,
            dob = "01-01-1985",
            idType = "PAN Card",
            idNumber = "ABCDE1234F",
            concession = "",
            optBerth = true,
            bedRoll = false,
            bookIfBerth = false
        )
        val passenger = master.toPassenger()
        assertEquals("Ravi Kumar", passenger.name)
        assertEquals(41, passenger.age)
        assertEquals("Male", passenger.gender)
        assertEquals("Upper", passenger.berth)
        assertEquals("Non Veg", passenger.meal)
        assertEquals("India", passenger.nationality)
        assertTrue(passenger.dobOnly)
        assertEquals("01-01-1985", passenger.dob)
        assertEquals("PAN Card", passenger.idType)
        assertEquals("ABCDE1234F", passenger.idNumber)
        assertEquals("", passenger.concession)
        assertTrue(passenger.optBerth)
        assertFalse(passenger.bedRoll)
        assertFalse(passenger.bookIfBerth)
    }

    // ------------------------------------------------------------ PinnedSeatDrop

    @Test
    fun pinnedSeatDropKeyFormatUppercasesCodesAndQuota() {
        val drop = PinnedSeatDrop(
            trainNumber = " 11302 ",
            trainName = "UDYAN EXP",
            fromCode = "lnl",
            toCode = "csmt",
            travelClass = "3a",
            quota = "TATKAL (TQ)",
            date = " 22-12-2026 "
        )
        assertEquals("11302|LNL|CSMT|3A|TQ|22-12-2026", drop.key())
        assertTrue(drop.key().contains("11302"))
        assertTrue(drop.key().contains("|3A|"))
        assertTrue(drop.key().contains("|TQ|"))

        val current = PinnedSeatDrop(
            trainNumber = "11001",
            fromCode = "MMCT",
            toCode = "pnbe",
            travelClass = "sl",
            quota = "CURRENT AVAILABLE",
            date = "23-12-2026"
        )
        assertEquals("11001|MMCT|PNBE|SL|CURR_AVBL|23-12-2026", current.key())

        // Same logical drop written with different casing / quota display: same key.
        val sameLogicalDrop = PinnedSeatDrop(
            trainNumber = "11302",
            fromCode = "LNL",
            toCode = "CSMT",
            travelClass = "3A",
            quota = "TQ",
            date = "22-12-2026"
        )
        assertEquals(drop.key(), sameLogicalDrop.key())
        assertNotEquals(drop.key(), current.key())
    }

    @Test
    fun journeyDefaultsForNewTatkalSuiteFields() {
        val journey = Journey()
        assertFalse(journey.preWarmLogin)
        assertFalse(journey.dryRun)
        assertFalse(journey.fallbackAutoSwitch)
        assertEquals("", journey.backupTrainNumber)
        assertEquals("", journey.backupTrainName)
        assertEquals("", journey.backupClasses)

        val explicit = Journey(
            preWarmLogin = true,
            dryRun = true,
            backupTrainNumber = "11302",
            backupTrainName = "UDYAN EXP",
            backupClasses = "3E,SL",
            fallbackAutoSwitch = true
        )
        assertTrue(explicit.preWarmLogin)
        assertTrue(explicit.dryRun)
        assertTrue(explicit.fallbackAutoSwitch)
        assertEquals("11302", explicit.backupTrainNumber)
        assertEquals("UDYAN EXP", explicit.backupTrainName)
        assertEquals("3E,SL", explicit.backupClasses)
    }

    @Test
    fun pnrRecordDefaults() {
        val record = PnrRecord(pnr = "1234567890", trainNumber = "11302")
        assertEquals("1234567890", record.pnr)
        assertEquals("11302", record.trainNumber)
        assertEquals("Booked", record.status)
        assertEquals("", record.chartStatus)
        assertEquals("", record.passengerSummary)
        assertEquals(0L, record.lastCheckedAt)
    }

    // ---------------------------------------------------------------- BackupCodec

    @Test
    fun backupCodecRoundTripPreservesUnicodeJson() {
        val plain = """{"name":"Asha ₹ — café 🚂","pnr":"1234567890","route":"Mumbai → CSMT"}"""
        val envelope = BackupCodec.encrypt(plain, "correct horse battery staple")
        assertTrue(envelope.isNotBlank())
        assertEquals(plain, BackupCodec.decrypt(envelope, "correct horse battery staple"))

        val simple = """{"profiles":[],"version":1}"""
        val envelope2 = BackupCodec.encrypt(simple, "päss—word")
        assertEquals(simple, BackupCodec.decrypt(envelope2, "päss—word"))
    }

    @Test
    fun backupCodecWrongPasswordAndTamperingThrow() {
        val plain = """{"name":"Asha Rao","pnr":"1234567890"}"""
        val password = "correct horse battery staple"
        val envelope = BackupCodec.encrypt(plain, password)

        assertThrowsException { BackupCodec.decrypt(envelope, "wrong-password") }
        assertThrowsException { BackupCodec.decrypt(envelope, "") }
        assertThrowsException { BackupCodec.decrypt(tamperedEnvelope(envelope), password) }
        assertThrowsException { BackupCodec.decrypt(envelope.dropLast(8), password) }
        assertThrowsException { BackupCodec.decrypt("not a backup envelope", password) }
        assertThrowsException { BackupCodec.decrypt("", password) }
    }

    @Test
    fun backupCodecEnvelopeDetectionAndRandomSaltIv() {
        val plain = """{"name":"Asha Rao"}"""
        val password = "correct horse battery staple"
        val first = BackupCodec.encrypt(plain, password)
        val second = BackupCodec.encrypt(plain, password)

        // Random salt/IV per encryption: envelopes differ, both still decrypt.
        assertNotEquals(first, second)
        assertEquals(plain, BackupCodec.decrypt(first, password))
        assertEquals(plain, BackupCodec.decrypt(second, password))

        assertTrue(BackupCodec.isBackupEnvelope(first))
        assertTrue(BackupCodec.isBackupEnvelope(second))
        assertFalse(BackupCodec.isBackupEnvelope(plain))
        assertFalse(BackupCodec.isBackupEnvelope(""))
        assertFalse(BackupCodec.isBackupEnvelope("not json at all"))
        assertFalse(BackupCodec.isBackupEnvelope("""{"hello":"world"}"""))
    }

    // ------------------------------------------------------------------ PNR parsers

    @Test
    fun pnrJsonParserReturnsNullOnGarbage() {
        assertNull(parsePnrJson("", "1234567890"))
        assertNull(parsePnrJson("   ", "1234567890"))
        assertNull(parsePnrJson("not json {{{", "1234567890"))
        assertNull(parsePnrJson("{{{broken", "1234567890"))

        // Unrelated valid JSON with no status phrase is also null (never guesses).
        assertNull(parsePnrJson("""{"hello":"world"}""", "1234567890"))

        // Structured fixture: top-level status key, CNF normalised, pnr echoed.
        val fixture = """{"pnrNumber":"1234567890","pnr":"1234567890","status":"CNF","trainNumber":"11302"}"""
        val info = parsePnrJson(fixture, "1234567890")
        assertNotNull(info)
        assertEquals("1234567890", info?.pnr)
        assertEquals("CNF", info?.status)

        val waitlisted = parsePnrJson("""{"pnr":"1234567890","status":"WL 12"}""", "1234567890")
        assertNotNull(waitlisted)
        assertEquals("1234567890", waitlisted?.pnr)
        assertEquals("WL 12", waitlisted?.status)
    }

    @Test
    fun pnrHtmlParserReturnsNullOnGarbage() {
        assertNull(parsePnrHtml("", "1234567890"))
        assertNull(parsePnrHtml("plain garbage with no pnr at all", "1234567890"))
        assertNull(parsePnrHtml("<html><body>hello</body></html>", "1234567890"))

        // Plain-language fixture: CNF token survives tag stripping, pnr echoed.
        val fixture = "<html><body>PNR: 1234567890 Status: CNF Train: 11302 UDYAN EXP</body></html>"
        val info = parsePnrHtml(fixture, "1234567890")
        assertNotNull(info)
        assertEquals("1234567890", info?.pnr)
        assertEquals("CNF", info?.status)

        val waitlisted = parsePnrHtml(
            "<html><body>PNR 1234567890 WL 12 Train 11302</body></html>", "1234567890"
        )
        assertNotNull(waitlisted)
        assertEquals("1234567890", waitlisted?.pnr)
        assertEquals("WL 12", waitlisted?.status)
    }

    // --------------------------------------------------------- BookingPayloadBuilder

    @Test
    fun payloadBuilderMapsNewTatkalSuiteFields() {
        val profile = BookingProfile(
            journey = Journey(
                travelClass = "3A",
                quota = "TATKAL (TQ)",
                trainNumber = "11302",
                trainName = "UDYAN EXP",
                preWarmLogin = true,
                dryRun = true,
                backupTrainNumber = "11001",
                backupTrainName = "XYZ EXP",
                backupClasses = "3E,SL",
                fallbackAutoSwitch = true
            )
        )
        val payload = BookingPayloadBuilder.fromProfile(profile)
        assertTrue(payload.dryRun)
        assertTrue(payload.preWarmLogin)
        assertTrue(payload.fallbackAutoSwitch)
        assertEquals("11001", payload.backupTrainNumber)
        assertEquals("XYZ EXP", payload.backupTrainName)
        assertEquals(listOf("3E", "SL"), payload.backupClasses)
        assertEquals("3A", payload.travelClass)
        assertEquals("TQ", payload.quotaCode)
    }

    @Test
    fun payloadBuilderBackupClassesCsvDedupOrderAndLegacyDefaults() {
        // CSV dedup keeps first-occurrence order and uppercases tokens.
        val deduped = BookingPayloadBuilder.fromProfile(
            BookingProfile(
                journey = Journey(travelClass = "3A", backupClasses = "3E, SL,3e,,SL, 2A")
            )
        )
        assertEquals(listOf("3E", "SL", "2A"), deduped.backupClasses)

        // Primary class repeats and invalid classes never enter backupClasses
        // (builder uses orderedClasses(primary, csv).drop(1)).
        val filtered = BookingPayloadBuilder.fromProfile(
            BookingProfile(
                journey = Journey(travelClass = "3A", backupClasses = "3A,XX,3E,ZZ")
            )
        )
        assertEquals(listOf("3E"), filtered.backupClasses)

        assertFalse(deduped.dryRun)
        assertFalse(deduped.preWarmLogin)
        assertFalse(deduped.fallbackAutoSwitch)

        // Legacy/default profile: every new END field stays off/blank/empty.
        val legacy = BookingPayloadBuilder.fromProfile(BookingProfile())
        assertFalse(legacy.dryRun)
        assertFalse(legacy.preWarmLogin)
        assertFalse(legacy.fallbackAutoSwitch)
        assertEquals("", legacy.backupTrainNumber)
        assertEquals("", legacy.backupTrainName)
        assertEquals(emptyList<String>(), legacy.backupClasses)

        val blankCsv = BookingPayloadBuilder.fromProfile(
            BookingProfile(journey = Journey(backupClasses = " , ,"))
        )
        assertEquals(emptyList<String>(), blankCsv.backupClasses)

        // CURRENT AVAILABLE quota flows through the existing quotaCode mapping.
        val currentAvailable = BookingPayloadBuilder.fromProfile(
            BookingProfile(journey = Journey(quota = "CURRENT AVAILABLE", dryRun = true))
        )
        assertEquals("CURR_AVBL", currentAvailable.quotaCode)
        assertTrue(currentAvailable.dryRun)
        assertEquals(emptyList<String>(), currentAvailable.backupClasses)
    }
}
