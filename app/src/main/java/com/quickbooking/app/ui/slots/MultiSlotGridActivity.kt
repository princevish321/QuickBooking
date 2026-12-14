package com.quickbooking.app.ui.slots

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.SurfaceView
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quickbooking.app.AppContainer
import com.quickbooking.app.QuickBookingApp
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.SlotConfigStore
import com.quickbooking.app.data.local.SlotStatusBus
import com.quickbooking.app.data.local.SlotStatusSnapshot
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.SlotStatus
import com.quickbooking.app.data.model.formatCompactJourneyDate
import com.quickbooking.app.data.model.trainDisplay
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.home.IrctcClockPopover
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.webview.BookingCountdown
import com.quickbooking.app.ui.webview.IrctcPageClock
import com.quickbooking.app.ui.webview.NtpClockSync
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.QuickBookingTheme
import com.quickbooking.app.ui.theme.resolveDarkMode
import com.quickbooking.app.ui.theme.applyThemeSystemBars
import com.quickbooking.app.ui.theme.isDarkThemeResolved
import com.quickbooking.app.ui.theme.ThemePrefs
import com.quickbooking.app.ui.theme.ShapeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.PasswordAuthentication
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-Slot 2x2 Grid: each quadrant renders a TRUE live, hardware-accelerated
 * WebView surface from its isolated :slot1–:slot4 process via
 * [SurfaceView.setChildSurfacePackage] + [SurfaceControlViewHost].
 *
 * No bitmap encoding, no disk I/O, no stale frames — each quadrant shows the
 * actual live IRCTC webpage at 60–120 FPS with full native touch/scroll/click.
 *
 * The text fallback card that used to hide the webpage is REMOVED. The live
 * WebView surface is visible 100% of the time in every active quadrant.
 */
class MultiSlotGridActivity : ComponentActivity() {

