package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import com.quickbooking.app.ui.webview.BookingStage
import com.quickbooking.app.ui.webview.BookingWebViewManager
import com.quickbooking.app.ui.webview.PaymentOutcomeDetector
import com.quickbooking.app.ui.webview.PaymentOutcomeKind
import com.quickbooking.app.ui.webview.PortalStage
import com.quickbooking.app.ui.webview.UpiPaymentResultParser
import com.quickbooking.app.ui.webview.UpiPaymentStatus
import com.quickbooking.app.ui.webview.BookingViewModel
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
import java.io.File
import java.time.LocalDate

private class UpiReturnCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class UpiPaymentReturnTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun loadSource(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$relativePath")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate $relativePath for test")
    }

    // ---- 1. UPI launch flags: same-task by default, NEW_TASK only as fallback ----

    @Test
    fun upiLaunchFlags_noNewTaskByDefault_andFallbackAddsIt() {
        val newTask = BookingWebViewManager.FLAG_ACTIVITY_NEW_TASK_VALUE
        assertEquals(0x10000000, newTask)

        // Default launch: NEW_TASK stripped even if the intent carried it.
        val withNewTask = newTask or 0x04000000
        val sameTask = BookingWebViewManager.upiLaunchFlags(withNewTask, includeNewTask = false)
        assertEquals(0, sameTask and newTask)
        // Other flags (e.g. FLAG_ACTIVITY_CLEAR_TOP) are preserved.
        assertEquals(0x04000000, sameTask and 0x04000000)

        // Clean fallback path explicitly opts back into NEW_TASK.
        val fallback = BookingWebViewManager.upiLaunchFlags(sameTask, includeNewTask = true)
        assertTrue(fallback and newTask != 0)
        assertEquals(0x04000000, fallback and 0x04000000)
    }

    @Test
    fun webViewManager_launchesViaActivityResultLauncherWithoutNewTaskFirst() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewManager.kt"
        )
        assertTrue("UPI must go through the ActivityResultLauncher", source.contains("upiActivityLauncher"))
        assertTrue(
            "first attempt must not use FLAG_ACTIVITY_NEW_TASK",
            source.contains("upiLaunchFlags(intent.flags, includeNewTask = false)")
        )
        assertTrue(
            "clean NEW_TASK fallback must exist for apps that require it",
            source.contains("upiLaunchFlags(intent.flags, includeNewTask = true)")
        )
        assertTrue(
            "WebView JS timers must be kept alive during UPI payment",
            source.contains("resumeTimers()") && source.contains("keepWebViewAliveForPayment")
        )
    }

    // ---- 2. ActivityResult response parsing ----

    @Test
    fun upiResultParser_successWithTxnRef() {
        val info = UpiPaymentResultParser.parse(
            resultCode = UpiPaymentResultParser.RESULT_OK,
            response = "Status=SUCCESS&txnRef=T123456789&ApprovalRefNo=APR99&txnId=TXN42"
        )
        assertEquals(UpiPaymentStatus.SUCCESS, info.status)
        assertEquals("T123456789", info.txnRef)
        assertEquals("APR99", info.approvalRef)
        assertEquals("TXN42", info.txnId)
        assertTrue(info.message.contains("checking IRCTC ticket confirmation"))
    }

    @Test
    fun upiResultParser_failureAndCancelled() {
        val failure = UpiPaymentResultParser.parse(
            resultCode = UpiPaymentResultParser.RESULT_OK,
            response = "Status=FAILURE&txnRef=T999&responseMessage=Insufficient+funds"
        )
        assertEquals(UpiPaymentStatus.FAILURE, failure.status)
        assertEquals("T999", failure.txnRef)
        assertTrue(failure.message.contains("Payment failed/cancelled"))
        assertTrue(failure.message.contains("Insufficient funds"))

        val cancelled = UpiPaymentResultParser.parse(
            resultCode = UpiPaymentResultParser.RESULT_CANCELED,
            response = null
        )
        assertEquals(UpiPaymentStatus.CANCELLED, cancelled.status)
        assertTrue(cancelled.message.contains("Payment failed/cancelled"))
    }

    @Test
    fun upiResultParser_submittedAndUnknownShapes() {
        val submitted = UpiPaymentResultParser.parse(
            resultCode = UpiPaymentResultParser.RESULT_OK,
            response = "status=SUBMITTED&txnRef=T777"
        )
        assertEquals(UpiPaymentStatus.SUBMITTED, submitted.status)
        assertEquals("T777", submitted.txnRef)

        // Many UPI apps return RESULT_OK with no payload: stay UNKNOWN and let
        // the IRCTC page scan decide (never claim success/failure blindly).
        val unknown = UpiPaymentResultParser.parse(
            resultCode = UpiPaymentResultParser.RESULT_OK,
            response = null
        )
        assertEquals(UpiPaymentStatus.UNKNOWN, unknown.status)
        assertEquals("", unknown.txnRef)
    }

    // ---- 3. Post-payment IRCTC DOM detection ----

    @Test
    fun paymentOutcomeDetector_ticketBookedExtractsPnr() {
        val outcome = PaymentOutcomeDetector.detect(
            "Booking Confirmation Your ticket has been booked successfully. " +
                "PNR Number: 8234567890 Transaction Successful amount debited."
        )
        assertEquals(PaymentOutcomeKind.BOOKED, outcome.kind)
        assertEquals("8234567890", outcome.pnr)
        assertEquals("Ticket Booked! PNR: 8234567890", outcome.message)
    }

    @Test
    fun paymentOutcomeDetector_paymentFailedWithReason() {
        val outcome = PaymentOutcomeDetector.detect(
            "Transaction Failed. Payment declined by your bank. " +
                "Please try again or use another payment method."
        )
        assertEquals(PaymentOutcomeKind.FAILED, outcome.kind)
        assertEquals("", outcome.pnr)
        assertTrue(outcome.message.contains("Transaction Failed"))
        assertTrue(outcome.message.contains("declined by your bank"))
    }

    @Test
    fun paymentOutcomeDetector_paymentDoneWithoutPnrIsPendingNotBooked() {
        val outcome = PaymentOutcomeDetector.detect(
            "Payment Successful. IRCTC is confirming your booking, please wait."
        )
        assertEquals(PaymentOutcomeKind.PENDING, outcome.kind)
        assertEquals("", outcome.pnr)
        assertTrue(outcome.message.contains("checking IRCTC ticket confirmation"))
    }

    @Test
    fun paymentOutcomeDetector_normalPagesAreUnknown() {
        assertEquals(
            PaymentOutcomeKind.UNKNOWN,
            PaymentOutcomeDetector.detect("Passenger Details Form Name Age Gender").kind
        )
        assertEquals(PaymentOutcomeKind.UNKNOWN, PaymentOutcomeDetector.detect("").kind)
        assertEquals(PaymentOutcomeKind.UNKNOWN, PaymentOutcomeDetector.detect(null).kind)
    }

    // ---- 4. ViewModel banner wiring ----

    private suspend fun kotlinx.coroutines.test.TestScope.createViewModel(): BookingViewModel {
        val store = ProfileStore(InMemoryBlobStore(), UpiReturnCipher(), dispatcher)
        val created = store.upsert(
            BookingProfile(
                name = "UpiReturnForm",
                journey = Journey(
                    fromCode = "TNA",
                    fromName = "THANE",
                    toCode = "LNL",
                    toName = "LONAVALA",
                    date = Validation.formatDate(LocalDate.now().plusDays(3)),
                    travelClass = "3A",
                    quota = "TATKAL (TQ)",
                    trainNumber = "12123"
                ),
                passengers = listOf(Passenger(name = "Asha", age = 30))
            )
        )!!
        val vm = BookingViewModel(created.id, store)
        advanceUntilIdle()
        return vm
    }

    @Test
    fun viewModel_upiReturnSuccessShowsCheckingBanner() = runTest(dispatcher) {
        val vm = createViewModel()
        vm.onScriptEvent(
            "upi_return",
            """{"status":"SUCCESS","txnRef":"T123456789","approvalRef":"APR99","reason":"","message":"Payment completed — checking IRCTC ticket confirmation..."}"""
        )
        val state = vm.state.value
        assertEquals(UpiPaymentStatus.SUCCESS, state.upiStatus)
        assertTrue(state.paymentBannerMessage.contains("checking IRCTC ticket confirmation"))
        assertTrue(state.stageMessage.contains("checking IRCTC ticket confirmation"))
        assertEquals(BookingStage.RUNNING, state.bookingStage)
        assertFalse(state.isAutomationPaused)
        assertTrue(state.paymentBannerTick > 0)
        assertTrue(state.attentionTick > 0)
    }

    @Test
    fun viewModel_ticketBookedShowsGreenOutcomeWithPnr() = runTest(dispatcher) {
        val vm = createViewModel()
        vm.onScriptEvent(
            "payment_outcome",
            """{"kind":"BOOKED","pnr":"8234567890","message":"Ticket Booked! PNR: 8234567890","url":"https://www.irctc.co.in/nget/booking-confirmation"}"""
        )
        val state = vm.state.value
        assertEquals(PaymentOutcomeKind.BOOKED, state.paymentOutcomeKind)
        assertEquals("8234567890", state.paymentPnr)
        assertEquals("Ticket Booked! PNR: 8234567890", state.paymentBannerMessage)
        assertEquals(PortalStage.COMPLETED, state.portalStage)
        assertEquals(BookingStage.COMPLETED, state.bookingStage)

        // Identical repeat (manager rescans) must not re-fire the banner tick.
        val tick = state.paymentBannerTick
        vm.onScriptEvent(
            "payment_outcome",
            """{"kind":"BOOKED","pnr":"8234567890","message":"Ticket Booked! PNR: 8234567890","url":"https://www.irctc.co.in/nget/booking-confirmation"}"""
        )
        assertEquals(tick, vm.state.value.paymentBannerTick)
    }

    @Test
    fun viewModel_paymentFailedShowsRedOutcome() = runTest(dispatcher) {
        val vm = createViewModel()
        vm.onScriptEvent(
            "payment_outcome",
            """{"kind":"FAILED","pnr":"","message":"Payment/Booking Failed: Transaction Failed. Payment declined by your bank.","url":"https://www.irctc.co.in/nget/payment-options"}"""
        )
        val state = vm.state.value
        assertEquals(PaymentOutcomeKind.FAILED, state.paymentOutcomeKind)
        assertTrue(state.paymentBannerMessage.contains("declined by your bank"))
        assertEquals(PortalStage.ERROR, state.portalStage)
        assertEquals(BookingStage.FAILED, state.bookingStage)
    }

    // ---- 5. Injected JS mirrors the detector ----

    @Test
    fun autoFillScript_andManagerScan_detectBookedPnrAndFailure() {
        val profile = BookingProfile(
            name = "UpiJsForm",
            journey = Journey(
                fromCode = "TNA",
                fromName = "THANE",
                toCode = "LNL",
                toName = "LONAVALA",
                date = Validation.formatDate(LocalDate.now().plusDays(3)),
                travelClass = "3A",
                quota = "TATKAL (TQ)",
                trainNumber = "12123"
            ),
            passengers = listOf(Passenger(name = "Asha", age = 30))
        )
        val script = AutoFillScript.build(BookingPayloadBuilder.fromProfile(profile))
        assertTrue(script.contains("handlePostPaymentOutcome"))
        assertTrue(script.contains("payment_outcome"))
        assertTrue(script.contains("PNR"))
        assertTrue(script.contains("TICKET BOOKED"))
        assertTrue(script.contains("TRANSACTION FAILED"))
        assertTrue(script.contains("app-booking-confirmation"))
        assertTrue(script.contains("BOOKED • PNR "))

        val scan = BookingWebViewManager.buildPostPaymentScanScript()
        assertTrue(scan.contains("payment_outcome"))
        assertTrue(scan.contains("PNR"))
        assertTrue(scan.contains("TICKET BOOKED"))
        assertTrue(scan.contains("TRANSACTION FAILED"))
        assertTrue(scan.contains("app-booking-confirmation"))
        assertTrue(scan.contains("QbBridge"))
    }
}
