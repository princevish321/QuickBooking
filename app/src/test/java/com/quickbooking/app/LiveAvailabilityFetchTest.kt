package com.quickbooking.app

import com.quickbooking.app.data.model.Availability
import com.quickbooking.app.data.model.ClassAvailability
import com.quickbooking.app.data.model.TrainSearchForm
import com.quickbooking.app.data.remote.AvailabilityCategory
import com.quickbooking.app.data.remote.AvailabilityParser
import com.quickbooking.app.data.remote.SearchResult
import com.quickbooking.app.data.remote.TrainRepository
import com.quickbooking.app.data.remote.TrainSearchApi
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Regression coverage for the LNL -> TNA nearby-station bug:
 *  - 22731 runs LNL -> CSMT; the train-list cache omits 3A while IRCTC shows AVL 27.
 *  - 22943 runs LNL -> KYN; the train-list cache omits SL/2A while IRCTC shows
 *    AVL 84# / AVL 16#.
 * Uncached classes must become "Check" and be resolved through fetchAvailability
 * with each train's OWN from/to (never the searched TNA), and '#' statuses must
 * parse to exact counts/fares.
 */
class LiveAvailabilityFetchTest {

    private val live22731 = """
    {
      "data": {
        "errorCode": 0,
        "errorMessage": null,
        "enqClass": "3A",
        "from": "LNL",
        "to": "CSMT",
        "quota": "TQ",
        "fareInfo": {
          "totalFare": 1170.0,
          "baseFare": 728.0,
          "tatkalFare": 300.0
        },
        "avlDayList": [
          {
            "availablityDate": "10-12-2026",
            "availablityStatus": "AVAILABLE-27",
            "availabilityDisplayName": "AVL 27",
            "predictionDisplayName": "Available",
            "confirmTktStatus": "Confirm",
            "enableBookButton": true
          }
        ]
      }
    }
    """.trimIndent()

    private val live22943Sl = """
    {
      "data": {
        "errorCode": 0,
        "errorMessage": null,
        "fareInfo": { "totalFare": 440.0 },
        "avlDayList": [
          {
            "availablityDate": "10-12-2026",
            "availablityStatus": "AVAILABLE-84#",
            "availabilityDisplayName": "AVL 84",
            "predictionDisplayName": "Available"
          }
        ]
      }
    }
    """.trimIndent()

    private val liveNotAvailable = """
    {
      "data": {
        "errorCode": 0,
        "errorMessage": null,
        "fareInfo": { "totalFare": 0.0 },
        "avlDayList": [
          {
            "availablityDate": "10-12-2026",
            "availablityStatus": "NOT AVAILABLE",
            "availabilityDisplayName": "Not Available"
          }
        ]
      }
    }
    """.trimIndent()

    private val live11302_3e = """
    {
      "data": {
        "errorCode": 0,
        "errorMessage": null,
        "enqClass": "3E",
        "from": "LNL",
        "to": "CSMT",
        "quota": "TQ",
        "fareInfo": { "totalFare": 1065.0 },
        "avlDayList": [
          {
            "availablityDate": "10-12-2026",
            "availablityStatus": "AVAILABLE-0001",
            "availabilityDisplayName": "AVL 1",
            "predictionDisplayName": "Available",
            "confirmTktStatus": "Confirm"
          }
        ]
      }
    }
    """.trimIndent()

    private fun form(travelClass: String = "3A") = TrainSearchForm(
        from = "LNL",
        to = "TNA",
        date = "10-12-2026",
        travelClass = travelClass,
        quota = "TATKAL (TQ)"
    )

    @Test
    fun parserTreatsHashSuffixAsFootnoteAndKeepsExactSeatCount() {
        val hash84 = AvailabilityParser.parse("AVAILABLE-84#", "AVL 84#")
        assertEquals(AvailabilityCategory.AVAILABLE, hash84.category)
        assertEquals(84, hash84.availableCount)
        assertEquals("AVL 84", hash84.display)

        val hash93 = AvailabilityParser.parse("AVAILABLE-93#")
        assertEquals(93, hash93.availableCount)
        assertEquals("AVL 93", hash93.display)

        val padded = AvailabilityParser.parse("AVAILABLE-0027", "AVL 27")
        assertEquals(27, padded.availableCount)
        assertEquals("AVL 27", padded.display)

        val na = AvailabilityParser.parse("NOT AVAILABLE", "Not Available")
        assertEquals(AvailabilityCategory.NOT_AVAILABLE, na.category)
        assertNull(na.availableCount)
    }

