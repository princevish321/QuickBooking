package com.quickbooking.app

import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import com.quickbooking.app.ui.webview.BookingViewModel
import com.quickbooking.app.ui.webview.PaymentOutcomeKind
import com.quickbooking.app.ui.webview.QrDetectorScript
import com.quickbooking.app.ui.webview.ReportSink
import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class QrPayCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * 1-tap QR Pay (Bharat QR / Scan & Pay): payload forcing, ViewModel toggle,
 * live-script hook, and source anchors for every UI surface.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QrPayToggleTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun profileFor(method: String, upiMode: String = "Pay using UPI app") = BookingProfile(
        name = "QrForm",
        journey = Journey(
            fromCode = "BSB", fromName = "VARANASI JN",
            toCode = "TNA", toName = "THANE",
            date = "14/12/2026",
            travelClass = "SL", quota = "TATKAL (TQ)",
            trainNumber = "22178",
            username = "irctc_u", password = "pw",
            mobile = "9876543210",
            paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[1],
            paymentMethod = method
        ),
        passengers = listOf(Passenger(name = "Asha Rao", age = 31)),
        payment = PaymentDetails(method = method, upiMode = upiMode)
    )

    @Test
    fun qrOverrideTrueForcesScanAndPayGate() {
        val baseProfile = profileFor("UPI_VPA")
        val payload = BookingPayloadBuilder.fromProfile(
            baseProfile, qrPayOverride = true
        )
        assertEquals("SCAN_AND_PAY", payload.paymentMethodKey)
        assertEquals("SCAN_AND_PAY", payload.pymtChoiceKey)
        assertEquals("BHIM/ UPI/ USSD", payload.paymentMethodLabel)
        assertEquals("BHIM/ UPI/ USSD", payload.paymentMethod)
        assertEquals("PhonePe UPI", payload.upiMethod)
        // Blank saved upiMethod is forced to PhonePe UPI under the override
        // (profileFor relies on the PaymentDetails "PhonePe UPI" default, so
        // the blank case is made explicit here); a saved non-blank method
        // is kept as-is.
        val blankUpiPayload = BookingPayloadBuilder.fromProfile(
            baseProfile.copy(payment = baseProfile.payment.copy(upiMethod = "")),
            qrPayOverride = true
        )
        assertEquals("PhonePe UPI", blankUpiPayload.upiMethod)
        val savedUpiPayload = BookingPayloadBuilder.fromProfile(
            baseProfile.copy(payment = baseProfile.payment.copy(upiMethod = "Paytm UPI")),
            qrPayOverride = true
        )
        assertEquals("Paytm UPI", savedUpiPayload.upiMethod)
        assertTrue(payload.qrPayment)
        assertEquals("Pay using QR", payload.upiMode)
        // Passenger page: reference QR chain uses the BHIM/UPI radio
        // (code 1) — the ₹15 Credit radio routes to Multiple→PayU (no QR).
        assertEquals(1, payload.paymentModeCode)
    }

    @Test
    fun qrOverrideFalseForcesNonQr() {
        val payload = BookingPayloadBuilder.fromProfile(
            profileFor("SCAN_AND_PAY", upiMode = "Pay using QR"), qrPayOverride = false
        )
        assertEquals("IRCTC_IPAY", payload.paymentMethodKey)
        assertFalse(payload.qrPayment)
        assertEquals("Pay using UPI app", payload.upiMode)
    }

    @Test
    fun qrOverrideNullKeepsSavedForm() {
        val upi = BookingPayloadBuilder.fromProfile(profileFor("UPI_VPA"))
        assertEquals("UPI_VPA", upi.paymentMethodKey)
        assertFalse(upi.qrPayment)
        assertEquals(1, upi.paymentModeCode)

        val scan = BookingPayloadBuilder.fromProfile(profileFor("SCAN_AND_PAY"))
        assertEquals("SCAN_AND_PAY", scan.paymentMethodKey)
        assertTrue(scan.qrPayment)
        assertEquals(1, scan.paymentModeCode)

        // Saved UPI_VPA form in QR mode also forces the BHIM/UPI radio,
        // even if the saved passenger mode was the Credit list.
        val qrUpi = BookingPayloadBuilder.fromProfile(
            profileFor("UPI_VPA", upiMode = "Pay using QR").copy(
                journey = profileFor("UPI_VPA", upiMode = "Pay using QR").journey.copy(
                    paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[0]
                )
            )
        )
        assertTrue(qrUpi.qrPayment)
        assertEquals(1, qrUpi.paymentModeCode)
    }

    @Test
    fun liveToggleCallTargetsQrHook() {
        assertEquals(
            "window.__qbSetQrPay && window.__qbSetQrPay(true)",
            AutoFillScript.qrToggleCall(true)
        )
        assertEquals(
            "window.__qbSetQrPay && window.__qbSetQrPay(false)",
            AutoFillScript.qrToggleCall(false)
        )
        val script = AutoFillScript.build(
            BookingPayloadBuilder.fromProfile(profileFor("UPI_VPA"), qrPayOverride = true)
        )
        assertTrue("hook installed", script.contains("window.__qbSetQrPay = function(on)"))
        assertTrue("QR gate handler", script.contains("handleQrGateway"))
        assertTrue("scan-ready stage", script.contains("6/6 Scan QR to Pay"))
        assertTrue("dry-run banner", script.contains("Dry-Run: Ready to open IRCTC iPay QR Gate"))
        assertTrue("iPay gate selection", script.contains("QR gate: "))
    }

    @Test
    fun viewModelToggleFlipsStateAndInjectsHook() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), QrPayCipher(), dispatcher)
        val created = store.upsert(profileFor("UPI_VPA"))!!
        val vm = BookingViewModel(created.id, store, ReportSink { })
        advanceUntilIdle()
        assertTrue("default QR ON for every tab", vm.qrPayOn.value)
        assertEquals(true, vm.qrPayOverride.value)

        vm.setQrPayOverride(true)
        assertTrue(vm.qrPayOn.value)
        assertEquals(true, vm.qrPayOverride.value)
        assertEquals(
            "window.__qbSetQrPay && window.__qbSetQrPay(true)",
            vm.scriptToInject.value
        )

        vm.setQrPayOverride(false)
        assertFalse(vm.qrPayOn.value)
        assertEquals(false, vm.qrPayOverride.value)
    }

    @Test
    fun viewModelSeedFromFormQrProfile() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), QrPayCipher(), dispatcher)
        val created = store.upsert(profileFor("SCAN_AND_PAY"))!!
        val vm = BookingViewModel(created.id, store, ReportSink { })
        advanceUntilIdle()
        assertTrue("SCAN_AND_PAY form seeds QR pill ON", vm.qrPayOn.value)
        assertEquals(true, vm.qrPayOverride.value)
    }

    @Test
    fun paymentOutcomeFailedShapesNotConfirmedBanner() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), QrPayCipher(), dispatcher)
        val created = store.upsert(profileFor("UPI_VPA"))!!
        val vm = BookingViewModel(created.id, store, ReportSink { })
        advanceUntilIdle()
        vm.onScriptEvent(
            "payment_outcome",
            """{"kind":"FAILED","pnr":"","message":"PAYMENT FAILED / PENDING: TXN FAILED at gateway"}"""
        )
        advanceUntilIdle()
        assertEquals(PaymentOutcomeKind.FAILED, vm.state.value.paymentOutcomeKind)
        assertTrue(
            "FAILED banner pill is NOT CONFIRMED: ${vm.state.value.paymentBannerMessage}",
            vm.state.value.paymentBannerMessage.startsWith("NOT CONFIRMED • Payment Failed")
        )
        assertTrue(
            "failure reason preserved: ${vm.state.value.paymentBannerMessage}",
            vm.state.value.paymentBannerMessage.contains("TXN FAILED")
        )
    }

    @Test
    fun qrDetectorHighlightsDetectedQrCosmetically() {
        val snippet = QrDetectorScript.SNIPPET
        assertTrue("detector outlines the QR element", snippet.contains("3px solid #00E5FF"))
        assertTrue("detector rounds the QR highlight", snippet.contains("borderRadius = '12px'"))
        assertTrue("detector scrolls the QR into view", snippet.contains("scrollIntoView"))
        assertTrue("detector zoom-locks at 6/6", snippet.contains("__qbQrZoomLocked"))
        assertTrue("detector targets <=72% of both visible dimensions", snippet.contains("(vw * 0.72) / qrW"))
        assertTrue("detector finds the Scan-via-any-UPI card", snippet.contains("Scan via any UPI app"))
        assertTrue("detector applies crisp pixelated rendering", snippet.contains("pixelated"))
        assertTrue("detector adds 14px white quiet zone", snippet.contains("'14px'"))
        assertTrue("detector measures the visual viewport", snippet.contains("visualViewport"))
        assertFalse("detector must not CSS-transform scale (clips/blur)", snippet.contains("style.transform = 'scale('"))
        assertTrue("detector one-shot signature lock", snippet.contains("qrCenteredSignature"))
        assertTrue("detector exposes manual zoom unlock", snippet.contains("window.__qbQrZoomUnlock"))
    }

    @Test
    fun qrZoomLockWiredInWebViewManager() {
        val manager = java.io.File(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewManager.kt"
        ).readText()
        assertTrue("lock var declared", manager.contains("var autoFitLockedForQr"))
        assertTrue("lock set on qr_code", manager.contains("autoFitLockedForQr = true"))
        assertTrue("manual Fit releases lock", manager.contains("manual Fit tap releases the QR zoom lock"))
        assertTrue("manual zoom releases lock", manager.contains("manual zoom releases the QR zoom lock"))
        assertTrue("relayout held while locked", manager.contains("autofit pane relayout held (QR zoom lock)"))
        assertTrue("non-gateway navigation releases lock", manager.contains("isQrGatewayPage"))
        assertTrue("native zoom applied from detector factor", manager.contains("zoomFactor"))
        assertTrue("native zoom deduped by signature", manager.contains("lastQrZoomSig"))
        assertTrue(
            "manual zoom/Fit calls detector __qbQrZoomUnlock",
            manager.split("window.__qbQrZoomUnlock && window.__qbQrZoomUnlock()").size > 3
        )
    }

    @Test
    fun gridPillsFitWithoutClipping() {
        val grid = java.io.File(
            "src/main/java/com/quickbooking/app/ui/slots/MultiSlotGridActivity.kt"
        ).readText()
        assertTrue("top bar scrolls with end padding", grid.contains(".padding(end = 8.dp)"))
        assertTrue("compact header threshold fits 365dp displays", grid.contains("maxWidth < 400.dp"))
        assertTrue("tile Row B tightened", grid.contains("fits the quadrant width without clipping"))
        val rowB = grid.substring(grid.indexOf("Header Row B"), grid.indexOf("Live WebView surface"))
        assertTrue("Row B QR/Expand pills use 9sp", rowB.contains("fontSize = 9.sp"))
        assertFalse("Row B pills no legacy 10sp clipping size", rowB.contains("fontSize = 10.sp"))
    }

    @Test
    fun allUiSurfacesCarryQrPayControls() {
        val editor = java.io.File(
            "src/main/java/com/quickbooking/app/ui/profile/FormEditorScreen.kt"
        ).readText()
        assertTrue(
            "Form Editor 1-tap pill",
            editor.contains("1-Tap QR Code Pay (Scan & Pay)")
        )
        assertTrue(
            "Form Editor pill selects BHIM/UPI/USSD + Pay using QR",
            editor.contains("setPaymentMethod(\"UPI_VPA\")") &&
                editor.contains("setUpiMode(\"Pay using QR\")")
        )

        val hud = java.io.File(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        ).readText()
        assertTrue("HUD QR toggle pill", hud.contains("QR Pay toggle"))
        assertTrue("HUD QR: ON state", hud.contains("\"QR: ON\""))

        val grid = java.io.File(
            "src/main/java/com/quickbooking/app/ui/slots/MultiSlotGridActivity.kt"
        ).readText()
        assertTrue("grid tile QR pill", grid.contains("QR Pay toggle for slot"))
        assertTrue("grid footer Scan QR to Pay", grid.contains("\"Scan QR to Pay\""))
        assertTrue(
            "grid writes live qrpay command",
            grid.contains("qrpay_1") && grid.contains("qrpay_0")
        )

        val launch = java.io.File(
            "src/main/java/com/quickbooking/app/ui/slots/SlotSettingsScreen.kt"
        ).readText()
        assertTrue(
            "Launch Multi-Slot QR pill",
            launch.contains("Use QR Pay for All Selected Tabs")
        )

        val slotHost = java.io.File(
            "src/main/java/com/quickbooking/app/ui/slots/SlotActivities.kt"
        ).readText()
        assertTrue("slot process seed", slotHost.contains("readSlotFile"))
        assertTrue("slot seed defaults QR ON when unset", slotHost.contains("?: true"))
        assertTrue("slot process live toggle", slotHost.contains("qrOverrideState"))
    }
}
