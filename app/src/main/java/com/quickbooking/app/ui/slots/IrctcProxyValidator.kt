package com.quickbooking.app.ui.slots

import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.ui.webview.ProxyBlockDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URL

/** Result of probing one proxy against the real IRCTC booking page. */
data class IrctcCheck(
    val ok: Boolean,
    val blocked: Boolean,
    val latencyMs: Long?,
    val detail: String
)

/**
 * Validates a proxy against https://www.irctc.co.in/nget/train-search — the
 * page a slot actually books from — instead of a generic IP-echo service.
 * Free proxies routinely pass api.ipify.org checks yet are refused by
 * IRCTC's Akamai WAF ("Access Denied" / errors.edgesuite.net); this check
 * surfaces that before the proxy is assigned to a slot.
 *
 * Semantics:
 *  - [IrctcCheck.ok] = HTTP 200..299 AND the body carries no Akamai block
 *    marker ([ProxyBlockDetector.isBlockBodyText]).
 *  - [IrctcCheck.blocked] = body carries a block marker OR HTTP 403.
 *  - [IrctcCheck.latencyMs] = wall time to the HTTP response, or null when no
 *    response was received (connect/DNS/timeout failure).
 *  - An unconfigured proxy checks the direct connection (Proxy.NO_PROXY).
 *
 * DNS is resolved by the proxy itself (java.net hands the hostname to the
 * proxy for HTTP/SOCKS), so no local DNS handling is needed. Authenticated
 * proxies (any scheme with a username) temporarily install a default
 * [Authenticator] for the duration of the probe, mirroring [ProxyTester];
 * the app installs no other default Authenticator, so restoring "no default"
 * in finally is correct.
 */
object IrctcProxyValidator {

    private const val IRCTC_URL = "https://www.irctc.co.in/nget/train-search"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val MAX_BODY_BYTES = 64 * 1024

    private val AUTH_LOCK = Any()

    /** True when [body] is an Akamai block page (delegates to [ProxyBlockDetector]). */
    fun isBlockedBody(body: String?): Boolean = ProxyBlockDetector.isBlockBodyText(body)

    /** Dead/unreachable/Akamai-blocked checks drop the proxy (fail fast to direct). */
    fun shouldDropProxy(check: IrctcCheck?): Boolean = check == null || !check.ok

    suspend fun check(proxy: ProxyConfig, timeoutMs: Long = 4000L): IrctcCheck {
        val boundedTimeout = timeoutMs.coerceIn(500L, 15_000L)
        return withTimeoutOrNull(boundedTimeout + 1_000L) {
            withContext(Dispatchers.IO) { runCheck(proxy, boundedTimeout) }
        } ?: IrctcCheck(
            ok = false,
            blocked = false,
            latencyMs = null,
            detail = "timeout after ${boundedTimeout}ms"
        )
    }

    private fun runCheck(proxy: ProxyConfig, timeoutMs: Long): IrctcCheck {
        val needsAuth = proxy.isConfigured() && proxy.username.isNotBlank()
        return if (needsAuth) {
            synchronized(AUTH_LOCK) {
                runCatching {
                    Authenticator.setDefault(object : Authenticator() {
                        override fun getPasswordAuthentication(): PasswordAuthentication? =
                            PasswordAuthentication(
                                proxy.username,
                                proxy.password.toCharArray()
                            )
                    })
                }
                try {
                    fetch(proxy, timeoutMs)
                } finally {
                    runCatching { Authenticator.setDefault(null) }
                }
            }
        } else {
            fetch(proxy, timeoutMs)
        }
    }

    private fun fetch(proxy: ProxyConfig, timeoutMs: Long): IrctcCheck {
        val javaProxy = proxy.toJavaProxy() ?: Proxy.NO_PROXY
        var conn: HttpURLConnection? = null
        return try {
            val start = System.nanoTime()
            conn = (URL(IRCTC_URL).openConnection(javaProxy) as HttpURLConnection).apply {
                connectTimeout = timeoutMs.toInt()
                readTimeout = timeoutMs.toInt()
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
            }
            val code = conn.responseCode
            val latency = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { readLimited(it) }.orEmpty()
            val blocked = isBlockedBody(body) || code == 403
            val ok = code in 200..299 && !isBlockedBody(body)
            IrctcCheck(
                ok = ok,
                blocked = blocked,
                latencyMs = latency,
                detail = when {
                    ok -> "HTTP $code"
                    blocked && code == 403 && isBlockedBody(body) -> "HTTP 403 (Akamai block page)"
                    blocked && code == 403 -> "HTTP 403"
                    blocked -> "HTTP $code (Akamai block page)"
                    else -> "HTTP $code"
                }
            )
        } catch (e: Exception) {
            IrctcCheck(
                ok = false,
                blocked = false,
                latencyMs = null,
                detail = e.message ?: e.javaClass.simpleName
            )
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /** Reads at most [MAX_BODY_BYTES] so a block page is classified without downloading a full booking page twice over. */
    private fun readLimited(stream: java.io.InputStream): String {
        val buf = ByteArray(MAX_BODY_BYTES)
        var total = 0
        while (total < MAX_BODY_BYTES) {
            val n = stream.read(buf, total, MAX_BODY_BYTES - total)
            if (n <= 0) break
            total += n
        }
        return String(buf, 0, total, Charsets.UTF_8)
    }
}