    @Test
    fun parserTreatsLeadingZeroSeatCountsAsAvailableNotNotAvailable() {
        // 11302 3E TQ returned AVAILABLE-0001 / AVL 0001 while the cached entry
        // said Not Available. Leading zeros must never flip the category.
        val one = AvailabilityParser.parse("AVAILABLE-0001", "AVL 0001")
        assertEquals(AvailabilityCategory.AVAILABLE, one.category)
        assertEquals(1, one.availableCount)
        assertEquals("AVL 1", one.display)

        val eight = AvailabilityParser.parse("AVAILABLE-0008", "AVL 0008")
        assertEquals(AvailabilityCategory.AVAILABLE, eight.category)
        assertEquals(8, eight.availableCount)
        assertEquals("AVL 8", eight.display)

        val eleven = AvailabilityParser.parse("AVAILABLE-0011", "AVL 0011")
        assertEquals(AvailabilityCategory.AVAILABLE, eleven.category)
        assertEquals(11, eleven.availableCount)
        assertEquals("AVL 11", eleven.display)

        // No display text: the generic AVL label already drops the zero padding.
        val rawOnly = AvailabilityParser.parse("AVAILABLE-0001")
        assertEquals(1, rawOnly.availableCount)
        assertEquals("AVL 1", rawOnly.display)
    }

    @Test
    fun parses11302E3LeadingZeroLiveResponseWithExactFare() {
        val avl1 = TrainSearchApi().parseLiveAvailability(live11302_3e, "10-12-2026", "3E")
        assertNotNull(avl1)
        assertEquals("3E", avl1!!.travelClass)
        assertEquals("AVL 1", avl1.status)
        assertEquals(1, avl1.availableCount)
        assertEquals("₹1065", avl1.fare)
        assertEquals("Available", avl1.prediction)
        assertFalse(avl1.needsLiveCheck)
        assertFalse(avl1.revalidate)
    }

    @Test
    fun parsesLiveFetchAvailabilityResponseWithExactStatusAndFare() {
        val api = TrainSearchApi()
        val avl27 = api.parseLiveAvailability(live22731, "10-12-2026", "3A")
        assertNotNull(avl27)
        assertEquals("3A", avl27!!.travelClass)
        assertEquals("AVL 27", avl27.status)
        assertEquals(27, avl27.availableCount)
        assertEquals("₹1170", avl27.fare)
        assertEquals("Available", avl27.prediction)
        assertFalse(avl27.needsLiveCheck)

        val avl84 = api.parseLiveAvailability(live22943Sl, "10-12-2026", "SL")
        assertNotNull(avl84)
        assertEquals("AVL 84", avl84!!.status)
        assertEquals(84, avl84.availableCount)
        assertEquals("₹440", avl84.fare)

        val na = api.parseLiveAvailability(liveNotAvailable, "10-12-2026", "3A")
        assertNotNull(na)
        assertEquals("Not Available", na!!.status)
        assertNull(na.availableCount)
        assertFalse(na.needsLiveCheck)
    }

    @Test
    fun liveParserRequiresTheRequestedDateAndRejectsApiErrors() {
        val api = TrainSearchApi()
        assertNull(api.parseLiveAvailability(live22731, "11-12-2026", "3A"))
        assertNull(
            api.parseLiveAvailability(
                """{"data":{"errorCode":7,"errorMessage":"Class not exist","avlDayList":[]}}""",
                "10-12-2026",
                "3A"
            )
        )
    }

