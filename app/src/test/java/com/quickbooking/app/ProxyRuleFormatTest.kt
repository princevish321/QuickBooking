package com.quickbooking.app

import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.ui.slots.SlotProxyRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the "Invalid Proxy URL: http=host:port" bug:
 * AndroidX ProxyConfig.Builder requires full proxy URIs
 * (`http://host:port` / `https://host:port`), never `http=host:port`.
 * Covers the exact observed failing cases (20.235.56.94:8080, 125.22.79.106:80).
 */
class ProxyRuleFormatTest {

    private val httpObserved = ProxyConfig(scheme = "HTTP", host = "20.235.56.94", port = 8080)
    private val httpObserved2 = ProxyConfig(scheme = "HTTP", host = "125.22.79.106", port = 80)

    @Test
    fun httpProxyUriIsFullHttpUriNeverEqualsForm() {
        for (proxy in listOf(httpObserved, httpObserved2)) {
            val uri = SlotProxyRules.proxyUri(proxy)
            assertNotNull(uri)
            assertTrue("must start with http://", uri!!.startsWith("http://"))
            assertFalse("must never use http= form", uri.startsWith("http="))
            assertEquals("http://${proxy.host}:${proxy.port}", uri)
        }
    }

    @Test
    fun httpsProxyUriIsFullHttpsUri() {
        val proxy = ProxyConfig(scheme = "HTTPS", host = "203.0.113.9", port = 8443)
        val uri = SlotProxyRules.proxyUri(proxy)
        assertEquals("https://203.0.113.9:8443", uri)
        assertFalse(uri!!.startsWith("https="))
    }

    @Test
    fun socks5RoutesThroughLocalBridgeHttpUri() {
        val socks = ProxyConfig(scheme = "SOCKS5", host = "203.0.113.9", port = 1080, username = "u", password = "p")
        assertEquals("http://127.0.0.1:54321", SlotProxyRules.proxyUri(socks, socksBridgePort = 54321))
        // Without a running bridge there is no direct SOCKS5 rule.
        assertEquals(null, SlotProxyRules.proxyUri(socks, socksBridgePort = null))
    }

    @Test
    fun unconfiguredProxyHasNoUri() {
        assertEquals(null, SlotProxyRules.proxyUri(ProxyConfig()))
        assertEquals(null, SlotProxyRules.proxyUri(ProxyConfig(scheme = "HTTP", host = "203.0.113.9", port = 0)))
    }

    @Test
    fun webKitBuilderAcceptsGeneratedRulesWithoutThrowing() {
        // HTTP (exact observed failing hosts), HTTPS, and SOCKS5-via-bridge.
        val cases = listOf(
            httpObserved to null,
            httpObserved2 to null,
            ProxyConfig(scheme = "HTTPS", host = "203.0.113.9", port = 8443) to null,
            ProxyConfig(scheme = "SOCKS5", host = "203.0.113.9", port = 1080) to 18080
        )
        for ((proxy, bridgePort) in cases) {
            val expectedUri = SlotProxyRules.proxyUri(proxy, bridgePort)
            assertNotNull(expectedUri)
            // Must not throw IllegalArgumentException ("Invalid Proxy URL").
            val built = SlotProxyRules.buildWebKitConfig(proxy, bridgePort)
            // When the JVM-stubbed AndroidX classes expose the rules, verify them.
            val rules = runCatching { built.proxyRules }.getOrNull()
            if (!rules.isNullOrEmpty()) {
                assertEquals(expectedUri, rules.first().url)
                assertEquals("*", rules.first().schemeFilter)
            }
        }
    }
}
