package com.quickbooking.app.ui.webview

/**
 * User-Agent policy for slot WebViews: preserve the device's REAL Chromium
 * UA (via WebSettings.getDefaultUserAgent) so the HTTP User-Agent header and
 * Sec-CH-UA client hints always match, only stripping the WebView token
 * ("; wv)"). Spoofed/hardcoded Chrome versions mismatch Sec-CH-UA and are
 * what Akamai flags with HTTP 403.
 */
object UserAgentPolicy {
    fun sanitizeDefaultUserAgent(raw: String?): String? {
        val cleaned = raw?.replace("; wv)", ")")?.trim()
        return cleaned?.takeIf { it.isNotBlank() }
    }
}
