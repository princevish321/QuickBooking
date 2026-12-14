package com.quickbooking.app.ui.webview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Environment
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.quickbooking.app.QuickBookingApp
import com.quickbooking.app.data.local.SlotStatusBus
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.DeviceProfileGenerator
import com.quickbooking.app.data.model.IrctcPing
import com.quickbooking.app.data.model.PingLevel
import com.quickbooking.app.data.model.SlotConfig
import com.quickbooking.app.data.model.TatkalPreWarm
import com.quickbooking.app.data.model.SlotStatus
import com.quickbooking.app.data.model.formatCompactJourneyDate
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.remote.SeatPillState
import com.quickbooking.app.data.remote.SeatPillStatus
import com.quickbooking.app.ui.slots.FloatingSlotBar
import com.quickbooking.app.ui.slots.MultiSlotGridActivity
import com.quickbooking.app.ui.slots.SlotNetworkOrchestrator
import com.quickbooking.app.ui.slots.OffscreenWebViewEngine
import com.quickbooking.app.ui.slots.SlotLabelFormatter
import com.quickbooking.app.ui.slots.SlotLabelPrefs
import com.quickbooking.app.ui.slots.SlotLaunch
import com.quickbooking.app.ui.slots.SlotPreviewCapture
import com.quickbooking.app.ui.slots.SurfaceControlViewHostEngine
import com.quickbooking.app.ui.slots.SlotSettingsScreen
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.QbIcons
import com.quickbooking.app.ui.theme.ShapeTokens
import com.quickbooking.app.ui.theme.SpringVisibility
import com.quickbooking.app.ui.theme.responsiveMetricsFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PauseIcon: ImageVector = ImageVector.Builder(
    name = "Pause",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    path(fill = SolidColor(Color.White)) {
        moveTo(6f, 5f)
        horizontalLineTo(10f)
        verticalLineTo(19f)
        horizontalLineTo(6f)
        close()
        moveTo(14f, 5f)
        horizontalLineTo(18f)
        verticalLineTo(19f)
        horizontalLineTo(14f)
        close()
    }
}.build()

