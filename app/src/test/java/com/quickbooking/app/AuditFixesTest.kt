package com.quickbooking.app

import com.quickbooking.app.data.local.TrainCatalogRepository
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.TrainInfo
import com.quickbooking.app.data.model.TrainSelection
import com.quickbooking.app.data.model.parseRunningDays
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.remote.AvailabilityCategory
import com.quickbooking.app.data.remote.AvailabilityParser
import com.quickbooking.app.data.remote.TrainSearchApi
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.home.BookGateDecision
import com.quickbooking.app.ui.home.evaluateBookGate
import com.quickbooking.app.ui.webview.AutoFillEngine
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import com.quickbooking.app.ui.webview.PaymentOutcomeDetector
import com.quickbooking.app.ui.webview.PaymentOutcomeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Regression tests for the 2026-12-09 end-to-end audit fixes:
 * parser zero/padded handling, quotaCode precedence, nearby-segment
 * selection, train-list dedup/runningDays, Home Book-Now gate,
 * REGRET outcome false-positive, server-clock offset wiring,
 * Paytm gateway hosts, and the O(1) train-catalog index.
 */
class AuditFixesTest {

    @Test
    fun parserZeroAvailableIsNotAvailableNeverAvailable() {
        val a = AvailabilityParser.parse("AVAILABLE-0000")
        assertEquals(AvailabilityCategory.NOT_AVAILABLE, a.category)
        assertEquals(0, a.availableCount)

        val b = AvailabilityParser.parse("AVL 0000", "AVL 0000")
        assertEquals(AvailabilityCategory.NOT_AVAILABLE, b.category)
        assertEquals("AVL 0", b.display)
    }

    @Test
    fun parserPaddedWaitlistAndRacDisplaysAreNormalized() {
        val wl = AvailabilityParser.parse("WL 0005", "WL 0005")
        assertEquals(AvailabilityCategory.WAITLIST, wl.category)
        assertEquals("WL 5", wl.display)

        val rac = AvailabilityParser.parse("RAC 0003", "RAC 0003")
        assertEquals(AvailabilityCategory.RAC, rac.category)
        assertEquals("RAC 3", rac.display)

        val dash = AvailabilityParser.parse("AVAILABLE-0027", "AVAILABLE-0027")
        assertEquals(AvailabilityCategory.AVAILABLE, dash.category)
        assertEquals(27, dash.availableCount)
        assertEquals("AVAILABLE 27", dash.display)
    }

    @Test
    fun quotaCodePrecedenceAndParenthesisedCodes() {
        assertEquals("TQ", quotaCode("GENERAL TATKAL"))
        assertEquals("TQ", quotaCode("(TQ)"))
        assertEquals("TQ", quotaCode("TATKAL (TQ)"))
        assertEquals("PT", quotaCode("PREMIUM TATKAL (PT)"))
        assertEquals("PT", quotaCode("PREMIUM TATKAL"))
        assertEquals("LD", quotaCode("LADIES (LD)"))
        assertEquals("SS", quotaCode("LOWER BERTH/SR.CITIZEN (SS)"))
        assertEquals("HP", quotaCode("PERSON WITH DISABILITY (HP)"))
        assertEquals("DP", quotaCode("DUTY PASS (DP)"))
        assertEquals("GN", quotaCode("GENERAL (GN)"))
        assertEquals("GN", quotaCode(""))
    }

    @Test
    fun trainSelectionAdoptsNearbyTrainOwnSegment() {
        val journey = Journey(fromCode = "LNL", fromName = "LONAVALA", toCode = "TNA", toName = "THANE")
        val nearby = SelectedTrain(
            number = "11302", name = "UDYAN EXP", travelClass = "3E",
            fromCode = "LNL", fromName = "LONAVALA", toCode = "CSMT", toName = "MUMBAI CSMT"
        )
        val applied = TrainSelection.apply(journey, nearby)
        assertEquals("CSMT", applied.toCode)
        assertEquals("MUMBAI CSMT", applied.toName)
        assertEquals("LNL", applied.fromCode)

        // Blank segment keeps the searched stations (plain selections unchanged).
        val legacy = SelectedTrain(number = "11302", travelClass = "3E")
        val kept = TrainSelection.apply(journey, legacy)
        assertEquals("TNA", kept.toCode)
        assertEquals("LNL", kept.fromCode)
    }