    private val surfaceClient by lazy { SlotSurfaceClient.init(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialDark = resolveDarkMode(
            ThemePrefs.load(this),
            (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        )
        applyThemeSystemBars(initialDark)
        requestHighestRefreshRate()
        surfaceClient.start()
        val appContext = applicationContext
        val container = (appContext as? QuickBookingApp)?.container
            ?: AppContainer(application)
        setContent {
            QuickBookingTheme {
                val gridViewModel: MultiSlotGridViewModel = viewModel(
                    factory = multiSlotGridFactory(appContext, container)
                )
                MultiSlotGridScreen(
                    viewModel = gridViewModel,
                    surfaceClient = surfaceClient,
                    onFinish = { finish() }
                )
            }
        }
    }

    override fun onDestroy() {
        surfaceClient.stop()
        super.onDestroy()
    }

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
    }
}

private fun multiSlotGridFactory(
    context: Context,
    container: AppContainer
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <VM : ViewModel> create(modelClass: Class<VM>): VM =
        MultiSlotGridViewModel(context, container.slotConfigs, container.profiles) as VM
}

/** Card state for one grid quadrant. preview is a SurfacePackage (live surface)
 *  or null (fallback to telemetry strip only on API < 30 or unready slot). */
@Immutable
data class SlotGridCardState(
    val slot: Int,
    val title: String,
    val username: String,
    /** Raw bound IRCTC User ID (profile journey username, no fallback chain)
     *  — the ID-label surfaces show this instead of "T1"/"T2". */
    val irctcUserId: String = "",
    val status: SlotStatus,
    val stage: String,
    val route: String,
    val train: String,
    val passengers: List<String>,
    val payment: String,
    val surfacePackage: android.view.SurfaceControlViewHost.SurfacePackage?,
    /** Host buffer size (fullscreen WebView) for compositor scaling. */
    val hostWidthPx: Int = 0,
    val hostHeightPx: Int = 0,
    /** Bitmap preview fallback (API<30 / surface not yet hosted). NEVER a
     *  text card: this is the slot's own last live frame. */
    val preview: android.graphics.Bitmap?,
    val qr: android.graphics.Bitmap?,
    val proxy: String = "",
    val updatedAt: Long = 0L,
    val formId: String = "",
    val formName: String = "",
    val bound: Boolean = true,
    val closing: Boolean = false,
    val stepLabel: String = "",
    val stepAction: String = "",
    val stepIndex: Int = 0,
    /** Confirmed PNR once post-payment outcome lands ("" until BOOKED). */
    val pnr: String = "",
    /** Post-payment outcome kind (BOOKED/FAILED) for tile banners. */
    val outcomeKind: String = "",
    /** Post-payment banner message mirrored from the slot process. */
    val outcomeMessage: String = "",
    val loggedIn: Boolean = false,
    val trainSelected: Boolean = false,
    val passengerFilled: Boolean = false,
    val urlPath: String = "",
    val pingMs: Long = -1L,
    val alert: String = "",
    /** Live exit mode published by the owning slot process ("" = unknown). */
    val proxyExit: String = "",
    val ipIssue: String = "",
    val stuckSpinner: Boolean = false,
    val availability: String = "",
    val warmPaused: Boolean = false,
    /** Real external exit IP fetched by the grid VM ("" = unknown yet). */
    val exitIp: String = "",
    /** Booking-window countdown derived from the bound profile in
     *  buildCard (BookingCountdown.targetFor, same matrix as the
     *  single-tab LiveClock); ""/0 when unbound or date unparseable. */
    val countdownLabel: String = "",
    val countdownTargetEpochMs: Long = 0L
)

data class GridUiState(
    val cards: List<SlotGridCardState> = (1..4).map { slot ->
        SlotGridCardState(
            slot = slot,
            title = "T$slot",
            username = "",
            status = SlotStatus.IDLE,
            stage = "",
            route = "",
            train = "",
            passengers = emptyList(),
            payment = "",
            surfacePackage = null,
            preview = null,
            qr = null,
            bound = false
        )
    }
)

class MultiSlotGridViewModel(
    context: Context,
    private val slotConfigs: SlotConfigStore,
    private val profiles: ProfileStore
) : ViewModel() {

    private val appContext: Context = context.applicationContext

    private val _state = MutableStateFlow(GridUiState())
    val state: StateFlow<GridUiState> = _state.asStateFlow()

    /** Latest surface package received from SlotSurfaceClient per slot. */
    private val surfacePackages =
        ConcurrentHashMap<Int, android.view.SurfaceControlViewHost.SurfacePackage?>()
    private val surfaceSizes = ConcurrentHashMap<Int, Pair<Int, Int>>()
    private val commandMutex = kotlinx.coroutines.sync.Mutex()

    /** Update a slot's surface package. Called on the main thread via
     *  SlotSurfaceClient callbacks: keep this IO-free (no snapshot reads,
     *  no QR fetches) — just patch the one card; the 1s refresh() on IO
     *  rebuilds full telemetry around the new package. */
    fun setSurfacePackage(
        slot: Int,
        pkg: android.view.SurfaceControlViewHost.SurfacePackage?,
        hostWidthPx: Int = 0,
        hostHeightPx: Int = 0
    ) {
        // ConcurrentHashMap rejects null values.
        if (pkg == null) {
            surfacePackages.remove(slot)
            surfaceSizes.remove(slot)
        } else {
            surfacePackages[slot] = pkg
            if (hostWidthPx > 0 && hostHeightPx > 0) {
                surfaceSizes[slot] = hostWidthPx to hostHeightPx
            }
        }
        _state.value = _state.value.copy(
            cards = _state.value.cards.map { card ->
                if (card.slot == slot) {
                    card.copy(
                        surfacePackage = pkg,
                        hostWidthPx = hostWidthPx,
                        hostHeightPx = hostHeightPx
                    )
                } else card
            }
        )
    }

    private data class PreviewCacheEntry(
        val lastModified: Long,
        val length: Long,
        val bitmap: android.graphics.Bitmap
    )

    private data class QrCacheEntry(val key: String, val bitmap: android.graphics.Bitmap)

    private val previewCache = mutableMapOf<Int, PreviewCacheEntry>()
    private val qrCache = mutableMapOf<Int, QrCacheEntry>()
    private var loadsAwaited = false

    suspend fun refresh() {
        withContext(Dispatchers.IO) {
            runCatching {
                if (!loadsAwaited) {
                    runCatching { slotConfigs.awaitLoad() }
                    runCatching { profiles.awaitLoad() }
                    loadsAwaited = true
                }
                val snapshots = SlotStatusBus.readAll(appContext)
                _state.value = GridUiState(
                    cards = (1..4).map { slot ->
                        buildCard(slot, snapshots[slot], surfacePackages[slot])
                    }
                )
                _state.value.cards.filter { it.bound }.forEach { ensureExitIpFresh(it.slot) }
            }
        }
    }

    fun markClosing(slot: Int) {
        if (slot !in 1..4) return
        closedAt[slot] = System.currentTimeMillis()
        viewModelScope.launch(Dispatchers.IO) {
            // Stop command for the slot process (it deletes the file and
            // finishes itself; a dead slot simply never reads it).
            runCatching {
                File(appContext.filesDir, closeCommandName(slot))
                    .writeText("close", Charsets.UTF_8)
            }
            // Immediate UI-side teardown (never wait on the slot process):
            // unbind the form + clear the persisted snapshot so the tile
            // resets to Empty/IDLE on the next refresh even if the slot
            // process is dead and never acknowledges.
            runCatching {
                val cfg = slotConfigs.cached(slot)
                slotConfigs.save(cfg.copy(formId = "", formName = ""))
            }
            runCatching { com.quickbooking.app.data.local.SlotStatusBus.clear(appContext, slot) }
            _state.value = _state.value.copy(
                cards = _state.value.cards.map { card ->
                    if (card.slot == slot) {
                        card.copy(closing = false, bound = false, formName = "", ipIssue = "")
                    } else {
                        card
                    }
                }
            )
            refresh()
        }
    }

    /** 1-tap QR Pay toggle for one slot: persists the per-slot flag
     *  (prefs + cross-process file) and drops a "qrpay_1"/"qrpay_0" command
     *  in slot_cmd_<n>.txt so a running slot process live-arms Bharat QR
     *  mid-run (even before stage 6/6) via window.__qbSetQrPay. */
    fun setSlotQrPay(slot: Int, on: Boolean) {
        if (slot !in 1..4) return
        SlotQrPayPrefs.initFromPrefs(appContext)
        SlotQrPayPrefs.set(appContext, slot, on)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                File(appContext.filesDir, closeCommandName(slot))
                    .writeText(if (on) "qrpay_1" else "qrpay_0", Charsets.UTF_8)
            }
        }
    }

    /** Saved forms for the empty-tile bind sheet. */
    fun savedForms(): List<BookingProfile> = profiles.profiles.value

    /** Bind [profile] to an empty slot and launch it immediately. */
    fun bindAndLaunch(slot: Int, profile: BookingProfile) {
        if (slot !in 1..4) return
        closedAt.remove(slot)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { slotConfigs.bindForm(slot, profile.id, profile.name) }
            runCatching {
                appContext.startActivity(
                    SlotLaunch.intent(
                        appContext, slot, profile.id, profile.name,
                        staggerMs = 0L, preWarm = false
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                )
            }
            refresh()
        }
    }

    /** Cross-process recovery/reload command for a slot process: writes
     *  `slot_cmd_<n>.txt` (same file channel as the existing "close"
     *  command). The slot screen polls it and runs the single-tab recovery
     *  actions in its own process (cookies/WebView are per-process, so the
     *  grid can never clear them directly). Commands: "clearcookiesretry",
     *  "switchdirect", "reload". The slot deletes the file before handling;
     *  unknown/stale contents are ignored by both pollers. */
    fun sendSlotCommand(slot: Int, command: String) {
        if (slot !in 1..4) return
        val cmd = command.trim().lowercase()
        if (cmd !in SLOT_COMMANDS) return
        if (cmd in setOf("retrykeep", "reload", "clearcookiesretry", "switchdirect")) {
            ipIssueClearedAt[slot] = System.currentTimeMillis()
            _state.value = _state.value.copy(
                cards = _state.value.cards.map {
                    if (it.slot == slot) it.copy(ipIssue = "") else it
                }
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            commandMutex.withLock {
                // Never overwrite/race a deliberate close, and serialize
                // rapid taps so IO-pool ordering cannot reorder commands.
                if (isClosing(slot)) return@withLock
                runCatching {
                    val dir = appContext.filesDir
                    val target = File(dir, recoverCommandName(slot))
                    val tmp = File(dir, target.name + ".tmp")
                    val nonce = java.util.UUID.randomUUID().toString()
                    tmp.writeText(
                        "$cmd|${System.currentTimeMillis()}|$nonce",
                        Charsets.UTF_8
                    )
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }
            }
        }
    }

    /** Manual NTP sync from the grid header pill (updates shared state). */
    fun syncClock() {
        viewModelScope.launch { runCatching { NtpClockSync.sync(appContext) } }
    }

    /** Stagger-reload all bound slots 1.5s apart (avoids Akamai bursts). */
    fun refreshAllStaggered(slots: List<Int>) {
        val targets = slots.filter { it in 1..4 }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            for (slot in targets) {
                sendSlotCommand(slot, "reload")
                delay(1_500L)
            }
        }
    }

    private val ipIssueClearedAt = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val closedAt = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val exitIps = ConcurrentHashMap<Int, String>()
    private val exitIpFetchedAt = ConcurrentHashMap<Int, Long>()
    private val exitFetchMutex = kotlinx.coroutines.sync.Mutex()
    private val _ipRetryMessages = MutableStateFlow<Map<Int, String>>(emptyMap())
    val ipRetryMessages: StateFlow<Map<Int, String>> = _ipRetryMessages.asStateFlow()

    /** Exit IP for [slot] (cached 30s unless [force]); "" when unavailable.
     *  Direct slots fetch directly; proxy slots via their configured proxy
     *  (authenticator serialized by [exitFetchMutex]). */
    suspend fun fetchExitIp(slot: Int, force: Boolean = false): String {
        if (!force) {
            val at = exitIpFetchedAt[slot] ?: 0L
            if (at > 0L && System.currentTimeMillis() - at < 30_000L) {
                return exitIps[slot].orEmpty()
            }
        }
        val ip = exitFetchMutex.withLock {
            runCatching { fetchExitIpOnce(slot) }.getOrDefault("")
        }
        if (ip.isNotBlank()) {
            exitIps[slot] = ip
            exitIpFetchedAt[slot] = System.currentTimeMillis()
            _state.value = _state.value.copy(
                cards = _state.value.cards.map { card ->
                    if (card.slot == slot) card.copy(exitIp = ip) else card
                }
            )
        }
        return ip
    }

    private fun fetchExitIpOnce(slot: Int): String {
        val proxy = slotConfigs.cached(slot).proxy
        val url = URL("https://api.ipify.org?format=json")
        var authInstalled = false
        return try {
            val conn: HttpURLConnection = if (proxy.isConfigured()) {
                if (proxy.username.isNotBlank()) {
                    Authenticator.setDefault(object : Authenticator() {
                        override fun getPasswordAuthentication(): PasswordAuthentication? =
                            if (requestorType == RequestorType.PROXY) {
                                PasswordAuthentication(proxy.username, proxy.password.toCharArray())
                            } else null
                    })
                    authInstalled = true
                }
                val javaProxy = proxy.toJavaProxy() ?: return ""
                url.openConnection(javaProxy) as HttpURLConnection
            } else {
                url.openConnection() as HttpURLConnection
            }
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            Regex("\"ip\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.getOrNull(1)
                ?: body.trim().takeIf { it.count { c -> c == '.' } == 3 }
                ?: ""
        } catch (_: Throwable) {
            ""
        } finally {
            if (authInstalled) runCatching { Authenticator.setDefault(null) }
        }
    }

    /** Refreshes stale exit IPs for bound slots in the background. */
    fun ensureExitIpFresh(slot: Int) {
        val at = exitIpFetchedAt[slot] ?: 0L
        if (at > 0L && System.currentTimeMillis() - at < 30_000L) return
        viewModelScope.launch(Dispatchers.IO) { fetchExitIp(slot) }
    }

    /** 1-tap IP rotation: opens the internet connectivity panel, watches
     *  (ConnectivityManager callback + poll) for the public IP to actually
     *  change, then clears stale cookies in the slot and retries it. */
    fun rotateIpAndRetry(slot: Int, context: Context) {
        if (slot !in 1..4) return
        ipIssueClearedAt[slot] = System.currentTimeMillis()
        _state.value = _state.value.copy(
            cards = _state.value.cards.map {
                if (it.slot == slot) it.copy(ipIssue = "") else it
            }
        )
        viewModelScope.launch {
            _ipRetryMessages.update {
                it + (slot to "Rotate IP: toggle Airplane Mode / mobile data in the panel…")
            }
            val oldIp = fetchExitIp(slot, force = true).ifBlank { exitIps[slot].orEmpty() }
            runCatching {
                context.startActivity(
                    Intent("android.settings.panel.INTERNET_CONNECTIVITY").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    viewModelScope.launch(Dispatchers.IO) { fetchExitIp(slot, force = true) }
                }
            }
            runCatching { cm?.registerNetworkCallback(NetworkRequest.Builder().build(), callback) }
            try {
                var detected = false
                var tries = 0
                while (tries++ < 36) {
                    delay(5_000L)
                    val newIp = fetchExitIp(slot, force = true)
                    if (newIp.isNotBlank() && oldIp.isNotBlank() && newIp != oldIp) {
                        _ipRetryMessages.update {
                            it + (slot to "✅ New IP Detected — Retrying Slot")
                        }
                        sendSlotCommand(slot, "clearcookiesretry")
                        detected = true
                        break
                    }
                }
                if (!detected) {
                    _ipRetryMessages.update {
                        it + (slot to "IP unchanged — try Airplane Mode toggle, then Retry")
                    }
                }
            } finally {
                runCatching { cm?.unregisterNetworkCallback(callback) }
            }
        }
    }

    private fun buildCard(
        slot: Int,
        snapshot: SlotStatusSnapshot?,
        surfacePkg: android.view.SurfaceControlViewHost.SurfacePackage?
    ): SlotGridCardState {
        val cfg = slotConfigs.cached(slot)
        val effectiveFormId = cfg.formId.ifBlank { snapshot?.formId.orEmpty() }
        val bound = effectiveFormId.isNotBlank()
        val profile: BookingProfile? =
            if (effectiveFormId.isNotBlank()) profiles.cached(effectiveFormId) else null

        val username = profile?.journey?.username?.trim().orEmpty()
            .ifBlank { snapshot?.tag?.trim().orEmpty() }
            .ifBlank { cfg.displayTag() }
            .ifBlank { cfg.formName.trim() }
        val status = snapshot?.status ?: SlotStatus.IDLE
        val stage = snapshot?.stage?.trim().orEmpty().ifBlank { status.name }
        val title = when {
            !bound -> "T$slot • Empty"
            username.isNotBlank() -> "T$slot • $username"
            else -> "T$slot"
        }

        val snapshotPassengers = parseSnapshotPassengers(snapshot?.passengers.orEmpty())
        // Same countdown target the single-tab LiveClock shows, derived
        // from the bound profile (the snapshot bus carries no countdown).
        val countdown = profile?.journey?.let { journey ->
            Validation.parseDate(journey.date)?.let { journeyDate ->
                BookingCountdown.targetFor(journeyDate, journey.quota, journey.travelClass)
            }
        }
        val effectiveIssue = SlotNetworkOrchestrator.effectiveIpIssue(
            ipIssue = snapshot?.ipIssue?.trim().orEmpty(),
            issueSinceMs = snapshot?.ipIssueSinceMs ?: 0L,
            snapshotUpdatedAtMs = snapshot?.updatedAt ?: 0L,
            nowMs = System.currentTimeMillis()
        )
        val optimisticCleared = ipIssueClearedAt[slot]?.let { cleared ->
            snapshot != null && snapshot.updatedAt <= cleared
        } == true
        return SlotGridCardState(
            slot = slot,
            title = title,
            username = username,
            // Raw IRCTC User ID only (no tag/displayTag/formName fallback):
            // ID-label surfaces show it instead of "T1"/"T2" when present.
            irctcUserId = profile?.journey?.username?.trim().orEmpty(),
            status = status,
            stage = stage,
            route = snapshot?.route?.trim().orEmpty().ifBlank { profileRoute(profile) },
            train = snapshot?.train?.trim().orEmpty().ifBlank { profileTrain(profile) },
            passengers = snapshotPassengers.ifEmpty { profilePassengers(profile) },
            payment = snapshot?.payment?.trim().orEmpty().ifBlank { profilePayment(profile) },
            surfacePackage = surfacePkg,
            hostWidthPx = surfaceSizes[surfacePkg?.let { slot } ?: -1]?.first ?: 0,
            hostHeightPx = surfaceSizes[surfacePkg?.let { slot } ?: -1]?.second ?: 0,
            preview = if (bound && surfacePkg == null) decodePreview(slot, snapshot) else null,
            qr = if (bound) decodeQr(slot, snapshot) else null,
            proxy = cfg.proxy.describe(),
            updatedAt = snapshot?.updatedAt ?: 0L,
            formId = effectiveFormId,
            formName = cfg.formName.trim().ifBlank { profile?.name?.trim().orEmpty() },
            bound = bound,
            closing = isClosing(slot),
            stepLabel = snapshot?.stepLabel?.trim().orEmpty(),
            pnr = snapshot?.pnr?.trim().orEmpty(),
            outcomeKind = snapshot?.outcomeKind?.trim().orEmpty(),
            outcomeMessage = snapshot?.outcomeMessage?.trim().orEmpty(),
            stepAction = snapshot?.stepAction?.trim().orEmpty(),
            stepIndex = snapshot?.stepIndex ?: 0,
            loggedIn = snapshot?.loggedIn ?: false,
            trainSelected = snapshot?.trainSelected ?: false,
            passengerFilled = snapshot?.passengerFilled ?: false,
            urlPath = snapshot?.urlPath?.trim().orEmpty(),
            pingMs = snapshot?.pingMs ?: -1L,
            alert = snapshot?.alert?.trim().orEmpty(),
            proxyExit = snapshot?.proxyExit?.trim().orEmpty(),
            ipIssue = if (optimisticCleared) "" else effectiveIssue,
            stuckSpinner = snapshot?.stuckSpinner ?: false,
            availability = snapshot?.availability?.trim().orEmpty(),
            warmPaused = snapshot?.warmPaused ?: false,
            exitIp = exitIps[slot].orEmpty(),
            countdownLabel = countdown?.label.orEmpty(),
            countdownTargetEpochMs = countdown?.epochMillis ?: 0L
        )
    }

    private fun profileRoute(profile: BookingProfile?): String {
        val journey = profile?.journey ?: return ""
        val from = journey.fromCode.trim().ifBlank { journey.fromName.trim() }
        val to = journey.toCode.trim().ifBlank { journey.toName.trim() }
        val base = when {
            from.isNotBlank() && to.isNotBlank() -> "$from → $to"
            from.isNotBlank() -> from
            else -> to
        }
        val date = formatCompactJourneyDate(journey.date).ifBlank { journey.date.trim() }
        return listOfNotNull(
            base.ifBlank { null },
            date.ifBlank { null },
            journey.travelClass.trim().ifBlank { null }
        ).joinToString(" • ")
    }

    private fun profileTrain(profile: BookingProfile?): String {
        val journey = profile?.journey ?: return ""
        return trainDisplay(journey)
            .ifBlank {
                journey.selectedTrain?.let { sel ->
                    listOfNotNull(sel.number.ifBlank { null }, sel.name.ifBlank { null })
                        .joinToString(" ")
                }.orEmpty()
            }
    }

    private fun profilePayment(profile: BookingProfile?): String {
        val p = profile ?: return ""
        val method = p.payment.method.ifBlank { p.journey.paymentMethod }
        return BookingOptions.paymentMethodLabel(method)
    }

    private fun parseSnapshotPassengers(raw: String): List<String> =
        raw.split(';').map { it.trim() }.filter { it.isNotEmpty() }.map { entry ->
            if (entry.startsWith("✓")) entry else "✓ $entry"
        }

    private fun profilePassengers(profile: BookingProfile?): List<String> =
        profile?.passengers.orEmpty().mapNotNull { passenger ->
            val name = passenger.name.trim()
            if (name.isBlank()) return@mapNotNull null
            val parts = mutableListOf<String>()
            passenger.age?.let { parts += it.toString() }
            passenger.gender.trim().firstOrNull()?.let { parts += it.uppercaseChar().toString() }
            val berth = passenger.berth.trim()
            if (berth.isNotBlank() && !berth.equals("No Preference", ignoreCase = true)) {
                parts += berth
            }
            if (parts.isEmpty()) "✓ $name" else "✓ $name (${parts.joinToString(", ")})"
        }

    /** True only during the brief post-tap window while a close is in
     *  flight. NEVER file-based: a dead slot process cannot delete its
     *  close-command file, which previously froze tiles in "Closing…"
     *  forever (and blocked all later commands to that slot). */
    private fun isClosing(slot: Int): Boolean {
        val at = closedAt[slot] ?: return false
        return System.currentTimeMillis() - at < 10_000L
    }

    private fun decodeQr(slot: Int, snapshot: SlotStatusSnapshot?): android.graphics.Bitmap? {
        val dataUrl = snapshot?.qrDataUrl?.trim().orEmpty()
        if (dataUrl.isNotBlank()) {
            val key = "d:${dataUrl.length}:${dataUrl.hashCode()}"
            qrCache[slot]?.let { if (it.key == key) return it.bitmap }
            val decoded = decodeQrDataUrl(dataUrl) ?: return null
            qrCache[slot] = QrCacheEntry(key, decoded)
            return decoded
        }
        val src = snapshot?.qrSrc?.trim().orEmpty()
        if (src.isBlank()) return null
        val key = "s:$src"
        qrCache[slot]?.let { if (it.key == key) return it.bitmap }
        val decoded = fetchQrBitmap(src) ?: return null
        qrCache[slot] = QrCacheEntry(key, decoded)
        return decoded
    }

    private fun decodeQrDataUrl(dataUrl: String): android.graphics.Bitmap? = runCatching {
        val base64 = if (dataUrl.startsWith("data:", ignoreCase = true)) {
            val comma = dataUrl.indexOf(',')
            if (comma < 0) return@runCatching null
            dataUrl.substring(comma + 1)
        } else {
            dataUrl
        }
        val cleaned = base64.filter { !it.isWhitespace() }
        if (cleaned.isEmpty()) return@runCatching null
        val bytes = runCatching { android.util.Base64.decode(cleaned, android.util.Base64.DEFAULT) }.getOrElse {
            android.util.Base64.decode(cleaned, android.util.Base64.URL_SAFE)
        }
        decodeSampledBytes(bytes, QR_MAX_DIMENSION_PX)
    }.getOrNull()

    private fun fetchQrBitmap(src: String): android.graphics.Bitmap? = runCatching {
        val url = java.net.URL(src)
        val connection = (url.openConnection() as? java.net.HttpURLConnection) ?: return@runCatching null
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            connection.instanceFollowRedirects = true
            val cookie = runCatching { android.webkit.CookieManager.getInstance().getCookie(src) }.getOrNull()
            if (!cookie.isNullOrBlank()) {
                connection.setRequestProperty("Cookie", cookie)
            }
            if (connection.responseCode !in 200..299) return@runCatching null
            if (connection.contentLength > MAX_QR_FETCH_BYTES) return@runCatching null
            val bytes = connection.inputStream.use { it.readBytes() }
            decodeSampledBytes(bytes, QR_MAX_DIMENSION_PX)
        } finally {
            runCatching { connection.disconnect() }
        }
    }.getOrNull()

    private fun decodeSampledBytes(bytes: ByteArray, maxDimensionPx: Int): android.graphics.Bitmap? = runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / (sample * 2) > maxDimensionPx) sample *= 2
        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }.getOrNull()

    /** Last-frame bitmap fallback for when no live surface is bound yet
     *  (API < 30, hosting pending, or host refused). Stale guard: a frame
     *  older than the slot snapshot clock (-15s) or wall-clock 20s when the
     *  snapshot itself is stale is suppressed (spinner, never stale text).
     *  IO only (called from refresh()). */
    private fun decodePreview(slot: Int, snapshot: SlotStatusSnapshot?): android.graphics.Bitmap? {
        val file = File(appContext.filesDir, "slot_preview_$slot.jpg")
        if (!file.isFile) return null
        val lastModified = file.lastModified()
        val now = System.currentTimeMillis()
        val snapshotUpdatedAt = snapshot?.updatedAt ?: 0L
        if (snapshot != null && snapshotUpdatedAt > 0L &&
            lastModified < snapshotUpdatedAt - 15_000L
        ) {
            return null
        }
        val snapshotStale = snapshot == null || snapshotUpdatedAt <= 0L ||
            now - snapshotUpdatedAt > 20_000L
        if (snapshotStale && lastModified < now - 20_000L) {
            return null
        }
        val length = file.length()
        previewCache[slot]?.let { cached ->
            if (cached.lastModified == lastModified && cached.length == length) {
                return cached.bitmap
            }
        }
        val decoded = decodeSampledFile(file.absolutePath, PREVIEW_TARGET_WIDTH_PX)
            ?: return previewCache[slot]?.bitmap
        if (SlotPreviewCapture.isBlankFrameBitmap(decoded)) {
            runCatching { decoded.recycle() }
            return null
        }
        previewCache[slot] = PreviewCacheEntry(lastModified, length, decoded)
        return decoded
    }

    private fun decodeSampledFile(path: String, targetWidthPx: Int): android.graphics.Bitmap? = runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val options = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, targetWidthPx)
        }
        android.graphics.BitmapFactory.decodeFile(path, options)
    }.getOrNull()

    private fun computeSampleSize(width: Int, targetWidthPx: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= targetWidthPx) sample *= 2
        return sample
    }

    private fun closeCommandName(slot: Int): String = "slot_cmd_$slot.txt"

    /** Recovery commands live in their OWN file so they can never overwrite
     *  (or be overwritten by) the "close" command in slot_cmd_<n>.txt. */
    private fun recoverCommandName(slot: Int): String = "slot_recover_$slot.txt"

    private companion object {
        const val PREVIEW_TARGET_WIDTH_PX = 360
        const val QR_MAX_DIMENSION_PX = 1024
        const val MAX_QR_FETCH_BYTES = 2_000_000
    }
}

