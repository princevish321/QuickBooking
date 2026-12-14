package com.quickbooking.app.ui.webview

import com.quickbooking.app.ui.slots.SlotNetworkOrchestrator
import android.graphics.Bitmap
import android.util.Log
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.quickbooking.app.data.local.PnrVaultStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.IrctcPing
import com.quickbooking.app.data.model.PnrRecord
import com.quickbooking.app.data.model.PingLevel
import com.quickbooking.app.data.model.SlotStatus
import com.quickbooking.app.data.model.TatkalPreWarm
import com.quickbooking.app.data.model.isValidTrainNumber
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Backup train/class suggested by the script when the primary is unavailable. */
data class FallbackSuggestion(
    val trainNumber: String = "",
    val trainName: String = "",
    val travelClass: String = "",
    val reason: String = ""
)

/** Akamai/WAF block state for a slot: HTTP code + whether a proxy was active. */
data class ProxyBlockInfo(
    val active: Boolean = false,
    val httpCode: Int = 0,
    val viaProxy: Boolean = false
)

/** Live per-slot execution telemetry streamed to the 2x2 grid (500ms cadence). */
data class SlotTelemetry(
    val stepIndex: Int = 0,
    val stepTotal: Int = 6,
    val stepLabel: String = "",
    val action: String = "",
    val loggedIn: Boolean = false,
    val trainSelected: Boolean = false,
    val passengerFilled: Boolean = false,
    val urlPath: String = "",
    val pingMs: Long? = null,
    val alert: String = "",
    val qrDataUrl: String = "",
    val qrSrc: String = "",
    val ipIssue: String = "",
    val ipIssueSinceMs: Long = 0L,
    val stuckSpinner: Boolean = false,
    val availability: String = "",
    val warmPaused: Boolean = false,
    /** Confirmed PNR after post-payment outcome ("" until BOOKED). */
    val pnr: String = "",
    /** Post-payment outcome kind (BOOKED/FAILED) for grid tile banners. */
    val outcomeKind: String = "",
    /** Post-payment banner message mirrored to the grid tile. */
    val outcomeMessage: String = ""
)

/** Truthful step/checklist mapping from the live portal stage (no fake early checkmarks). */
object SlotStepMapper {
    fun stepFor(stage: PortalStage): Int = when (stage) {
        PortalStage.IDLE, PortalStage.LOADING, PortalStage.DISMISSING_POPUPS -> 1
        PortalStage.LOGIN -> 2
        PortalStage.JOURNEY_SEARCH -> 3
        PortalStage.TRAIN_SELECTION -> 4
        PortalStage.PASSENGER_DETAILS, PortalStage.REVIEW_JOURNEY -> 5
        PortalStage.PAYMENT_SELECTION, PortalStage.MANUAL_HANDOFF, PortalStage.COMPLETED -> 6
        PortalStage.ERROR -> 0
    }

    fun checklist(stage: PortalStage): Triple<Boolean, Boolean, Boolean> {
        val loggedIn = stage in setOf(
            PortalStage.JOURNEY_SEARCH, PortalStage.TRAIN_SELECTION,
            PortalStage.PASSENGER_DETAILS, PortalStage.REVIEW_JOURNEY,
            PortalStage.PAYMENT_SELECTION, PortalStage.COMPLETED
        )
        val trainSelected = stage in setOf(
            PortalStage.PASSENGER_DETAILS, PortalStage.REVIEW_JOURNEY,
            PortalStage.PAYMENT_SELECTION, PortalStage.COMPLETED
        )
        val passengerFilled = stage in setOf(
            PortalStage.REVIEW_JOURNEY, PortalStage.PAYMENT_SELECTION,
            PortalStage.COMPLETED
        )
        return Triple(loggedIn, trainSelected, passengerFilled)
    }

    fun labelFor(
        stage: PortalStage,
        routeShort: String,
        trainNum: String,
        userName: String,
        qrPresent: Boolean,
        bookingText: String = ""
    ): String = when (stage) {
        PortalStage.IDLE, PortalStage.LOADING, PortalStage.DISMISSING_POPUPS ->
            "Loading IRCTC Portal"
        PortalStage.LOGIN ->
            if (userName.isNotBlank()) "Logging in ($userName)" else "Logging in"
        PortalStage.JOURNEY_SEARCH ->
            if (routeShort.isNotBlank()) "Searching $routeShort" else "Searching trains"
        PortalStage.TRAIN_SELECTION ->
            if (trainNum.isNotBlank()) "Selecting train $trainNum" else "Selecting train"
        PortalStage.PASSENGER_DETAILS -> "Filling passenger details"
        PortalStage.REVIEW_JOURNEY -> "Reviewing journey"
        PortalStage.PAYMENT_SELECTION ->
            if (qrPresent) "Scan QR to Pay" else "Payment"
        PortalStage.MANUAL_HANDOFF -> "Manual payment"
        PortalStage.COMPLETED -> bookingText.ifBlank { "Booked" }
        PortalStage.ERROR -> "Needs attention"
    }
}