    @Test
    fun parsedNearbyTrainsKeepTheirOwnRouteAndMarkMissingClassesForLiveCheck() {
        val searchJson = """
        {
          "data": {
            "trainList": [
              {
                "trainNumber": "22731",
                "trainName": "MUMBAI SF EXP",
                "fromStnCode": "LNL",
                "toStnCode": "CSMT",
                "avlClassesSorted": ["SL", "3A"],
                "availabilityCacheForQuota": {
                  "SL": {
                    "availability": "AVAILABLE-11",
                    "availabilityDisplayName": "AVL 11",
                    "fare": "440",
                    "quota": "TQ"
                  },
                  "3A": {
                    "availability": "N/A",
                    "availabilityDisplayName": "",
                    "fare": "0",
                    "quota": "TQ"
                  }
                }
              },
              {
                "trainNumber": "22943",
                "trainName": "DAUND INDORE EXP",
                "fromStnCode": "LNL",
                "toStnCode": "KYN",
                "avlClassesSorted": ["SL", "2A"],
                "availabilityCacheForQuota": {
                  "3A": {
                    "availability": "AVAILABLE-93#",
                    "availabilityDisplayName": "AVL 93",
                    "fare": "1170",
                    "quota": "TQ"
                  }
                }
              }
            ]
          }
        }
        """.trimIndent()

        val trains = TrainSearchApi().parseConfirmtkt(searchJson, "TQ")
        val mumbai = trains.first { it.trainNumber == "22731" }
        assertEquals("LNL", mumbai.fromCode)
        assertEquals("CSMT", mumbai.toCode)
        val mumbai3a = mumbai.classes.first { it.travelClass == "3A" }
        assertEquals("Check", mumbai3a.status)
        assertTrue(mumbai3a.needsLiveCheck)

        val daund = trains.first { it.trainNumber == "22943" }
        assertEquals("LNL", daund.fromCode)
        assertEquals("KYN", daund.toCode)
        // SL/2A are absent from the cache; 3A is present but not in the class list
        // source order, so it is still parsed with the exact # count.
        assertEquals("Check", daund.classes.first { it.travelClass == "SL" }.status)
        assertEquals("Check", daund.classes.first { it.travelClass == "2A" }.status)
        val stray3a = daund.classes.first { it.travelClass == "3A" }
        assertEquals("AVL 93", stray3a.status)
        assertEquals(93, stray3a.availableCount)
    }

    @Test
    fun parsedCachedNotAvailableIsMarkedForAutomaticLiveRevalidation() {
        val searchJson = """
        {
          "data": {
            "trainList": [
              {
                "trainNumber": "11302",
                "trainName": "UDYAN EXP",
                "fromStnCode": "LNL",
                "toStnCode": "CSMT",
                "avlClassesSorted": ["SL", "3E"],
                "availabilityCacheForQuota": {
                  "3E": {
                    "availability": "NOT AVAILABLE#",
                    "availabilityDisplayName": "Not Available",
                    "prediction": "No More Booking",
                    "fare": "1065",
                    "quota": "TQ"
                  },
                  "SL": {
                    "availability": "AVAILABLE-0011",
                    "availabilityDisplayName": "AVL 11",
                    "fare": "410",
                    "quota": "TQ"
                  }
                }
              }
            ]
          }
        }
        """.trimIndent()

        val train = TrainSearchApi().parseConfirmtkt(searchJson, "TQ").single()
        val threeE = train.classes.first { it.travelClass == "3E" }
        assertEquals("Not Available", threeE.status)
        assertNull(threeE.availableCount)
        assertFalse(threeE.needsLiveCheck)
        assertTrue(threeE.revalidate)
        assertEquals("₹1065", threeE.fare)

        val sl = train.classes.first { it.travelClass == "SL" }
        assertEquals("AVL 11", sl.status)
        assertFalse(sl.revalidate)
    }

    @Test
    fun liveEndpointMatchesReferenceUrlAndParameters() {
        val url = TrainSearchApi.buildLiveAvailabilityUrl(
            trainNumber = "22731",
            fromStationCode = "LNL",
            toStationCode = "CSMT",
            dateDdMmYyyy = "10-12-2026",
            travelClass = "3a",
            quota = "TATKAL (TQ)",
            cacheBusterMs = 1765300000000L
        )
        assertTrue(url.startsWith("https://cttrainsapi.confirmtkt.com/api/v1/availability/fetchAvailability?trainNo=22731"))
        assertTrue(url.contains("&sourceStationCode=LNL"))
        assertTrue(url.contains("&destinationStationCode=CSMT"))
        assertTrue(url.contains("&dateOfJourney=10-12-2026"))
        assertTrue(url.contains("&travelClass=3A"))
        assertTrue(url.contains("&quota=TQ"))
        assertTrue(url.contains("&_qb=1765300000000"))
    }

