package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.ProxyPoolParser
import com.quickbooking.app.data.model.SeatDropPolicy
import com.quickbooking.app.data.remote.TrainSearchApi
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.data.model.SlotConfig
import com.quickbooking.app.ui.slots.IrctcProxyValidator
import com.quickbooking.app.ui.webview.UserAgentPolicy
import com.quickbooking.app.ui.slots.SlotProxyRules
import com.quickbooking.app.ui.webview.BookingViewModel
import com.quickbooking.app.ui.webview.ProxyBlockInfo
import com.quickbooking.app.ui.webview.ProxyBlockDetector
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
import org.junit.Test
import java.time.LocalDate

/** File-private copy of the AutoFillScriptVerificationTest cipher pattern. */
private class SweepPlainTextCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * Bug-sweep hardening tests written against the parallel contracts:
 * ProxyBlockDetector (ui.webview), IrctcProxyValidator.isBlockedBody (ui.slots),
 * IPv6 bracket handling in ProxyConfig.parseHostPort / ProxyPoolParser /
 * SlotProxyRules.proxyUri, credential lines with `@`/`:` in the password, and
 * BookingViewModel.proxyBlocked via onScriptEvent("proxy_blocked", ...).
 * Pure JVM only: no network, no Android framework beyond the existing
 * BookingViewModel construction pattern in AutoFillScriptVerificationTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SweepHardeningTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ------------------------------------------------------------------
    // ProxyBlockDetector.isBlockBodyText
    // ------------------------------------------------------------------

    @Test
    fun proxyBlockDetectorBodyTextDetectsKnownMarkersCaseInsensitively() {
        assertTrue(ProxyBlockDetector.isBlockBodyText("Access Denied"))
        assertTrue(ProxyBlockDetector.isBlockBodyText("access denied"))
        assertTrue(ProxyBlockDetector.isBlockBodyText("aCcEsS dEnIeD"))
        assertTrue(
            ProxyBlockDetector.isBlockBodyText(
                "<html><body><h1>Access Denied</h1><p>You don't have permission to access</p></body></html>"
            )
        )
        assertTrue(ProxyBlockDetector.isBlockBodyText("errors.edgesuite.net"))
        assertTrue(ProxyBlockDetector.isBlockBodyText("ERRORS.EDGESUITE.NET"))
        assertTrue(ProxyBlockDetector.isBlockBodyText("Errors.EdgeSuite.Net"))
        assertTrue(
            ProxyBlockDetector.isBlockBodyText(
                "Reference #18.9a3f2c1.1700000000 errors.edgesuite.net"
            )
        )
    }

    @Test
    fun proxyBlockDetectorBodyTextRejectsNormalIrctcAndEmpty() {
        assertFalse(
            ProxyBlockDetector.isBlockBodyText(
                "<html><body><app-root>IRCTC - Book Now, train search, " +
                    "passenger details, Tatkal booking</app-root></body></html>"
            )
        )
        assertFalse(ProxyBlockDetector.isBlockBodyText(null))
        assertFalse(ProxyBlockDetector.isBlockBodyText(""))
        assertFalse(ProxyBlockDetector.isBlockBodyText("   "))
    }

    // ------------------------------------------------------------------
    // ProxyBlockDetector.isProxyBlockSignal
    // ------------------------------------------------------------------

    @Test
    fun proxyBlockDetectorSignalMatrix() {
        // Edgesuite URL with an HTTP error is a block signal.
        assertTrue(
            ProxyBlockDetector.isProxyBlockSignal(
                url = "https://errors.edgesuite.net/403",
                httpStatus = 403,
                errorDescription = null,
                errorCode = null
            )
        )
        // IRCTC main-frame URL with HTTP >= 400 is a block signal.
        assertTrue(
            ProxyBlockDetector.isProxyBlockSignal(
                url = "https://www.irctc.co.in/nget/train-search",
                httpStatus = 403,
                errorDescription = null,
                errorCode = null
            )
        )
        // IRCTC URL with a 200 is not.
        assertFalse(
            ProxyBlockDetector.isProxyBlockSignal(
                url = "https://www.irctc.co.in/nget/train-search",
                httpStatus = 200,
                errorDescription = null,
                errorCode = null
            )
        )
        // Unrelated host with a 5xx and no marker is not.
        assertFalse(
            ProxyBlockDetector.isProxyBlockSignal(
                url = "https://example.com/some-page",
                httpStatus = 500,
                errorDescription = null,
                errorCode = null
            )
        )
        // Marker in the error description is a signal on its own...
        assertTrue(
            ProxyBlockDetector.isProxyBlockSignal(
                url = "https://example.com/some-page",
                httpStatus = 200,
                errorDescription = "Access Denied",
                errorCode = null
            )
        )
        // ...including an edgesuite marker in the description...
        assertTrue(
            ProxyBlockDetector.isProxyBlockSignal(
                url = null,
                httpStatus = null,
                errorDescription = "Blocked by errors.edgesuite.net",
                errorCode = null
            )
        )
        // ...which also overrides the unrelated-host 5xx case.
        assertTrue(
            ProxyBlockDetector.isProxyBlockSignal(
                url = "https://example.com/some-page",
                httpStatus = 500,
                errorDescription = "ACCESS DENIED",
                errorCode = null
            )
        )
        // All-null inputs are never a signal.
        assertFalse(
            ProxyBlockDetector.isProxyBlockSignal(
                url = null,
                httpStatus = null,
                errorDescription = null,
                errorCode = null
            )
        )
    }

    // ------------------------------------------------------------------
    // IrctcProxyValidator.isBlockedBody (pure; mirrors the detector)
    // ------------------------------------------------------------------

    @Test
    fun irctcProxyValidatorBlockedBodyMirrorsDetector() {
        val blockedBodies = listOf(
            "Access Denied",
            "access denied",
            "aCcEsS dEnIeD",
            "errors.edgesuite.net",
            "ERRORS.EDGESUITE.NET",
            "<html><body>Access Denied - errors.edgesuite.net</body></html>"
        )
        val cleanBodies = listOf<String?>(
            "<html><body><app-root>IRCTC train search Book Now</app-root></body></html>",
            "",
            "   ",
            null
        )
        for (body in blockedBodies) {
            assertTrue("expected blocked: $body", IrctcProxyValidator.isBlockedBody(body))
            assertEquals(
                "validator must mirror detector for: $body",
                ProxyBlockDetector.isBlockBodyText(body),
                IrctcProxyValidator.isBlockedBody(body)
            )
        }
        for (body in cleanBodies) {
            assertFalse("expected clean: $body", IrctcProxyValidator.isBlockedBody(body))
            assertEquals(
                "validator must mirror detector for: $body",
                ProxyBlockDetector.isBlockBodyText(body),
                IrctcProxyValidator.isBlockedBody(body)
            )
        }
    }

    // ------------------------------------------------------------------
    // IPv6 host:port parsing and proxy URI bracketing
    // ------------------------------------------------------------------

    @Test
    fun proxyConfigParseHostPortBracketedIpv6() {
        val parsed = ProxyConfig.parseHostPort("[2001:db8::1]:8080")
        assertNotNull(parsed)
        assertEquals("2001:db8::1", parsed!!.first)
        assertEquals(8080, parsed.second)
    }

    @Test
    fun proxyPoolParserBracketedIpv6Line() {
        val cfg = ProxyPoolParser.parseLine("[2001:db8::1]:8080")
        assertNotNull(cfg)
        assertEquals("2001:db8::1", cfg!!.host)
        assertEquals(8080, cfg.port)
        assertEquals("HTTP", cfg.normalizedScheme())
    }

    @Test
    fun slotProxyRulesWrapsIpv6HostInBrackets() {
        assertEquals(
            "http://[2001:db8::1]:8080",
            SlotProxyRules.proxyUri(
                ProxyConfig(scheme = "HTTP", host = "2001:db8::1", port = 8080)
            )
        )
        assertEquals(
            "https://[2001:db8::1]:8443",
            SlotProxyRules.proxyUri(
                ProxyConfig(scheme = "HTTPS", host = "2001:db8::1", port = 8443)
            )
        )
        // SOCKS5 still routes through the local bridge URI unchanged
        // (the upstream IPv6 host is never spliced into the rule URI).
        assertEquals(
            "http://127.0.0.1:54321",
            SlotProxyRules.proxyUri(
                ProxyConfig(scheme = "SOCKS5", host = "2001:db8::1", port = 1080),
                socksBridgePort = 54321
            )
        )
        // Regression: plain IPv4 hosts are never bracketed.
        assertEquals(
            "http://203.0.113.9:8080",
            SlotProxyRules.proxyUri(
                ProxyConfig(scheme = "HTTP", host = "203.0.113.9", port = 8080)
            )
        )
    }

    // ------------------------------------------------------------------
    // Credentials containing '@' and ':' (last-'@' / first-':' split)
    // ------------------------------------------------------------------

    @Test
    fun proxyPoolParserCredentialPasswordWithAtAndColon() {
        val cfg = ProxyPoolParser.parseLine("http://user:p@ss:w0rd@203.0.113.5:8080")
        assertNotNull(cfg)
        assertEquals("user", cfg!!.username)
        assertEquals("p@ss:w0rd", cfg.password)
        assertEquals("203.0.113.5", cfg.host)
        assertEquals(8080, cfg.port)
        assertEquals("HTTP", cfg.normalizedScheme())
    }

    // ------------------------------------------------------------------
    // BookingViewModel.proxyBlocked via onScriptEvent("proxy_blocked", ...)
    // Construction copies AutoFillScriptVerificationTest's proven pure-JVM
    // pattern (ProfileStore + InMemoryBlobStore + plain TextCipher +
    // StandardTestDispatcher as Main), so no Android framework is needed.
    // ------------------------------------------------------------------

    @Test
    fun chromeErrorPagePausesAutomationAndQueuesNoScript() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), SweepPlainTextCipher(), dispatcher)
        val created = store.upsert(
            BookingProfile(
                name = "ChromeErrorGuard",
                journey = Journey(fromCode = "LNL", toCode = "TNA"),
                passengers = listOf(Passenger(name = "Asha", age = 30))
            )
        )!!
        val vm = BookingViewModel(created.id, store)
        advanceUntilIdle()

        // Error pages must never receive login/search automation scripts.
        vm.onPageFinished("chrome-error://chromewebdata/")
        assertTrue(vm.state.value.isAutomationPaused)
        assertTrue(
            vm.state.value.stageMessage.contains("failed to load", ignoreCase = true)
        )
        assertEquals(null, vm.scriptToInject.value)

        // Portal root finished -> portalReady fires (screen then deep-links).
        assertFalse(vm.portalReady.value)
        vm.onPageFinished("https://www.irctc.co.in/nget/")
        assertTrue(vm.portalReady.value)

        // Generic load failure (manager http_error code 0) sets overlay state 0.
        vm.onScriptEvent("http_error", "0")
        assertEquals(0, vm.httpErrorState.value)

        // Finishing an error load must pause automation and queue no script
        // (the error document never receives login/search injection).
        vm.consumeScript()
        vm.onPageFinished("https://www.irctc.co.in/nget/train-search")
        assertTrue(vm.state.value.isAutomationPaused)
        assertEquals(null, vm.scriptToInject.value)

        // A real HTTP status is not downgraded by a later generic failure.
        vm.onScriptEvent("http_error", "403")
        vm.onScriptEvent("http_error", "0")
        assertEquals(403, vm.httpErrorState.value)
    }

    @Test
    fun bookingViewModelProxyBlockedScriptEventSetsFlag() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), SweepPlainTextCipher(), dispatcher)
        val created = store.upsert(
            BookingProfile(
                name = "SweepProxyBlocked",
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

        assertFalse("proxyBlocked must start false", vm.proxyBlocked.value)

        // Unrelated events must not trip the flag.
        vm.onScriptEvent("log", "hello")
        assertFalse(vm.proxyBlocked.value)

        vm.onScriptEvent("proxy_blocked", "https://www.irctc.co.in|403")
        assertTrue(
            "proxy_blocked script event must set proxyBlocked",
            vm.proxyBlocked.value
        )
        assertEquals(
            ProxyBlockInfo(active = true, httpCode = 403, viaProxy = false),
            vm.proxyBlock.value
        )
        // Proxied variant carries the via flag.
        vm.onScriptEvent("proxy_blocked", "https://www.irctc.co.in|503|proxy")
        assertEquals(
            ProxyBlockInfo(active = true, httpCode = 503, viaProxy = true),
            vm.proxyBlock.value
        )
        // Next navigation clears the block state.
        vm.onPageStarted("https://www.irctc.co.in/nget/train-search")
        assertEquals(ProxyBlockInfo(), vm.proxyBlock.value)
        assertFalse(vm.proxyBlocked.value)
    }

    @Test
    fun seatDropZeroSeatAvlIsNotConfirmedAndIsPinnable() {
        // Audit fix: "AVL 0" / AVAILABLE-0000 must not count as a confirmed seat
        // (previously triggered false seat-available notifications).
        assertFalse(SeatDropPolicy.isConfirmedSeat("AVL 0"))
        assertFalse(SeatDropPolicy.isConfirmedSeat("AVAILABLE-0000"))
        assertFalse(SeatDropPolicy.isConfirmedSeat("CURR_AVBL-0000"))
        assertFalse(SeatDropPolicy.shouldNotify("WL 12", "AVL 0"))
        assertTrue(SeatDropPolicy.isPinnable("AVL 0"))
        // Non-zero availability still confirmed.
        assertTrue(SeatDropPolicy.isConfirmedSeat("AVL 27"))
        assertTrue(SeatDropPolicy.isConfirmedSeat("CURR_AVBL-0054"))
        assertTrue(SeatDropPolicy.isConfirmedSeat("available 9"))
        assertTrue(SeatDropPolicy.shouldNotify("WL 12", "AVL 27"))
    }

    @Test
    fun liveAvailabilityUnknownStatusReturnsNullNotFakeCheck() {
        // Audit fix: an unparseable live status must return null so callers keep
        // their cached value instead of downgrading AVL n to a fake "Check".
        val body = """{"data":{"errorCode":"0","avlDayList":[""" +
            """{"availablityDate":"22-12-2026","availablityStatus":"TP","availabilityDisplayName":""}]}}"""
        val parsed = TrainSearchApi().parseLiveAvailability(body, "22-12-2026", "SL")
        assertEquals(null, parsed)
    }

    @Test
    fun defaultUserAgentStripsWvTokenAndPreservesRealChromiumVersion() {
        val realisticDefault =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.39 Mobile Safari/537.36"
        val cleaned = UserAgentPolicy.sanitizeDefaultUserAgent(realisticDefault)
        assertEquals(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.39 Mobile Safari/537.36",
            cleaned
        )
        assertFalse(cleaned!!.contains("; wv)"))
        assertTrue(cleaned.contains("Chrome/131.0.6778.39"))
        // Already-clean UA passes through; blank/null stay null.
        assertEquals(realisticDefault.replace("; wv)", ")"), UserAgentPolicy.sanitizeDefaultUserAgent(realisticDefault))
        assertEquals(null, UserAgentPolicy.sanitizeDefaultUserAgent(null))
        assertEquals(null, UserAgentPolicy.sanitizeDefaultUserAgent("   "))
    }

    @Test
    fun experimentalFingerprintShimDefaultsOff() {
        // JS prototype overrides must be opt-in: a fresh slot config keeps the
        // authentic native Chromium fingerprint (Akamai-safe default).
        assertFalse(SlotConfig(slot = 1).experimentalFingerprint)
        assertFalse(SlotConfig().experimentalFingerprint)
    }

    @Test
    fun httpErrorStateSetsAndClearsCleanly() = runTest(dispatcher) {
        try {
            val cipher = SweepPlainTextCipher()
            val store = ProfileStore(InMemoryBlobStore(), cipher, dispatcher)
            val created = store.upsert(
                BookingProfile(
                    name = "Akamai HTTP Error",
                    journey = Journey(fromCode = "LNL", toCode = "TNA"),
                    passengers = listOf(Passenger(name = "Asha", age = 30))
                )
            )!!
            val vm = BookingViewModel(created.id, store)
            advanceUntilIdle()

            assertEquals(null, vm.httpErrorState.value)

            vm.onScriptEvent("http_error", "403")
            assertEquals(403, vm.httpErrorState.value)

            // Non-error codes are ignored.
            vm.onScriptEvent("http_error", "200")
            assertEquals(403, vm.httpErrorState.value)

            // Clear Cookies & Retry path: explicit clear resets the overlay.
            vm.clearHttpError()
            assertEquals(null, vm.httpErrorState.value)

            // A fresh error sets it again; a new navigation does NOT clear it
            // (Chromium commits error pages as a second navigation — clearing
            // on start used to erase the overlay in a loop). Retry clears it.
            vm.onScriptEvent("http_error", "503")
            assertEquals(503, vm.httpErrorState.value)
            vm.onPageStarted("https://www.irctc.co.in/nget/train-search")
            assertEquals(503, vm.httpErrorState.value)
            vm.retryRequested()
            assertEquals(null, vm.httpErrorState.value)
        } finally {
            // Class-level @After resets Main; nothing extra needed here.
        }
    }
}
