package com.quickbooking.app

import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QR payment chain guards (Pay & Book UPI list):
 *
 *  1. the provider selector matches PHONEPE only — PAYTM and PAYU rows are
 *     excluded outright, and a wrapper listing several providers can never
 *     win (it names PAYTM/PAYU too);
 *  2. Pay & Book fires only after the PhonePe row shows a selected/checked
 *     state (verified, with one bounded re-click);
 *  3. `6/6 Scan QR to Pay` and any scan wording are gated on a real QR DOM
 *     — `halt('Scan the Bharat QR …')` no longer exists anywhere;
 *  4. the post-payment PNR/CNF/coach parsing anchors are present.
 *
 * Behavioural proofs for the same rules live in the Node harness checks
 * (`PaymentParityCoverageTest.testQrProviderPhonePeOnly`,
 * `testQrSixOfSixGate`, `GatewayAutomationTest.testPaytmQrHalts`,
 * `testBookingConfirmationParser`).
 */
class QrPhonePeOnlyGuardTest {

    private val script: String by lazy {
        val profile = BookingProfile(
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
                paymentMethod = "SCAN_AND_PAY"
            ),
            passengers = listOf(Passenger(name = "Asha Rao", age = 31)),
            payment = PaymentDetails(method = "SCAN_AND_PAY", upiMode = "Pay using QR")
        )
        AutoFillScript.build(BookingPayloadBuilder.fromProfile(profile, qrPayOverride = true))
    }

    @Test
    fun providerSelectorMatchesPhonePeOnly() {
        assertTrue("PHONEPE needle", script.contains("if (t.indexOf('PHONEPE') === -1) continue;"))
        assertTrue(
            "PAYTM exclusion",
            script.contains("if (t.indexOf('PAYTM') !== -1 || t.indexOf('PAYU') !== -1) continue;")
        )
        // The old needle list (upiMethod first word + PHONEPE + PAYTM +
        // PAYU, shortest text wins) must be gone — it could return a Paytm
        // row or a wrapper listing every provider.
        assertFalse(
            "legacy needle list removed",
            script.contains("needles.push('PHONEPE', 'PAYTM', 'PAYU')")
        )
        assertFalse(
            "upiMethod first word no longer drives provider choice",
            script.contains("if (meth) needles.push(meth.split(' ')[0]);")
        )
    }

    @Test
    fun payAndBookRequiresVerifiedPhonePeSelection() {
        assertTrue("selected/checked prover", script.contains("function qrProviderSelected(el)"))
        assertTrue("list state probe", script.contains("function qrProviderListHasState()"))
        assertTrue(
            "one bounded re-click before Pay & Book",
            script.contains("(S.qrProviderSelectRetries || 0) < 1")
        )
        assertTrue(
            "unverified selection blocks Pay & Book",
            script.contains("if (qrProviderListHasState() && !qrProviderSelected(providerRow)) {")
        )
        assertTrue(
            "truthful unverified halt",
            script.contains("halt('PhonePe selection unverified — select PhonePe manually')")
        )
        assertTrue("orange Pay & Book click", script.contains("QR Pay & Book clicked"))
    }

    @Test
    fun qrWordingOnlyWithRealQrDom() {
        assertTrue("QR truth gate", script.contains("function qrGatewayGate()"))
        assertTrue("QR reveal helper", script.contains("function findQrRevealOption()"))
        assertTrue(
            "truthful no-QR halt",
            script.contains("halt('No QR rendered — complete payment manually')")
        )
        // The Bharat QR halt text must not exist anywhere in the script —
        // it fired on paytm hosts before any QR rendered.
        assertFalse(
            "no Bharat QR halt",
            script.contains("Scan the Bharat QR — complete payment manually")
        )
        assertFalse(
            "no Bharat QR attention",
            script.contains("'Scan the Bharat QR with any UPI app'")
        )
        // One-shot back-recovery with a cross-navigation latch (never loops).
        assertTrue("one-shot history.back", script.contains("history.back()"))
        assertTrue("navigation latch", script.contains("qbQrBack:"))
        assertTrue("bounded grace ticks", script.contains("if (S.qrNoQrTicks < 3) return true;"))
        // 6/6 stage text is only ever set next to a resolved QR element.
        assertTrue("scan stage", script.contains("6/6 Scan QR to Pay"))
        assertTrue(
            "stage set only when qrEl resolved (gateway)",
            script.contains("scrollElCenter(qrEl);\n      setStage('PAYMENT_SELECTION', '6/6 Scan QR to Pay');")
        )
    }

    @Test
    fun pnrCnfParsingAnchorsPresent() {
        assertTrue("10-digit PNR regex", script.contains("PNR[^0-9]{0,24}?([0-9]{10})"))
        assertTrue("BOOKED pill", script.contains("BOOKED • PNR "))
        assertTrue("CNF status", script.contains("statusText = 'CNF'"))
        assertTrue("RAC status", script.contains("statusText = 'RAC'"))
        assertTrue("WL status", script.contains("statusText = 'WL '"))
        assertTrue(
            "coach parse",
            script.contains("""/COACH\s*[:\-]?\s*([A-Z]{1,2}\d{1,3})/""")
        )
        assertTrue(
            "berth parse",
            script.contains("""/(?:BERTH|SEAT\s*NO\.?)\s*[:\-]?\s*(\d{1,3})/""")
        )
    }

    @Test
    fun qrChainKeepsBhimAndPhonePeHolds() {
        // Zero-regression anchors for the rest of the QR chain.
        assertTrue("BHIM row finder", script.contains("function findBhimRow()"))
        assertTrue("QR attempt machine", script.contains("handleQrBhimChain"))
        assertTrue("PhonePe QR host (reference selector)", script.contains("function findPhonePeQrHost()"))
        assertTrue(
            "PhonePe flex1 promotion",
            script.contains("var flex = document.querySelectorAll('.flex1');")
        )
        assertTrue("external app launch stays off", script.contains("qrGate"))
    }
}
