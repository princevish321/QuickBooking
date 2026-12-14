package com.quickbooking.app.ui.slots

import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.ProxyPoolParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches FREE public HTTP proxies (ProxyScrape / GeoNode, India-preferred),
 * tests them in parallel against the real IRCTC booking page
 * (https://www.irctc.co.in/nget/train-search, via [IrctcProxyValidator])
 * with a short timeout, and returns the fastest verified-working ones.
 * Testing against IRCTC itself matters: many free proxies pass generic
 * api.ipify.org checks yet are refused by IRCTC's Akamai WAF, which strands
 * the slot on an "Access Denied" page. All network + parsing runs on
 * Dispatchers.IO. Free proxies are for testing only — private Indian proxies
 * remain the recommendation for Tatkal (see the helper note in Slot Settings).
 */
object PublicProxyFetcher {

    private const val PROXYSCRAPE_IN =
        "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http" +
            "&timeout=5000&country=in&ssl=all&anonymity=elite,anonymous"
    private const val PROXYSCRAPE_ALL =
        "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http" +
            "&timeout=5000&country=all&ssl=all&anonymity=elite,anonymous"
    private const val GEONODE_IN =
        "https://proxylist.geonode.com/api/proxy-list?limit=50&page=1" +
            "&sort_by=lastChecked&sort_type=desc&country=IN&protocols=https,http"
    private const val GEONODE_ALL =
        "https://proxylist.geonode.com/api/proxy-list?limit=50&page=1" +
            "&sort_by=lastChecked&sort_type=desc&protocols=https,http"
    private val OBJECT_SPLIT_REGEX = Regex("\\}\\s*,\\s*\\{")
    private val IP_REGEX = Regex(""""ip"\s*:\s*"([^"]+)"""")
    private val PORT_REGEX = Regex(""""port"\s*:\s*"?(\d+)"?""")

    /**
     * Returns up to [count] distinct proxies verified against IRCTC itself
     * ([IrctcProxyValidator.check] with [perTestTimeoutMs] as its timeout),
     * fastest first. Proxies that merely pass an IP-echo check but are
     * blocked by IRCTC's Akamai WAF are excluded.
     */
    suspend fun fetchWorking(count: Int, perTestTimeoutMs: Long = 3500L): List<ProxyConfig> {
        if (count <= 0) return emptyList()
        return withContext(Dispatchers.IO) {
            val candidates = mutableListOf<ProxyConfig>()
            val seen = mutableSetOf<String>()
            fun addAll(list: List<ProxyConfig>) {
                for (p in list) {
                    if (seen.add(ProxyPoolParser.key(p))) candidates += p
                }
            }
            // India-first sources, then global fallbacks only if still short.
            fetchText(PROXYSCRAPE_IN)?.let { addAll(parseProxyScrape(it)) }
            fetchText(GEONODE_IN)?.let { addAll(parseGeoNode(it)) }
            if (candidates.size < count) {
                fetchText(PROXYSCRAPE_ALL)?.let { addAll(parseProxyScrape(it)) }
            }
            if (candidates.size < count) {
                fetchText(GEONODE_ALL)?.let { addAll(parseGeoNode(it)) }
            }
            val capped = candidates.take(40)
            val tested = coroutineScope {
                capped.map { cfg ->
                    async { cfg to IrctcProxyValidator.check(cfg, perTestTimeoutMs) }
                }.awaitAll()
            }
            tested.mapNotNull { (cfg, check) ->
                if (check.ok) check.latencyMs?.let { cfg to it } else null
            }.sortedBy { it.second }
                .map { it.first }
                .distinctBy { ProxyPoolParser.key(it) }
                .take(count)
        }
    }

    /** Fastest single working proxy, or null when none verified in time. */
    suspend fun fetchFastest(perTestTimeoutMs: Long = 3500L): ProxyConfig? =
        fetchWorking(count = 1, perTestTimeoutMs = perTestTimeoutMs).firstOrNull()

    /**
     * Milliseconds to a verified IRCTC response through [proxy], or null.
     * Kept for call-site compatibility; semantics are now IRCTC-based (see
     * [IrctcProxyValidator]): returns the latency only when the proxy passes
     * the IRCTC booking-page check, so an ipify-passing but Akamai-blocked
     * proxy yields null here.
     */
    suspend fun latencyTest(proxy: ProxyConfig, timeoutMs: Long = 3500L): Long? =
        IrctcProxyValidator.check(proxy, timeoutMs).takeIf { it.ok }?.latencyMs

    private fun fetchText(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) QuickBooking")
                useCaches = false
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /** ProxyScrape v2 plain-text format: one `host:port` per line. */
    fun parseProxyScrape(text: String?): List<ProxyConfig> {
        if (text.isNullOrBlank()) return emptyList()
        return text.lineSequence()
            .mapNotNull { ProxyPoolParser.parseLine(it) }
            .distinctBy { ProxyPoolParser.key(it) }
            .toList()
    }

    /** GeoNode JSON: objects carrying "ip" and "port" (port may be quoted). */
    fun parseGeoNode(json: String?): List<ProxyConfig> {
        if (json.isNullOrBlank()) return emptyList()
        val out = mutableListOf<ProxyConfig>()
        // Split per-object so ip/port pairing stays correct regardless of field order.
        for (chunk in json.split(OBJECT_SPLIT_REGEX)) {
            val ip = IP_REGEX.find(chunk)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val port = PORT_REGEX.find(chunk)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            if (ip.isBlank() || port !in 1..65535) continue
            out += ProxyConfig(scheme = "HTTP", host = ip, port = port)
        }
        return out.distinctBy { ProxyPoolParser.key(it) }
    }

}
