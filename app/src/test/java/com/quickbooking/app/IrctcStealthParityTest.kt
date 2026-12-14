package com.quickbooking.app

import com.quickbooking.app.ui.webview.IrctcBrowserStealthConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parity tests for [IrctcBrowserStealthConfig.clientHintsFor] (ui.webview):
 * the pure UA -> Sec-CH-UA client-hints derivation (major/full Chrome
 * version, mobile flag, platform) that keeps HTTP UA and client hints in
 * sync with the device's real Chromium version.
 *
 * Plain JVM tests only: the Android-bound `setUserAgentMetadata` /
 * `applyTo(WebView)` application of these hints cannot be exercised here
 * (no WebView/Context in unit tests), so only the pure parse is pinned.
 *
 * Written against the contract:
 *   UaClientHints(majorVersion, fullVersion, mobile, platform)
 *   clientHintsFor(ua): UaClientHints?   (null when no Chrome token)
 * Platform strings asserted are the Chromium Sec-CH-UA-platform values
 * ("Android" / "Windows" / "macOS" / "Linux"). If the landed impl maps a
 * platform differently, the assertEquals failures below name the expected
 * contract value vs the actual one.
 *
 * ENTRY_URL is intentionally not re-asserted here: it is already covered
 * exactly by IrctcBrowserStealthTest.entryUrlIsHttpsIrctcTrainSearch.
 * cleanUserAgent / stealthJs / viewportJs / ACCEPT_LANGUAGE are likewise
 * covered there and not duplicated, except for the clean->hints parity
 * composition test below.
 *
 * The hints type is deliberately never named (inferred from the return
 * value) so this test compiles whether UaClientHints is nested inside
 * IrctcBrowserStealthConfig or top-level in ui.webview.
 */
class IrctcStealthParityTest {

    // Contract UA: mobile Android Chrome.
    private val mobileAndroidUa =
        "Mozilla/5.0 (Linux; Android 10; SM-G981B) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.6778.39 Mobile Safari/537.36"

    private val desktopWindowsUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.6778.39 Safari/537.36"

    private val desktopMacUa =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.6778.39 Safari/537.36"

    private val desktopLinuxUa =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.6778.39 Safari/537.36"

    @Test
    fun mobileAndroidChromeUaYieldsAndroidMobileHints() {
        val hints = IrctcBrowserStealthConfig.clientHintsFor(mobileAndroidUa)
        assertNotNull("mobile Android Chrome UA must yield hints", hints)
        hints!!
        assertEquals("majorVersion", 131, hints.majorVersion)
        assertEquals("fullVersion", "131.0.6778.39", hints.fullVersion)
        assertTrue("mobile must be true for Mobile Safari token: $hints", hints.mobile)
        assertEquals("platform", "Android", hints.platform)
    }

    @Test
    fun desktopWindowsChromeUaYieldsWindowsDesktopHints() {
        val hints = IrctcBrowserStealthConfig.clientHintsFor(desktopWindowsUa)
        assertNotNull("desktop Windows Chrome UA must yield hints", hints)
        hints!!
        assertEquals("majorVersion", 131, hints.majorVersion)
        assertEquals("fullVersion", "131.0.6778.39", hints.fullVersion)
        assertFalse("mobile must be false for desktop Windows UA: $hints", hints.mobile)
        assertEquals("platform", "Windows", hints.platform)
    }

    @Test
    fun desktopMacChromeUaYieldsMacOsDesktopHints() {
        val hints = IrctcBrowserStealthConfig.clientHintsFor(desktopMacUa)
        assertNotNull("desktop Mac Chrome UA must yield hints", hints)
        hints!!
        assertEquals("majorVersion", 131, hints.majorVersion)
        assertEquals("fullVersion", "131.0.6778.39", hints.fullVersion)
        assertFalse("mobile must be false for desktop Mac UA: $hints", hints.mobile)
        // Chromium Sec-CH-UA-platform value for macOS-based browsers.
        assertEquals("platform", "macOS", hints.platform)
    }

    @Test
    fun desktopLinuxChromeUaYieldsLinuxDesktopHints() {
        val hints = IrctcBrowserStealthConfig.clientHintsFor(desktopLinuxUa)
        assertNotNull("desktop Linux Chrome UA must yield hints", hints)
        hints!!
        assertEquals("majorVersion", 131, hints.majorVersion)
        assertEquals("fullVersion", "131.0.6778.39", hints.fullVersion)
        assertFalse("mobile must be false for desktop Linux UA: $hints", hints.mobile)
        assertEquals("platform", "Linux", hints.platform)
    }

