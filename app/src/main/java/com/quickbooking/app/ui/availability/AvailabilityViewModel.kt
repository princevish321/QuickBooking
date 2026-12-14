package com.quickbooking.app.ui.availability

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.SeatDropStore
import com.quickbooking.app.data.model.Availability
import com.quickbooking.app.data.model.ClassAvailability
import com.quickbooking.app.data.model.PinnedSeatDrop
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.TrainSearchForm
import com.quickbooking.app.data.model.TrainSelection
import com.quickbooking.app.data.model.defaultDateString
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.remote.SearchResult
import com.quickbooking.app.data.remote.TrainRepository
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DateTabItem(
    val apiDate: String,
    val label: String
)

/**
 * Identity of a live-availability result set. Switching quota/date/stations/class
 * changes the key, so the previous quota's results are never shown as current.
 */
internal fun availabilitySearchKey(
    from: String,
    to: String,
    date: String,
    quota: String,
    travelClass: String
): String {
    val normDate = Validation.normalizeDateForApi(date).ifBlank { date.trim() }
    return listOf(
        quotaCode(quota),
        normDate,
        Validation.extractStationCode(from),
        Validation.extractStationCode(to),
        travelClass.trim().uppercase(Locale.ENGLISH)
    ).joinToString("|")
}

internal fun availabilityTrainKey(train: Availability): String =
    "${train.trainNumber}|${train.fromCode}|${train.toCode}"

internal fun availabilityClassKey(train: Availability, cls: ClassAvailability): String =
    "${availabilityTrainKey(train)}|${cls.travelClass}"

data class AvailabilityUiState(
    val profileId: String = "",
    val profileName: String = "",
    val form: TrainSearchForm = TrainSearchForm(),
    val filterQuery: String = "",
    val results: List<Availability> = emptyList(),
    val loading: Boolean = false,
    val message: String? = null,
    // Typed search failure (master audit: live train search). Non-null means
    // the last search FAILED (DNS/network/timeout/401/403/429/5xx/invalid) —
    // the UI must show the error card, never a "no trains" empty state.
    // Null + empty results + null message = genuine zero-train success.
    val errorKind: com.quickbooking.app.data.remote.TrainApiErrorKind? = null,
    val errorRetryAfterMs: Long? = null,
    // Quota code whose results are currently displayed when they were
    // preserved across a PT-empty search (master audit D1). Null = results
    // belong to the current form quota. Saves fall back to this so GN
    // status/fare is never written into the profile as PT.
    val preservedResultsQuota: String? = null,
    // Wall-clock of the last successful search (results actually received).
    val lastUpdatedEpochMs: Long? = null,
    val sourceLabel: String = "",
    val validationErrors: List<String> = emptyList(),
    val selectedDate: String = defaultDateString(),
    val dateTabs: List<DateTabItem> = buildUpcomingDateTabs(),
    // Class cards currently re-checking through fetchAvailability.
    val refreshingClassKeys: Set<String> = emptySet(),
    // Per-card add-on checks for an *alternate* quota (PT on demand; CURR_AVBL
    // checks were removed with its pill). Keyed by
    // availabilityClassKey(train, cls) + "|" + quotaCode; never mixed into
    // [results] and cleared whenever the main search key changes.
    val altQuotaResults: Map<String, ClassAvailability> = emptyMap(),
    val altQuotaLoading: Set<String> = emptySet(),
    val altQuotaFailed: Set<String> = emptySet(),
    // PinnedSeatDrop.key() values currently watched (mirrors the seat-drop store).
    val pinnedKeys: Set<String> = emptySet()
) {
    val filteredResults: List<Availability>
        get() {
            val q = filterQuery.trim()
            if (q.isEmpty()) return results
            return results.filter {
                it.trainNumber.contains(q, ignoreCase = true) || it.trainName.contains(q, ignoreCase = true)
            }
        }
}

private fun buildUpcomingDateTabs(days: Int = 30, today: LocalDate = LocalDate.now()): List<DateTabItem> {
    val tabFmt = DateTimeFormatter.ofPattern("EEE, dd", Locale.ENGLISH)
    return (0 until days).map { offset ->
        val d = today.plusDays(offset.toLong())
        DateTabItem(
            apiDate = Validation.formatDate(d),
            label = d.format(tabFmt)
        )
    }
}

