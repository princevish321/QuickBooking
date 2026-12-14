package com.quickbooking.app.data.remote

import com.quickbooking.app.data.model.Availability
import com.quickbooking.app.data.model.ClassAvailability
import com.quickbooking.app.data.model.TrainSearchForm
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

sealed class SearchResult {
    data class Success(
        val trains: List<Availability>,
        val source: String = "Live (ConfirmTkt)"
    ) : SearchResult()

    data class Error(
        val message: String,
        val kind: TrainApiErrorKind = TrainApiErrorKind.UNKNOWN,
        val httpCode: Int = 0,
        val retryAfterMs: Long? = null
    ) : SearchResult()
}

open class TrainRepository(
    private val api: TrainSearchApi = TrainSearchApi()
) {
    fun extractStationCode(raw: String?): String = Validation.extractStationCode(raw)

    open suspend fun search(form: TrainSearchForm): SearchResult =
        runSearch(form, forceLiveAvailability = false)

    /**
     * Refresh action: re-fetch the train list, then force every class through the
     * live per-class endpoint so the screen never keeps a stale cached
     * NOT AVAILABLE / AVL value.
     */
    open suspend fun refreshAll(form: TrainSearchForm): SearchResult =
        runSearch(form, forceLiveAvailability = true)

    private suspend fun runSearch(form: TrainSearchForm, forceLiveAvailability: Boolean): SearchResult {
        val from = extractStationCode(form.from)
        val to = extractStationCode(form.to)
        if (from.isBlank() || to.isBlank()) {
            return SearchResult.Error(
                "Select valid From and To stations",
                kind = TrainApiErrorKind.VALIDATION
            )
        }
        if (from == to) {
            return SearchResult.Error(
                "From and To stations must be different",
                kind = TrainApiErrorKind.VALIDATION
            )
        }
        val date = Validation.normalizeDateForApi(form.date)
        if (date.isBlank()) {
            return SearchResult.Error(
                "Enter a valid travel date (dd-MM-yyyy)",
                kind = TrainApiErrorKind.VALIDATION
            )
        }
        val quota = quotaCode(form.quota)
        return try {
            val trains = api.searchAvailability(
                sourceStationCode = from,
                destinationStationCode = to,
                dateOfJourney = date,
                quota = quota
            )
            val preferredClass = form.travelClass.trim().uppercase()
            val sorted = if (preferredClass.isBlank()) {
                trains
            } else {
                trains.sortedByDescending { tr ->
                    tr.classes.any { it.travelClass.equals(preferredClass, ignoreCase = true) }
                }
            }
            SearchResult.Success(
                trains = enrichLiveClasses(
                    trains = sorted,
                    searchedFrom = from,
                    searchedTo = to,
                    date = date,
                    quota = quota,
                    preferredClass = preferredClass,
                    forceLiveAvailability = forceLiveAvailability
                )
            )
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: TrainApiException) {
            // Typed failure (DNS/network/timeout/401/403/429/5xx/invalid):
            // never flattened into an empty-result success upstream.
            SearchResult.Error(
                message = ex.message ?: TrainApiErrorClassifier.userMessage(ex.kind),
                kind = ex.kind,
                httpCode = ex.httpCode,
                retryAfterMs = ex.retryAfterMs
            )
        } catch (ex: Exception) {
            val typed = TrainApiErrorClassifier.fromThrowable(ex)
            SearchResult.Error(
                message = typed.message ?: TrainApiErrorClassifier.userMessage(typed.kind),
                kind = typed.kind,
                httpCode = typed.httpCode,
                retryAfterMs = typed.retryAfterMs
            )
        }
    }

    /**
     * One-off live re-check for a class card tap. Always uses the train's own
     * from/to (nearby results are not the searched pair) and returns null on
     * failure so the caller keeps the current cached value.
     */
    open suspend fun refreshClassAvailability(
        train: Availability,
        cls: ClassAvailability,
        dateOfJourney: String,
        quota: String
    ): ClassAvailability? {
        val date = Validation.normalizeDateForApi(dateOfJourney)
        val from = extractStationCode(train.fromCode)
        val to = extractStationCode(train.toCode)
        if (date.isBlank() || from.isBlank() || to.isBlank()) return null
        return try {
            val live = api.fetchClassAvailability(
                trainNumber = train.trainNumber,
                fromStationCode = from,
                toStationCode = to,
                dateOfJourney = date,
                travelClass = cls.travelClass,
                quota = quotaCode(quota)
            ) ?: return null
            live.copy(travelClass = cls.travelClass.ifBlank { live.travelClass })
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            null
        }
    }

    /**
     * ConfirmTkt's train-list response is a cache: a class with no entry is
     * unknown, not sold out, and a cached NOT AVAILABLE may itself be stale.
     * Resolve every such class through the live fetchAvailability endpoint,
     * always with the train's own from/to codes (nearby-station results differ
     * from the user's searched pair).
     *
     * Bounded parallelism and an overall deadline keep the live screen fast;
     * unknown classes stay "Check" if verification fails, while a cached
     * NOT AVAILABLE keeps its last known value rather than lying either way.
     */
    private suspend fun enrichLiveClasses(
        trains: List<Availability>,
        searchedFrom: String,
        searchedTo: String,
        date: String,
        quota: String,
        preferredClass: String,
        forceLiveAvailability: Boolean = false
    ): List<Availability> {
        data class PendingClass(val trainIndex: Int, val classIndex: Int, val cls: ClassAvailability)

        val pending = ArrayList<PendingClass>()
        trains.forEachIndexed { ti, train ->
            train.classes.forEachIndexed { ci, cls ->
                if (forceLiveAvailability || cls.needsLiveCheck || cls.revalidate) {
                    pending += PendingClass(ti, ci, cls)
                }
            }
        }
        if (pending.isEmpty()) return trains

        // Resolve the reported nearby-station trains and the selected class first:
        // they are the values the user is actually waiting on. Remaining classes
        // still resolve within the same bounded deadline.
        pending.sortByDescending { job ->
            val train = trains[job.trainIndex]
            val nearby = train.fromCode.isNotBlank() && (
                !train.fromCode.equals(searchedFrom, ignoreCase = true) ||
                    !train.toCode.equals(searchedTo, ignoreCase = true)
                )
            var priority = if (nearby) 2 else 0
            if (preferredClass.isNotBlank() &&
                job.cls.travelClass.equals(preferredClass, ignoreCase = true)
            ) {
                priority += 1
            }
            priority
        }

        val fetched = ConcurrentHashMap<Long, ClassAvailability>()
        coroutineScope {
            val semaphore = Semaphore(MAX_LIVE_FETCH_CONCURRENCY)
            withTimeoutOrNull(LIVE_FETCH_DEADLINE_MS) {
                pending.map { job ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val train = trains[job.trainIndex]
                            val fromCode = train.fromCode.ifBlank { searchedFrom }
                            val toCode = train.toCode.ifBlank { searchedTo }
                            if (fromCode.isBlank() || toCode.isBlank()) return@withPermit
                            val live = try {
                                api.fetchClassAvailability(
                                    trainNumber = train.trainNumber,
                                    fromStationCode = fromCode,
                                    toStationCode = toCode,
                                    dateOfJourney = date,
                                    travelClass = job.cls.travelClass,
                                    quota = quota
                                )
                            } catch (ex: CancellationException) {
                                throw ex
                            } catch (ex: Exception) {
                                null
                            } ?: return@withPermit
                            fetched[slotKey(job.trainIndex, job.classIndex)] = live
                        }
                    }
                }.awaitAll()
            }
        }

        return trains.mapIndexed train@{ ti, train ->
            if (!forceLiveAvailability && train.classes.none { it.needsLiveCheck || it.revalidate }) {
                return@train train
            }
            train.copy(
                classes = train.classes.mapIndexed cls@{ ci, cls ->
                    if (!forceLiveAvailability && !cls.needsLiveCheck && !cls.revalidate) {
                        return@cls cls
                    }
                    val live = fetched[slotKey(ti, ci)] ?: return@cls cls
                    live.copy(travelClass = cls.travelClass.ifBlank { live.travelClass })
                }
            )
        }
    }

    private fun slotKey(trainIndex: Int, classIndex: Int): Long =
        (trainIndex.toLong() shl 32) or (classIndex.toLong() and 0xffffffffL)

    private companion object {
        const val MAX_LIVE_FETCH_CONCURRENCY = 8
        const val LIVE_FETCH_DEADLINE_MS = 12_000L
    }
}
