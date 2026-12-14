package com.quickbooking.app.ui.webview

import java.util.Locale

/**
 * Pure, deterministic detection of an Akamai WAF block page served to a
 * proxied slot WebView (IRCTC fronts its site with Akamai; free proxies pass
 * generic IP-echo checks like api.ipify.org but are refused here with an
 * "Access Denied" page from errors.edgesuite.net).
 *
 * Rules (first match wins, all case-insensitive):
 *  1. [isBlockBodyText] — text contains "access denied" or "edgesuite.net".
 *  2. URL contains "edgesuite.net" (any status/error).
 *  3. HTTP status >= 400 AND the URL contains "irctc.co.in".
 *  4. Error description contains "err_http_response_code_failure" or
 *     "http response code failure" (Chromium's ERR_HTTP_RESPONSE_CODE_FAILURE
 *     surfaced as a WebResourceError description).
 *
 * The numeric [isProxyBlockSignal] errorCode is intentionally NOT matched:
 * there is no public WebViewClient constant for
 * ERR_HTTP_RESPONSE_CODE_FAILURE, and -15 in android.webkit.WebViewClient is
 * ERROR_TOO_MANY_REQUESTS (verified against android-34), so a numeric rule
 * would false-positive on throttling. Rule 4 is the documented fallback.
 *
 * Callers must still gate on context (the booking manager only consults this
 * for main-frame requests in slots that actually have a proxy configured);
 * this object only classifies the signal itself.
 */
object ProxyBlockDetector {

    private const val MARKER_ACCESS_DENIED = "access denied"
    private const val MARKER_EDGESUITE = "edgesuite.net"
    private const val MARKER_IRCTC_HOST = "irctc.co.in"
    private const val MARKER_HTTP_CODE_FAILURE_NET = "err_http_response_code_failure"
    private const val MARKER_HTTP_CODE_FAILURE_TEXT = "http response code failure"

    /** True when [text] (page body snippet or error description) carries an Akamai block marker. */
    fun isBlockBodyText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.lowercase(Locale.ROOT)
        return lower.contains(MARKER_ACCESS_DENIED) || lower.contains(MARKER_EDGESUITE)
    }

    /**
     * True when the combination of [url], [httpStatus], [errorDescription] and
     * [errorCode] represents a proxy/IP block by IRCTC's Akamai WAF. See the
     * class KDoc for the exact rules; [errorCode] is accepted for call-site
     * convenience and deliberately not matched numerically.
     */
    fun isProxyBlockSignal(
        url: String?,
        httpStatus: Int?,
        errorDescription: String?,
        errorCode: Int?
    ): Boolean {
        val safeUrl = url.orEmpty().lowercase(Locale.ROOT)
        if (safeUrl.contains(MARKER_EDGESUITE)) return true
        if (isBlockBodyText(errorDescription)) return true
        if (httpStatus != null && httpStatus >= 400 && safeUrl.contains(MARKER_IRCTC_HOST)) {
            return true
        }
        if (!errorDescription.isNullOrBlank()) {
            val desc = errorDescription.lowercase(Locale.ROOT)
            if (desc.contains(MARKER_HTTP_CODE_FAILURE_NET) ||
                desc.contains(MARKER_HTTP_CODE_FAILURE_TEXT)
            ) {
                return true
            }
        }
        return false
    }
}
