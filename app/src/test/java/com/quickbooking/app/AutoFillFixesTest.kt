package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.webview.AutoFillEngine
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

private class IdentityCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AutoFillFixesTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun bookingPayloadScrubsSearchTrainNumberAndBuildsExpectedFields() {
        val futureDate = Validation.formatDate(LocalDate.now().plusDays(2))
        val profile = BookingProfile(
            id = "p1",
            name = "TestForm",
            journey = Journey(
                fromCode = "NDLS",
                toCode = "CNB",
                date = futureDate,
                travelClass = "3A",
                quota = "TATKAL (TQ)",
                trainNumber = "SEARCH",
                username = "demoUser",
                password = "demoPass"
            ),
            passengers = listOf(Passenger(name = "Riya", age = 24, gender = "Female"))
        )

        val payload = BookingPayloadBuilder.fromProfile(profile)
        assertEquals("", payload.trainNumber)
        assertEquals("TQ", payload.quotaCode)
        assertEquals("TATKAL", payload.quotaLabel)
        assertEquals("3A", payload.travelClass)

        val js = AutoFillScript.build(payload)
        assertTrue(js.contains("INVALID_TRAINS = new Set(['', 'SEARCH'"))
        assertTrue(js.contains("p-dropdown[formControlName=\"travelClass\"]"))
        assertTrue(js.contains(".ui-dropdown-items li"))
        assertTrue(js.contains("p-dropdownitem li"))
        assertTrue(js.contains("[role=\"option\"]"))
        assertTrue(js.contains("dismissWelcomeModal()"))
        assertTrue(js.contains("dismissOverlays()"))
        assertTrue(js.contains("ENGLISH"))
        assertTrue(js.contains("resolveTextInput"))
        assertTrue(js.contains("nativeSetInputValue"))
        assertTrue(js.contains("findLeafClassTile"))
        assertTrue(js.contains("isLoadedAvailabilityBox"))
        assertTrue(js.contains("selected-class"))
        assertTrue(js.contains("function isLoaderPresent()"))
        assertTrue(js.contains("LOGIN / REGISTER"))
    }

    @Test
    fun bookNowNeverRoutesWithLiteralSearchTrainAndRedirectsToAvailability() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), IdentityCipher(), dispatcher)
        val ids = IrctcIdStore(InMemoryBlobStore(), IdentityCipher(), dispatcher)
        val vm = FormEditorViewModel("new", "TatkalTrip", store, ids)

        val futureDate = Validation.formatDate(LocalDate.now().plusDays(1))
        vm.setFrom("NDLS", "NEW DELHI")
        vm.setTo("CNB", "KANPUR CENTRAL")
        vm.setDate(futureDate)
        vm.setClass("SL")
        vm.setUsername("irctc_demo")
        vm.updatePassenger(0, Passenger(name = "Kiran", age = 30, gender = "Male"))
        vm.setTrain("SEARCH", "")

        vm.bookNow().join()
        advanceUntilIdle()

        val nav = vm.navEvent.value
        assertEquals("", vm.state.value.profile.journey.trainNumber)
        assertTrue(nav != null && nav.startsWith("availability/"))
        assertFalse(nav.orEmpty().startsWith("booking/"))
    }

    @Test
    fun sensitivePaymentRoutesAreHalted() {
        assertTrue(AutoFillEngine.isSensitiveRoute("https://www.irctc.co.in/nget/payment/bkgPaymentOptions"))
        assertTrue(AutoFillEngine.isSensitiveRoute("https://securegw.paytm.in/theia/processTransaction"))
        assertFalse(AutoFillEngine.isSensitiveRoute("https://www.irctc.co.in/nget/train-search"))
    }
}
