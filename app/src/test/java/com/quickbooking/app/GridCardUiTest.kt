package com.quickbooking.app

import com.quickbooking.app.ui.slots.GridCardUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure grid-card derivations: blocked (403) detection + footer text and
 * truthful live-action labels. No Android runtime types are touched.
 */
class GridCardUiTest {

    @Test
    fun httpCodeParsedFromTelemetryAlerts() {
        assertEquals(403, GridCardUi.httpCodeFromAlert("HTTP 403 blocked"))
        assertEquals(503, GridCardUi.httpCodeFromAlert("HTTP 503 blocked"))
        assertEquals(null, GridCardUi.httpCodeFromAlert("Proxy blocked by IRCTC"))
        assertEquals(null, GridCardUi.httpCodeFromAlert(""))
        // Lowercase + extra whitespace tolerated.
        assertEquals(403, GridCardUi.httpCodeFromAlert("http  403 blocked"))
    }

    @Test
    fun blockedDetectionCovers403AccessDeniedAndProxySignals() {
        assertTrue(GridCardUi.isBlocked("HTTP 403 blocked"))
        assertTrue(GridCardUi.isBlocked("HTTP 429 blocked"))
        assertTrue(GridCardUi.isBlocked("Proxy blocked by IRCTC"))
        assertTrue(GridCardUi.isBlocked("Access Denied by edgesuite.net"))
        assertTrue(GridCardUi.isBlocked("ERR_HTTP_RESPONSE_CODE_FAILURE"))
        assertFalse(GridCardUi.isBlocked(""))
        assertFalse(GridCardUi.isBlocked("CAPTCHA needed"))
        assertFalse(GridCardUi.isBlocked("HTTP 200 OK"))
    }

    @Test
    fun blockedFooterTextShowsCodeAndRetryHint() {
        assertEquals(
            "Blocked (403) • Tap Retry",
            GridCardUi.blockedFooterText("HTTP 403 blocked")
        )
        assertEquals(
            "Blocked (503) • Tap Retry",
            GridCardUi.blockedFooterText("HTTP 503 blocked")
        )
        // No parseable code: unknown stays unknown (never fabricate 403).
        assertEquals(
            "Blocked • Tap Retry",
            GridCardUi.blockedFooterText("Proxy blocked by IRCTC")
        )
    }

    @Test
    fun liveActionLabelsAreTruthfulPerStep() {
        assertEquals(
            "1/6 Init",
            GridCardUi.liveActionLabel(1, "Loading IRCTC Portal", false, "RUNNING")
        )
        assertEquals(
            "2/6 Login",
            GridCardUi.liveActionLabel(2, "Logging in (raahulvis)", false, "RUNNING")
        )
        assertEquals(
            "3/6 Search",
            GridCardUi.liveActionLabel(3, "Searching LNL → TNA", false, "RUNNING")
        )
        assertEquals(
            "4/6 Select Train",
            GridCardUi.liveActionLabel(4, "Selecting train 11010", false, "RUNNING")
        )
        assertEquals(
            "5/6 Passengers",
            GridCardUi.liveActionLabel(5, "Filling passenger details", false, "RUNNING")
        )
        assertEquals(
            "6/6 Payment",
            GridCardUi.liveActionLabel(6, "Payment", false, "RUNNING")
        )
        assertEquals(
            "6/6 Payment",
            GridCardUi.liveActionLabel(6, "UPI QR Ready", false, "RUNNING")
        )
        assertEquals(
            "6/6 Scan QR to Pay",
            GridCardUi.liveActionLabel(6, "Payment", true, "RUNNING")
        )
        assertEquals(
            "6/6 BOOKED • PNR 8534927160 (CNF)",
            GridCardUi.liveActionLabel(6, "BOOKED • PNR 8534927160 (CNF)", false, "RUNNING")
        )
        // Unknown step (0 = idle/error): stepLabel wins, then fallback.
        assertEquals(
            "Loading IRCTC Portal",
            GridCardUi.liveActionLabel(0, "Loading IRCTC Portal", false, "IDLE")
        )
        assertEquals(
            "IDLE",
            GridCardUi.liveActionLabel(0, "", false, "IDLE")
        )
    }
}
