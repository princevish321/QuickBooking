package com.quickbooking.app.ui.slots

import android.content.Intent
import android.os.Bundle
import android.webkit.WebStorage
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.quickbooking.app.AppContainer
import com.quickbooking.app.MainActivity
import com.quickbooking.app.QuickBookingApp
import com.quickbooking.app.data.local.SlotStatusBus
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.formatCompactJourneyDate
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.model.ProxyPoolParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.QuickBookingTheme
import com.quickbooking.app.ui.theme.resolveDarkMode
import com.quickbooking.app.ui.theme.applyThemeSystemBars
import com.quickbooking.app.ui.theme.isDarkThemeResolved
import com.quickbooking.app.ui.theme.ThemePrefs
import com.quickbooking.app.ui.slots.SlotSurfaceService
import com.quickbooking.app.ui.webview.BookingViewModel
import com.quickbooking.app.ui.webview.SlotTelemetry
import com.quickbooking.app.ui.webview.BookingWebViewScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

/** Launches / brings-to-front the isolated per-slot booking activities. */
object SlotLaunch {
    const val EXTRA_FORM_ID = "slot_form_id"
    const val EXTRA_FORM_NAME = "slot_form_name"
    const val EXTRA_STAGGER_MS = "slot_stagger_ms"
    const val EXTRA_PREWARM = "slot_prewarm"

    fun activityClass(slot: Int): Class<*> {
        val classes = listOf(
            BookingSlot1Activity::class.java,
            BookingSlot2Activity::class.java,
            BookingSlot3Activity::class.java,
            BookingSlot4Activity::class.java
        )
        return classes[(slot - 1).coerceIn(0, classes.lastIndex)]
    }