/** Pure footer/recovery derivations for grid cards (JVM-unit-testable). */
object GridCardUi {
    private val HTTP_CODE_REGEX = Regex("HTTP\\s+(\\d{3})", RegexOption.IGNORE_CASE)

    /** HTTP status embedded in a slot alert ("HTTP 403 blocked"), if any. */
    fun httpCodeFromAlert(alert: String): Int? =
        HTTP_CODE_REGEX.find(alert)?.groupValues?.getOrNull(1)?.toIntOrNull()

    /** True when the slot's live alert signals an HTTP/proxy block
     *  (403 / Access Denied / edgesuite / ERR_HTTP_RESPONSE_CODE_FAILURE,
     *  surfaced by BookingViewModel telemetry as "HTTP <code> blocked" or
     *  "Proxy blocked by IRCTC"). */
    fun isBlocked(alert: String): Boolean {
        if (alert.isBlank()) return false
        val code = httpCodeFromAlert(alert)
        if (code != null && code >= 400) return true
        val a = alert.lowercase()
        return a.contains("blocked") || a.contains("access denied") ||
            a.contains("edgesuite") || a.contains("err_http_response_code_failure")
    }

    /** Exit-mode label for slot pills/footers: "Direct" or "Proxy • OK". */
    fun proxyExitLabel(proxy: String): String {
        val p = proxy.trim()
        return if (p.isBlank() || p.equals("Direct", ignoreCase = true)) "Direct" else "Proxy • OK"
    }

