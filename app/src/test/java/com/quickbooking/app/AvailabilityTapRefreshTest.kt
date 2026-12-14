package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.Availability
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.ClassAvailability
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.TrainSearchForm
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.remote.SearchResult
import com.quickbooking.app.data.remote.TrainRepository
import com.quickbooking.app.data.remote.TrainSearchApi
import com.quickbooking.app.ui.availability.AvailabilityViewModel
import com.quickbooking.app.ui.availability.availabilityClassKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

private class TapTestCipher : TextCipher {
    override fun encrypt(plainText: String): String =
        Base64.getEncoder().encodeToString(plainText.toByteArray(Charsets.UTF_8))

    override fun decrypt(cipherText: String): String =
        String(Base64.getDecoder().decode(cipherText), Charsets.UTF_8)
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AvailabilityTapRefreshTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Dynamic future date: a hardcoded calendar date silently expires
    // (past-date validation empties results), which broke this suite.
    private val journeyDate: String =
        com.quickbooking.app.domain.Validation.formatDate(java.time.LocalDate.now().plusDays(5))

    private fun profile() = BookingProfile(
        id = "profile-tq",
        name = "LNL TQ",
        journey = Journey(
            fromCode = "LNL",
            fromName = "LONAVALA",
            toCode = "TNA",
            toName = "THANE",
            date = journeyDate,
            travelClass = "3E",
            quota = "TATKAL (TQ)"
        )
    )

    private fun udyanClass(status: String = "Not Available") = ClassAvailability(
        travelClass = "3E",
        status = status,
        fare = "₹1065",
        prediction = "No More Booking"
    )

    private fun udyanTrain(cls: ClassAvailability = udyanClass()) = Availability(
        trainNumber = "11302",
        trainName = "UDYAN EXP",
        fromCode = "LNL",
        toCode = "CSMT",
        classes = listOf(cls)
    )

    @Test
    fun tappingCachedNotAvailableCardForcesFreshLiveFetchAndUpdatesCard() = runTest(testDispatcher) {
        val train = udyanTrain()
        val repo = TapFakeRepository(listOf(train))
        val store = ProfileStore(InMemoryBlobStore(), TapTestCipher(), testDispatcher)
        store.upsert(profile())

        val vm = AvailabilityViewModel("profile-tq", store, repo)
        advanceUntilIdle()

        val cached = vm.state.value.results.single().classes.single()
        assertEquals("Not Available", cached.status)
        assertTrue(repo.refreshCalls.isEmpty())

        repo.liveResult = ClassAvailability(
            travelClass = "3E",
            status = "AVL 1",
            fare = "₹1065",
            prediction = "Available",
            availableCount = 1
        )
        vm.refreshClass(train, cached)
        assertTrue(
            "card must show its own loading state immediately",
            availabilityClassKey(train, cached) in vm.state.value.refreshingClassKeys
        )
        advanceUntilIdle()

        val refreshed = vm.state.value.results.single().classes.single()
        assertEquals("AVL 1", refreshed.status)
        assertEquals(1, refreshed.availableCount)
        assertEquals("₹1065", refreshed.fare)
        assertFalse(refreshed.needsLiveCheck)
        assertFalse(refreshed.revalidate)
        assertTrue(vm.state.value.refreshingClassKeys.isEmpty())

        // The tap must use the train's own LNL -> CSMT route, never searched TNA.
        assertEquals(1, repo.refreshCalls.size)
        val call = repo.refreshCalls.single()
        assertEquals("11302", call.trainNumber)
        assertEquals("LNL", call.from)
        assertEquals("CSMT", call.to)
        assertEquals("3E", call.travelClass)
        assertEquals("TQ", quotaCode(call.quota))
        assertEquals(journeyDate, call.date)
    }

    @Test
    fun refreshIconClearsResultsAndForcesLiveRefreshEvenForAvailableCards() = runTest(testDispatcher) {
        val initial = udyanTrain(udyanClass("Not Available"))
        val repo = TapFakeRepository(listOf(initial))
        val store = ProfileStore(InMemoryBlobStore(), TapTestCipher(), testDispatcher)
        store.upsert(profile())

        val vm = AvailabilityViewModel("profile-tq", store, repo)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.results.size)

        val gate = CompletableDeferred<Unit>()
        repo.refreshGate = gate
        repo.refreshAllResult = listOf(
            udyanTrain(
                ClassAvailability("3E", "AVL 1", "₹1065", "Available", 1)
            )
        )

        vm.refreshAll()
        advanceUntilIdle()

        assertEquals(1, repo.refreshAllCalls)
        assertTrue("refresh must drop the cached result set", vm.state.value.results.isEmpty())
        assertTrue(vm.state.value.loading)

        gate.complete(Unit)
        advanceUntilIdle()

        val refreshed = vm.state.value.results.single().classes.single()
        assertEquals("AVL 1", refreshed.status)
        assertEquals(1, refreshed.availableCount)
        assertFalse(vm.state.value.loading)
    }

    private data class RefreshCall(
        val trainNumber: String,
        val from: String,
        val to: String,
        val travelClass: String,
        val quota: String,
        val date: String
    )

    private class TapFakeRepository(
        private val trains: List<Availability>
    ) : TrainRepository(TrainSearchApi()) {
        var liveResult: ClassAvailability? = null
        var refreshAllResult: List<Availability> = trains
        var refreshGate: CompletableDeferred<Unit>? = null
        var refreshAllCalls = 0
        val refreshCalls = CopyOnWriteArrayList<RefreshCall>()

        override suspend fun search(form: TrainSearchForm): SearchResult =
            SearchResult.Success(trains)

        override suspend fun refreshAll(form: TrainSearchForm): SearchResult {
            refreshAllCalls++
            refreshGate?.await()
            return SearchResult.Success(refreshAllResult)
        }

        override suspend fun refreshClassAvailability(
            train: Availability,
            cls: ClassAvailability,
            dateOfJourney: String,
            quota: String
        ): ClassAvailability? {
            refreshCalls += RefreshCall(
                trainNumber = train.trainNumber,
                from = train.fromCode,
                to = train.toCode,
                travelClass = cls.travelClass,
                quota = quota,
                date = dateOfJourney
            )
            return liveResult
        }
    }
}