    @Test
    fun repositoryFetchesUncachedClassesUsingEachTrainsOwnStations() = runBlocking {
        val api = FakeTrainSearchApi(
            trains = listOf(
                Availability(
                    trainNumber = "22731",
                    trainName = "MUMBAI SF EXP",
                    fromCode = "LNL",
                    toCode = "CSMT",
                    classes = listOf(
                        ClassAvailability("3A", "Check", needsLiveCheck = true)
                    )
                ),
                Availability(
                    trainNumber = "22943",
                    trainName = "DAUND INDORE EXP",
                    fromCode = "LNL",
                    toCode = "KYN",
                    classes = listOf(
                        ClassAvailability("SL", "Check", needsLiveCheck = true),
                        ClassAvailability("2A", "Check", needsLiveCheck = true)
                    )
                )
            ),
            liveAnswer = { trainNo, _, _, cls, _ ->
                when (trainNo to cls) {
                    "22731" to "3A" -> ClassAvailability("3A", "AVL 27", "₹1170", "Available", 27)
                    "22943" to "SL" -> ClassAvailability("SL", "AVL 84", "₹440", "Available", 84)
                    "22943" to "2A" -> ClassAvailability("2A", "AVL 16", "₹1610", "Available", 16)
                    else -> null
                }
            }
        )
        val result = TrainRepository(api).search(form()) as SearchResult.Success

        val mumbai = result.trains.first { it.trainNumber == "22731" }
        val mumbai3a = mumbai.classes.first { it.travelClass == "3A" }
        assertEquals("AVL 27", mumbai3a.status)
        assertEquals(27, mumbai3a.availableCount)
        assertEquals("₹1170", mumbai3a.fare)
        assertFalse(mumbai3a.needsLiveCheck)

        val daund = result.trains.first { it.trainNumber == "22943" }
        assertEquals("AVL 84", daund.classes.first { it.travelClass == "SL" }.status)
        assertEquals("AVL 16", daund.classes.first { it.travelClass == "2A" }.status)

        assertEquals(3, api.calls.size)
        val mumbaiCall = api.calls.first { it.trainNumber == "22731" }
        assertEquals("LNL", mumbaiCall.from)
        assertEquals("CSMT", mumbaiCall.to)
        assertEquals("3A", mumbaiCall.travelClass)
        assertEquals("TQ", mumbaiCall.quota)

        val daundSlCall = api.calls.first { it.trainNumber == "22943" && it.travelClass == "SL" }
        assertEquals("LNL", daundSlCall.from)
        assertEquals("KYN", daundSlCall.to)
        val daund2aCall = api.calls.first { it.trainNumber == "22943" && it.travelClass == "2A" }
        assertEquals("LNL", daund2aCall.from)
        assertEquals("KYN", daund2aCall.to)

        // The user's searched destination must never be sent for a train that
        // does not stop there.
        assertTrue(api.calls.none { it.to == "TNA" })
    }

    @Test
    fun failedLiveCheckLeavesClassAsCheckNotNotAvailable() = runBlocking {
        val api = FakeTrainSearchApi(
            trains = listOf(
                Availability(
                    trainNumber = "22731",
                    fromCode = "LNL",
                    toCode = "CSMT",
                    classes = listOf(ClassAvailability("3A", "Check", needsLiveCheck = true))
                )
            ),
            liveAnswer = { _, _, _, _, _ -> null }
        )
        val result = TrainRepository(api).search(form()) as SearchResult.Success
        val cls = result.trains[0].classes[0]
        assertEquals("Check", cls.status)
        assertNull(cls.availableCount)
        assertTrue(cls.needsLiveCheck)
        assertEquals("", cls.fare)
        assertEquals(1, api.calls.size)
    }

    @Test
    fun cachedNotAvailableIsCorrectedByAutomaticLiveRevalidation() = runBlocking {
        // Reproduces 11302 3E TQ: cached NOT AVAILABLE#, IRCTC AVAILABLE-0001.
        val api = FakeTrainSearchApi(
            trains = listOf(
                Availability(
                    trainNumber = "11302",
                    fromCode = "LNL",
                    toCode = "CSMT",
                    classes = listOf(
                        ClassAvailability("3E", "Not Available", "₹1065", "No More Booking", null, false, true)
                    )
                )
            ),
            liveAnswer = { _, _, _, _, _ ->
                ClassAvailability("3E", "AVL 1", "₹1065", "Available", 1)
            }
        )
        val result = TrainRepository(api).search(form()) as SearchResult.Success
        val cls = result.trains[0].classes[0]
        assertEquals("AVL 1", cls.status)
        assertEquals(1, cls.availableCount)
        assertEquals("₹1065", cls.fare)
        assertFalse(cls.needsLiveCheck)
        assertFalse(cls.revalidate)
        assertEquals(1, api.calls.size)
        assertEquals("LNL", api.calls[0].from)
        assertEquals("CSMT", api.calls[0].to)
        assertEquals("TQ", api.calls[0].quota)
    }