class AvailabilityViewModel(
    private val profileId: String,
    private val store: ProfileStore,
    private val trainRepository: TrainRepository,
    initialDate: String? = null,
    private val seatDrops: SeatDropStore? = null
) : ViewModel() {

    /** True when the NavHost wired a seat-drop store (pin/watch UI is shown). */
    val hasSeatDrops: Boolean get() = seatDrops != null

    private val _state = MutableStateFlow(AvailabilityUiState(profileId = profileId))
    val state: StateFlow<AvailabilityUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private val classRefreshJobs = mutableMapOf<String, Job>()
    private val altQuotaJobs = mutableMapOf<String, Job>()

    // Key (quota+date+from+to+class) of the result set currently held/applied.
    // A new search with a different key clears stale results up front, and a late
    // response is only applied when its key is still the latest requested one.
    private var lastSearchKey: String? = null

    init {
        if (seatDrops != null) {
            viewModelScope.launch {
                seatDrops.pins.collect { pins ->
                    _state.update { it.copy(pinnedKeys = pins.map { pin -> pin.key() }.toSet()) }
                }
            }
        }
        loadFromProfile(initialDate)
    }

    fun loadFromProfile(overrideDate: String? = null) {
        viewModelScope.launch {
            val profile = store.get(profileId)
            if (profile == null) {
                _state.update {
                    it.copy(
                        loading = false,
                        message = "Saved form not found for live train search",
                        errorKind = null,
                        errorRetryAfterMs = null
                    )
                }
                return@launch
            }
            val j = profile.journey
            val rawDate = overrideDate?.takeIf { it.isNotBlank() } ?: j.date
            val normDate = Validation.normalizeDateForApi(rawDate).ifBlank { defaultDateString() }
            val searchForm = TrainSearchForm(
                from = stationValue(j.fromCode, j.fromName),
                to = stationValue(j.toCode, j.toName),
                date = normDate,
                travelClass = j.travelClass.ifBlank { "SL" },
                quota = j.quota.ifBlank { "GENERAL (GN)" }
            )
            _state.update {
                it.copy(
                    profileId = profile.id,
                    profileName = profile.name,
                    form = searchForm,
                    selectedDate = normDate
                )
            }
            search()
        }
    }

    fun setFilterQuery(q: String) {
        _state.update { it.copy(filterQuery = q) }
    }

    // Never send a bare station name as an API code; only a code or "NAME - CODE".
    private fun stationValue(code: String, name: String): String {
        val direct = Validation.extractStationCode(code)
        if (direct.isNotBlank()) return direct
        val trimmedName = name.trim()
        return if (trimmedName.contains(" - ")) Validation.extractStationCode(trimmedName) else ""
    }

    fun changeDate(newDate: String) {
        val parsed = Validation.parseDate(newDate) ?: return
        val today = LocalDate.now()
        val effective = if (parsed.isBefore(today)) today else parsed
        val norm = Validation.formatDate(effective)
        _state.update {
            it.copy(
                selectedDate = norm,
                form = it.form.copy(date = norm)
            )
        }
        search()
    }

    fun stepDate(days: Long) {
        val current = Validation.parseDate(_state.value.selectedDate) ?: return
        val today = LocalDate.now()
        val next = current.plusDays(days)
        val clamped = if (next.isBefore(today)) today else next
        changeDate(Validation.formatDate(clamped))
    }

    fun updateQuota(quota: String) {
        _state.update {
            it.copy(form = it.form.copy(quota = quota))
        }
        search()
    }

    fun search() = performSearch(forceLive = false)

    /**
     * Top-right refresh: clear the current result set (and any in-flight card
     * checks), then force every class through fetchAvailability so a stale cached
     * NOT AVAILABLE cannot survive the refresh.
     */
    fun refreshAll() = performSearch(forceLive = true)

    private fun performSearch(forceLive: Boolean) {
        searchJob?.cancel()
        cancelClassRefreshes()
        val curForm = _state.value.form
        val from = Validation.extractStationCode(curForm.from)
        val to = Validation.extractStationCode(curForm.to)
        val errors = buildList {
            if (from.isBlank()) add("From station is required")
            if (to.isBlank()) add("To station is required")
            if (from.isNotBlank() && from == to) add("From and To stations must be different")
            if (!Validation.isValidDate(curForm.date)) add("Valid travel date is required")
        }
        if (errors.isNotEmpty()) {
            lastSearchKey = null
            _state.update {
                it.copy(
                    loading = false,
                    validationErrors = errors,
                    results = emptyList(),
                    message = errors.first(),
                    errorKind = null,
                    errorRetryAfterMs = null,
                    refreshingClassKeys = emptySet(),
                    altQuotaResults = emptyMap(),
                    altQuotaLoading = emptySet(),
                    altQuotaFailed = emptySet()
                )
            }
            return
        }

        val requestKey = availabilitySearchKey(
            from = curForm.from,
            to = curForm.to,
            date = curForm.date,
            quota = curForm.quota,
            travelClass = curForm.travelClass
        )
        val keyChanged = requestKey != lastSearchKey
        val previousKey = lastSearchKey
        lastSearchKey = requestKey
        // PT empty-list guard (PT only): remember the results held before this
        // search so an empty PT result can retain them instead of blanking the
        // list (see the Success branch below). Other quotas are unaffected.
        val isPtSearch = quotaCode(curForm.quota) == "PT"
        val priorResults = _state.value.results
        val priorSourceLabel = _state.value.sourceLabel

        searchJob = viewModelScope.launch {
            _state.update {
                // Quota/date/station/class changed, or an explicit refresh: drop the
                // previous result set now instead of showing stale availability.
                if (keyChanged || forceLive) {
                    it.copy(
                        loading = true,
                        validationErrors = emptyList(),
                        message = null,
                        errorKind = null,
                        errorRetryAfterMs = null,
                        preservedResultsQuota = null,
                        results = emptyList(),
                        sourceLabel = "",
                        refreshingClassKeys = emptySet(),
                        // Alt-quota results belong to the previous search (date/
                        // quota/stations): never carry them across a search change.
                        altQuotaResults = emptyMap(),
                        altQuotaLoading = emptySet(),
                        altQuotaFailed = emptySet()
                    )
                } else {
                    it.copy(
                        loading = true,
                        validationErrors = emptyList(),
                        message = null,
                        errorKind = null,
                        errorRetryAfterMs = null,
                        preservedResultsQuota = null,
                        refreshingClassKeys = emptySet(),
                        altQuotaLoading = emptySet()
                    )
                }
            }
            val res = if (forceLive) trainRepository.refreshAll(curForm) else trainRepository.search(curForm)
            when (res) {
                is SearchResult.Success -> {
                    if (requestKey != lastSearchKey) return@launch
                    // PT-empty preservation (master audit D1): only when the
                    // previous results are for the SAME date/from/to/class
                    // (previous key differs solely by quota). Their quota is
                    // recorded in preservedResultsQuota so a Select tap can
                    // never save those cards' status/fare AS Premium Tatkal.
                    val priorKeyParts = previousKey?.split("|").orEmpty()
                    val sameRouteAsPrior = priorKeyParts.size == 5 &&
                        priorKeyParts.drop(1) == requestKey.split("|").drop(1)
                    if (isPtSearch && res.trains.isEmpty() && priorResults.isNotEmpty() &&
                        sameRouteAsPrior
                    ) {
                        _state.update {
                            it.copy(
                                loading = false,
                                results = priorResults,
                                sourceLabel = priorSourceLabel,
                                preservedResultsQuota = priorKeyParts.firstOrNull(),
                                message = "PT N/A for this route/date — Premium Tatkal has no seats on ${curForm.date}; showing previous results.",
                                errorKind = null,
                                errorRetryAfterMs = null
                            )
                        }
                    } else if (isPtSearch && res.trains.isEmpty()) {
                        // PT genuinely empty for this route/date (no same-route
                        // prior results to preserve): honest empty state with
                        // the PT N/A explanation, no resurrection.
                        _state.update {
                            it.copy(
                                loading = false,
                                results = emptyList(),
                                preservedResultsQuota = null,
                                message = "PT N/A for this route/date — Premium Tatkal has no seats on ${curForm.date}.",
                                errorKind = null,
                                errorRetryAfterMs = null,
                                lastUpdatedEpochMs = System.currentTimeMillis()
                            )
                        }
                    } else {
                        // Genuine success (incl. zero trains): NO message —
                        // the Screen's empty state owns zero-train copy, so a
                        // failure can never be conflated with it later.
                        _state.update {
                            it.copy(
                                loading = false,
                                results = res.trains,
                                sourceLabel = res.source,
                                message = null,
                                errorKind = null,
                                errorRetryAfterMs = null,
                                preservedResultsQuota = null,
                                lastUpdatedEpochMs = System.currentTimeMillis()
                            )
                        }
                    }
                }
                is SearchResult.Error -> {
                    if (requestKey != lastSearchKey) return@launch
                    if (res.kind == com.quickbooking.app.data.remote.TrainApiErrorKind.VALIDATION) {
                        // Local validation: banner only, no network error card.
                        _state.update {
                            it.copy(
                                loading = false,
                                results = emptyList(),
                                message = res.message,
                                errorKind = null,
                                errorRetryAfterMs = null,
                                preservedResultsQuota = null
                            )
                        }
                    } else {
                        // Typed network failure. Results handling follows the
                        // safe rule: a NEW search (key changed / forced) has
                        // already cleared stale results at load-start (never
                        // show another date/quota's trains as current); a
                        // same-key re-run failure keeps its results behind
                        // the error card instead of blanking them.
                        _state.update {
                            it.copy(
                                loading = false,
                                results = if (keyChanged || forceLive) emptyList() else priorResults,
                                message = res.message,
                                errorKind = res.kind,
                                errorRetryAfterMs = res.retryAfterMs,
                                preservedResultsQuota = null
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * Any class-card tap re-checks that exact train+class live. Nearby trains use
     * their own from/to (e.g. 11302 LNL -> CSMT), and a stale NOT AVAILABLE can
     * become AVL 0001 without waiting for the 12s background refresh deadline.
     */
    fun refreshClass(train: Availability, cls: ClassAvailability) {
        val cardKey = availabilityClassKey(train, cls)
        if (classRefreshJobs.containsKey(cardKey)) return
        val form = _state.value.form
        val requestKey = lastSearchKey ?: availabilitySearchKey(
            from = form.from,
            to = form.to,
            date = form.date,
            quota = form.quota,
            travelClass = form.travelClass
        )
        _state.update { it.copy(refreshingClassKeys = it.refreshingClassKeys + cardKey) }

        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val live = trainRepository.refreshClassAvailability(
                    train = train,
                    cls = cls,
                    dateOfJourney = form.date,
                    quota = form.quota
                )
                if (live != null && requestKey == lastSearchKey) {
                    val trainKey = availabilityTrainKey(train)
                    _state.update { st ->
                        st.copy(
                            results = st.results.map { existing ->
                                if (availabilityTrainKey(existing) != trainKey) {
                                    existing
                                } else {
                                    existing.copy(
                                        classes = existing.classes.map { current ->
                                            if (current.travelClass.equals(cls.travelClass, ignoreCase = true)) {
                                                live.copy(travelClass = current.travelClass)
                                            } else {
                                                current
                                            }
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            } finally {
                classRefreshJobs.remove(cardKey)
                _state.update { it.copy(refreshingClassKeys = it.refreshingClassKeys - cardKey) }
            }
        }
        classRefreshJobs[cardKey] = job
        job.start()
    }

    private fun cancelClassRefreshes() {
        classRefreshJobs.values.toList().forEach { it.cancel() }
        classRefreshJobs.clear()
        altQuotaJobs.values.toList().forEach { it.cancel() }
        altQuotaJobs.clear()
        _state.update {
            it.copy(refreshingClassKeys = emptySet(), altQuotaLoading = emptySet())
        }
    }

    /** Key for an alternate-quota result: class key + "|" + canonical quota code. */
    fun altQuotaKeyFor(train: Availability, cls: ClassAvailability, quota: String): String =
        availabilityClassKey(train, cls) + "|" + quotaCode(quota)

    /**
     * Builds the watch pin for exactly this card: the train's own from/to codes
     * (nearby segments differ from the searched pair), the class, the *form*
     * quota and date, plus the status seen when pinning. Single builder used by
     * both [togglePin] and [isPinned] so their keys always agree.
     */
    fun buildPin(train: Availability, cls: ClassAvailability): PinnedSeatDrop {
        val form = _state.value.form
        return PinnedSeatDrop(
            trainNumber = train.trainNumber,
            trainName = train.trainName,
            fromCode = train.fromCode,
            fromName = train.fromName,
            toCode = train.toCode,
            toName = train.toName,
            travelClass = cls.travelClass,
            quota = quotaCode(form.quota),
            date = form.date.trim(),
            lastStatus = cls.status
        )
    }

    fun pinKey(train: Availability, cls: ClassAvailability): String = buildPin(train, cls).key()

    fun isPinned(train: Availability, cls: ClassAvailability): Boolean =
        pinKey(train, cls) in _state.value.pinnedKeys

    /** Toggles the seat-drop watch for this card; the store flow updates [pinnedKeys]. */
    fun togglePin(train: Availability, cls: ClassAvailability) {
        val store = seatDrops ?: return
        val pin = buildPin(train, cls)
        viewModelScope.launch {
            runCatching { store.toggle(pin) }
        }
    }

    /**
     * Per-card add-on check for an alternate quota (PT on demand while the main
     * list shows GN; CURR_AVBL checks were removed with its pill and are never
     * fetched). PT pill taps reuse this same path — no separate PT loader is
     * needed: [TrainRepository.refreshClassAvailability] passes the supplied
     * quota (via `quotaCode`, PT included) to `fetchClassAvailability` with the
     * train's own from/to and the form date, verified against its
     * implementation, so no repository change was needed. The result is stored
     * separately keyed by train|class|quota and never replaces/clears the main
     * list; a failed/empty check records a failure (the PT pill then shows its
     * "PT N/A for this train" badge) and can be retried by tapping again.
     * In-flight checks for the same card+quota are de-duplicated.
     */
    fun checkAlternateQuota(train: Availability, cls: ClassAvailability, quota: String) {
        // CURR_AVBL per-card checks were removed with its pill: never fetch.
        if (quotaCode(quota) == "CURR_AVBL") return
        val key = altQuotaKeyFor(train, cls, quota)
        if (altQuotaJobs.containsKey(key) || key in _state.value.altQuotaLoading) return
        val form = _state.value.form
        val requestKey = lastSearchKey ?: availabilitySearchKey(
            from = form.from,
            to = form.to,
            date = form.date,
            quota = form.quota,
            travelClass = form.travelClass
        )
        _state.update {
            it.copy(
                altQuotaLoading = it.altQuotaLoading + key,
                altQuotaFailed = it.altQuotaFailed - key
            )
        }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val live = trainRepository.refreshClassAvailability(
                    train = train,
                    cls = cls,
                    dateOfJourney = form.date,
                    quota = quota
                )
                if (requestKey == lastSearchKey) {
                    if (live != null) {
                        val result = live.copy(travelClass = cls.travelClass.ifBlank { live.travelClass })
                        _state.update { st ->
                            st.copy(
                                altQuotaResults = st.altQuotaResults + (key to result),
                                altQuotaFailed = st.altQuotaFailed - key
                            )
                        }
                    } else {
                        _state.update { st -> st.copy(altQuotaFailed = st.altQuotaFailed + key) }
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // A thrown check records a failure (the PT pill then shows its
                // N/A badge) instead of escaping the coroutine; the main list
                // is untouched either way.
                if (requestKey == lastSearchKey) {
                    _state.update { st -> st.copy(altQuotaFailed = st.altQuotaFailed + key) }
                }
            } finally {
                altQuotaJobs.remove(key)
                _state.update { it.copy(altQuotaLoading = it.altQuotaLoading - key) }
            }
        }
        altQuotaJobs[key] = job
        job.start()
    }

    /**
     * Selection for [saveSelectionToProfile]. [SelectedTrain] carries no quota
     * field, so the card's quota is applied at save time via `pickedQuota`;
     * pass the class whose status/fare should be saved (the PT alt result when
     * Select was tapped on a PT-result card).
     */
    fun buildSelection(train: Availability, cls: ClassAvailability): SelectedTrain = SelectedTrain(
        number = train.trainNumber,
        name = train.trainName,
        travelClass = cls.travelClass,
        fare = cls.fare,
        status = cls.status,
        departureTime = train.departureTime,
        arrivalTime = train.arrivalTime,
        duration = train.duration,
        fromCode = train.fromCode,
        fromName = train.fromName,
        toCode = train.toCode,
        toName = train.toName
    )

    /**
     * Saves Train + Class + Date (and the card's quota) to the profile.
     * [pickedQuota] is the selected card's own quota when it differs from the
     * form quota — e.g. "PT" when Select was tapped on a card showing a live PT
     * alt result — and wins over the form quota; null/blank keeps the existing
     * form-quota behavior byte-identical.
     */
    suspend fun saveSelectionToProfile(selection: SelectedTrain, pickedQuota: String? = null): Boolean {
        val current = store.get(profileId) ?: return false
        val updated = current.copy(
            journey = TrainSelection.apply(
                journey = current.journey,
                selection = selection,
                pickedDate = _state.value.selectedDate,
                // Fallback chain: explicit card quota -> preserved-results
                // quota (D1: prior-quota cards shown under a PT search) ->
                // current form quota.
                pickedQuota = pickedQuota?.takeIf { it.isNotBlank() }
                    ?: _state.value.preservedResultsQuota
                    ?: _state.value.form.quota
            )
        )
        return store.upsert(updated) != null
    }
}
