package com.quickbooking.app

import com.google.gson.Gson
import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.StationRepository
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.local.TrainCatalogRepository
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.InvoiceDetails
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.Station
import com.quickbooking.app.data.model.TrainInfo
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.webview.AutoFillEngine
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import com.quickbooking.app.ui.webview.BookingWebViewManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class ParityAndRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun datePickerUtcConversionPreservesExactDayAcrossTimezones() {
        val sample = "25-05-2026"
        val millis = Validation.dateToUtcMillis(sample)
        assertNotNull(millis)
        assertEquals(sample, Validation.utcMillisToDateString(millis!!))
    }

    private val plainCipher = object : TextCipher {
        override fun encrypt(plainText: String): String = plainText
        override fun decrypt(cipherText: String): String = cipherText
    }

    @Test
    fun stationSearchTier2SupportsCodeTokenPrefix() {
        val stations = listOf(
            Station(code = "XXTN", name = "ALPHA STATION"),
            Station(code = "THN", name = "OTHER TOWN"),
            Station(code = "TNAB", name = "THANE BAZAAR"),
            Station(code = "TNA", name = "THANE")
        )
        val repo = StationRepository(null).apply { loadFromJson(Gson().toJson(stations)) }
        val fromFullToken = repo.search("THANE - TN", limit = 4)
        assertEquals(listOf("TNA", "TNAB"), fromFullToken.take(2).map { it.code })
        assertTrue(fromFullToken.none { it.code == "XXTN" } || fromFullToken.indexOfFirst { it.code == "XXTN" } >= 2)

        val direct = repo.search("TNA", limit = 4)
        assertEquals(listOf("TNA", "TNAB"), direct.take(2).map { it.code })
    }

    @Test
    fun trainCatalogContainsSyncedSpecialsAndRanksExactFirst() {
        val trainsAsset = File("src/main/assets/trains.txt").takeIf { it.exists() }
            ?: File("app/src/main/assets/trains.txt")
        assertTrue("trains.txt should exist", trainsAsset.exists())
        val raw = trainsAsset.readText()
        assertTrue(raw.contains("01245 - CSMT GKP SPL"))
        assertTrue(raw.contains("01246 - BGP CSMT SPL"))

        val catalog = TrainCatalogRepository(
            initialTrains = listOf(
                TrainInfo("165540", "OTHER"),
                TrainInfo("91655", "SMVB EXPRESS"),
                TrainInfo("16554", "LTT SMVB EXP")
            )
        )
        val ranked = catalog.search("16554")
        assertEquals("16554", ranked.first().number)
    }

    @Test
    fun validationRejectsPartialUnpickedStationAndBadGstPin() {
        val futureDate = Validation.formatDate(LocalDate.now().plusDays(5))
        val badProfile = BookingProfile(
            name = "Test",
            journey = Journey(
                fromCode = "",
                fromName = "MUMBAI CENT",
                toCode = "LNL",
                toName = "LONAVALA",
                date = futureDate,
                username = "user1",
                password = "secret"
            ),
            passengers = listOf(Passenger(name = "Rahul", age = 28)),
            invoice = InvoiceDetails(gstin = "27AABCU9603R1ZM", pin = "123")
        )
        val errors = Validation.validate(badProfile)
        assertTrue(errors.any { it.contains("From station") })
        assertTrue(errors.any { it.contains("6-digit pincode") })
    }

    @Test
    fun payloadBuilderMapsChildAgeRefreshTimingAndPaymentFieldsAccurately() {
        val profile = BookingProfile(
            name = "TatkalRun",
            journey = Journey(
                fromCode = "TNA",
                fromName = "THANE",
                toCode = "LNL",
                toName = "LONAVALA",
                date = "25-05-2026",
                travelClass = "SL",
                quota = "TATKAL (TQ)",
                trainNumber = "16554",
                trainName = "LTT SMVB EXP",
                username = "irctc_u",
                password = "pw",
                availabilityTiming = "AT_8AM",
                autoRefreshTime = "59:58",
                paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[1],
                paymentMethod = "UPI"
            ),
            passengers = listOf(Passenger(name = "Rahul", age = 30, optBerth = true, bedRoll = true)),
            children = listOf(Passenger(name = "Kiddo", age = null, gender = "Male")),
            payment = PaymentDetails(method = "UPI", fillManually = false, upiMethod = "PhonePe UPI")
        )
        val payload = BookingPayloadBuilder.fromProfile(profile)
        assertEquals(2, payload.children.first().age)
        assertEquals(0, payload.clickOption)
        assertEquals(2, payload.refreshSecIndex)
        assertEquals("UPI_VPA", payload.pymtChoiceKey)
        assertEquals("UPI_VPA", payload.paymentMethodKey)
        assertEquals("BHIM/ UPI/ USSD", payload.paymentMethodLabel)
        assertTrue(payload.pymtAutofill)

        val script = AutoFillScript.build(payload)
        assertFalse("Must not contain ES2020 optional chaining", script.contains("?."))
        assertFalse("Must not contain ES2020 nullish coalescing", script.contains("??"))
        assertTrue(script.contains("stopRefreshBtn"))
        assertTrue(script.contains("timerBox"))
        assertTrue(script.contains("QbBridge.post"))
        assertTrue(script.contains("preloaderP"))
        assertTrue(script.contains("disable-book"))
        assertTrue(AutoFillEngine.isPaymentSelectionRoute("https://www.irctc.co.in/nget/payment/bkgPaymentOptions"))
    }

    @Test
    fun saveShowsQuotaStartedInfoWhileStartBookingLaunchesGeneralDirectAndChecksTatkalWindow() = runTest(testDispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), plainCipher, testDispatcher)
        val ids = IrctcIdStore(InMemoryBlobStore(), plainCipher, testDispatcher)
        val created = store.upsert(
            BookingProfile(
                name = "QuickTest",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = Validation.formatDate(LocalDate.now().plusDays(1)),
                    travelClass = "SL",
                    quota = "GENERAL (GN)",
                    trainNumber = "11041",
                    trainName = "DR SNSI EXP",
                    username = "userA",
                    password = "passA"
                ),
                passengers = listOf(Passenger(name = "Rahul", age = 28))
            )
        )!!

        val vm = FormEditorViewModel(created.id, null, store, ids)
        advanceUntilIdle()

        // Save (S(true) parity) triggers quota already-started info alert with null pendingBookingId
        vm.saveWithQuotaInfo()
        advanceUntilIdle()
        assertNotNull("Expected Save to surface quota started info", vm.state.value.quotaInfoMessage)
        vm.dismissQuotaInfo()

        // startBooking (Book Now parity) skips already-started blocking dialog for GN and goes straight to booking
        vm.startBooking()
        advanceUntilIdle()
        assertEquals("booking/${created.id}", vm.navEvent.value)
        vm.consumeNav()

        // Tatkal 09:58 / 10:58 AM guard parity (nf4.java)
        val acEarly = BookingOptions.tatkalLogoutWarningIfNeeded(
            "3A",
            "TATKAL (TQ)",
            java.time.LocalTime.of(9, 45)
        )
        assertNotNull(acEarly)
        assertTrue(acEarly!!.contains("09:58 AM"))

        val slEarly = BookingOptions.tatkalLogoutWarningIfNeeded(
            "SL",
            "TATKAL (TQ)",
            java.time.LocalTime.of(10, 45)
        )
        assertNotNull(slEarly)
        assertTrue(slEarly!!.contains("10:58 AM"))

        val slOnTime = BookingOptions.tatkalLogoutWarningIfNeeded(
            "SL",
            "TATKAL (TQ)",
            java.time.LocalTime.of(10, 59)
        )
        assertEquals(null, slOnTime)
    }

    @Test
    fun formEditorPreservesPickedTrainDateQuotaSyncsPasswordAndShowsQuotaInfo() = runTest(testDispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), plainCipher, testDispatcher)
        val irctcIds = IrctcIdStore(InMemoryBlobStore(), plainCipher, testDispatcher)
        irctcIds.save("userA", "passA")
        irctcIds.save("userB", "passB")

        val created = store.upsert(
            BookingProfile(
                name = "Test",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = Validation.formatDate(LocalDate.now().plusDays(1)),
                    travelClass = "3A",
                    quota = "GENERAL (GN)",
                    username = "userA",
                    password = "passA"
                ),
                passengers = listOf(Passenger(name = "Rahul", age = 29))
            )
        )!!

        val vm = FormEditorViewModel(created.id, null, store, irctcIds)
        advanceUntilIdle()

        vm.setUsername("userB")
        advanceUntilIdle()
        assertEquals("passB", vm.state.value.profile.journey.password)

        val newDate = Validation.formatDate(LocalDate.now().plusDays(3))
        vm.applyTrainSelection(
            profileId = created.id,
            selection = SelectedTrain(number = "16554", name = "LTT SMVB EXP", travelClass = "SL"),
            pickedDate = newDate,
            pickedQuota = "TATKAL (TQ)"
        )
        advanceUntilIdle()

        val updatedJourney = vm.state.value.profile.journey
        assertEquals("16554", updatedJourney.trainNumber)
        assertEquals("SL", updatedJourney.travelClass)
        assertEquals(newDate, updatedJourney.date)
        assertEquals("TATKAL (TQ)", updatedJourney.quota)

        vm.setQuota("GENERAL (GN)")
        vm.requestBookNow()
        advanceUntilIdle()

        assertNotNull("Expected quota already-started info message", vm.state.value.quotaInfoMessage)
        vm.confirmQuotaBooking()
        assertEquals("booking/${created.id}", vm.navEvent.value)
    }

    @Test
    fun webViewBridgeConsoleParserAndMobileLoginFallbackInScript() {
        val parsed = BookingWebViewManager.parseBridgeConsoleEvent(
            """__QB_EVT__:{"t":"stage","p":"JOURNEY_SEARCH|Filling Journey Search"}"""
        )
        assertEquals("stage" to "JOURNEY_SEARCH|Filling Journey Search", parsed)
        assertEquals(null, BookingWebViewManager.parseBridgeConsoleEvent("normal console log"))
        assertFalse(BookingWebViewManager.shouldForwardConsoleMessage("Mixed Content: insecure image", isError = false))
        assertTrue(BookingWebViewManager.shouldForwardConsoleMessage("Uncaught TypeError: boom", isError = true))
        assertTrue(BookingWebViewManager.shouldForwardConsoleMessage("Selected station: NEW DELHI - NDLS", isError = false))

        val script = AutoFillScript.build(
            BookingPayloadBuilder.fromProfile(
                BookingProfile(
                    name = "MobileTest",
                    journey = Journey(
                        fromCode = "NDLS",
                        toCode = "BSB",
                        date = Validation.formatDate(LocalDate.now().plusDays(1)),
                        travelClass = "3A",
                        quota = "GENERAL (GN)",
                        username = "demoUser",
                        password = "demoPass"
                    )
                )
            )
        )
        assertTrue(script.contains("__QB_EVT__:"))
        assertTrue(script.contains("loginGiveUp"))
        assertTrue(script.contains("findLastVisibleMenuToggle"))
        assertTrue(script.contains("QB_BOOT_"))
    }
}
