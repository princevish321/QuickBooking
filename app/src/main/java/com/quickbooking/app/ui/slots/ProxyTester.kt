package com.quickbooking.app.ui.slots

import com.quickbooking.app.data.model.ProxyConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.PasswordAuthentication
import java.net.URL

/**
 * Probes the outward IP via https://api.ipify.org, optionally through a
 * per-slot proxy, and then also probes the real IRCTC booking page via
 * [IrctcProxyValidator] (free proxies can pass ipify yet be refused by
 * IRCTC's Akamai WAF). An unconfigured proxy means a direct fetch (the
 * returned IP is then the device IP; the UI labels it). SOCKS5-with-username
 * installs a temporary default [Authenticator] (global, hence the
 * synchronized block) and restores the previous one afterwards.
 *
 * Result contract (preserved for SlotSettingsScreen, which checks for the
 * "Exit IP" prefix):
 *  - Success value is `"Exit IP: <ip> • IRCTC OK (<ms>ms)"` when both probes
 *    pass, with the suffix replaced by `"• IRCTC blocked (Akamai)"` or
 *    `"• IRCTC unreachable"` when the IRCTC probe does not pass.
 *  - When ipify fails but IRCTC passes, the result is still a success:
 *    `"Exit IP: unknown • IRCTC OK (<ms>ms)"`.
 *  - [Result.failure] is returned only when BOTH probes fail (ipify error
 *    plus IRCTC not-ok, including Akamai-blocked).
 */
object ProxyTester {

    private val AUTH_LOCK = Any()
    private val IP_REGEX = Regex("\"ip\"\\s*:\\s*\"([^\"]+)\"")

    suspend fun test(proxy: ProxyConfig): Result<String> = withContext(Dispatchers.IO) {
        val ipResult = fetchIpWithAuth(proxy)
        val irctc = runCatching { IrctcProxyValidator.check(proxy) }
            .getOrElse { e ->
                IrctcCheck(
                    ok = false,
                    blocked = false,
                    latencyMs = null,
                    detail = e.message ?: "IRCTC check failed"
                )
            }
        val irctcSuffix = when {
            irctc.ok -> " • IRCTC OK (${irctc.latencyMs?.toString() ?: "?"}ms)"
            irctc.blocked -> " • IRCTC blocked (Akamai)"
            else -> " • IRCTC unreachable"
        }
        ipResult.fold(
            onSuccess = { ip ->
                Result.success("Exit IP: $ip$irctcSuffix")
            },
            onFailure = { ipError ->
                if (irctc.ok) {
                    Result.success("Exit IP: unknown$irctcSuffix")
                } else {
                    Result.failure(
                        IOException(
                            "Proxy test failed: ${ipError.message ?: "exit IP probe failed"}; " +
                                "IRCTC: ${irctc.detail}$irctcSuffix"
                        )
                    )
                }
            }
        )
    }

    private fun fetchIpWithAuth(proxy: ProxyConfig): Result<String> {
        val needsAuth = proxy.normalizedScheme() == "SOCKS5" && proxy.username.isNotBlank()
        return if (needsAuth) {
            synchronized(AUTH_LOCK) {
                // Android's Authenticator has no getDefault(); the app installs none
                // elsewhere, so restoring to "no default" in finally is correct here.
                runCatching {
                    Authenticator.setDefault(object : Authenticator() {
                        override fun getPasswordAuthentication(): PasswordAuthentication? =
                            PasswordAuthentication(proxy.username, proxy.password.toCharArray())
                    })
                }
                try {
                    fetchIp(proxy)
                } finally {
                    runCatching { Authenticator.setDefault(null) }
                }
            }
        } else {
            fetchIp(proxy)
        }
    }

    private fun fetchIp(proxy: ProxyConfig): Result<String> {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL("https://api.ipify.org?format=json")
            val javaProxy = proxy.toJavaProxy()
            connection = (if (javaProxy != null) {
                url.openConnection(javaProxy)
            } else {
                url.openConnection()
            } as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                useCaches = false
                requestMethod = "GET"
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                return Result.failure(IOException("Proxy test failed: HTTP $code"))
            }
            val body = (connection.inputStream ?: connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            val ip = IP_REGEX.find(body)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (ip.isBlank()) {
                Result.failure(IOException("Proxy test failed: no IP in response"))
            } else {
                Result.success(ip)
            }
        } catch (e: Exception) {
            Result.failure(IOException(e.message ?: "Proxy test failed", e))
        } finally {
            runCatching { connection?.disconnect() }
        }
    }
}
