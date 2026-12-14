package com.quickbooking.app.ui.slots

import androidx.webkit.ProxyConfig as WebKitProxyConfig
import com.quickbooking.app.data.model.ProxyConfig

/**
 * Builds androidx.webkit proxy rules in the URI form AndroidX requires:
 * `addProxyRule(schemeFilter, proxyUri)` with a full `http://host:port` /
 * `https://host:port` URI — NOT the Chromium-style `http=host:port` string,
 * which ProxyConfig.Builder rejects with "Invalid Proxy URL".
 *
 * SOCKS5 never goes to ProxyController directly (WebView ignores socks5
 * rules); it routes through the local HTTP-to-SOCKS5 bridge instead, so its
 * rule URI is `http://127.0.0.1:<bridgePort>`.
 */
object SlotProxyRules {

    /** Proxy URI for [WebKitProxyConfig] rules, or null when unconfigured/incomplete. */
    fun proxyUri(proxy: ProxyConfig, socksBridgePort: Int? = null): String? {
        if (!proxy.isConfigured()) return null
        return when (proxy.normalizedScheme()) {
            "SOCKS5" -> socksBridgePort
                ?.takeIf { it in 1..65535 }
                ?.let { "http://127.0.0.1:$it" }
            "HTTPS" -> "https://${hostForUri(proxy)}:${proxy.port}"
            else -> "http://${hostForUri(proxy)}:${proxy.port}"
        }
    }

    /**
     * Host for a proxy URI: hosts are stored bracketless, so an IPv6 host
     * (contains ':') must be bracket-wrapped for the URI form; an already
     * bracketed host is left as-is and IPv4/DNS hosts pass through unchanged.
     */
    private fun hostForUri(proxy: ProxyConfig): String {
        val h = proxy.host.trim()
        return when {
            h.startsWith("[") && h.endsWith("]") -> h
            h.contains(':') -> "[$h]"
            else -> h
        }
    }

    /**
     * Builds a WebKit proxy config applying [proxy] to ALL URL schemes.
     * Throws IllegalArgumentException when no valid proxy URI can be formed.
     */
    fun buildWebKitConfig(proxy: ProxyConfig, socksBridgePort: Int? = null): WebKitProxyConfig {
        val uri = proxyUri(proxy, socksBridgePort)
            ?: throw IllegalArgumentException("Invalid proxy configuration: ${proxy.describe()}")
        // NOTE argument order (verified in AAR bytecode): Builder.addProxyRule(a, b)
        // constructs ProxyRule(schemeFilter=b, url=a) — URI first, scheme filter second.
        return WebKitProxyConfig.Builder()
            .addProxyRule(uri, WebKitProxyConfig.MATCH_ALL_SCHEMES)
            .build()
    }
}
