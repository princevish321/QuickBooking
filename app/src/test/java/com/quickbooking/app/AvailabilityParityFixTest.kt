package com.quickbooking.app

import com.quickbooking.app.data.remote.AvailabilityCategory
import com.quickbooking.app.data.remote.AvailabilityParser
import com.quickbooking.app.data.remote.TrainSearchApi
import com.quickbooking.app.ui.availability.availabilitySearchKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the live-availability quota bug: 11020 KONARK EXPRESS 3A showed
 * "AVL 54" in TATKAL (TQ) while IRCTC showed NOT AVAILABLE. The GN cache entry must
 * never be substituted for a missing/not-available entry in the requested quota's cache.
 */
class AvailabilityParityFixTest {

    private fun konarkFixture(
        tatkalEntry: String? = null,
        forQuotaEntry: String? = null,
        extraTatkalClassEntry: Pair<String, String>? = null
    ): String {
        fun entry(availability: String, display: String, fare: String) =
            """{"availability": "$availability", "availabilityDisplayName": "$display", "fare": "$fare", "predictionDisplayName": ""}"""

        val tatkal = mutableListOf<String>()
        if (tatkalEntry != null) tatkal += "\"3A\": ${entry(tatkalEntry.substringBefore('|'), tatkalEntry.substringAfter('|'), "1855")}"
        if (extraTatkalClassEntry != null) {
            tatkal += "\"${extraTatkalClassEntry.first}\": ${entry("NOT AVAILABLE", "Not Available", "0")}"
        }
        val forQuota = mutableListOf<String>()
        if (forQuotaEntry != null) forQuota += "\"3A\": ${entry(forQuotaEntry.substringBefore('|'), forQuotaEntry.substringAfter('|'), "1701")}"

        return """
        {
          "data": {
            "trainList": [
              {
                "trainNumber": "11020",
                "trainName": "KONARK EXPRESS",
                "fromStnCode": "CSMT",
                "fromStnName": "Mumbai CSMT",
                "toStnCode": "BBS",
                "toStnName": "Bhubaneswar",
                "departureTime": "20:35",
                "arrivalTime": "21:50",
                "duration": 1515,
                "runningDays": "1111111",
                "avlClassesSorted": ["3A", "SL"],
                "allowedQuotas": ["GN", "TQ", "PT"],
                "availabilityCache": {
                  "3A": {"availability": "CURR_AVBL-0054", "availabilityDisplayName": "AVL 54", "fare": "1501", "predictionDisplayName": "Available"},
                  "SL": {"availability": "AVAILABLE-0028", "availabilityDisplayName": "AVL 28", "fare": "640", "predictionDisplayName": "Available"}
                },
                "availabilityCacheTatkal": { ${(tatkal).joinToString(",")} },
                "availabilityCacheForQuota": { ${(forQuota).joinToString(",")} }
              }
            ]
          }
        }
        """.trimIndent()
    }

    private fun classOf(json: String, quota: String, cls: String) =
        TrainSearchApi().parseConfirmtkt(json, quota)[0].classes.first { it.travelClass == cls }

    @Test
    fun tqShowsNotAvailableWhenTatkalCacheSaysNotAvailableDespiteGnAvl54() {
        // The reported bug: GN cache has AVL 54, tatkal cache says NOT AVAILABLE.
        val json = konarkFixture(tatkalEntry = "NOT AVAILABLE|Not Available")
        val tq = classOf(json, "TQ", "3A")
        assertEquals("Not Available", tq.status)
        assertNull(tq.availableCount)
        assertTrue(!tq.needsLiveCheck)
    }

    @Test
    fun tqMissingClassIsCheckNotGnCountsAndNeverSubstitutesGnEntry() {
        val json = konarkFixture(
            tatkalEntry = null,
            extraTatkalClassEntry = "SL" to ""
        )
        val tq3a = classOf(json, "TQ", "3A")
        // Uncached is unknown, not sold out: repository resolves it live.
        assertEquals("Check", tq3a.status)
        assertNull(tq3a.availableCount)
        assertTrue(tq3a.needsLiveCheck)
        // An explicit NOT AVAILABLE entry is still authoritative.
        assertEquals("Not Available", classOf(json, "TQ", "SL").status)
    }

    @Test
    fun tqWithNoQuotaCachesAtAllIsCheckNotGnCounts() {
        val json = konarkFixture()
        val tq = classOf(json, "TQ", "3A")
        assertEquals("Check", tq.status)
        assertNull(tq.availableCount)
        assertTrue(tq.needsLiveCheck)
    }

    @Test
    fun tqPrefersTatkalCacheOverCacheForQuotaAndGn() {
        val json = konarkFixture(
            tatkalEntry = "NOT AVAILABLE|Not Available",
            forQuotaEntry = "TQWL 7|WL 7"
        )
        val tq = classOf(json, "TQ", "3A")
        assertEquals("Not Available", tq.status)
        assertNull(tq.availableCount)
    }

