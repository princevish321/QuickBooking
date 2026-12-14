package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.StationRepository
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.InvoiceDetails
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingCountdown
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

private class LogicAuditCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

@OptIn(ExperimentalCoroutinesApi::class)
class LogicRegressionAuditTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val cipher = LogicAuditCipher()

    private fun loadRealStationsRepo(): StationRepository {
        val candidates = listOf(
            File("src/main/assets/stations.json"),
            File("app/src/main/assets/stations.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate stations.json for regression audit")
        return StationRepository(null).apply {
            loadFromJson(file.readText(Charsets.UTF_8))
        }
    }

    private fun epochAt(date: LocalDate, time: LocalTime): Long =
        ZonedDateTime.of(date, time, BookingCountdown.IST).toInstant().toEpochMilli()

    private fun targetFor(
        journeyDate: LocalDate,
        quota: String,
        travelClass: String
    ): BookingCountdown.Target =
        requireNotNull(BookingCountdown.targetFor(journeyDate, quota, travelClass)) {
            "Expected a countdown target for quota='$quota', class='$travelClass'"
        }

    // ---------------------------------------------------------------------
    // StationRepository
    // ---------------------------------------------------------------------

    @Test
    fun stationSearchRanksExactTnaFirstOnRealDatasetAndFindIsNormalized() {
        val repo = loadRealStationsRepo()

        for (query in listOf("tna", " TNA ", "THANE - TNA")) {
            val results = repo.search(query, limit = 10)
            assertTrue("Expected results for '$query'", results.isNotEmpty())
            assertEquals("Exact code TNA must rank #1 for '$query'", "TNA", results.first().code)
            assertEquals("THANE - TNA", results.first().display())
        }

        assertEquals("THANE", repo.find(" tna ")?.name)
        assertNull(repo.find("   "))
        assertNull(repo.find("NO_SUCH_CODE"))
    }

    @Test
    fun stationSearchBlankQueryKeepsSnapshotOrderAndHonoursLimit() {
        val repo = StationRepository(null).apply {
            loadFromJson(
                """
                [
                  {"code": "AAA", "name": "ALPHA"},
                  {"code": "BBB", "name": "BRAVO"},
                  {"code": "CCC", "name": "CHARLIE"},
                  {"code": "DDD", "name": "DELTA"}
                ]
                """.trimIndent()
            )
        }

        assertEquals(listOf("AAA", "BBB"), repo.search("", limit = 2).map { it.code })
        assertEquals(
            listOf("AAA", "BBB", "CCC", "DDD"),
            repo.search("   ", limit = 10).map { it.code }
        )
        assertEquals(1, repo.search("", limit = 1).size)
    }

    @Test
    fun stationSearchKeepsExactThenPrefixThenNameThenContainsTiers() {
        val repo = StationRepository(null).apply {
            loadFromJson(
                """
                [
                  {"code": "TNAXY", "name": "ALPHA"},
                  {"code": "TNAB", "name": "BRAVO"},
                  {"code": "BCTN", "name": "TNA NAGAR"},
                  {"code": "XXTN", "name": "ABCTNA JUNCTION"},
                  {"code": "TNA", "name": "THANE"},
                  {"code": "XTNA", "name": "ZEBRA HALT"}
                ]
                """.trimIndent()
            )
        }

        // Exact -> code prefix (shorter code first) -> name prefix -> contains (name order).
        assertEquals(
            listOf("TNA", "TNAB", "TNAXY", "BCTN", "XXTN", "XTNA"),
            repo.search("tna", limit = 10).map { it.code }
        )
        assertEquals(listOf("TNA", "TNAB"), repo.search("tna", limit = 2).map { it.code })
    }

    // ---------------------------------------------------------------------
    // Validation
    // ---------------------------------------------------------------------

    @Test
    fun validationParsesSupportedDateFormatsAndRejectsInvalidDates() {
        val expected = LocalDate.of(2026, 12, 15)

        assertEquals(expected, Validation.parseDate("15-12-2026"))
        assertEquals(expected, Validation.parseDate("2026-12-15"))
        assertEquals(expected, Validation.parseDate("15/12/2026"))
        assertEquals(expected, Validation.parseDate("  15-12-2026  "))

        assertNull(Validation.parseDate("31-02-2026"))
        assertNull(Validation.parseDate("15/13/2026"))
        assertNull(Validation.parseDate("12-12/2026"))
        assertNull(Validation.parseDate("junk"))
        assertNull(Validation.parseDate(""))

        assertEquals("15-12-2026", Validation.normalizeDateForApi("2026-12-15"))
        assertEquals("", Validation.normalizeDateForApi("junk"))
    }

    @Test
    fun validationFormatsDatesAndExtractsStationCodes() {
        assertEquals("05-12-2026", Validation.formatDate(LocalDate.of(2026, 12, 5)))
        assertEquals("15/12/2026", Validation.formatDateForIrctc("2026-12-15"))
        assertEquals("01/01/2027", Validation.formatDateForIrctc("01-01-2027"))

        assertEquals("TNA", Validation.extractStationCode("THANE - TNA"))
        assertEquals("TNA", Validation.extractStationCode("tna"))
        assertEquals("TNA", Validation.extractStationCode(" (TNA) "))
        assertEquals("CSMT", Validation.extractStationCode("CHHATRAPATI SHIVAJI TERMINUS (CSMT)"))
        assertEquals("", Validation.extractStationCode(null))
        assertEquals("", Validation.extractStationCode("   "))
    }

    // ---------------------------------------------------------------------
    // BookingCountdown
    // ---------------------------------------------------------------------

    @Test
    fun countdownTargetsTatkalAcNonAcAndGeneralOpeningWindows() {
        val journeyDate = LocalDate.of(2026, 3, 15)

        val tatkalAc = targetFor(journeyDate, "TATKAL (TQ)", "3A")
        assertEquals("TATKAL AC", tatkalAc.label)
        assertEquals(
            epochAt(journeyDate.minusDays(1), LocalTime.of(10, 0)),
            tatkalAc.epochMillis
        )

        val tatkalNonAc = targetFor(journeyDate, "TQ", "SL")
        assertEquals("TATKAL", tatkalNonAc.label)
        assertEquals(
            epochAt(journeyDate.minusDays(1), LocalTime.of(11, 0)),
            tatkalNonAc.epochMillis
        )

        val premiumTatkal = targetFor(journeyDate, " premium tatkal ", " 3a ")
        assertEquals("TATKAL AC", premiumTatkal.label)
        assertEquals(tatkalAc.epochMillis, premiumTatkal.epochMillis)

        val general = targetFor(journeyDate, "GENERAL (GN)", "CC")
        assertEquals("GENERAL", general.label)
        assertEquals(
            epochAt(journeyDate.minusDays(60), LocalTime.of(8, 0)),
            general.epochMillis
        )
    }

    @Test
    fun countdownFormatBoundariesOpenUnderADayAndAtADay() {
        assertEquals("OPEN", BookingCountdown.format(0L))
        assertEquals("OPEN", BookingCountdown.format(-1_000L))

        assertEquals("T-00:00:01", BookingCountdown.format(1_000L))
        assertEquals("T-00:59:59", BookingCountdown.format(3_599_000L))
        assertEquals("T-01:00:00", BookingCountdown.format(3_600_000L))
        assertEquals("T-23:59:59", BookingCountdown.format(86_399_000L))
        assertEquals("T-1d 00:00:00", BookingCountdown.format(86_400_000L))
        assertEquals("T-1d 01:01:01", BookingCountdown.format(90_061_000L))
    }

    // ---------------------------------------------------------------------
    // BookingPayloadBuilder / payment normalization
    // ---------------------------------------------------------------------

    @Test
    fun payloadBuilderPreservesBhimPassengerModeAndNormalizesPaymentMethod() {
        val bhimProfile = BookingProfile(
            name = "BhimForm",
            journey = Journey(
                fromCode = "TNA",
                toCode = "LNL",
                date = "15-12-2026",
                trainNumber = "12123",
                paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[1]
            ),
            payment = PaymentDetails(method = "BHIM/ UPI/ USSD")
        )
        val bhim = BookingPayloadBuilder.fromProfile(bhimProfile)
        assertEquals(1, bhim.paymentModeCode)
        assertEquals(BookingOptions.PASSENGER_PAYMENT_MODES[1], bhim.paymentModeLabel)
        assertEquals("BHIM/ UPI/ USSD", bhim.paymentMethod)
        assertEquals("UPI_VPA", bhim.pymtChoiceKey)

        val cardProfile = BookingProfile(
            name = "CardForm",
            journey = Journey(
                fromCode = "TNA",
                toCode = "LNL",
                date = "15-12-2026",
                trainNumber = "12123",
                paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[0]
            ),
            payment = PaymentDetails(method = "Card")
        )
        val card = BookingPayloadBuilder.fromProfile(cardProfile)
        assertEquals(0, card.paymentModeCode)
        assertEquals(BookingOptions.PASSENGER_PAYMENT_MODES[0], card.paymentModeLabel)
        assertEquals("Payment Gateway / Credit Card / Debit Card", card.paymentMethod)
        assertEquals("CREDIT_CARD", card.pymtChoiceKey)

        assertEquals("UPI_VPA", BookingOptions.normalizePaymentMethod("BHIM/ UPI/ USSD"))
        assertEquals("UPI_VPA", BookingOptions.normalizePaymentMethod("BHIM/UPI/USSD"))
        assertEquals("NETBANKING", BookingOptions.normalizePaymentMethod("Internet Banking"))
        assertEquals("UPI_VPA", BookingOptions.normalizePaymentMethod("something unknown"))
        assertEquals(
            BookingOptions.PASSENGER_PAYMENT_MODES[1],
            BookingOptions.normalizePassengerPaymentMode("UPI")
        )
        assertEquals(
            BookingOptions.PASSENGER_PAYMENT_MODES[0],
            BookingOptions.normalizePassengerPaymentMode(BookingOptions.PASSENGER_PAYMENT_MODES[0])
        )
        assertEquals(
            BookingOptions.PASSENGER_PAYMENT_MODES[0],
            BookingOptions.normalizePassengerPaymentMode("garbage")
        )
    }

    // ---------------------------------------------------------------------
    // ProfileStore
    // ---------------------------------------------------------------------

    @Test
    fun profileStoreUpsertGetDuplicateDeleteRoundTripsAcrossReload() = runTest(dispatcher) {
        val blob = InMemoryBlobStore()
        val store = ProfileStore(blob, cipher, dispatcher)

        val saved = store.upsert(
            BookingProfile(
                name = "  Audit Form  ",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = "15-12-2026",
                    trainNumber = "12123"
                ),
                passengers = listOf(Passenger(name = "Asha", age = 31)),
                children = listOf(Passenger(name = "Baby", age = 2)),
                invoice = InvoiceDetails(city = "Thane", pin = "400601"),
                payment = PaymentDetails(method = "UPI", vpa = "asha@upi")
            )
        )!!

        assertEquals("Audit Form", saved.name)
        assertEquals(saved.id, store.get(saved.id)?.id)

        val duplicate = store.duplicate(saved.id)!!
        assertNotEquals(saved.id, duplicate.id)
        assertEquals("Audit Form Copy", duplicate.name)
        assertEquals(saved.journey, duplicate.journey)
        assertEquals(saved.passengers, duplicate.passengers)
        assertEquals(saved.children, duplicate.children)
        assertEquals(saved.invoice, duplicate.invoice)
        assertEquals(saved.payment, duplicate.payment)

        val reloaded = ProfileStore(blob, cipher, dispatcher)
        assertEquals(
            setOf(saved.id, duplicate.id),
            reloaded.all().map { it.id }.toSet()
        )

        assertTrue(store.delete(duplicate.id))
        assertNull(store.get(duplicate.id))
        assertFalse(store.delete(duplicate.id))
        assertNotNull(store.get(saved.id))
    }

    @Test
    fun profileStoreDuplicateIsIndependentFromItsSource() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), cipher, dispatcher)
        val source = store.upsert(
            BookingProfile(
                name = "Source",
                passengers = listOf(Passenger(name = "Original", age = 40)),
                children = listOf(Passenger(name = "Kid", age = 3)),
                invoice = InvoiceDetails(city = "Mumbai")
            )
        )!!
        val duplicate = store.duplicate(source.id)!!

        store.upsert(
            duplicate.copy(
                name = "Edited Copy",
                passengers = listOf(duplicate.passengers[0].copy(name = "Changed", age = 41)),
                children = listOf(duplicate.children[0].copy(name = "Changed Kid")),
                invoice = duplicate.invoice.copy(city = "Pune")
            )
        )

        val sourceAfter = store.get(source.id)!!
        assertEquals("Original", sourceAfter.passengers[0].name)
        assertEquals(40, sourceAfter.passengers[0].age!!)
        assertEquals("Kid", sourceAfter.children[0].name)
        assertEquals("Mumbai", sourceAfter.invoice.city)

        val duplicateAfter = store.get(duplicate.id)!!
        assertEquals("Changed", duplicateAfter.passengers[0].name)
        assertEquals("Changed Kid", duplicateAfter.children[0].name)
        assertEquals("Pune", duplicateAfter.invoice.city)
    }

    // ---------------------------------------------------------------------
    // AutoFillScript static preservation anchors
    // ---------------------------------------------------------------------

    @Test
    fun autoFillScriptKeepsStaticPreservationAnchors() {
        val payload = BookingPayloadBuilder.fromProfile(
            BookingProfile(
                id = "anchor-profile",
                name = "AnchorForm",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = "15-12-2026",
                    travelClass = "3A",
                    quota = "TATKAL (TQ)",
                    trainNumber = "12123",
                    username = "demo_user",
                    password = "demo_pass"
                ),
                passengers = listOf(Passenger(name = "Asha", age = 30))
            )
        )
        val script = AutoFillScript.build(payload)

        val anchors = listOf(
            "aria-checked",
            "ensurePaymentModeSelected",
            "SIGN IN clicked",
            "__qbStepRetry",
            "trackStall",
            "emit('attention'",
            "matchStationOption"
        )
        for (anchor in anchors) {
            assertTrue("Auto-fill script is missing preservation anchor: $anchor", script.contains(anchor))
        }
    }
}
