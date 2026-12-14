package com.quickbooking.app.data.remote

import com.google.gson.JsonParser
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * DNS with DNS-over-HTTPS fallback (master audit: live train search).
 *
 * Diagnosis (2026-12-11): ixigotrainsapi/cttrainsapi/www .confirmtkt.com
 * resolve correctly via public resolvers (Google/Cloudflare DoH return
 * NOERROR, CNAME to Cloudflare edge IPs, and the API answers HTTP 200),
 * but the system resolver on the affected network/device fails every
 * confirmtkt.com name with "No address associated with hostname" while
 * resolving other hosts fine. The hostname and endpoint are valid; the
 * local resolver path is the failure.
 *
 * Behaviour: try the system resolver first (unchanged in the normal case).
 * Only when it throws [UnknownHostException] do we query a public DoH JSON
 * endpoint (dns.google, then cloudflare-dns.com) over the bootstrap client
 * and return those addresses. Successful answers are cached until their
 * DNS TTL expires (capped). This changes resolution resilience only — no
 * request content, headers or endpoints change, and no API restriction is
 * bypassed.
 */
class FallbackDns(
    private val bootstrap: OkHttpClient = newBootstrapClient()
) : Dns {

    private data class Entry(val addresses: List<InetAddress>, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    // Single-flight for concurrent misses (8 parallel enrich calls would
    // otherwise each fire sequential DoH queries for the same host).
    private val flightLock = Any()

    override fun lookup(hostname: String): List<InetAddress> {
        val cached = cache[hostname]
        if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
            return cached.addresses
        }
        return try {
            // System successes are NOT cached here: Android's own resolver
            // cache handles freshness across network switches.
            Dns.SYSTEM.lookup(hostname)
        } catch (e: UnknownHostException) {
            // Scope DoH fallback to the train-API operator's hosts only —
            // this client must not become a general-purpose DoH resolver.
            if (!hostname.endsWith(".confirmtkt.com") && hostname != "confirmtkt.com") {
                throw e
            }
            synchronized(flightLock) {
                val recheck = cache[hostname]
                if (recheck != null && System.currentTimeMillis() < recheck.expiresAtMs) {
                    return recheck.addresses
                }
                try {
                    Dns.SYSTEM.lookup(hostname)
                } catch (ignored: UnknownHostException) {
                    dohLookup(hostname) ?: throw e
                }
            }
        }
    }

    private fun dohLookup(hostname: String): List<InetAddress>? {
        val encoded = URLEncoder.encode(hostname, "UTF-8")
        for (endpoint in DOH_ENDPOINTS) {
            val records = runCatching {
                val all = ArrayList<DohRecord>()
                for (type in listOf("A", "AAAA")) {
                    val request = Request.Builder()
                        .url("$endpoint?name=$encoded&type=$type")
                        .header("Accept", "application/dns-json")
                        .build()
                    bootstrap.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string().orEmpty()
                            if (body.isNotBlank()) all += DohAnswers.parse(body)
                        }
                    }
                }
                all.ifEmpty { null }
            }.getOrNull() ?: continue
            val addresses = records.mapNotNull { rec ->
                // InetAddress.getByName on a numeric literal performs no DNS.
                runCatching { InetAddress.getByName(rec.data) }.getOrNull()
            }
            if (addresses.isNotEmpty()) {
                val ttlMs = records.minOfOrNull { it.ttlSeconds }?.let {
                    (it * 1000L).coerceIn(30_000L, MAX_TTL_MS)
                } ?: 60_000L
                cache[hostname] = Entry(addresses, System.currentTimeMillis() + ttlMs)
                return addresses
            }
        }
        return null
    }

    companion object {
        private const val MAX_TTL_MS = 300_000L
        private val DOH_ENDPOINTS = listOf(
            "https://dns.google/resolve",
            "https://cloudflare-dns.com/dns-query"
        )

        fun newBootstrapClient(): OkHttpClient = OkHttpClient.Builder()
            // Tight: a DoH lookup runs inside the caller's connect phase and
            // is NOT cancellable via the train call's cancel() (documented
            // overrun bound: ~2 endpoints x (A+AAAA) x 3s worst case).
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}

data class DohRecord(val data: String, val ttlSeconds: Int)

/** Pure parser for DoH JSON answers (unit-testable without network). */
object DohAnswers {

    /**
     * Extracts A/AAAA answers (type 1/28) from a dns-json response body.
     * CNAME records (type 5) are skipped — the same Answer array carries the
     * target's A records. Non-IP data is ignored defensively.
     */
    fun parse(body: String): List<DohRecord> {
        val root = runCatching { JsonParser.parseString(body) }.getOrNull() ?: return emptyList()
        if (!root.isJsonObject) return emptyList()
        val answers = root.asJsonObject.getAsJsonArrayOrNull("Answer") ?: return emptyList()
        return answers.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val obj = el.asJsonObject
            val type = runCatching { obj.get("type")?.asInt }.getOrNull() ?: return@mapNotNull null
            if (type != 1 && type != 28) return@mapNotNull null
            val data = runCatching { obj.get("data")?.asString?.trim() }.getOrNull().orEmpty()
            if (data.isBlank() || !isIpLiteral(data)) return@mapNotNull null
            val ttl = runCatching { obj.get("TTL")?.asInt }.getOrNull() ?: 60
            DohRecord(data = data, ttlSeconds = ttl.coerceIn(0, 3600))
        }
    }

    private fun isIpLiteral(s: String): Boolean {
        if (s.contains(':')) return s.all { it.isDigit() || it == ':' || it in 'a'..'f' || it in 'A'..'F' }
        val parts = s.split('.')
        return parts.size == 4 && parts.all { p ->
            p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && (p.toIntOrNull() ?: 999) <= 255
        }
    }
}

private fun com.google.gson.JsonObject.getAsJsonArrayOrNull(
    key: String
): com.google.gson.JsonArray? {
    val el = get(key) ?: return null
    return if (el.isJsonArray) el.asJsonArray else null
}
