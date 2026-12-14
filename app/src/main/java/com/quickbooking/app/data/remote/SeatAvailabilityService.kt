package com.quickbooking.app.data.remote

import com.quickbooking.app.data.model.ClassAvailability
import java.util.concurrent.ConcurrentHashMap

/**
 * Exact-journey live seat availability for the booking-screen pill
 * (master audit Part B).
 *
 * Architecture: Booking UI -> this service -> provider
 * ([TrainSearchApi.fetchClassAvailability], the existing live per-class
 * endpoint) -> pill state. Single source of truth per exact query:
 * TRAIN + DATE + CLASS + QUOTA + ROUTE. Results are cached with their
 * original fetch timestamp; a cached entry older than [staleAfterMs] is
 * reported STALE (still labelled with its real reading + time), and a
 * failed refresh never overwrites the cache and never becomes an
 * availability result. No polling is done here — callers trigger loads
 * (initial, journey change, manual tap); the provider call itself is a
 * single bounded request (5s/6s timeouts in TrainApiHttp.liveClient).
 *
 * This is informational only: it is NOT a reservation and never overrides
 * the final IRCTC result.
 */
data class SeatQuery(
    val trainNumber: String,
    val dateDdMmYyyy: String,
    val travelClass: String,
    val quotaCode: String,
    val fromCode: String,
    val toCode: String
) {
    val cacheKey: String
        get() = listOf(trainNumber, dateDdMmYyyy, travelClass, quotaCode, fromCode, toCode)
            .joinToString("|")
}

enum class SeatPillStatus {
    AVAILABLE,
    RAC,
    WAITING,
    NOT_AVAILABLE,
    CHECKING,
    STALE,
    UNKNOWN,
    ERROR
}

data class SeatPillState(
    val query: SeatQuery? = null,
    val status: SeatPillStatus = SeatPillStatus.UNKNOWN,
    /** Provider display string verbatim (e.g. "AVL 12", "WL 5", "RAC 3"). */
    val displayStatus: String = "",
    val availableCount: Int? = null,
    val category: AvailabilityCategory? = null,
    val updatedEpochMs: Long? = null,
    val checking: Boolean = false,
    val sourceLabel: String = "Live check"
) {
    val isStale: Boolean get() = status == SeatPillStatus.STALE
}

class SeatAvailabilityService(
    private val provider: suspend (SeatQuery) -> ClassAvailability?,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val staleAfterMs: Long = DEFAULT_STALE_AFTER_MS
) {

    private data class Entry(val result: ClassAvailability, val fetchedAtMs: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    /** Last successful reading for [query] (any age), as pill state. */
    fun cachedState(query: SeatQuery): SeatPillState? {
        val entry = cache[query.cacheKey] ?: return null
        return toState(query, entry.result, entry.fetchedAtMs, stale = isStale(entry.fetchedAtMs))
    }

    fun isStale(fetchedAtMs: Long): Boolean = nowMs() - fetchedAtMs > staleAfterMs

    /**
     * Load availability for [query]. Returns a fresh cached state without a
     * provider call when not [forceRefresh] and the cached entry is still
     * fresh. On provider failure: cached entry (labelled STALE) if present,
     * otherwise ERROR — never a fabricated availability.
     */
    suspend fun load(query: SeatQuery, forceRefresh: Boolean = false): SeatPillState {
        val cached = cache[query.cacheKey]
        if (!forceRefresh && cached != null && !isStale(cached.fetchedAtMs)) {
            return toState(query, cached.result, cached.fetchedAtMs, stale = false)
        }
        val fresh = provider(query)
        if (fresh != null) {
            val at = nowMs()
            cache[query.cacheKey] = Entry(fresh, at)
            return toState(query, fresh, at, stale = false)
        }
        return if (cached != null) {
            toState(query, cached.result, cached.fetchedAtMs, stale = true)
        } else {
            SeatPillState(
                query = query,
                status = SeatPillStatus.ERROR,
                sourceLabel = SOURCE_LABEL
            )
        }
    }

    private fun toState(
        query: SeatQuery,
        result: ClassAvailability,
        fetchedAtMs: Long,
        stale: Boolean
    ): SeatPillState {
        val parsed = AvailabilityParser.parse(result.status, result.status)
        val status = if (stale) {
            SeatPillStatus.STALE
        } else {
            when (parsed.category) {
                AvailabilityCategory.AVAILABLE -> SeatPillStatus.AVAILABLE
                AvailabilityCategory.RAC -> SeatPillStatus.RAC
                AvailabilityCategory.WAITLIST -> SeatPillStatus.WAITING
                AvailabilityCategory.NOT_AVAILABLE -> SeatPillStatus.NOT_AVAILABLE
                AvailabilityCategory.UNKNOWN -> SeatPillStatus.UNKNOWN
            }
        }
        return SeatPillState(
            query = query,
            status = status,
            displayStatus = result.status,
            availableCount = result.availableCount,
            category = parsed.category,
            updatedEpochMs = fetchedAtMs,
            sourceLabel = SOURCE_LABEL
        )
    }

    companion object {
        const val DEFAULT_STALE_AFTER_MS = 120_000L
        const val SOURCE_LABEL = "Live check (ConfirmTkt)"
    }
}
