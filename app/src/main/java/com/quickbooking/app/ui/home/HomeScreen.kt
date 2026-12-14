package com.quickbooking.app.ui.home

import android.content.Intent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.SlotConfig
import com.quickbooking.app.data.model.SlotStatus
import com.quickbooking.app.data.model.TatkalPreWarm
import com.quickbooking.app.data.model.formatCompactJourneyDate
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.local.SlotStatusBus
import com.quickbooking.app.data.local.SlotStatusSnapshot
import com.quickbooking.app.QuickBookingApp
import com.quickbooking.app.navigation.HeaderClockCluster
import com.quickbooking.app.ui.slots.SlotRandomizer
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.slots.MultiSlotLaunchDialog
import com.quickbooking.app.ui.slots.SlotPickerDialog
import kotlinx.coroutines.delay
import com.quickbooking.app.ui.rehearsal.RehearsalClockButton
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.webview.BookingCountdown
import com.quickbooking.app.ui.webview.IrctcPageClock
import com.quickbooking.app.ui.webview.NtpClockSync
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassIconButton
import com.quickbooking.app.ui.theme.GlassInfoPill
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassPillRow
import com.quickbooking.app.ui.theme.GlassSectionHeader
import com.quickbooking.app.ui.theme.GlassTextField
import com.quickbooking.app.ui.theme.GlassToggleChip
import com.quickbooking.app.ui.theme.LayoutPrefs
import com.quickbooking.app.ui.theme.LayoutStyle
import com.quickbooking.app.ui.theme.LocalLayoutStyle
import com.quickbooking.app.ui.theme.QbIcons
import com.quickbooking.app.ui.theme.ShapeTokens

/** Shared Book-Now gate for Home and Saved Forms: validation first, then the
 *  Tatkal-wait prompt, otherwise proceed straight to booking. */
internal sealed interface BookGateDecision {
    data object Proceed : BookGateDecision
    data class Invalid(val errors: List<String>) : BookGateDecision
    data class TatkalWait(val message: String) : BookGateDecision
}

