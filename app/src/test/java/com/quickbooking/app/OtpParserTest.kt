package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.ui.payment.OtpParser
import com.quickbooking.app.ui.payment.PaymentOtpBus
import com.quickbooking.app.ui.webview.BookingViewModel
import com.quickbooking.app.ui.webview.ReportSink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class OtpCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * User-consented SMS/Notification OTP autofill: parser rules, bus, VM
 * injection gating, and source anchors for the permission surfaces.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OtpParserTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        PaymentOtpBus.clear()
    }

    @After
    fun tearDown() {
        PaymentOtpBus.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun extractsKeywordAnchoredOtps() {
        assertEquals("482913", OtpParser.extractOtp("Your OTP is 482913. Do not share it with anyone."))
        assertEquals("482913", OtpParser.extractOtp("482913 is your verification code"))
        assertEquals("5678", OtpParser.extractOtp("Enter PIN 5678 to complete payment"))
        assertEquals("482913", OtpParser.extractOtp("OTP expires in 5 minutes. Your code is 482913"))
        // Bare digits / too-short codes never match (keyword anchor required).
        assertNull(OtpParser.extractOtp("778899"))
        assertNull(OtpParser.extractOtp("Your OTP is 42"))
    }

    @Test
    fun rejectsNonOtpMessages() {
        assertNull(OtpParser.extractOtp(null))
        assertNull(OtpParser.extractOtp(""))
        assertNull(OtpParser.extractOtp("Rs.1,200 debited from account ending 4829"))
        assertNull(OtpParser.extractOtp("Balance is Rs 1200. Thank you for banking with us"))
        assertNull(OtpParser.extractOtp("Your train 22178 will depart at 09:45"))
        assertNull(OtpParser.extractOtp("Offer valid till 2026. OTP unavailable"))
    }

    @Test
    fun busKeepsOnlyValidCodes() {
        PaymentOtpBus.emitFromText("Your OTP is 482913")
        assertEquals("482913", PaymentOtpBus.latest.value)
        PaymentOtpBus.emitFromText("Rs.5000 cashback credited")
        assertEquals("482913", PaymentOtpBus.latest.value)
        PaymentOtpBus.emit("12")
        assertEquals("482913", PaymentOtpBus.latest.value)
        PaymentOtpBus.clear()
        assertEquals(null, PaymentOtpBus.latest.value)
    }

    private fun profileFor(autofillOtp: Boolean) = BookingProfile(
        name = "OtpForm",
        journey = Journey(
            fromCode = "BSB", fromName = "VARANASI JN",
            toCode = "TNA", toName = "THANE",
            date = "14/12/2026",
            travelClass = "SL", quota = "TATKAL (TQ)",
            trainNumber = "22178",
            username = "irctc_u", password = "pw",
            mobile = "9876543210"
        ),
        passengers = listOf(Passenger(name = "Asha Rao", age = 31)),
        payment = PaymentDetails(method = "UPI_VPA", autofillOtp = autofillOtp)
    )

    @Test
    fun viewModelInjectsOtpOnlyWhenFormEnablesAutofill() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), OtpCipher(), dispatcher)
        val created = store.upsert(profileFor(autofillOtp = true))!!
        val vm = BookingViewModel(created.id, store, ReportSink { })
        advanceUntilIdle()

        PaymentOtpBus.emitFromText("Your OTP is 482913")
        advanceUntilIdle()
        assertEquals(
            "window.__qbSetPaymentOtp && window.__qbSetPaymentOtp(\"482913\")",
            vm.scriptToInject.value
        )
    }

    @Test
    fun viewModelIgnoresOtpWhenFormDisablesAutofill() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), OtpCipher(), dispatcher)
        val created = store.upsert(profileFor(autofillOtp = false))!!
        val vm = BookingViewModel(created.id, store, ReportSink { })
        advanceUntilIdle()

        PaymentOtpBus.emitFromText("Your OTP is 482913")
        advanceUntilIdle()
        val injected = vm.scriptToInject.value.orEmpty()
        assertTrue("no OTP injection when autofill off", !injected.contains("__qbSetPaymentOtp"))
    }

    @Test
    fun permissionSurfacesAndManifestAreWired() {
        val section = java.io.File(
            "src/main/java/com/quickbooking/app/ui/payment/PaymentPermissionsSection.kt"
        ).readText()
        assertTrue(section.contains("Payment Permissions & Assist"))
        assertTrue(section.contains("SMS / Notification OTP Auto-Fill"))
        assertTrue(section.contains("UPI App Auto-Assist (PhonePe / GPay / Paytm)"))
        assertTrue(section.contains("Grant SMS Permission"))
        assertTrue(section.contains("ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        assertTrue(section.contains("ACTION_ACCESSIBILITY_SETTINGS"))

        val editor = java.io.File(
            "src/main/java/com/quickbooking/app/ui/profile/FormEditorScreen.kt"
        ).readText()
        assertTrue("editor hosts section", editor.contains("PaymentPermissionsSection"))

        val settings = java.io.File(
            "src/main/java/com/quickbooking/app/ui/backup/BackupScreen.kt"
        ).readText()
        assertTrue("settings hosts section", settings.contains("PaymentPermissionsSection"))

        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("RECEIVE_SMS"))
        assertTrue(manifest.contains("SmsOtpReceiver"))
        assertTrue(manifest.contains("PaymentNotificationListener"))
        assertTrue(manifest.contains("QuickBookingPaymentAssistService"))
        assertTrue(manifest.contains("BIND_ACCESSIBILITY_SERVICE"))
    }
}