    /** Footer blocked label, e.g. "Blocked (403) • Tap Retry". Unknown
     *  status stays unknown — never fabricate 403 (master audit E). */
    fun blockedFooterText(alert: String): String {
        val code = httpCodeFromAlert(alert)
        return if (code != null) "Blocked ($code) • Tap Retry" else "Blocked • Tap Retry"
    }

    /** Exit IPs shared by 2+ slots (same-IP collision set). */
    fun duplicateExitIps(exitBySlot: Map<Int, String>): Set<String> =
        exitBySlot.values.map { it.trim() }.filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().filterValues { it >= 2 }.keys

    fun isSharedIp(exitBySlot: Map<Int, String>): Boolean =
        duplicateExitIps(exitBySlot).isNotEmpty()

    /** True when the slot automation is paused (togglePause stage message). */
    fun isPaused(stepAction: String): Boolean =
        stepAction.contains("paused", ignoreCase = true)

    private val TATKAL_TRIGGER_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
            .withZone(ZoneId.of("Asia/Kolkata"))

    /** `⏳ IRCTC HH:MM:SS • Ns left` for an active Tatkal countdown
     *  (trigger time-of-day in IST + whole seconds remaining on
     *  corrected/IRCTC time), or null when no Tatkal target exists or
     *  the window already opened — callers keep their existing texts. */
    fun tatkalCountdownText(
        countdownLabel: String,
        countdownTargetEpochMs: Long,
        correctedNowMs: Long
    ): String? {
        if (countdownTargetEpochMs <= 0L ||
            !countdownLabel.contains("TATKAL", ignoreCase = true)
        ) {
            return null
        }
        val remainingMs = countdownTargetEpochMs - correctedNowMs
        if (remainingMs <= 0L) return null
        val trigger = TATKAL_TRIGGER_FORMAT.format(
            Instant.ofEpochMilli(countdownTargetEpochMs)
        )
        return "⏳ IRCTC $trigger • ${remainingMs / 1_000L}s left"
    }

    /** Footer action label: blocked verdict wins, then an active Tatkal
     *  countdown, then Warm & Ready when paused in Pre-Warm, else the
     *  truthful per-step label. */
    fun footerActionText(
        stepIndex: Int,
        stepLabel: String,
        hasQr: Boolean,
        fallback: String,
        paused: Boolean,
        alert: String,
        tatkalCountdown: String? = null
    ): String = when {
        isBlocked(alert) -> blockedFooterText(alert)
        tatkalCountdown != null -> tatkalCountdown
        paused -> "Warm & Ready • Tap Go"
        else -> liveActionLabel(stepIndex, stepLabel, hasQr, fallback)
    }

    /** Launcher stagger (ms per slot index): explicit Pre-Warm pauses with
     *  a 5s stagger; shared Direct IP without Pre-Warm STAGGERS 9s but
     *  never pauses; shared Direct + explicit Pre-Warm uses 13s warm. */
    fun launchStaggerMs(sharedDirect: Boolean, preWarmChecked: Boolean): Long = when {
        sharedDirect && preWarmChecked -> 13_000L
        sharedDirect -> 9_000L
        preWarmChecked -> 5_000L
        else -> 2_500L
    }

    /** Only an explicit Pre-Warm check may pause slots in Warm & Ready. */
    fun effectivePreWarm(preWarmChecked: Boolean): Boolean = preWarmChecked

    /** Concise truthful live-action label for a step, e.g. "2/6 Login".
     *  Falls back to stepLabel/status when the step is unknown (0). */
    fun liveActionLabel(
        stepIndex: Int,
        stepLabel: String,
        hasQr: Boolean,
        fallback: String
    ): String {
        val short = when (stepIndex) {
            1 -> "Init"
            2 -> "Login"
            3 -> "Search"
            4 -> "Select Train"
            5 -> "Passengers"
            6 -> if (hasQr) "Scan QR to Pay" else "Payment"
            else -> return stepLabel.ifBlank { fallback }
        }
        // Post-payment: the BOOKED banner text (with PNR/status) wins.
        if (stepIndex == 6 && stepLabel.startsWith("BOOKED")) return "6/6 $stepLabel"
        return "$stepIndex/6 $short"
    }
}

/** Auto-fit pane rows for the active-slot count (pure, JVM-testable):
 *  1 -> [1] full, 2 -> [1,1] stacked full-width halves, 3 -> [2,1],
 *  4 -> [2,2]. Forced 4-grid always returns [2,2] over slots 1..4. */
object AdaptiveGridLayout {
    /** Default layout when the grid opens: forced 2x2 (all four panes). */
    const val DEFAULT_GRID_MODE = "grid"

    /** Optional large-screen 4x4 overview: 16 LOGICAL cells over the 4
     *  physical slot processes (slots 1-4 live; 5-16 are unbound logical
     *  tiles — no extra WebViews are created, per the memory/lazy-init
     *  requirements). Gated to >=600dp smallest-width at the call site. */
    const val MODE_GRID4 = "grid4"

    fun rowsForMode(mode: String, activeCount: Int): List<Int> = when (mode) {
        MODE_GRID4 -> listOf(4, 4, 4, 4)
        "grid" -> listOf(2, 2)
        else -> rowsFor(activeCount, forceGrid = false)
    }

    fun rowsFor(activeCount: Int, forceGrid: Boolean): List<Int> {
        if (forceGrid) return listOf(2, 2)
        return when (activeCount.coerceIn(0, 4)) {
            0 -> emptyList()
            1 -> listOf(1)
            2 -> listOf(1, 1)
            3 -> listOf(2, 1)
            else -> listOf(2, 2)
        }
    }
}