    @Test
    fun tqFallsBackToCacheForQuotaWhenTatkalCacheAbsent() {
        // cacheForQuota is the requested-quota cache (URL sends quota=TQ), so it is
        // authoritative for TQ when no tatkal cache is returned.
        val json = konarkFixture(forQuotaEntry = "TQWL 7|WL 7")
        val tq = classOf(json, "TQ", "3A")
        assertEquals("WL 7", tq.status)
        assertNull(tq.availableCount)
    }

    @Test
    fun nonGnQuotaUsesOnlyCacheForQuotaNeverGnOrTatkal() {
        val json = konarkFixture(
            tatkalEntry = "CURR_AVBL-0012|AVL 12",
            forQuotaEntry = "CURR_AVBL-0003|AVL 3"
        )
        val pt = classOf(json, "PT", "3A")
        assertEquals("AVL 3", pt.status)
        assertEquals(3, pt.availableCount)

        val ptMissing = classOf(konarkFixture(tatkalEntry = "CURR_AVBL-0012|AVL 12"), "PT", "3A")
        assertEquals("Check", ptMissing.status)
        assertNull(ptMissing.availableCount)
        assertTrue(ptMissing.needsLiveCheck)
    }

    @Test
    fun gnBehaviorUnchangedStillParsesAvlCounts() {
        val json = konarkFixture(tatkalEntry = "NOT AVAILABLE|Not Available")
        val gn3a = classOf(json, "GN", "3A")
        assertEquals("AVL 54", gn3a.status)
        assertEquals(54, gn3a.availableCount)
        assertEquals("₹1501", gn3a.fare)
        assertEquals(28, classOf(json, "GN", "SL").availableCount)
    }

    @Test
    fun parserCurrAvblExposesCount() {
        val parsed = AvailabilityParser.parse("CURR_AVBL 12")
        assertEquals(AvailabilityCategory.AVAILABLE, parsed.category)
        assertEquals(12, parsed.availableCount)
        assertEquals("AVL 12", parsed.display)
        assertEquals(42, AvailabilityParser.parse("AVAILABLE-0042").availableCount)
    }

    @Test
    fun parserNotAvailableAndTrainDepartedHaveNullCount() {
        val na = AvailabilityParser.parse("NOT AVAILABLE", "Not Available")
        assertEquals(AvailabilityCategory.NOT_AVAILABLE, na.category)
        assertNull(na.availableCount)

        val departed = AvailabilityParser.parse("TRAIN DEPARTED", "Train Departed")
        assertEquals(AvailabilityCategory.NOT_AVAILABLE, departed.category)
        assertNull(departed.availableCount)
        assertTrue(departed.display.contains("Departed", ignoreCase = true))
    }

    @Test
    fun parserWlAndRacKeepDisplayWithoutAvailableCount() {
        val wl = AvailabilityParser.parse("GNWL 40/WL 5", "WL 5")
        assertEquals(AvailabilityCategory.WAITLIST, wl.category)
        assertEquals("WL 5", wl.display)
        assertNull(wl.availableCount)

        val rac = AvailabilityParser.parse("RAC 3", "RAC 3")
        assertEquals(AvailabilityCategory.RAC, rac.category)
        assertEquals("RAC 3", rac.display)
        assertNull(rac.availableCount)
    }

    @Test
    fun searchUrlRequestsQuotaForNonGnAndOmitsForGn() {
        val gn = TrainSearchApi.buildSearchUrl("CSMT", "BBS", "15-12-2026", "GN")
        assertTrue(gn.contains("dateOfJourney=15-12-2026"))
        assertTrue(!gn.contains("quota="))

        val tq = TrainSearchApi.buildSearchUrl("CSMT", "BBS", "15-12-2026", "TQ")
        assertTrue(tq.contains("&quota=TQ"))

        // Display label must normalize to the bare code, not leak into the param.
        val tqLabel = TrainSearchApi.buildSearchUrl("CSMT", "BBS", "15-12-2026", "TATKAL (TQ)")
        assertTrue(tqLabel.contains("&quota=TQ"))
        assertTrue(!tqLabel.contains("TATKAL"))
    }

    @Test
    fun viewModelCacheKeyIncludesQuotaDateStationsAndClass() {
        val base = availabilitySearchKey("CSMT", "BBS", "15-12-2026", "GN", "3A")
        assertEquals(base, availabilitySearchKey("CSMT", "BBS", "15-12-2026", "GENERAL (GN)", "3a"))
        assertNotEquals(base, availabilitySearchKey("CSMT", "BBS", "15-12-2026", "TQ", "3A"))
        assertNotEquals(base, availabilitySearchKey("CSMT", "BBS", "16-12-2026", "GN", "3A"))
        assertNotEquals(base, availabilitySearchKey("BBS", "CSMT", "15-12-2026", "GN", "3A"))
        assertNotEquals(base, availabilitySearchKey("CSMT", "PNBE", "15-12-2026", "GN", "3A"))
        assertNotEquals(base, availabilitySearchKey("CSMT", "BBS", "15-12-2026", "GN", "SL"))
    }
}