class BookingViewModel(
    private val profileId: String,
    private val store: ProfileStore,
    reportSink: ReportSink = NoOpReportSink,
    private val pnrVault: PnrVaultStore? = null,
    private val telemetryPublisher: ((SlotTelemetry, BookingProfile?) -> Unit)? = null,
    // Optional: null disables the live seat pill (existing direct test
    // constructions stay compatible). Wired to container.trains in prod.
    private val trainRepository: com.quickbooking.app.data.remote.TrainRepository? = null,
    // 1-tap QR Pay seed (slot processes pass their persisted per-slot flag;
    // explicit null = follow the saved form). Default ON for every tab
    // (single + slots); later toggles go through [setQrPayOverride],
    // which also live-mutates the injected script.
    private val initialQrPay: Boolean? = true
) : ViewModel() {

    // Live seat-availability pill service (master audit Part B): one
    // bounded provider call per load — initial, journey change, or manual
    // tap. Deliberately NO interval polling (peak-hour rate limits; the
    // 120s stale label tells the user when a reading ages).
    private val seatAvailability: com.quickbooking.app.data.remote.SeatAvailabilityService? =
        trainRepository?.let { repo ->
            com.quickbooking.app.data.remote.SeatAvailabilityService(provider = { q ->
                repo.refreshClassAvailability(
                    train = com.quickbooking.app.data.model.Availability(
                        trainNumber = q.trainNumber,
                        trainName = "",
                        fromCode = q.fromCode,
                        toCode = q.toCode
                    ),
                    cls = com.quickbooking.app.data.model.ClassAvailability(
                        travelClass = q.travelClass
                    ),
                    dateOfJourney = q.dateDdMmYyyy,
                    quota = q.quotaCode
                )
            })
        }

    private val _seatPill = MutableStateFlow(
        com.quickbooking.app.data.remote.SeatPillState()
    )
    val seatPill: StateFlow<com.quickbooking.app.data.remote.SeatPillState> =
        _seatPill.asStateFlow()
    private var seatJob: Job? = null
    private var seatGeneration: Long = 0L

    private val engine = AutoFillEngine()
    private val reportLogger = BookingTestReportLogger(reportSink)
    private val _state = MutableStateFlow(BookingUiState(profileId = profileId))
    val state: StateFlow<BookingUiState> = _state.asStateFlow()

    private val _slotStatus = MutableStateFlow(SlotStatus.IDLE)
    val slotStatus: StateFlow<SlotStatus> = _slotStatus.asStateFlow()

    /**
     * Session-start guard for hosting screens: true after the first
     * [markSessionStarted] call. Screens use it to avoid re-loading /
     * re-initializing the slot session on recomposition.
     */
    @Volatile
    var hasStartedSession: Boolean = false
        private set

    /** Returns true only on the first call (and latches [hasStartedSession]). */
    fun markSessionStarted(): Boolean {
        if (hasStartedSession) return false
        hasStartedSession = true
        return true
    }

    private val _scriptToInject = MutableStateFlow<String?>(null)
    val scriptToInject: StateFlow<String?> = _scriptToInject.asStateFlow()

    // --- Tatkal speed suite state (separate flows; BookingUiState lives in
    // WebLog.kt which is outside this change's ownership) ---
    private val _dryRun = MutableStateFlow(false)
    val dryRun: StateFlow<Boolean> = _dryRun.asStateFlow()

    private val _dryRunReached = MutableStateFlow(false)
    val dryRunReached: StateFlow<Boolean> = _dryRunReached.asStateFlow()

    // 1-tap QR Pay: null override = saved form decides; HUD/tile pill shows
    // the effective state ([qrPayOn] seeded from the form at load).
    private val _qrPayOverride = MutableStateFlow(initialQrPay)
    val qrPayOverride: StateFlow<Boolean?> = _qrPayOverride.asStateFlow()
    private val _qrPayOn = MutableStateFlow(initialQrPay == true)
    val qrPayOn: StateFlow<Boolean> = _qrPayOn.asStateFlow()

    /** 1-tap QR Pay toggle: stores the override for every future payload
     *  build and live-mutates the running script via window.__qbSetQrPay
     *  (works mid-run, before stage 6/6). */
    fun setQrPayOverride(on: Boolean) {
        _qrPayOverride.value = on
        _qrPayOn.value = on
        _scriptToInject.value = AutoFillScript.qrToggleCall(on)
        appendLog(if (on) "QR Pay ON — Bharat QR / Scan & Pay armed" else "QR Pay OFF")
    }

    // SMS/Notification OTP autofill (user-consented): seeded from the loaded
    // form's "Autofill OTP" toggle; codes arrive via PaymentOtpBus only
    // while that toggle is on, then fill the visible payment OTP input.
    @Volatile
    private var paymentOtpAutofillEnabled: Boolean = false
    private var lastConsumedOtp: String? = null

    init {
        viewModelScope.launch {
            com.quickbooking.app.ui.payment.PaymentOtpBus.latest.collect { code ->
                if (code != null && paymentOtpAutofillEnabled && code != lastConsumedOtp) {
                    lastConsumedOtp = code
                    _scriptToInject.value = AutoFillScript.paymentOtpCall(code)
                    appendLog("Payment OTP auto-filled from SMS/notification")
                }
            }
        }
    }

    private val _fallbackSuggestion = MutableStateFlow<FallbackSuggestion?>(null)
    val fallbackSuggestion: StateFlow<FallbackSuggestion?> = _fallbackSuggestion.asStateFlow()

    private val _captchaContext = MutableStateFlow<String?>(null)
    val captchaContext: StateFlow<String?> = _captchaContext.asStateFlow()

    private val _captchaBitmap = MutableStateFlow<Bitmap?>(null)
    val captchaBitmap: StateFlow<Bitmap?> = _captchaBitmap.asStateFlow()

    /**
     * Scannable UPI QR detected by QrDetectorScript ("qr_code" script events).
     * Mutually exclusive: a data-URL QR sets [qrCodeDataUrl] and clears
     * [qrSourceUrl]; an http(s) image QR does the reverse. Both are cleared on
     * every new navigation ([onPageStarted]). The hosting screen publishes
     * these into the SlotStatusBus snapshot (qrDataUrl/qrSrc).
     */
    private val _qrCodeDataUrl = MutableStateFlow<String?>(null)
    val qrCodeDataUrl: StateFlow<String?> = _qrCodeDataUrl.asStateFlow()

    private val _qrSourceUrl = MutableStateFlow<String?>(null)
    val qrSourceUrl: StateFlow<String?> = _qrSourceUrl.asStateFlow()

    /** IRCTC Client-IP/503 issue reported by the page (extracted IP), or "". */
    private val _ipIssueIp = MutableStateFlow("")
    val ipIssueIp: StateFlow<String> = _ipIssueIp.asStateFlow()
    private val _ipIssueSinceMs = MutableStateFlow(0L)
    val ipIssueSinceMs: StateFlow<Long> = _ipIssueSinceMs.asStateFlow()

    /** Fare-limit surge detail ("₹X > ₹Limit") while held for user decision. */
    private val _fareExceed = MutableStateFlow<String?>(null)
    val fareExceed: StateFlow<String?> = _fareExceed.asStateFlow()

    private var sessionReloginAttempts: Int = 0

    /** True only while paused BY Pre-Warm (explicit togglePause pauses are
     *  not warm pauses). Drives the grid Go pill + Warm & Ready footer. */
    private val _warmPaused = MutableStateFlow(false)
    val warmPaused: StateFlow<Boolean> = _warmPaused.asStateFlow()

    /** Enter Pre-Warm pause (idempotent; never resumes an existing pause). */
    fun enterWarmPaused() {
        if (_state.value.isAutomationPaused) return
        togglePause()
        // togglePause clears the warm flag (user-toggle semantics); claim
        // warm ownership only after pausing so Go can tell pauses apart.
        _warmPaused.value = true
    }

    /** Leave Pre-Warm pause via Go (only when warm-paused by us). */
    fun goFromWarm() {
        if (!_warmPaused.value) return
        _warmPaused.value = false
        if (_state.value.isAutomationPaused) togglePause()
    }

    fun clearStuckSpinner() {
        _stuckSpinner.value = false
    }

    /**
     * One-shot 1/6 watchdog budget (screen LaunchedEffect driver): grants a
     * single force re-injection per LOADING episode. Resets whenever the
     * stage is no longer LOADING.
     */
    fun consumeInitWatchdogBudget(): Boolean {
        if (_state.value.portalStage != PortalStage.LOADING) {
            initWatchdogUsed = false
            return false
        }
        if (initWatchdogUsed) return false
        initWatchdogUsed = true
        return true
    }

    /** Force one fresh automation-script injection (new JS gen restarts the
     *  fast-dismiss loop + tick + modal cleaners). No page reload. */
    fun forceScriptReinjection() {
        appendLog("Init watchdog: stage stuck at 1/6 \u2014 force re-injecting automation script")
        triggerAutoFill(force = true)
    }

    @Volatile
    private var pageOkAtMs: Long = 0L

    @Volatile
    private var loadingSinceMs: Long = 0L

    @Volatile
    private var initWatchdogUsed: Boolean = false

    fun clearFareExceed() {
        _fareExceed.value = null
    }

    /** True while a Please Wait spinner is stuck >15s on the passenger page. */
    private val _stuckSpinner = MutableStateFlow(false)
    val stuckSpinner: StateFlow<Boolean> = _stuckSpinner.asStateFlow()

    private val _pingMs = MutableStateFlow<Long?>(null)
    val pingMs: StateFlow<Long?> = _pingMs.asStateFlow()

    /** Derived IRCTC reachability level for the current [pingMs] sample. */
    val pingLevel: PingLevel
        get() = IrctcPing.levelFor(_pingMs.value)

    private val _preWarmLabel = MutableStateFlow("")
    val preWarmLabel: StateFlow<String> = _preWarmLabel.asStateFlow()

    private val _preWarmDeferred = MutableStateFlow(false)
    val preWarmDeferred: StateFlow<Boolean> = _preWarmDeferred.asStateFlow()

    /**
     * True after the WebView manager reports an Akamai WAF block
     * ("proxy_blocked" script event) for a slot with a configured proxy.
     * Cleared in [onPageFinished] when the IRCTC train-search page actually
     * loads. The hosting screen reads this to offer switch-to-direct /
     * try-another-proxy actions (whose callbacks live in the slot activity,
     * not here).
     */
    private val _proxyBlock = MutableStateFlow(ProxyBlockInfo())
    val proxyBlock: StateFlow<ProxyBlockInfo> = _proxyBlock.asStateFlow()

    private val _proxyBlocked = MutableStateFlow(false)
    val proxyBlocked: StateFlow<Boolean> = _proxyBlocked.asStateFlow()

    private fun setProxyBlock(info: ProxyBlockInfo) {
        _proxyBlock.value = info
        _proxyBlocked.value = info.active
    }

    private fun clearProxyBlock() {
        setProxyBlock(ProxyBlockInfo())
    }

    private val _portalReady = MutableStateFlow(false)
    /** True once the IRCTC portal root finished loading (Akamai _abck seeded);
     *  the screen then proceeds to the train-search deep link. */
    val portalReady: StateFlow<Boolean> = _portalReady.asStateFlow()

    private val _httpErrorState = MutableStateFlow<Int?>(null)
    /** Main-frame HTTP error code (e.g. Akamai 403) driving the Compose
     *  recovery overlay in slot screens; null when no error page is showing. */
    val httpErrorState: StateFlow<Int?> = _httpErrorState.asStateFlow()

    // Renderer-process death (master audit D1): distinct from HTTP errors —
    // the WebView instance is dead and only activity recreate revives it.
    private val _rendererGone = MutableStateFlow(false)
    val rendererGone: StateFlow<Boolean> = _rendererGone.asStateFlow()

    fun clearHttpError() {
        _httpErrorState.value = null
    }

    /** Clears Client-IP issue + stuck-spinner signals (new page / retry). */
    private fun clearIpIssueSignals() {
        _ipIssueIp.value = ""
        _ipIssueSinceMs.value = 0L
        _stuckSpinner.value = false
        // Fresh page: renew the one-shot high-load retry budget.
        if (_state.value.highLoadAutoRetriesUsed != 0) {
            _state.update { it.copy(highLoadAutoRetriesUsed = 0) }
        }
    }

    /** Screen ack: the bounded high-load auto-retry was dispatched. */
    fun onHighLoadRetryDispatched() {
        _state.update { it.copy(highLoadAutoRetriesUsed = it.highLoadAutoRetriesUsed + 1) }
    }

    /** Recovery after an HTTP block from the grid/single-tab overlay:
     *  clears the error AND un-pauses automation (the HTTP-finish path
     *  pauses on error and success never un-pauses, so recovery must).
     *  Does NOT inject scripts immediately — the next successful page
     *  finish re-triggers the normal automation flow. */
    fun resumeAfterHttpRecovery() {
        clearHttpError()
        clearIpIssueSignals()
        _fareExceed.value = null
        _state.update {
            it.copy(isAutomationPaused = false, isStalled = false)
        }
        appendLog("HTTP recovery resumed automation")
    }

    /** Tiny keep-alive script consumed directly by the screen (never via the
     *  full-script injection path, which would reboot the automation). */
    private val _keepAliveScript = MutableStateFlow<String?>(null)
    val keepAliveScript: StateFlow<String?> = _keepAliveScript.asStateFlow()

    private val gson = Gson()
    private var pingJob: Job? = null
    private var preWarmJob: Job? = null
    private var keepAliveJob: Job? = null

    private var activeProfile: BookingProfile? = null
    @Volatile private var serverOffsetMs: Long = 0L
    private var pendingUrlForScript: String? = null
    private var paymentSelectionTriggered = false
    private var paymentHandoffReported = false
    private var gatewayInjectionTriggered = false
    // True only when the user paused via togglePause(). A pause we set
    // ourselves on a sensitive route must not latch onto a gateway page.
    private var automationPausedByUserToggle = false

    init {
        loadProfile()
    }

    fun preferredUpiPackage(): String = activeProfile?.payment?.preferredUpiPackage.orEmpty()

    private val _telemetry = MutableStateFlow(SlotTelemetry())
    val telemetry: StateFlow<SlotTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var lastTelemetryPublishMs: Long = 0L

    init {
        viewModelScope.launch { _state.collect { refreshTelemetry() } }
        viewModelScope.launch { _pingMs.collect { refreshTelemetry() } }
        viewModelScope.launch {
            combine(_qrCodeDataUrl, _qrSourceUrl) { _, _ -> }.collect { refreshTelemetry() }
        }
        // Alert transitions (block set/cleared) must republish telemetry
        // immediately or the grid's blocked state never appears/clears.
        viewModelScope.launch { _httpErrorState.collect { refreshTelemetry() } }
        viewModelScope.launch { _ipIssueIp.collect { refreshTelemetry() } }
        viewModelScope.launch { _stuckSpinner.collect { refreshTelemetry() } }
        viewModelScope.launch { _warmPaused.collect { refreshTelemetry() } }
        viewModelScope.launch { _proxyBlock.collect { refreshTelemetry() } }
        // 1/6 Init watchdog lives screen-side (LaunchedEffect on the LOADING
        // stage) so this periodic loop never spins under unit-test virtual
        // time; see consumeInitWatchdogBudget()/forceScriptReinjection().
    }

    private fun refreshTelemetry() {
        val st = _state.value
        val prof = activeProfile
        val stage = st.portalStage
        val qrData = _qrCodeDataUrl.value.orEmpty()
        val qrSrc = _qrSourceUrl.value.orEmpty()
        val qrPresent = qrData.isNotBlank() || qrSrc.isNotBlank()
        val (loggedIn, trainSel, paxFilled) = SlotStepMapper.checklist(stage)
        val j = prof?.journey
        val user = j?.username?.trim().orEmpty()
        val routeShort = listOfNotNull(
            j?.fromCode?.trim()?.ifBlank { null },
            j?.toCode?.trim()?.ifBlank { null }
        ).joinToString(" → ")
        val trainNum = j?.let { pj ->
            pj.selectedTrain?.number?.trim()?.ifBlank { null } ?: pj.trainNumber.ifBlank { null }
        }.orEmpty()
        val urlPath = runCatching { java.net.URI(st.currentUrl).path }
            .getOrNull().orEmpty().ifBlank { st.currentUrl }
        val alert = when {
            _httpErrorState.value != null -> "HTTP ${_httpErrorState.value} blocked"
            _proxyBlock.value.active -> "Proxy blocked by IRCTC"
            _ipIssueIp.value.isNotBlank() -> "Client IP issue ${_ipIssueIp.value}"
            _captchaContext.value != null -> "CAPTCHA needed"
            stage == PortalStage.ERROR -> st.stageMessage
            else -> ""
        }
        // Relogin budget resets only on a genuine LOGIN -> post-login
        // transition (a blanket by-stage reset self-cancels: the expiry
        // handler's own state update re-triggered this and zeroed it).
        val telStep = SlotStepMapper.stepFor(stage)
        val prevStage = _telemetry.value.stepIndex
        if (prevStage == 2 && telStep > 2) {
            sessionReloginAttempts = 0
        }
        val tel = SlotTelemetry(
            stepIndex = telStep,
            stepTotal = 6,
            stepLabel = SlotStepMapper.labelFor(
                stage, routeShort, trainNum, user, qrPresent,
                bookingText = if (stage == PortalStage.COMPLETED) {
                    st.paymentBannerMessage.ifBlank { st.paymentPnr }
                } else {
                    ""
                }
            ),
            action = st.stageMessage,
            loggedIn = loggedIn,
            trainSelected = trainSel,
            passengerFilled = paxFilled,
            urlPath = urlPath,
            pingMs = _pingMs.value,
            alert = alert,
            qrDataUrl = qrData,
            qrSrc = qrSrc,
            ipIssue = _ipIssueIp.value,
            ipIssueSinceMs = _ipIssueSinceMs.value,
            stuckSpinner = _stuckSpinner.value,
            availability = st.availabilityStatus,
            warmPaused = _warmPaused.value,
            pnr = st.paymentPnr,
            outcomeKind = st.paymentOutcomeKind?.name.orEmpty(),
            outcomeMessage = if (
                st.paymentOutcomeKind == PaymentOutcomeKind.BOOKED ||
                st.paymentOutcomeKind == PaymentOutcomeKind.FAILED
            ) {
                st.paymentBannerMessage
            } else {
                ""
            }
        )
        if (tel == _telemetry.value) return
        val pub = telemetryPublisher ?: return
        val now = System.currentTimeMillis()
        // Throttle BEFORE latching _telemetry: latching first would make a
        // throttled (e.g. alert-cleared) update compare equal forever and
        // never publish. Non-alert updates publish at most every 500ms.
        if (tel.alert.isBlank() && now - lastTelemetryPublishMs < 500L) return
        _telemetry.value = tel
        lastTelemetryPublishMs = now
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { pub(tel, prof) }
        }
    }

    fun loadProfile() {
        viewModelScope.launch {
            // store.get() awaits the cross-process DataStore load; bound it so
            // a contended slot process falls back to the in-memory cache
            // instead of hanging before the WebView ever loads.
            val loaded = kotlinx.coroutines.withTimeoutOrNull(8000L) { store.get(profileId) }
                ?: store.cached(profileId)?.takeIf { cached ->
                    cached.journey.username.isNotBlank() ||
                        cached.journey.trainNumber.isNotBlank() ||
                        cached.journey.fromCode.isNotBlank()
                }
            if (loaded == null) {
                appendLog("Saved form '$profileId' was not found")
                reportLogger.recordStage("INIT", "FAIL", "Saved form not found", _state.value.currentUrl)
                _state.update {
                    it.copy(
                        portalStage = PortalStage.ERROR,
                        bookingStage = BookingStage.FAILED,
                        stageMessage = "Saved form could not be loaded"
                    )
                }
                return@launch
            }
            activeProfile = loaded
            paymentHandoffReported = false
            _dryRun.value = loaded.journey.dryRun
            _dryRunReached.value = false
            _qrPayOn.value = _qrPayOverride.value
                ?: BookingOptions.isQrPayment(loaded.payment.method, loaded.payment.upiMode)
            paymentOtpAutofillEnabled = loaded.payment.autofillOtp
            if (loaded.journey.dryRun) {
                appendLog("Dry-run ON — automation stops at Pay & Book; payment will NOT be triggered")
            }
            if (loaded.journey.preWarmLogin) {
                startKeepAliveLoopIfNeeded()
                maybeDeferForPreWarm()
            }
            val validationErrors = Validation.validate(loaded)
            val missingTrain = if (!isValidTrainNumber(loaded.journey.trainNumber)) {
                listOf("Train number not locked yet (you can pick one manually or go back to Train Search)")
            } else {
                emptyList()
            }
            val fromCode = Validation.extractStationCode(loaded.journey.fromCode).ifBlank { "?" }
            val toCode = Validation.extractStationCode(loaded.journey.toCode).ifBlank { "?" }
            val countdown = Validation.parseDate(loaded.journey.date)?.let { journeyDate ->
                BookingCountdown.targetFor(journeyDate, loaded.journey.quota, loaded.journey.travelClass)
            }
            reportLogger.startRun(
                profileName = loaded.name,
                fromCode = fromCode,
                toCode = toCode,
                trainNumber = loaded.journey.trainNumber.ifBlank { "manual" },
                travelClass = loaded.journey.travelClass,
                quota = loaded.journey.quota
            )
            appendLog(
                "Loaded '${loaded.name}': ${
                    mapScriptPayloadSummary(
                        loaded.journey.fromCode,
                        loaded.journey.toCode,
                        loaded.journey.date,
                        loaded.journey.quota
                    )
                }, class=${loaded.journey.travelClass}, train=${loaded.journey.trainNumber.ifBlank { "manual" }}"
            )
            _state.update {
                it.copy(
                    profileName = loaded.name,
                    irctcUserId = loaded.journey.username.trim(),
                    routeSummary = bookingRouteSummary(fromCode, toCode, loaded.journey.quota),
                    portalStage = PortalStage.LOADING,
                    bookingStage = BookingStage.RUNNING,
                    stageMessage = "Opening IRCTC portal for '${loaded.name}'",
                    validationErrors = validationErrors,
                    missingFields = missingTrain,
                    countdownLabel = countdown?.label.orEmpty(),
                    countdownTargetEpochMs = countdown?.epochMillis ?: 0L
                )
            }
            refreshSeatAvailability(force = false)
            val queuedUrl = pendingUrlForScript
            if (queuedUrl != null) {
                pendingUrlForScript = null
                onPageFinished(queuedUrl)
            }
        }
    }

    /**
     * Exact-journey availability key (master audit Part B): pair-wise
     * station derivation — the selected train's OWN segment when both
     * codes are present, else the journey pair; never mixed. Returns null
     * (pill hidden) for incomplete/invalid journeys rather than spinning.
     */
    private fun deriveSeatQuery(
        profile: BookingProfile
    ): com.quickbooking.app.data.remote.SeatQuery? {
        val j = profile.journey
        val trainNumber = j.trainNumber.trim().takeIf { isValidTrainNumber(it) }
            ?: j.selectedTrain?.number?.trim()?.takeIf { isValidTrainNumber(it) }
            ?: return null
        val date = Validation.normalizeDateForApi(j.date)
        if (date.isBlank()) return null
        val travelClass = j.travelClass.trim().uppercase(Locale.ROOT)
            .ifBlank { j.selectedTrain?.travelClass?.trim()?.uppercase(Locale.ROOT).orEmpty() }
        if (travelClass.isBlank()) return null
        val quota = com.quickbooking.app.data.model.quotaCode(j.quota)
        if (quota == "CURR_AVBL") return null
        val selFrom = Validation.extractStationCode(j.selectedTrain?.fromCode.orEmpty())
        val selTo = Validation.extractStationCode(j.selectedTrain?.toCode.orEmpty())
        val jFrom = Validation.extractStationCode(j.fromCode)
        val jTo = Validation.extractStationCode(j.toCode)
        val from = if (selFrom.isNotBlank() && selTo.isNotBlank()) selFrom else jFrom
        val to = if (selFrom.isNotBlank() && selTo.isNotBlank()) selTo else jTo
        val codeShape = Regex("^[A-Z0-9]{1,6}$")
        if (!codeShape.matches(from) || !codeShape.matches(to) || from == to) return null
        return com.quickbooking.app.data.remote.SeatQuery(
            trainNumber = trainNumber,
            dateDdMmYyyy = date,
            travelClass = travelClass,
            quotaCode = quota,
            fromCode = from,
            toCode = to
        )
    }

    /**
     * Refresh the seat pill for the active profile's exact journey.
     * Cancels any superseded request (generation guard: late responses for
     * an older query are discarded). Auto-refresh is skipped at terminal
     * payment stages; manual tap always allowed.
     */
    fun refreshSeatAvailability(force: Boolean = false) {
        val service = seatAvailability ?: return
        val profile = activeProfile ?: return
        val query = deriveSeatQuery(profile)
        if (query == null) {
            seatJob?.cancel()
            seatGeneration++
            _seatPill.value = com.quickbooking.app.data.remote.SeatPillState()
            return
        }
        val stage = _state.value.portalStage
        val terminal = stage == PortalStage.MANUAL_HANDOFF ||
            stage == PortalStage.PAYMENT_SELECTION ||
            stage == PortalStage.COMPLETED
        if (terminal && !force) return
        seatJob?.cancel()
        val generation = ++seatGeneration
        seatJob = viewModelScope.launch {
            val prev = _seatPill.value
            _seatPill.value = if (prev.query?.cacheKey == query.cacheKey) {
                prev.copy(
                    checking = true,
                    status = if (
                        prev.status == com.quickbooking.app.data.remote.SeatPillStatus.UNKNOWN ||
                            prev.status == com.quickbooking.app.data.remote.SeatPillStatus.ERROR
                    ) {
                        com.quickbooking.app.data.remote.SeatPillStatus.CHECKING
                    } else {
                        prev.status
                    }
                )
            } else {
                com.quickbooking.app.data.remote.SeatPillState(
                    query = query,
                    status = com.quickbooking.app.data.remote.SeatPillStatus.CHECKING,
                    checking = true,
                    sourceLabel = prev.sourceLabel
                )
            }
            val result = service.load(query, forceRefresh = force)
            if (generation != seatGeneration) return@launch
            _seatPill.value = result
        }
    }

    /** Pill tap = user-directed refresh (always allowed, incl. terminal stages). */
    fun onSeatPillTapped() = refreshSeatAvailability(force = true)

    fun dismissInitialOverlay() {
        _state.update { it.copy(showInitialOverlay = false) }
    }

    fun onPageStarted(url: String) {
        // A fresh navigation means a live renderer again (post-recreate).
        _rendererGone.value = false
        // New navigation: any Akamai proxy-block signal from the PREVIOUS load
        // is stale. (Cleared here, not onPageFinished: Chromium reports the
        // HTTP error before finishing the blocked load, so clearing on finish
        // would erase the banner immediately.)
        clearProxyBlock()
        // Stuck-spinner is page-scoped: a new navigation resets it. The
        // Client-IP signal deliberately survives (error-page commits are a
        // second navigation, same loop hazard as httpErrorState below).
        _stuckSpinner.value = false
        // NOTE: httpErrorState is intentionally NOT cleared here. Chromium
        // commits the error page as a second navigation (onPageStarted again),
        // which used to erase the overlay in a loop. It clears only via the
        // overlay actions / clearHttpError() / retryRequested().
        if (_slotStatus.value != SlotStatus.BOOKED) {
            _slotStatus.value = SlotStatus.RUNNING
        }
        // Captcha magnifier belongs to the previous page's captcha field.
        _captchaContext.value = null
        _captchaBitmap.value = null
        // QR belongs to the previous page too; new navigation may show a new one.
        _qrCodeDataUrl.value = null
        _qrSourceUrl.value = null
        gatewayInjectionTriggered = false
        val sensitive = AutoFillEngine.isSensitiveRoute(url)
        val isPaymentSelectRoute = sensitive &&
            AutoFillEngine.isPaymentSelectionRoute(url) &&
            activeProfile?.payment?.fillManually == false
        val isGatewayRoute = AutoFillEngine.isPaymentGatewayRoute(url)
        val allowGatewayNow = isGatewayRoute && activeProfile?.payment?.fillManually == false
        val allowGatewayEffective = allowGatewayNow && !automationPausedByUserToggle
        val keepManualPause = _state.value.isAutomationPaused &&
            _state.value.portalStage == PortalStage.MANUAL_HANDOFF
        val allowSelectNow = isPaymentSelectRoute && !keepManualPause
        // A gateway page with fillManually=true keeps the manual handoff even
        // when the loose sensitive substring check misses the gateway host.
        val shouldHandoff = (sensitive || isGatewayRoute) && !allowSelectNow && !allowGatewayEffective
        var didHandoff = false
        _state.update { cur ->
            didHandoff = activeProfile != null && shouldHandoff
            cur.copy(
                currentUrl = url,
                isPageLoading = true,
                portalStage = when {
                    allowGatewayEffective -> PortalStage.PAYMENT_SELECTION
                    allowSelectNow -> PortalStage.PAYMENT_SELECTION
                    shouldHandoff -> PortalStage.MANUAL_HANDOFF
                    else -> PortalStage.LOADING
                },
                bookingStage = when {
                    allowGatewayEffective -> BookingStage.RUNNING
                    shouldHandoff -> BookingStage.SENSITIVE_HALT
                    else -> cur.bookingStage
                },
                isAutomationPaused = when {
                    allowGatewayEffective -> false
                    shouldHandoff -> true
                    else -> cur.isAutomationPaused
                },
                stageMessage = when {
                    allowGatewayEffective -> "Payment gateway — continuing automation"
                    allowSelectNow -> "Payment Methods — selecting saved payment option"
                    shouldHandoff -> "Payment / sensitive step — finish manually"
                    else -> "Loading $url"
                }
            )
        }
        if (didHandoff) {
            markPaymentHandoffOnce("Payment / sensitive route reached — manual handoff", url)
        }
    }

    fun onPageFinished(url: String) {
        Log.w("QBVM", "onPageFinished url=$url httpError=${_httpErrorState.value}")
        // Never run automation on Chromium error pages (chrome-error://):
        // pause immediately instead of injecting login/search scripts.
        if (url.startsWith("chrome-error://", ignoreCase = true)) {
            appendLog("Page failed to load (chrome-error) — automation paused")
            _state.update {
                it.copy(
                    currentUrl = url,
                    isPageLoading = false,
                    isAutomationPaused = true,
                    stageMessage = "Page failed to load — automation paused"
                )
            }
            return
        }
        // HTTP error fired during this load (403/429/5xx/timeout): the error
        // document must NEVER receive automation scripts, must not count as a
        // successful portal seed, and the Compose recovery overlay stays up.
        if (_httpErrorState.value != null) {
            appendLog("HTTP ${ _httpErrorState.value } on $url — automation paused (recovery overlay)")
            _state.update {
                it.copy(
                    currentUrl = url,
                    isPageLoading = false,
                    isAutomationPaused = true,
                    stageMessage = "IRCTC refused this session — use recovery actions below"
                )
            }
            return
        }
        if (url == "https://www.irctc.co.in/nget/" ||
            url == "https://www.irctc.co.in/nget"
        ) {
            _portalReady.value = true
        }
        if (_slotStatus.value != SlotStatus.BOOKED) {
            _slotStatus.value = SlotStatus.RUNNING
        }
        if (activeProfile == null) {
            pendingUrlForScript = url
            _state.update { it.copy(currentUrl = url, isPageLoading = false) }
            return
        }
        val sensitive = AutoFillEngine.isSensitiveRoute(url)
        val isPaymentSelectRoute = sensitive &&
            AutoFillEngine.isPaymentSelectionRoute(url) &&
            activeProfile?.payment?.fillManually == false
        val isGatewayRoute = AutoFillEngine.isPaymentGatewayRoute(url)
        val allowGatewayNow = isGatewayRoute && activeProfile?.payment?.fillManually == false
        val allowGatewayEffective = allowGatewayNow && !automationPausedByUserToggle
        val keepManualPause = _state.value.isAutomationPaused &&
            _state.value.portalStage == PortalStage.MANUAL_HANDOFF
        val shouldHandoff = (sensitive || isGatewayRoute) &&
            !allowGatewayEffective &&
            (!isPaymentSelectRoute || keepManualPause)
        if (shouldHandoff) {
            appendLog("Sensitive/payment route reached ($url) — automation paused")
            markPaymentHandoffOnce("Sensitive route reached — manual payment handoff", url)
            _state.update {
                it.copy(
                    currentUrl = url,
                    isPageLoading = false,
                    showInitialOverlay = false,
                    isAutomationPaused = true,
                    portalStage = PortalStage.MANUAL_HANDOFF,
                    bookingStage = BookingStage.SENSITIVE_HALT,
                    stageMessage = "Sensitive route detected — complete payment manually"
                )
            }
            return
        }
        if (allowGatewayEffective) {
            // External gateway: do not pause. Clear any sensitive-pause latch
            // we set ourselves, then inject the script so the gateway branch
            // (e.g. Paytm "Select a UPI APP") can run. The once-guard mirrors
            // paymentSelectionTriggered; it is reset in onPageStarted/retry.
            _state.update {
                it.copy(
                    currentUrl = url,
                    isPageLoading = false,
                    portalStage = PortalStage.PAYMENT_SELECTION,
                    bookingStage = BookingStage.RUNNING,
                    isAutomationPaused = false,
                    stageMessage = "Payment gateway — continuing automation"
                )
            }
            if (!gatewayInjectionTriggered) {
                gatewayInjectionTriggered = true
                triggerAutoFill()
            }
            return
        }
        _state.update {
            it.copy(currentUrl = url, isPageLoading = false)
        }
        if (isPaymentSelectRoute) {
            if (!paymentSelectionTriggered) {
                paymentSelectionTriggered = true
                triggerAutoFill()
            }
            return
        }
        triggerAutoFill()
    }

    fun onProgress(progress: Int) {
        _state.update { it.copy(progress = progress) }
    }

    fun onUrlChanged(url: String) {
        _state.update { it.copy(currentUrl = url) }
    }

    /** Latest IRCTC server-clock offset (ms) from the UI clock sync; baked into
     *  every subsequently injected script so Tatkal waits use server time. */
    private val _irctcPageClock = MutableStateFlow<IrctcPageClockSample?>(null)

    /** Latest IRCTC page-header clock observation (AutoFillScript
     *  `irctcClock` events). The booking screen mirrors this into its
     *  local countdown/clock state and persists it cross-process. */
    val irctcPageClock: StateFlow<IrctcPageClockSample?> = _irctcPageClock.asStateFlow()

    fun setServerOffsetMs(v: Long) {
        val delta = kotlin.math.abs(v - serverOffsetMs)
        serverOffsetMs = v
        // A materially corrected clock invalidates the previously computed
        // pre-warm delay: reschedule from the new offset.
        if (delta > 250L && preWarmJob?.isActive == true) {
            preWarmJob?.cancel()
            preWarmJob = null
            maybeDeferForPreWarm()
        }
    }

    /**
     * True while a Tatkal pre-warm login is armed but its window has not opened
     * yet. Only Tatkal quotas (TQ/PT) defer; GN injects immediately.
     */
    fun isPreWarmPending(): Boolean {
        val p = activeProfile ?: return false
        if (!p.journey.preWarmLogin) return false
        if (!TatkalPreWarm.isTatkalWindow(p.journey.travelClass, p.journey.quota)) return false
        val openMs = journeyWindowOpenMs(p) ?: return false
        // Journey-aware (fix): defer only while THIS journey's opening is
        // still ahead. The old generic isWithinWindow (+60min cap) deferred
        // launches after open+60min to TOMORROW's window, freezing 1/6 Init
        // even though tatkal booking for this journey is already open.
        return TatkalPreWarm.isJourneyWindowPending(
            System.currentTimeMillis() + serverOffsetMs, openMs
        )
    }

    /** This journey's tatkal opening instant on the IRCTC server clock. */
    private fun journeyWindowOpenMs(p: BookingProfile): Long? {
        val journeyDate = Validation.parseDate(p.journey.date) ?: return null
        return BookingCountdown.targetFor(
            journeyDate, p.journey.quota, p.journey.travelClass
        )?.epochMillis
    }

    /**
     * If pre-warm is pending, latch the deferred state/label and schedule one
     * delayed injection at the pre-warm window start. Returns true when the
     * caller must NOT inject now. Safe to call repeatedly (single job).
     */
    private fun maybeDeferForPreWarm(): Boolean {
        if (!isPreWarmPending()) {
            if (_preWarmDeferred.value) {
                _preWarmDeferred.value = false
                _preWarmLabel.value = ""
            }
            return false
        }
        val p = activeProfile ?: return false
        val now = System.currentTimeMillis()
        val openMs = journeyWindowOpenMs(p) ?: return false
        val startMs = openMs - serverOffsetMs - TatkalPreWarm.LEAD_MINUTES * 60_000L
        val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
        val at = Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault()).format(timeFmt)
        val label = "Pre-warm: login at $at (${TatkalPreWarm.LEAD_MINUTES} min before open)"
        val wasDeferred = _preWarmDeferred.value
        _preWarmDeferred.value = true
        _preWarmLabel.value = label
        _state.update { it.copy(stageMessage = label) }
        if (!wasDeferred) {
            appendLog(label)
        }
        if (preWarmJob?.isActive != true) {
            preWarmJob = viewModelScope.launch {
                delay((startMs - System.currentTimeMillis()).coerceAtLeast(0L))
                _preWarmDeferred.value = false
                _preWarmLabel.value = ""
                appendLog("Pre-warm window reached — starting login now")
                triggerAutoFill(force = true)
            }
        }
        return true
    }

    private fun clearPreWarmDeferral() {
        preWarmJob?.cancel()
        preWarmJob = null
        _preWarmDeferred.value = false
        _preWarmLabel.value = ""
    }

    fun triggerAutoFill(force: Boolean = false) {
        if (_state.value.currentUrl.startsWith("chrome-error://", ignoreCase = true)) {
            appendLog("Automation paused: error page (chrome-error)")
            return
        }
        if (_httpErrorState.value != null) {
            appendLog("Automation paused: HTTP error page")
            return
        }
        val profile = activeProfile ?: return
        // Automatic injection sites defer for Tatkal pre-warm; an explicit
        // user retry/resume passes force=true and injects immediately.
        if (!force && maybeDeferForPreWarm()) return
        val cur = _state.value
        if (cur.validationErrors.isNotEmpty()) {
            val first = cur.validationErrors.first()
            appendLog("Auto-fill blocked: $first")
            _state.update {
                it.copy(
                    isAutomationPaused = true,
                    stageMessage = "Fix the saved form first: $first"
                )
            }
            return
        }
        val onIrctc = AutoFillEngine.isIrctcHost(cur.currentUrl)
        val onGateway = AutoFillEngine.isPaymentGatewayRoute(cur.currentUrl) && !profile.payment.fillManually
        val allowPaymentPick = AutoFillEngine.isPaymentSelectionRoute(cur.currentUrl) && !profile.payment.fillManually
        if ((!onIrctc && !onGateway) || cur.isAutomationPaused ||
            (AutoFillEngine.isSensitiveRoute(cur.currentUrl) && !onGateway && !allowPaymentPick)
        ) {
            return
        }
        _scriptToInject.value = engine.buildScript(profile, serverOffsetMs, _qrPayOverride.value)
    }

    fun retryRequested() {
        clearHttpError()
        clearIpIssueSignals()
        _fareExceed.value = null
        paymentSelectionTriggered = false
        gatewayInjectionTriggered = false
        automationPausedByUserToggle = false
        paymentHandoffReported = false
        _state.update {
            it.copy(
                isAutomationPaused = false,
                isStalled = false,
                bookingStage = BookingStage.RUNNING,
                stageMessage = "Re-running IRCTC auto-fill"
            )
        }
        appendLog("Manual retry requested")
        _fallbackSuggestion.value = null
        clearPreWarmDeferral()
        triggerAutoFill(force = true)
    }

    fun clearLogs() {
        WebLog.clear()
        _state.update { it.copy(debugLogs = emptyList()) }
    }

    fun togglePause() {
        // Direct user toggle supersedes any Pre-Warm pause state.
        _warmPaused.value = false
        val paused = !_state.value.isAutomationPaused
        automationPausedByUserToggle = paused
        _state.update {
            it.copy(
                isAutomationPaused = paused,
                bookingStage = if (paused) BookingStage.SENSITIVE_HALT else BookingStage.RUNNING,
                stageMessage = if (paused) "Auto-fill paused — manual mode" else "Resuming auto-fill"
            )
        }
        appendLog(if (paused) "Auto-fill paused by user" else "Auto-fill resumed by user")
        if (!paused) {
            clearPreWarmDeferral()
            triggerAutoFill(force = true)
        }
    }

    fun consumeScript() {
        _scriptToInject.value = null
    }

    fun consumeKeepAliveScript() {
        _keepAliveScript.value = null
    }

    /** Writes the magnifier-bar reading into the visible captcha field via the
     *  page-side `window.__qbSetCaptcha` hook (Gson-quoted for safety). */
    fun onCaptchaInput(text: String) {
        _scriptToInject.value =
            "window.__qbSetCaptcha && window.__qbSetCaptcha(" + gson.toJson(text) + ")"
    }

    fun applyFallback() {
        val sug = _fallbackSuggestion.value ?: return
        val prof = activeProfile ?: return
        val modified = prof.copy(
            journey = prof.journey.copy(
                trainNumber = sug.trainNumber,
                trainName = sug.trainName.ifBlank { prof.journey.backupTrainName },
                travelClass = sug.travelClass.ifBlank { prof.journey.travelClass },
                selectedTrain = null
            )
        )
        activeProfile = modified
        _fallbackSuggestion.value = null
        val payload = BookingPayloadBuilder.fromProfile(modified, serverOffsetMs, _qrPayOverride.value)
        _scriptToInject.value = AutoFillScript.build(payload)
        appendLog(
            "Switched to backup train ${sug.trainNumber}" +
                " (${sug.travelClass.ifBlank { modified.journey.travelClass }})"
        )
        _state.update {
            it.copy(
                showInitialOverlay = false,
                stageMessage = "Backup applied: ${sug.trainNumber} · " +
                    sug.travelClass.ifBlank { modified.journey.travelClass }
            )
        }
        // Backup train/class changed the journey: pill must re-derive its
        // exact query (never show the primary train's seats for the backup).
        refreshSeatAvailability(force = false)
    }

    fun dismissFallback() {
        _fallbackSuggestion.value = null
        appendLog("Backup suggestion dismissed")
    }

    /** Exit proxy for ping probes (set by the hosting screen from the slot
     *  config) so latency measurement uses the same route as the WebView
     *  instead of leaking to the main IP. Null = direct. */
    @Volatile
    var pingProxy: java.net.Proxy? = null

    fun startPingLoop() {
        if (pingJob?.isActive == true) return
        pingJob = viewModelScope.launch {
            refreshPingNowInternal()
            while (isActive) {
                delay(20_000L)
                refreshPingNowInternal()
            }
        }
    }

    fun stopPingLoop() {
        pingJob?.cancel()
        pingJob = null
    }

    fun refreshPingNow() {
        viewModelScope.launch { refreshPingNowInternal() }
    }

    private suspend fun refreshPingNowInternal() {
        _pingMs.value = withContext(Dispatchers.IO) { measureIrctcPingMs() }
    }

    private fun measureIrctcPingMs(): Long? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://www.irctc.co.in/")
            conn = ((pingProxy?.let { url.openConnection(it) } ?: url.openConnection())
                as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 4000
                readTimeout = 4000
                useCaches = false
                requestMethod = "GET"
            }
            val t0 = System.nanoTime()
            conn.responseCode
            ((System.nanoTime() - t0) / 1_000_000L).also { if (it < 0L) return null }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun startKeepAliveLoopIfNeeded() {
        if (keepAliveJob?.isActive == true) return
        if (activeProfile?.journey?.preWarmLogin != true) return
        keepAliveJob = viewModelScope.launch {
            while (isActive) {
                delay(60_000L)
                val prof = activeProfile ?: break
                if (!prof.journey.preWarmLogin) break
                // Only keep the IRCTC session warm; never ping gateways/other hosts.
                if (AutoFillEngine.isIrctcHost(_state.value.currentUrl)) {
                    _keepAliveScript.value =
                        "fetch(location.href,{method:'HEAD',cache:'no-store'}).catch(function(){});"
                }
            }
        }
    }

    override fun onCleared() {
        stopPingLoop()
        seatJob?.cancel()
        seatJob = null
        preWarmJob?.cancel()
        preWarmJob = null
        keepAliveJob?.cancel()
        keepAliveJob = null
        super.onCleared()
    }

    /** Auto-saves a confirmed booking to the PNR Vault (deduped by PNR in the store). */
    private fun savePnrToVault(pnr: String, extras: Map<String, String> = emptyMap()) {
        val vault = pnrVault ?: return
        val prof = activeProfile ?: return
        val cleanPnr = pnr.filter { it.isDigit() }
        if (cleanPnr.length != 10) return
        val j = prof.journey
        fun ex(key: String): String = extras[key].orEmpty().trim()
        val record = PnrRecord(
            pnr = cleanPnr,
            trainNumber = ex("trainNumber").ifBlank { j.trainNumber.trim() },
            trainName = ex("trainName").ifBlank { j.trainName.trim() },
            fromCode = ex("fromCode").ifBlank { j.fromCode },
            fromName = j.fromName,
            toCode = ex("toCode").ifBlank { j.toCode },
            toName = j.toName,
            date = ex("date").ifBlank { j.date },
            fare = ex("fare").ifBlank { j.selectedTrain?.fare.orEmpty() },
            status = ex("statusText").ifBlank { "Booked" },
            travelClass = ex("travelClass").ifBlank { j.travelClass.trim() }.takeIf { it.isNotBlank() },
            quota = ex("quota").ifBlank { j.quota.trim() }.takeIf { it.isNotBlank() },
            coachBerth = ex("coachBerth").takeIf { it.isNotBlank() },
            passengerSummary = prof.passengers.joinToString(", ") { it.name.trim() }.trim()
        )
        viewModelScope.launch {
            runCatching { vault.upsert(record) }
            appendLog("PNR saved to Vault: $cleanPnr")
        }
    }

    fun onScriptEvent(type: String, payload: String) {
        when (type.lowercase()) {
            "log" -> appendLog(payload)
            "irctcclock" -> {
                // Payload "<headerText>|<jsNowMs>": the page clock sampled
                // in-page (JS Date.now() at extraction) vs IRCTC's own
                // rendered IST time — the Tatkal authority.
                val parts = payload.split("|", limit = 2)
                val text = parts.getOrNull(0).orEmpty().trim()
                val jsNowMs = parts.getOrNull(1)?.trim()?.toLongOrNull()
                if (text.isNotEmpty() && jsNowMs != null) {
                    val pageMs = IrctcPageClock.parseHeaderClockText(text, jsNowMs)
                    val offset = pageMs?.let {
                        IrctcPageClock.offsetFromPageTime(it, jsNowMs)
                    }
                    if (offset != null && IrctcPageClock.isSaneOffset(offset)) {
                        _irctcPageClock.value = IrctcPageClockSample(
                            offsetMs = offset,
                            receivedElapsedMs = android.os.SystemClock.elapsedRealtime()
                        )
                        setServerOffsetMs(offset)
                        appendLog(
                            "IRCTC page clock: offset ${IrctcPageClock.formatDelta(offset)} " +
                                "($offset ms)"
                        )
                    }
                }
            }
            "irctcclockapi" -> {
                // Payload "<epochMs>|<nowMs>": epoch sampled from IRCTC's
                // clock API in-page vs JS Date.now() at extraction. Epochs
                // below 1e11 are seconds (10 digits) and are scaled to ms.
                val parts = payload.split("|", limit = 2)
                val rawEpoch = parts.getOrNull(0)?.trim()?.toLongOrNull()
                    ?: parts.getOrNull(0)?.trim()?.toDoubleOrNull()?.toLong()
                val nowMs = parts.getOrNull(1)?.trim()?.toLongOrNull()
                    ?: parts.getOrNull(1)?.trim()?.toDoubleOrNull()?.toLong()
                if (rawEpoch != null && nowMs != null) {
                    val epochMs = if (rawEpoch < 100_000_000_000L) rawEpoch * 1000L else rawEpoch
                    val offset = IrctcPageClock.offsetFromPageTime(epochMs, nowMs)
                    // Consistency gate: API timestamps can come from
                    // Akamai-cached eticketing responses (edge time ≈
                    // device time). Once a DOM/backend base exists, only
                    // API samples agreeing within ±2s may refine it —
                    // a lone cached +0.4s must never drag the Tier-1
                    // backend offset (+8s class) back to CDN time.
                    val backendBaseMs = NtpClockSync.calibration()
                        ?.takeIf { it.source == NtpClockSync.Source.IRCTC_BACKEND }
                        ?.baseOffsetMs
                    val apiConsistent =
                        IrctcPageClock.apiSampleConsistent(offset, backendBaseMs)
                    if (IrctcPageClock.isSaneOffset(offset) && apiConsistent) {
                        _irctcPageClock.value = IrctcPageClockSample(
                            offsetMs = offset,
                            receivedElapsedMs = android.os.SystemClock.elapsedRealtime(),
                            fromApi = true
                        )
                        setServerOffsetMs(offset)
                        appendLog(
                            "IRCTC API clock: offset ${IrctcPageClock.formatDelta(offset)} " +
                                "($offset ms)"
                        )
                    }
                }
            }
            "avl" -> {
                val trimmed = payload.trim()
                if (trimmed.isNotEmpty() && _state.value.availabilityStatus != trimmed) {
                    _state.update { it.copy(availabilityStatus = trimmed) }
                    appendLog("Availability: $trimmed")
                }
            }
            "elapsed" -> {
                payload.trim().toIntOrNull()?.let { sec ->
                    _state.update { it.copy(elapsedSeconds = sec) }
                }
            }
            "http_error" -> {
                Log.w("QBVM", "http_error event payload=$payload")
                payload.trim().toIntOrNull()?.let { code ->
                    // A generic load failure (0) must not downgrade a real
                    // HTTP status already recorded for this load.
                    if (code == 0 && (_httpErrorState.value ?: 0) >= 400) {
                        // keep existing >=400 code
                    } else if (code >= 400 || code == 0) {
                        _httpErrorState.value = code
                        appendLog(
                            if (code == 0) "Page load failed (slot WebView)"
                            else "HTTP error $code (slot WebView)"
                        )
                        // Pause NOW (master audit D4): the manager suppresses
                        // the VM finish callback for failed loads, so without
                        // this an already-injected script would keep running
                        // on the error document.
                        _state.update {
                            it.copy(isAutomationPaused = true, isPageLoading = false)
                        }
                    }
                }
            }
            "page_ok" -> {
                clearIpIssueSignals()
                pageOkAtMs = System.currentTimeMillis()
                // Successful non-error finish reached the VM (manager gates
                // failed loads out): clear the HTTP-error latch so a good
                // page the user navigated to is not trapped behind the
                // recovery overlay forever (master audit D4.1).
                val u = payload.trim()
                if (u.startsWith("http://", ignoreCase = true) ||
                    u.startsWith("https://", ignoreCase = true)
                ) {
                    if (_httpErrorState.value != null) {
                        _httpErrorState.value = null
                    }
                }
            }
            "renderer_gone" -> {
                _rendererGone.value = true
                _state.update {
                    it.copy(isAutomationPaused = true, isPageLoading = false)
                }
                appendLog("WebView renderer died — recreated view required (cookies preserved)")
                Log.w("QBVM", "renderer_gone event received")
            }
            "proxy_blocked" -> {
                val parts = payload.split("|")
                val code = parts.getOrNull(1)?.toIntOrNull() ?: 0
                val viaProxy = parts.getOrNull(2)?.equals("proxy", ignoreCase = true) == true
                // DOM-text detections carry code 0/unknown: keep the last real
                // HTTP code, otherwise report unknown (0). Never fabricate a
                // 403 — a DOM "Access Denied" with no status is not evidence
                // of HTTP 403, and must not be classified as one.
                val effectiveCode = if (code > 0) code
                else _proxyBlock.value.httpCode.takeIf { it > 0 } ?: 0
                setProxyBlock(
                    ProxyBlockInfo(active = true, httpCode = effectiveCode, viaProxy = viaProxy)
                )
                appendLog(
                    if (effectiveCode > 0) "IRCTC blocked session (Akamai) HTTP $effectiveCode viaProxy=$viaProxy"
                    else "IRCTC blocked session (Akamai, HTTP status unknown) viaProxy=$viaProxy"
                )
            }
            "overlay_done" -> {
                _state.update { it.copy(showInitialOverlay = false) }
            }
            "stage" -> {
                val parts = payload.split("|", limit = 2)
                val code = parts.getOrNull(0).orEmpty().uppercase()
                val msg = parts.getOrNull(1).orEmpty().ifBlank { code }
                val portal = when (code) {
                    "LOADING" -> PortalStage.LOADING
                    "DISMISSING_POPUPS" -> PortalStage.DISMISSING_POPUPS
                    "LOGIN" -> PortalStage.LOGIN
                    "JOURNEY_SEARCH" -> PortalStage.JOURNEY_SEARCH
                    "TRAIN_SELECTION" -> PortalStage.TRAIN_SELECTION
                    "PASSENGER_DETAILS" -> PortalStage.PASSENGER_DETAILS
                    "REVIEW_JOURNEY" -> PortalStage.REVIEW_JOURNEY
                    "PAYMENT_SELECTION" -> PortalStage.PAYMENT_SELECTION
                    "MANUAL_HANDOFF" -> PortalStage.MANUAL_HANDOFF
                    "COMPLETED" -> PortalStage.COMPLETED
                    else -> _state.value.portalStage
                }
                _state.update {
                    it.copy(
                        portalStage = portal,
                        stageMessage = msg,
                        showInitialOverlay = false
                    )
                }
                if (code == "COMPLETED") {
                    markPaymentHandoffOnce(msg, _state.value.currentUrl)
                }
                appendLog("[$code] $msg")
            }
            "upi_return" -> {
                // ActivityResultLauncher callback after the UPI PIN flow: the
                // WebView is foreground again; show payment progress immediately
                // and let the post-payment page scan decide the final outcome.
                val parsed = runCatching {
                    val obj = JsonParser.parseString(payload).asJsonObject
                    Triple(
                        runCatching {
                            UpiPaymentStatus.valueOf(obj.optString("status").uppercase())
                        }.getOrDefault(UpiPaymentStatus.UNKNOWN),
                        obj.optString("txnRef"),
                        obj.optString("message")
                    )
                }.getOrNull()
                val status = parsed?.first ?: UpiPaymentStatus.UNKNOWN
                val txnRef = parsed?.second.orEmpty()
                val detail = parsed?.third.orEmpty().ifBlank {
                    when (status) {
                        UpiPaymentStatus.SUCCESS, UpiPaymentStatus.SUBMITTED ->
                            "Payment completed — checking IRCTC ticket confirmation..."
                        UpiPaymentStatus.FAILURE, UpiPaymentStatus.CANCELLED ->
                            "Payment failed/cancelled"
                        UpiPaymentStatus.UNKNOWN ->
                            "Returned from UPI app — checking IRCTC ticket confirmation..."
                    }
                }
                val msg = if (txnRef.isNotBlank() && !detail.contains(txnRef)) {
                    "$detail (Ref: $txnRef)"
                } else {
                    detail
                }
                val failed = status == UpiPaymentStatus.FAILURE || status == UpiPaymentStatus.CANCELLED
                appendLog("UPI return [$status]: $msg")
                _state.update {
                    it.copy(
                        upiStatus = status,
                        paymentBannerMessage = msg,
                        paymentBannerTick = it.paymentBannerTick + 1,
                        attentionTick = it.attentionTick + 1,
                        portalStage = if (failed) PortalStage.ERROR else PortalStage.PAYMENT_SELECTION,
                        bookingStage = if (failed) BookingStage.FAILED else BookingStage.RUNNING,
                        isAutomationPaused = false,
                        stageMessage = msg
                    )
                }
            }
            "payment_outcome" -> {
                val parsed = runCatching {
                    val obj = JsonParser.parseString(payload).asJsonObject
                    val extras = mutableMapOf<String, String>()
                    for (k in listOf(
                        "trainNumber", "trainName", "date", "coachBerth", "travelClass",
                        "quota", "fromCode", "toCode", "fare", "statusText"
                    )) {
                        val v = obj.optString(k)
                        if (v.isNotBlank()) extras[k] = v
                    }
                    Triple(
                        runCatching {
                            PaymentOutcomeKind.valueOf(obj.optString("kind").uppercase())
                        }.getOrDefault(PaymentOutcomeKind.UNKNOWN),
                        obj.optString("pnr"),
                        obj.optString("message")
                    ) to extras
                }.getOrNull()
                val kind = parsed?.first?.first ?: PaymentOutcomeKind.UNKNOWN
                val pnr = parsed?.first?.second.orEmpty()
                val pnrExtras = parsed?.second.orEmpty()
                val rawMsg = parsed?.first?.third.orEmpty().ifBlank {
                    when (kind) {
                        PaymentOutcomeKind.BOOKED -> if (pnr.isNotBlank()) "Ticket Booked! PNR: $pnr" else "Ticket Booked"
                        PaymentOutcomeKind.FAILED -> "Payment/Booking Failed"
                        PaymentOutcomeKind.PENDING ->
                            "Payment completed — checking IRCTC ticket confirmation..."
                        PaymentOutcomeKind.UNKNOWN -> ""
                    }
                }
                val msg = if (kind == PaymentOutcomeKind.FAILED) {
                    val reason = rawMsg.removePrefix("PAYMENT FAILED / PENDING:")
                        .removePrefix("Payment/Booking Failed:")
                        .trim().takeIf { it.isNotBlank() && it != rawMsg }?.take(140)
                    "NOT CONFIRMED • Payment Failed" + (reason?.let { ": $it" } ?: "")
                } else {
                    rawMsg
                }
                val alreadyShown = _state.value.paymentOutcomeKind == kind &&
                    _state.value.paymentPnr == pnr &&
                    _state.value.paymentBannerMessage == msg
                _slotStatus.value = when (kind) {
                    PaymentOutcomeKind.BOOKED -> SlotStatus.BOOKED
                    PaymentOutcomeKind.PENDING -> SlotStatus.PAYING
                    PaymentOutcomeKind.FAILED -> SlotStatus.IDLE
                    PaymentOutcomeKind.UNKNOWN -> _slotStatus.value
                }
                if (kind != PaymentOutcomeKind.UNKNOWN && msg.isNotBlank() && !alreadyShown) {
                    val terminal = kind == PaymentOutcomeKind.BOOKED || kind == PaymentOutcomeKind.FAILED
                    appendLog("Payment outcome [$kind]: $msg")
                    _state.update {
                        it.copy(
                            paymentOutcomeKind = kind,
                            paymentPnr = pnr,
                            paymentBannerMessage = msg,
                            paymentBannerTick = it.paymentBannerTick + 1,
                            attentionTick = if (terminal) it.attentionTick + 1 else it.attentionTick,
                            portalStage = when (kind) {
                                PaymentOutcomeKind.BOOKED -> PortalStage.COMPLETED
                                PaymentOutcomeKind.FAILED -> PortalStage.ERROR
                                else -> PortalStage.PAYMENT_SELECTION
                            },
                            bookingStage = when (kind) {
                                PaymentOutcomeKind.BOOKED -> BookingStage.COMPLETED
                                PaymentOutcomeKind.FAILED -> BookingStage.FAILED
                                else -> BookingStage.RUNNING
                            },
                            stageMessage = msg
                        )
                    }
                    if (kind == PaymentOutcomeKind.BOOKED) {
                        markPaymentHandoffOnce(msg, _state.value.currentUrl)
                        savePnrToVault(pnr, pnrExtras)
                    }
                }
            }
            "diag" -> {
                runCatching {
                    val obj = JsonParser.parseString(payload).asJsonObject
                    val stage = obj.optString("s")
                    val status = obj.optString("st").ifBlank { "PASS" }
                    val detail = obj.optString("d")
                    val url = obj.optString("url").ifBlank { _state.value.currentUrl }
                    if (stage.isNotBlank()) {
                        if (stage.equals(BookingPipelineStage.PAYMENT.name, ignoreCase = true) &&
                            !status.equals("FAIL", ignoreCase = true) &&
                            !status.equals("FAILED", ignoreCase = true) &&
                            !status.equals("ERROR", ignoreCase = true)
                        ) {
                            paymentHandoffReported = true
                        }
                        reportLogger.recordStage(stage, status, detail, url)
                    }
                }
            }
            "diag_error" -> {
                val parsed = runCatching {
                    val obj = JsonParser.parseString(payload).asJsonObject
                    Triple(
                        obj.optString("src").ifBlank { "js_error" },
                        obj.optString("msg"),
                        obj.optString("url").ifBlank { _state.value.currentUrl }
                    )
                }.getOrNull()
                val src = parsed?.first ?: "diag_error"
                val msg = parsed?.second?.ifBlank { payload } ?: payload
                val url = parsed?.third ?: _state.value.currentUrl
                if (msg.isNotBlank()) {
                    reportLogger.recordError(src, msg, url)
                    appendLog("DIAG ERROR [$src]: $msg ($url)")
                }
            }
            "dry_run" -> {
                _dryRunReached.value = true
                appendLog("Dry-run reached Pay & Book — payment NOT triggered")
                _state.update {
                    it.copy(
                        showInitialOverlay = false,
                        stageMessage = "Dry-run: reached Pay & Book — payment NOT triggered"
                    )
                }
            }
            "fallback_suggested" -> {
                val parsed = runCatching { JsonParser.parseString(payload).asJsonObject }.getOrNull()
                val tn = parsed?.optString("trainNumber").orEmpty()
                if (tn.isNotBlank()) {
                    val sug = FallbackSuggestion(
                        trainNumber = tn,
                        trainName = parsed?.optString("trainName").orEmpty(),
                        travelClass = parsed?.optString("travelClass")
                            ?.ifBlank { activeProfile?.journey?.travelClass.orEmpty() }
                            .orEmpty(),
                        reason = parsed?.optString("reason").orEmpty()
                            .ifBlank { "PRIMARY_UNAVAILABLE" }
                    )
                    _fallbackSuggestion.value = sug
                    appendLog(
                        "Primary unavailable — backup suggested: ${sug.trainNumber}" +
                            " ${sug.travelClass} (${sug.reason})"
                    )
                    if (activeProfile?.journey?.fallbackAutoSwitch == true) {
                        appendLog("Auto-switch to backup train ${sug.trainNumber} (fallbackAutoSwitch)")
                        applyFallback()
                    }
                }
            }
            "captcha" -> {
                val parsed = runCatching { JsonParser.parseString(payload).asJsonObject }.getOrNull()
                val ctx = parsed?.optString("context")?.uppercase(Locale.ROOT).orEmpty()
                val image = parsed?.optString("image").orEmpty()
                if (ctx.isBlank()) {
                    _captchaContext.value = null
                    _captchaBitmap.value = null
                } else {
                    _captchaContext.value = ctx
                    if (image.isBlank()) {
                        _captchaBitmap.value = null
                    } else {
                        val b64 = image.substringAfter(",", image)
                        viewModelScope.launch(Dispatchers.IO) {
                            val bmp = runCatching {
                                val bytes = Base64.decode(b64, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }.getOrNull()
                            if (bmp != null && _captchaContext.value == ctx) {
                                _captchaBitmap.value = bmp
                            }
                        }
                    }
                }
            }
            "qr_code" -> {
                val parsed = runCatching { JsonParser.parseString(payload).asJsonObject }.getOrNull()
                if (parsed != null) {
                    if (parsed.has("clear")) {
                        _qrCodeDataUrl.value = null
                        _qrSourceUrl.value = null
                    } else {
                        val dataUrl = parsed.optString("dataUrl")
                            .takeIf { it.startsWith("data:image") }
                        val src = parsed.optString("src").takeIf {
                            it.startsWith("https://", ignoreCase = true) ||
                                it.startsWith("http://", ignoreCase = true)
                        }
                        if (dataUrl != null) {
                            _qrCodeDataUrl.value = dataUrl
                            _qrSourceUrl.value = null
                        } else if (src != null) {
                            _qrSourceUrl.value = src
                            _qrCodeDataUrl.value = null
                        }
                    }
                }
            }
            "prefilled" -> {
                appendLog(payload)
                _state.update { it.copy(stageMessage = payload, showInitialOverlay = false) }
            }
            "attention" -> {
                _slotStatus.value = SlotStatus.CAPTCHA
                appendLog("ATTENTION: $payload")
                _state.update {
                    it.copy(
                        attentionTick = it.attentionTick + 1,
                        stageMessage = payload.ifBlank { it.stageMessage }
                    )
                }
            }
            "stall" -> {
                appendLog("IRCTC stalled at $payload — Step Retry available")
                _state.update {
                    it.copy(
                        isStalled = true,
                        stageMessage = "IRCTC stalled at $payload"
                    )
                }
            }
            "stall_clear" -> {
                _state.update { it.copy(isStalled = false) }
            }
            "fare_exceed" -> {
                val detail = runCatching {
                    val o = JsonParser.parseString(payload).asJsonObject
                    val perPax = o.get("perPax")?.let { if (it.isJsonNull) "" else it.asString }.orEmpty()
                    val limit = o.get("limit")?.let { if (it.isJsonNull) "" else it.asString }.orEmpty()
                    if (perPax.isNotBlank()) "₹$perPax > ₹$limit" else "Fare exceeds limit"
                }.getOrDefault("Fare exceeds limit")
                _fareExceed.value = detail
                appendLog("FARE LIMIT EXCEEDED: $detail — awaiting user decision")
            }
            "fare_surge_backup" -> {
                appendLog("FARE SURGE: switching to backup train/class")
                _fareExceed.value = null
                clearIpIssueSignals()
                val hadSuggestion = _fallbackSuggestion.value != null
                runCatching { applyFallback() }
                val applied = hadSuggestion
                if (applied) {
                    appendLog("Backup applied after fare surge — re-running auto-fill")
                    triggerAutoFill(force = true)
                }
            }
            "session_expired" -> {
                if (sessionReloginAttempts >= 2) {
                    appendLog("SESSION EXPIRED: auto-relogin budget exhausted (2) — manual login needed")
                    _state.update {
                        it.copy(
                            isAutomationPaused = true,
                            stageMessage = "Session expired — please login manually"
                        )
                    }
                } else {
                    sessionReloginAttempts++
                    appendLog(
                        "SESSION EXPIRED: re-authenticating " +
                            "(attempt $sessionReloginAttempts/2)"
                    )
                    _state.update {
                        it.copy(stageMessage = "Session expired — re-login (attempt $sessionReloginAttempts/2)")
                    }
                }
            }
            "ip_issue" -> {
                // IRCTC Client-IP/503 modal: record the reported IP and
                // pause blind retries (JS already halted its tick loop;
                // VM pause also blocks re-injection until recovery).
                val ip = runCatching {
                    JsonParser.parseString(payload).asJsonObject
                        .get("ip")?.let { if (it.isJsonNull) "" else it.asString.trim() }.orEmpty()
                }.getOrDefault("")
                if (_ipIssueSinceMs.value == 0L) { _ipIssueSinceMs.value = System.currentTimeMillis() }
                _ipIssueIp.value = ip
                appendLog("CLIENT-IP ISSUE ip=$ip — automation paused")
                _state.update {
                    it.copy(
                        isAutomationPaused = true,
                        stageMessage = if (ip.isNotBlank()) {
                            "Client IP issue $ip — fix IP before retrying"
                        } else {
                            "IRCTC Client IP issue — fix IP before retrying"
                        }
                    )
                }
            }
            "high_load" -> {
                // Transient high-load toast: SlotNetworkOrchestrator grants
                // at most ONE keep-session auto-retry (2.5s backoff, screen
                // effect), and only when no Client-IP issue is active. The
                // flagged-IP path above stays user-directed (paused).
                val used = _state.value.highLoadAutoRetriesUsed
                val ipIssueActive = _ipIssueIp.value.isNotBlank()
                if (SlotNetworkOrchestrator.shouldAutoRetryHighLoad(used, ipIssueActive)) {
                    appendLog("HIGH LOAD toast — one keep-session auto-retry scheduled")
                    _state.update { it.copy(highLoadTick = it.highLoadTick + 1) }
                } else {
                    appendLog("HIGH LOAD toast — auto-retry budget spent, paused for user")
                    _state.update {
                        it.copy(
                            isAutomationPaused = true,
                            stageMessage = "IRCTC high load — tap Retry to continue (Keep Session)"
                        )
                    }
                }
            }
            "stuck_spinner" -> {
                _stuckSpinner.value = true
                appendLog("Please Wait stuck >15s on passenger page")
            }
            "stuck_clear" -> {
                _stuckSpinner.value = false
            }
            "halted" -> {
                val msg = payload.ifBlank { "Manual action required (CAPTCHA / OTP / Payment)" }
                val curUrl = _state.value.currentUrl
                if (msg.contains("payment", ignoreCase = true) || AutoFillEngine.isSensitiveRoute(curUrl)) {
                    markPaymentHandoffOnce(msg, curUrl)
                }
                appendLog("HALTED: $msg")
                _state.update {
                    it.copy(
                        isAutomationPaused = true,
                        showInitialOverlay = false,
                        portalStage = PortalStage.MANUAL_HANDOFF,
                        bookingStage = BookingStage.SENSITIVE_HALT,
                        stageMessage = msg
                    )
                }
            }
            "error" -> {
                val curUrl = _state.value.currentUrl
                reportLogger.recordError("webview", payload.ifBlank { "Unknown error" }, curUrl)
                appendLog("ERROR: $payload")
                _state.update {
                    it.copy(
                        showInitialOverlay = false,
                        portalStage = PortalStage.ERROR,
                        bookingStage = BookingStage.FAILED,
                        stageMessage = payload
                    )
                }
            }
            else -> if (payload.isNotBlank()) appendLog("[$type] $payload")
        }
    }

    private fun markPaymentHandoffOnce(detail: String, url: String) {
        if (paymentHandoffReported) return
        paymentHandoffReported = true
        reportLogger.recordStage(
            BookingPipelineStage.PAYMENT.name,
            "PASS",
            detail,
            url
        )
    }

    private fun JsonObject.optString(key: String): String {
        val el = get(key) ?: return ""
        if (el.isJsonNull) return ""
        return runCatching { el.asString }.getOrElse { el.toString() }.trim()
    }

    private fun appendLog(msg: String) {
        WebLog.log("Booking", msg)
        _state.update { cur ->
            cur.copy(debugLogs = (cur.debugLogs + msg).takeLast(120))
        }
    }
}
