package com.quickbooking.app

import com.quickbooking.app.ui.webview.IrctcBrowserStealthConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [IrctcBrowserStealthConfig] (ui.webview): IRCTC entry URL,
 * Accept-Language, WebView-token stripping in the user agent, the document-
 * start stealth JS markers, and viewport meta strings for grid/non-grid.
 *
 * Plain JVM tests only: `applyTo(WebView)` is Android-bound and deliberately
 * not exercised here.
 *
 * Blank-UA behavior follows the impl KDoc ("null/blank -> null", via
 * UserAgentPolicy delegation), verified when the impl landed mid-run.
 */
class IrctcBrowserStealthTest {

    // Realistic Android WebView UA carrying the "; wv)" token.
    private val webViewUa =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240905.003; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 " +
            "Chrome/126.0.6478.122 Mobile Safari/537.36"

    private val plainUa =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240905.003) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 " +
            "Chrome/126.0.6478.122 Mobile Safari/537.36"

    @Test
    fun entryUrlIsHttpsIrctcTrainSearch() {
        val url = IrctcBrowserStealthConfig.ENTRY_URL
        assertEquals("https://www.irctc.co.in/nget/train-search", url)
        assertTrue("ENTRY_URL must be https: $url", url.startsWith("https://"))
        assertTrue(
            "ENTRY_URL must end with /nget/train-search: $url",
            url.endsWith("/nget/train-search")
        )
    }

    @Test
    fun acceptLanguageIsEnIn() {
        assertEquals("en-IN,en;q=0.9", IrctcBrowserStealthConfig.ACCEPT_LANGUAGE)
    }

    @Test
    fun cleanUserAgentRemovesWvTokenAndPreservesChromeVersion() {
        val cleaned = IrctcBrowserStealthConfig.cleanUserAgent(webViewUa)
        assertNotNull(cleaned)
        cleaned!!
        assertFalse("'; wv)' token must be removed: $cleaned", cleaned.contains("; wv)"))
        assertFalse("'; wv)' token must be removed: $cleaned", cleaned.contains(" wv)"))
        assertFalse(
            "no 'wv' token may remain: $cleaned",
            Regex("""(?<![A-Za-z0-9])wv(?![A-Za-z0-9])""").containsMatchIn(cleaned)
        )
        assertTrue(
            "Chrome version must be preserved: $cleaned",
            cleaned.contains("Chrome/126.0.6478.122")
        )
        assertTrue("Android version must be preserved: $cleaned", cleaned.contains("Android 14"))
        assertTrue(
            "UA tail must be preserved: $cleaned",
            cleaned.endsWith("Mobile Safari/537.36")
        )
    }

    @Test
    fun cleanUserAgentWithoutWvTokenIsUnchanged() {
        assertEquals(plainUa, IrctcBrowserStealthConfig.cleanUserAgent(plainUa))
    }

    @Test
    fun cleanUserAgentNullReturnsNull() {
        assertNull(IrctcBrowserStealthConfig.cleanUserAgent(null))
    }

    @Test
    fun cleanUserAgentBlankReturnsNull() {
        // Impl KDoc: "null/blank -> null" (UserAgentPolicy takeIf semantics).
        assertNull(IrctcBrowserStealthConfig.cleanUserAgent(""))
        assertNull(IrctcBrowserStealthConfig.cleanUserAgent("   "))
    }

    @Test
    fun cleanUserAgentRemovesWvSemicolonVariant() {
        // Impl KDoc also documents stripping the "; wv;" token variant.
        val ua = "Mozilla/5.0 (Linux; Android 14; wv; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"
        val cleaned = IrctcBrowserStealthConfig.cleanUserAgent(ua)
        assertNotNull(cleaned)
        cleaned!!
        assertFalse("'; wv;' token must be removed: $cleaned", cleaned.contains("; wv;"))
        assertFalse(
            "no 'wv' token may remain: $cleaned",
            Regex("""(?<![A-Za-z0-9])wv(?![A-Za-z0-9])""").containsMatchIn(cleaned)
        )
        assertTrue(
            "Chrome version must be preserved: $cleaned",
            cleaned.contains("Chrome/126.0.6478.122")
        )
    }

    @Test
    fun stealthJsContainsExpectedMarkers() {
        val js = IrctcBrowserStealthConfig.stealthJs()
        assertTrue("stealthJs() must not be blank", js.isNotBlank())
        for (marker in listOf("webdriver", "chrome", "plugins", "languages")) {
            assertTrue(
                "stealthJs() must contain '$marker' (case-insensitive): ${js.take(200)}",
                js.contains(marker, ignoreCase = true)
            )
        }
    }

    @Test
    fun viewportJsGridUsesFixed1280Width() {
        val viewport = IrctcBrowserStealthConfig.viewportJs(grid = true)
        assertTrue("grid viewport must contain width=1280: $viewport", viewport.contains("width=1280"))
        assertTrue(
            "grid viewport must contain user-scalable=yes: $viewport",
            viewport.contains("user-scalable=yes")
        )
        assertTrue(
            "grid viewport must contain initial-scale=0.48: $viewport",
            viewport.contains("initial-scale=0.48")
        )
    }

    @Test
    fun viewportJsNonGridUsesDesktop1280AutoFit() {
        val viewport = IrctcBrowserStealthConfig.viewportJs(grid = false)
        assertTrue(
            "non-grid viewport must contain width=1280: $viewport",
            viewport.contains("width=1280")
        )
        assertTrue(
            "non-grid viewport must enable screen auto-fit (__qbVpFit1280): $viewport",
            viewport.contains("__qbVpFit1280")
        )
        assertTrue(
            "non-grid viewport must contain user-scalable=yes: $viewport",
            viewport.contains("user-scalable=yes")
        )
        assertFalse(
            "non-grid viewport must not contain width=device-width: $viewport",
            viewport.contains("width=device-width")
        )
        assertFalse(
            "non-grid viewport must not contain width=980: $viewport",
            viewport.contains("width=980")
        )
    }

    @Test
    fun desktopUserAgentIsFixedDesktopChrome() {
        val ua = IrctcBrowserStealthConfig.DESKTOP_USER_AGENT
        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            ua
        )
        assertFalse("desktop UA must not contain Mobile: $ua", ua.contains("Mobile"))
        assertFalse("desktop UA must not contain ; wv): $ua", ua.contains("; wv)"))
        val hints = IrctcBrowserStealthConfig.clientHintsFor(ua)
        assertNotNull(hints)
        hints!!
        assertEquals(131, hints.majorVersion)
        assertEquals("131.0.0.0", hints.fullVersion)
        assertFalse(hints.mobile)
        assertEquals("Linux", hints.platform)
    }
}