private val TopPillShape = ShapeTokens.pill
private val OverlayShape = RoundedCornerShape(20.dp)
private val BarPillShape = ShapeTokens.pill

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BookingWebViewScreen(
    viewModel: BookingViewModel,
    onBack: () -> Unit,
    slotIndex: Int = 0,
    onOpenSlotSettings: (Int) -> Unit = {},
    // Awaited switch: the implementation wipes cookies (serialized), clears
    // the proxy override and closes the bridge, THEN runs [afterClear].
    // Callers must load ENTRY only inside afterClear (master audit P0).
    onSwitchProxyDirect: (afterClear: () -> Unit) -> Unit = { it() },
    onTryAnotherProxy: () -> Unit = {},
    onNewDeviceAndReload: () -> Unit = {},
    initialLoadDelayMs: Long = 0L,
    preWarmMode: Boolean = false
) {
    val context = LocalContext.current
    // Ghosting elimination: kill the window crossfade so this Expanded
    // top bar never overlaps the grid (MultiSlotGridActivity) top bar
    // translucently during Expand/Grid/Leave activity transitions.
    LaunchedEffect(Unit) {
        runCatching {
            (context as? android.app.Activity)?.overridePendingTransition(0, 0)
        }
    }
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboardManager.current
    val state by viewModel.state.collectAsState()
// User-directed browser fallback (master audit Part A): opens the
    // official IRCTC page in the device browser. IMPORTANT: browser and
    // WebView keep SEPARATE cookies/sessions — the user signs in again
    // there; local form data (already persisted by the editor) is
    // unaffected, and this does not finish/destroy the slot WebView.
    val openIrctcInBrowser: () -> Unit = remember(context) {
        {
            val target = state.currentUrl
                .takeIf { it.startsWith("https://www.irctc.co.in", ignoreCase = true) }
                ?: IrctcBrowserStealthConfig.ENTRY_URL
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(target)).apply {
                        addCategory(Intent.CATEGORY_BROWSABLE)
                    }
                )
            }.onFailure {
                android.widget.Toast.makeText(
                    context, "No browser found on this device", android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val pendingScript by viewModel.scriptToInject.collectAsState()
    var logsExpanded by remember { mutableStateOf(false) }
    var availExpanded by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    // Rehearsal simulated offset: when active it overrides the synced
    // offset below (local clock state + VM trigger math); when cleared
    // (null) the normal sync/page-clock loops resume on their next sample.
    val simulatedOffsetMs by NtpClockSync.simulatedOffsetMs.collectAsState()
    var serverOffsetMs by remember {
        mutableLongStateOf(
            simulatedOffsetMs ?: NtpClockSync.loadPersisted(context) ?: 0L
        )
    }
    var serverTimeSynced by remember { mutableStateOf(false) }
    // Freshness of the last IRCTC page-header clock sample (elapsed
    // realtime). While fresh (<120 s) it outranks NTP/Date samples in
    // the sync loop below: IRCTC's own clock is the Tatkal authority.
    var lastIrctcPageClockElapsedMs by remember { mutableLongStateOf(0L) }
    var lastAttentionTick by remember { mutableIntStateOf(0) }
    val fallbackSuggestion by viewModel.fallbackSuggestion.collectAsState()
    val captchaBitmap by viewModel.captchaBitmap.collectAsState()
    val captchaContext by viewModel.captchaContext.collectAsState()
    val pingMs by viewModel.pingMs.collectAsState()
    val dryRunOn by viewModel.dryRun.collectAsState()
    val dryRunReached by viewModel.dryRunReached.collectAsState()
    val qrPayOn by viewModel.qrPayOn.collectAsState()
    val preWarmLabel by viewModel.preWarmLabel.collectAsState()
    val keepAliveScript by viewModel.keepAliveScript.collectAsState()
    val proxyBlock by viewModel.proxyBlock.collectAsState()
    val httpErrorCode by viewModel.httpErrorState.collectAsState()
    val rendererGone by viewModel.rendererGone.collectAsState()
    // Cancellation token for the delayed keep-session retry (master audit
    // D8): any other recovery action increments it, stale posts no-op.
    var recoveryRetryToken by remember { mutableLongStateOf(0L) }
    val fareExceed by viewModel.fareExceed.collectAsState()
    val ipIssueIp by viewModel.ipIssueIp.collectAsState()
    val ipIssueSinceMs by viewModel.ipIssueSinceMs.collectAsState()
    val stuckSpinner by viewModel.stuckSpinner.collectAsState()
    val warmPaused by viewModel.warmPaused.collectAsState()
    val seatPill by viewModel.seatPill.collectAsState()
    val qrCodeDataUrl by viewModel.qrCodeDataUrl.collectAsState()
    val qrSourceUrl by viewModel.qrSourceUrl.collectAsState()
    val proxyBlocked = proxyBlock.active
    var captchaText by remember { mutableStateOf(TextFieldValue("")) }

    // Slot wiring: slot 0 (main flow) passes no user-agent/fingerprint/proxy overrides.
    // The manager is remembered once, so slot params are read from the cached config
    // at first composition (slot-process AppContainer warmup has normally loaded it).
    val container = (context.applicationContext as QuickBookingApp).container
    val slotCfg = remember(slotIndex) {
        if (slotIndex in 1..4) container.slotConfigs.cached(slotIndex)
        else SlotConfig(slot = slotIndex)
    }
    val slotProfile = remember(slotCfg.deviceSeed) {
        DeviceProfileGenerator.generate(slotCfg.deviceSeed)
    }
    var showSettingsFor by remember { mutableStateOf<Int?>(null) }
    val slotStatusValue by viewModel.slotStatus.collectAsState()
    val slotConfigs by container.slotConfigs.configs.collectAsState()
    var slotSnapshots by remember { mutableStateOf<Map<Int, SlotStatus>>(emptyMap()) }
    val barStatuses = remember(slotSnapshots, slotStatusValue, slotIndex) {
        if (slotIndex in 1..4) slotSnapshots + (slotIndex to slotStatusValue) else slotSnapshots
    }

    val manager = remember(context, viewModel) {
        BookingWebViewManager(
            context = context,
            onEvent = viewModel::onScriptEvent,
            onUrlChanged = viewModel::onUrlChanged,
            onProgressChanged = viewModel::onProgress,
            onPageStarted = viewModel::onPageStarted,
            onPageFinished = viewModel::onPageFinished,
            preferredUpiPackageProvider = viewModel::preferredUpiPackage,
            // Native Chromium UA is preserved by the manager (no spoofed
            // version); JS fingerprint overrides are opt-in per slot (default OFF).
            slotMode = slotIndex in 1..4,
            fingerprintScript = if (slotIndex > 0 && slotCfg.experimentalFingerprint) {
                FingerprintScript.build(slotProfile)
            } else {
                null
            },
            proxyAuth = slotCfg.proxy.takeIf { it.isConfigured() && slotIndex > 0 }
        )
    }

    // Zero-reload offscreen rendering (slots 1..4 only): when this slot's
    // activity is backgrounded (ON_STOP) the engine moves its WebView onto
    // a VirtualDisplay surface so Chromium keeps producing frames for the
    // grid preview; ON_START moves it back before the first foreground
    // frame. Strictly additive: a refused attach leaves the existing
    // draw-capture loop below as the fallback, and the main flow
    // (slot 0) never constructs an engine. `context` here is the host
    // Activity in slot processes (LocalContext.current). Main-thread
    // calls only; the engine never throws.
    val offscreenEngine = remember(manager, slotIndex) {
        if (slotIndex in 1..4) OffscreenWebViewEngine(context, manager.webView, slotIndex) else null
    }

    // True live surface engine (slots 1..4 only, API 30+): hosts a
    // SurfaceControlViewHost whose SurfacePackage is handed to the main
    // process (MultiSlotGridActivity) via SlotSurfaceClient so each 2x2
    // quadrant renders the slot's live hardware-accelerated WebView surface
    // with zero bitmap encoding. Falls back to bitmap capture on API < 30.
    val svhEngine = remember(manager, slotIndex) {
        // API 30+ only: never load SCVH classes on older devices (minSdk 26).
        if (slotIndex in 1..4 && android.os.Build.VERSION.SDK_INT >= 30) {
            SurfaceControlViewHostEngine(context, manager.webView, slotIndex)
        } else null
    }

    DisposableEffect(offscreenEngine) {
        onDispose { runCatching { offscreenEngine?.release() } }
    }

    // Gateway manual-handoff recovery: a restored WebView (or an
    // intermediate sensitive hop) can latch MANUAL_HANDOFF with the
    // automation paused, so the gateway script never injects and the QR
    // chain stalls. One-shot per URL: when parked in MANUAL_HANDOFF on a
    // known gateway route, clear via the normal Step Retry path.
    var manualRecoveryTried by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(state.portalStage, state.currentUrl, state.isPageLoading) {
        val url = state.currentUrl
        if (state.portalStage == PortalStage.MANUAL_HANDOFF &&
            !state.isPageLoading &&
            url.isNotBlank() &&
            url !in manualRecoveryTried &&
            AutoFillEngine.isPaymentGatewayRoute(url)
        ) {
            manualRecoveryTried = manualRecoveryTried + url
            viewModel.retryRequested()
            manager.retryStep()
        }
    }

    // Pane-matched auto-fit: each SCVH relayout (grid cell resize) re-applies
    // the WebView overview/zoom plan for the new pane size.
    LaunchedEffect(svhEngine, manager) {
        svhEngine?.onPaneSizeChanged = { w, h -> manager.applyAutoFitForPane(w, h) }
        svhEngine?.onZoomCommand = { dir ->
            when (dir) {
                1 -> manager.zoomInStep()
                -1 -> manager.zoomOutStep()
                else -> manager.fitAutoFitZoom()
            }
        }
    }

    // Pre-Warm mode (slots 1..4, launcher/grid toggled): the session loads
    // and seeds Akamai cookies, then automation PAUSES in "Warm & Ready"
    // (existing togglePause/pauseScript path) with light 45s keep-alive
    // activity (no reloads, cookies never touched) until the user taps Go
    // or the Tatkal auto-go instant (09:57:30 / 10:57:30, TatkalPreWarm).
    var warmReadyActive by remember(slotIndex, preWarmMode) { mutableStateOf(preWarmMode) }
    fun goFromPreWarm() {
        warmReadyActive = false
        viewModel.goFromWarm()
    }
    LaunchedEffect(preWarmMode) {
        if (preWarmMode) viewModel.enterWarmPaused()
    }
    LaunchedEffect(warmReadyActive) {
        if (!warmReadyActive) return@LaunchedEffect
        var lastKeepAliveMs = 0L
        while (true) {
            val nowMs = System.currentTimeMillis()
            val journey = container.profiles.cached(viewModel.state.value.profileId)?.journey
            if (journey != null) {
                val goAtMs = TatkalPreWarm.preWarmAutoGoEpochMs(
                    nowMs, serverOffsetMs, journey.travelClass, journey.quota
                )
                if (nowMs >= goAtMs) {
                    goFromPreWarm()
                    break
                }
            }
            // Auto-dismiss the IRCTC welcome language modal even while
            // automation is paused (script tick is halted in Warm & Ready).
            runCatching {
                manager.webView.evaluateJavascript(
                    "(function(){try{var b=(document.body?(document.body.innerText||" +
                        "document.body.textContent||''):'').toUpperCase();" +
                        "if(b.indexOf('WELCOME TO IRCTC')===-1&&" +
                        "b.indexOf('PREFERRED LANGUAGE')===-1)return 'none';" +
                        "var els=document.querySelectorAll('button,span,div,a');" +
                        "for(var i=0;i<els.length;i++){var t=(els[i].innerText||" +
                        "els[i].textContent||'').trim().toUpperCase();" +
                        "if(t==='ENGLISH'){els[i].click();return 'clicked';}}" +
                        "return 'none';}catch(e){return 'err';}})()",
                    null
                )
            }
            if (nowMs - lastKeepAliveMs >= 45_000L) {
                lastKeepAliveMs = nowMs
                manager.keepWebViewAliveForPayment()
                runCatching {
                    manager.webView.evaluateJavascript(
                        "(function(){try{window.scrollBy(0,1);window.scrollBy(0,-1);" +
                            "if(document.activeElement&&document.activeElement.blur)" +
                            "document.activeElement.blur();}catch(e){}})()",
                        null
                    )
                }
            }
            delay(5_000)
        }
    }

    DisposableEffect(svhEngine) {
        // Engine construction only registers in SlotSurfaceRegistry; hosting
        // (WebView reparent into SurfaceControlViewHost) happens on ON_STOP
        // via the lifecycle observer below, foreground stays untouched.
        onDispose { runCatching { svhEngine?.release() } }
    }

    LaunchedEffect(slotIndex) {
        if (slotIndex in 1..4) {
            container.slotConfigs.awaitLoad()
        }
    }

    LaunchedEffect(slotIndex) {
        if (slotIndex in 1..4) {
            while (true) {
                slotSnapshots = withContext(Dispatchers.IO) {
                    SlotStatusBus.readAll(context).mapValues { it.value.status }
                }
                delay(2000)
            }
        }
    }

    LaunchedEffect(slotIndex, slotStatusValue, state.portalStage, state.currentUrl, qrCodeDataUrl, qrSourceUrl, httpErrorCode, proxyBlocked, ipIssueIp, ipIssueSinceMs, stuckSpinner, state.availabilityStatus, warmPaused) {
        if (slotIndex in 1..4) {
            val cfg = slotConfigs.firstOrNull { it.slot == slotIndex } ?: slotCfg
            // Rich grid snapshot, computed from the bound profile + VM flows.
            val profile = container.profiles.cached(state.profileId)
            val journey = profile?.journey
            val hasQr = !qrCodeDataUrl.isNullOrBlank() || !qrSourceUrl.isNullOrBlank()
            val trainNumber = journey?.trainNumber?.trim().orEmpty()
                .ifBlank { journey?.selectedTrain?.number?.trim().orEmpty() }
            val stageLabel = slotStageLabel(state.portalStage, trainNumber, hasQr)
            val routeLabel = journey?.let { j ->
                val fromCode = j.fromCode.trim().ifBlank { "?" }
                val toCode = j.toCode.trim().ifBlank { "?" }
                val dateShort = formatCompactJourneyDate(j.date)
                    .ifBlank { j.date.trim().take(5) }
                val travelClass = j.travelClass.trim()
                buildString {
                    append("$fromCode → $toCode")
                    if (dateShort.isNotBlank()) append(" • $dateShort")
                    if (travelClass.isNotBlank()) {
                        append(" • $travelClass (${quotaCode(j.quota)})")
                    }
                }
            }.orEmpty()
            val trainLabel = journey?.let { j ->
                val name = j.trainName.trim()
                    .ifBlank { j.selectedTrain?.name?.trim().orEmpty() }
                when {
                    trainNumber.isNotBlank() && name.isNotBlank() -> "$trainNumber $name"
                    trainNumber.isNotBlank() -> trainNumber
                    else -> name
                }
            }.orEmpty()
            val passengersLabel = profile?.passengers.orEmpty()
                .filter { it.name.isNotBlank() }
                .joinToString(";") { p ->
                    val genderFirst = p.gender.trim().firstOrNull()
                        ?.uppercaseChar()?.toString().orEmpty()
                    val parts = listOfNotNull(
                        p.age?.toString(),
                        genderFirst.takeIf { it.isNotBlank() },
                        slotBerthShort(p.berth).takeIf { it.isNotBlank() }
                    )
                    "${p.name.trim()} (${parts.joinToString(",")})"
                }
            val paymentMethodSource = profile?.payment?.method?.trim()
                ?.ifBlank { journey?.paymentMethod.orEmpty() }
                .orEmpty()
                .ifBlank { journey?.paymentMethod.orEmpty() }
            val methodLabel = if (profile != null) {
                BookingOptions.paymentMethodLabel(paymentMethodSource)
            } else {
                ""
            }
            val modeLabel = journey?.paymentMode?.trim().orEmpty()
            val basePayment = when {
                methodLabel.isNotBlank() && modeLabel.isNotBlank() &&
                    !modeLabel.equals(methodLabel, ignoreCase = true) ->
                    "$methodLabel • $modeLabel"
                else -> methodLabel.ifBlank { modeLabel }
            }
            val paymentLabel = if (hasQr) {
                if (basePayment.isBlank()) "QR Pay" else "QR Pay • $basePayment"
            } else {
                basePayment
            }
            withContext(Dispatchers.IO) {
                SlotStatusBus.publish(
                    context,
                    slotIndex,
                    slotStatusValue,
                    cfg.displayTag(),
                    state.profileId,
                    stage = stageLabel,
                    route = routeLabel,
                    train = trainLabel,
                    passengers = passengersLabel,
                    payment = paymentLabel,
                    qrDataUrl = qrCodeDataUrl.orEmpty(),
                    qrSrc = qrSourceUrl.orEmpty(),
                    // Same alert the VM telemetry publishes: without this,
                    // this publisher clobbers the blocked signal (last
                    // writer wins on the shared status file) and the grid
                    // overlay flickers/never appears.
                    stepLabel = slotStageLabel(state.portalStage, trainNumber, hasQr),
                    stepAction = state.stageMessage,
                    stepIndex = com.quickbooking.app.ui.webview.SlotStepMapper.stepFor(state.portalStage),
                    urlPath = runCatching { java.net.URI(state.currentUrl).path }.getOrNull().orEmpty()
                        .ifBlank { state.currentUrl },
                    alert = when {
                        httpErrorCode != null -> "HTTP $httpErrorCode blocked"
                        proxyBlocked -> "Proxy blocked by IRCTC"
                        else -> ""
                    },
                    proxyExit = if (slotCfg.proxy.isConfigured()) "Proxy • OK" else "Direct",
                    ipIssue = ipIssueIp,
                    ipIssueSinceMs = ipIssueSinceMs,
                    stuckSpinner = stuckSpinner,
                    availability = state.availabilityStatus,
                    warmPaused = warmPaused
                )
            }
        }
    }

    // Periodic slot preview thumbnails for the multi-slot grid (drawn on
    // Main, downscaled inside capture()); skipped for the main slot.
    LaunchedEffect(slotIndex) {
        if (slotIndex in 1..4) {
            var lastPreviewHash = 0
            while (true) {
                delay(400)
                withContext(Dispatchers.Main) {
                    runCatching {
                        // Keep the (possibly occluded) WebView drawing so
                        // grid previews stay live; write only on frame change.
                        manager.keepWebViewAliveForPayment()
                        // While the offscreen engine is attached it owns the
                        // preview file (ImageReader writes on frame change),
                        // so skip draw-capture to avoid racing its writes.
                        // When not attached (foreground, or a refused attach)
                        // this existing draw path remains the fallback.
                        if (offscreenEngine?.isOffscreen != true && svhEngine?.isHosted != true) {
                            val newHash = SlotPreviewCapture.captureIfChanged(
                                manager.webView,
                                File(context.filesDir, "slot_preview_$slotIndex.jpg"),
                                lastPreviewHash
                            )
                            if (newHash >= 0) lastPreviewHash = newHash
                        }
                    }
                }
            }
        }
    }

    // Grid recovery/reload commands (slots 1..4 only): the 2x2 grid (main
    // process) atomically writes slot_recover_<n>.txt with payload
    // "cmd|epochMs|nonce" (clearcookiesretry / switchdirect / reload) in
    // the shared files dir; this loop runs them here in the slot process
    // with the exact single-tab recovery actions (cookies/WebView are
    // per-process). "close" lives in slot_cmd_<n>.txt and is owned by the
    // BookingSlotActivityBase poller. Commands older than this composition
    // or with a seen nonce are dropped, and every command is re-validated
    // against LIVE VM/manager state before executing (never mid-payment,
    // never on a sensitive/gateway route, never after the slot recovered).
    // SCVH/automation untouched: recovery only reloads portal pages like
    // the in-tab overlay buttons do.
    val currentOnSwitchProxyDirect by rememberUpdatedState(onSwitchProxyDirect)
    LaunchedEffect(slotIndex, manager) {
        if (slotIndex in 1..4) {
            val compositionStartMs = System.currentTimeMillis()
            var lastNonce: String? = null
            val cmdFile = File(context.filesDir, "slot_recover_$slotIndex.txt")
            while (true) {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        if (cmdFile.exists()) cmdFile.readText(Charsets.UTF_8).trim() else ""
                    }.getOrDefault("")
                }
                if (raw.isNotBlank()) {
                    val parts = raw.split("|")
                    val cmd = parts.getOrNull(0)?.trim()?.lowercase().orEmpty()
                    val epochMs = parts.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L
                    val nonce = parts.getOrNull(2)?.trim().orEmpty()
                    val fresh = epochMs >= compositionStartMs
                    val unseen = nonce.isNotBlank() && nonce != lastNonce
                    if (cmd in setOf(
                            "clearcookiesretry", "switchdirect", "reload",
                            "retrykeep", "prewarm", "go", "retrycontinue"
                        ) &&
                        fresh && unseen
                    ) {
                        lastNonce = nonce
                        runCatching { cmdFile.delete() }
                        withContext(Dispatchers.Main) {
                            // Re-validate against live flows (never stale
                            // composition captures): a recovered slot, a
                            // payment/gateway stage, a live UPI attempt, a
                            // present QR, or a sensitive route all drop the
                            // command instead of wiping the session.
                            val st = viewModel.state.value
                            val payStage = st.portalStage == PortalStage.PAYMENT_SELECTION ||
                                st.portalStage == PortalStage.MANUAL_HANDOFF ||
                                st.portalStage == PortalStage.COMPLETED
                            val sensitive = AutoFillEngine.isSensitiveRoute(st.currentUrl)
                            val blockedNow = viewModel.httpErrorState.value != null ||
                                viewModel.proxyBlock.value.active ||
                                viewModel.ipIssueIp.value.isNotBlank()
                            if (!manager.upiPaymentInFlight && !payStage && !sensitive &&
                                viewModel.qrCodeDataUrl.value.isNullOrBlank() &&
                                viewModel.qrSourceUrl.value.isNullOrBlank()
                            ) {
                                // Shared blocked-recovery body (clear-cookies retry
                                // and reload-while-blocked): cookie wipe + cache
                                // clear + resume automation + portal-root-first
                                // reload (seeds Akamai _abck), bypassing the
                                // manager same-URL no-op guard.
                                suspend fun loadPortalThenSearch() {
                                    // Single ENTRY load (master audit: the old
                                    // double load 2.5s apart could cancel the
                                    // first navigation's cookie seeding).
                                    // Direct WebView load bypasses the manager
                                    // same-URL no-op guard.
                                    manager.webView.loadUrl(
                                        IrctcBrowserStealthConfig.ENTRY_URL
                                    )
                                }
                                suspend fun clearCookiesAndReload() {
                                    // Serialized user-directed wipe: await
                                    // removal completion + flush before loading.
                                    CookieWipe.wipeAwait()
                                    runCatching { manager.webView.clearCache(true) }
                                    viewModel.resumeAfterHttpRecovery()
                                    loadPortalThenSearch()
                                }
                                when (cmd) {
                                    "retrykeep" -> {
                                        // Keep-session retry: 3s backoff, NO
                                        // cookie wipe (_abck/bm_sz preserved).
                                        if (blockedNow) {
                                            delay(3_000)
                                            viewModel.resumeAfterHttpRecovery()
                                            loadPortalThenSearch()
                                        }
                                    }
                                    "prewarm" -> viewModel.enterWarmPaused()
                                    "go" -> viewModel.goFromWarm()
                                    "clearcookiesretry" -> {
                                        if (blockedNow) clearCookiesAndReload()
                                    }
                                    "switchdirect" -> {
                                        val proxyConfigured = runCatching {
                                            container.slotConfigs.cached(slotIndex)
                                                .proxy.isConfigured()
                                        }.getOrDefault(false)
                                        if (blockedNow && proxyConfigured) {
                                            // Awaited: wipe + proxy-clear complete
                                            // before the single ENTRY load.
                                            currentOnSwitchProxyDirect {
                                                manager.clearProxyAuth()
                                                manager.webView.post {
                                                    runCatching { manager.webView.clearCache(true) }
                                                    viewModel.resumeAfterHttpRecovery()
                                                    manager.webView.loadUrl(
                                                        IrctcBrowserStealthConfig.ENTRY_URL
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    "retrycontinue" -> {
                                        // Stuck Please Wait on passenger page:
                                        // re-run the current step in place,
                                        // no reload, cookies/session untouched.
                                        viewModel.clearStuckSpinner()
                                        manager.retryStep()
                                    }
                                    else -> if (blockedNow) {
                                        // Fast refresh while blocked: auto-clear
                                        // cookies (same recovery as the overlay).
                                        clearCookiesAndReload()
                                    } else manager.reload()
                                }
                            }
                        }
                    } else {
                        // Stale/duplicate/unknown payload: consume so it can
                        // never execute on a later composition.
                        runCatching { cmdFile.delete() }
                    }
                }
                delay(700)
            }
        }
    }

    // UPI payments launch through this ActivityResultLauncher WITHOUT
    // FLAG_ACTIVITY_NEW_TASK: the UPI app stays in our task, finishes its PIN
    // activity, and returns its result straight back to this WebView.
    val upiLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        manager.onUpiActivityResult(result.resultCode, result.data)
    }

    // Full-brightness QR mode: boost screen brightness while a payment QR
    // is on screen so phone cameras scan it in <1s; restore afterwards.
    DisposableEffect(qrCodeDataUrl, qrSourceUrl) {
        val activity = context as? android.app.Activity
        val qrVisible = !qrCodeDataUrl.isNullOrBlank() || !qrSourceUrl.isNullOrBlank()
        if (qrVisible) {
            runCatching {
                activity?.window?.attributes = activity.window.attributes.apply {
                    screenBrightness = 1.0f
                }
            }
        }
        onDispose {
            runCatching {
                activity?.window?.attributes = activity.window.attributes.apply {
                    screenBrightness = android.view.WindowManager.LayoutParams
                        .BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    DisposableEffect(manager, upiLauncher) {
        manager.upiActivityLauncher = { intent ->
            upiLauncher.launch(intent)
            true
        }
        onDispose { manager.upiActivityLauncher = null }
    }

    // Keep JS timers alive while the user is inside the UPI app (ON_PAUSE must
    // NOT pauseTimers/drop the gateway session); on return, resume and, if the
    // launcher callback was missed, synthesize the UPI-return handling.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, manager, offscreenEngine, svhEngine) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                // Expanded/foreground: device-width viewport, zoom allowed.
                runCatching { manager.applyViewportOverride(grid = false) }
                // Returning to the foreground (Expand / tab switch): move
                // the WebView back onto the window surface BEFORE ON_RESUME /
                // the first frame is drawn, so re-entry is zero-reload
                // (no offscreen frame, no reload, no re-login — the
                // hasStartedSession guard in LaunchedEffect(Unit) also
                // skips portal load). No-op when not hosted/attached.
                runCatching {
                    svhEngine?.let { engine ->
                        if (engine.isHosted) engine.detachToForeground()
                    }
                    offscreenEngine?.let { engine ->
                        if (engine.isOffscreen) engine.detachToForeground()
                    }
                }
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                manager.onHostResumed()
            }
            if (event == Lifecycle.Event.ON_PAUSE && slotIndex in 1..4) {
                // Background slot: keep JS timers/automation ticking while
                // another slot is in the foreground (counteracts Chromium
                // background throttling of this WebView).
                manager.keepWebViewAliveForPayment()
            }
            if (event == Lifecycle.Event.ON_STOP && slotIndex in 1..4) {
                // Grid/quadrant rendering: 980px overview viewport.
                runCatching { manager.applyViewportOverride(grid = true) }
                // Fully backgrounded (still visible at ON_PAUSE, e.g. UPI /
                // multi-window, so the surface must not be stolen there):
                // keep timers alive first, then hand the WebView to the
                // virtual display. A refused attach is non-fatal — the
                // draw-capture loop above remains the preview fallback.
                // (BookingViewModel.appendLog is private and the manager
                // exposes no log, hence android.util.Log here.)
                manager.keepWebViewAliveForPayment()
                // Prefer the true live surface (60-120 FPS in the grid via
                // SurfaceControlViewHost); fall back to the proven
                // VirtualDisplay bitmap engine only if hosting is refused
                // (API < 30 or OEM failure). Never both: one WebView,
                // one parent at a time.
                // UPI guardrail: while a UPI PIN activity may be in front,
                // keep the proven VirtualDisplay path (Chromium stays
                // "visible"); SCVH only when no payment is in flight.
                val hostedLive = !manager.upiPaymentInFlight &&
                    runCatching { svhEngine?.attachOffscreenToHost() }.getOrNull() == true
                if (!hostedLive) {
                    val attached = runCatching { offscreenEngine?.attachOffscreen() }.getOrNull() == true
                    if (!attached) {
                        android.util.Log.w("QBVirtualDisplay", "attach dropped")
                    }
                } else {
                    android.util.Log.d("QBSVHEngine", "live surface hosted slot=$slotIndex")
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        if (showSettingsFor != null) {
            showSettingsFor = null
        } else if (!manager.goBack()) {
            showExitConfirm = true
        }
    }

    var portalRedirected by remember { mutableStateOf(false) }
    val portalReady by viewModel.portalReady.collectAsState()
    LaunchedEffect(Unit) {
        // Session guard: only the first composition of this VM instance
        // loads the portal. A slot-switch re-entry (zero-reload) finds the
        // session already started and skips the reload + overlay delay.
        if (!viewModel.hasStartedSession) {
            viewModel.markSessionStarted()
            // Multi-slot stagger: T2/T3/T4 wait their turn so simultaneous
            // cold hits from one IP don't trip Akamai's burst rate limit.
            if (initialLoadDelayMs > 0) delay(initialLoadDelayMs)
            // Drop any stale preview from a previous session before the
            // first load, so the grid never shows a dead session's frame
            // (the capture loop / offscreen engine rewrites it from here).
            if (slotIndex in 1..4) {
                withContext(Dispatchers.IO) {
                    SlotPreviewCapture.purgePreview(
                        File(context.filesDir, "slot_preview_$slotIndex.jpg")
                    )
                }
            }
            // Single-tab identity reset: if the bound form's IRCTC username
            // changed since the last single-tab session, flush cookies +
            // WebStorage BEFORE first portal load so IRCTC cannot stay
            // logged into the previous User ID. (Slots 1..4 do this at the
            // activity gate; this covers slot 0 / main-process booking.)
            if (slotIndex == 0) {
                val boundUsername = container.profiles
                    .cached(viewModel.state.value.profileId)
                    ?.journey?.username?.trim().orEmpty()
                if (boundUsername.isNotBlank()) {
                    val identityFile = File(context.filesDir, "slot_identity_0.txt")
                    val storedUsername = withContext(Dispatchers.IO) {
                        runCatching {
                            if (identityFile.exists()) {
                                identityFile.readText(Charsets.UTF_8).trim()
                            } else ""
                        }.getOrDefault("")
                    }
                    if (com.quickbooking.app.ui.slots.IdentityGuard
                            .shouldResetCookies(storedUsername, boundUsername)
                    ) {
                        // Await wipe completion (+flush) before the identity
                        // file below is advanced, so a raced wipe is retried
                        // on next launch instead of being silently consumed.
                        withContext(Dispatchers.Main) { CookieWipe.wipeAwait() }
                        withContext(Dispatchers.IO) {
                            runCatching { android.webkit.WebStorage.getInstance().deleteAllData() }
                        }
                    }
                    withContext(Dispatchers.IO) {
                        runCatching { identityFile.writeText(boundUsername, Charsets.UTF_8) }
                    }
                }
            }
            // Portal entry first: let Akamai seed its _abck cookie on the
            // clean /nget/ root hit before the train-search deep link
            // (avoids 403s).
            manager.loadUrl(AutoFillEngine.IRCTC_PORTAL_URL)
            delay(2500)
            viewModel.dismissInitialOverlay()
        }
    }
    LaunchedEffect(portalReady, state.currentUrl) {
        val onTrainSearch = state.currentUrl.contains("irctc.co.in/nget/train-search")
        if (!portalRedirected && (portalReady || onTrainSearch)) {
            portalRedirected = true
            if (!onTrainSearch) {
                // Initial entry deep-link only: ENTRY_URL with the explicit
                // Accept-Language header map (the preceding portal-root seed
                // load in LaunchedEffect(Unit) is preserved unchanged).
                manager.webView.loadUrl(
                    IrctcBrowserStealthConfig.ENTRY_URL,
                    mapOf(
                        "Accept-Language" to IrctcBrowserStealthConfig.ACCEPT_LANGUAGE,
                        "X-Requested-With" to ""
                    )
                )
            }
        }
    }

    LaunchedEffect(pendingScript) {
        val script = pendingScript ?: return@LaunchedEffect
        // Never execute automation scripts on Chromium error pages.
        if (!state.currentUrl.startsWith("chrome-error://", ignoreCase = true)) {
            manager.evaluateScript(script)
        }
        viewModel.consumeScript()
    }

    // Pre-warm keep-alive goes straight to the WebView (never the full-script
    // path, which would reboot the automation state machine).
    LaunchedEffect(keepAliveScript) {
        val script = keepAliveScript ?: return@LaunchedEffect
        runCatching { manager.webView.evaluateJavascript(script, null) }
        viewModel.consumeKeepAliveScript()
    }

    DisposableEffect(viewModel) {
        viewModel.pingProxy = slotCfg.proxy.takeIf { it.isConfigured() }?.toJavaProxy()
        viewModel.startPingLoop()
        onDispose { viewModel.stopPingLoop() }
    }

    LaunchedEffect(dryRunReached) {
        if (dryRunReached) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    LaunchedEffect(captchaContext) {
        captchaText = TextFieldValue("")
    }

    LaunchedEffect(state.isAutomationPaused) {
        if (state.isAutomationPaused) manager.pauseScript() else manager.resumeScript()
    }

    // Rehearsal override: while a simulated offset is active it replaces
    // the synced offset for the local clock and the VM trigger math (the
    // tier record itself is never written from the simulated value).
    LaunchedEffect(simulatedOffsetMs) {
        simulatedOffsetMs?.let { simulated ->
            serverOffsetMs = simulated
            serverTimeSynced = true
            viewModel.setServerOffsetMs(simulated)
        }
    }

    // IRCTC page-header clock: mirror VM samples into local clock state
    // and persist cross-process so Home/Grid pills converge on IRCTC time.
    val irctcPageClockSample by viewModel.irctcPageClock.collectAsState()
    LaunchedEffect(irctcPageClockSample) {
        irctcPageClockSample?.let { sample ->
            lastIrctcPageClockElapsedMs = sample.receivedElapsedMs
            // Tier-1 record updates the BASE (user trim preserved); the
            // trigger/clock must use the EFFECTIVE base+trim.
            NtpClockSync.recordExternalOffset(context, sample.offsetMs)
            val simulated = simulatedOffsetMs
            if (simulated != null) {
                serverOffsetMs = simulated
                serverTimeSynced = true
                viewModel.setServerOffsetMs(simulated)
            } else {
                val effective = NtpClockSync.offsetMs.value ?: sample.offsetMs
                serverOffsetMs = effective
                serverTimeSynced = true
                viewModel.setServerOffsetMs(effective)
            }
        }
    }

    // IRCTC server-time sync (HTTP Date header) keeps the clock/countdown honest.
    LaunchedEffect(Unit) {
        // Seed the VM from the persisted calibration immediately so the
        // first pre-warm/scheduler computation is never uncorrected.
        viewModel.setServerOffsetMs(serverOffsetMs)
        while (true) {
            val slotProxy = slotCfg.proxy.takeIf { it.isConfigured() }?.toJavaProxy()
            // Authority order: fresh IRCTC page-header clock (event-driven
            // above) > IRCTC HTTP Date header (RTT-compensated) > SNTP.
            // The nget shell renders no header clock, so Date is normally
            // the live IRCTC source; SNTP is only the fallback.
            // Tier guard: the CDN Date reading may only apply/persist when
            // no Tier-1 (backend) or Tier-2 (manual trim) calibration has
            // ever been recorded — it must never overwrite the real IRCTC
            // backend offset. sync() applies the same guard internally.
            val dateOffset = IrctcServerClock.fetchOffset(proxy = slotProxy)
            val cdnAllowed = NtpClockSync.acceptsCdn()
            val offset = if (dateOffset != null && cdnAllowed) {
                dateOffset
            } else {
                NtpClockSync.sync(context, slotProxy)
            }
            val pageClockFresh = lastIrctcPageClockElapsedMs > 0L &&
                android.os.SystemClock.elapsedRealtime() - lastIrctcPageClockElapsedMs < 120_000L
            val simulated = simulatedOffsetMs
            if (simulated != null) {
                // Rehearsal gate (like pageClockFresh): local clock + VM
                // trigger math run on the simulated offset (sync() may
                // still refresh the real tier record internally).
                serverOffsetMs = simulated
                serverTimeSynced = true
                viewModel.setServerOffsetMs(simulated)
            } else if (offset != null && !pageClockFresh) {
                serverOffsetMs = offset
                serverTimeSynced = true
                viewModel.setServerOffsetMs(offset)
                if (dateOffset != null && cdnAllowed) {
                    NtpClockSync.recordCdnFallback(context, offset)
                }
            }
            // Retry quickly while unsynced; steady-state refresh every 10 min.
            delay(if (offset == null && !pageClockFresh) 30_000L else 10 * 60 * 1000L)
        }
    }

    // 1/6 Init watchdog (screen-side so VM unit tests never spin periodic
    // loops under virtual time): stage stuck at LOADING for 45s past page
    // load -> ONE force script re-injection (fresh JS gen restarts the
    // fast-dismiss loop + modal cleaners). Never during a genuine pre-warm
    // deferral, never a page reload.
    LaunchedEffect(state.portalStage) {
        if (state.portalStage == PortalStage.LOADING) {
            delay(45_000L)
            if (viewModel.state.value.portalStage == PortalStage.LOADING &&
                !viewModel.isPreWarmPending() &&
                viewModel.consumeInitWatchdogBudget()
            ) {
                viewModel.forceScriptReinjection()
            }
        }
    }

    // Bounded high-load recovery: ONE keep-session step retry after the
    // orchestrator backoff (2.5s first attempt), granted by the VM policy
    // gate (never on Client-IP issues). retryStep re-injects the current
    // step script only — no reload, no cookie/session touch.
    LaunchedEffect(state.highLoadTick) {
        if (state.highLoadTick > 0) {
            val attempt = state.highLoadAutoRetriesUsed + 1
            delay(SlotNetworkOrchestrator.highLoadBackoffMs(attempt))
            viewModel.onHighLoadRetryDispatched()
            manager.retryStep()
        }
    }

    // CAPTCHA / attention alerts: haptic buzz, soft notification tone, keyboard focus + short toast.
    LaunchedEffect(state.attentionTick) {
        if (state.attentionTick > lastAttentionTick) {
            lastAttentionTick = state.attentionTick
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            runCatching { manager.webView.requestFocus() }
            Toast.makeText(context, state.stageMessage, Toast.LENGTH_SHORT).show()
            var tg: ToneGenerator? = null
            try {
                tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
                tg.startTone(ToneGenerator.TONE_PROP_BEEP, 140)
                delay(180L)
            } catch (_: Throwable) {
                // Ignore if device audio stream is unavailable or muted.
            } finally {
                runCatching { tg?.release() }
            }
        }
    }

    DisposableEffect(manager) {
        onDispose {
            manager.destroy()
        }
    }

    val topBarHairline = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.04f),
                Glass.Cyan.copy(alpha = 0.50f),
                Glass.Primary.copy(alpha = 0.35f),
                Glass.Gold.copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.06f)
            )
        )
    }

    GlassAmbientBackground {
        Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                // Single inset owner per host (lead integration fix): slot
                // activities host this screen directly with no outer
                // Scaffold, so slots 1-4 apply statusBarsPadding here;
                // slot 0 (AppNavHost route) already receives the outer
                // Scaffold content inset — applying it again would double.
                Column(
                    modifier = if (slotIndex in 1..4) {
                        Modifier.statusBarsPadding()
                    } else {
                        Modifier
                    }
                ) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TopAppBar(
                        windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Glass.GlassTop.copy(alpha = 0.94f),
                            titleContentColor = Glass.TextPrimary
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    if (!manager.goBack()) showExitConfirm = true
                                },
                                // Pill-clip the ripple like every other TopAppBar pill.
                                modifier = Modifier.clip(TopPillShape)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Glass.TextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        },
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassAppEmblem(size = 24.dp, corner = 8.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    val labelMode by SlotLabelPrefs.modeFlow.collectAsState()
                                    LiveClock(
                                        formName = state.profileName.ifBlank { "IRCTC Booking" },
                                        routeSummary = state.routeSummary,
                                        availabilityStatus = state.availabilityStatus,
                                        serverOffsetMs = serverOffsetMs,
                                        serverTimeSynced = serverTimeSynced,
                                        countdownLabel = state.countdownLabel,
                                        countdownTargetEpochMs = state.countdownTargetEpochMs,
                                        // ID Label mode: "@<user id>" leads the
                                        // expanded subtitle (label-only).
                                        identityPrefix = SlotLabelFormatter.subtitlePrefix(
                                            irctcUserId = state.irctcUserId,
                                            bound = state.profileId.isNotBlank(),
                                            mode = labelMode,
                                            formName = state.profileName
                                        )
                                    )
                                }
                                val pingLevel = IrctcPing.levelFor(pingMs)
                                val pingColor = when (pingLevel) {
                                    PingLevel.GOOD -> Glass.Emerald
                                    PingLevel.OK -> Glass.Warning
                                    PingLevel.SLOW -> Glass.Error
                                    PingLevel.UNKNOWN -> Glass.TextMuted
                                }
                                if (slotIndex in 1..4 && slotCfg.proxy.isConfigured()) {
                                    // Truthful proxy state (audit P1-13): reflect
                                    // block/unknown/slow instead of a frozen "OK".
                                    val proxyTone = when {
                                        proxyBlocked -> Glass.Error
                                        pingLevel == PingLevel.SLOW -> Glass.Error
                                        pingLevel == PingLevel.UNKNOWN -> Glass.Amber
                                        else -> Glass.Cyan
                                    }
                                    val proxyLabel = when {
                                        proxyBlocked -> "Proxy • Blocked"
                                        pingLevel == PingLevel.SLOW -> "Proxy • Slow"
                                        pingLevel == PingLevel.UNKNOWN -> "Proxy • ?"
                                        else -> "Proxy • OK"
                                    }
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 4.dp)
                                            .clip(TopPillShape)
                                            .background(proxyTone.copy(alpha = 0.16f))
                                            .border(1.dp, proxyTone.copy(alpha = 0.55f), TopPillShape)
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = proxyLabel,
                                            color = Glass.TextPrimary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(TopPillShape)
                                        .background(Glass.Canvas.copy(alpha = 0.35f))
                                        .border(1.dp, pingColor.copy(alpha = 0.60f), TopPillShape)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.refreshPingNow()
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(pingColor)
                                        )
                                        Text(
                                            text = IrctcPing.label(pingMs),
                                            color = Glass.TextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        },
                        actions = {
                            if (slotIndex in 1..4) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 2.dp)
                                        .clip(TopPillShape)
                                        .background(Glass.Canvas.copy(alpha = 0.35f))
                                        .border(1.dp, Glass.Cyan.copy(alpha = 0.35f), TopPillShape)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            context.startActivity(
                                                Intent(context, MultiSlotGridActivity::class.java)
                                            )
                                        }
                                        .padding(horizontal = 6.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "▦ Grid",
                                        color = Glass.TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (state.isStalled) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 2.dp)
                                        .clip(TopPillShape)
                                        .background(Glass.Warning.copy(alpha = 0.16f))
                                        .border(1.dp, Glass.Warning.copy(alpha = 0.85f), TopPillShape)
                                        .clickable {
                                            viewModel.retryRequested()
                                            manager.retryStep()
                                        }
                                        .padding(horizontal = 7.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Retry",
                                        color = Glass.Warning,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .clip(TopPillShape)
                                    .background(
                                        if (logsExpanded) Glass.Cyan.copy(alpha = 0.18f)
                                        else Glass.Canvas.copy(alpha = 0.35f)
                                    )
                                    .border(
                                        1.dp,
                                        Glass.Cyan.copy(alpha = if (logsExpanded) 0.85f else 0.35f),
                                        TopPillShape
                                    )
                                    .clickable { logsExpanded = !logsExpanded }
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.List,
                                        contentDescription = "Logs",
                                        tint = Glass.Cyan,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = state.debugLogs.size.toString(),
                                        color = Glass.Cyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    // Resuming from a halt must also reset the stalled step's flags,
                                    // otherwise the script immediately re-halts (e.g. payment mode).
                                    if (state.isAutomationPaused && state.bookingStage == BookingStage.SENSITIVE_HALT) {
                                        manager.retryStep()
                                    }
                                    viewModel.togglePause()
                                },
                                modifier = Modifier.clip(TopPillShape).size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.isAutomationPaused) Icons.Default.PlayArrow else PauseIcon,
                                    contentDescription = if (state.isAutomationPaused) "Resume automation" else "Pause automation",
                                    tint = if (state.isAutomationPaused) Glass.Warning else Glass.Cyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { manager.reload() },
                                modifier = Modifier.clip(TopPillShape).size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Reload page",
                                    tint = Glass.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    )
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(topBarHairline)
                    )
                    if (dryRunOn) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .clip(TopPillShape)
                                .background(Glass.Warning.copy(alpha = 0.16f))
                                .border(1.dp, Glass.Warning.copy(alpha = 0.85f), TopPillShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "DRY-RUN · Pay & Book paused" +
                                    if (dryRunReached) " ✓" else "",
                                color = Glass.Warning,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    if (warmReadyActive) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .clip(TopPillShape)
                                .background(Glass.Emerald.copy(alpha = 0.14f))
                                .border(1.dp, Glass.Emerald.copy(alpha = 0.55f), TopPillShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Warm & Ready",
                                color = Glass.Emerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(TopPillShape)
                                    .background(Glass.Emerald.copy(alpha = 0.28f))
                                    .border(1.dp, Glass.Emerald.copy(alpha = 0.85f), TopPillShape)
                                    .clickable { goFromPreWarm() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Go / Start Booking",
                                    color = Glass.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    if (preWarmLabel.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .clip(TopPillShape)
                                .background(Glass.Cyan.copy(alpha = 0.14f))
                                .border(1.dp, Glass.Cyan.copy(alpha = 0.55f), TopPillShape)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preWarmLabel,
                                color = Glass.Cyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                val bannerTone = when (state.portalStage) {
                    PortalStage.MANUAL_HANDOFF -> Glass.Warning
                    PortalStage.ERROR -> Glass.Error
                    PortalStage.PASSENGER_DETAILS, PortalStage.COMPLETED -> Glass.Emerald
                    else -> Glass.Cyan
                }
                BookingHudStrip(
                    stageLabel = state.portalStage.label,
                    stageMessage = state.stageMessage,
                    routeSummary = state.routeSummary,
                    tone = bannerTone,
                    isStalled = state.isStalled,
                    isPageLoading = state.isPageLoading,
                    progress = state.progress,
                    seatPill = seatPill,
                    availExpanded = availExpanded,
                    onToggleAvailExpanded = { availExpanded = !availExpanded },
                    onRetry = {
                        viewModel.retryRequested()
                        manager.retryStep()
                    },
                    onZoomOut = { manager.zoomOutStep() },
                    onZoomFit = { manager.fitAutoFitZoom() },
                    onZoomIn = { manager.zoomInStep() },
                    onOpenBrowser = { openIrctcInBrowser() },
                    stepPrefix = bookingStepPrefix(state.portalStage),
                    onOpenGrid = if (slotIndex in 1..4) {
                        { context.startActivity(Intent(context, MultiSlotGridActivity::class.java)) }
                    } else {
                        null
                    },
                    qrPayOn = qrPayOn,
                    onToggleQrPay = {
                        val next = !qrPayOn
                        viewModel.setQrPayOverride(next)
                        if (slotIndex in 1..4) {
                            com.quickbooking.app.ui.slots.SlotQrPayPrefs.set(
                                context, slotIndex, next
                            )
                        }
                    }
                )
                if (availExpanded) {
                    SeatAvailabilityPill(
                        state = seatPill,
                        onTap = { viewModel.onSeatPillTapped() }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))

                if (state.paymentBannerMessage.isNotBlank()) {
                    val paymentTone = when (state.paymentOutcomeKind) {
                        PaymentOutcomeKind.BOOKED -> Glass.Emerald
                        PaymentOutcomeKind.FAILED -> Glass.Error
                        PaymentOutcomeKind.PENDING, PaymentOutcomeKind.UNKNOWN, null ->
                            if (
                                state.upiStatus == UpiPaymentStatus.FAILURE ||
                                state.upiStatus == UpiPaymentStatus.CANCELLED
                            ) {
                                Glass.Error
                            } else {
                                Glass.Warning
                            }
                    }
                    GlassBanner(
                        text = state.paymentBannerMessage,
                        tone = paymentTone,
                        title = "Payment Result",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                    )
                    if (state.paymentOutcomeKind == PaymentOutcomeKind.BOOKED &&
                        state.paymentPnr.isNotBlank()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            com.quickbooking.app.ui.theme.GlassPillButton(
                                text = "Copy PNR",
                                onClick = {
                                    runCatching {
                                        clipboardManager.setText(
                                            androidx.compose.ui.text.AnnotatedString(state.paymentPnr)
                                        )
                                    }
                                    Toast.makeText(context, "PNR copied", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            com.quickbooking.app.ui.theme.GlassPillButton(
                                text = "Share Ticket",
                                onClick = {
                                    runCatching {
                                        val shareText = "Ticket Booked! PNR: ${state.paymentPnr}\n" +
                                            state.paymentBannerMessage
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                            putExtra(Intent.EXTRA_SUBJECT, "PNR ${state.paymentPnr}")
                                        }
                                        context.startActivity(
                                            Intent.createChooser(intent, "Share Ticket")
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            com.quickbooking.app.ui.theme.GlassPillButton(
                                text = "Save Screenshot",
                                onClick = {
                                    runCatching {
                                        val wv = manager.webView
                                        if (wv.width > 0 && wv.height > 0) {
                                            val bmp = Bitmap.createBitmap(
                                                wv.width, wv.height, Bitmap.Config.ARGB_8888
                                            )
                                            val canvas = Canvas(bmp)
                                            wv.draw(canvas)
                                            val values = ContentValues().apply {
                                                put(
                                                    MediaStore.Images.Media.DISPLAY_NAME,
                                                    "QuickBooking_PNR_${state.paymentPnr}.png"
                                                )
                                                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                                                put(
                                                    MediaStore.Images.Media.RELATIVE_PATH,
                                                    Environment.DIRECTORY_PICTURES + "/QuickBooking"
                                                )
                                            }
                                            val uri = context.contentResolver.insert(
                                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                                            )
                                            uri?.let { u ->
                                                context.contentResolver.openOutputStream(u)
                                                    ?.use { out ->
                                                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                                                    }
                                            }
                                            bmp.recycle()
                                            Toast.makeText(
                                                context, "Screenshot saved", Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (state.paymentOutcomeKind == PaymentOutcomeKind.FAILED) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            com.quickbooking.app.ui.theme.GlassPillButton(
                                text = "Retry Payment",
                                onClick = { viewModel.retryRequested() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                SpringVisibility(visible = logsExpanded) {
                    CollapsibleLogsSheet(
                        logs = state.debugLogs,
                        onClear = { viewModel.clearLogs() },
                        onClose = { logsExpanded = false }
                    )
                }

                // Bottom clearance for FloatingSlotBar (slots 1-4): the
                // foreground WebView reserves 64dp so the docked bar overlays
                // reserved space, never the QR/payment stage. Layout-only.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = if (slotIndex in 1..4) 64.dp else 0.dp)
                ) {
                    // Foreground always hosts the raw WebView directly
                    // (guardrail: single-tab path byte-identical). While
                    // backgrounded the lifecycle observer hands the WebView
                    // to SurfaceControlViewHost (preferred) or the
                    // VirtualDisplay engine, then restores it here on
                    // ON_START with zero reload.
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = {
                            manager.webView.apply {
                                // A View may have only one parent: when this
                                // factory re-runs (key change / re-attach after
                                // SCVH hosting), detach from the previous
                                // parent first or Compose crashes with
                                // "specified child already has a parent".
                                (parent as? ViewGroup)?.removeView(this)
                                // ARR high-rate vote (API 31+): persists across
                                // SCVH reparenting, so hosted surfaces stay at
                                // full device Hz. Guarded, never throws.
                                com.quickbooking.app.ui.slots.DisplayRefresh
                                    .voteHighFrameRateCategory(this)
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { view ->
                            // If a background engine failed to restore on
                            // ON_START, re-parent now so Expand never shows
                            // an empty booking screen. No-op in the normal
                            // hosted/restored flow.
                            val hostedOrOffscreen =
                                svhEngine?.isHosted == true || offscreenEngine?.isOffscreen == true
                            // view === manager.webView here (factory above):
                            // if an engine detach raced and left it parentless,
                            // retry restoring to its captured Compose parent.
                            // NOTE: hosted size is owned by the grid quadrant
                            // (SlotSurfaceClient.notifySize), never from here.
                            if (!hostedOrOffscreen && manager.webView.parent == null) {
                                runCatching { svhEngine?.retryRestore() }
                            }
                        }
                    )

                    if (state.showInitialOverlay) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xD905090F))
                                .clickable { viewModel.dismissInitialOverlay() },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .padding(24.dp)
                                    .clip(OverlayShape)
                                    .background(Glass.GlassBottom.copy(alpha = 0.92f))
                                    .border(1.dp, Glass.Cyan.copy(alpha = 0.25f), OverlayShape)
                                    .padding(horizontal = 24.dp, vertical = 22.dp)
                            ) {
                                CircularProgressIndicator(color = Glass.Cyan)
                                Text(
                                    text = "Best of luck for your ticket",
                                    color = Glass.TextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = state.routeSummary.ifBlank { "Loading IRCTC portal..." },
                                    color = Glass.Cyan,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "Tap anywhere to dismiss",
                                    color = Glass.TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    fallbackSuggestion?.let { sug ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .clip(BarPillShape)
                                .background(Glass.CanvasElevated.copy(alpha = 0.95f))
                                .border(1.dp, Glass.Warning.copy(alpha = 0.85f), BarPillShape)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.applyFallback()
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Primary unavailable — Use ${sug.trainNumber} · ${sug.travelClass}",
                                    color = Glass.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss backup suggestion",
                                    tint = Glass.TextMuted,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .clickable { viewModel.dismissFallback() }
                                )
                            }
                        }
                    }

                    val imeVisible = WindowInsets.isImeVisible
                    val captchaBmp = captchaBitmap
                    if (captchaBmp != null && imeVisible) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .imePadding()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .clip(BarPillShape)
                                .background(Glass.GlassBottom.copy(alpha = 0.95f))
                                .border(1.dp, Glass.Cyan.copy(alpha = 0.55f), BarPillShape)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    bitmap = captchaBmp.asImageBitmap(),
                                    contentDescription = "Captcha (${captchaContext ?: ""})",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                BasicTextField(
                                    value = captchaText,
                                    onValueChange = { changed ->
                                        captchaText = changed.copy(
                                            selection = TextRange(
                                                changed.selection.start.coerceIn(
                                                    0, changed.text.length
                                                ),
                                                changed.selection.end.coerceIn(
                                                    0, changed.text.length
                                                )
                                            )
                                        )
                                        viewModel.onCaptchaInput(changed.text)
                                    },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = Glass.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    cursorBrush = SolidColor(Glass.Cyan),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Ascii
                                    ),
                                    decorationBox = { inner ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (captchaText.text.isEmpty()) {
                                                Text(
                                                    text = "Captcha",
                                                    color = Glass.TextMuted,
                                                    fontSize = 14.sp
                                                )
                                            }
                                            inner()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom-dock lifts shared by the slot bar and the proxy banner so
        // neither covers the captcha bar, the fallback pill, or each other.
        // Captcha bar is ~88dp tall above the IME (56dp image + paddings);
        // 12dp base + 80dp lift clears it. Fallback pill is ~58dp tall.
        val imeVisibleAtDock = WindowInsets.isImeVisible
        val hasCaptchaBarAtDock = captchaBitmap != null && imeVisibleAtDock
        val hasFallbackAtDock = fallbackSuggestion != null
        val captchaLift = if (hasCaptchaBarAtDock) 80.dp else 0.dp
        val fallbackLift = if (hasFallbackAtDock && !hasCaptchaBarAtDock) 64.dp else 0.dp
        val tabsBottomPad = 12.dp + captchaLift + fallbackLift
        // Expanded bar is ~76dp tall (~67dp collapsed): banner clears its top.
        val proxyBannerBottomPad = tabsBottomPad + 56.dp
        val configurationAtDock = LocalConfiguration.current
        val maxSlotBarWidth = minOf(480.dp, (configurationAtDock.screenWidthDp * 0.92f).dp)

        // Only ONE recovery card at a time: when the centered HTTP-error
        // modal below is showing, suppress this proxy banner underneath it
        // (the modal already offers Switch to Direct when a proxy is active).
        if (slotIndex in 1..4 && proxyBlocked && httpErrorCode == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(start = 10.dp, end = 10.dp, bottom = proxyBannerBottomPad)
                    .clip(OverlayShape)
                    .background(Glass.CanvasElevated)
                    .background(Glass.Error.copy(alpha = 0.18f))
                    .border(1.dp, Glass.Error.copy(alpha = 0.85f), OverlayShape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = when {
                        proxyBlock.httpCode == 401 ->
                            if (proxyBlock.viaProxy) "IRCTC sign-in rejected via this proxy (HTTP 401)"
                            else "IRCTC sign-in rejected — please sign in again (HTTP 401)"
                        proxyBlock.httpCode > 0 ->
                            if (proxyBlock.viaProxy) "IRCTC blocked this proxy (HTTP ${proxyBlock.httpCode})"
                            else "IRCTC blocked/rate-limited this session (HTTP ${proxyBlock.httpCode})"
                        else ->
                            if (proxyBlock.viaProxy) "IRCTC blocked this proxy"
                            else "IRCTC blocked/rate-limited this session"
                    },
                    color = Glass.Error,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(BarPillShape)
                            .background(Glass.Error.copy(alpha = 0.22f))
                            .border(1.dp, Glass.Error.copy(alpha = 0.85f), BarPillShape)
                            .clickable {
                                // Awaited switch (wipe + proxy-clear), then load.
                                // clearProxyAuth on EVERY switch path (was
                                // missing here, leaving stale proxy creds).
                                onSwitchProxyDirect {
                                    manager.clearProxyAuth()
                                    manager.webView.post {
                                        manager.webView.clearCache(true)
                                        manager.webView.loadUrl(
                                            IrctcBrowserStealthConfig.ENTRY_URL
                                        )
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Switch to Direct (My IP)",
                            color = Glass.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(BarPillShape)
                            .background(Glass.Canvas)
                            .border(1.dp, Glass.TextMuted.copy(alpha = 0.55f), BarPillShape)
                            .clickable {
                                if (proxyBlock.viaProxy) onTryAnotherProxy()
                                else onNewDeviceAndReload()
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (proxyBlock.viaProxy) "Try Another Proxy" else "New Device & Reload",
                            color = Glass.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                // User-directed browser fallback (separate browser session —
                // sign-in there is independent; local form data unaffected).
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(BarPillShape)
                        .background(Glass.Canvas)
                        .border(1.dp, Glass.TextMuted.copy(alpha = 0.55f), BarPillShape)
                        .clickable { openIrctcInBrowser() }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Open IRCTC in Browser",
                        color = Glass.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // Fare-limit surge guard: JS halted before Continue/Pay; user decides.
        fareExceed?.let { fareDetail ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Glass.Canvas.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth(0.88f)
                        .clip(OverlayShape)
                        .background(Glass.CanvasElevated)
                        .border(1.dp, Glass.Amber.copy(alpha = 0.85f), OverlayShape)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "⚠ Fare Limit Exceeded ($fareDetail)",
                        color = Glass.Amber,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Live per-passenger fare exceeds your saved Fare Limit. " +
                            "Proceed anyway, or switch to your backup train/class.",
                        color = Glass.TextSecondary,
                        fontSize = 12.sp
                    )
                    com.quickbooking.app.ui.theme.GlassPillButton(
                        text = "Proceed Anyway",
                        primary = true,
                        onClick = {
                            viewModel.clearFareExceed()
                            runCatching {
                                manager.webView.evaluateJavascript(
                                    "window.__qbFareProceeded = true;", null
                                )
                            }
                            manager.retryStep()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (fallbackSuggestion != null) {
                        com.quickbooking.app.ui.theme.GlassPillButton(
                            text = "Switch to Backup",
                            onClick = {
                                viewModel.clearFareExceed()
                                runCatching { viewModel.applyFallback() }
                                manager.retryStep()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Renderer-process death (master audit D1): the WebView instance is
        // dead — loadUrl cannot revive it. Offer activity recreate (new
        // WebView; cookies flushed on dispose survive) or the browser.
        if (rendererGone) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 112.dp)
                    .background(Glass.Canvas.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth(0.88f)
                        .clip(OverlayShape)
                        .background(Glass.CanvasElevated)
                        .border(1.dp, Glass.Error.copy(alpha = 0.85f), OverlayShape)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Booking view stopped working",
                        color = Glass.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "The browser engine crashed. Your saved form and " +
                            "sign-in cookies are preserved — restart the booking " +
                            "view to continue, or open IRCTC in your browser.",
                        color = Glass.TextSecondary,
                        fontSize = 12.sp
                    )
                    com.quickbooking.app.ui.theme.GlassPillButton(
                        text = "Restart Booking View",
                        primary = true,
                        onClick = {
                            (context as? android.app.Activity)?.recreate()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    com.quickbooking.app.ui.theme.GlassPillButton(
                        text = "Open IRCTC in Browser",
                        onClick = { openIrctcInBrowser() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        val httpCode = httpErrorCode
        if (!rendererGone && slotIndex in 1..4 && httpCode != null) {
            val proxyActiveForSlot =
                slotConfigs.firstOrNull { it.slot == slotIndex }?.proxy?.isConfigured() == true
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 112.dp)
                    .background(Glass.Canvas.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth(0.88f)
                        .clip(OverlayShape)
                        .background(Glass.CanvasElevated)
                        .border(1.dp, Glass.Error.copy(alpha = 0.85f), OverlayShape)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "IRCTC blocked this session",
                        color = Glass.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (httpCode) {
                            401 -> "HTTP 401 — IRCTC rejected the sign-in/session. " +
                                "Retry below, or reset cookies and sign in again."
                            403, 429 -> "HTTP $httpCode — IRCTC traffic/security refused " +
                                "this session. Pick a recovery action below."
                            in 500..599 -> "HTTP $httpCode — IRCTC server unavailable. " +
                                "Wait a moment, then retry (keep session) below."
                            else -> if (httpCode > 0) {
                                "HTTP $httpCode — page failed to load. Pick a recovery action below."
                            } else {
                                "Page failed to load — check network/proxy and retry below."
                            }
                        },
                        color = Glass.TextSecondary,
                        fontSize = 12.sp
                    )
                    com.quickbooking.app.ui.theme.GlassPillButton(
                        text = "Retry (Keep Session)",
                        onClick = {
                            // Keep _abck/bm_sz: short backoff, then reload the
                            // search page without wiping cookies. Token-guarded
                            // (master audit D8): any other recovery action
                            // increments the token and this delayed load no-ops.
                            viewModel.resumeAfterHttpRecovery()
                            val token = ++recoveryRetryToken
                            manager.webView.postDelayed(
                                {
                                    if (token == recoveryRetryToken) {
                                        runCatching {
                                            manager.webView.loadUrl(
                                                IrctcBrowserStealthConfig.ENTRY_URL
                                            )
                                        }
                                    }
                                },
                                3_000L
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    com.quickbooking.app.ui.theme.GlassPillButton(
                        text = "Reset Cookies & Retry",
                        primary = true,
                        onClick = {
                            recoveryRetryToken++
                            // Serialized wipe: removal completes -> flush ->
                            // single direct ENTRY load (bypasses the manager
                            // same-URL no-op so a retry on the committed error
                            // page actually navigates).
                            CookieWipe.wipeThen {
                                manager.webView.clearCache(true)
                                viewModel.resumeAfterHttpRecovery()
                                manager.webView.loadUrl(IrctcBrowserStealthConfig.ENTRY_URL)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    com.quickbooking.app.ui.theme.GlassPillButton(
                        text = "Open IRCTC Train Search",
                        onClick = {
                            recoveryRetryToken++
                            viewModel.resumeAfterHttpRecovery()
                            // Direct load (master audit D7): manager.loadUrl
                            // no-ops when already at ENTRY_URL (the committed
                            // error page) — this button must actually navigate.
                            runCatching {
                                manager.webView.loadUrl(IrctcBrowserStealthConfig.ENTRY_URL)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    com.quickbooking.app.ui.theme.GlassPillButton(
                        text = "Open IRCTC in Browser",
                        onClick = {
                            recoveryRetryToken++
                            openIrctcInBrowser()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (proxyActiveForSlot) {
                        com.quickbooking.app.ui.theme.GlassPillButton(
                            text = "Switch to Direct (Clear Proxy)",
                            onClick = {
                                recoveryRetryToken++
                                // Awaited switch (wipe + proxy-clear), then load.
                                onSwitchProxyDirect {
                                    manager.clearProxyAuth()
                                    manager.webView.post {
                                        manager.webView.clearCache(true)
                                        viewModel.resumeAfterHttpRecovery()
                                        manager.webView.loadUrl(
                                            IrctcBrowserStealthConfig.ENTRY_URL
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        if (slotIndex in 1..4) {
            FloatingSlotBar(
                currentSlot = slotIndex,
                configs = slotConfigs,
                statuses = barStatuses,
                onSelect = { slot ->
                    val cfg = slotConfigs.firstOrNull { it.slot == slot }
                        ?: container.slotConfigs.cached(slot)
                    context.startActivity(
                        SlotLaunch.bringToFront(context, slot, cfg.formId, cfg.formName)
                    )
                },
                onOpenGrid = {
                    context.startActivity(Intent(context, MultiSlotGridActivity::class.java))
                },
                onOpenSettings = { slot ->
                    showSettingsFor = slot
                    onOpenSlotSettings(slot)
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .imePadding()
                    .navigationBarsPadding()
                    .widthIn(max = maxSlotBarWidth)
                    .padding(start = 10.dp, bottom = tabsBottomPad)
            )
        }

        showSettingsFor?.let { settingsSlot ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Glass.Canvas)
            ) {
                SlotSettingsScreen(
                    store = container.slotConfigs,
                    slot = settingsSlot,
                    onBack = { showSettingsFor = null },
                    onRestartSlot = {
                        val restartCfg = container.slotConfigs.cached(settingsSlot)
                        val restartIntent = SlotLaunch.intent(
                            context,
                            settingsSlot,
                            restartCfg.formId,
                            restartCfg.formName
                        )
                        val hostActivity = context as? android.app.Activity
                        if (settingsSlot == slotIndex && hostActivity != null) {
                            // Same slot: finish first, then relaunch, so singleTask
                            // delivers a fresh onCreate (new proxy/device applied)
                            // instead of reusing this instance via onNewIntent.
                            hostActivity.finish()
                            hostActivity.startActivity(restartIntent)
                        } else {
                            context.startActivity(restartIntent)
                        }
                    }
                )
            }
        }
        }
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            containerColor = Glass.CanvasElevated,
            title = { Text("Exit Booking?", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Do you want to leave IRCTC booking and return to your saved form?",
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showExitConfirm = false
                    onBack()
                }) {
                    Text("Leave", color = Glass.Error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) {
                    Text("Stay", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun CollapsibleLogsSheet(
    logs: List<String>,
    onClear: () -> Unit,
    onClose: () -> Unit
) {
    val visibleLogs = remember(logs) { logs.takeLast(60) }
    val listState = rememberLazyListState()
    val clipboardManager = LocalClipboardManager.current
    var copiedRecently by remember { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1800L)
            copiedRecently = false
        }
    }
    LaunchedEffect(visibleLogs.size, visibleLogs.lastOrNull()) {
        if (visibleLogs.isNotEmpty()) {
            listState.animateScrollToItem(visibleLogs.lastIndex)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Glass.Canvas.copy(alpha = 0.96f))
            .border(1.dp, Glass.Cyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Auto-Fill Logs (${logs.size})",
                color = Glass.Cyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (copiedRecently) "Copied!" else "Copy",
                    color = if (copiedRecently) Glass.Emerald else if (logs.isEmpty()) Glass.TextMuted else Glass.Cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(enabled = logs.isNotEmpty()) {
                        clipboardManager.setText(AnnotatedString(logs.joinToString("\n")))
                        copiedRecently = true
                    }
                )
                Text(
                    text = "Clear",
                    color = Glass.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onClear)
                )
                Text(
                    text = "Hide ▴",
                    color = Glass.Cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onClose)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (logs.isEmpty()) {
            Text(
                text = "Waiting for IRCTC automation logs...",
                color = Glass.TextMuted,
                fontSize = 11.sp
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 170.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(visibleLogs) { line ->
                    SelectionContainer {
                        Text(
                            text = line,
                            color = Glass.TextPrimary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Live seat-availability pill (master audit Part B). Exact-journey only
 * (train/date/class/quota from [SeatPillState.query]); shows the provider
 * reading verbatim with its fetch timestamp, STALE labelling, and a
 * manual-refresh tap. Informational only — never a reservation promise.
 * Hidden entirely when no valid journey query exists.
 */
@Composable
private fun SeatAvailabilityPill(
    state: SeatPillState,
    onTap: () -> Unit
) {
    val query = state.query ?: return
    val tone = when (state.status) {
        SeatPillStatus.AVAILABLE -> Glass.Emerald
        SeatPillStatus.RAC -> Glass.Amber
        SeatPillStatus.WAITING, SeatPillStatus.NOT_AVAILABLE -> Glass.Error
        SeatPillStatus.CHECKING -> Glass.Cyan
        SeatPillStatus.STALE -> Glass.Amber
        SeatPillStatus.ERROR -> Glass.Error
        SeatPillStatus.UNKNOWN -> Glass.TextSecondary
    }
    val statusLine = when (state.status) {
        SeatPillStatus.AVAILABLE ->
            state.availableCount?.let { "Available $it" } ?: state.displayStatus.ifBlank { "Available" }
        SeatPillStatus.RAC -> state.displayStatus.ifBlank { "RAC" }
        SeatPillStatus.WAITING -> state.displayStatus.ifBlank { "Waiting list" }
        SeatPillStatus.NOT_AVAILABLE -> state.displayStatus.ifBlank { "Not available" }
        SeatPillStatus.CHECKING ->
            if (state.displayStatus.isNotBlank()) state.displayStatus else "Checking availability…"
        SeatPillStatus.STALE -> "Stale • ${state.displayStatus.ifBlank { "last reading" }}"
        SeatPillStatus.ERROR -> "Couldn't verify — tap to retry"
        SeatPillStatus.UNKNOWN -> "Availability unknown — tap to check"
    }
    val updatedText = state.updatedEpochMs?.let { ms ->
        "Updated " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.MEDIUM)
            .format(java.util.Date(ms))
    }
    val dateChip = com.quickbooking.app.domain.Validation.parseDate(query.dateDdMmYyyy)
        ?.format(java.time.format.DateTimeFormatter.ofPattern("dd MMM", java.util.Locale.ENGLISH))
        ?.uppercase(java.util.Locale.ENGLISH)
        ?: query.dateDdMmYyyy
    val shape = TopPillShape
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(shape)
            .background(tone.copy(alpha = 0.12f), shape)
            .border(1.dp, tone.copy(alpha = 0.55f), shape)
            .clickable(enabled = !state.checking, onClick = onTap)
            .semantics {
                contentDescription =
                    "Seat availability for train ${query.trainNumber} on ${query.dateDdMmYyyy}, " +
                        "${query.travelClass}, ${query.quotaCode}: $statusLine" +
                        (updatedText?.let { ". $it" } ?: "") +
                        ". Tap to refresh. Not a reservation."
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SeatChip("TRAIN ${query.trainNumber}")
            SeatChip(dateChip)
            SeatChip(query.travelClass)
            SeatChip(query.quotaCode)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.checking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 2.dp,
                    color = tone
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(tone, CircleShape)
                )
            }
            Text(
                text = statusLine,
                color = Glass.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = when {
                    state.checking -> "Checking…"
                    updatedText != null -> updatedText
                    else -> state.sourceLabel
                },
                color = Glass.TextSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!state.checking) {
                Text(
                    text = "↻",
                    color = tone,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Text(
            text = "${state.sourceLabel} • Not a reservation",
            color = Glass.TextMuted,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp)
        )
    }
}

@Composable
private fun SeatChip(text: String) {
    val chipShape = TopPillShape
    Box(
        modifier = Modifier
            .clip(chipShape)
            .background(Glass.CanvasElevated.copy(alpha = 0.85f), chipShape)
            .border(1.dp, Glass.TextMuted.copy(alpha = 0.4f), chipShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = Glass.TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

private val HudCardShape = RoundedCornerShape(20.dp)

/**
 * Clean route+quota subtitle for the booking top bar, e.g. "BVI \u2192 VTA \u2022 GN".
 * Live availability text must never overwrite this (it lives in the HUD badge).
 */
internal fun bookingRouteSummary(fromCode: String, toCode: String, quota: String): String {
    val route = listOf(fromCode.trim(), toCode.trim())
        .filter { it.isNotEmpty() }
        .joinToString(" \u2192 ")
    val q = when (quota.trim().uppercase()) {
        "GENERAL (GN)", "GENERAL", "GN" -> "GN"
        "PREMIUM TATKAL (PT)", "PREMIUM TATKAL", "PT" -> "PT"
        else -> quota.trim()
    }
    return when {
        route.isEmpty() -> q
        q.isEmpty() -> route
        else -> "$route \u2022 $q"
    }
}

/** 1/6..6/6 automation step prefix for a portal stage ("" for ERROR). */
internal fun bookingStepPrefix(stage: PortalStage): String = when (stage) {
    PortalStage.IDLE, PortalStage.LOADING -> "1/6"
    PortalStage.LOGIN, PortalStage.DISMISSING_POPUPS -> "2/6"
    PortalStage.JOURNEY_SEARCH -> "3/6"
    PortalStage.TRAIN_SELECTION -> "4/6"
    PortalStage.PASSENGER_DETAILS, PortalStage.REVIEW_JOURNEY -> "5/6"
    PortalStage.PAYMENT_SELECTION, PortalStage.MANUAL_HANDOFF, PortalStage.COMPLETED -> "6/6"
    PortalStage.ERROR -> ""
}

/** Short HUD availability badge text ("AVL 148" when a count is known). */
internal fun hudAvailBadgeText(
    status: SeatPillStatus,
    availableCount: Int?,
    displayStatus: String
): String = when (status) {
    SeatPillStatus.AVAILABLE ->
        if (availableCount != null) "AVL $availableCount"
        else displayStatus.ifBlank { "AVAILABLE" }
    SeatPillStatus.RAC -> displayStatus.ifBlank { "RAC" }
    SeatPillStatus.WAITING -> displayStatus.ifBlank { "Waiting list" }
    SeatPillStatus.NOT_AVAILABLE -> displayStatus.ifBlank { "Not available" }
    SeatPillStatus.CHECKING -> "Checking\u2026"
    SeatPillStatus.STALE ->
        if (displayStatus.isBlank()) "Stale" else "Stale \u2022 $displayStatus"
    SeatPillStatus.ERROR -> "Availability unavailable"
    SeatPillStatus.UNKNOWN -> "Availability unknown"
}

/**
 * Hide the useless ERROR/UNKNOWN badge once the flow is past train search
 * (passengers/payment stages): it only wastes HUD space there.
 */
internal fun hudShouldShowAvailBadge(status: SeatPillStatus, stageLabel: String): Boolean {
    if (status != SeatPillStatus.ERROR && status != SeatPillStatus.UNKNOWN) return true
    val lowered = stageLabel.lowercase()
    val lateStageWords = listOf("passenger", "payment", "review", "manual", "completed")
    return lateStageWords.none { lowered.contains(it) }
}

@Composable
fun BookingHudStrip(
    stageLabel: String,
    stageMessage: String,
    routeSummary: String,
    tone: Color,
    isStalled: Boolean,
    isPageLoading: Boolean,
    progress: Int,
    seatPill: SeatPillState,
    availExpanded: Boolean,
    onToggleAvailExpanded: () -> Unit,
    onRetry: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomFit: () -> Unit,
    onZoomIn: () -> Unit,
    onOpenBrowser: () -> Unit,
    modifier: Modifier = Modifier,
    stepPrefix: String = "",
    onOpenGrid: (() -> Unit)? = null,
    qrPayOn: Boolean = false,
    onToggleQrPay: (() -> Unit)? = null
) {
    val shortStage = stageLabel.ifBlank {
        stageMessage.substringBefore("\u2022")
            .substringBefore("\u2014")
            .substringBefore(":")
            .trim()
    }.ifBlank { stageMessage.trim() }
    // Row 1 shows the stage alone (with its 1/6..6/6 prefix) at full width;
    // the route+quota text lives in the top-bar subtitle, not crammed here.
    val stageText = listOf(stepPrefix.trim(), shortStage)
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .ifBlank { routeSummary }
    val availQuery = seatPill.query
    val availTone = when (seatPill.status) {
        SeatPillStatus.AVAILABLE -> Glass.Emerald
        SeatPillStatus.RAC -> Glass.Amber
        SeatPillStatus.WAITING, SeatPillStatus.NOT_AVAILABLE -> Glass.Error
        SeatPillStatus.CHECKING -> Glass.Cyan
        SeatPillStatus.STALE -> Glass.Amber
        SeatPillStatus.ERROR -> Glass.Error
        SeatPillStatus.UNKNOWN -> Glass.TextSecondary
    }
    val trainNumber = availQuery?.trainNumber?.trim().orEmpty()
    val availText = when (seatPill.status) {
        SeatPillStatus.AVAILABLE -> {
            val base = seatPill.availableCount?.let { "Available $it" }
                ?: seatPill.displayStatus.ifBlank { "Available" }
            if (trainNumber.isBlank()) base else "$trainNumber \u2022 $base"
        }
        SeatPillStatus.RAC -> {
            val base = seatPill.displayStatus.ifBlank { "RAC" }
            if (trainNumber.isBlank()) base else "$trainNumber \u2022 $base"
        }
        SeatPillStatus.WAITING -> {
            val base = seatPill.displayStatus.ifBlank { "Waiting list" }
            if (trainNumber.isBlank()) base else "$trainNumber \u2022 $base"
        }
        SeatPillStatus.NOT_AVAILABLE -> {
            val base = seatPill.displayStatus.ifBlank { "Not available" }
            if (trainNumber.isBlank()) base else "$trainNumber \u2022 $base"
        }
        SeatPillStatus.CHECKING -> "Checking\u2026"
        SeatPillStatus.STALE -> "Stale \u2022 ${seatPill.displayStatus.ifBlank { "last reading" }}"
        SeatPillStatus.ERROR -> "Availability unavailable"
        SeatPillStatus.UNKNOWN -> "Availability unknown"
    }
    val availBadge = hudAvailBadgeText(
        status = seatPill.status,
        availableCount = seatPill.availableCount,
        displayStatus = seatPill.displayStatus
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(HudCardShape)
            .background(Glass.CanvasElevated, HudCardShape)
            .border(1.dp, tone, HudCardShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 6-segment booking progress strip: segments up to the current
        // 1/6..6/6 step (parsed from stepPrefix) fill with the stage tone.
        val hudStepIndex = stepPrefix.substringBefore("/").trim().toIntOrNull()
            ?.coerceIn(1, 6) ?: 1
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Booking step $hudStepIndex of 6" },
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (segment in 1..6) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(TopPillShape)
                        .background(
                            if (segment <= hudStepIndex) tone
                            else Glass.CanvasVariant.copy(alpha = 0.85f),
                            TopPillShape
                        )
                )
            }
        }
        // HUD Row 1: full-width stage + compact availability badge + Retry.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stageText,
                color = Glass.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isPageLoading && progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier
                        .width(36.dp)
                        .height(3.dp),
                    color = tone,
                    trackColor = Glass.CanvasVariant
                )
            }
            if (availQuery != null && hudShouldShowAvailBadge(seatPill.status, stageLabel)) {
                Box(
                    modifier = Modifier
                        .clip(TopPillShape)
                        .heightIn(min = 32.dp)
                        .background(availTone.copy(alpha = 0.12f))
                        .border(1.dp, availTone.copy(alpha = 0.55f), TopPillShape)
                        .clickable { onToggleAvailExpanded() }
                        .semantics {
                            contentDescription = "Seat availability: $availText. " +
                                "Tap to ${if (availExpanded) "collapse" else "expand"} details."
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(availTone, CircleShape)
                        )
                        Text(
                            text = availBadge,
                            color = Glass.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            HudActionPill(
                text = "Retry",
                textColor = if (isStalled) Glass.Warning else Glass.Cyan,
                backgroundColor = if (isStalled) Glass.Warning.copy(alpha = 0.18f)
                    else Glass.Canvas.copy(alpha = 0.35f),
                borderColor = if (isStalled) Glass.Warning.copy(alpha = 0.85f)
                    else Glass.Cyan.copy(alpha = 0.35f),
                onClick = onRetry
            )
        }
        // HUD Row 2: balanced zoom controls left, view handoffs right.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HudActionPill(
                text = "\u2212",
                textColor = Glass.Cyan,
                backgroundColor = Glass.Canvas.copy(alpha = 0.35f),
                borderColor = Glass.Cyan.copy(alpha = 0.35f),
                onClick = onZoomOut,
                semanticsLabel = "Zoom out"
            )
            HudActionPill(
                text = "Fit",
                textColor = Glass.Cyan,
                backgroundColor = Glass.Canvas.copy(alpha = 0.35f),
                borderColor = Glass.Cyan.copy(alpha = 0.35f),
                onClick = onZoomFit,
                semanticsLabel = "Fit zoom"
            )
            HudActionPill(
                text = "+",
                textColor = Glass.Cyan,
                backgroundColor = Glass.Canvas.copy(alpha = 0.35f),
                borderColor = Glass.Cyan.copy(alpha = 0.35f),
                onClick = onZoomIn,
                semanticsLabel = "Zoom in"
            )
            Spacer(modifier = Modifier.weight(1f))
            if (onOpenGrid != null) {
                HudActionPill(
                    text = "4-Grid",
                    textColor = Glass.Cyan,
                    backgroundColor = Glass.Canvas.copy(alpha = 0.35f),
                    borderColor = Glass.Cyan.copy(alpha = 0.35f),
                    onClick = onOpenGrid,
                    semanticsLabel = "Open 4-grid view"
                )
            }
            if (onToggleQrPay != null) {
                HudActionPill(
                    text = if (qrPayOn) "QR: ON" else "QR Pay",
                    textColor = if (qrPayOn) Glass.Emerald else Glass.Cyan,
                    backgroundColor = if (qrPayOn) Glass.Emerald.copy(alpha = 0.20f)
                        else Glass.Canvas.copy(alpha = 0.35f),
                    borderColor = if (qrPayOn) Glass.Emerald.copy(alpha = 0.75f)
                        else Glass.Cyan.copy(alpha = 0.35f),
                    onClick = onToggleQrPay,
                    semanticsLabel = "QR Pay toggle"
                )
            }
            HudActionPill(
                text = "Browser",
                textColor = Glass.Cyan,
                backgroundColor = Glass.Canvas.copy(alpha = 0.35f),
                borderColor = Glass.Cyan.copy(alpha = 0.35f),
                onClick = onOpenBrowser
            )
        }
    }
}

@Composable
private fun HudActionPill(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    semanticsLabel: String = text
) {
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 38.dp, minHeight = 32.dp)
            .clip(TopPillShape)
            .background(backgroundColor)
            .border(1.dp, borderColor, TopPillShape)
            .clickable { onClick() }
            .semantics { contentDescription = semanticsLabel }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun LiveClock(
    formName: String,
    routeSummary: String = "",
    availabilityStatus: String = "",
    serverOffsetMs: Long = 0L,
    serverTimeSynced: Boolean = false,
    countdownLabel: String = "",
    countdownTargetEpochMs: Long = 0L,
    /** "@<IRCTC User ID>" prefix (ID Label mode); "" keeps the legacy line. */
    identityPrefix: String = ""
) {
    // Truncation-safe compact tier (<380dp wide): drop the delta suffix and
    // shrink the countdown pill so siblings can never be pushed off-screen.
    val liveClockConfiguration = LocalConfiguration.current
    val isCompactWidth = responsiveMetricsFor(
        liveClockConfiguration.screenWidthDp,
        liveClockConfiguration.screenHeightDp
    ).isCompactWidth
    var clock by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf("") }
    // Fire feedback (single hook): buzz/chime exactly once when THIS
    // window's countdown reaches OPEN while watching it count down.
    // Entering the screen already past the target (no preceding non-OPEN
    // countdown) does not fire; a new target re-arms via the keys.
    val fireContext = LocalContext.current
    var firedForWindow by remember(countdownTargetEpochMs) { mutableStateOf(false) }
    var previousCountdown by remember(countdownTargetEpochMs) { mutableStateOf("") }
    LaunchedEffect(countdown) {
        if (countdown == "OPEN" && previousCountdown.isNotBlank() &&
            previousCountdown != "OPEN" && !firedForWindow
        ) {
            firedForWindow = true
            FireFeedback.fire(fireContext)
        }
        if (countdown.isNotBlank()) previousCountdown = countdown
    }
    LaunchedEffect(serverOffsetMs, countdownTargetEpochMs, countdownLabel) {
        val istZone = ZoneId.of("Asia/Kolkata")
        val fmt = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)
        val triggerFmt = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)
        val isTatkalTarget = countdownLabel.contains("TATKAL", ignoreCase = true)
        while (true) {
            val serverNowMs = System.currentTimeMillis() + serverOffsetMs
            clock = Instant.ofEpochMilli(serverNowMs).atZone(istZone).format(fmt)
            countdown = if (countdownTargetEpochMs <= 0L) {
                ""
            } else {
                val remainingMs = countdownTargetEpochMs - serverNowMs
                if (remainingMs <= 0L) {
                    BookingCountdown.format(remainingMs)
                } else if (isTatkalTarget) {
                    // Tatkal countdown on corrected (IRCTC) time: trigger
                    // time-of-day + whole seconds remaining.
                    val trigger = Instant.ofEpochMilli(countdownTargetEpochMs)
                        .atZone(istZone).format(triggerFmt)
                    "⏳ IRCTC $trigger • ${remainingMs / 1_000L}s left"
                } else {
                    BookingCountdown.format(remainingMs)
                }
            }
            delay(1000)
        }
    }
    val statusLine = buildString {
        // ID Label mode: "@<IRCTC User ID>" leads the expanded subtitle
        // ("@Mahavir095 • test • BSB → TNA • TQ"); "" keeps the legacy line.
        if (identityPrefix.isNotBlank()) append(identityPrefix)
        // Form name moved out of the clock pill so the time never truncates.
        if (formName.isNotBlank()) {
            if (isNotEmpty()) append(" \u2022 ")
            append(formName)
        }
        if (routeSummary.isNotBlank()) {
            if (isNotEmpty()) append(" \u2022 ")
            append(routeSummary)
        }
        // Availability is NOT appended here (Super Liquid Glass spec): the
        // top-bar subtitle stays bound to the clean route + quota summary;
        // live availability lives in the HUD badge instead. The
        // availabilityStatus parameter is kept for call-site compatibility.
        if (countdownLabel.isNotBlank()) {
            if (isNotEmpty()) append(" \u2022 ")
            append(countdownLabel)
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (serverTimeSynced) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Glass.Emerald)
                )
            }
            Text(
                // Clock pill stays `HH:mm:ss ±X.Xs` only (lead fix): the
                // form name must not steal width and ellipsise the time.
                // It remains visible in the status line below.
                text = buildString {
                    append(clock)
                    if (serverTimeSynced && !isCompactWidth) {
                        IrctcPageClock.formatDelta(serverOffsetMs)?.let { append(" $it") }
                    }
                },
                color = Glass.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                // Ellipsise within the title row (audit P1-4): long form
                // names must not draw over the ping/proxy pills.
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = true)
            )
            if (countdown.isNotBlank()) {
                val isOpenWindow = countdown == "OPEN"
                val isTatkal = countdownLabel.contains("TATKAL", ignoreCase = true)
                val pillTone = when {
                    isTatkal -> Glass.Lightning
                    isOpenWindow -> Glass.Emerald
                    else -> Glass.Cyan
                }
                Box(
                    modifier = Modifier
                        .clip(BarPillShape)
                        .background(pillTone.copy(alpha = 0.16f))
                        .border(1.dp, pillTone.copy(alpha = 0.60f), BarPillShape)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (isTatkal) {
                            Icon(
                                imageVector = QbIcons.Lightning,
                                contentDescription = null,
                                tint = pillTone,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                        // Animated countdown text: fade + slight rise on each
                        // 1s tick, size clipped so the pill never jumps.
                        AnimatedContent(
                            targetState = countdown,
                            transitionSpec = {
                                (fadeIn(tween(180)) +
                                    slideInVertically(tween(180)) { it / 3 }) togetherWith
                                    (fadeOut(tween(180)) +
                                        slideOutVertically(tween(180)) { -it / 3 }) using
                                    SizeTransform(clip = true)
                            },
                            label = "LiveClockCountdown"
                        ) { animatedCountdown ->
                            Text(
                                text = animatedCountdown,
                                color = pillTone,
                                fontSize = if (isCompactWidth) 9.sp else 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        if (statusLine.isNotBlank()) {
            Text(
                text = statusLine,
                color = Glass.Cyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Short stage label for the cross-process slot-status / grid snapshot. */
private fun slotStageLabel(stage: PortalStage, trainNumber: String, hasQr: Boolean): String =
    when (stage) {
        PortalStage.LOGIN -> "Login"
        PortalStage.JOURNEY_SEARCH -> "Search"
        PortalStage.TRAIN_SELECTION ->
            trainNumber.trim().takeIf { it.isNotBlank() }?.let { "Train $it" } ?: "Train"
        PortalStage.PASSENGER_DETAILS -> "Passengers"
        PortalStage.REVIEW_JOURNEY -> "Review"
        PortalStage.PAYMENT_SELECTION -> if (hasQr) "Scan QR to Pay" else "Payment"
        PortalStage.COMPLETED -> "Booked"
        PortalStage.MANUAL_HANDOFF -> "Manual"
        PortalStage.LOADING, PortalStage.DISMISSING_POPUPS -> "Loading"
        PortalStage.ERROR -> "Error"
        PortalStage.IDLE -> "Ready"
    }

private fun slotBerthShort(berth: String): String = when (berth.trim()) {
    "", "No Preference" -> "No Pref"
    else -> berth.trim()
}
