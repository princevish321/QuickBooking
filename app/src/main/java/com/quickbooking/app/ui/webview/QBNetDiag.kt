package com.quickbooking.app.ui.webview

/**
 * Redacted network diagnostics for WebView load failures (master audit P0).
 *
 * Classification (do NOT treat HTTP 403 as generic session expiry):
 *  A local session-state bug · B cookie persistence/sync bug ·
 *  C WebView lifecycle bug · D network/timeout/TLS ·
 *  E server-side authentication rejection (401) ·
 *  F server traffic/security restriction (403/429) ·
 *  G unsupported/invalid navigation (404, redirect loop, bad URL) ·
 *  H unknown.
 *
 * REDACTION CONTRACT: this object must never emit cookie values, passwords,
 * OTPs, CAPTCHA answers, tokens, Authorization headers, full URLs with
 * query/fragment/userinfo, or page-body text. Only host class, known path
 * templates, status/error enums and presence booleans are produced.
 * Pure JVM (no android.* types) so it is unit-testable.
 */
object QBNetDiag {

    enum class Category { A, B, C, D, E, F, G, H }

    fun classifyHttp(status: Int): Category = when (status) {
        401 -> Category.E
        403, 429 -> Category.F
        404, 410 -> Category.G
        408 -> Category.D
        502, 503, 504 -> Category.D
        in 500..599 -> Category.H
        in 400..499 -> Category.H
        else -> Category.H
    }

    /** WebResourceError errorCode (android.webkit.WebResourceError constants). */
    fun classifyError(errorCode: Int?): Category = when (errorCode) {
        -2, -6, -7, -8, -11 -> Category.D // host lookup, connect, IO, timeout, SSL handshake
        -15 -> Category.F // too many requests
        -4, -5 -> Category.E // authentication / proxy authentication
        -3 -> Category.H // unsupported auth scheme
        -9, -10, -12 -> Category.G // redirect loop, unsupported scheme, bad URL
        else -> Category.H
    }

    /** Host bucket only — never the full host+path+query. */
    fun hostClass(url: String?): String {
        val host = hostOf(url)
        return when {
            host.isBlank() -> "blank"
            host == "irctc.co.in" || host.endsWith(".irctc.co.in") -> "irctc"
            host.endsWith(".edgesuite.net") || host == "edgesuite.net" -> "edgesuite"
            host.contains("pay") || host.contains("gateway") -> "gateway"
            else -> "other"
        }
    }

    /** Known IRCTC path templates only; anything else is "other" (no query). */
    fun pathTemplate(url: String?): String {
        val path = pathOf(url)
        return when {
            path.isBlank() -> "blank"
            path.startsWith("/nget/train-search") -> "train-search"
            path.startsWith("/nget/booking") -> "booking"
            path.startsWith("/nget/login") || path.startsWith("/nget/signin") -> "login"
            path.startsWith("/eticket") -> "eticket"
            path.startsWith("/nget") -> "nget-other"
            path.startsWith("/images") || path.startsWith("/assets") -> "static"
            else -> "other"
        }
    }

    /** Log-safe destination: "<hostClass>:<pathTemplate>", e.g. "irctc:train-search". */
    fun destinationForLog(url: String?): String = "${hostClass(url)}:${pathTemplate(url)}"

    fun format(
        event: String,
        slotMode: Boolean,
        category: Category,
        httpStatus: Int? = null,
        errorCode: Int? = null,
        url: String? = null,
        mainFrame: Boolean = true,
        extra: String = ""
    ): String = buildString {
        append("QBNetDiag event=").append(event)
        append(" slot=").append(if (slotMode) '1' else '0')
        append(" cat=").append(category.name)
        append(" main=").append(if (mainFrame) '1' else '0')
        if (httpStatus != null) append(" http=").append(httpStatus)
        if (errorCode != null) append(" err=").append(errorCode)
        append(" dest=").append(destinationForLog(url))
        if (extra.isNotBlank()) append(' ').append(extra)
    }

    private fun hostOf(url: String?): String {
        if (url.isNullOrBlank()) return ""
        var s = url.trim()
        val schemeEnd = s.indexOf("://")
        if (schemeEnd >= 0) s = s.substring(schemeEnd + 3)
        // Strip userinfo.
        val at = s.indexOf('@')
        val slash = s.indexOf('/')
        if (at >= 0 && (slash < 0 || at < slash)) s = s.substring(at + 1)
        val end = s.indexOfFirst { it == '/' || it == '?' || it == '#' || it == ':' }
        val host = if (end >= 0) s.substring(0, end) else s
        return host.lowercase()
    }

    private fun pathOf(url: String?): String {
        if (url.isNullOrBlank()) return ""
        var s = url.trim()
        val schemeEnd = s.indexOf("://")
        if (schemeEnd >= 0) s = s.substring(schemeEnd + 3)
        val slash = s.indexOf('/')
        if (slash < 0) return ""
        s = s.substring(slash)
        val end = s.indexOfFirst { it == '?' || it == '#' }
        return if (end >= 0) s.substring(0, end) else s
    }
}