private val SLOT_COMMANDS = setOf("clearcookiesretry", "switchdirect", "reload", "retrykeep", "prewarm", "go", "retrycontinue")

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MultiSlotGridScreen(
    viewModel: MultiSlotGridViewModel,
    surfaceClient: SlotSurfaceClient,
    onFinish: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.state.collectAsState()
    val ipRetryMessages by viewModel.ipRetryMessages.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val frameRateHz = remember(configuration) { DisplayRefresh.maxRefreshRate(context) }
    // Ghosting elimination: kill the window crossfade so this grid's top
    // bar never overlaps the Expanded (BookingSlot*) top bar translucently
    // during Expand/Grid activity transitions.
    LaunchedEffect(Unit) {
        runCatching {
            (context as? android.app.Activity)?.overridePendingTransition(0, 0)
        }
    }
    val ntpOffset by NtpClockSync.offsetMs.collectAsState()
    var ntpClockText by remember { mutableStateOf("") }
    LaunchedEffect(ntpOffset) {
        var tick = 0
        while (true) {
            // Pick up IRCTC offsets persisted by slot processes.
            if (tick++ % 10 == 0) {
                runCatching { NtpClockSync.loadPersisted(context) }
            }
            val off = NtpClockSync.offsetMs.value
            val corrected = System.currentTimeMillis() + (off ?: 0L)
            ntpClockText = IrctcPageClock.formatPillClock(corrected, off)
            kotlinx.coroutines.delay(1_000L)
        }
    }
    var zoomSlot by remember { mutableStateOf<Int?>(null) }
    var showClockPopover by remember { mutableStateOf(false) }
    var bindTargetSlot by remember { mutableStateOf<Int?>(null) }
    var gridMode by remember { mutableStateOf(AdaptiveGridLayout.DEFAULT_GRID_MODE) }
    var preWarmOn by remember { mutableStateOf(false) }
    // ID Label vs Slot # label mode (spec: bound IRCTC User ID replaces
    // "T1"/"T2" on every label surface; toggle changes no slot logic).
    val labelMode by SlotLabelPrefs.modeFlow.collectAsState()

    // Subscribe ONCE to surface package updates from each slot process.
    // (Re-registering per recomposition would loop: callback -> state ->
    // effect -> callback.) The 1s refresh loop keeps telemetry current.
    LaunchedEffect(surfaceClient) {
        for (slot in 1..4) {
            surfaceClient.onPackage(slot) { pkg, w, h ->
                viewModel.setSurfacePackage(slot, pkg, w, h)
            }
            surfaceClient.notifyBound(slot, true)
        }
    }

    // Periodic telemetry refresh (keeps step/status strip current).
    LaunchedEffect(viewModel) {
        while (true) {
            viewModel.refresh()
            delay(1_000L)
        }
    }

    val zoomQr = uiState.cards.firstOrNull { it.slot == zoomSlot }?.qr

    GlassAmbientBackground {
        Column(
            modifier = modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                // Narrow screens (incl. the 1080px main display, ~308-365dp)
                // get icon-short labels so every pill fits with zero
                // clipping; the clock pill always stays full-form.
                val compactHeader = maxWidth < 400.dp
            Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Back to Home (slots keep running in their own processes;
                // finish() only pops the grid activity).
                Text(
                    text = "←",
                    color = Glass.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .clickable(onClick = onFinish)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                // Scrollable cluster: back stays fixed outside; every pill
                // after it scrolls horizontally on narrow screens instead
                // of clipping (the "…" artifact).
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                // Warm-paused slots (explicit Pre-Warm or launcher pause):
                // the Pre-Warm pill becomes a glowing Go / Start All pill.
                val anyWarmPaused = uiState.cards.any { it.bound && it.warmPaused }
                if (anyWarmPaused) {
                    Box(
                        modifier = Modifier
                            .clip(ShapeTokens.pill)
                            .background(Glass.Emerald.copy(alpha = 0.28f), ShapeTokens.pill)
                            .border(1.dp, Glass.Emerald.copy(alpha = 0.90f), ShapeTokens.pill)
                            .clickable {
                                preWarmOn = false
                                uiState.cards.filter { it.bound }.forEach { card ->
                                    viewModel.sendSlotCommand(card.slot, "go")
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "▶ Go / Start All",
                            color = Glass.Emerald,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                } else {
                    GridTogglePill(
                        text = "Pre-Warm",
                        active = preWarmOn,
                        onClick = {
                            preWarmOn = !preWarmOn
                            val cmd = if (preWarmOn) "prewarm" else "go"
                            uiState.cards.filter { it.bound }.forEach { card ->
                                viewModel.sendSlotCommand(card.slot, cmd)
                            }
                        }
                    )
                }
                GridTogglePill(
                    text = "⏱ $ntpClockText",
                    active = false,
                    onClick = { showClockPopover = true },
                    overflow = TextOverflow.Visible,
                    softWrap = false,
                    fontSize = if (compactHeader) 9.sp else 10.sp
                )
                GridTogglePill(
                    text = if (compactHeader) "↻" else "↻ Refresh All",
                    active = false,
                    onClick = {
                        viewModel.refreshAllStaggered(
                            uiState.cards.filter { it.bound }.map { it.slot }
                        )
                    }
                )
                GridTogglePill(
                    text = if (compactHeader) "4-Grid" else "4-Grid (2×2)",
                    active = gridMode == "grid",
                    onClick = { gridMode = "grid" }
                )
                GridTogglePill(
                    text = "Auto Split",
                    active = gridMode == "auto",
                    onClick = { gridMode = "auto" }
                )
                Spacer(modifier = Modifier.width(10.dp))
                }
            }
            // Row 2: identity toggle + network status chips (short items
            // only, so nothing clips at 365dp width).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // ID Label vs Slot # — flips only how slot identity is
                // labelled (bound IRCTC User ID vs T1/T2) across every
                // surface; no slot data or logic changes.
                GridTogglePill(
                    text = if (labelMode == SlotLabelMode.ID_LABEL) "ID Label" else "Slot #",
                    active = labelMode == SlotLabelMode.ID_LABEL,
                    onClick = {
                        SlotLabelPrefs.save(
                            context,
                            if (labelMode == SlotLabelMode.ID_LABEL) {
                                SlotLabelMode.SLOT_NUMBER
                            } else {
                                SlotLabelMode.ID_LABEL
                            }
                        )
                    }
                )
                val activeCount = uiState.cards.count { it.bound }
                val isolatedCount = uiState.cards.filter { it.bound }.count { card ->
                    val liveExit = card.proxyExit.ifBlank {
                        GridCardUi.proxyExitLabel(card.proxy)
                    }
                    SlotNetworkOrchestrator.networkLabelFor(liveExit, card.slot)
                        .startsWith("Proxy")
                }
                Text(
                    text = SlotNetworkOrchestrator.isolatedStatusText(
                        activeCount, isolatedCount
                    ),
                    color = if (isolatedCount > 0) Glass.Emerald else Glass.TextSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(
                            if (isolatedCount > 0) Glass.Emerald.copy(alpha = 0.16f)
                            else Glass.Canvas.copy(alpha = 0.45f),
                            ShapeTokens.pill
                        )
                        .border(
                            1.dp,
                            if (isolatedCount > 0) Glass.Emerald.copy(alpha = 0.55f)
                            else Glass.TextMuted.copy(alpha = 0.35f),
                            ShapeTokens.pill
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
                // 4x4 logical overview: large screens only (master audit
                // Phase 3). On phones the 2x2 default + Expand remain the
                // readable modes; 16 live WebViews are never forced.
                if (configuration.smallestScreenWidthDp >= 600) {
                    GridTogglePill(
                        text = "4×4",
                        active = gridMode == AdaptiveGridLayout.MODE_GRID4,
                        onClick = { gridMode = AdaptiveGridLayout.MODE_GRID4 }
                    )
                }
                // End padding for the scrollable pill cluster: the right-most
                // pill ("Shared Direct IP") must scroll fully into view with
                // breathing room instead of sitting flush/clipped at the
                // viewport edge (spec: no mid-word right-edge cut).
                Spacer(modifier = Modifier.width(10.dp))
                }
            }
            }

            // Shared-IP notice: slim informational pill (dismissible);
            // escalates to a red alert only on an actual 403/Client-IP block
            // (the in-quadrant IP Fixer / blocked overlays).
            val sharedIps = GridCardUi.duplicateExitIps(
                uiState.cards.filter { it.bound }.associate { it.slot to it.exitIp }
            )
            var sharedWarnDismissed by remember(sharedIps.toString()) { mutableStateOf(false) }
            if (sharedIps.isNotEmpty() && !sharedWarnDismissed) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(ShapeTokens.pill)
                        .background(Glass.Canvas.copy(alpha = 0.45f), ShapeTokens.pill)
                        .border(1.dp, Glass.Amber.copy(alpha = 0.55f), ShapeTokens.pill)
                        .padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "ℹ Shared IP (${sharedIps.joinToString(", ")}) • Auto-Stagger Active",
                        color = Glass.Amber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        text = "Proxies",
                        color = Glass.Cyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(ShapeTokens.pill)
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(context, com.quickbooking.app.MainActivity::class.java).apply {
                                            addFlags(
                                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                                            )
                                        }
                                    )
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Text(
                        text = "×",
                        color = Glass.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(ShapeTokens.pill)
                            .clickable { sharedWarnDismissed = true }
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            // Movable cells: the same cell composition moves between Auto
            // Split panes and the 4-Grid; a layoutKey change remounts the
            // inner SurfaceView + fresh package bind (see layoutKey).
            // Layout key via updated-state: the movable lambda below is
            // created once (movableContentOf has no 5-arg overload), so it
            // reads the latest key through this delegate.
            val layoutKeyNow = gridMode + "/" + uiState.cards.count { it.bound }
            val currentLayoutKey by androidx.compose.runtime.rememberUpdatedState(layoutKeyNow)
            val cellContent = remember {
                movableContentOf { card: SlotGridCardState, cellModifier: Modifier, ipMsg: String, rateHz: Float ->
                SlotGridSurfaceCell(
                    card = card,
                    surfaceClient = surfaceClient,
                    frameRateHz = rateHz,
                    layoutKey = currentLayoutKey,
                    modifier = cellModifier,
                    onExpand = {
                        runCatching {
                            context.startActivity(
                                SlotLaunch.bringToFront(
                                    context, card.slot, card.formId, card.formName
                                )
                            )
                        }
                    },
                    onZoomIn = { surfaceClient.zoomCommand(card.slot, 1) },
                    onZoomOut = { surfaceClient.zoomCommand(card.slot, -1) },
                    onZoomFit = { surfaceClient.zoomCommand(card.slot, 0) },
                    onClose = { viewModel.markClosing(card.slot) },
                    onReload = { viewModel.sendSlotCommand(card.slot, "reload") },
                    onClearCookiesRetry = {
                        viewModel.sendSlotCommand(card.slot, "clearcookiesretry")
                    },
                    onRetryKeepSession = {
                        viewModel.sendSlotCommand(card.slot, "retrykeep")
                    },
                    onRotateIp = { viewModel.rotateIpAndRetry(card.slot, context) },
                    onRetryContinue = {
                        viewModel.sendSlotCommand(card.slot, "retrycontinue")
                    },
                    ipRetryMessage = ipMsg,
                    onSwitchDirect = {
                        viewModel.sendSlotCommand(card.slot, "switchdirect")
                    },
                    onEmptyClick = { bindTargetSlot = card.slot },
                    onQrClick = { if (card.qr != null) zoomSlot = card.slot },
                    qrPayOn = SlotQrPayPrefs.isOn(card.slot),
                    onToggleQrPay = {
                        viewModel.setSlotQrPay(card.slot, !SlotQrPayPrefs.isOn(card.slot))
                    },
                    onRetryPayment = {
                        viewModel.sendSlotCommand(card.slot, "retrycontinue")
                    }
                )
                }
            }

            @Composable
            fun SwingCell(card: SlotGridCardState, cellModifier: Modifier) {
                cellContent(card, cellModifier, ipRetryMessages[card.slot].orEmpty(), frameRateHz)
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .systemBarsPadding()
            ) {
                val bySlot = uiState.cards.associateBy { it.slot }
                if (gridMode == AdaptiveGridLayout.MODE_GRID4) {
                    // 4x4 logical overview (large screens): slots 1-4 are the
                    // live physical cells (same movable SwingCell machinery,
                    // layoutKey already remounts on mode change); 5-16 are
                    // logical tiles with NO WebView/surface behind them.
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (rowIdx in 0..3) {
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (colIdx in 0..3) {
                                    val logicalSlot = rowIdx * 4 + colIdx + 1
                                    val cellModifier = Modifier.weight(1f).fillMaxHeight()
                                    if (logicalSlot in 1..4) {
                                        val card = bySlot[logicalSlot]
                                        if (card != null) {
                                            SwingCell(card, cellModifier)
                                        } else {
                                            LogicalSlotTile(logicalSlot, cellModifier)
                                        }
                                    } else {
                                        LogicalSlotTile(logicalSlot, cellModifier)
                                    }
                                }
                            }
                        }
                    }
                } else if (gridMode != "grid") {
                    val active = uiState.cards.filter { it.bound }
                    when (active.size) {
                        0 -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No bound slots — bind a form from Home",
                                color = Glass.TextMuted,
                                fontSize = 13.sp
                            )
                        }
                        else -> {
                            // Auto-fit rows (see AdaptiveGridLayout): 1 full,
                            // 2 stacked full-width, 3 = 2+1, 4 = 2x2. Pane
                            // resizes re-scale the hosted surfaces via the
                            // quadrant SurfaceView size change (compositor).
                            val rows = AdaptiveGridLayout.rowsFor(active.size, forceGrid = false)
                            var nextIndex = 0
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rows.forEach { rowSize ->
                                    Row(
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        repeat(rowSize) {
                                            val card = active[nextIndex++]
                                            SwingCell(card, Modifier.weight(1f).fillMaxHeight())
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            bySlot[1]?.let { SwingCell(it, Modifier.weight(1f).fillMaxHeight()) }
                            bySlot[2]?.let { SwingCell(it, Modifier.weight(1f).fillMaxHeight()) }
                        }
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            bySlot[3]?.let { SwingCell(it, Modifier.weight(1f).fillMaxHeight()) }
                            bySlot[4]?.let { SwingCell(it, Modifier.weight(1f).fillMaxHeight()) }
                        }
                    }
                }
            }
        }

        if (zoomSlot != null && zoomQr != null) {
            QrZoomDialog(qr = zoomQr, onDismiss = { zoomSlot = null })
        }

        if (showClockPopover) {
            IrctcClockPopover(onDismiss = { showClockPopover = false })
        }

        bindTargetSlot?.let { slot ->
            ModalBottomSheet(
                onDismissRequest = { bindTargetSlot = null },
                containerColor = Glass.CanvasElevated
            ) {
                val forms = viewModel.savedForms()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Bind a form to T$slot",
                        color = Glass.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1
                    )
                    if (forms.isEmpty()) {
                        Text(
                            text = "No saved forms yet — create one on Home",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        GlassPillButton(
                            text = "Open Home",
                            primary = true,
                            onClick = {
                                bindTargetSlot = null
                                runCatching {
                                    context.startActivity(
                                        Intent(context, com.quickbooking.app.MainActivity::class.java).apply {
                                            addFlags(
                                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                                            )
                                        }
                                    )
                                }
                            }
                        )
                    } else {
                        forms.forEach { profile ->
                            val j = profile.journey
                            val route = listOfNotNull(
                                listOf(j.fromCode.trim(), j.toCode.trim())
                                    .filter { it.isNotBlank() }
                                    .takeIf { it.isNotEmpty() }
                                    ?.joinToString(" → "),
                                j.trainNumber.trim().takeIf { it.isNotBlank() }
                            ).joinToString(" • ")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ShapeTokens.card)
                                    .background(Glass.CanvasVariant, ShapeTokens.card)
                                    .clickable {
                                        viewModel.bindAndLaunch(slot, profile)
                                        bindTargetSlot = null
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = profile.name.ifBlank { "Unnamed form" },
                                    color = Glass.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (route.isNotBlank()) {
                                    Text(
                                        text = route,
                                        color = Glass.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.size(12.dp))
                }
            }
        }
    }
}

/** Unbound logical tile in the 4x4 overview (slots 5-16): a labelled
 *  placeholder only — no WebView, surface or process exists behind it. */
@Composable
private fun LogicalSlotTile(logicalSlot: Int, modifier: Modifier = Modifier) {
    val shape = remember { RoundedCornerShape(12.dp) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(Glass.CanvasVariant, shape)
            .border(1.dp, Glass.TextMuted.copy(alpha = 0.35f), shape),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(8.dp)
        ) {
            Text(
                text = "T$logicalSlot",
                color = Glass.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = "Logical slot • not bound",
                color = Glass.TextSecondary,
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun GridTogglePill(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    softWrap: Boolean = true,
    fontSize: TextUnit = 10.sp
) {
    val shape = remember { ShapeTokens.pill }
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (active) Glass.Cyan.copy(alpha = 0.18f) else Glass.Canvas.copy(alpha = 0.45f),
                shape
            )
            .border(
                1.dp,
                if (active) Glass.Cyan.copy(alpha = 0.60f)
                else Glass.TextMuted.copy(alpha = 0.35f),
                shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (active) Glass.Cyan else Glass.TextSecondary,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = softWrap,
            overflow = overflow
        )
    }
}

@Composable
private fun TelemetryCheckRow(done: Boolean, inProgress: Boolean, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when {
            done -> Text(
                text = "✓",
                color = Glass.Emerald,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            inProgress -> CircularProgressIndicator(
                modifier = Modifier.size(11.dp),
                strokeWidth = 2.dp,
                color = Glass.Amber
            )
            else -> Text(
                text = "○",
                color = Glass.TextMuted,
                fontSize = 11.sp
            )
        }
        Text(
            text = label,
            color = when {
                done -> Glass.TextPrimary
                inProgress -> Glass.Amber
                else -> Glass.TextSecondary
            },
            fontSize = 11.sp,
            fontWeight = if (done || inProgress) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** One quadrant cell: a Column with an ultra-compact header
 *  ([Status Dot] T1 • <username>  Expand  ×), the live WebView surface
 *  filling ~92% of the cell, and a thin 1-line bottom progress pill.
 *  The live IRCTC page is visible 100% of the time in bound slots —
 *  there is NO text fallback card. Fallbacks while a surface is not yet
 *  hosted are, in order: live SurfacePackage, scannable QR image,
 *  last-frame bitmap preview, spinner. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlotGridSurfaceCell(
    card: SlotGridCardState,
    surfaceClient: SlotSurfaceClient,
    frameRateHz: Float = 0f,
    layoutKey: String = "auto/0",
    modifier: Modifier = Modifier,
    onExpand: () -> Unit,
    onZoomIn: () -> Unit = {},
    onZoomOut: () -> Unit = {},
    onZoomFit: () -> Unit = {},
    onClose: () -> Unit,
    onReload: () -> Unit = {},
    onClearCookiesRetry: () -> Unit = {},
    onRetryKeepSession: () -> Unit = {},
    onRotateIp: () -> Unit = {},
    onRetryContinue: () -> Unit = {},
    ipRetryMessage: String = "",
    onSwitchDirect: () -> Unit = {},
    onEmptyClick: () -> Unit = {},
    onQrClick: () -> Unit,
    qrPayOn: Boolean = false,
    onToggleQrPay: () -> Unit = {},
    onRetryPayment: () -> Unit = {}
) {
    val shape = remember { ShapeTokens.card }
    // ID Label vs Slot # (grid header toggle): label-only choice, no slot
    // data or logic changes when it flips.
    val labelMode by SlotLabelPrefs.modeFlow.collectAsState()
    // 1-tap QR Pay arming for this slot (grid pill writes prefs + file).
    val qrSlots by SlotQrPayPrefs.slotsFlow.collectAsState()
    val qrPayOnEffective = qrSlots[card.slot] ?: qrPayOn
    // Freshness gate: a stale snapshot (slot process dead) must not show a
    // ghost blocked overlay whose buttons would fire into a later session.
    val snapshotFresh = card.updatedAt > 0L &&
        System.currentTimeMillis() - card.updatedAt < 15_000L
    val blocked = card.bound && snapshotFresh && GridCardUi.isBlocked(card.alert)
    // 1s ticker solely to keep the Tatkal footer countdown seconds
    // fresh on corrected (IRCTC) time; idle when no Tatkal target.
    var countdownNowMs by remember(card.slot, card.countdownTargetEpochMs) {
        mutableStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(card.countdownLabel, card.countdownTargetEpochMs) {
        if (card.countdownTargetEpochMs > 0L &&
            card.countdownLabel.contains("TATKAL", ignoreCase = true)
        ) {
            while (true) {
                countdownNowMs = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }
    // Bucketed by 15s window so a dropped command can never strand the
    // buttons forever for that alert string.
    var recoveryTapped by remember(card.slot, card.alert, card.updatedAt / 15_000L) {
        mutableStateOf(false)
    }
    val liveProxyExit = card.proxyExit.ifBlank { GridCardUi.proxyExitLabel(card.proxy) }
    val networkLabel = SlotNetworkOrchestrator.networkLabelFor(liveProxyExit, card.slot)
    val captchaAlert = card.alert.contains("CAPTCHA", ignoreCase = true)
    val captchaTransition = rememberInfiniteTransition(label = "captchaPulse")
    val captchaAlpha by captchaTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "captchaPulseAlpha"
    )
    val proxyActive = !liveProxyExit.equals("Direct", ignoreCase = true)

    Column(
        modifier = modifier
            .clip(shape)
            .background(Glass.Canvas.copy(alpha = 0.10f), shape)
            .border(
                if (captchaAlert) 2.dp else 1.dp,
                if (!card.bound) Color.Transparent
                else if (captchaAlert) Glass.Amber.copy(alpha = captchaAlpha)
                else Glass.TextMuted.copy(alpha = 0.20f),
                shape
            )
            // Unbound quadrant: dashed glass frame (drawBehind) replaces the
            // solid border; tapping anywhere opens Home binding.
            .then(
                if (!card.bound) Modifier.drawBehind {
                    drawRoundRect(
                        color = Glass.TextMuted.copy(alpha = 0.55f),
                        topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                        size = Size(
                            (size.width - 2.dp.toPx()).coerceAtLeast(0f),
                            (size.height - 2.dp.toPx()).coerceAtLeast(0f)
                        ),
                        cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(12f, 9f), 0f
                            )
                        )
                    )
                } else Modifier
            )
            .then(
                if (!card.bound) Modifier.clickable(onClick = onEmptyClick)
                else Modifier
            )
    ) {
        val healthText = SlotNetworkOrchestrator.tileHealthText(card.pingMs, networkLabel)
        // --- Header Row A: [Status Dot] identity ... health chip ---
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(
                        if (blocked) Glass.Error else slotStatusColor(card.status),
                        CircleShape
                    )
            )
            Text(
                text = SlotNetworkOrchestrator.tileIdentityText(
                    card.slot, card.formName, card.bound,
                    card.irctcUserId, labelMode
                ),
                color = Glass.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.weight(1f)
            )
            if (healthText.isNotBlank()) {
                Text(
                    text = healthText,
                    color = Glass.TextSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(Glass.Canvas.copy(alpha = 0.45f), ShapeTokens.pill)
                        .border(1.dp, Glass.TextMuted.copy(alpha = 0.35f), ShapeTokens.pill)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            if (card.bound) {

                Text(
                    text = "×",
                    color = Glass.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(Glass.Canvas.copy(alpha = 0.45f), ShapeTokens.pill)
                        .border(1.dp, Glass.TextMuted.copy(alpha = 0.35f), ShapeTokens.pill)
                        .clickable(onClick = onClose)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        // --- Header Row B (bound only): controls; unbound shows Row A only ---
        if (card.bound) {
            // Tight paddings/fonts so the full pill row (incl. "QR: ON")
            // fits the quadrant width without clipping at its end.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "↻",
                    color = Glass.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(Glass.Canvas.copy(alpha = 0.45f), ShapeTokens.pill)
                        .border(1.dp, Glass.TextMuted.copy(alpha = 0.35f), ShapeTokens.pill)
                        .clickable(onClick = onReload)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
                // Segmented zoom stepper: one glass container for zoom-out /
                // Fit / zoom-in, flanked by reload (left) / Expand + QR (right).
                Row(
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(Glass.Canvas.copy(alpha = 0.45f), ShapeTokens.pill)
                        .border(1.dp, Glass.TextMuted.copy(alpha = 0.35f), ShapeTokens.pill)
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                Text(
                    text = "\u2212",
                    color = Glass.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .clickable(onClick = onZoomOut)
                        .padding(horizontal = 4.dp, vertical = 3.dp)
                )
                Text(
                    text = "Fit",
                    color = Glass.TextSecondary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .clickable(onClick = onZoomFit)
                        .padding(horizontal = 5.dp, vertical = 3.dp)
                )
                Text(
                    text = "+",
                    color = Glass.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .clickable(onClick = onZoomIn)
                        .padding(horizontal = 4.dp, vertical = 3.dp)
                )
                }
                Text(
                    text = "Expand",
                    color = Glass.Cyan,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(Glass.Cyan.copy(alpha = 0.16f), ShapeTokens.pill)
                        .border(1.dp, Glass.Cyan.copy(alpha = 0.55f), ShapeTokens.pill)
                        .clickable(onClick = onExpand)
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                )
                Text(
                    text = if (qrPayOnEffective) "QR: ON" else "QR Pay",
                    color = if (qrPayOnEffective) Glass.Emerald else Glass.Cyan,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(
                            if (qrPayOnEffective) Glass.Emerald.copy(alpha = 0.20f)
                            else Glass.Cyan.copy(alpha = 0.16f),
                            ShapeTokens.pill
                        )
                        .border(
                            1.dp,
                            if (qrPayOnEffective) Glass.Emerald.copy(alpha = 0.75f)
                            else Glass.Cyan.copy(alpha = 0.55f),
                            ShapeTokens.pill
                        )
                        .clickable(onClick = onToggleQrPay)
                        .semantics { contentDescription = "QR Pay toggle for slot ${card.slot}" }
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                )
            }
        }

        // --- Live WebView surface: ~92% of the quadrant ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                // Palette surface behind the live surface (master audit
                // V1/V2): pure black before bind read as a dead/black tab
                // and made empty quadrants unreadable. The live SCVH
                // surface covers this fully once bound.
                .background(Glass.CanvasVariant, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            when {
                card.ipIssue.isNotBlank() -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Glass.Canvas.copy(alpha = 0.82f)),
                    contentAlignment = Alignment.Center
                ) {
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        val compact = maxWidth < 200.dp
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Glass.CanvasElevated.copy(alpha = 0.96f))
                                .border(1.dp, Glass.Amber.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "⚠ IP Issue Fixer",
                                color = Glass.Amber,
                                fontSize = if (compact) 10.sp else 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "IRCTC reported Client IP ${card.ipIssue} (503) — this exit IP is flagged or shared across slots.",
                                color = Glass.TextSecondary,
                                fontSize = if (compact) 8.5.sp else 9.5.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (ipRetryMessage.isNotBlank()) {
                                Text(
                                    text = ipRetryMessage,
                                    color = Glass.Emerald,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ShapeTokens.pill)
                                    .background(Glass.Amber.copy(alpha = 0.22f))
                                    .border(1.dp, Glass.Amber.copy(alpha = 0.75f), ShapeTokens.pill)
                                    .clickable(onClick = onRotateIp)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Rotate IP & Auto-Retry",
                                    color = Glass.TextPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ShapeTokens.pill)
                                    .background(Glass.Cyan.copy(alpha = 0.18f))
                                    .border(1.dp, Glass.Cyan.copy(alpha = 0.60f), ShapeTokens.pill)
                                    .clickable(onClick = onRetryKeepSession)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Retry (Keep Session)",
                                    color = Glass.TextPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                blocked ->                 Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Glass.Canvas.copy(alpha = 0.78f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Glass.CanvasElevated.copy(alpha = 0.96f))
                            .border(
                                1.dp,
                                Glass.Error.copy(alpha = 0.85f),
                                RoundedCornerShape(14.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = GridCardUi.httpCodeFromAlert(card.alert)
                                ?.let { "IRCTC blocked ($it)" } ?: "IRCTC blocked",
                            color = Glass.Error,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = card.alert.ifBlank { "Access Denied" },
                            color = Glass.TextSecondary,
                            fontSize = 9.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ShapeTokens.pill)
                                .background(Glass.Cyan.copy(alpha = 0.22f))
                                .border(
                                    1.dp,
                                    Glass.Cyan.copy(alpha = 0.70f),
                                    ShapeTokens.pill
                                )
                                .clickable(
                                    enabled = !recoveryTapped,
                                    onClick = {
                                        recoveryTapped = true
                                        onRetryKeepSession()
                                    }
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Retry (Keep Session)",
                                color = Glass.TextPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ShapeTokens.pill)
                                .background(Glass.Canvas.copy(alpha = 0.45f))
                                .border(
                                    1.dp,
                                    Glass.TextMuted.copy(alpha = 0.55f),
                                    ShapeTokens.pill
                                )
                                .clickable(
                                    enabled = !recoveryTapped,
                                    onClick = {
                                        recoveryTapped = true
                                        onClearCookiesRetry()
                                    }
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Reset Cookies",
                                color = Glass.TextPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (proxyActive) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(ShapeTokens.pill)
                                    .background(Glass.Error.copy(alpha = 0.20f))
                                    .border(
                                        1.dp,
                                        Glass.Error.copy(alpha = 0.70f),
                                        ShapeTokens.pill
                                    )
                                    .clickable(
                                        enabled = !recoveryTapped,
                                        onClick = {
                                            recoveryTapped = true
                                            onSwitchDirect()
                                        }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Switch to Direct",
                                    color = Glass.TextPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                card.surfacePackage != null -> LiveSurfaceView(
                    surfacePackage = card.surfacePackage,
                    layoutKey = layoutKey,
                    packageProvider = { surfaceClient.fetchFreshPackage(card.slot) },
                    frameRateHz = frameRateHz,
                    hostWidthPx = card.hostWidthPx,
                    hostHeightPx = card.hostHeightPx,
                    slot = card.slot,
                    onSizeChangedPx = { w, h -> surfaceClient.notifySize(card.slot, w, h) },
                    onTouchNormalized = { nx, ny, act ->
                        surfaceClient.forwardTouch(card.slot, nx, ny, act)
                    },
                    onTouchMulti = { xs, ys, ids, act, actIdx, down, evt ->
                        surfaceClient.forwardTouchMulti(card.slot, act, actIdx, down, evt, xs, ys, ids)
                    }
                )
                card.qr != null -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = card.qr.asImageBitmap(),
                        contentDescription = "Payment QR for slot ${card.slot}",
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.None,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(onClick = onQrClick)
                    )
                }
                card.preview != null -> Image(
                    bitmap = card.preview.asImageBitmap(),
                    contentDescription = "Slot ${card.slot} preview",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxSize()
                )
                !card.bound -> Column(
                    modifier = Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${SlotLabelFormatter.slotNumberLabel(card.slot)} • Empty",
                        color = Glass.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "+ Bind Form",
                        color = Glass.TextSecondary,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (qrPayOnEffective) "QR: ON" else "QR Pay",
                        color = if (qrPayOnEffective) Glass.Emerald else Glass.Cyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(ShapeTokens.pill)
                            .background(
                                if (qrPayOnEffective) Glass.Emerald.copy(alpha = 0.20f)
                                else Glass.Cyan.copy(alpha = 0.16f),
                                ShapeTokens.pill
                            )
                            .border(
                                1.dp,
                                if (qrPayOnEffective) Glass.Emerald.copy(alpha = 0.75f)
                                else Glass.Cyan.copy(alpha = 0.55f),
                                ShapeTokens.pill
                            )
                            .clickable(onClick = onToggleQrPay)
                            .semantics { contentDescription = "QR Pay toggle for slot ${card.slot}" }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                else -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(
                        color = Glass.Cyan,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = card.stepLabel.takeIf { it.isNotBlank() } ?: "Starting slot…",
                        color = Glass.TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
            }
        }

        // --- Ticket Result banner (post-payment BOOKED with PNR) ---
        if (card.pnr.isNotBlank()) {
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .clip(ShapeTokens.pill)
                    .background(Glass.Emerald.copy(alpha = 0.20f), ShapeTokens.pill)
                    .border(1.dp, Glass.Emerald.copy(alpha = 0.70f), ShapeTokens.pill)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "✓ " + card.stepLabel.ifBlank { "BOOKED • PNR ${card.pnr}" },
                    color = Glass.Emerald,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Copy PNR",
                    color = Glass.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(Glass.Emerald.copy(alpha = 0.35f), ShapeTokens.pill)
                        .clickable {
                            clipboard.setText(
                                androidx.compose.ui.text.AnnotatedString(card.pnr)
                            )
                        }
                        .semantics { contentDescription = "Copy PNR for slot ${card.slot}" }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        // --- Ticket Result banner (post-payment FAILED / not confirmed) ---
        if (card.outcomeKind == "FAILED") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .clip(ShapeTokens.pill)
                    .background(Glass.Error.copy(alpha = 0.20f), ShapeTokens.pill)
                    .border(1.dp, Glass.Error.copy(alpha = 0.70f), ShapeTokens.pill)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "✕ " + card.outcomeMessage.ifBlank { "NOT CONFIRMED • Payment Failed" },
                    color = Glass.Error,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Retry Payment",
                    color = Glass.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(Glass.Error.copy(alpha = 0.35f), ShapeTokens.pill)
                        .clickable(onClick = onRetryPayment)
                        .semantics { contentDescription = "Retry Payment for slot ${card.slot}" }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        // --- Ultra-compact bottom progress pill (1 line) ---
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 3.dp)
                .clip(ShapeTokens.pill)
                .background(Glass.Canvas.copy(alpha = 0.28f), ShapeTokens.pill)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            // Truthful live action label (or blocked/paused verdict), never
            // a bare step counter: "2/6 Login", "Warm & Ready • Tap Go",
            // "Blocked (403) • Tap Retry".
            val tatkalCountdown = GridCardUi.tatkalCountdownText(
                countdownLabel = card.countdownLabel,
                countdownTargetEpochMs = card.countdownTargetEpochMs,
                correctedNowMs = countdownNowMs +
                    (NtpClockSync.offsetMs.value ?: 0L)
            )
            val leftFooterBase = when {
                card.closing && card.bound -> "Closing…"
                blocked || card.warmPaused || card.stepIndex > 0 || card.bound ->
                    GridCardUi.footerActionText(
                        stepIndex = card.stepIndex,
                        stepLabel = card.stepLabel,
                        hasQr = card.qr != null,
                        fallback = card.stage.ifBlank { card.status.name },
                        paused = card.warmPaused,
                        alert = card.alert,
                        tatkalCountdown = tatkalCountdown
                    )
                else -> "IDLE"
            }
            val leftFooterText = leftFooterBase
            Text(
                text = leftFooterText,
                color = when {
                    card.closing && card.bound -> Glass.Amber
                    blocked -> Glass.Error
                    card.warmPaused -> Glass.Emerald
                    else -> Glass.Cyan
                },
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.weight(1f)
            )
            if (card.stuckSpinner && !blocked && card.urlPath.contains("psgninput")) {
                Text(
                    text = "Retry Continue",
                    color = Glass.TextPrimary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(ShapeTokens.pill)
                        .background(Glass.Cyan.copy(alpha = 0.20f), ShapeTokens.pill)
                        .border(1.dp, Glass.Cyan.copy(alpha = 0.65f), ShapeTokens.pill)
                        .clickable(onClick = onRetryContinue)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Text(
                text = SlotNetworkOrchestrator.tileRouteText(card.route, networkLabel),
                color = Glass.TextSecondary,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier
                    .widthIn(max = 120.dp)
                    .clip(ShapeTokens.pill)
                    .background(Glass.Canvas.copy(alpha = 0.45f), ShapeTokens.pill)
                    .border(1.dp, Glass.TextMuted.copy(alpha = 0.35f), ShapeTokens.pill)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

/** A SurfaceView displaying a live cross-process SurfaceControlViewHost
 *  SurfacePackage from a slot process. setChildSurfacePackage is called
 *  ONLY when the package instance changes: the framework releases the
 *  previously bound package on rebind, so re-setting the same instance
 *  would release its own SurfaceControl. Touch/scroll/click on this
 *  SurfaceView are forwarded to the hosted WebView by the system via the
 *  package input-transfer token — no manual touch injection here. */
@Composable
private fun LiveSurfaceView(
    surfacePackage: android.view.SurfaceControlViewHost.SurfacePackage,
    layoutKey: String,
    packageProvider: () -> android.view.SurfaceControlViewHost.SurfacePackage?,
    frameRateHz: Float = 0f,
    hostWidthPx: Int,
    hostHeightPx: Int,
    slot: Int,
    onSizeChangedPx: (Int, Int) -> Unit,
    onTouchNormalized: (Float, Float, Int) -> Unit,
    onTouchMulti: (FloatArray, FloatArray, IntArray, Int, Int, Long, Long) -> Unit = { _, _, _, _, _, _, _ -> }
) {
    val context = LocalContext.current
    // State declared BEFORE the SurfaceView so holder callbacks (which fire
    // on surface create/change after ANY layout move between Auto Split and
    // 4-Grid) always see the latest cell/host sizes.
    // Identity of the card package instance this view bound. A new
    // instance (Expand detach -> re-host publishes a fresh generation)
    // must rebind even without a layoutKey change, or the cell stays
    // bound to the released copy and renders black.
    var boundForPkg by remember(slot, layoutKey) {
        mutableStateOf<android.view.SurfaceControlViewHost.SurfacePackage?>(null)
    }
    // Recreate hardening: boundForPkg is the LIVE-surface latch (cleared
    // on surfaceDestroyed); previouslyBoundPkg survives destruction so
    // surfaceCreated knows this view instance must rebind a FRESH copy.
    // surfaceLive tracks holder liveness for this view instance.
    var previouslyBoundPkg by remember(slot, layoutKey) {
        mutableStateOf<android.view.SurfaceControlViewHost.SurfacePackage?>(null)
    }
    var surfaceLive by remember(slot, layoutKey) { mutableStateOf(false) }
    // Latest-value holders so holder callbacks (created once inside
    // remember) always rebind/relay with current params, never stale ones.
    val latestSurfacePackage by androidx.compose.runtime.rememberUpdatedState(surfacePackage)
    val latestPackageProvider by androidx.compose.runtime.rememberUpdatedState(packageProvider)
    val latestOnSizeChangedPx by androidx.compose.runtime.rememberUpdatedState(onSizeChangedPx)
    var cellSize by remember(slot, layoutKey) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var hostSize by remember(slot, layoutKey) {
        mutableStateOf(androidx.compose.ui.unit.IntSize(hostWidthPx, hostHeightPx))
    }
    var currentFrameRate by remember(slot, layoutKey) { mutableStateOf(frameRateHz) }

    val surfaceView = remember(slot, layoutKey, frameRateHz) {
        SurfaceView(context).apply {
            DisplayRefresh.voteHighFrameRateCategory(this)
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val viewRef = this
                holder.addCallback(object : android.view.SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                        if (currentFrameRate > 0f) {
                            DisplayRefresh.setSurfaceFrameRate(holder.surface, currentFrameRate)
                        }
                        // Ask the parent to recompute the transparent region
                        // for the (re)created surface. There is no public
                        // SurfaceView.requestTransparentRegion(); the real
                        // API is ViewParent.requestTransparentRegion(child),
                        // the exact call AOSP makes from onAttachedToWindow.
                        runCatching { viewRef.parent?.requestTransparentRegion(viewRef) }
                        // Recreate hardening: this view instance previously
                        // bound a package (previouslyBoundPkg != null) but
                        // its live latch was cleared by surfaceDestroyed, so
                        // rebind a FRESH parcel copy and re-relay the size
                        // so the host relayouts. NEVER re-set the same
                        // instance on a live surface (the framework releases
                        // its SurfaceControl): the card-instance fallback is
                        // skipped when it IS the previously bound one, and
                        // the cleared latch lets update{} retry a fresh
                        // copy on the next recompose. First mount (never
                        // bound) and surfaces already bound by update{}
                        // (boundForPkg != null) skip this entirely.
                        val recreating = previouslyBoundPkg != null &&
                            boundForPkg == null && !surfaceLive
                        surfaceLive = true
                        if (recreating) {
                            val target = latestSurfacePackage
                            val fresh = runCatching { latestPackageProvider() }.getOrNull()
                            val pkgToBind = fresh ?: target.takeIf { it !== previouslyBoundPkg }
                            if (pkgToBind != null) {
                                runCatching { viewRef.setChildSurfacePackage(pkgToBind) }
                                    .onSuccess {
                                        boundForPkg = target
                                        previouslyBoundPkg = target
                                        android.util.Log.w(
                                            "QBSurfaceCell",
                                            "rebound-after-recreate slot=$slot key=$layoutKey"
                                        )
                                    }
                                    .onFailure {
                                        android.util.Log.w(
                                            "QBSurfaceCell",
                                            "rebind-after-recreate failed slot=$slot", it
                                        )
                                    }
                            }
                            val frame = runCatching { holder.surfaceFrame }.getOrNull()
                            val w = frame?.width()?.takeIf { it > 0 } ?: viewRef.width
                            val h = frame?.height()?.takeIf { it > 0 } ?: viewRef.height
                            if (w > 0 && h > 0) latestOnSizeChangedPx(w, h)
                        }
                    }

                    override fun surfaceChanged(
                        holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int
                    ) {
                        surfaceLive = true
                        // Relay the cell size so the slot process relayouts
                        // its hosted WebView to match (see Engine).
                        latestOnSizeChangedPx(width, height)
                    }

                    override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                        // Mark dead + clear the LIVE latch for this view
                        // instance; previouslyBoundPkg survives so the next
                        // surfaceCreated rebinds a fresh copy (see above).
                        surfaceLive = false
                        boundForPkg = null
                    }
                })
            }
            isFocusable = true
            isFocusableInTouchMode = true
            // Manual fallback: this listener only fires when the grid window
            // itself receives the touch (system input-transfer to the
            // embedded WebView, when active, targets the embedded window
            // instead) — so forwarding here never double-fires.
            setOnTouchListener { v, ev ->
                val action = ev.actionMasked
                if (ev.pointerCount >= 2 &&
                    (action == android.view.MotionEvent.ACTION_POINTER_DOWN ||
                        action == android.view.MotionEvent.ACTION_MOVE)
                ) {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                } else if (action == android.view.MotionEvent.ACTION_UP ||
                    action == android.view.MotionEvent.ACTION_CANCEL ||
                    (action == android.view.MotionEvent.ACTION_POINTER_UP &&
                        ev.pointerCount - 1 < 2)
                ) {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                }
                if (v.width > 0 && v.height > 0) {
                    if (ev.pointerCount >= 2) {
                        // Pinch: forward the full multi-pointer stream so
                        // the hosted WebView's zoom gesture detector sees
                        // ACTION_POINTER_DOWN/MOVE with pointerCount >= 2.
                        val n = ev.pointerCount
                        onTouchMulti(
                           FloatArray(n) { ev.getX(it) / v.width.toFloat() },
                            FloatArray(n) { ev.getY(it) / v.height.toFloat() },
                            IntArray(n) { ev.getPointerId(it) },
                            ev.actionMasked,
                            ev.actionIndex,
                            ev.downTime,
                            ev.eventTime
                        )
                    } else {
                        onTouchNormalized(
                            ev.x / v.width.toFloat(),
                            ev.y / v.height.toFloat(),
                            ev.actionMasked
                        )
                    }
                }
                true
            }
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
    }
    // A fresh SurfaceView instance (e.g. frame-rate vote change) must not
    // inherit a stale live latch from the previous instance: clear it so
    // surfaceCreated/update rebind a fresh copy on the new instance.
    androidx.compose.runtime.DisposableEffect(surfaceView) {
        boundForPkg = null
        surfaceLive = false
        onDispose { }
    }
    // NOTE: cell size is relayed synchronously from onGloballyPositioned
    // below (layout phase, new size already known). Reading cellSize only
    // inside update{} would never re-fire on mode switches (verified live).
    androidx.compose.runtime.key(layoutKey) {
    androidx.compose.ui.viewinterop.AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val sz = coords.size
                if (sz != cellSize) {
                    cellSize = sz
                    onSizeChangedPx(sz.width, sz.height)
                }
            },
        factory = { surfaceView },
        update = { v ->
            if (hostSize.width != hostWidthPx || hostSize.height != hostHeightPx) {
                hostSize = androidx.compose.ui.unit.IntSize(hostWidthPx, hostHeightPx)
            }
            if (currentFrameRate != frameRateHz) currentFrameRate = frameRateHz
            if (android.os.Build.VERSION.SDK_INT >= 30 && boundForPkg !== surfacePackage) {
                // Bind a FRESH parcel copy (the framework consumes/nulls a
                // copy's control at bind, so a previously bound copy can
                // never re-bind). Latch by package identity only AFTER a
                // successful bind so failures retry next recompose.
                val pkg = runCatching { packageProvider() }.getOrNull() ?: surfacePackage
                runCatching { v.setChildSurfacePackage(pkg) }
                    .onSuccess {
                        boundForPkg = surfacePackage
                        previouslyBoundPkg = surfacePackage
                        android.util.Log.w("QBSurfaceCell", "bound slot=$slot key=$layoutKey")
                    }
                    .onFailure {
                        android.util.Log.w("QBSurfaceCell", "setChildSurfacePackage failed slot=$slot", it)
                    }
            }
        }
    )
    }
}

@Composable
private fun GridDetailLine(
    text: String,
    color: Color,
    fontWeight: FontWeight,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun QrZoomDialog(qr: android.graphics.Bitmap, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Scan with UPI app",
                    color = Color.Black,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.weight(1f))
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = "Payment QR full screen",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .aspectRatio(1f)
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Tap anywhere to close",
                    color = Color(0xFF666666),
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}

