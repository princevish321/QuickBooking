package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

private class PaymentAuditCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * SMS-permission crash fix + Payment tab audit fixes: registry-free grant
 * path, ON_RESUME status sources, QR flag sync, COD provider plumbing,
 * option-list coverage, and full sub-field save round-trip.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PaymentAuditFixTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun baseProfile() = BookingProfile(
        name = "PayAudit",
        journey = Journey(
            fromCode = "TNA", fromName = "THANE",
            toCode = "LNL", toName = "LONAVALA",
            date = Validation.formatDate(LocalDate.now().plusDays(2)),
            travelClass = "SL", quota = "GENERAL (GN)",
            trainNumber = "12123",
            username = "irctc_u", password = "pw"
        ),
        passengers = listOf(Passenger(name = "Asha Rao", age = 31))
    )

    private suspend fun TestScope.newVm(): Pair<FormEditorViewModel, ProfileStore> {
        val store = ProfileStore(InMemoryBlobStore(), PaymentAuditCipher(), dispatcher)
        val ids = IrctcIdStore(InMemoryBlobStore(), PaymentAuditCipher(), dispatcher)
        val saved = store.upsert(baseProfile())!!
        advanceUntilIdle()
        val vm = FormEditorViewModel(saved.id, null, store, ids)
        advanceUntilIdle()
        return vm to store
    }

    @Test
    fun smsGrantPathIsRegistryFreeAndCrashProof() {
        val section = java.io.File(
            "src/main/java/com/quickbooking/app/ui/payment/PaymentPermissionsSection.kt"
        ).readText()
        assertTrue("registry-free request", section.contains("PaymentPermissionRequest.requestSms"))
        assertFalse(
            "no ActivityResult permission contract (16-bit requestCode overflow)",
            section.contains("ActivityResultContracts.RequestPermission")
        )
        assertTrue("restricted-settings helper dialog", section.contains("Open App Info (Allow Restricted Settings)"))
        assertTrue("app info intent", section.contains("ACTION_APPLICATION_DETAILS_SETTINGS"))

        val helper = java.io.File(
            "src/main/java/com/quickbooking/app/ui/payment/PaymentPermissionRequest.kt"
        ).readText()
        assertTrue("classic requestPermissions", helper.contains("requestPermissions(SMS_PERMISSIONS, REQUEST_CODE)"))
        assertTrue("denial resolves false, never throws", helper.contains("callback(false)"))

        val main = java.io.File("src/main/java/com/quickbooking/app/MainActivity.kt").readText()
        assertTrue(
            "result routed from MainActivity",
            main.contains("onRequestPermissionsResult") && main.contains("PaymentPermissionRequest.onResult")
        )

        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.permission.RECEIVE_SMS"))
        assertTrue(manifest.contains("android.permission.READ_SMS"))
        assertTrue(
            "telephony not required",
            manifest.contains("android.hardware.telephony") && manifest.contains("android:required=\"false\"")
        )
    }

    @Test
    fun permissionStatusCoversAllThreeSourcesOnResume() {
        val section = java.io.File(
            "src/main/java/com/quickbooking/app/ui/payment/PaymentPermissionsSection.kt"
        ).readText()
        assertTrue("ON_RESUME observer", section.contains("Lifecycle.Event.ON_RESUME"))
        assertTrue("notification compat check", section.contains("getEnabledListenerPackages"))
        assertTrue("accessibility check", section.contains("enabled_accessibility_services"))
        assertTrue("status line SMS", section.contains("SMS: "))
        assertTrue("status line notif", section.contains("NOTIFICATION ACCESS: "))
        assertTrue("status line assist", section.contains("UPI ASSIST: "))
    }

    @Test
    fun setPaymentMethodSyncsQrFlagAndJourneyMode() = runTest(dispatcher) {
        val (vm, _) = newVm()
        vm.setPaymentMethod("SCAN_AND_PAY")
        advanceUntilIdle()
        var p = vm.state.value.profile
        assertEquals("SCAN_AND_PAY", p.payment.method)
        assertTrue("qr flag synced on radio pick", p.payment.qrPayment)
        assertEquals("SCAN_AND_PAY", p.journey.paymentMethod)
        assertEquals(BookingOptions.PASSENGER_PAYMENT_MODES[1], p.journey.paymentMode)

        vm.setPaymentMethod("UPI_VPA")
        advanceUntilIdle()
        p = vm.state.value.profile
        assertEquals("UPI_VPA", p.payment.method)
        assertFalse("qr flag cleared", p.payment.qrPayment)
        assertEquals(BookingOptions.PASSENGER_PAYMENT_MODES[1], p.journey.paymentMode)
    }

    @Test
    fun allPaymentSubFieldsPersistOnSave() = runTest(dispatcher) {
        val (vm, store) = newVm()
        vm.setPaymentMethod("IRCTC_IPAY")
        vm.setVpa("7039504737@ybl")
        vm.setUpiPin("1234")
        vm.setUpiApp("PhonePe")
        vm.setCardNumber("4111111111111111")
        vm.setExpiryMonth("12")
        vm.setExpiryYear("2030")
        vm.setCvv("123")
        vm.setNameOnCard("Asha Rao")
        vm.setStaticPassword("staticpw1")
        vm.setWalletUsername("9876543210")
        vm.setBank("HDFC Bank")
        vm.setNetBankingUsername("netuser1")
        vm.setEWallet("PhonePe Wallet")
        vm.setCardGateway("IRCTC iPay")
        vm.setAutofillOtp(true)
        advanceUntilIdle()
        vm.save()
        advanceUntilIdle()

        val reloaded = store.cached(vm.state.value.profile.id)!!
        val pay = reloaded.payment
        assertEquals("IRCTC_IPAY", pay.method)
        assertEquals("7039504737@ybl", pay.vpa)
        assertEquals("1234", pay.upiPin)
        assertEquals("PhonePe", pay.upiApp)
        assertEquals("4111111111111111", pay.cardNumber)
        assertEquals("123", pay.cvv)
        assertEquals("staticpw1", pay.staticPassword)
        assertEquals("9876543210", pay.walletUsername)
        assertEquals("HDFC Bank", pay.bank)
        assertEquals("netuser1", pay.netBankingUsername)
        assertEquals("PhonePe Wallet", pay.eWallet)
        assertEquals("IRCTC iPay", pay.cardGateway)
        assertTrue(pay.autofillOtp)
    }

    @Test
    fun optionListsCoverSpecValues() {
        assertTrue(BookingOptions.CARD_GATEWAYS.contains("IRCTC iPay"))
        assertTrue(BookingOptions.CARD_GATEWAYS.contains("SBI"))
        assertTrue(BookingOptions.CARD_GATEWAYS.any { it.contains("PayU") })
        assertTrue(BookingOptions.CARD_GATEWAYS.contains("Razorpay"))
        assertTrue(BookingOptions.E_WALLETS.contains("PhonePe Wallet"))
        assertTrue(BookingOptions.E_WALLETS.contains("IRCTC eWallet"))
        assertTrue(BookingOptions.E_WALLETS.contains("Freecharge Wallet"))
        assertTrue(BookingOptions.POD_PROVIDERS.contains("ePayLater"))
        assertTrue(BookingOptions.POD_PROVIDERS.contains("Paytm Postpaid"))
        listOf("State Bank of India", "HDFC Bank", "ICICI Bank", "Axis Bank", "Kotak Mahindra Bank")
            .forEach { assertTrue("bank $it", BookingOptions.BANKS.contains(it)) }
    }

    @Test
    fun bookedLabelCarriesPnrAndStatus() {
        assertEquals(
            "BOOKED • PNR 8534927160 (CNF)",
            com.quickbooking.app.ui.webview.SlotStepMapper.labelFor(
                com.quickbooking.app.ui.webview.PortalStage.COMPLETED,
                routeShort = "BSB → TNA",
                trainNum = "22178",
                userName = "irctc_u",
                qrPresent = false,
                bookingText = "BOOKED • PNR 8534927160 (CNF)"
            )
        )
        val script = java.io.File(
            "src/main/java/com/quickbooking/app/ui/webview/AutoFillScript.kt"
        ).readText()
        assertTrue("BOOKED pill built in script", script.contains("BOOKED • PNR "))
        assertTrue("failed pill built in script", script.contains("PAYMENT FAILED / PENDING"))
        assertTrue("generate QR needle", script.contains("GENERATE QR"))
        assertTrue(
            "no manual halt for QR gate",
            script.contains("choice !== 'SCAN_AND_PAY'")
        )
        val grid = java.io.File(
            "src/main/java/com/quickbooking/app/ui/slots/MultiSlotGridActivity.kt"
        ).readText()
        assertTrue("grid Copy PNR pill", grid.contains("Copy PNR"))
        assertTrue("grid ticket banner", grid.contains("card.pnr.isNotBlank()"))
    }

    @Test
    fun codPayloadCarriesSavedPodProvider() {
        val profile = baseProfile().copy(
            payment = PaymentDetails(method = "COD", bank = "ePayLater")
        )
        val payload = BookingPayloadBuilder.fromProfile(profile)
        assertEquals("COD", payload.paymentMethodKey)
        assertEquals("ePayLater", payload.bankChoice)
    }
}
