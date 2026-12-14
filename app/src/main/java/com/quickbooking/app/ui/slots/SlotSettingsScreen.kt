package com.quickbooking.app.ui.slots

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.widget.Toast
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.SlotConfigStore
import com.quickbooking.app.data.local.SlotStatusBus
import com.quickbooking.app.data.local.SlotStatusSnapshot
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.DeviceProfileGenerator
import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.ProxyPoolParser
import kotlin.random.Random
import com.quickbooking.app.data.model.SlotStatus
import com.quickbooking.app.navigation.HeaderClockCluster
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassSectionHeader
import com.quickbooking.app.ui.theme.ShapeTokens
import com.quickbooking.app.ui.theme.GlassTextField
import com.quickbooking.app.ui.theme.GlassToggleChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlotSettingsScreen(
    store: SlotConfigStore,
    slot: Int,
    onBack: () -> Unit,
    onRestartSlot: () -> Unit = {}
) {
    val configs by store.configs.collectAsState()
    val cfg = configs.firstOrNull { it.slot == slot } ?: store.cached(slot)
    val scope = rememberCoroutineScope()

    val profile = remember(cfg.deviceSeed) { DeviceProfileGenerator.generate(cfg.deviceSeed) }

    var proxyScheme by remember(slot, cfg.proxy) { mutableStateOf(cfg.proxy.normalizedScheme()) }
    var hostPortText by remember(slot, cfg.proxy) {
        mutableStateOf(
            if (cfg.proxy.isConfigured()) "${cfg.proxy.host}:${cfg.proxy.port}"
            else cfg.proxy.host
        )
    }
    var proxyUser by remember(slot, cfg.proxy) { mutableStateOf(cfg.proxy.username) }
    var proxyPass by remember(slot, cfg.proxy) { mutableStateOf(cfg.proxy.password) }
    var proxyPassVisible by remember(slot) { mutableStateOf(false) }
    var proxySaveMessage by remember(slot) { mutableStateOf<String?>(null) }
    var proxyTestResult by remember(slot) { mutableStateOf<String?>(null) }
    var proxyTesting by remember(slot) { mutableStateOf(false) }
    var deviceMessage by remember(slot) { mutableStateOf<String?>(null) }
    var autoFillBusy by remember(slot) { mutableStateOf(false) }
    var poolText by remember(slot) { mutableStateOf(store.cachedProxyPool()) }
    var poolMessage by remember(slot) { mutableStateOf<String?>(null) }

    val parsedHostPort = ProxyConfig.parseHostPort(hostPortText)
    val builtProxy = when {
        parsedHostPort != null -> ProxyConfig(
            scheme = proxyScheme,
            host = parsedHostPort.first,
            port = parsedHostPort.second,
            username = proxyUser,
            password = proxyPass
        )
        hostPortText.isBlank() -> ProxyConfig(scheme = proxyScheme)
        else -> ProxyConfig(
            scheme = proxyScheme,
            host = hostPortText.trim(),
            port = 0,
            username = proxyUser,
            password = proxyPass
        )
    }
    val proxyError = builtProxy.validate()

    GlassAmbientBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    // Same sole-inset-owner rule as the overview bar above:
                    // outer Scaffold applies the status-bar inset once.
                    windowInsets = androidx.compose.foundation.layout.WindowInsets(
                        0.dp, 0.dp, 0.dp, 0.dp
                    ),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = Glass.TextPrimary,
                        scrolledContainerColor = Glass.Canvas.copy(alpha = 0.92f)
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Glass.TextPrimary
                            )
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassAppEmblem(size = 36.dp, corner = 10.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Slot $slot Settings",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Glass.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Device • proxy • bound form",
                                    fontSize = 11.sp,
                                    color = Glass.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                )
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "device") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Device Profile",
                            subtitle = "Fingerprint used by slot $slot"
                        )
                        DeviceInfoRow(label = "Model", value = profile.model)
                        DeviceInfoRow(label = "User Agent", value = profile.userAgent)
                        DeviceInfoRow(
                            label = "Screen",
                            value = "${profile.screenWidth}×${profile.screenHeight} " +
                                "@${profile.devicePixelRatio}x"
                        )
                        DeviceInfoRow(
                            label = "GPU",
                            value = "${profile.gpuVendor} · ${profile.gpuRenderer}"
                        )
                        DeviceInfoRow(
                            label = "Concurrency · Memory",
                            value = "${profile.hardwareConcurrency} cores · ${profile.deviceMemoryGb} GB"
                        )
                        com.quickbooking.app.ui.theme.GlassToggleChip(
                            label = "Experimental JS Fingerprint Shim",
                            checked = cfg.experimentalFingerprint,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    store.save(cfg.copy(experimentalFingerprint = enabled))
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "OFF by default (recommended for IRCTC): JS " +
                                "navigator/canvas/WebGL overrides can trigger Akamai checks.",
                            color = Glass.TextMuted,
                            fontSize = 11.sp
                        )
                        if (cfg.pendingDeviceReset) {
                            Text(
                                text = "Device reset pending — applies next slot open",
                                color = Glass.Warning,
                                fontSize = 12.sp
                            )
                        }
                        GlassPillButton(
                            text = "New Random Device",
                            primary = true,
                            onClick = {
                                scope.launch {
                                    store.requestDeviceReset(slot, DeviceProfileGenerator.randomSeed())
                                    deviceMessage = "New device queued — applies next slot open"
                                }
                            }
                        )
                        Text(
                            text = "Applies next slot open; cookies/storage cleared then.",
                            color = Glass.TextMuted,
                            fontSize = 11.sp
                        )
                        deviceMessage?.let { msg ->
                            Text(text = msg, color = Glass.Emerald, fontSize = 12.sp)
                        }
                    }
                }

                item(key = "proxy") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Proxy",
                            subtitle = "Exit IP for slot $slot — blank means direct"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (scheme in listOf("HTTP", "HTTPS", "SOCKS5")) {
                                GlassPillButton(
                                    text = scheme,
                                    primary = proxyScheme == scheme,
                                    onClick = { proxyScheme = scheme },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        GlassTextField(
                            value = hostPortText,
                            onValueChange = {
                                hostPortText = it
                                proxySaveMessage = null
                            },
                            label = "Proxy host:port",
                            placeholder = { Text("e.g. 203.0.113.7:8080", fontSize = 12.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            modifier = Modifier.fillMaxWidth()
                        )
                        GlassTextField(
                            value = proxyUser,
                            onValueChange = { proxyUser = it },
                            label = "Proxy username (optional)",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            modifier = Modifier.fillMaxWidth()
                        )
                        ProxyPasswordField(
                            value = proxyPass,
                            onValueChange = { proxyPass = it },
                            visible = proxyPassVisible,
                            onToggleVisible = { proxyPassVisible = !proxyPassVisible }
                        )
                        proxyError?.let { err ->
                            Text(text = err, color = Glass.Error, fontSize = 12.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassPillButton(
                                text = "Save Proxy",
                                primary = true,
                                enabled = proxyError == null && !proxyTesting,
                                onClick = {
                                    scope.launch {
                                        store.save(cfg.copy(proxy = builtProxy))
                                        proxySaveMessage = "Proxy saved"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            GlassPillButton(
                                text = "Clear",
                                enabled = !proxyTesting,
                                onClick = {
                                    proxyScheme = "HTTPS"
                                    hostPortText = ""
                                    proxyUser = ""
                                    proxyPass = ""
                                    proxyTestResult = null
                                    scope.launch {
                                        store.save(cfg.copy(proxy = ProxyConfig()))
                                        proxySaveMessage = "Proxy cleared (direct)"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        GlassPillButton(
                            text = if (proxyTesting) "Testing…" else "Verify Proxy & Exit IP",
                            enabled = !proxyTesting && proxyError == null,
                            leadingIcon = if (proxyTesting) {
                                {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = Glass.Cyan
                                    )
                                }
                            } else null,
                            onClick = {
                                scope.launch {
                                    proxyTesting = true
                                    proxyTestResult = null
                                    try {
                                        val result = ProxyTester.test(builtProxy)
                                        proxyTestResult = result.fold(
                                            onSuccess = { exit ->
                                                if (exit.contains("Exit IP", ignoreCase = true)) {
                                                    exit
                                                } else {
                                                    "Exit IP: $exit"
                                                }
                                            },
                                            onFailure = { it.message ?: "Proxy test failed" }
                                        )
                                    } catch (ex: Exception) {
                                        proxyTestResult = ex.message ?: "Proxy test failed"
                                    } finally {
                                        proxyTesting = false
                                    }
                                }
                            }
                        )
                        GlassPillButton(
                            text = if (autoFillBusy) "Finding working proxy…" else "Auto-Fill Working Proxy",
                            enabled = !autoFillBusy && !proxyTesting,
                            onClick = {
                                scope.launch {
                                    autoFillBusy = true
                                    try {
                                        val found = PublicProxyFetcher.fetchFastest()
                                        if (found != null) {
                                            proxyScheme = found.normalizedScheme()
                                            hostPortText = "${found.host}:${found.port}"
                                            proxyUser = found.username
                                            proxyPass = found.password
                                            proxyTestResult =
                                                "Working proxy: ${found.host}:${found.port}"
                                            proxySaveMessage =
                                                "Working proxy filled — tap Save Proxy"
                                        } else {
                                            proxyTestResult =
                                                "No working proxy found right now — try again"
                                        }
                                    } catch (ex: Exception) {
                                        proxyTestResult = ex.message ?: "Auto-fill failed"
                                    } finally {
                                        autoFillBusy = false
                                    }
                                }
                            }
                        )
                        Text(
                            text = "Free public proxies are best for testing; use private Indian proxies for Tatkal.",
                            color = Glass.TextMuted,
                            fontSize = 11.sp
                        )
                        proxyTestResult?.let { resultText ->
                            val isError = proxyError != null ||
                                !resultText.startsWith("Exit IP") &&
                                !resultText.contains("Exit IP")
                            Text(
                                text = resultText,
                                color = if (isError) Glass.Error else Glass.Emerald,
                                fontSize = 12.sp
                            )
                        }
                        proxySaveMessage?.let { msg ->
                            Text(text = msg, color = Glass.Emerald, fontSize = 12.sp)
                        }
                    }
                }

                item(key = "pool") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Proxy Pool",
                            subtitle = "Saved proxies — Randomize All 4 Slots assigns 4 distinct ones"
                        )
                        GlassTextField(
                            value = poolText,
                            onValueChange = {
                                poolText = it
                                poolMessage = null
                            },
                            label = "Proxy pool (one per line)",
                            singleLine = false,
                            placeholder = {
                                Text(
                                    "203.0.113.7:8080\nsocks5://user:pass@203.0.113.9:1080",
                                    fontSize = 12.sp
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Formats: host:port • http://user:pass@host:port • socks5://user:pass@host:port",
                            color = Glass.TextMuted,
                            fontSize = 11.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassPillButton(
                                text = "Save Pool",
                                primary = true,
                                onClick = {
                                    scope.launch {
                                        store.saveProxyPool(poolText)
                                        poolMessage =
                                            "${ProxyPoolParser.parseMultiline(poolText).size} proxies saved"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            GlassPillButton(
                                text = "Auto-Fill from Pool",
                                onClick = {
                                    val pool = ProxyPoolParser.parseMultiline(poolText)
                                    if (pool.isEmpty()) {
                                        poolMessage = "Pool is empty — add a host:port line first"
                                    } else {
                                        val pick = pool[Random.nextInt(pool.size)]
                                        proxyScheme = pick.normalizedScheme()
                                        hostPortText = "${pick.host}:${pick.port}"
                                        proxyUser = pick.username
                                        proxyPass = pick.password
                                        poolMessage = "Filled from pool — tap Save Proxy"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        poolMessage?.let { msg ->
                            Text(text = msg, color = Glass.Emerald, fontSize = 12.sp)
                        }
                    }
                }

                item(key = "form") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Bound Form",
                            subtitle = "Form opened when slot $slot launches"
                        )
                        if (cfg.formId.isBlank()) {
                            Text(
                                text = "No form bound",
                                color = Glass.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Use a form card's Slot button to bind one.",
                                color = Glass.TextMuted,
                                fontSize = 11.sp
                            )
                        } else {
                            Text(
                                text = cfg.formName.ifBlank { cfg.formId },
                                color = Glass.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = cfg.formId,
                                color = Glass.TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            GlassPillButton(
                                text = "Unbind Form",
                                onClick = {
                                    scope.launch {
                                        store.save(cfg.copy(formId = "", formName = "", tag = ""))
                                    }
                                }
                            )
                        }
                    }
                }

                item(key = "restart") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Apply Changes",
                            subtitle = "Proxy / device changes apply on the next slot launch"
                        )
                        Text(
                            text = "Tap below to save the proxy settings above and " +
                                "restart this slot immediately. The live booking " +
                                "session is NOT reloaded unless you tap this.",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        GlassPillButton(
                            text = "Apply & Restart Slot",
                            primary = true,
                            onClick = {
                                if (proxyError != null) {
                                    proxySaveMessage = proxyError
                                } else {
                                    scope.launch {
                                        store.save(cfg.copy(proxy = builtProxy))
                                        onRestartSlot()
                                    }
                                }
                            }
                        )
                    }
                }

                item(key = "spacer") { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}

/** Slot-card status dot: static muted grey when IDLE; active slots breathe
 *  via alpha only (no layout/size change). `color` comes from the caller’s
 *  reconciled status (slotStatusColor), so IDLE stays TextMuted grey. */
@Composable
private fun SlotStatusDot(status: SlotStatus, color: Color) {
    if (status == SlotStatus.IDLE) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color, CircleShape)
        )
    } else {
        val transition = rememberInfiniteTransition(label = "slotStatusDotPulse")
        val pulseAlpha by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
            label = "slotStatusDotAlpha"
        )
        Box(
            modifier = Modifier
                .size(10.dp)
                // Draw-phase read only (lead fix): reading pulseAlpha during
                // composition recomposes this card at display rate forever.
                .graphicsLayer { alpha = pulseAlpha }
                .clip(CircleShape)
                .background(color, CircleShape)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SlotsOverviewScreen(
    store: SlotConfigStore,
    profiles: ProfileStore,
    onBack: () -> Unit,
    onOpenSlot: (Int) -> Unit
) {
    var selectedSlot by remember { mutableStateOf<Int?>(null) }
    val settingsSlot = selectedSlot
    if (settingsSlot != null) {
        val overviewContext = LocalContext.current
        SlotSettingsScreen(
            store = store,
            slot = settingsSlot,
            onBack = { selectedSlot = null },
            onRestartSlot = {
                val restartCfg = store.cached(settingsSlot)
                overviewContext.startActivity(
                    SlotLaunch.intent(
                        overviewContext,
                        settingsSlot,
                        restartCfg.formId,
                        restartCfg.formName
                    )
                )
            }
        )
        return
    }

    val context = LocalContext.current
    val configs by store.configs.collectAsState()
    // ID Label vs Slot # (grid header toggle): launcher-card labels follow it.
    val labelMode by SlotLabelPrefs.modeFlow.collectAsState()
    var snapshots by remember { mutableStateOf<Map<Int, SlotStatusSnapshot>>(emptyMap()) }
    val overviewScope = rememberCoroutineScope()
    var overviewRandomizing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            snapshots = withContext(Dispatchers.IO) {
                SlotStatusBus.readAll(context.applicationContext)
            }
            delay(2000)
        }
    }

    GlassAmbientBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    // Outer Scaffold is now the sole status-bar inset owner
                    // (no standalone clock strip above this bar); zero this
                    // bar's own insets so the strip is not paid twice.
                    windowInsets = androidx.compose.foundation.layout.WindowInsets(
                        0.dp, 0.dp, 0.dp, 0.dp
                    ),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = Glass.TextPrimary,
                        scrolledContainerColor = Glass.Canvas.copy(alpha = 0.92f)
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Glass.TextPrimary
                            )
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassAppEmblem(size = 36.dp, corner = 10.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Booking Slots",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Glass.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "4 floating tabs",
                                    fontSize = 11.sp,
                                    color = Glass.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = { HeaderClockCluster() }
                )
            }
        ) { padding ->
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "randomize-all", span = { GridItemSpan(2) }) {
                    GlassPillButton(
                        text = if (overviewRandomizing) "Randomizing…" else "Randomize All 4 Slots",
                        primary = true,
                        enabled = !overviewRandomizing,
                        onClick = {
                            overviewScope.launch {
                                overviewRandomizing = true
                                try {
                                    val summary = SlotRandomizer.randomizeAll(store)
                                    Toast.makeText(
                                        context,
                                        "4 Slots Randomized: 4 new devices + ${summary.proxiesAssigned} proxies assigned",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } catch (e: Exception) {
                                    Toast.makeText(
                                        context,
                                        "Randomize failed: ${e.message ?: "error"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } finally {
                                    overviewRandomizing = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                items((1..4).toList(), key = { slot -> slot }) { slot ->
                    val cfg = configs.firstOrNull { it.slot == slot } ?: store.cached(slot)
                    val profile = remember(cfg.deviceSeed) {
                        DeviceProfileGenerator.generate(cfg.deviceSeed)
                    }
                    // Stale reconciliation: a dead/finished slot leaves its
                    // last snapshot file behind, so reconcile against now —
                    // older than the bus default (15s) the slot reads IDLE
                    // and the stale snapshot is dropped entirely, suppressing
                    // its step label / logged-in / health chips below.
                    val rawSnapshot = snapshots[slot]
                    val nowMs = System.currentTimeMillis()
                    val status = SlotStatusBus.reconciledStatus(rawSnapshot, nowMs)
                    val isStaleSnapshot = rawSnapshot != null &&
                        status == SlotStatus.IDLE &&
                        nowMs - rawSnapshot.updatedAt > 15_000L
                    val snapshot = if (isStaleSnapshot) null else rawSnapshot
                    val statusColor = slotStatusColor(status)
                    // displayTag() falls back to formName when tag is blank, so
                    // rendering both displayTag() and formName printed the form
                    // name twice. Render the form name exactly once; show the
                    // tag only when it is a distinct custom tag.
                    val formLabel = cfg.formName.ifBlank { cfg.formId }.ifBlank { "Unbound" }
                    val customTag = cfg.tag.trim().takeIf {
                        it.isNotBlank() && !it.equals(formLabel, ignoreCase = true)
                    }
                    val proxyConfigured = cfg.proxy.isConfigured()
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                // Bound + non-blank IRCTC User ID shows the
                                // ID instead of "T1" (ID Label mode); unbound
                                // / no-ID / Slot # mode keep "T3"/"T4".
                                text = SlotLabelFormatter.identityLabel(
                                    slot = slot,
                                    irctcUserId = if (cfg.formId.isNotBlank()) {
                                        profiles.cached(cfg.formId.trim())
                                            ?.journey?.username
                                    } else {
                                        null
                                    },
                                    bound = cfg.formId.isNotBlank(),
                                    mode = labelMode
                                ),
                                color = Glass.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            SlotStatusDot(status = status, color = statusColor)
                            IconButton(
                                onClick = { selectedSlot = slot },
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Glass.Canvas.copy(alpha = 0.35f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Slot $slot settings",
                                    tint = Glass.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        // Grouped so GlassCard's 7.5dp inter-child gap is paid
                        // once for this block instead of between every line.
                        // Stale snapshots are nulled above, so stepLabel falls
                        // back to status.name ("IDLE") here.
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = snapshot?.stepLabel?.trim()?.takeIf { it.isNotBlank() }
                                    ?: status.name,
                                color = statusColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formLabel,
                                color = Glass.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            customTag?.let { tag ->
                                Text(
                                    text = tag,
                                    color = Glass.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        // Proxy pill + device on one row (both ellipsize to
                        // share the card width instead of stacked lines).
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1.1f)
                                    .clip(ShapeTokens.pill)
                                    .background(
                                        if (proxyConfigured) Glass.Cyan.copy(alpha = 0.14f)
                                        else Glass.Canvas.copy(alpha = 0.45f),
                                        ShapeTokens.pill
                                    )
                                    .border(
                                        1.dp,
                                        if (proxyConfigured) Glass.Cyan.copy(alpha = 0.50f)
                                        else Glass.TextMuted.copy(alpha = 0.35f),
                                        ShapeTokens.pill
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = cfg.proxy.describe(),
                                    color = if (proxyConfigured) Glass.Cyan else Glass.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Device: ${profile.model}",
                                color = Glass.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        // Health indicators from the live SlotStatusBus snapshot
                        // only — no snapshot means no claims are made.
                        if (snapshot != null) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (snapshot.loggedIn) {
                                    val step = snapshot.stepLabel.trim()
                                    Box(
                                        modifier = Modifier
                                            .clip(ShapeTokens.pill)
                                            .background(Glass.Emerald.copy(alpha = 0.14f), ShapeTokens.pill)
                                            .border(1.dp, Glass.Emerald.copy(alpha = 0.50f), ShapeTokens.pill)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (step.isNotBlank()) "Logged in • $step" else "Logged in",
                                            color = Glass.Emerald,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (status == SlotStatus.CAPTCHA) {
                                    Box(
                                        modifier = Modifier
                                            .clip(ShapeTokens.pill)
                                            .background(Glass.Amber.copy(alpha = 0.14f), ShapeTokens.pill)
                                            .border(1.dp, Glass.Amber.copy(alpha = 0.50f), ShapeTokens.pill)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = snapshot.alert.trim().takeIf {
                                                it.contains("CAPTCHA", ignoreCase = true)
                                            } ?: "CAPTCHA needed",
                                            color = Glass.Amber,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (snapshot.proxyExit.contains("OK", ignoreCase = true)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(ShapeTokens.pill)
                                            .background(Glass.Emerald.copy(alpha = 0.14f), ShapeTokens.pill)
                                            .border(1.dp, Glass.Emerald.copy(alpha = 0.50f), ShapeTokens.pill)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Proxy OK",
                                            color = Glass.Emerald,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        // Flexible spacer pins the Open/Stop row to the card
                        // bottom so both cards in a grid row align on it
                        // (LazyVerticalGrid equalizes rows to the tallest).
                        Spacer(modifier = Modifier.weight(1f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassPillButton(
                                text = "Open",
                                primary = true,
                                onClick = { onOpenSlot(slot) },
                                modifier = Modifier.weight(1f)
                            )
                            if (status != SlotStatus.IDLE) {
                                GlassPillButton(
                                    text = "Stop",
                                    primary = false,
                                    fontSize = 12.sp,
                                    horizontalPadding = 10.dp,
                                    onClick = {
                                        overviewScope.launch(Dispatchers.IO) {
                                            runCatching {
                                                File(
                                                    context.applicationContext.filesDir,
                                                    "slot_cmd_$slot.txt"
                                                ).writeText("close", Charsets.UTF_8)
                                            }
                                            SlotStatusBus.clear(
                                                context.applicationContext,
                                                slot
                                            )
                                            val refreshed = SlotStatusBus.readAll(
                                                context.applicationContext
                                            )
                                            withContext(Dispatchers.Main) {
                                                snapshots = refreshed
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SlotPickerDialog(
    store: SlotConfigStore,
    profiles: ProfileStore,
    formId: String,
    formName: String,
    onDismiss: () -> Unit,
    onLaunched: () -> Unit
) {
    val context = LocalContext.current
    val configs by store.configs.collectAsState()
    val labelMode by SlotLabelPrefs.modeFlow.collectAsState()
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Glass.CanvasElevated,
        title = {
            Text(
                text = "Open in Slot",
                color = Glass.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choose a slot for '$formName'. It will be bound to the slot and launched.",
                    color = Glass.TextSecondary,
                    fontSize = 12.sp
                )
                for (slot in 1..4) {
                    val slotCfg = configs.firstOrNull { it.slot == slot }
                    val boundName = slotCfg?.formName.orEmpty()
                    val boundFormId = slotCfg?.formId?.trim().orEmpty()
                    val slotBound = boundFormId.isNotBlank()
                    SlotPickerRow(
                        // Bound + non-blank IRCTC User ID shows the ID
                        // instead of "T1"; unbound/empty/no-ID rows keep
                        // "T3"/"T4" (+ "Empty" beside them).
                        slotLabel = SlotLabelFormatter.identityLabel(
                            slot = slot,
                            irctcUserId = if (slotBound) {
                                profiles.cached(boundFormId)?.journey?.username
                            } else {
                                null
                            },
                            bound = slotBound,
                            mode = labelMode
                        ),
                        boundName = boundName,
                        onClick = {
                            scope.launch {
                                store.bindForm(slot, formId, formName)
                                context.startActivity(
                                    SlotLaunch.bringToFront(context, slot, formId, formName)
                                )
                                onLaunched()
                            }
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Glass.TextSecondary)
            }
        }
    )
}

/**
 * Returns the duplicate-IRCTC-ID banner text when any non-blank username
 * appears 2+ times (trimmed, case-insensitive), else null.
 */
internal fun duplicateUserIdWarning(usernames: List<String>): String? {
    val seen = HashSet<String>()
    for (raw in usernames) {
        val key = raw.trim().lowercase()
        if (key.isEmpty()) continue
        if (!seen.add(key)) {
            return "Same IRCTC ID selected on multiple slots — IRCTC may block simultaneous logins"
        }
    }
    return null
}

@Composable
fun MultiSlotLaunchDialog(
    store: SlotConfigStore,
    profiles: List<BookingProfile>,
    onDismiss: () -> Unit,
    onTatkalCheck: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<List<BookingProfile>>(emptyList()) }
    var launching by remember { mutableStateOf(false) }
    var proxiesCleared by remember { mutableStateOf(false) }
    var openGridAfterLaunch by remember { mutableStateOf(false) }
    var preWarm by remember { mutableStateOf(false) }
    var useQrPayAll by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!launching) onDismiss() },
        containerColor = Glass.CanvasElevated,
        title = {
            Text(
                text = "Launch Multi-Slot",
                color = Glass.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Pick up to 4 forms in launch order. Each opens in its own slot tab.",
                    color = Glass.TextSecondary,
                    fontSize = 12.sp
                )
                if (profiles.isEmpty()) {
                    Text(
                        text = "No saved forms yet — create a form first.",
                        color = Glass.TextMuted,
                        fontSize = 12.sp
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (profile in profiles) {
                            val selectedIndex = selected.indexOfFirst { it.id == profile.id }
                            MultiSlotProfileRow(
                                profile = profile,
                                slotNumber = if (selectedIndex >= 0) selectedIndex + 1 else null,
                                onClick = {
                                    if (!launching) {
                                        selected = if (selectedIndex >= 0) {
                                            selected.filterNot { it.id == profile.id }
                                        } else if (selected.size < 4) {
                                            selected + profile
                                        } else {
                                            selected
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
                duplicateUserIdWarning(selected.map { it.journey.username })?.let { warning ->
                    GlassBanner(
                        text = warning,
                        tone = Glass.Warning,
                        modifier = Modifier.clip(ShapeTokens.pill)
                    )
                }
                GlassToggleChip(
                    label = "Pre-Warm (5s stagger, Warm & Ready)",
                    checked = preWarm,
                    onCheckedChange = { preWarm = it },
                    modifier = Modifier.fillMaxWidth()
                )
                GlassToggleChip(
                    label = "Use QR Pay for All Selected Tabs",
                    checked = useQrPayAll,
                    onCheckedChange = { useQrPayAll = it },
                    modifier = Modifier.fillMaxWidth()
                )
                // Pool will cover every lacking selected slot (or all are
                // already proxied): launching auto-binds pool proxies, so
                // slots isolate instead of sharing one Direct IP.
                val poolSize = remember(selected) {
                    ProxyPoolParser.parseMultiline(store.cachedProxyPool()).size
                }
                val lackingCount = selected.indices.count { idx ->
                    !store.cached(idx + 1).proxy.isConfigured()
                }
                val willIsolate = selected.size > 1 && lackingCount <= poolSize &&
                    (lackingCount > 0 || selected.indices.all { idx ->
                        store.cached(idx + 1).proxy.isConfigured()
                    })
                // Shared-IP safe mode: 2+ selected slots all on Direct
                // (no proxies) auto-applies Pre-Warm with a 13s stagger.
                val sharedDirectWarning = selected.size > 1 && !willIsolate &&
                    selected.indices.all { idx -> !store.cached(idx + 1).proxy.isConfigured() }
                if (willIsolate) {
                    GlassBanner(
                        text = SlotNetworkOrchestrator.isolatedStatusText(
                            selected.size,
                            selected.size
                        ),
                        tone = Glass.Emerald,
                        modifier = Modifier.clip(ShapeTokens.pill)
                    )
                }
                if (sharedDirectWarning) {
                    Text(
                        text = if (preWarm) {
                            "⚠ Shared IP Warning — selected slots share one Direct IP. Pre-Warm 13s stagger will auto-apply."
                        } else {
                            "⚠ Shared IP Warning — selected slots share one Direct IP. Auto-stagger 9s will auto-apply (automation runs immediately, no pause)."
                        },
                        color = Glass.Amber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        modifier = Modifier.clip(ShapeTokens.pill),
                        onClick = {
                            onDismiss()
                            onTatkalCheck()
                        }
                    ) {
                        Text(
                            text = "Tatkal Check",
                            color = Glass.Cyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(
                        modifier = Modifier.clip(ShapeTokens.pill),
                        enabled = !launching,
                        onClick = {
                            scope.launch {
                                for (slot in 1..4) {
                                    val cur = store.cached(slot)
                                    if (cur.proxy.isConfigured()) {
                                        store.save(cur.copy(proxy = ProxyConfig()))
                                    }
                                }
                                proxiesCleared = true
                            }
                        }
                    ) {
                        Text(
                            text = "Clear All Proxies",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                GlassToggleChip(
                    label = "Open in 4-Grid View after launch",
                    checked = openGridAfterLaunch,
                    onCheckedChange = { openGridAfterLaunch = it },
                    modifier = Modifier.fillMaxWidth()
                )
                if (proxiesCleared) {
                    Text(
                        text = "All slots set to Direct (no proxy)",
                        color = Glass.Emerald,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selected.isNotEmpty() && !launching,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Glass.Cyan,
                    // Palette-aware ink (mirrors GlassPillButton): dark ink on
                    // bright cyan at night, white on cobalt in Day.
                    contentColor = if (Glass.currentPalette.dark) Color(0xFF061018) else Color.White,
                    disabledContainerColor = Glass.Canvas.copy(alpha = 0.45f),
                    disabledContentColor = Glass.TextMuted
                ),
                onClick = {
                    val launchList = selected
                    launching = true
                    scope.launch {
                        // Ensure configs are loaded before shared-IP detection
                        // (cached() returns default Direct when unloaded).
                        runCatching { store.awaitLoad() }
                        // Slots first (each startActivity briefly foregrounds
                        // its slot), grid immediately after: starting the grid
                        // first just gets covered by each slot launch anyway.
                        // 600ms spacing lets each slot onCreate/service start
                        // before the next covers it.
                        // Auto-bind pool proxies to lacking slots (pool order)
                        // before shared/isolated detection; slots beyond pool
                        // size stay Direct.
                        val pool = ProxyPoolParser.parseMultiline(store.cachedProxyPool())
                        val lackingSlots = launchList.indices.map { it + 1 }.filter { !store.cached(it).proxy.isConfigured() }
                        SlotNetworkOrchestrator.proxyAssignment(lackingSlots, pool).forEach { (slot, proxy) ->
                            if (proxy != null) store.save(store.cached(slot).copy(proxy = proxy))
                        }
                        val sharedDirect = launchList.size > 1 &&
                            launchList.indices.all { idx ->
                                !store.cached(idx + 1).proxy.isConfigured()
                            }
                        val isolated = launchList.indices.all { store.cached(it + 1).proxy.isConfigured() }
                        // Stagger != pause: shared Direct IP staggers 9s but
                        // automation RUNS immediately; only an explicit
                        // Pre-Warm check pauses slots in Warm & Ready.
                        val usePreWarm = GridCardUi.effectivePreWarm(preWarm)
                        val stepMs = SlotNetworkOrchestrator.effectiveLaunchStepMs(sharedDirect, usePreWarm, isolated)
                        launchList.forEachIndexed { idx, profile ->
                            val slot = idx + 1
                            if (useQrPayAll) {
                                SlotQrPayPrefs.initFromPrefs(context)
                                SlotQrPayPrefs.set(context, slot, true)
                            }
                            store.bindForm(slot, profile.id, profile.name)
                            runCatching {
                                context.startActivity(
                                    SlotLaunch.intent(
                                        context, slot, profile.id, profile.name,
                                        staggerMs = idx * stepMs,
                                        preWarm = usePreWarm
                                    )
                                )
                            }
                            if (idx < launchList.lastIndex) delay(600L)
                        }
                        launching = false
                        if (openGridAfterLaunch) {
                            delay(300L)
                            runCatching {
                                context.startActivity(
                                    Intent(context, MultiSlotGridActivity::class.java)
                                )
                            }
                        }
                        onDismiss()
                    }
                }
            ) {
                Text(
                    text = if (launching) "Launching…" else "Start",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.clip(ShapeTokens.pill),
                onClick = onDismiss,
                enabled = !launching
            ) {
                Text("Cancel", color = Glass.TextSecondary)
            }
        }
    )
}

@Composable
private fun DeviceInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            color = Glass.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(120.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = Glass.TextPrimary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProxyPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    visible: Boolean,
    onToggleVisible: () -> Unit
) {
    GlassTextField(
        value = value,
        onValueChange = onValueChange,
        label = "Proxy password (optional)",
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Text(
                    text = if (visible) "Hide" else "Show",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Glass.TextSecondary
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SlotPickerRow(
    slotLabel: String,
    boundName: String,
    onClick: () -> Unit
) {
    val pillShape = ShapeTokens.pill
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(pillShape)
            .background(Glass.Canvas.copy(alpha = 0.45f), pillShape)
            .border(1.dp, Glass.TextMuted.copy(alpha = 0.35f), pillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = slotLabel,
            color = Glass.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = boundName.ifBlank { "Empty" },
            color = Glass.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MultiSlotProfileRow(
    profile: BookingProfile,
    slotNumber: Int?,
    onClick: () -> Unit
) {
    val pillShape = ShapeTokens.pill
    val isSelected = slotNumber != null
    // ID Label mode: the bound IRCTC User ID replaces the launch-order slot
    // digit (the checklist's "T1"/"T2" stand-in) on selected rows. The
    // digit circle and the 👤 chip are dropped for those rows because the
    // pill shows the same ID; SLOT_NUMBER mode keeps the legacy look.
    val labelMode by SlotLabelPrefs.modeFlow.collectAsState()
    val irctcUserId = profile.journey.username.trim()
    val showUserIdPill = isSelected &&
        labelMode == SlotLabelMode.ID_LABEL &&
        irctcUserId.isNotBlank()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(pillShape)
            .background(
                if (isSelected) Glass.Cyan.copy(alpha = 0.14f)
                else Glass.Canvas.copy(alpha = 0.35f),
                pillShape
            )
            .border(
                1.dp,
                if (isSelected) Glass.Cyan.copy(alpha = 0.60f)
                else Glass.TextMuted.copy(alpha = 0.35f),
                pillShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onClick() },
                colors = CheckboxDefaults.colors(
                    checkedColor = Glass.Cyan,
                    uncheckedColor = Glass.TextMuted,
                    checkmarkColor = Glass.Canvas
                ),
                modifier = Modifier.size(28.dp)
            )
            if (slotNumber != null && !showUserIdPill) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Glass.Cyan, CircleShape)
                        .border(1.dp, Glass.Canvas, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = slotNumber.toString(),
                        color = Glass.Canvas,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
        if (showUserIdPill) {
            Text(
                text = irctcUserId,
                color = Glass.Cyan,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(pillShape)
                    .background(Glass.Cyan.copy(alpha = 0.14f), pillShape)
                    .border(1.dp, Glass.Cyan.copy(alpha = 0.50f), pillShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Text(
            text = profile.name,
            color = Glass.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!showUserIdPill && irctcUserId.isNotBlank()) {
            Text(
                text = "👤 $irctcUserId",
                color = Glass.Cyan,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .clip(pillShape)
                    .background(Glass.Cyan.copy(alpha = 0.14f), pillShape)
                    .border(1.dp, Glass.Cyan.copy(alpha = 0.50f), pillShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}
