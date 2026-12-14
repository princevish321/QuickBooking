package com.quickbooking.app

import com.quickbooking.app.data.model.TrainSearchForm
import com.quickbooking.app.data.remote.AvailabilityCategory
import com.quickbooking.app.data.remote.AvailabilityParser
import com.quickbooking.app.data.remote.SearchResult
import com.quickbooking.app.data.remote.TrainRepository
import com.quickbooking.app.data.remote.TrainSearchApi
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class LiveTrainSearchTest {

    @Test
    fun extractsBareAndFormattedStationCodesAndNormalizesDate() {
        val repo = TrainRepository()
        assertEquals("NDLS", repo.extractStationCode("NDLS"))
        assertEquals("CNB", repo.extractStationCode(" cnb "))
        assertEquals("TNA", repo.extractStationCode("THANE - TNA"))
        assertEquals("CSMT", repo.extractStationCode("CHHATRAPATI SHIVAJI TERMINUS (CSMT)"))

        assertEquals("15-12-2026", Validation.normalizeDateForApi("2026-12-15"))
        assertEquals("15-12-2026", Validation.normalizeDateForApi("15/12/2026"))
        assertEquals("15-12-2026", Validation.normalizeDateForApi("15-12-2026"))
    }

    @Test
    fun parsesRealConfirmtktLiveSchemaIncludingQuotaCacheAndDurations() {
        val sampleJson = """
        {
          "data": {
            "trainList": [
              {
                "trainNumber": "12004",
                "trainName": "LJN SWRN SHTBDI",
                "fromStnCode": "NDLS",
                "fromStnName": "New Delhi",
                "toStnCode": "CNB",
                "toStnName": "Kanpur Central",
                "departureTime": "06:10",
                "arrivalTime": "11:25",
                "duration": 315,
                "runningDays": "1111111",
                "avlClassesSorted": ["CC", "EC"],
                "allowedQuotas": ["GN", "TQ"],
                "availabilityCache": {
                  "CC": {
                    "availability": "AVAILABLE-0042",
                    "availabilityDisplayName": "AVL 42",
                    "fare": "1095",
                    "predictionDisplayName": "Available"
                  }
                },
                "availabilityCacheForQuota": {
                  "CC": {
                    "availability": "RLWL14/WL9",
                    "availabilityDisplayName": "WL 9",
                    "fare": "1355",
                    "predictionDisplayName": "68% Chance"
                  },
                  "EC": {
                    "availability": "NOT AVAILABLE",
                    "availabilityDisplayName": "Not Available",
                    "fare": "0",
                    "prediction": "No More Booking"
                  }
                }
              }
            ]
          }
        }
        """.trimIndent()

        val api = TrainSearchApi()
        val tqResults = api.parseConfirmtkt(sampleJson, "TQ")
        assertEquals(1, tqResults.size)
        val train = tqResults[0]
        assertEquals("12004", train.trainNumber)
        assertEquals("LJN SWRN SHTBDI", train.trainName)
        assertEquals("06:10", train.departureTime)
        assertEquals("11:25", train.arrivalTime)
        assertEquals("5h 15m", train.duration)
        assertEquals(2, train.classes.size)
        assertEquals("CC", train.classes[0].travelClass)
        assertEquals("WL 9", train.classes[0].status)
        assertEquals("₹1355", train.classes[0].fare)
        assertEquals("68% Chance", train.classes[0].prediction)

        val gnResults = api.parseConfirmtkt(sampleJson, "GN")
        assertEquals("AVL 42", gnResults[0].classes[0].status)
        assertEquals("₹1095", gnResults[0].classes[0].fare)
    }

    @Test
    fun repositoryPropagatesRealErrorWithoutFakeTrains() = runTest {
        val failingApi = object : TrainSearchApi() {
            override suspend fun searchAvailability(
                sourceStationCode: String,
                destinationStationCode: String,
                dateOfJourney: String,
                quota: String
            ) = throw IOException("Network timeout")
        }
        val repo = TrainRepository(failingApi)
        val tomorrow = Validation.formatDate(LocalDate.now().plusDays(1))
        val res = repo.search(TrainSearchForm(from = "NDLS", to = "CNB", date = tomorrow, quota = "TATKAL (TQ)"))
        assertTrue(res is SearchResult.Error)
        // Typed contract (master audit): raw exception text ("Network
        // timeout") must NOT reach the UI — it is classified and replaced
        // with userMessage. Kind + canonical message are the contract now.
        val err = res as SearchResult.Error
        assertEquals(
            com.quickbooking.app.data.remote.TrainApiErrorKind.NETWORK_FAILURE,
            err.kind
        )
        assertTrue(err.message.contains("Unable to connect"))
    }

    @Test
    fun parsesAvailabilityCategoriesCorrectly() {
        assertEquals(AvailabilityCategory.AVAILABLE, AvailabilityParser.parse("AVAILABLE-0042").category)
        assertEquals(AvailabilityCategory.RAC, AvailabilityParser.parse("RAC 18/RAC 12").category)
        assertEquals(AvailabilityCategory.WAITLIST, AvailabilityParser.parse("GNWL 40/WL 18").category)
        assertEquals(AvailabilityCategory.NOT_AVAILABLE, AvailabilityParser.parse("REGRET").category)
        assertEquals(AvailabilityCategory.NOT_AVAILABLE, AvailabilityParser.parse("NOT AVAILABLE").category)
    }
}
