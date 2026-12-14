package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.SlotConfigStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.DeviceProfileGenerator
import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.SlotConfig
import com.quickbooking.app.ui.slots.SlotRandomizer
import com.quickbooking.app.ui.webview.AutoRecoverPolicy
import com.quickbooking.app.ui.webview.ProxyBlockDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the Akamai-block fix round: HTTP-status signal coverage
 * (403/429/502/503), UA purity (no "; wv)" token), and Randomize-All
 * pool-only proxy assignment (slots default to direct unless the user
 * saved pool proxies — no unverified free-proxy auto-assignment).
 */
class AkamaiFixTest {

    private class PlainCipher : TextCipher {
        override fun encrypt(plainText: String): String = plainText
        override fun decrypt(cipherText: String): String = cipherText
    }

    @Test
    fun detectorCoversAkamaiStatusCodesOnIrctc() {
        for (code in listOf(403, 429, 502, 503)) {
            assertTrue(
                "HTTP $code on IRCTC main frame must signal a block",
                ProxyBlockDetector.isProxyBlockSignal(
                    url = "https://www.irctc.co.in/nget/train-search",
                    httpStatus = code,
                    errorDescription = null,
                    errorCode = null
                )
            )
        }
        // Non-IRCTC hosts with bare status codes do not trigger the banner.
        assertFalse(
            ProxyBlockDetector.isProxyBlockSignal(
                url = "https://example.com/page",
                httpStatus = 503,
                errorDescription = null,
                errorCode = null
            )
        )
        assertFalse(
            ProxyBlockDetector.isProxyBlockSignal(
                url = "https://www.irctc.co.in/nget/train-search",
                httpStatus = 200,
                errorDescription = null,
                errorCode = null
            )
        )
    }

    @Test
    fun silentRecoveryPolicyNeverAutoWipesCookies() {
        // Master audit P0 (2026-12-11): automatic silent recovery (cookie
        // wipe + reload on first failure) manufactured logout after login.
        // The policy must now refuse in every combination; failures surface
        // the user-directed recovery overlay instead.
        assertFalse(AutoRecoverPolicy.shouldSilentRecover(isSlotMode = true, alreadyTried = false))
        assertFalse(AutoRecoverPolicy.shouldSilentRecover(isSlotMode = true, alreadyTried = true))
        assertFalse(AutoRecoverPolicy.shouldSilentRecover(isSlotMode = false, alreadyTried = false))
        assertFalse(AutoRecoverPolicy.shouldSilentRecover(isSlotMode = false, alreadyTried = true))
    }

    @Test
    fun shouldDropProxyOnlyForDeadOrBlockedChecks() {
        assertTrue(com.quickbooking.app.ui.slots.IrctcProxyValidator.shouldDropProxy(null))
        assertTrue(
            com.quickbooking.app.ui.slots.IrctcProxyValidator.shouldDropProxy(
                com.quickbooking.app.ui.slots.IrctcCheck(ok = false, blocked = true, latencyMs = 900L, detail = "403")
            )
        )
        assertFalse(
            com.quickbooking.app.ui.slots.IrctcProxyValidator.shouldDropProxy(
                com.quickbooking.app.ui.slots.IrctcCheck(ok = true, blocked = false, latencyMs = 120L, detail = "200")
            )
        )
    }

    @Test
    fun generatedUserAgentsAreRealisticAndWvFree() {
        for (seed in 1L..50L) {
            val ua = DeviceProfileGenerator.generate(seed).userAgent
            assertFalse("UA must never contain '; wv)': $ua", ua.contains("; wv)"))
            assertTrue(ua.startsWith("Mozilla/5.0 (Linux; Android "))
            assertTrue(ua.contains("AppleWebKit/537.36"))
            assertTrue(ua.contains(" Mobile Safari/537.36"))
            assertTrue(ua.contains("Chrome/"))
        }
    }

    @Test
    fun randomizeWithEmptyPoolKeepsProxiesAndArmsAllResets() = runBlocking {
        val store = SlotConfigStore(InMemoryBlobStore(), PlainCipher(), Dispatchers.IO)
        val existing = ProxyConfig(scheme = "HTTP", host = "203.0.113.1", port = 8080)
        store.save(SlotConfig(slot = 1, proxy = existing, deviceSeed = 111L))
        store.awaitLoad()
        assertTrue(store.cachedProxyPool().isBlank())

        val summary = SlotRandomizer.randomizeAll(store)

        assertEquals(4, summary.devicesRandomized)
        assertEquals(0, summary.proxiesAssigned)
        for (slot in 1..4) {
            assertTrue("slot $slot must be armed for storage wipe", store.cached(slot).pendingDeviceReset)
        }
        // No unverified free proxies auto-assigned: slot 1 keeps its own proxy,
        // the others stay direct.
        assertEquals(existing, store.cached(1).proxy)
        assertFalse(store.cached(2).proxy.isConfigured())
        assertFalse(store.cached(3).proxy.isConfigured())
        assertFalse(store.cached(4).proxy.isConfigured())
    }

    @Test
    fun randomizeWithPoolAssignsFourDistinctPoolProxies() = runBlocking {
        val store = SlotConfigStore(InMemoryBlobStore(), PlainCipher(), Dispatchers.IO)
        store.saveProxyPool(
            """
            203.0.113.1:8080
            203.0.113.2:3128
            socks5://203.0.113.3:1080
            http://alice:pw@203.0.113.4:8080
            203.0.113.5:80
            """.trimIndent()
        )
        store.awaitLoad()

        val summary = SlotRandomizer.randomizeAll(store)

        assertEquals(4, summary.proxiesAssigned)
        assertEquals(4, summary.fromPool)
        val assigned = (1..4).map { store.cached(it).proxy }
        assertEquals(4, assigned.distinct().size)
        assertTrue(assigned.all { it.isConfigured() })
        assertTrue((1..4).all { store.cached(it).pendingDeviceReset })
    }
}