internal fun evaluateBookGate(profile: BookingProfile): BookGateDecision {
    val errors = Validation.validateForBooking(profile)
    if (errors.isNotEmpty()) return BookGateDecision.Invalid(errors)
    val waitMessage = BookingOptions.tatkalLogoutWarningIfNeeded(
        profile.journey.travelClass,
        profile.journey.quota
    )
    return if (waitMessage != null) BookGateDecision.TatkalWait(waitMessage) else BookGateDecision.Proceed
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenSavedForms: () -> Unit,
    onCreateForm: (String) -> Unit,
    onEditForm: (String) -> Unit,
    onBook: (String) -> Unit,
    onQuickSearch: (String) -> Unit,
    onOpenVault: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenBackup: () -> Unit,
    appLockEnabled: Boolean,
    onAppLockEnabledChange: (Boolean) -> Unit,
    onOpenSlots: () -> Unit = {}
) {
    val forms by viewModel.savedForms.collectAsState()
    val formsLoaded by viewModel.isLoaded.collectAsState()
    val createdId by viewModel.createdFormId.collectAsState()
    val storageError by viewModel.storageError.collectAsState()
    val notice by viewModel.notice.collectAsState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<BookingProfile?>(null) }
    var validationAlert by remember { mutableStateOf<Pair<BookingProfile, List<String>>?>(null) }
    var tatkalWaitPrompt by remember { mutableStateOf<Pair<BookingProfile, String>?>(null) }
    var slotPickerFor by remember { mutableStateOf<BookingProfile?>(null) }
    val context = LocalContext.current
    val layoutStyle = LocalLayoutStyle.current
    val container = (context.applicationContext as QuickBookingApp).container
    val slotConfigsList by container.slotConfigs.configs.collectAsState()
    var showMultiSlotDialog by remember { mutableStateOf(false) }
    var showTatkalCheck by remember { mutableStateOf(false) }
    var tatkalItems by remember { mutableStateOf<List<TatkalCheckItem>?>(null) }
    var tatkalLoading by remember { mutableStateOf(false) }
    // Live NTP offset: the dialog's clock item must reflect a sync that
    // completes AFTER the checks ran (Sync Clock fix), not freeze at the
    // snapshot taken when the dialog opened.
    val tatkalClockOffsetMs by NtpClockSync.offsetMs.collectAsState()
    val tatkalScope = rememberCoroutineScope()
    suspend fun loadTatkalChecks() {
        tatkalLoading = true
        tatkalItems = TatkalCheck.runChecks(
            context = context,
            slotConfigs = container.slotConfigs,
            profiles = container.profiles,
            clockOffsetMs = NtpClockSync.offsetMs.value,
            clockSource = NtpClockSync.calibration()?.source
        ) { _, proxy -> fetchExitIpViaProxy(proxy) }
        tatkalLoading = false
    }
    LaunchedEffect(showTatkalCheck) {
        if (showTatkalCheck) loadTatkalChecks()
    }
    // Returning from system settings: refresh the battery row live so it
    // turns green immediately when optimizations were disabled.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && showTatkalCheck) {
                tatkalItems = tatkalItems?.map { item ->
                    if (item.key == TatkalCheck.KEY_BATTERY) {
                        TatkalCheck.batteryItem(context)
                    } else {
                        item
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun onBookGated(profile: BookingProfile) {
        when (val decision = evaluateBookGate(profile)) {
            BookGateDecision.Proceed -> onBook(profile.id)
            is BookGateDecision.Invalid -> validationAlert = profile to decision.errors
            is BookGateDecision.TatkalWait -> tatkalWaitPrompt = profile to decision.message
        }
    }

    LaunchedEffect(createdId) {
        val id = createdId ?: return@LaunchedEffect
        viewModel.consumeCreatedForm()
        onEditForm(id)
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3000)
            viewModel.consumeNotice()
        }
    }

    val onNewFormClick = remember {
        {
            newName = ""
            showCreateDialog = true
        }
    }

    GlassAmbientBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    // Outer Scaffold is now the sole status-bar inset owner
                    // (no standalone clock strip above this bar); zero the
                    // bar's own insets so the strip is not paid twice.
                    windowInsets = androidx.compose.foundation.layout.WindowInsets(
                        0.dp, 0.dp, 0.dp, 0.dp
                    ),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = Glass.TextPrimary,
                        scrolledContainerColor = Glass.Canvas.copy(alpha = 0.92f)
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BrandMark()
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Quick Booking",
                                    color = Glass.TextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Tatkal Automation • Live Trains • Auto-Fill",
                                    color = Glass.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Layout switcher: tap cycles
                            // AURORA -> BENTO -> COCKPIT -> RAIL -> AURORA.
                            Box(
                                modifier = Modifier
                                    .clip(ShapeTokens.pill)
                                    .background(Glass.CanvasElevated.copy(alpha = 0.85f), ShapeTokens.pill)
                                    .border(1.dp, Glass.Cyan.copy(alpha = 0.55f), ShapeTokens.pill)
                                    .semantics {
                                        contentDescription =
                                            "Layout ${layoutStyle.label}. Tap to switch layout."
                                    }
                                    .clickable {
                                        LayoutPrefs.save(context, nextLayoutStyle(layoutStyle))
                                    }
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = layoutShortLabel(layoutStyle),
                                    color = Glass.Cyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            HeaderClockCluster()
                        }
                    }
                )
            }
        ) { padding ->
            // Top clearance: the outer Scaffold applies the status-bar
            // inset exactly once and this Scaffold delivers its TopAppBar
            // padding here, so this is NOT an inset correction — the
            // hero's own 10dp first-item gap under the transparent inner
            // TopAppBar crowded the card's top edge against the
            // header/subtitle row. 20dp top content padding (was 10dp)
            // gives the Next Launch hero clear separation.
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                storageError?.let { err ->
                    item(key = "storageError") {
                        GlassBanner(text = err, tone = Glass.Error, title = "Storage Notice")
                    }
                }

                notice?.let { msg ->
                    item(key = "notice") {
                        GlassBanner(text = msg, tone = Glass.Cyan)
                    }
                }

                when (layoutStyle) {
                    LayoutStyle.BENTO_EXPRESS -> {
                        item(key = "bentoTop") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    NextLaunchPanel(
                                        forms = forms,
                                        slotConfigs = slotConfigsList,
                                        onLaunch = { showMultiSlotDialog = true },
                                        onOpenLibrary = onOpenLibrary,
                                        compact = true
                                    )
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    QuickToolsPanel(
                                        onLaunchMultiSlot = { showMultiSlotDialog = true },
                                        onTatkalCheck = { showTatkalCheck = true }
                                    )
                                }
                            }
                        }
                    }
                    LayoutStyle.COCKPIT_PRO -> {
                        item(key = "cockpitTelemetry") {
                            CockpitTelemetryStrip(slotConfigsList)
                        }
                        item(key = "hero") {
                            NextLaunchPanel(
                                forms = forms,
                                slotConfigs = slotConfigsList,
                                onLaunch = { showMultiSlotDialog = true },
                                onOpenLibrary = onOpenLibrary
                            )
                        }
                        item(key = "quickTools") {
                            QuickToolsPanel(
                                onLaunchMultiSlot = { showMultiSlotDialog = true },
                                onTatkalCheck = { showTatkalCheck = true }
                            )
                        }
                    }
                    else -> {
                        item(key = "hero") {
                            NextLaunchPanel(
                                forms = forms,
                                slotConfigs = slotConfigsList,
                                onLaunch = { showMultiSlotDialog = true },
                                onOpenLibrary = onOpenLibrary
                            )
                        }
                        item(key = "quickTools") {
                            QuickToolsPanel(
                                onLaunchMultiSlot = { showMultiSlotDialog = true },
                                onTatkalCheck = { showTatkalCheck = true }
                            )
                        }
                    }
                }

                item(key = "savedHeader") {
                GlassSectionHeader(
                    title = "Saved Forms",
                    subtitle = if (forms.isEmpty()) {
                        "Your booking profiles will appear here"
                    } else {
                        "${forms.size} ready form${if (forms.size == 1) "" else "s"} • tap a card to edit"
                    },
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = onNewFormClick) {
                                Text(
                                    text = "+ New",
                                    color = Glass.Cyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            TextButton(onClick = onOpenSavedForms) {
                                Text(
                                    text = "View All",
                                    color = Glass.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                )
                }

                if (!formsLoaded) {
                    item(key = "loading") {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Loading saved forms\u2026",
                                color = Glass.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else if (forms.isEmpty()) {
                    item(key = "empty") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "No saved forms yet",
                            color = Glass.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Create a booking form to save stations, train choice, quota, and passenger details for a faster Tatkal run.",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        GlassPillButton(
                            text = "Create First Form",
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            primary = true,
                            onClick = onNewFormClick
                        )
                    }
                    }
                } else {
                    items(forms, key = { it.id }, contentType = { "form" }) { profile ->
                        SavedFormCard(
                            profile = profile,
                            onEdit = { onEditForm(profile.id) },
                            onSearch = { onQuickSearch(profile.id) },
                            onBook = { onBookGated(profile) },
                            onDuplicate = { viewModel.duplicateForm(profile.id) },
                            onDelete = { pendingDelete = profile },
                            onSlot = { slotPickerFor = profile }
                        )
                    }
                }

                item(key = "spacer") { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = Glass.CanvasElevated,
            shape = ShapeTokens.dialog,
            title = { Text("Create Booking Form", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                GlassTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = "Form Name",
                    placeholder = { Text("e.g. Mumbai Pune Tatkal", fontSize = 12.sp) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    viewModel.createForm(newName.trim().ifBlank { "New Form" })
                }) {
                    Text("Create", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Glass.CanvasElevated,
            shape = ShapeTokens.dialog,
            title = { Text("Delete Saved Form?", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Delete '${target.name}'? This action cannot be undone.",
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteForm(target.id)
                    pendingDelete = null
                }) {
                    Text("Delete", color = Glass.Error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        )
    }

    validationAlert?.let { (target, errs) ->
        val onlyTrainMissing = Validation.validate(target).isEmpty()
        AlertDialog(
            onDismissRequest = { validationAlert = null },
            containerColor = Glass.CanvasElevated,
            shape = ShapeTokens.dialog,
            title = { Text("Complete Form Before Booking", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    errs.joinToString("\n\u2022 ", prefix = "\u2022 "),
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    validationAlert = null
                    if (onlyTrainMissing) onQuickSearch(target.id) else onEditForm(target.id)
                }) {
                    Text(
                        text = if (onlyTrainMissing) "Search Trains" else "Open Form",
                        color = Glass.Cyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { validationAlert = null }) {
                    Text("Close", color = Glass.TextSecondary)
                }
            }
        )
    }

    tatkalWaitPrompt?.let { (target, message) ->
        AlertDialog(
            onDismissRequest = { tatkalWaitPrompt = null },
            containerColor = Glass.CanvasElevated,
            shape = ShapeTokens.dialog,
            title = { Text("Tatkal Booking Notice", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    message,
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    tatkalWaitPrompt = null
                    onBook(target.id)
                }) {
                    Text("Continue", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { tatkalWaitPrompt = null }) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        )
    }

    slotPickerFor?.let { target ->
        SlotPickerDialog(
            store = container.slotConfigs,
            profiles = container.profiles,
            formId = target.id,
            formName = target.name,
            onDismiss = { slotPickerFor = null },
            onLaunched = { slotPickerFor = null }
        )
    }

    if (showMultiSlotDialog) {
        MultiSlotLaunchDialog(
            store = container.slotConfigs,
            profiles = forms,
            onDismiss = { showMultiSlotDialog = false },
            onTatkalCheck = { showTatkalCheck = true }
        )
    }

    if (showTatkalCheck) {
        TatkalCheckDialog(
            items = tatkalItems.orEmpty().map { item ->
                if (item.key == TatkalCheck.KEY_CLOCK) {
                    TatkalCheck.clockItem(
                        tatkalClockOffsetMs,
                        NtpClockSync.calibration()?.source
                    )
                } else {
                    item
                }
            },
            loading = tatkalLoading,
            onDismiss = { showTatkalCheck = false },
            onFix = { fix ->
                when (fix) {
                    TatkalFix.ASSIGN_PROXIES -> tatkalScope.launch {
                        val savedCount = runCatching {
                            container.slotConfigs.awaitLoad()
                            com.quickbooking.app.data.model.ProxyPoolParser
                                .parseMultiline(container.slotConfigs.cachedProxyPool())
                                .size
                        }.getOrDefault(0)
                        when (TatkalCheck.autoAssignAction(savedCount)) {
                            TatkalCheck.AutoAssignAction.ASSIGN_AND_RECHECK -> {
                                runCatching {
                                    SlotRandomizer.randomizeAll(container.slotConfigs)
                                }
                                loadTatkalChecks()
                            }
                            TatkalCheck.AutoAssignAction.TOAST_AND_OPEN_SLOTS -> {
                                android.util.Log.w(
                                    "QBTatkalCheck",
                                    "auto-assign: 0 saved proxies -> opening Slots"
                                )
                                Toast.makeText(
                                    context,
                                    "No saved proxies found — opening Slots to add proxies",
                                    Toast.LENGTH_LONG
                                ).show()
                                showTatkalCheck = false
                                onOpenSlots()
                            }
                        }
                    }
                    TatkalFix.OPEN_LAUNCHER_STAGGER -> {
                        showTatkalCheck = false
                        showMultiSlotDialog = true
                    }
                    TatkalFix.SYNC_CLOCK -> tatkalScope.launch {
                        runCatching { NtpClockSync.sync(context) }
                    }
                    TatkalFix.OPEN_BATTERY_SETTINGS -> {
                        if (!BatteryFix.launch(context)) {
                            Toast.makeText(
                                context,
                                "Battery settings unavailable on this device",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    TatkalFix.NONE -> Unit
                }
            }
        )
    }
}

/** Next layout in the header chip cycle (AURORA -> BENTO -> COCKPIT -> RAIL). */
private fun nextLayoutStyle(current: LayoutStyle): LayoutStyle = when (current) {
    LayoutStyle.AURORA_GLASS -> LayoutStyle.BENTO_EXPRESS
    LayoutStyle.BENTO_EXPRESS -> LayoutStyle.COCKPIT_PRO
    LayoutStyle.COCKPIT_PRO -> LayoutStyle.RAIL_PASS
    LayoutStyle.RAIL_PASS -> LayoutStyle.AURORA_GLASS
}

/** Short header-chip label for [style] (full copy lives on [LayoutStyle.label]). */
private fun layoutShortLabel(style: LayoutStyle): String = when (style) {
    LayoutStyle.AURORA_GLASS -> "Aurora"
    LayoutStyle.BENTO_EXPRESS -> "Bento"
    LayoutStyle.COCKPIT_PRO -> "Cockpit"
    LayoutStyle.RAIL_PASS -> "Rail"
}

/**
 * COCKPIT_PRO telemetry strip: one pill per slot (T1-T4) showing
 * armed/running/idle (plus captcha/paying/booked when live). Home has no
 * slot-state flow, so snapshots are polled from [SlotStatusBus.readAll]
 * (IO) every 2s into produceState; stale snapshots reconcile to IDLE.
 */
@Composable
private fun CockpitTelemetryStrip(slotConfigs: List<SlotConfig>) {
    val context = LocalContext.current
    val snapshots by produceState<Map<Int, SlotStatusSnapshot>>(
        initialValue = emptyMap(),
        context
    ) {
        while (true) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    SlotStatusBus.readAll(context.applicationContext)
                }.getOrDefault(emptyMap())
            }
            delay(2000L)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (slot in 1..4) {
            val armed = slotConfigs.any { it.slot == slot && it.formId.isNotBlank() }
            val status = SlotStatusBus.reconciledStatus(
                snapshots[slot],
                System.currentTimeMillis()
            )
            val stateLabel: String
            val tone: Color
            when (status) {
                SlotStatus.RUNNING -> {
                    stateLabel = "running"
                    tone = Glass.Cyan
                }
                SlotStatus.CAPTCHA -> {
                    stateLabel = "captcha"
                    tone = Glass.Amber
                }
                SlotStatus.PAYING -> {
                    stateLabel = "paying"
                    tone = Glass.BorderEnd
                }
                SlotStatus.BOOKED -> {
                    stateLabel = "booked"
                    tone = Glass.Emerald
                }
                SlotStatus.IDLE -> {
                    if (armed) {
                        stateLabel = "armed"
                        tone = Glass.Amber
                    } else {
                        stateLabel = "idle"
                        tone = Glass.TextMuted
                    }
                }
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(ShapeTokens.pill)
                    .background(Glass.CanvasElevated.copy(alpha = 0.85f), ShapeTokens.pill)
                    .border(1.dp, tone.copy(alpha = 0.55f), ShapeTokens.pill)
                    .padding(horizontal = 7.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(tone, RoundedCornerShape(50))
                )
                Text(
                    text = "T$slot • $stateLabel",
                    color = Glass.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun BrandMark() {
    GlassAppEmblem(size = 48.dp, corner = 14.dp)
}

@Composable
private fun NextLaunchPanel(
    forms: List<BookingProfile>,
    slotConfigs: List<SlotConfig>,
    onLaunch: () -> Unit,
    onOpenLibrary: () -> Unit,
    compact: Boolean = false
) {
    // First bound slot config (stable formId binding, never list index).
    val armedCfg = slotConfigs.firstOrNull { it.formId.isNotBlank() }
    val armedProfile = armedCfg?.let { cfg -> forms.firstOrNull { it.id == cfg.formId } }
    val offsetMs by NtpClockSync.offsetMs.collectAsState()
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val correctedMs = nowMs + (offsetMs ?: 0L)
    val hhmm = remember {
        DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(BookingCountdown.IST)
    }
    // Armed form: its journey-anchored window via BookingCountdown. No armed
    // form: earliest of today's/tomorrow's GN 08:00 / AC Tatkal 10:00 /
    // SL-FC-2S Tatkal 11:00 openings via TatkalPreWarm.openMinutes (IST).
    val target: BookingCountdown.Target = if (armedProfile != null) {
        val journeyDate = Validation.parseDate(armedProfile.journey.date)
            ?: LocalDate.now(BookingCountdown.IST).plusDays(1)
        BookingCountdown.targetFor(
            journeyDate,
            armedProfile.journey.quota,
            armedProfile.journey.travelClass
        ) ?: BookingCountdown.Target("GENERAL", correctedMs)
    } else {
        nextGenericWindow(correctedMs)
    }
    val remainingMs = target.epochMillis - correctedMs
    val armedLine = when {
        armedProfile != null -> {
            val j = armedProfile.journey
            val route = "${j.fromCode.ifBlank { "?" }} → ${j.toCode.ifBlank { "?" }}"
            val train = j.trainNumber.trim()
            if (train.isNotBlank()) "${armedProfile.name} • $route • $train" else "${armedProfile.name} • $route"
        }
        armedCfg != null -> armedCfg.formName.ifBlank { "Bound form" }
        else -> "No slot armed — bind a form to launch"
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Next Launch",
                color = Glass.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (armedCfg != null) {
                GlassInfoPill(text = "T${armedCfg.slot}", tone = Glass.Cyan)
            }
        }
        Text(
            text = BookingCountdown.format(remainingMs),
            color = Glass.Cyan,
            fontSize = if (compact) 20.sp else 28.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible
        )
        Text(
            text = "${target.label} ${hhmm.format(Instant.ofEpochMilli(target.epochMillis))} IST",
            color = Glass.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = armedLine,
            color = Glass.TextSecondary,
            fontSize = 12.sp,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
        GlassPillButton(
            text = "Arm / Launch",
            leadingIcon = {
                Icon(
                    imageVector = QbIcons.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            primary = true,
            onClick = onLaunch,
            modifier = Modifier.fillMaxWidth()
        )
        if (!compact) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onOpenLibrary, modifier = Modifier.height(34.dp)) {
                Text(
                    text = "Passenger Library ›",
                    color = Glass.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        }
    }
}

/** Earliest upcoming GN 08:00 / AC Tatkal 10:00 / SL-2S-FC Tatkal 11:00 IST
 *  opening (today, rolling to tomorrow) via TatkalPreWarm.openMinutes. */
private fun nextGenericWindow(correctedMs: Long): BookingCountdown.Target {
    val ist = BookingCountdown.IST
    val today = Instant.ofEpochMilli(correctedMs).atZone(ist).toLocalDate()
    val candidates = listOf(
        "GENERAL" to TatkalPreWarm.openMinutes("", "GN"),
        "TATKAL AC" to TatkalPreWarm.openMinutes("3A", "TATKAL (TQ)"),
        "TATKAL" to TatkalPreWarm.openMinutes("SL", "TATKAL (TQ)")
    )
    return candidates
        .map { (label, minutes) ->
            var epoch = ZonedDateTime.of(
                today, LocalTime.of(minutes / 60, minutes % 60), ist
            ).toInstant().toEpochMilli()
            if (epoch <= correctedMs) epoch += 24 * 3600_000L
            BookingCountdown.Target(label, epoch)
        }
        .minByOrNull { it.epochMillis }
        ?: BookingCountdown.Target("GENERAL", correctedMs)
}

@Composable
private fun QuickToolsRandomizeButton(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 10.5.sp
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var randomizing by remember { mutableStateOf(false) }
    val slotStore = remember(context) {
        (context.applicationContext as? QuickBookingApp)?.container?.slotConfigs
    }
    GlassPillButton(
        text = if (randomizing) "Randomizing…" else "Randomize",
        primary = false,
        enabled = !randomizing && slotStore != null,
        fontSize = fontSize,
        horizontalPadding = 6.dp,
        onClick = {
            val store = slotStore
            if (store != null) {
                scope.launch {
                    randomizing = true
                    try {
                        val summary = SlotRandomizer.randomizeAll(store)
                        Toast.makeText(
                            context,
                            "4 Slots Randomized: 4 new devices + ${summary.proxiesAssigned} proxies assigned",
                            Toast.LENGTH_LONG
                        ).show()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(
                            context,
                            "Randomize failed: ${e.message ?: "error"}",
                            Toast.LENGTH_LONG
                        ).show()
                    } finally {
                        randomizing = false
                    }
                }
            }
        },
        modifier = modifier
    )
}

@Composable
private fun QuickToolsPanel(
    onLaunchMultiSlot: () -> Unit = {},
    onTatkalCheck: () -> Unit = {}
) {
    val layoutStyle = LocalLayoutStyle.current
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        if (layoutStyle == LayoutStyle.BENTO_EXPRESS) {
            GlassSectionHeader(title = "Quick Tools")
        } else if (layoutStyle != LayoutStyle.COCKPIT_PRO) {
            GlassSectionHeader(
                title = "Quick Tools",
                subtitle = "Launch slots • randomize • Tatkal readiness"
            )
        }
        if (layoutStyle == LayoutStyle.BENTO_EXPRESS) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassPillButton(
                        text = "Launch Multi-Slot",
                        primary = false,
                        fontSize = 9.5.sp,
                        horizontalPadding = 4.dp,
                        onClick = onLaunchMultiSlot,
                        modifier = Modifier.weight(1f).height(52.dp)
                    )
                    QuickToolsRandomizeButton(
                        modifier = Modifier.weight(1f).height(52.dp),
                        fontSize = 9.5.sp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassPillButton(
                        text = "Tatkal Check",
                        primary = false,
                        fontSize = 9.5.sp,
                        horizontalPadding = 4.dp,
                        onClick = onTatkalCheck,
                        modifier = Modifier.weight(1f).height(52.dp)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(ShapeTokens.pill)
                            .background(Glass.Canvas.copy(alpha = 0.35f), ShapeTokens.pill)
                            .border(1.dp, Glass.TextMuted.copy(alpha = 0.35f), ShapeTokens.pill),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "4 Slots",
                            color = Glass.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassPillButton(
                text = "Launch Multi-Slot",
                primary = false,
                fontSize = 10.5.sp,
                horizontalPadding = 6.dp,
                onClick = onLaunchMultiSlot,
                modifier = Modifier.weight(1f)
            )
            QuickToolsRandomizeButton(modifier = Modifier.weight(1f))
            GlassPillButton(
                text = "Tatkal Check",
                primary = false,
                fontSize = 10.5.sp,
                horizontalPadding = 6.dp,
                onClick = onTatkalCheck,
                modifier = Modifier.weight(1f)
            )
        }
        }


    }
}

/**
 * Shared IRCTC clock popover (Home clock pill + multi-slot grid header
 * pill): phone time vs IRCTC server time (device + effective offset),
 * the calibrated offset delta, and when it was last calibrated — all
 * ticking every second. Actions: re-sync IRCTC-first, ±0.5s manual
 * trim, close. Styled like TatkalCheckDialog (Glass canvas + cyan).
 */
@Composable
fun IrctcClockPopover(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val offsetMs by NtpClockSync.offsetMs.collectAsState()
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var calibration by remember { mutableStateOf<NtpClockSync.Calibration?>(null) }
    var resyncing by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            calibration = runCatching { NtpClockSync.calibration() }.getOrNull()
            delay(1_000L)
        }
    }
    val effectiveOffsetMs = offsetMs ?: calibration?.offsetMs
    val phoneNowMs = nowMs
    val irctcNowMs = phoneNowMs + (effectiveOffsetMs ?: 0L)
    val lastCalibratedText = calibration?.let { cal ->
        val ageSecs = ((phoneNowMs - cal.calibratedAtWallMs).coerceAtLeast(0L)) / 1_000L
        when {
            ageSecs < 60L -> "${ageSecs}s ago"
            ageSecs < 3_600L -> "${ageSecs / 60L}m ago"
            ageSecs < 86_400L -> "${ageSecs / 3_600L}h ago"
            else -> "${ageSecs / 86_400L}d ago"
        }
    } ?: "Never"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Glass.CanvasElevated,
        shape = ShapeTokens.dialog,
        title = {
            Text(
                text = "⧗ IRCTC Clock",
                color = Glass.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            // Scroll-capped (audit P1-8): short screens/large font scale
            // previously clipped the Rehearsal + sync sections entirely.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IrctcClockRow(
                    label = "Phone Time",
                    value = IrctcPageClock.formatPillClock(phoneNowMs, null)
                )
                IrctcClockRow(
                    label = "IRCTC Server Time",
                    value = IrctcPageClock.formatPillClock(irctcNowMs, null)
                )
                IrctcClockRow(
                    label = "Calibrated Offset",
                    value = buildString {
                        append(IrctcPageClock.formatDelta(effectiveOffsetMs) ?: "Not synced")
                        val trim = calibration?.manualTrimMs ?: 0L
                        if (trim != 0L) {
                            append(" (trim ")
                            append(IrctcPageClock.formatDelta(trim) ?: "")
                            append(")")
                        }
                    }
                )
                IrctcClockRow(
                    label = "Source",
                    value = calibration?.source?.let { sourceLabel(it) } ?: "Not synced"
                )
                IrctcClockRow(
                    label = "Last calibrated",
                    value = lastCalibratedText
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassPillButton(
                        text = if (resyncing) "Syncing\u2026" else "Re-Sync Now",
                        enabled = !resyncing,
                        onClick = {
                            scope.launch {
                                resyncing = true
                                try {
                                    val outcome = runCatching {
                                        NtpClockSync.resyncNow(context)
                                    }.getOrNull()
                                    syncStatus = when (outcome) {
                                        is NtpClockSync.ResyncOutcome.BackendSynced ->
                                            "IRCTC backend clock synced " +
                                                (IrctcPageClock.formatDelta(outcome.offsetMs) ?: "")
                                        is NtpClockSync.ResyncOutcome.SlotLiveKept ->
                                            "Live IRCTC backend offset kept " +
                                                (IrctcPageClock.formatDelta(outcome.offsetMs) ?: "")
                                        is NtpClockSync.ResyncOutcome.KeptSaved ->
                                            "IRCTC page unreachable • Saved offset kept " +
                                                "(auto-syncs when Pre-Warm opens)"
                                        else ->
                                            "IRCTC page unreachable • No saved offset " +
                                                "(auto-syncs when Pre-Warm opens)"
                                    }
                                } finally {
                                    resyncing = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    GlassPillButton(
                        text = "\u22120.5s",
                        onClick = { NtpClockSync.adjustTrimMs(context, -500L) },
                        modifier = Modifier.weight(0.6f)
                    )
                    GlassPillButton(
                        text = "+0.5s",
                        onClick = { NtpClockSync.adjustTrimMs(context, 500L) },
                        modifier = Modifier.weight(0.6f)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Rehearsal",
                        color = Glass.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    RehearsalClockButton()
                }
                if (syncStatus != null) {
                    Text(
                        text = syncStatus.orEmpty(),
                        color = Glass.Cyan,
                        fontSize = 11.sp,
                        maxLines = 2
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Glass.Cyan)
            }
        }
    )
}

private fun sourceLabel(source: NtpClockSync.Source): String = when (source) {
    NtpClockSync.Source.IRCTC_BACKEND -> "IRCTC Backend"
    NtpClockSync.Source.MANUAL_TRIM -> "Manual Trim"
    NtpClockSync.Source.CDN_FALLBACK -> "CDN Fallback"
}

@Composable
private fun IrctcClockRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            color = Glass.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = Glass.TextSecondary,
            fontSize = 13.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible
        )
    }
}

@Composable
internal fun SavedFormCard(
    profile: BookingProfile,
    onEdit: () -> Unit,
    onSearch: () -> Unit,
    onBook: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onSlot: () -> Unit = {}
) {
    val journey = profile.journey
    // Bound slot resolved strictly by stable formId (never by list index).
    val cardContext = LocalContext.current
    val slotStore = remember(cardContext) {
        (cardContext.applicationContext as? com.quickbooking.app.QuickBookingApp)
            ?.container?.slotConfigs
    }
    val slotConfigsState = slotStore?.configs?.collectAsState()
    val boundSlot = slotConfigsState?.value
        ?.firstOrNull { it.formId == profile.id }?.slot
    val compactDate = formatCompactJourneyDate(journey.date)
    val from = journey.fromCode.ifBlank { "?" }
    val to = journey.toCode.ifBlank { "?" }
    // Validation dot (SA4 FormHealth contract): red + tap = reasons dialog.
    val health = FormHealth.evaluate(profile, LocalDate.now(BookingCountdown.IST))
    var showHealthReasons by remember(profile.id) { mutableStateOf(false) }
    var menuOpen by remember(profile.id) { mutableStateOf(false) }
    // Per-form next-window badge: journey-anchored BookingCountdown target,
    // shown only while it is still ahead and falls today/tomorrow (IST).
    val clockOffsetMs by NtpClockSync.offsetMs.collectAsState()
    val correctedNowMs = System.currentTimeMillis() + (clockOffsetMs ?: 0L)
    val countdownTarget = Validation.parseDate(journey.date)?.let { journeyDate ->
        BookingCountdown.targetFor(journeyDate, journey.quota, journey.travelClass)
    }
    val countdownBadgeText = countdownTarget?.takeIf { target ->
        if (target.epochMillis <= correctedNowMs) {
            false
        } else {
            val targetDate = Instant.ofEpochMilli(target.epochMillis)
                .atZone(BookingCountdown.IST).toLocalDate()
            val today = Instant.ofEpochMilli(correctedNowMs)
                .atZone(BookingCountdown.IST).toLocalDate()
            targetDate == today || targetDate == today.plusDays(1)
        }
    }?.let { target ->
        val hhmm = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
            .withZone(BookingCountdown.IST)
            .format(Instant.ofEpochMilli(target.epochMillis))
        "⏱ ${target.label} $hhmm"
    }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onEdit
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = profile.name,
                color = Glass.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            val dotShape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(dotShape)
                    .background(
                        if (health.ready) Glass.Emerald else Glass.Error,
                        dotShape
                    )
                    .let {
                        if (health.ready) it else it.clickable { showHealthReasons = true }
                    }
            )
            Box {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { menuOpen = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "⋮",
                        color = Glass.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = Glass.CanvasElevated
                ) {
                    DropdownMenuItem(
                        text = { Text("Live Trains", color = Glass.TextPrimary, fontSize = 13.sp) },
                        onClick = {
                            menuOpen = false
                            onSearch()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (boundSlot != null) {
                                    "Slot T$boundSlot — change assignment"
                                } else {
                                    "Assign Slot"
                                },
                                color = Glass.TextPrimary,
                                fontSize = 13.sp
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onSlot()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate", color = Glass.TextPrimary, fontSize = 13.sp) },
                        onClick = {
                            menuOpen = false
                            onDuplicate()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = Glass.Error, fontSize = 13.sp) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }

        val layoutStyle = LocalLayoutStyle.current
        val isCompactCard = layoutStyle == LayoutStyle.BENTO_EXPRESS ||
            layoutStyle == LayoutStyle.COCKPIT_PRO
        RouteBadge(from = from, to = to, train = journey.trainNumber.trim())
        if (layoutStyle == LayoutStyle.RAIL_PASS) {
            Canvas(modifier = Modifier.fillMaxWidth().height(1.dp)) {
                drawLine(
                    color = Glass.TextMuted.copy(alpha = 0.45f),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                )
            }
        }
        val stripQCode = quotaCode(journey.quota)
        val stripIsTatkal = stripQCode == "TQ" || stripQCode == "PT"
        val stripMetadata = listOf(
            compactDate,
            "${profile.passengers.size + profile.children.size} pax"
        ).filter { it.isNotBlank() }.joinToString(" • ")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassInfoPill(
                text = "${journey.travelClass} • $stripQCode",
                tone = if (stripIsTatkal) Glass.Lightning else Glass.PrimaryVariant,
                icon = if (stripIsTatkal) QbIcons.Lightning else null
            )
            Text(
                text = stripMetadata,
                color = Glass.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isCompactCard && boundSlot != null) {
                GlassInfoPill(
                    text = "T$boundSlot",
                    tone = Glass.Cyan
                )
            }
        }
        if (!isCompactCard) {
        GlassPillRow {
            if (journey.username.isNotBlank()) {
                GlassInfoPill(
                    text = "👤 ${journey.username.trim()}",
                    tone = Glass.Cyan
                )
            }
            // Train, combined Class • Quota and date now live in the
            // boarding-pass strip above (route row + metadata line).
            if (countdownBadgeText != null) {
                GlassInfoPill(
                    text = countdownBadgeText,
                    tone = Glass.Lightning
                )
            }
            if (boundSlot != null) {
                GlassInfoPill(
                    text = "T$boundSlot",
                    tone = Glass.Cyan
                )
            }
            // Passenger count now lives in the strip metadata line.
            if (profile.payment.preferredUpiPackage.isNotBlank()) {
                GlassInfoPill(
                    text = "UPI direct",
                    tone = Glass.Emerald
                )
            }
            val walletBadge = BookingOptions.walletBadgeLabel(
                profile.payment.method,
                profile.payment.eWallet
            )
            if (walletBadge.isNotBlank()) {
                GlassInfoPill(
                    text = walletBadge,
                    tone = Glass.Emerald
                )
            }
        }
        } else if (isCompactCard && countdownBadgeText != null) {
            GlassPillRow {
                GlassInfoPill(
                    text = countdownBadgeText,
                    tone = Glass.Lightning
                )
            }
        }

        // Front actions: secondary Edit pill (left, same onEdit as the
        // card tap) + primary Book Now pill (right, unchanged handler).
        // The ⋮ overflow above keeps Live Trains/Slot/Duplicate/Delete.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassPillButton(
                text = "Edit",
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                primary = false,
                onClick = onEdit,
                modifier = Modifier.weight(1f)
            )
            GlassPillButton(
                text = "Book Now",
                leadingIcon = {
                    Icon(
                        imageVector = QbIcons.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                primary = true,
                onClick = onBook,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showHealthReasons && !health.ready) {
        AlertDialog(
            onDismissRequest = { showHealthReasons = false },
            containerColor = Glass.CanvasElevated,
            shape = ShapeTokens.dialog,
            title = {
                Text(
                    text = "Form Not Ready",
                    color = Glass.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = health.reasons.joinToString("\n• ", prefix = "• "),
                    color = Glass.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showHealthReasons = false }) {
                    Text("Close", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun RouteBadge(from: String, to: String, train: String = "") {
    // Pill token + palette-keyed brushes (master audit UI D1/D5): the old
    // 10dp rect + frozen remember{} left Day mode with night-tinted fills.
    val shape = ShapeTokens.pill
    val bg = remember(Glass.Cyan) { Glass.Cyan.copy(alpha = 0.10f) }
    val border = remember(Glass.Cyan, Glass.Primary) {
        Brush.horizontalGradient(listOf(Glass.Cyan.copy(alpha = 0.45f), Glass.Primary.copy(alpha = 0.30f)))
    }
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, border, shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = from,
            color = Glass.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "──→",
            color = Glass.Cyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = train.ifBlank { "—" },
            color = Glass.Cyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "──→",
            color = Glass.Cyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = to,
            color = Glass.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Exit-IP probe via a configured proxy (ipify), "" on any failure. IO. */
private suspend fun fetchExitIpViaProxy(
    proxy: com.quickbooking.app.data.model.ProxyConfig
): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    var authInstalled = false
    try {
        val url = java.net.URL("https://api.ipify.org?format=json")
        val conn: java.net.HttpURLConnection = if (proxy.isConfigured()) {
            if (proxy.username.isNotBlank()) {
                java.net.Authenticator.setDefault(object : java.net.Authenticator() {
                    override fun getPasswordAuthentication(): java.net.PasswordAuthentication? =
                        if (requestorType == RequestorType.PROXY) {
                            java.net.PasswordAuthentication(
                                proxy.username, proxy.password.toCharArray()
                            )
                        } else null
                })
                authInstalled = true
            }
            val javaProxy = proxy.toJavaProxy() ?: return@withContext ""
            url.openConnection(javaProxy) as java.net.HttpURLConnection
        } else {
            url.openConnection() as java.net.HttpURLConnection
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
        if (authInstalled) runCatching { java.net.Authenticator.setDefault(null) }
    }
}
