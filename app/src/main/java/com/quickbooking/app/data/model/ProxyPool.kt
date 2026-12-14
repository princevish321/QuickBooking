package com.quickbooking.app.data.model

import java.net.URLDecoder
import java.util.Locale
import kotlin.random.Random

/**
 * Parser for the saved Proxy Pool: one proxy per line in any of
 *  - `host:port`                       (scheme defaults to HTTP)
 *  - `http://user:pass@host:port`
 *  - `https://host:port`
 *  - `socks5://user:pass@host:port`
 *  - `[2001:db8::1]:8080` / `http://user:pass@[2001:db8::1]:8080` (IPv6,
 *    stored bracketless; see [ProxyConfig.parseHostPort])
 * Blank lines and `#` comments are skipped; invalid lines are dropped and
 * duplicates (same scheme/host/port/username) are de-duplicated.
 *
 * Userinfo parsing splits on the LAST '@' and the FIRST ':' of the userinfo,
 * so raw '@' / ':' characters inside a password survive, and percent-encoded
 * forms (%40, %3A) are URL-decoded. Lines are trimmed, so trailing spaces
 * are harmless; ports outside 1..65535 are rejected by [ProxyConfig].
 */
object ProxyPoolParser {

    fun parseLine(raw: String?): ProxyConfig? {
        var line = raw.orEmpty().trim()
        if (line.isEmpty() || line.startsWith("#")) return null
        var scheme = "HTTP"
        var username = ""
        var password = ""
        val schemeIdx = line.indexOf("://")
        if (schemeIdx > 0) {
            scheme = line.substring(0, schemeIdx).trim().uppercase(Locale.ROOT)
            line = line.substring(schemeIdx + 3).trim()
            val atIdx = line.lastIndexOf('@')
            if (atIdx > 0) {
                val userInfo = line.substring(0, atIdx)
                line = line.substring(atIdx + 1).trim()
                val colon = userInfo.indexOf(':')
                if (colon >= 0) {
                    username = urlDecode(userInfo.substring(0, colon))
                    password = urlDecode(userInfo.substring(colon + 1))
                } else {
                    username = urlDecode(userInfo)
                }
            }
        }
        // Strip any trailing path if a user pasted a full URL with one.
        val slash = line.indexOf('/')
        if (slash >= 0) line = line.substring(0, slash)
        val hostPort = ProxyConfig.parseHostPort(line) ?: return null
        val cfg = ProxyConfig(
            scheme = scheme,
            host = hostPort.first,
            port = hostPort.second,
            username = username,
            password = password
        )
        return cfg.takeIf { it.isConfigured() && it.validate() == null }
    }

    fun parseMultiline(text: String?): List<ProxyConfig> {
        if (text.isNullOrBlank()) return emptyList()
        return text.lineSequence()
            .mapNotNull { parseLine(it) }
            .distinctBy { key(it) }
            .toList()
    }

    fun key(p: ProxyConfig): String = listOf(
        p.normalizedScheme(),
        p.host.trim().lowercase(Locale.ROOT),
        p.port.toString(),
        p.username.trim()
    ).joinToString("|")

    private fun urlDecode(s: String): String =
        runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
}

/** One slot's assignment produced by [SlotRandomizePlan]. */
data class SlotRandomizeAssignment(
    val slot: Int,
    val deviceSeed: Long,
    val proxy: ProxyConfig?,
    val pendingReset: Boolean = true
)

/**
 * Pure planning logic behind "Randomize All 4 Slots": 4 distinct device
 * profiles, all slots marked for storage reset, and distinct proxies drawn
 * pool-first (shuffled), then from fetched working proxies.
 */
object SlotRandomizePlan {

    /** Deterministic for a given [baseSeed]: 4 seeds whose generated profiles all differ. */
    fun deviceSeeds(baseSeed: Long): List<Long> {
        val rnd = Random(baseSeed)
        val out = mutableListOf<Long>()
        val seen = mutableSetOf<String>()
        var guard = 0
        while (out.size < 4 && guard++ < 500) {
            val seed = rnd.nextLong()
            val p = DeviceProfileGenerator.generate(seed)
            val key = listOf(
                p.model, p.chromeVersion, p.canvasSeed.toString(),
                p.screenWidth.toString(), p.gpuRenderer
            ).joinToString("|")
            if (seen.add(key)) out += seed
        }
        while (out.size < 4) out += rnd.nextLong()
        return out
    }

    /**
     * [count] assignments: shuffled distinct pool entries first, then distinct
     * fetched entries, then nulls (slot keeps its current proxy) if still short.
     */
    fun assignProxies(
        pool: List<ProxyConfig>,
        fetched: List<ProxyConfig>,
        seed: Long,
        count: Int = 4
    ): List<ProxyConfig?> {
        val chosen = mutableListOf<ProxyConfig?>()
        val used = mutableSetOf<String>()
        for (p in pool.shuffled(Random(seed))) {
            if (chosen.size >= count) break
            if (used.add(ProxyPoolParser.key(p))) chosen += p
        }
        for (p in fetched) {
            if (chosen.size >= count) break
            if (used.add(ProxyPoolParser.key(p))) chosen += p
        }
        while (chosen.size < count) chosen += null
        return chosen
    }

    fun plan(
        baseSeed: Long,
        pool: List<ProxyConfig>,
        fetched: List<ProxyConfig>
    ): List<SlotRandomizeAssignment> {
        val seeds = deviceSeeds(baseSeed)
        val proxies = assignProxies(pool, fetched, baseSeed)
        return (1..4).map { slot ->
            SlotRandomizeAssignment(
                slot = slot,
                deviceSeed = seeds[slot - 1],
                proxy = proxies[slot - 1],
                pendingReset = true
            )
        }
    }
}
