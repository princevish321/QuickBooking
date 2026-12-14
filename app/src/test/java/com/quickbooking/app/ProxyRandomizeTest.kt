package com.quickbooking.app

import com.quickbooking.app.data.model.DeviceProfileGenerator
import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.ProxyPoolParser
import com.quickbooking.app.data.model.SlotRandomizePlan
import com.quickbooking.app.ui.slots.PublicProxyFetcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for Randomize All 4 Slots: proxy-pool parsing (host:port,
 * http://user:pass@host:port, socks5://...), unique distribution across
 * slots, distinct device-seed planning with pendingReset on all slots, and
 * the public-proxy list parsers (ProxyScrape text / GeoNode JSON).
 */
class ProxyRandomizeTest {

    @Test
    fun parserHandlesPlainHostPortWithHttpDefault() {
        val cfg = ProxyPoolParser.parseLine("203.0.113.7:8080")
        assertNotNull(cfg)
        assertEquals("HTTP", cfg!!.normalizedScheme())
        assertEquals("203.0.113.7", cfg.host)
        assertEquals(8080, cfg.port)
        assertEquals("", cfg.username)
    }

    @Test
    fun parserHandlesHttpUrlWithCredentials() {
        val cfg = ProxyPoolParser.parseLine("http://alice:s3cret@198.51.100.9:3128")
        assertNotNull(cfg)
        assertEquals("HTTP", cfg!!.normalizedScheme())
        assertEquals("alice", cfg.username)
        assertEquals("s3cret", cfg.password)
        assertEquals("198.51.100.9", cfg.host)
        assertEquals(3128, cfg.port)
    }

    @Test
    fun parserHandlesSocks5UrlWithCredentials() {
        val cfg = ProxyPoolParser.parseLine("socks5://bob:p%40ss@203.0.113.20:1080")
        assertNotNull(cfg)
        assertEquals("SOCKS5", cfg!!.normalizedScheme())
        assertEquals("bob", cfg.username)
        assertEquals("p@ss", cfg.password) // percent-decoded
        assertEquals(1080, cfg.port)
    }

    @Test
    fun parserHandlesHttpsAndBareHostPortWithWhitespace() {
        val https = ProxyPoolParser.parseLine("  https://203.0.113.30:8443  ")
        assertNotNull(https)
        assertEquals("HTTPS", https!!.normalizedScheme())
        val bare = ProxyPoolParser.parseLine(" proxy.example.com : 8080 ")
        // surrounding whitespace is trimmed by host/port parsing
        assertNotNull(bare)
        assertEquals("proxy.example.com", bare!!.host)
        assertEquals(8080, bare.port)
        assertNotNull(ProxyPoolParser.parseLine("proxy.example.com:8080"))
    }

    @Test
    fun parserDropsInvalidLinesAndComments() {
        val bad = listOf(
            "",
            "   ",
            "# a comment",
            "no-port-here",
            "host:abc",
            "host:99999",
            "host:0",
            "ftp://host.example:21",
            ":8080"
        )
        for (line in bad) {
            assertEquals("expected drop for '$line'", null, ProxyPoolParser.parseLine(line))
        }
    }

    @Test
    fun multilineParserDedupesAndKeepsOrder() {
        val text = """
            203.0.113.1:8080
            http://alice:pw@203.0.113.2:3128
            203.0.113.1:8080
            socks5://203.0.113.3:1080
            # comment
            garbage-line

            http://alice:pw@203.0.113.2:3128
        """.trimIndent()
        val pool = ProxyPoolParser.parseMultiline(text)
        assertEquals(3, pool.size)
        assertEquals("203.0.113.1", pool[0].host)
        assertEquals("alice", pool[1].username)
        assertEquals("SOCKS5", pool[2].normalizedScheme())
    }

    @Test
    fun distributeGivesFourDistinctPoolProxies() {
        val pool = (1..6).map { ProxyConfig(scheme = "HTTP", host = "203.0.113.$it", port = 8000 + it) }
        val assigned = SlotRandomizePlan.assignProxies(pool, fetched = emptyList(), seed = 42L)
        assertEquals(4, assigned.size)
        val nonNull = assigned.filterNotNull()
        assertEquals(4, nonNull.size)
        assertEquals(4, nonNull.distinct().size)
        assertTrue(pool.containsAll(nonNull))
    }

    @Test
    fun distributeTopsUpFromFetchedThenNulls() {
        val pool = listOf(ProxyConfig(scheme = "HTTP", host = "203.0.113.1", port = 8080))
        val fetched = listOf(
            ProxyConfig(scheme = "HTTP", host = "198.51.100.5", port = 3128),
            ProxyConfig(scheme = "HTTP", host = "198.51.100.6", port = 3128),
            ProxyConfig(scheme = "HTTP", host = "198.51.100.5", port = 3128) // dup of first fetched
        )
        val assigned = SlotRandomizePlan.assignProxies(pool, fetched, seed = 7L)
        assertEquals(4, assigned.size)
        val nonNull = assigned.filterNotNull()
        assertEquals(3, nonNull.size) // 1 pool + 2 distinct fetched
        assertEquals(3, nonNull.distinct().size)
        assertEquals(null, assigned.last())
    }

    @Test
    fun deviceSeedsAreDeterministicAndProfilesDistinct() {
        val seedsA = SlotRandomizePlan.deviceSeeds(12345L)
        val seedsB = SlotRandomizePlan.deviceSeeds(12345L)
        assertEquals(seedsA, seedsB)
        assertEquals(4, seedsA.size)
        val profiles = seedsA.map { DeviceProfileGenerator.generate(it) }
        val tuples = profiles.map {
            listOf(it.model, it.chromeVersion, it.canvasSeed.toString(), it.screenWidth.toString(), it.gpuRenderer)
        }
        assertEquals(4, tuples.distinct().size)
        assertEquals(4, seedsA.distinct().size)
    }

    @Test
    fun planMarksAllFourSlotsForResetWithDistinctDevices() {
        val pool = (1..4).map { ProxyConfig(scheme = "SOCKS5", host = "203.0.113.$it", port = 1080) }
        val plan = SlotRandomizePlan.plan(baseSeed = 99L, pool = pool, fetched = emptyList())
        assertEquals(listOf(1, 2, 3, 4), plan.map { it.slot })
        assertTrue(plan.all { it.pendingReset })
        assertEquals(4, plan.map { it.deviceSeed }.distinct().size)
        val proxies = plan.mapNotNull { it.proxy }
        assertEquals(4, proxies.size)
        assertEquals(4, proxies.distinct().size)
        // Every planned seed yields a distinct device profile tuple.
        val tuples = plan.map {
            val p = DeviceProfileGenerator.generate(it.deviceSeed)
            listOf(p.model, p.chromeVersion, p.canvasSeed.toString())
        }
        assertEquals(4, tuples.distinct().size)
    }

    @Test
    fun proxyScrapeParserReadsHostPortLines() {
        val text = "203.0.113.7:8080\n198.51.100.9:3128\n203.0.113.7:8080\ngarbage\n"
        val parsed = PublicProxyFetcher.parseProxyScrape(text)
        assertEquals(2, parsed.size)
        assertEquals("198.51.100.9", parsed[1].host)
        assertEquals(3128, parsed[1].port)
    }

    @Test
    fun geoNodeParserPairsIpAndPortPerObject() {
        val json = """
            {"data":[
              {"_id":"1","ip":"203.0.113.44","port":"8080","country":"IN"},
              {"_id":"2","ip":"198.51.100.45","port":3128,"country":"IN"},
              {"_id":"3","ip":"","port":"0"},
              {"_id":"4","country":"IN"}
            ],"total":4}
        """.trimIndent()
        val parsed = PublicProxyFetcher.parseGeoNode(json)
        assertEquals(2, parsed.size)
        assertEquals("203.0.113.44", parsed[0].host)
        assertEquals(8080, parsed[0].port)
        assertEquals("198.51.100.45", parsed[1].host)
        assertEquals(3128, parsed[1].port)
    }
}
