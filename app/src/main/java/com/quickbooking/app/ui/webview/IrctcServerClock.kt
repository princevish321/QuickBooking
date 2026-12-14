package com.quickbooking.app.ui.webview

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Reads IRCTC's own clock from the HTTP `Date` response header so the WebView top bar
 * and booking countdown are not affected by a wrong device clock.
 *
 * Offset semantics: `serverTime = deviceTime + offsetMs`.
 */
object IrctcServerClock {

    const val IRCTC_URL = "https://www.irctc.co.in/nget/train-search"

    fun fetchOffsetMs(
        url: URL = URL(IRCTC_URL),
        timeoutMs: Int = 5000,
        proxy: java.net.Proxy? = null
    ): Long? {
        var connection: HttpURLConnection? = null
        val requestStartMs = System.currentTimeMillis()
        return try {
            connection = ((proxy?.let { url.openConnection(it) } ?: url.openConnection())
                as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "QuickBooking/Android")
            }
            val serverDateMs = connection.getHeaderFieldDate("Date", 0L)
            val responseEndMs = System.currentTimeMillis()
            computeOffset(serverDateMs, requestStartMs, responseEndMs)
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Offset from an HTTP `Date` header sample with round-trip latency
     * compensation: the server timestamp is compared against the midpoint
     * of the request window, plus the +500 ms whole-second midpoint
     * estimate (Date has 1 s precision). Pure; unit-tested.
     */
    fun computeOffset(serverDateMs: Long, requestStartMs: Long, responseEndMs: Long): Long? {
        if (serverDateMs <= 0L) return null
        val midpointMs = (requestStartMs + responseEndMs) / 2L
        return serverDateMs + 500L - midpointMs
    }

    suspend fun fetchOffset(
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        proxy: java.net.Proxy? = null
    ): Long? = withContext(dispatcher) { fetchOffsetMs(proxy = proxy) }
}