    @Test
    fun trainListIsDedupedAndBlankRunningDaysStayUnknown() {
        val body = """
            {"data":{"trainList":[
              {"trainNumber":"11302","trainName":"UDYAN EXP","fromStnCode":"LNL","toStnCode":"CSMT"},
              {"trainNumber":"11302","trainName":"UDYAN EXP","fromStnCode":"LNL","toStnCode":"CSMT"}
            ]}}
        """.trimIndent()
        val parsed = TrainSearchApi().parseConfirmtkt(body, "GN")
        assertEquals(1, parsed.size)
        assertEquals("", parsed.single().runningDays)
        assertTrue(parseRunningDays(parsed.single().runningDays).all {
            it.state.name == "UNKNOWN"
        })
    }

    @Test
    fun homeBookGateBlocksInvalidAndAllowsValidGeneralForm() {
        val invalid = BookingProfile(id = "bad", name = "Bad")
        val invalidDecision = evaluateBookGate(invalid)
        assertTrue(invalidDecision is BookGateDecision.Invalid)
        assertTrue((invalidDecision as BookGateDecision.Invalid).errors.isNotEmpty())

        val valid = BookingProfile(
            id = "ok",
            name = "Ok",
            journey = Journey(
                fromCode = "NDLS", fromName = "NEW DELHI",
                toCode = "CNB", toName = "KANPUR CENTRAL",
                date = Validation.formatDate(LocalDate.now().plusDays(2)),
                travelClass = "3A", quota = "GENERAL (GN)",
                trainNumber = "12302", username = "demo", password = "secret"
            ),
            passengers = listOf(Passenger(name = "Test User", age = 30, gender = "Male"))
        )
        assertEquals(BookGateDecision.Proceed, evaluateBookGate(valid))
    }

    @Test
    fun regretOnTrainListIsNotAPaymentFailure() {
        // Kotlin detector: bare REGRET (an availability status) must not fail.
        val outcome = PaymentOutcomeDetector.detect("11302 UDYAN EXP 3E REGRET - Book Now")
        assertFalse(outcome.kind == PaymentOutcomeKind.FAILED)

        // JS script: failed-phrase list no longer contains bare REGRET,
        // and payment-submitted latches survive a StepRetry.
        val payload = BookingPayloadBuilder.fromProfile(
            BookingProfile(
                id = "p1", name = "P1",
                journey = Journey(
                    fromCode = "LNL", toCode = "CSMT", date = "10-12-2026",
                    travelClass = "SL", trainNumber = "11302"
                ),
                passengers = listOf(Passenger(name = "Test User", age = 30, gender = "Male"))
            )
        )
        val js = AutoFillScript.build(payload)
        assertFalse("JS failed phrases must not contain bare REGRET", js.contains("'REGRET']"))
        assertTrue(js.contains("paymentMethodClicked intentionally preserved"))
        assertTrue(js.contains("gatewaySubmitted intentionally preserved"))
        assertTrue(js.contains("candidates.length === 1 ? candidates[0] : null"))
        assertTrue(js.contains("Book Now attempt cap reached"))
    }

    @Test
    fun serverOffsetReachesPayloadAndScript() {
        val profile = BookingProfile(
            id = "p2", name = "P2",
            journey = Journey(
                fromCode = "TNA", toCode = "LNL", date = "10-12-2026",
                travelClass = "SL", quota = "TATKAL (TQ)", trainNumber = "11041"
            ),
            passengers = listOf(Passenger(name = "Test User", age = 30, gender = "Male"))
        )
        assertEquals(4321L, BookingPayloadBuilder.fromProfile(profile, serverOffsetMs = 4321L).serverOffsetMs)
        assertTrue(AutoFillEngine().buildScript(profile, serverOffsetMs = 4321L).contains("4321"))
        assertEquals(0L, BookingPayloadBuilder.fromProfile(profile).serverOffsetMs)
    }

    @Test
    fun paytmGatewayHostsAreRecognised() {
        assertTrue(AutoFillEngine.isPaymentGatewayRoute("https://securegw.paytm.in/theia/processTransaction"))
        assertTrue(AutoFillEngine.isPaymentGatewayRoute("https://paytm.in/theia"))
        assertTrue(AutoFillEngine.isPaymentGatewayRoute("https://secure.paytmpayments.com/theia"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://www.irctc.co.in/nget/payment/bkgpaymentoptions"))
    }

    @Test
    fun trainCatalogFindUsesExactNumberIndex() {
        val repo = TrainCatalogRepository(
            initialTrains = listOf(
                TrainInfo(number = "12951", name = "MUMBAI RAJDHANI"),
                TrainInfo(number = "12952", name = "NEW DELHI RAJDHANI")
            )
        )
        assertEquals("MUMBAI RAJDHANI", repo.find("12951")?.name)
        assertEquals("MUMBAI RAJDHANI", repo.find("12951 - MUMBAI RAJDHANI")?.name)
        assertEquals(null, repo.find("99999"))
    }
}
