package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.Availability
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.ClassAvailability
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.TrainSelection
import com.quickbooking.app.data.remote.DohAnswers
import com.quickbooking.app.data.remote.SearchResult
import com.quickbooking.app.data.remote.TrainApiErrorClassifier
import com.quickbooking.app.data.remote.TrainApiErrorKind
import com.quickbooking.app.data.remote.TrainRepository
import com.quickbooking.app.data.remote.TrainSearchApi
import com.quickbooking.app.data.remote.TrainSearchRetryPolicy
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.availability.AvailabilityViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Base64

/**
 * Emergency live-train-search regression suite (master audit, 2026-12-11):
 * typed HTTP/DNS classifications, bounded retry policy, DoH answer parsing,
 * VM error-vs-empty state separation, PT provenance (D1), pair-wise
 * TrainSelection identity + boarding remap (D2/D4).
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MasterAuditTrainSearchTest {

    private val testDispatcher = StandardTestDispatcher()

    private class Cipher : TextCipher {
        override fun encrypt(plainText: String): String =
            Base64.getEncoder().encodeToString(plainText.toByteArray(Charsets.UTF_8))
        override fun decrypt(cipherText: String): String =
            String(Base64.getDecoder().decode(cipherText), Charsets.UTF_8)
    }

    private class FakeRepo(var result: SearchResult) : TrainRepository(TrainSearchApi()) {
        override suspend fun search(
            form: com.quickbooking.app.data.model.TrainSearchForm
        ): SearchResult = result

        override suspend fun refreshAll(
            form: com.quickbooking.app.data.model.TrainSearchForm
        ): SearchResult = result
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ---- HTTP classification (401/403/404/408/429/500) ----

    @Test
    fun httpCodesClassifyToDistinctKinds() {
        assertEquals(TrainApiErrorKind.UNAUTHORIZED, TrainApiErrorClassifier.fromHttpCode(401).kind)
        assertEquals(TrainApiErrorKind.FORBIDDEN, TrainApiErrorClassifier.fromHttpCode(403).kind)
        assertEquals(TrainApiErrorKind.INVALID_RESPONSE, TrainApiErrorClassifier.fromHttpCode(404).kind)
        assertEquals(TrainApiErrorKind.TIMEOUT, TrainApiErrorClassifier.fromHttpCode(408).kind)
        assertEquals(TrainApiErrorKind.RATE_LIMITED, TrainApiErrorClassifier.fromHttpCode(429).kind)
        assertEquals(TrainApiErrorKind.SERVER_ERROR, TrainApiErrorClassifier.fromHttpCode(500).kind)
        assertEquals(TrainApiErrorKind.SERVER_ERROR, TrainApiErrorClassifier.fromHttpCode(503).kind)
        assertEquals(401, TrainApiErrorClassifier.fromHttpCode(401).httpCode)
    }

    @Test
    fun retryAfterParsingSecondsDateAndClamp() {
        assertEquals(3000L, TrainApiErrorClassifier.parseRetryAfterMs("3", 0L))
        assertEquals(120_000L, TrainApiErrorClassifier.parseRetryAfterMs("999", 0L))
        assertEquals(null, TrainApiErrorClassifier.parseRetryAfterMs(null, 0L))
        assertEquals(null, TrainApiErrorClassifier.parseRetryAfterMs("garbage", 0L))
        val ex = TrainApiErrorClassifier.fromHttpCode(429, retryAfterHeader = "2")
        assertEquals(TrainApiErrorKind.RATE_LIMITED, ex.kind)
        assertEquals(2000L, ex.retryAfterMs)
    }

    // ---- Throwable classification (DNS / timeout / network) ----

    @Test
    fun transportThrowablesClassifyByCauseChain() {
        assertEquals(
            TrainApiErrorKind.DNS_FAILURE,
            TrainApiErrorClassifier.fromThrowable(
                UnknownHostException("ixigotrainsapi.confirmtkt.com")
            ).kind
        )
        assertEquals(
            TrainApiErrorKind.DNS_FAILURE,
            TrainApiErrorClassifier.fromThrowable(
                RuntimeException("wrapped", UnknownHostException("x"))
            ).kind
        )
        assertEquals(
            TrainApiErrorKind.TIMEOUT,
            TrainApiErrorClassifier.fromThrowable(SocketTimeoutException("read timed out")).kind
        )
        assertEquals(
            TrainApiErrorKind.NETWORK_FAILURE,
            TrainApiErrorClassifier.fromThrowable(ConnectException("connection refused")).kind
        )
    }

    // ---- Bounded retry policy ----

    @Test
    fun retryPolicyBoundedExponentialAndKindAware() {
        // Transient: 600 -> 1200 -> stop (max 3 attempts total).
        assertEquals(600L, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.DNS_FAILURE, 1))
        assertEquals(1200L, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.DNS_FAILURE, 2))
        assertEquals(null, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.DNS_FAILURE, 3))
        assertEquals(600L, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.TIMEOUT, 1))
        assertEquals(600L, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.SERVER_ERROR, 1))
        // Never retry auth/invalid.
        assertEquals(null, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.UNAUTHORIZED, 1))
        assertEquals(null, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.FORBIDDEN, 1))
        assertEquals(null, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.INVALID_RESPONSE, 1))
        // 429: honour short server-directed waits only, never unbounded.
        assertEquals(3000L, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.RATE_LIMITED, 1, 3000L))
        assertEquals(null, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.RATE_LIMITED, 1, 30_000L))
        assertEquals(null, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.RATE_LIMITED, 1, null))
        assertEquals(null, TrainSearchRetryPolicy.nextDelayMs(TrainApiErrorKind.RATE_LIMITED, 3, 1000L))
    }

    // ---- DoH answer parsing (no network) ----

    @Test
    fun dohAnswersParseAAndAaaaSkippingCname() {
        val body = """
            {"Status":0,"Answer":[
              {"name":"ixigotrainsapi.confirmtkt.com.","type":5,"TTL":440,
               "data":"ixigotrainsapi.confirmtkt.com.cdn.cloudflare.net."},
              {"name":"ixigotrainsapi.confirmtkt.com.cdn.cloudflare.net.","type":1,"TTL":300,"data":"104.18.2.192"},
              {"name":"ixigotrainsapi.confirmtkt.com.cdn.cloudflare.net.","type":28,"TTL":300,"data":"2606:4700::6810:85c0"}
            ]}
        """.trimIndent()
        val parsed = DohAnswers.parse(body)
        assertEquals(2, parsed.size)
        assertEquals("104.18.2.192", parsed[0].data)
        assertEquals(300, parsed[0].ttlSeconds)
        assertEquals("2606:4700::6810:85c0", parsed[1].data)
        assertTrue(DohAnswers.parse("not json").isEmpty())
        assertTrue(DohAnswers.parse("""{"Status":3}""").isEmpty())
        assertTrue(DohAnswers.parse("""{"Answer":[{"type":1,"data":"evil.example.com"}]}""").isEmpty())
    }

    // ---- VM state machine: error is never an empty success ----

    private fun profile(): BookingProfile {
        val date = Validation.formatDate(java.time.LocalDate.now().plusDays(5))
        return BookingProfile(
            id = "p-train",
            name = "Train Test",
            journey = Journey(
                fromCode = "LNL", fromName = "LONAVALA",
                toCode = "TNA", toName = "THANE",
                date = date, travelClass = "SL", quota = "GENERAL (GN)",
                trainNumber = "12126", trainName = "INTERCITY EXP"
            )
        )
    }

    private fun oneTrain() = Availability(
        trainNumber = "12126", trainName = "INTERCITY EXP",
        fromCode = "LNL", fromName = "LONAVALA", toCode = "TNA", toName = "THANE",
        departureTime = "10:00", arrivalTime = "12:00", duration = "2h 00m",
        classes = listOf(
            ClassAvailability(travelClass = "SL", status = "AVL 20", fare = "₹180")
        )
    )

    @Test
    fun dnsFailureSetsErrorKindAndGenuineEmptyDoesNot() = runTest(testDispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), Cipher(), testDispatcher)
        store.upsert(profile())
        val repo = FakeRepo(
            SearchResult.Error(
                message = "Unable to connect to the train information service. Please check your connection or try again.",
                kind = TrainApiErrorKind.DNS_FAILURE
            )
        )
        val vm = AvailabilityViewModel("p-train", store, repo)
        advanceUntilIdle()
        assertEquals(TrainApiErrorKind.DNS_FAILURE, vm.state.value.errorKind)
        assertTrue(vm.state.value.results.isEmpty())
        assertNotNull(vm.state.value.message)

        // Genuine zero-train SUCCESS: no error kind, no message (empty state owns copy).
        repo.result = SearchResult.Success(emptyList())
        vm.search()
        advanceUntilIdle()
        assertNull(vm.state.value.errorKind)
        assertNull(vm.state.value.message)
        assertTrue(vm.state.value.results.isEmpty())
        assertNotNull(vm.state.value.lastUpdatedEpochMs)

        // Success with trains clears everything too.
        repo.result = SearchResult.Success(listOf(oneTrain()))
        vm.refreshAll()
        advanceUntilIdle()
        assertNull(vm.state.value.errorKind)
        assertEquals(1, vm.state.value.results.size)
    }

    @Test
    fun ptEmptyPreservationRecordsProvenanceQuotaForSaves() = runTest(testDispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), Cipher(), testDispatcher)
        store.upsert(profile()) // GN form
        val train = oneTrain()
        val repo = FakeRepo(SearchResult.Success(listOf(train)))
        val vm = AvailabilityViewModel("p-train", store, repo)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.results.size)
        assertNull(vm.state.value.preservedResultsQuota)

        // Switch quota dropdown to PT; PT search returns genuinely empty.
        repo.result = SearchResult.Success(emptyList())
        vm.updateQuota("PREMIUM TATKAL (PT)")
        advanceUntilIdle()
        // Previous (GN) results preserved for same route/date, provenance recorded.
        assertEquals(1, vm.state.value.results.size)
        assertEquals("GN", vm.state.value.preservedResultsQuota)

        // Selecting a preserved card must save under GN, never fabricated PT.
        val sel = vm.buildSelection(train, train.classes.single())
        assertTrue(vm.saveSelectionToProfile(sel, pickedQuota = null))
        val saved = store.get("p-train")
        assertEquals("GENERAL (GN)", saved?.journey?.quota)
    }

    // ---- SeatAvailabilityService: exact key, cache, stale, categories ----

    private fun seatQuery(
        train: String = "12126", date: String = "16-12-2026",
        cls: String = "SL", quota: String = "GN"
    ) = com.quickbooking.app.data.remote.SeatQuery(
        trainNumber = train, dateDdMmYyyy = date, travelClass = cls,
        quotaCode = quota, fromCode = "LNL", toCode = "TNA"
    )

    @Test
    fun seatServiceCachesExactJourneyAndLabelsStale() = runTest(testDispatcher) {
        var now = 1_000_000L
        var calls = 0
        var next: ClassAvailability? =
            ClassAvailability(travelClass = "SL", status = "AVL 12", availableCount = 12)
        val service = com.quickbooking.app.data.remote.SeatAvailabilityService(
            provider = { calls++; next },
            nowMs = { now },
            staleAfterMs = 120_000L
        )
        val q = seatQuery()

        val first = service.load(q, forceRefresh = false)
        assertEquals(com.quickbooking.app.data.remote.SeatPillStatus.AVAILABLE, first.status)
        assertEquals(12, first.availableCount)
        assertEquals(1, calls)

        // Fresh cache: no second provider call.
        val second = service.load(q, forceRefresh = false)
        assertEquals(1, calls)
        assertEquals(first.updatedEpochMs, second.updatedEpochMs)
        assertFalse(second.isStale)

        // Past stale threshold + provider now fails: STALE with old reading kept.
        now += 300_000L
        next = null
        val stale = service.load(q, forceRefresh = false)
        assertEquals(2, calls)
        assertEquals(com.quickbooking.app.data.remote.SeatPillStatus.STALE, stale.status)
        assertEquals(12, stale.availableCount)
        assertEquals(1_000_000L, stale.updatedEpochMs)

        // Different date/class/quota keys never share the cached entry.
        next = ClassAvailability(travelClass = "3A", status = "RAC 3")
        val other = service.load(seatQuery(date = "17-12-2026", cls = "3A", quota = "TQ"))
        assertEquals(com.quickbooking.app.data.remote.SeatPillStatus.RAC, other.status)
        assertEquals("16-12-2026", q.dateDdMmYyyy)
    }

    @Test
    fun seatServiceErrorNeverBecomesAvailability() = runTest(testDispatcher) {
        val service = com.quickbooking.app.data.remote.SeatAvailabilityService(
            provider = { null },
            nowMs = { 0L }
        )
        val state = service.load(seatQuery())
        assertEquals(com.quickbooking.app.data.remote.SeatPillStatus.ERROR, state.status)
        assertNull(state.availableCount)
        assertNull(state.updatedEpochMs)
    }

    @Test
    fun seatServiceMapsCategories() = runTest(testDispatcher) {
        suspend fun statusFor(raw: String, count: Int?) =
            com.quickbooking.app.data.remote.SeatAvailabilityService(
                provider = {
                    ClassAvailability(travelClass = "SL", status = raw, availableCount = count)
                },
                nowMs = { 5_000L }
            ).load(seatQuery()).status

        assertEquals(
            com.quickbooking.app.data.remote.SeatPillStatus.AVAILABLE,
            statusFor("AVAILABLE-7", 7)
        )
        assertEquals(
            com.quickbooking.app.data.remote.SeatPillStatus.RAC,
            statusFor("RAC 3", null)
        )
        assertEquals(
            com.quickbooking.app.data.remote.SeatPillStatus.WAITING,
            statusFor("WL 5", null)
        )
        assertEquals(
            com.quickbooking.app.data.remote.SeatPillStatus.NOT_AVAILABLE,
            statusFor("NOT AVAILABLE", null)
        )
        assertEquals(
            com.quickbooking.app.data.remote.SeatPillStatus.UNKNOWN,
            statusFor("something-unrecognised", null)
        )
    }

    @Test
    fun bookingVmPillLoadsExactJourneyAndTapRefreshes() = runTest(testDispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), Cipher(), testDispatcher)
        store.upsert(profile())
        var liveCalls = 0
        val repo = object : TrainRepository(TrainSearchApi()) {
            override suspend fun search(
                form: com.quickbooking.app.data.model.TrainSearchForm
            ): SearchResult = SearchResult.Success(emptyList())

            override suspend fun refreshAll(
                form: com.quickbooking.app.data.model.TrainSearchForm
            ): SearchResult = SearchResult.Success(emptyList())

            override suspend fun refreshClassAvailability(
                train: Availability,
                cls: ClassAvailability,
                dateOfJourney: String,
                quota: String
            ): ClassAvailability? {
                liveCalls++
                // Exact-key assertions inside the fake: wrong date/quota/class
                // reaching the provider fails this test immediately.
                assertEquals("SL", cls.travelClass)
                assertEquals("GN", quota)
                return ClassAvailability(
                    travelClass = "SL", status = "AVL 9", availableCount = 9
                )
            }
        }
        val vm = com.quickbooking.app.ui.webview.BookingViewModel(
            profileId = "p-train",
            store = store,
            trainRepository = repo
        )
        advanceUntilIdle()
        val pill = vm.seatPill.value
        assertEquals(com.quickbooking.app.data.remote.SeatPillStatus.AVAILABLE, pill.status)
        assertEquals(9, pill.availableCount)
        assertEquals("LNL", pill.query?.fromCode)
        assertEquals("TNA", pill.query?.toCode)
        assertTrue(liveCalls >= 1)

        val before = liveCalls
        vm.onSeatPillTapped()
        advanceUntilIdle()
        assertTrue("tap must force a fresh provider call", liveCalls > before)
    }

    // ---- TrainSelection pair-wise identity + boarding (D2/D4) ----

    @Test
    fun selectionIdentityAdoptsPairWiseAndRemapsBoarding() {
        val journey = Journey(
            fromCode = "LNL", fromName = "LONAVALA",
            toCode = "TNA", toName = "THANE",
            trainNumber = "99999", trainName = "OLD NAME", boardingPoint = "LNL"
        )
        // Valid number with blank name: identity adopts together (no old-name mix).
        val noName = SelectedTrain(number = "12126", name = "", travelClass = "SL")
        val a = TrainSelection.apply(journey, noName)
        assertEquals("12126", a.trainNumber)
        assertEquals("", a.trainName)
        // Partial segment (code only): pair not adopted.
        val partial = SelectedTrain(
            number = "12126", name = "EXP", travelClass = "SL",
            fromCode = "PNVL"
        )
        val b = TrainSelection.apply(journey, partial)
        assertEquals("LNL", b.fromCode)
        assertEquals("LONAVALA", b.fromName)
        // Full nearby segment: adopted pair-wise, boarding follows old from.
        val nearby = SelectedTrain(
            number = "12126", name = "EXP", travelClass = "SL",
            fromCode = "PNVL", fromName = "PANVEL"
        )
        val c = TrainSelection.apply(journey, nearby)
        assertEquals("PNVL", c.fromCode)
        assertEquals("PANVEL", c.fromName)
        assertEquals("PNVL", c.boardingPoint)
        // Independent boarding choice preserved.
        val independent = TrainSelection.apply(
            journey.copy(boardingPoint = "KYN"), nearby
        )
        assertEquals("KYN", independent.boardingPoint)
    }
}