    @Test
    fun cleanedWebViewUaStillYieldsMatchingHints() {
        // Parity composition: the UA actually sent (cleanUserAgent output,
        // "; wv" stripped) must still parse to the same Chrome version /
        // mobile / platform hints as the raw UA.
        val webViewUa =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240905.003; wv) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 " +
                "Chrome/126.0.6478.122 Mobile Safari/537.36"
        val cleaned = IrctcBrowserStealthConfig.cleanUserAgent(webViewUa)
        assertNotNull(cleaned)
        val hints = IrctcBrowserStealthConfig.clientHintsFor(cleaned)
        assertNotNull("cleaned WebView UA must yield hints: $cleaned", hints)
        hints!!
        assertEquals("majorVersion", 126, hints.majorVersion)
        assertEquals("fullVersion", "126.0.6478.122", hints.fullVersion)
        assertTrue("mobile must be true: $hints", hints.mobile)
        assertEquals("platform", "Android", hints.platform)
    }

    @Test
    fun chromeVersionWithFewerComponentsIsPreservedVerbatim() {
        val ua =
            "Mozilla/5.0 (Linux; Android 10; SM-G981B) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.6778 Mobile Safari/537.36"
        val hints = IrctcBrowserStealthConfig.clientHintsFor(ua)
        assertNotNull(hints)
        hints!!
        assertEquals("majorVersion", 131, hints.majorVersion)
        assertEquals("fullVersion", "131.0.6778", hints.fullVersion)
        assertTrue("mobile must be true: $hints", hints.mobile)
        assertEquals("platform", "Android", hints.platform)
    }

    @Test
    fun majorVersionAlwaysMatchesFullVersionPrefix() {
        val uas = listOf(mobileAndroidUa, desktopWindowsUa, desktopMacUa, desktopLinuxUa)
        for (ua in uas) {
            val hints = IrctcBrowserStealthConfig.clientHintsFor(ua)
            assertNotNull("UA must yield hints: $ua", hints)
            hints!!
            assertTrue(
                "fullVersion must be a dotted-numeric Chrome version: ${hints.fullVersion}",
                Regex("""\d+(\.\d+)*""").matches(hints.fullVersion)
            )
            assertEquals(
                "majorVersion must equal the first fullVersion component: $hints",
                hints.fullVersion.substringBefore('.').toInt(),
                hints.majorVersion
            )
        }
    }

    @Test
    fun clientHintsForNullReturnsNull() {
        assertNull(IrctcBrowserStealthConfig.clientHintsFor(null))
    }

    @Test
    fun clientHintsForBlankReturnsNull() {
        assertNull(IrctcBrowserStealthConfig.clientHintsFor(""))
        assertNull(IrctcBrowserStealthConfig.clientHintsFor("   "))
    }

    @Test
    fun clientHintsForUaWithoutChromeTokenReturnsNull() {
        val firefoxUa =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:132.0) " +
                "Gecko/20100101 Firefox/132.0"
        assertNull(
            "Firefox UA has no Chrome token: $firefoxUa",
            IrctcBrowserStealthConfig.clientHintsFor(firefoxUa)
        )
        val safariUa =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Version/17.0 Safari/605.1.15"
        assertNull(
            "Safari UA has no Chrome token: $safariUa",
            IrctcBrowserStealthConfig.clientHintsFor(safariUa)
        )
    }

    @Test
    fun clientHintsForGarbageReturnsNull() {
        assertNull(IrctcBrowserStealthConfig.clientHintsFor("not a user agent at all"))
        assertNull(IrctcBrowserStealthConfig.clientHintsFor("12345 !!! ???"))
        assertNull(IrctcBrowserStealthConfig.clientHintsFor("Mozilla/5.0"))
    }

    @Test
    fun clientHintsForMalformedChromeTokenWithoutVersionReturnsNull() {
        // "Chrome/" with no digits carries no parseable version.
        assertNull(IrctcBrowserStealthConfig.clientHintsFor("Mozilla/5.0 Chrome/ Mobile Safari/537.36"))
        assertNull(IrctcBrowserStealthConfig.clientHintsFor("Chrome/abc"))
    }

    @Test
    fun androidTabletChromeUaWithoutMobileTokenIsNotMobile() {
        // Impl derives mobile purely from the "Mobile" token (tablet UAs
        // omit it), while platform still resolves to Android.
        val ua =
            "Mozilla/5.0 (Linux; Android 10; SM-T510) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.6778.39 Safari/537.36"
        val hints = IrctcBrowserStealthConfig.clientHintsFor(ua)
        assertNotNull(hints)
        hints!!
        assertEquals("majorVersion", 131, hints.majorVersion)
        assertEquals("fullVersion", "131.0.6778.39", hints.fullVersion)
        assertFalse("tablet UA without Mobile token must not be mobile: $hints", hints.mobile)
        assertEquals("platform", "Android", hints.platform)
    }

    @Test
    fun chromeOsUaYieldsChromeOsPlatform() {
        // Impl maps CrOS UAs to the Chromium Sec-CH-UA-platform "Chrome OS".
        val ua =
            "Mozilla/5.0 (X11; CrOS x86_64 14541.0.0) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.6778.39 Safari/537.36"
        val hints = IrctcBrowserStealthConfig.clientHintsFor(ua)
        assertNotNull(hints)
        hints!!
        assertEquals("majorVersion", 131, hints.majorVersion)
        assertEquals("fullVersion", "131.0.6778.39", hints.fullVersion)
        assertFalse("mobile must be false for Chrome OS UA: $hints", hints.mobile)
        assertEquals("platform", "Chrome OS", hints.platform)
    }
}