    fun intent(
        context: android.content.Context,
        slot: Int,
        formId: String,
        formName: String,
        staggerMs: Long = 0L,
        preWarm: Boolean = false
    ): Intent =
        Intent(context, activityClass(slot)).apply {
            putExtra(EXTRA_FORM_ID, formId)
            putExtra(EXTRA_FORM_NAME, formName)
            // Always write both extras (even 0/false) so re-launching a
            // warm slot can never inherit a previous stagger/preWarm.
            putExtra(EXTRA_STAGGER_MS, staggerMs)
            putExtra(EXTRA_PREWARM, preWarm)
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

    /** Same as [intent] (name used by the UI layer to foreground a slot). */
    fun bringToFront(context: android.content.Context, slot: Int, formId: String, formName: String): Intent =
        intent(context, slot, formId, formName)

    fun gridIntent(context: android.content.Context): Intent =
        Intent(context, MultiSlotGridActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
}

/**
 * Shared host for the four slot activities (each runs in its own `:slotN`
 * process with its own WebView data dir). Applies the slot proxy before any
 * WebView is created, consumes a pending device reset (clearing cookies/auth),
 * and hosts the exact same [BookingWebViewScreen] as the main process.
 */
abstract class BookingSlotActivityBase : ComponentActivity() {

    abstract val slotIndex: Int

    private val formIdState = MutableStateFlow("")
    private val formNameState = MutableStateFlow("")
    private val staggerMsState = MutableStateFlow(0L)
    private val preWarmState = MutableStateFlow(false)
    private lateinit var container: AppContainer
    private val proxyExecutor = Executors.newSingleThreadExecutor()
    private var socksBridge: SocksBridge? = null
    private val slotReadyState = MutableStateFlow(false)
    private val proxyErrorState = MutableStateFlow<String?>(null)

    // Last applied slot snapshot (set at ready-gate completion). Nullable
    // sentinels mean "nothing applied yet", so a first onNewIntent before /
    // racing the onCreate gate always counts as changed and re-gates safely.
    private var lastFormId: String? = null
    private var lastLoadedUsername: String? = null
    private val boundUsernameState = MutableStateFlow("")

    @Volatile
    private var sessionLaunched: Boolean = false
    private var lastDeviceSeed: Long? = null
    private var lastProxy: ProxyConfig? = null
    private var lastPendingResetHandled: Boolean = false

    // Live 1-tap QR Pay commands from the grid poller ("qrpay_1"/"qrpay_0"
    // in slot_cmd_<n>.txt): applied to the composed ViewModel below, and
    // seeded from slot_qrpay_<n>.txt when the ViewModel is first created.
    private val qrOverrideState = MutableStateFlow<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialDark = resolveDarkMode(
            ThemePrefs.load(this),
            (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        )
        applyThemeSystemBars(initialDark)
        // Slot-label mode (ID Label vs Slot #) for this process's expanded
        // top subtitle; refreshed again on resume (main-process toggle).
        SlotLabelPrefs.initFromPrefs(this)
        // 1-tap QR Pay arming for this slot (grid tile / launch sheet).
        SlotQrPayPrefs.initFromPrefs(this)
        requestHighestRefreshRate()
        container = (applicationContext as QuickBookingApp).container
        // Fail closed (master audit): if this process could not apply its
        // WebView data-directory suffix, booking here would share the default
        // Chromium profile with other processes and corrupt sessions. Show
        // the blocked screen instead of creating any WebView.
        if ((applicationContext as? QuickBookingApp)?.let { QuickBookingApp.slotIsolationFailed } == true) {
            setContent {
                QuickBookingTheme {
                    ProxyBlockedScreen(
                        slot = slotIndex,
                        message = "This slot's isolated browser storage could not be applied, " +
                            "so booking is blocked to protect your sign-in sessions in other slots. " +
                            "Close and relaunch the slot.",
                        onRetry = { recreate() },
                        onOpenMain = { openMainActivity() },
                        onClose = { finish() }
                    )
                }
            }
            return
        }
        // Keep this slot process unthrottled while backgrounded.
        MultiSlotServiceManager.start(this)
        // Host the live SurfaceControlViewHost surface for this slot so the
        // main process (MultiSlotGridActivity) can bind each 2x2 quadrant
        // SurfaceView to it via setChildSurfacePackage. Runs in this :slotN
        // process (declared with android:process=":slotN" in the manifest).
        startSurfaceService()
        // Grid "×" close + recovery commands: drop any stale command files
        // from a PREVIOUS session synchronously, before any poller starts,
        // so a fresh activity can never execute a dead session's command.
        // NOTE: slot_cmd_<n>.txt is intentionally NOT deleted here: a pending
        // "close" for an unbound slot must survive activity recreation so the
        // poller below can honor it (see there). Recover commands are
        // epoch-guarded, so dropping stale ones here stays safe.
        runCatching { java.io.File(filesDir, "slot_recover_$slotIndex.txt").delete() }
        // Grid "×" close commands: the 2x2 grid (main process) drops a
        // slot_cmd_<n>.txt file in the shared files dir; poll + finish.
        lifecycleScope.launch {
            val cmdFile = java.io.File(filesDir, "slot_cmd_$slotIndex.txt")
            // Pending close from before this activity (re)started: honor it
            // ONLY when the grid has since unbound this slot (formId blank).
            // That distinguishes "user closed this slot, then Android
            // recreated the activity" (finish now; stale intent extras must
            // not resurrect it) from a stale close left by a previous bound
            // session (delete and proceed with the fresh launch).
            val pendingClose = runCatching {
                cmdFile.exists() && cmdFile.readText().trim() == "close"
            }.getOrDefault(false)
            runCatching { if (cmdFile.exists()) cmdFile.delete() }
            if (pendingClose) {
                runCatching { kotlinx.coroutines.withTimeoutOrNull(3000L) { container.slotConfigs.awaitLoad() } }
                val unbound = runCatching {
                    container.slotConfigs.cached(slotIndex).formId.isBlank()
                }.getOrDefault(false)
                if (unbound) {
                    runCatching { com.quickbooking.app.data.local.SlotStatusBus.clear(this@BookingSlotActivityBase, slotIndex) }
                    finish()
                    return@launch
                }
            }
            while (isActive) {
                val cmdText = runCatching {
                    if (cmdFile.exists()) cmdFile.readText().trim() else ""
                }.getOrDefault("")
                val isClose = cmdText == "close"
                if (isClose) {
                    runCatching { cmdFile.delete() }
                    runCatching { com.quickbooking.app.data.local.SlotStatusBus.clear(this@BookingSlotActivityBase, slotIndex) }
                    finish()
                    break
                }
                if (cmdText == "qrpay_1" || cmdText == "qrpay_0") {
                    runCatching { cmdFile.delete() }
                    qrOverrideState.value = cmdText == "qrpay_1"
                }
                kotlinx.coroutines.delay(2000)
            }
        }
        updateFormFromIntent(intent)
        // Load the slot config BEFORE any WebView exists in this process:
        // pending device resets wipe storage first, and the proxy (local
        // SOCKS5 bridge or direct rule) is initialized fail-closed. The
        // booking UI only renders once slotReadyState flips true.
        lifecycleScope.launch {
            // Cross-process DataStore can occasionally stall under lock
            // contention between slot processes: never wedge the ready gate.
            runCatching { kotlinx.coroutines.withTimeoutOrNull(3000L) { container.slotConfigs.awaitLoad() } }
            runCatching { kotlinx.coroutines.withTimeoutOrNull(3000L) { container.slotConfigs.reload() } }
            val cfg = container.slotConfigs.cached(slotIndex)
            // Identity gate: reload profiles from disk (cross-process edits
            // in the main process must be seen here), then wipe the previous
            // account's cookies/storage when the bound IRCTC username changed.
            val boundUsername = loadBoundUsername()
            val identityReset = resolveIdentityReset(boundUsername)
            if (cfg.pendingDeviceReset || identityReset) {
                // Await cookie wipe completion before advancing flags (see
                // onNewIntent gate): never consume the reset before it ran.
                withContext(Dispatchers.Main) {
                    com.quickbooking.app.ui.webview.CookieWipe.wipeAwait()
                }
                withContext(Dispatchers.IO) { clearSlotWebData() }
                if (cfg.pendingDeviceReset) container.slotConfigs.clearDeviceReset(slotIndex)
            }
            persistBoundUsername(boundUsername)
            val resolvedProxy = resolveUsableProxy(cfg)
            proxyErrorState.value = initProxy(resolvedProxy)
            lastFormId = formIdState.value
            lastDeviceSeed = cfg.deviceSeed
            lastProxy = resolvedProxy
            lastPendingResetHandled = cfg.pendingDeviceReset
            sessionLaunched = true
            slotReadyState.value = true
        }
        setContent {
            QuickBookingTheme {
                val formId by formIdState.collectAsState()
                val formName by formNameState.collectAsState()
                val configs by container.slotConfigs.configs.collectAsState()
                val loadedConfig = configs.firstOrNull { it.slot == slotIndex }
                    ?: container.slotConfigs.cached(slotIndex)
                val slotReady by slotReadyState.collectAsState()
                val proxyError by proxyErrorState.collectAsState()
                if (proxyError != null) {
                    ProxyBlockedScreen(
                        slot = slotIndex,
                        message = proxyError.orEmpty(),
                        onRetry = { recreate() },
                        onOpenMain = { openMainActivity() },
                        onClose = { finish() }
                    )
                } else if (!slotReady) {
                    GlassAmbientBackground {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            GlassCard {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    GlassAppEmblem(size = 48.dp)
                                    CircularProgressIndicator(color = Glass.Cyan)
                                    Text(
                                        text = "Preparing Slot $slotIndex…",
                                        color = Glass.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                } else if (formId.isBlank()) {
                    GlassAmbientBackground {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            GlassCard {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    GlassAppEmblem(size = 48.dp)
                                    Text(
                                        text = "Slot $slotIndex — no form bound",
                                        color = Glass.TextPrimary,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val subtitle = formName.ifBlank { loadedConfig.formName }
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            text = subtitle,
                                            color = Glass.Cyan,
                                            fontSize = 13.sp
                                        )
                                    }
                                    Text(
                                        text = "Bind a saved form to this slot from QuickBooking, then reopen the slot.",
                                        color = Glass.TextSecondary,
                                        fontSize = 13.sp
                                    )
                                    GlassPillButton(
                                        text = "Open QuickBooking",
                                        primary = true,
                                        onClick = { openMainActivity() }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val boundUsername by boundUsernameState.collectAsState()
                    key(formId + "_" + boundUsername) {
                        val vm: BookingViewModel = viewModel(
                            key = "slot${slotIndex}_${formId}_$boundUsername",
                            factory = simpleFactory {
                                var vmRef: BookingViewModel? = null
                                val createdVm = BookingViewModel(
                                    formId,
                                    container.profiles,
                                    container.reportSink,
                                    pnrVault = container.pnrVault,
                                    telemetryPublisher = { tel, profile ->
                                        vmRef?.let { publishTelemetrySnapshot(it, tel, profile) }
                                    },
                                    trainRepository = container.trains,
                                    initialQrPay = SlotQrPayPrefs.readSlotFile(
                                        this@BookingSlotActivityBase, slotIndex
                                    ) ?: true
                                )
                                vmRef = createdVm
                                createdVm
                            }
                        )
                        // Live 1-tap QR Pay commands from the grid tile.
                        val qrCmd by qrOverrideState.collectAsState()
                        LaunchedEffect(qrCmd) {
                            qrCmd?.let { vm.setQrPayOverride(it) }
                        }
                        BookingWebViewScreen(
                            preWarmMode = preWarmState.collectAsState().value,
                            viewModel = vm,
                            onBack = { finish() },
                            slotIndex = slotIndex,
                            onOpenSlotSettings = { _ -> },
                            initialLoadDelayMs = staggerMsState.collectAsState().value,
                            onNewDeviceAndReload = { newDeviceAndReload() },
                            onSwitchProxyDirect = { afterClear -> switchProxyToDirect(afterClear) },
                            onTryAnotherProxy = { tryAnotherProxy() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Zero-reload switch: a plain T1<->T2 foreground (same form, seed and
        // proxy, no pending reset) must NOT flip the ready gate — doing so
        // leaves composition, destroys the WebView and reloads the portal.
        // Only a real change (new form / device seed / proxy) or a pending
        // device reset re-runs the gate (ready=false BEFORE the wipe, so no
        // WebView exists while storage is cleared / proxy is re-routed).
        val intentFormId = if (intent.hasExtra(SlotLaunch.EXTRA_FORM_ID)) {
            intent.getStringExtra(SlotLaunch.EXTRA_FORM_ID).orEmpty()
        } else {
            null
        }
        // NOTE: no sync same-form early return here — a proxy saved while
        // the session is live must be detected by the gate below (which
        // returns untouched when form/seed/proxy/reset are all unchanged,
        // preserving zero-reload Expand for pure foreground switches).
        // Apply stagger/preWarm extras even on the unchanged-form fast path
        // below (they are read live by the composed screen via StateFlows).
        if (intent.hasExtra(SlotLaunch.EXTRA_STAGGER_MS)) {
            staggerMsState.value = intent.getLongExtra(SlotLaunch.EXTRA_STAGGER_MS, 0L)
        }
        if (intent.hasExtra(SlotLaunch.EXTRA_PREWARM)) {
            preWarmState.value = intent.getBooleanExtra(SlotLaunch.EXTRA_PREWARM, false)
        }
        lifecycleScope.launch {
            // Cross-process DataStore can occasionally stall under lock
            // contention between slot processes: never wedge the ready gate.
            runCatching { kotlinx.coroutines.withTimeoutOrNull(3000L) { container.slotConfigs.awaitLoad() } }
            runCatching { kotlinx.coroutines.withTimeoutOrNull(3000L) { container.slotConfigs.reload() } }
            val cfg = container.slotConfigs.cached(slotIndex)
            val boundUsername = loadBoundUsername(intentFormId ?: formIdState.value)
            val identityReset = resolveIdentityReset(boundUsername)
            val identityChanged = lastLoadedUsername != null &&
                boundUsername.isNotBlank() && boundUsername != lastLoadedUsername
            val formChanged = intentFormId != null && intentFormId != lastFormId
            val changed = formChanged ||
                cfg.deviceSeed != lastDeviceSeed ||
                cfg.proxy != lastProxy ||
                identityChanged
            val needsWipe = cfg.pendingDeviceReset
            if (!changed && !needsWipe && !identityReset) {
                // Nothing changed: leave slotReadyState, form state, the
                // composed BookingWebViewScreen and its WebView untouched.
                return@launch
            }
            slotReadyState.value = false
            updateFormFromIntent(intent)
            if (needsWipe || identityReset) {
                // Await cookie-wipe completion before advancing persisted
                // flags (clearDeviceReset / identity below): previously the
                // async wipe raced the gate, so a failed/late wipe was
                // consumed as done and never retried.
                withContext(Dispatchers.Main) {
                    com.quickbooking.app.ui.webview.CookieWipe.wipeAwait()
                }
                withContext(Dispatchers.IO) { clearSlotWebData() }
                if (needsWipe) container.slotConfigs.clearDeviceReset(slotIndex)
            }
            persistBoundUsername(boundUsername)
            val resolvedProxy = resolveUsableProxy(cfg)
            proxyErrorState.value = initProxy(resolvedProxy)
            lastFormId = formIdState.value
            lastDeviceSeed = cfg.deviceSeed
            lastProxy = resolvedProxy
            lastPendingResetHandled = needsWipe
            sessionLaunched = true
            slotReadyState.value = true
        }
    }

    override fun onDestroy() {
        MultiSlotServiceManager.stop(this)
        runCatching { socksBridge?.close() }
        socksBridge = null
        runCatching { proxyExecutor.shutdownNow() }
        super.onDestroy()
    }

    /** Reloads profiles from disk (cross-process edits visible) and returns
     *  the bound form's current IRCTC username ("" when unbound/blank). */
    private suspend fun loadBoundUsername(
        formId: String = formIdState.value
    ): String {
        runCatching {
            kotlinx.coroutines.withTimeoutOrNull(3_000L) { container.profiles.reload() }
        }
        runCatching {
            kotlinx.coroutines.withTimeoutOrNull(3_000L) { container.profiles.awaitLoad() }
        }
        return container.profiles.cached(formId)
            ?.journey?.username?.trim().orEmpty()
    }

    private fun identityFile() = java.io.File(filesDir, "slot_identity_$slotIndex.txt")

    private suspend fun resolveIdentityReset(currentUsername: String): Boolean {
        if (currentUsername.isBlank()) return false
        val stored = withContext(Dispatchers.IO) {
            runCatching {
                if (identityFile().exists()) identityFile().readText(Charsets.UTF_8).trim() else ""
            }.getOrDefault("")
        }
        return IdentityGuard.shouldResetCookies(stored, currentUsername)
    }

    private suspend fun persistBoundUsername(username: String) {
        if (username.isBlank()) return
        withContext(Dispatchers.IO) {
            runCatching { identityFile().writeText(username, Charsets.UTF_8) }
        }
        boundUsernameState.value = username
        lastLoadedUsername = username
    }

    private fun updateFormFromIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.hasExtra(SlotLaunch.EXTRA_FORM_ID)) {
            formIdState.value = intent.getStringExtra(SlotLaunch.EXTRA_FORM_ID).orEmpty()
        }
        if (intent.hasExtra(SlotLaunch.EXTRA_FORM_NAME)) {
            formNameState.value = intent.getStringExtra(SlotLaunch.EXTRA_FORM_NAME).orEmpty()
        }
        if (intent.hasExtra(SlotLaunch.EXTRA_STAGGER_MS)) {
            staggerMsState.value = intent.getLongExtra(SlotLaunch.EXTRA_STAGGER_MS, 0L)
        }
        if (intent.hasExtra(SlotLaunch.EXTRA_PREWARM)) {
            preWarmState.value = intent.getBooleanExtra(SlotLaunch.EXTRA_PREWARM, false)
        }
    }

    private fun openMainActivity() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
            )
        }
    }

    /**
     * Initializes proxy routing for this slot. Returns null on success (or when
     * no proxy is configured = direct), or a user-facing error when routing
     * could not be established. FAIL-CLOSED: a configured proxy that cannot be
     * applied blocks the slot instead of silently leaking the real IP.
     * SOCKS5 goes through a local HTTP relay bridge (WebView often ignores
     * socks5:// rules, especially authenticated ones).
     */
    /**
     * Fast proxy reachability gate (5s, IRCTC-aware) run before routing:
     * a dead/Akamai-blocked proxy is cleared from the saved config and the
     * slot proceeds DIRECT instead of stalling ~30-60s on doomed loads.
     * Unconfigured proxies pass straight through with no check cost.
     */
    private suspend fun resolveUsableProxy(cfg: com.quickbooking.app.data.model.SlotConfig): ProxyConfig {
        val proxy = cfg.proxy
        if (!proxy.isConfigured()) return proxy
        val check = withContext(Dispatchers.IO) {
            runCatching { IrctcProxyValidator.check(proxy, timeoutMs = 5000L) }.getOrNull()
        }
        if (IrctcProxyValidator.shouldDropProxy(check)) {
            // Anti-stall deliberate fall-back, but never silent: log it and
            // publish a transient alert; the grid footer persistently shows
            // the resulting Direct exit mode from the live snapshot.
            android.util.Log.w(
                "QBProxyGate",
                "slot=$slotIndex configured proxy unhealthy — dropping to Direct (saved config cleared)"
            )
            com.quickbooking.app.data.local.SlotStatusBus.publish(
                context = applicationContext,
                slot = slotIndex,
                status = com.quickbooking.app.data.model.SlotStatus.IDLE,
                tag = cfg.displayTag(),
                formId = cfg.formId,
                alert = "Proxy unreachable — using Direct"
            )
            container.slotConfigs.save(cfg.copy(proxy = ProxyConfig()))
            return ProxyConfig()
        }
        return proxy
    }

    /** Publishes the VM's live telemetry (+rich details) to the status bus
     *  for the 2x2 grid. Runs on IO via the VM collector's publish path. */
    private fun publishTelemetrySnapshot(
        vm: BookingViewModel,
        tel: SlotTelemetry,
        profile: BookingProfile?
    ) {
        val cfg = container.slotConfigs.cached(slotIndex)
        val j = profile?.journey
        val from = j?.fromCode?.trim().orEmpty()
        val to = j?.toCode?.trim().orEmpty()
        val dateShort = j?.let { formatCompactJourneyDate(it.date) }.orEmpty()
        val route = listOfNotNull(
            if (from.isNotBlank() && to.isNotBlank()) "$from → $to" else null,
            dateShort.ifBlank { null },
            j?.travelClass?.trim()?.ifBlank { null }?.let { cls ->
                "$cls (${quotaCode(j.quota)})"
            }
        ).joinToString(" • ")
        val sel = j?.selectedTrain
        val trainNum = sel?.number?.trim()?.ifBlank { null } ?: j?.trainNumber?.trim()?.ifBlank { null }
        val trainName = sel?.name?.trim()?.ifBlank { null } ?: j?.trainName?.trim()?.ifBlank { null }
        val train = listOfNotNull(trainNum, trainName).joinToString(" ")
        val passengers = profile?.passengers.orEmpty()
            .filter { it.name.isNotBlank() }
            .joinToString(";") { p ->
                val age = p.age?.toString().orEmpty()
                val g = p.gender.trim().firstOrNull()?.uppercase().orEmpty()
                val berth = p.berth.trim().replace("No Preference", "No Pref")
                val parts = listOf(p.name.trim(), age, g, berth).filter { it.isNotBlank() }
                "${parts[0]} (${parts.drop(1).joinToString(",")})"
            }
        val method = profile?.payment?.method?.ifBlank { null } ?: j?.paymentMethod
        val paymentBase = BookingOptions.paymentMethodLabel(method)
        val paymentMode = j?.paymentMode?.trim().orEmpty()
        val payment = listOf(paymentBase, paymentMode.ifBlank { null })
            .filterNotNull().distinct().joinToString(" • ")
        val paymentFinal = if (tel.qrDataUrl.isNotBlank() || tel.qrSrc.isNotBlank()) {
            if (payment.isBlank()) "QR Pay" else "QR Pay • $payment"
        } else payment
        SlotStatusBus.publish(
            context = applicationContext,
            slot = slotIndex,
            status = vm.slotStatus.value,
            tag = cfg.displayTag(),
            formId = profile?.id ?: formIdState.value,
            stage = tel.stepLabel,
            route = route,
            train = train,
            passengers = passengers,
            payment = paymentFinal,
            qrDataUrl = tel.qrDataUrl,
            qrSrc = tel.qrSrc,
            stepLabel = tel.stepLabel,
            stepAction = tel.action,
            stepIndex = tel.stepIndex,
            loggedIn = tel.loggedIn,
            trainSelected = tel.trainSelected,
            passengerFilled = tel.passengerFilled,
            urlPath = tel.urlPath,
            pingMs = tel.pingMs ?: -1L,
            alert = tel.alert,
            proxyExit = if (lastProxy?.isConfigured() == true) "Proxy • OK" else "Direct",
            ipIssue = tel.ipIssue,
            stuckSpinner = tel.stuckSpinner,
            availability = tel.availability,
            warmPaused = tel.warmPaused,
            pnr = tel.pnr,
            outcomeKind = tel.outcomeKind,
            outcomeMessage = tel.outcomeMessage
        )
    }

    private suspend fun initProxy(proxy: ProxyConfig): String? {
        // Re-init (reopen/restart paths): never leak the previous bridge.
        runCatching { socksBridge?.close() }
        socksBridge = null
        if (!proxy.isConfigured()) {
            runCatching {
                if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                    val cleared = kotlinx.coroutines.CompletableDeferred<Unit>()
                    ProxyController.getInstance().clearProxyOverride(
                        proxyExecutor, Runnable { cleared.complete(Unit) }
                    )
                    // Await the apply callback (bounded): the ready gate
                    // must not open the WebView before Chromium has applied
                    // the override, or the cold first load can go Direct.
                    val clearedInTime = kotlinx.coroutines.withTimeoutOrNull(3_000L) {
                        cleared.await()
                    }
                    checkNotNull(clearedInTime) {
                        "Proxy override clear timed out — slot blocked so traffic routing is certain."
                    }
                }
            }
            return null
        }
        val supported = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
        }.getOrDefault(false)
        if (!supported) {
            return "This slot requires a proxy (${proxy.describe()}), but WebView proxy " +
                "routing is not supported by this WebView version. The slot is blocked " +
                "so your real IP is never used."
        }
        return try {
            val bridgePort = if (proxy.normalizedScheme() == "SOCKS5") {
                val bridge = SocksBridge(proxy)
                val port = bridge.start()
                socksBridge = bridge
                port
            } else {
                null
            }
            // AndroidX requires full URIs ("http://host:port"), never "http=host:port".
            val webKitConfig = SlotProxyRules.buildWebKitConfig(proxy, bridgePort)
            val applied = kotlinx.coroutines.CompletableDeferred<Unit>()
            ProxyController.getInstance()
                .setProxyOverride(webKitConfig, proxyExecutor, Runnable { applied.complete(Unit) })
            val appliedInTime = kotlinx.coroutines.withTimeoutOrNull(3_000L) {
                applied.await()
            }
            checkNotNull(appliedInTime) {
                "Proxy override apply timed out — slot blocked so your real IP is never used."
            }
            null
        } catch (t: Throwable) {
            runCatching { socksBridge?.close() }
            socksBridge = null
            "Failed to start the ${proxy.normalizedScheme()} proxy (${proxy.describe()}): " +
                "${t.message ?: t.javaClass.simpleName}. The slot is blocked so your " +
                "real IP is never used."
        }
    }

    /**
     * "Switch to Direct" recovery for an Akamai-blocked proxy: drops the
     * WebView proxy override and closes the SOCKS5 bridge for this session.
     * The saved slot config still holds its proxy, so a fresh slot launch
     * re-applies it via [initProxy]; only this live WebView goes direct.
     */
    /**
     * "New Device & Reload" recovery for a DIRECT slot blocked/rate-limited by
     * IRCTC: assigns a fresh device seed + arms the storage wipe, then
     * relaunches this slot (finish + start, same pattern as Apply & Restart)
     * so the ready-gate wipes and the new profile's UA applies pre-WebView.
     */
    private fun newDeviceAndReload() {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val store = container.slotConfigs
                store.awaitLoad()
                val cur = store.cached(slotIndex)
                store.save(
                    cur.copy(
                        deviceSeed = com.quickbooking.app.data.model.DeviceProfileGenerator.randomSeed(),
                        pendingDeviceReset = true
                    )
                )
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                    val f = formIdState.value
                    finish()
                    startActivity(SlotLaunch.intent(this@BookingSlotActivityBase, slotIndex, f, formNameState.value))
                }
            }
        }
    }

    private fun switchProxyToDirect(afterClear: () -> Unit = {}) {
        // Serialized + awaited (master audit P0): cookie wipe completes,
        // THEN the proxy override clear is awaited, THEN the bridge closes
        // and [afterClear] runs. Previously the clear was fire-and-forget
        // and the bridge closed immediately, so the caller's first "direct"
        // load raced the still-applied proxy / just-closed loopback bridge.
        com.quickbooking.app.ui.webview.CookieWipe.wipeThen {
            val finishSwitch = Runnable {
                runCatching { socksBridge?.close() }
                socksBridge = null
                // Persist the direct switch: this slot's saved proxy config is
                // cleared too, so a relaunch does not silently re-apply the
                // blocked proxy.
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching {
                        val store = container.slotConfigs
                        store.awaitLoad()
                        val cur = store.cached(slotIndex)
                        if (cur.proxy.isConfigured()) {
                            store.save(cur.copy(proxy = ProxyConfig()))
                        }
                    }
                }
                afterClear()
            }
            val clearPosted = runCatching {
                if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                    ProxyController.getInstance().clearProxyOverride(proxyExecutor, finishSwitch)
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
            if (!clearPosted) finishSwitch.run()
        }
    }

    /**
     * "Try another proxy" recovery for an Akamai-blocked proxy: picks a
     * different proxy (random saved-pool entry first, otherwise a freshly
     * fetched IRCTC-verified one), saves it to this slot, and relaunches the
     * slot activity fresh so [initProxy] applies it before any WebView is
     * created. Relaunch mirrors Apply & Restart: finish() first, then
     * startActivity, so singleTask delivers a fresh onCreate instead of
     * reusing this instance via onNewIntent. When no alternative is
     * available the current (blocked) mapping is left untouched and the
     * blocked banner stays up.
     */
    private fun tryAnotherProxy() {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val store = container.slotConfigs
                store.awaitLoad()
                val cur = store.cached(slotIndex)
                val pool = ProxyPoolParser.parseMultiline(store.cachedProxyPool())
                    .filter { it != cur.proxy }
                val next = pool.randomOrNull()
                    ?: runCatching { PublicProxyFetcher.fetchWorking(1) }
                        .getOrDefault(emptyList())
                        .firstOrNull()
                if (next != null) {
                    val saved = store.save(cur.copy(proxy = next))
                    if (saved != null) {
                        withContext(Dispatchers.Main) {
                            val f = formIdState.value
                            finish()
                            startActivity(
                                SlotLaunch.intent(
                                    this@BookingSlotActivityBase,
                                    slotIndex,
                                    f,
                                    formNameState.value
                                )
                            )
                        }
                    }
                }
                // next == null: keep the current proxy mapping; the
                // proxyBlocked banner remains for the user.
            }
        }
    }

    /**
     * Full device-reset wipe, run before any WebView exists in this process:
     * cookies, WebStorage (local/session storage + IndexedDB via Chromium),
     * and the Local Storage / IndexedDB / Session Storage / Cache directories
     * inside this slot's isolated WebView data dir.
     */
    private fun clearSlotWebData() {
        // Cookies are wiped by the awaited CookieWipe at the gate call site
        // (serialized: removal completion -> flush). This function owns the
        // remaining storage/file wipe.
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching {
            SlotWebDataWipe.wipeSlotData(File(applicationInfo.dataDir), slotIndex)
        }
        // Device-reset path: also drop this slot's stale grid preview (and
        // its in-flight tmp sibling, named "<preview>.tmp" by
        // SlotPreviewCapture) so the grid cannot show the wiped session.
        runCatching {
            val preview = File(filesDir, "slot_preview_$slotIndex.jpg")
            preview.delete()
            File(filesDir, preview.name + ".tmp").delete()
        }
    }

    @Composable
    private fun ProxyBlockedScreen(
        slot: Int,
        message: String,
        onRetry: () -> Unit,
        onOpenMain: () -> Unit,
        onClose: () -> Unit
    ) {
        GlassAmbientBackground {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassCard {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassAppEmblem(size = 48.dp)
                        Text(
                            text = "Slot $slot blocked — proxy required",
                            color = Glass.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = message,
                            color = Glass.TextSecondary,
                            fontSize = 13.sp
                        )
                        GlassPillButton(text = "Retry", primary = true, onClick = onRetry)
                        GlassPillButton(text = "Open QuickBooking", onClick = onOpenMain)
                        GlassPillButton(text = "Close Slot", onClick = onClose)
                    }
                }
            }
        }
    }