    @Test
    fun failedRevalidationKeepsCachedNotAvailable() = runBlocking {
        val api = FakeTrainSearchApi(
            trains = listOf(
                Availability(
                    trainNumber = "11302",
                    fromCode = "LNL",
                    toCode = "CSMT",
                    classes = listOf(
                        ClassAvailability("3E", "Not Available", "₹1065", "No More Booking", null, false, true)
                    )
                )
            ),
            liveAnswer = { _, _, _, _, _ -> null }
        )
        val result = TrainRepository(api).search(form()) as SearchResult.Success
        val cls = result.trains[0].classes[0]
        assertEquals("Not Available", cls.status)
        assertNull(cls.availableCount)
        assertEquals("₹1065", cls.fare)
        assertTrue(cls.revalidate)
        assertEquals(1, api.calls.size)
    }

    @Test
    fun classCardRefreshUsesTrainsOwnRouteForLiveFetch() = runBlocking {
        val api = FakeTrainSearchApi(
            trains = emptyList(),
            liveAnswer = { _, _, _, _, _ ->
                ClassAvailability("3E", "AVL 1", "₹1065", "Available", 1)
            }
        )
        val train = Availability(
            trainNumber = "11302",
            fromCode = "LNL",
            toCode = "CSMT",
            classes = listOf(ClassAvailability("3E", "Not Available", "₹1065", "No More Booking"))
        )
        val live = TrainRepository(api).refreshClassAvailability(
            train = train,
            cls = train.classes.single(),
            dateOfJourney = "10-12-2026",
            quota = "TATKAL (TQ)"
        )
        assertNotNull(live)
        assertEquals("AVL 1", live!!.status)
        assertEquals(1, live.availableCount)
        assertEquals("₹1065", live.fare)
        assertEquals(1, api.calls.size)
        val call = api.calls.single()
        assertEquals("11302", call.trainNumber)
        assertEquals("LNL", call.from)
        assertEquals("CSMT", call.to)
        assertEquals("3E", call.travelClass)
        assertEquals("TQ", call.quota)
        assertEquals("10-12-2026", call.date)
    }

    @Test
    fun refreshAllForcesLiveFetchForAlreadyAvailableClasses() = runBlocking {
        val api = FakeTrainSearchApi(
            trains = listOf(
                Availability(
                    trainNumber = "11302",
                    fromCode = "LNL",
                    toCode = "CSMT",
                    classes = listOf(
                        ClassAvailability("SL", "AVL 11", "₹410", "Available", 11),
                        ClassAvailability("3E", "Not Available", "₹1065", "No More Booking")
                    )
                )
            ),
            liveAnswer = { _, _, _, cls, _ ->
                when (cls) {
                    "SL" -> ClassAvailability("SL", "AVL 11", "₹410", "Available", 11)
                    "3E" -> ClassAvailability("3E", "AVL 1", "₹1065", "Available", 1)
                    else -> null
                }
            }
        )
        val result = TrainRepository(api).refreshAll(form("3E")) as SearchResult.Success
        assertEquals(2, api.calls.size)
        val classes = result.trains[0].classes.associateBy { it.travelClass }
        assertEquals("AVL 11", classes.getValue("SL").status)
        assertEquals("AVL 1", classes.getValue("3E").status)
        assertEquals(1, classes.getValue("3E").availableCount)
    }

    private class FakeTrainSearchApi(
        private val trains: List<Availability>,
        private val liveAnswer: (String, String, String, String, String) -> ClassAvailability?
    ) : TrainSearchApi() {
        data class Call(
            val trainNumber: String,
            val from: String,
            val to: String,
            val travelClass: String,
            val quota: String,
            val date: String
        )

        val calls = CopyOnWriteArrayList<Call>()

        override suspend fun searchAvailability(
            sourceStationCode: String,
            destinationStationCode: String,
            dateOfJourney: String,
            quota: String
        ): List<Availability> = trains

        override suspend fun fetchClassAvailability(
            trainNumber: String,
            fromStationCode: String,
            toStationCode: String,
            dateOfJourney: String,
            travelClass: String,
            quota: String
        ): ClassAvailability? {
            calls += Call(
                trainNumber = trainNumber,
                from = fromStationCode,
                to = toStationCode,
                travelClass = travelClass,
                quota = quota,
                date = dateOfJourney
            )
            return liveAnswer(trainNumber, fromStationCode, toStationCode, travelClass, quota)
        }
    }
}