    /** Unlock the device's highest supported refresh rate (60/90/120/144+ Hz)
     *  via [DisplayRefresh]; silently keeps the system mode on failure. */
    private fun requestHighestRefreshRate() {
        DisplayRefresh.applyMaxRefreshRate(window, this)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        requestHighestRefreshRate()
    }

    override fun onResume() {
        super.onResume()
        requestHighestRefreshRate()
        // Re-enforce status/nav bar appearance on resume (see MainActivity).
        applyThemeSystemBars(isDarkThemeResolved())
        // Pick up a label-mode toggle saved by the main process (grid
        // header) so this slot's expanded subtitle matches on expand.
        SlotLabelPrefs.refreshFromPrefs(this)
        SlotQrPayPrefs.refreshFromPrefs(this)
    }

    /** Starts the SlotSurfaceService in this :slotN process so the main
     *  process can bind to it and retrieve this slot's live SurfacePackage
     *  for 2x2 grid rendering. No-op if already running. */
    private fun startSurfaceService() {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        try {
            // Concrete per-slot service declared in the manifest with
            // android:process=":slotN": starting it from this slot Activity
            // keeps this process (and its hosted WebView) alive while the
            // grid is in front, and lets the main process bind for the
            // live SurfacePackage.
            @Suppress("UNCHECKED_CAST")
            val serviceClass =
                SlotSurfaceService.serviceClassFor(slotIndex) as Class<out android.app.Service>
            startService(Intent(this, serviceClass))
        } catch (e: Throwable) {
            android.util.Log.w("QBSurface", "Failed to start SlotSurfaceService slot=$slotIndex", e)
        }
    }
}

class BookingSlot1Activity : BookingSlotActivityBase() {
    override val slotIndex: Int = 1
}

class BookingSlot2Activity : BookingSlotActivityBase() {
    override val slotIndex: Int = 2
}

class BookingSlot3Activity : BookingSlotActivityBase() {
    override val slotIndex: Int = 3
}

class BookingSlot4Activity : BookingSlotActivityBase() {
    override val slotIndex: Int = 4
}

private fun <T : ViewModel> simpleFactory(creator: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
    }
