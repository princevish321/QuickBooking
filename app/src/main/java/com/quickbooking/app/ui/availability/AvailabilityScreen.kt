package com.quickbooking.app.ui.availability

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.quickbooking.app.data.model.AlternateQuota
import com.quickbooking.app.data.model.Availability
import com.quickbooking.app.data.model.BackupClassOrder
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.ClassAvailability
import com.quickbooking.app.data.model.RunningDayInfo
import com.quickbooking.app.data.model.RunningDayState
import com.quickbooking.app.data.model.SeatDropPolicy
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.data.model.parseRunningDays
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.remote.AvailabilityCategory
import com.quickbooking.app.data.remote.AvailabilityParser
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.ShapeTokens
import com.quickbooking.app.ui.theme.rememberResponsiveMetrics
import com.quickbooking.app.work.SeatDropWorker
import kotlinx.coroutines.launch
import java.util.Locale

private val DateTabShape = ShapeTokens.pill
private val DayChipShape = ShapeTokens.pill
private val ClassTileShape = ShapeTokens.card

// Pill shape cached top-level; brushes are composable-local (master audit
// UI D1): top-level vals captured the default DARK palette at class-init and
// never followed Day/Night switches. remember(Glass.Cyan, Glass.Primary)
// still avoids per-item allocation within a palette.
private val PillShape = ShapeTokens.pill

@Composable
private fun trainNamePillBrush() = remember(Glass.Cyan, Glass.Primary) {
    Brush.horizontalGradient(
        listOf(Glass.Cyan.copy(alpha = 0.20f), Glass.Primary.copy(alpha = 0.24f))
    )
}

@Composable
private fun selectPillBrush() = remember(Glass.Cyan, Glass.Primary) {
    Brush.horizontalGradient(
        listOf(Glass.Cyan.copy(alpha = 0.28f), Glass.Primary.copy(alpha = 0.30f))
    )
}

/**
 * Scroll target for the horizontal date strip: the selected index clamped
 * into range, so the selected journey date is scrolled into view (centered
 * as far as a [androidx.compose.foundation.lazy.LazyListState] scroll allows
 * without item-size measurement in this pure helper).
 */
internal fun centeredDateIndex(selectedIndex: Int, count: Int): Int {
    if (count <= 0) return 0
    return selectedIndex.coerceIn(0, count - 1)
}

/**
 * Premium Tatkal (PT) eligibility for a class card.
 *
 * PT is offered only in classes SL, 3A, 3E, 2A and CC, and only on passenger
 * trains — never on PASSENGER/MEMU/DEMU/SUBURBAN/LOCAL/METRO/EMU services.
 * Both inputs are normalized (trim + uppercase) before comparing. A null or
 * blank [trainType] means train-type metadata is absent — the common case for
 * [Availability], which carries no train-type field — and is treated as
 * eligible when the class is, so PT availability is discovered by tapping the
 * pill ("PT N/A for this train" when the train offers no PT seats) instead of
 * being hidden up front. Ineligible classes (2S, 1A, EC, FC, …) never show PT.
 */
internal fun isPremiumTatkalEligible(trainType: String?, classCode: String): Boolean {
    val cls = classCode.trim().uppercase(Locale.ROOT)
    if (cls !in setOf("SL", "3A", "3E", "2A", "CC")) return false
    val type = trainType?.trim()?.uppercase(Locale.ROOT).orEmpty()
    if (type.isEmpty()) return true
    return type !in setOf("PASSENGER", "MEMU", "DEMU", "SUBURBAN", "LOCAL", "METRO", "EMU")
}

/**
 * Train-type metadata for [isPremiumTatkalEligible]. [Availability] has no
 * train-type field (the parser carries train number/name, stations, times,
 * running days, classes and allowedQuotas only), so this is null today and PT
 * gating is class-only; if a type field is ever added to the model, return it
 * here and the pill gating picks it up with no other change.
 */
private fun trainTypeOf(train: Availability): String? = null

/**
 * True when a PT check result means "no PT seats" (blank / NOT AVAILABLE /
 * REGRET / NO MORE BOOKING) rather than a bookable AVL/RAC/WL status. WL is a
 * real PT result and is intentionally not treated as unavailable here.
 */
private fun isPtUnavailableStatus(status: String?): Boolean {
    val s = status.orEmpty().trim().uppercase(Locale.ROOT)
    return s.isEmpty() || s.contains("NOT AVAILABLE") || s.contains("REGRET") ||
        s.contains("NO MORE BOOKING")
}

/** Short plain-language quota explanations for the quota-chip long-press info. */
private fun quotaExplanation(code: String): String = when (quotaCode(code)) {
    "PT" -> "Premium Tatkal (PT): Tatkal seats at a premium fare under a limited quota."
    "CURR_AVBL" -> "Current Avbl (CURR_AVBL): seats available after charting / cancellations " +
        "for near-term travel."
    "TQ" -> "Tatkal (TQ): Tatkal quota seats for next-day travel."
    else -> "${quotaCode(code)} quota availability for this class."
}

/**
 * Availability badge tone by status prefix, falling back to the parsed
 * category: AVL/AVAILABLE/CURR = green (Emerald), RAC = amber (Warning),
 * WL composites (GNWL/TQWL/…) = red (Error).
 */
private fun availabilityStatusTone(
    status: String,
    category: AvailabilityCategory
): Color {
    val s = status.trim().uppercase()
    return when {
        // Zero-seat "AVL 0" parses as NOT_AVAILABLE: never paint it green (D10).
        category == AvailabilityCategory.NOT_AVAILABLE -> Glass.Error
        s.startsWith("AVL") || s.startsWith("AVAILABLE") || s.startsWith("CURR") ->
            Glass.Emerald
        s.startsWith("RAC") -> Glass.Amber
        s.contains("WL") -> Glass.Error
        s.contains("RAC") -> Glass.Amber
        category == AvailabilityCategory.AVAILABLE -> Glass.Emerald
        category == AvailabilityCategory.RAC -> Glass.Amber
        category == AvailabilityCategory.WAITLIST -> Glass.Error
        category == AvailabilityCategory.NOT_AVAILABLE -> Glass.Error
        else -> Glass.TextSecondary
    }
}

/** Base id for per-train class-row strip registrations (see registerInnerStrip). */
private const val CLASS_STRIP_ID = "classes"

/**
 * Identity + root-coordinate bounds of a nested horizontal strip (the date
 * strip or a per-train class row). The outer tab pager disables its own touch
 * gestures and registers these rects so a drag that starts inside a strip is
 * left entirely to the strip's LazyRow instead of flipping the tab page.
 */
data class StripRect(val id: String, val rect: Rect)

/**
 * Registers this layout's root-space bounds in [boundsHolder] under [id], and
 * removes them on disposal. The holder is supplied by AppNavHost (Trains page)
 * and read by the pager's pointerInput handler. This registers geometry only —
 * it consumes no pointer input, so taps, clicks and the strip's own LazyRow
 * scrolling are all unaffected.
 */
@Composable
fun Modifier.registerInnerStrip(
    boundsHolder: MutableState<List<StripRect>>,
    id: String
): Modifier {
    DisposableEffect(boundsHolder, id) {
        onDispose {
            boundsHolder.value = boundsHolder.value.filterNot { it.id == id }
        }
    }
    return this.onGloballyPositioned { coordinates ->
        boundsHolder.value = boundsHolder.value.filterNot { it.id == id } +
            StripRect(id, coordinates.boundsInRoot())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvailabilityScreen(
    viewModel: AvailabilityViewModel,
    onBack: () -> Unit,
    // (selection, pickedQuota): pickedQuota is the tapped card's own quota
    // ("PT" for a PT-result card, null = form quota). The full selection —
    // including the train's own segment and fare/status — must round-trip
    // losslessly to the editor (master audit P0 double-write fix).
    onPicked: (SelectedTrain, String?) -> Unit,
    // Root-space bounds of nested horizontal strips, supplied by AppNavHost
    // (Trains page) so the outer tab pager can exclude them from its manual
    // swipe gesture. Null keeps standalone/test call sites source-compatible.
    innerStripBounds: MutableState<List<StripRect>>? = null
) {
    val state by viewModel.state.collectAsState()
    val metrics = rememberResponsiveMetrics()
    val scope = rememberCoroutineScope()
    val weekdayIdx = remember(state.selectedDate) { Validation.weekdayIndex(state.selectedDate) }
    val context = LocalContext.current
    val showSeatDropActions = viewModel.hasSeatDrops
    val dateListState = rememberLazyListState()
        val selectedDateIndex = state.dateTabs.indexOfFirst { it.apiDate == state.selectedDate }
    LaunchedEffect(selectedDateIndex, state.dateTabs.size) {
        if (selectedDateIndex >= 0) {
            dateListState.animateScrollToItem(
                centeredDateIndex(selectedDateIndex, state.dateTabs.size)
            )
        }
    }

    // First pin tap (API 33+) asks for POST_NOTIFICATIONS, then toggles the pin
    // regardless of the answer — denial only means the alert cannot post.
    var pendingPinToggle by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            val pending = pendingPinToggle
            pendingPinToggle = null
            pending?.invoke()
        }
    fun runPinToggleThenNotifyPerm(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingPinToggle = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    GlassAmbientBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    // Outer shell Scaffold is the sole inset owner (shell
                    // change); zero this bar's own insets so the status-bar
                    // strip is not paid twice.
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
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Glass.TextPrimary)
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = "${state.form.from.ifBlank { "?" }} → ${state.form.to.ifBlank { "?" }}",
                                color = Glass.TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${state.selectedDate} • ${quotaCode(state.form.quota)} • ${state.sourceLabel.ifBlank { "Live" }}",
                                color = Glass.Cyan,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.refreshAll() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh live trains", tint = Glass.Emerald)
                        }
                        com.quickbooking.app.navigation.HeaderClockCluster()
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(padding)
                    .then(
                        if (metrics.isExpandedWidth) {
                            // Expanded width: keep the single-column list but
                            // cap + center the content at 680dp (no grid
                            // restructure of the train list).
                            Modifier
                                .fillMaxWidth()
                                .wrapContentWidth(Alignment.CenterHorizontally)
                                .widthIn(max = 680.dp)
                        } else {
                            Modifier.fillMaxWidth()
                        }
                    )
                    .padding(
                        horizontal = metrics.horizontalMargin,
                        vertical = if (metrics.isCompactHeight) 4.dp else 6.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(metrics.cardSpacing)
            ) {
                // One compact 44dp row: -1d / +1d + quota pill. The quota
                // trigger is a plain pill (no OutlinedTextField floating
                // label), so nothing overlaps its border; selecting an item
                // still calls viewModel::updateQuota with the same values.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassPillButton(
                        text = "-1d",
                        onClick = { viewModel.stepDate(-1) },
                        fontSize = 12.sp,
                        horizontalPadding = 10.dp
                    )
                    GlassPillButton(
                        text = "+1d",
                        onClick = { viewModel.stepDate(1) },
                        fontSize = 12.sp,
                        horizontalPadding = 10.dp
                    )
                    CompactQuotaDropdown(
                        options = BookingOptions.QUOTAS,
                        selected = state.form.quota,
                        onSelected = viewModel::updateQuota,
                        modifier = Modifier.weight(1f),
                        controlHeight = metrics.controlHeight
                    )
                }

                LazyRow(
                    state = dateListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (innerStripBounds != null) {
                                Modifier.registerInnerStrip(innerStripBounds, "date")
                            } else {
                                Modifier
                            }
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.dateTabs, key = { it.apiDate }, contentType = { "dateTab" }) { tab ->
                        val selected = tab.apiDate == state.selectedDate
                        DateTab(
                            label = tab.label,
                            selected = selected,
                            onClick = { viewModel.changeDate(tab.apiDate) }
                        )
                    }
                }

                CompactFilterField(
                    value = state.filterQuery,
                    onValueChange = viewModel::setFilterQuery,
                    label = "Filter by train number or name",
                    controlHeight = metrics.controlHeight
                )

                // Network failures render as the dedicated error card below —
                // never banner + empty-state simultaneously (master audit).
                if (state.errorKind == null) {
                    state.message?.let { msg ->
                        GlassBanner(
                            text = msg,
                            tone = if (state.results.isEmpty()) Glass.Error else Glass.Cyan
                        )
                    }
                }

                if (state.loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Glass.Cyan)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Fetching live IRCTC/ConfirmTkt trains...", color = Glass.TextSecondary, fontSize = 13.sp)
                        }
                    }
                } else {
                    // Same-key refresh failure with preserved results: slim
                    // error card above the (still valid) list, with Retry.
                    if (state.errorKind != null && state.filteredResults.isNotEmpty()) {
                        TrainSearchErrorCard(
                            kind = state.errorKind,
                            retryAfterMs = state.errorRetryAfterMs,
                            lastUpdatedEpochMs = state.lastUpdatedEpochMs,
                            onRetry = { viewModel.refreshAll() },
                            compact = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        )
                    }
                    PullToRefreshBox(
                        isRefreshing = state.loading,
                        onRefresh = { viewModel.refreshAll() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                    when {
                        state.errorKind != null && state.filteredResults.isEmpty() -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                TrainSearchErrorCard(
                                    kind = state.errorKind,
                                    retryAfterMs = state.errorRetryAfterMs,
                                    lastUpdatedEpochMs = state.lastUpdatedEpochMs,
                                    onRetry = { viewModel.refreshAll() },
                                    modifier = Modifier.fillMaxWidth(0.9f)
                                )
                            }
                        }
                        state.filteredResults.isEmpty() && state.message == null -> {
                        // Filtered-empty / no-results state (master audit UI
                        // D2): never a silently blank list.
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            GlassCard(modifier = Modifier.fillMaxWidth(0.9f)) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (state.filterQuery.isNotBlank()) {
                                            "No trains match \"${state.filterQuery}\""
                                        } else {
                                            "No trains available for this route and date."
                                        },
                                        color = Glass.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Pull down to refresh live availability.",
                                        color = Glass.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                    if (state.filterQuery.isNotBlank()) {
                                        GlassPillButton(
                                            text = "Clear filter",
                                            onClick = { viewModel.setFilterQuery("") }
                                        )
                                    }
                                }
                            }
                        }
                        }
                        // Validation / missing-profile: the banner above
                        // already explains; no empty-state card duplicate.
                        state.filteredResults.isEmpty() -> Box(modifier = Modifier.fillMaxSize())
                        else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(metrics.cardSpacing),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(
                            state.filteredResults,
                            key = { "${it.trainNumber}_${it.fromCode}_${it.toCode}" },
                            contentType = { "train" }
                        ) { train ->
                            TrainCard(
                                train = train,
                                selectedWeekdayIndex = weekdayIdx,
                                refreshingClassKeys = state.refreshingClassKeys,
                                currentQuota = state.form.quota,
                                altQuotaResults = state.altQuotaResults,
                                altQuotaLoading = state.altQuotaLoading,
                                altQuotaFailed = state.altQuotaFailed,
                                showSeatDropActions = showSeatDropActions,
                                isPinned = { cls -> viewModel.isPinned(train, cls) },
                                onRefresh = { cls -> viewModel.refreshClass(train, cls) },
                                onAlternateQuota = { cls, code ->
                                    viewModel.checkAlternateQuota(train, cls, code)
                                },
                                onTogglePin = { cls ->
                                    val wasPinned = viewModel.isPinned(train, cls)
                                    val toggle = {
                                        viewModel.togglePin(train, cls)
                                        SeatDropWorker.enqueue(context)
                                    }
                                    if (wasPinned) toggle() else runPinToggleThenNotifyPerm(toggle)
                                },
                                onPick = { cls, pickedQuota ->
                                    val sel = viewModel.buildSelection(train, cls)
                                    scope.launch {
                                        val saved = viewModel.saveSelectionToProfile(sel, pickedQuota)
                                        if (!saved) {
                                            // Never fake a successful pick: stay on
                                            // Live Trains and say so (P1 silent
                                            // sync failure fix).
                                            android.widget.Toast.makeText(
                                                context,
                                                "Could not save this train to the form — please try again",
                                                android.widget.Toast.LENGTH_LONG
                                            ).show()
                                            return@launch
                                        }
                                        onPicked(sel, pickedQuota)
                                    }
                                },
                                innerStripBounds = innerStripBounds
                            )
                        }
                    }
                    }
                    }
                }
            }
        }
    }
}
}

/**
 * Dedicated train-search failure card (master audit): shown INSTEAD OF any
 * empty-result state. Copy comes from the single classifier source
 * ([TrainApiErrorClassifier.userMessage]); Retry re-runs the search.
 */
@Composable
private fun TrainSearchErrorCard(
    kind: com.quickbooking.app.data.remote.TrainApiErrorKind?,
    retryAfterMs: Long?,
    lastUpdatedEpochMs: Long?,
    onRetry: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val safeKind = kind ?: com.quickbooking.app.data.remote.TrainApiErrorKind.UNKNOWN
    val title = when (safeKind) {
        com.quickbooking.app.data.remote.TrainApiErrorKind.DNS_FAILURE,
        com.quickbooking.app.data.remote.TrainApiErrorKind.NETWORK_FAILURE -> "Unable to connect"
        com.quickbooking.app.data.remote.TrainApiErrorKind.TIMEOUT -> "Request timed out"
        com.quickbooking.app.data.remote.TrainApiErrorKind.UNAUTHORIZED -> "Access needed"
        com.quickbooking.app.data.remote.TrainApiErrorKind.FORBIDDEN -> "Access denied"
        com.quickbooking.app.data.remote.TrainApiErrorKind.RATE_LIMITED -> "Too many requests"
        com.quickbooking.app.data.remote.TrainApiErrorKind.SERVER_ERROR -> "Service unavailable"
        com.quickbooking.app.data.remote.TrainApiErrorKind.INVALID_RESPONSE -> "Unexpected response"
        else -> "Search failed"
    }
    GlassCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = if (compact) 12.dp else 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                color = Glass.TextPrimary,
                fontSize = if (compact) 13.sp else 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = com.quickbooking.app.data.remote.TrainApiErrorClassifier.userMessage(safeKind),
                color = Glass.TextSecondary,
                fontSize = if (compact) 11.5.sp else 12.5.sp,
                textAlign = TextAlign.Center
            )
            if (safeKind == com.quickbooking.app.data.remote.TrainApiErrorKind.RATE_LIMITED &&
                retryAfterMs != null && retryAfterMs > 0L
            ) {
                Text(
                    text = "Server asks to wait ~${(retryAfterMs + 999L) / 1000L}s before retrying.",
                    color = Glass.TextMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
            if (lastUpdatedEpochMs != null) {
                Text(
                    text = "Last successful update: " +
                        java.text.DateFormat.getTimeInstance(java.text.DateFormat.MEDIUM)
                            .format(java.util.Date(lastUpdatedEpochMs)),
                    color = Glass.TextMuted,
                    fontSize = 10.5.sp,
                    textAlign = TextAlign.Center
                )
            }
            GlassPillButton(text = "Retry", onClick = onRetry)
        }
    }
}

/**
 * Compact quota pill: single-line "Quota: <selected> ▾" trigger with no
 * floating-label overlap. Menu items and the onSelected callback are exactly
 * the previous GlassDropdown behaviour (same options, same values). Height
 * comes from `ResponsiveMetrics.controlHeight` (44dp at standard width).
 */
@Composable
private fun CompactQuotaDropdown(
    options: List<String>,
    selected: String,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    controlHeight: Dp = 44.dp
) {
    var expanded by remember(options, selected) { mutableStateOf(false) }
    val shown = selected.ifBlank { options.firstOrNull().orEmpty() }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(controlHeight)
                .clip(PillShape)
                .background(Glass.Canvas.copy(alpha = 0.45f), PillShape)
                .border(1.dp, Glass.GlassStroke, PillShape)
                .semantics { contentDescription = "Quota: $shown" }
                .clickable { expanded = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Quota: $shown",
                color = Glass.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = "Change quota",
                tint = Glass.Cyan,
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Glass.CanvasElevated
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option,
                            color = if (option == selected) Glass.Cyan else Glass.TextPrimary,
                            fontSize = 13.sp
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelected(option)
                    }
                )
            }
        }
    }
}

/**
 * Compact single-line filter pill replacing the taller outlined field.
 * Same value/onValueChange wiring; the label shows as the placeholder and as
 * the accessibility description. Height comes from
 * `ResponsiveMetrics.controlHeight` (44dp at standard width).
 */
@Composable
private fun CompactFilterField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    controlHeight: Dp = 44.dp
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(controlHeight)
            .clip(PillShape)
            .background(Glass.Canvas.copy(alpha = 0.45f), PillShape)
            .border(1.dp, Glass.GlassStroke, PillShape)
            .semantics { contentDescription = label }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            cursorBrush = SolidColor(Glass.Cyan),
            textStyle = TextStyle(color = Glass.TextPrimary, fontSize = 13.sp),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = label,
                            color = Glass.TextMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        )
    }
}

@Composable
private fun DateTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) Glass.Cyan.copy(alpha = 0.18f) else Glass.Canvas.copy(alpha = 0.45f)
    val borderColor = if (selected) Glass.Cyan.copy(alpha = 0.85f) else Glass.GlassStroke
    val textColor = if (selected) Glass.Cyan else Glass.TextSecondary
    Box(
        modifier = Modifier
            .clip(DateTabShape)
            .background(bg)
            .border(width = if (selected) 1.5.dp else 1.dp, color = borderColor, shape = DateTabShape)
            .heightIn(min = 42.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TrainCard(
    train: Availability,
    selectedWeekdayIndex: Int,
    refreshingClassKeys: Set<String>,
    currentQuota: String = "",
    altQuotaResults: Map<String, ClassAvailability> = emptyMap(),
    altQuotaLoading: Set<String> = emptySet(),
    altQuotaFailed: Set<String> = emptySet(),
    showSeatDropActions: Boolean = false,
    isPinned: (ClassAvailability) -> Boolean = { false },
    onRefresh: (ClassAvailability) -> Unit,
    onAlternateQuota: (ClassAvailability, String) -> Unit = { _, _ -> },
    onTogglePin: (ClassAvailability) -> Unit = {},
    onPick: (ClassAvailability, String?) -> Unit,
    // Optional strip-bounds holder forwarded from AvailabilityScreen so every
    // visible class row can register its own root-space bounds with the pager.
    innerStripBounds: MutableState<List<StripRect>>? = null
) {
    // CURR_AVBL pill removed: current-availability checks are no longer
    // fetched or rendered on class cards (PT-on-demand below is unaffected).
    val altSuggestions = remember(currentQuota) {
        AlternateQuota.suggestions(currentQuota).filter { quotaCode(it) != "CURR_AVBL" }
    }
    val trainType = trainTypeOf(train)
    val running = remember(train.runningDays, selectedWeekdayIndex) {
        parseRunningDays(train.runningDays, selectedWeekdayIndex)
    }
    // Compact timing line "07:15 LNL → 09:55 CSMT • 2h 40m" built only from
    // existing fields; blank segments (and their separators) are omitted.
    val hasTiming = listOf(
        train.departureTime, train.fromCode, train.arrivalTime, train.toCode, train.duration
    ).any { it.isNotBlank() }
    val timingText = remember(
        train.fromCode, train.departureTime, train.toCode, train.arrivalTime, train.duration
    ) {
        val dep = train.departureTime.trim()
        val from = train.fromCode.trim()
        val arr = train.arrivalTime.trim()
        val to = train.toCode.trim()
        val dur = train.duration.trim()
        val hasLeft = dep.isNotEmpty() || from.isNotEmpty()
        val hasRight = arr.isNotEmpty() || to.isNotEmpty()
        buildAnnotatedString {
            if (dep.isNotEmpty()) {
                withStyle(SpanStyle(color = Glass.TextPrimary, fontWeight = FontWeight.Bold)) {
                    append(dep)
                }
            }
            if (from.isNotEmpty()) {
                if (dep.isNotEmpty()) append(" ")
                withStyle(SpanStyle(color = Glass.Cyan, fontWeight = FontWeight.SemiBold)) {
                    append(train.fromCode)
                }
            }
            if (hasLeft && hasRight) {
                withStyle(SpanStyle(color = Glass.Emerald, fontWeight = FontWeight.SemiBold)) {
                    append(" → ")
                }
            }
            if (arr.isNotEmpty()) {
                withStyle(SpanStyle(color = Glass.TextPrimary, fontWeight = FontWeight.Bold)) {
                    append(arr)
                }
            }
            if (to.isNotEmpty()) {
                if (arr.isNotEmpty()) append(" ")
                withStyle(SpanStyle(color = Glass.Cyan, fontWeight = FontWeight.SemiBold)) {
                    append(train.toCode)
                }
            }
            if (dur.isNotEmpty() && (hasLeft || hasRight)) {
                withStyle(SpanStyle(color = Glass.Emerald, fontWeight = FontWeight.SemiBold)) {
                    append(" • $dur")
                }
            } else if (dur.isNotEmpty()) {
                withStyle(SpanStyle(color = Glass.Emerald, fontWeight = FontWeight.SemiBold)) {
                    append(dur)
                }
            }
        }
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        // Single-block header: train badge left, running-day chips right on
        // the same line (badge ellipsizes instead of pushing chips off).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .clip(PillShape)
                        .background(trainNamePillBrush(), PillShape)
                        .border(1.dp, Glass.Cyan.copy(alpha = 0.45f), PillShape)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${train.trainNumber} • ${train.trainName}",
                        color = Glass.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                running.forEach { day -> RunningDayChip(day) }
            }
        }

        // Compact timing line below the name/days row (plain text, no second
        // pill-box); omitted entirely when every timing field is blank.
        if (hasTiming) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentWidth(Alignment.Start)
                    .padding(start = 2.dp)
            ) {
                Text(
                    text = timingText,
                    color = Glass.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (train.classes.isEmpty()) {
            Text("No bookable classes listed", color = Glass.TextMuted, fontSize = 12.sp)
        } else {
            val classRowState = rememberLazyListState()
            LazyRow(
                state = classRowState,
                modifier = Modifier.then(
                    if (innerStripBounds != null) {
                        // One id per train so all visible class rows can be
                        // registered at once; each removes itself on disposal.
                        Modifier.registerInnerStrip(
                            innerStripBounds,
                            "$CLASS_STRIP_ID/${train.trainNumber}_${train.fromCode}_${train.toCode}"
                        )
                    } else {
                        Modifier
                    }
                ),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(train.classes, key = { it.travelClass }, contentType = { "class" }) { cls ->
                    val baseKey = availabilityClassKey(train, cls)
                    val ptResult = altQuotaResults["$baseKey|PT"]
                    ClassTile(
                        modifier = Modifier.fillParentMaxHeight(),
                        cls = cls,
                        refreshing = baseKey in refreshingClassKeys,
                        onRefresh = { onRefresh(cls) },
                        // Select on a card with a live PT result saves that PT
                        // status/fare with Quota=PT; otherwise the main class
                        // result with the form quota (pickedQuota = null).
                        onSelect = {
                            val pt = ptResult
                            if (pt != null && !isPtUnavailableStatus(pt.status)) {
                                onPick(pt, "PT")
                            } else {
                                onPick(cls, null)
                            }
                        },
                        altQuotaBaseKey = baseKey,
                        trainType = trainType,
                        altSuggestions = altSuggestions,
                        altQuotaResults = altQuotaResults,
                        altQuotaLoading = altQuotaLoading,
                        altQuotaFailed = altQuotaFailed,
                        onAlternateQuota = { code -> onAlternateQuota(cls, code) },
                        showPin = showSeatDropActions,
                        pinned = showSeatDropActions && isPinned(cls),
                        onTogglePin = { onTogglePin(cls) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RunningDayChip(day: RunningDayInfo) {
    val color = when {
        day.state == RunningDayState.RUNS && day.selected -> Glass.Cyan
        day.state == RunningDayState.RUNS -> Glass.Emerald
        else -> Glass.TextMuted.copy(alpha = 0.45f)
    }
    val bg = color.copy(alpha = if (day.selected) 0.22f else 0.10f)
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(DayChipShape)
            .background(bg)
            .border(1.dp, color.copy(alpha = 0.65f), DayChipShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = day.letter.toString(),
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ClassTile(
    modifier: Modifier = Modifier,
    cls: ClassAvailability,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onSelect: () -> Unit,
    altQuotaBaseKey: String = "",
    trainType: String? = null,
    altSuggestions: List<String> = emptyList(),
    altQuotaResults: Map<String, ClassAvailability> = emptyMap(),
    altQuotaLoading: Set<String> = emptySet(),
    altQuotaFailed: Set<String> = emptySet(),
    onAlternateQuota: (String) -> Unit = {},
    showPin: Boolean = false,
    pinned: Boolean = false,
    onTogglePin: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val parsed = remember(cls.status) { AvailabilityParser.parse(cls.status, cls.status) }
    val pinnable = remember(cls.status) { SeatDropPolicy.isPinnable(cls.status) }
    val unavailable = remember(cls.status) { BackupClassOrder.isUnavailableStatus(cls.status) }
    // PT pill is class-gated: never render Premium Tatkal on ineligible
    // classes (2S, 1A, EC, FC, ...); other alt quotas keep existing behavior.
    val eligibleAltSuggestions = altSuggestions.filter { code ->
        quotaCode(code) != "PT" || isPremiumTatkalEligible(trainType, cls.travelClass)
    }
    val showAltRow = eligibleAltSuggestions.isNotEmpty() && (pinnable || unavailable)
    val showPinRow = showPin && pinnable
    val tone = availabilityStatusTone(cls.status, parsed.category)
    val isAvailableOrWl = parsed.category != AvailabilityCategory.NOT_AVAILABLE
    val borderColor = tone.copy(alpha = if (isAvailableOrWl) 0.65f else 0.35f)
    val bg = Glass.Canvas.copy(alpha = 0.55f)
    // Tactile press for the custom Select pill + Watch pin below (plain Boxes,
    // not GlassPillButton): shared 0.96 settle on the MediumBouncy press
    // spring, one interaction source per pill.
    val selectInteractionSource = remember { MutableInteractionSource() }
    val selectPressed by selectInteractionSource.collectIsPressedAsState()
    val selectPressScale by animateFloatAsState(
        targetValue = if (selectPressed) ShapeTokens.PressScale else 1f,
        animationSpec = ShapeTokens.pressSpring,
        label = "ClassTileSelectPressScale"
    )
    val pinInteractionSource = remember { MutableInteractionSource() }
    val pinPressed by pinInteractionSource.collectIsPressedAsState()
    val pinPressScale by animateFloatAsState(
        targetValue = if (pinPressed) ShapeTokens.PressScale else 1f,
        animationSpec = ShapeTokens.pressSpring,
        label = "ClassTilePinPressScale"
    )

    Column(
        modifier = modifier
            .width(144.dp)
            .clip(ClassTileShape)
            .background(bg)
            .border(1.dp, borderColor, ClassTileShape)
            // Every card tap forces a fresh fetchAvailability call for this class.
            .clickable(enabled = !refreshing, onClick = onRefresh)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(cls.travelClass, color = Glass.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (cls.fare.isNotBlank()) {
                Text(cls.fare, color = Glass.TextSecondary, fontSize = 11.sp)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(PillShape)
                    .background(tone.copy(alpha = 0.16f), PillShape)
                    .border(1.dp, tone.copy(alpha = 0.60f), PillShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = cls.status.ifBlank { "Check" },
                    color = tone,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible
                )
            }
            // Chance/prediction inline with the status pill (tight, ellipsized).
            if (cls.prediction.isNotBlank()) {
                Text(
                    text = cls.prediction,
                    color = Glass.TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    color = Glass.Cyan,
                    strokeWidth = 1.5.dp
                )
            }
        }
        if (showAltRow) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                eligibleAltSuggestions.forEach { code ->
                    val altKey = altQuotaBaseKey + "|" + quotaCode(code)
                    val altLoading = altKey in altQuotaLoading
                    val altResult = altQuotaResults[altKey]
                    val altFailed = altResult == null && !altLoading && altKey in altQuotaFailed
                    AltQuotaPill(
                        quota = code,
                        result = altResult,
                        loading = altLoading,
                        failed = altFailed,
                        onClick = {
                            if (altResult != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            onAlternateQuota(code)
                        }
                    )
                }
            }
        }
        // Equalizes cards in the row (fillParentMaxHeight) so the unified
        // bottom action row below always sits at the card bottom.
        Spacer(modifier = Modifier.weight(1f))
        if (showPinRow || !refreshing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (showPinRow) {
                    val pinDescription =
                        if (pinned) "Stop watching ${cls.travelClass} seats" else "Watch ${cls.travelClass} seats"
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(PillShape)
                                .background(
                                    if (pinned) Glass.Cyan.copy(alpha = 0.22f)
                                    else Glass.Canvas.copy(alpha = 0.35f),
                                    PillShape
                                )
                                .border(
                                    1.dp,
                                    if (pinned) Glass.Cyan.copy(alpha = 0.70f) else Glass.GlassStroke,
                                    PillShape
                                )
                                .graphicsLayer {
                                    scaleX = pinPressScale
                                    scaleY = pinPressScale
                                }
                                .semantics { contentDescription = pinDescription }
                                .clickable(interactionSource = pinInteractionSource, indication = null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onTogglePin()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Notifications,
                                contentDescription = pinDescription,
                                tint = if (pinned) Glass.Cyan else Glass.TextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = if (pinned) "Watching" else "Watch",
                            color = if (pinned) Glass.Cyan else Glass.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = if (pinned) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
                if (!refreshing) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(PillShape)
                            .background(selectPillBrush(), PillShape)
                            .border(1.25.dp, Glass.Cyan.copy(alpha = 0.60f), PillShape)
                            .graphicsLayer {
                                scaleX = selectPressScale
                                scaleY = selectPressScale
                            }
                            .clickable(interactionSource = selectInteractionSource, indication = null, onClick = onSelect)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Select",
                            color = Glass.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * One alternate-quota pill (PT; the CURR_AVBL pill was removed) under a class
 * tile. Before a check it acts as the "check this quota" button; afterwards it
 * shows that quota's own live status + fare (+ chance/prediction when present),
 * tinted by its availability category (AVAILABLE = emerald). Tapping a result
 * re-checks it. A PT check with no seats or on error shows the amber/red
 * "PT N/A for this train" badge instead of going blank. The main class result
 * above is never replaced by this add-on state.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AltQuotaPill(
    quota: String,
    result: ClassAvailability?,
    loading: Boolean,
    failed: Boolean,
    onClick: () -> Unit
) {
    val code = quotaCode(quota)
    var showExplanation by remember(quota) { mutableStateOf(false) }
    val resultCategory = remember(result?.status) {
        result?.let { AvailabilityParser.parse(it.status, it.status).category }
    }
    // PT with no seats (live NOT AVAILABLE/blank status, or a failed/empty
    // check) renders the "PT N/A for this train" badge (amber/red) instead of
    // appearing blank; a real AVL/RAC/WL result keeps its status tone below.
    val ptNoSeats = code == "PT" && result != null && isPtUnavailableStatus(result.status)
    val tone = when {
        ptNoSeats -> Glass.Error
        result == null && failed && code == "PT" -> Glass.Amber
        result == null -> Glass.Cyan
        else -> availabilityStatusTone(
            result.status,
            resultCategory ?: AvailabilityCategory.UNKNOWN
        )
    }
    val text = when {
        loading -> "$code · Checking…"
        result != null && ptNoSeats -> "PT N/A for this train"
        result != null -> listOf(
            code,
            result.status.ifBlank { "Check" },
            result.fare.trim(),
            result.prediction.trim()
        ).filter { it.isNotBlank() }.joinToString(" · ")
        failed && code == "PT" -> "PT N/A for this train"
        failed -> "$code · Couldn't check"
        else -> "${AlternateQuota.label(code)} • $code"
    }
    val description = when {
        loading -> "Checking $code availability"
        result != null && ptNoSeats -> "Premium Tatkal not available for this train. Tap to retry"
        result != null -> listOf(
            "$code availability: ${result.status.ifBlank { "Check" }}",
            result.fare.trim().takeIf { it.isNotBlank() }?.let { "fare $it" },
            result.prediction.trim().takeIf { it.isNotBlank() }
        ).filterNotNull().joinToString(", ")
        failed && code == "PT" -> "Premium Tatkal not available for this train. Tap to retry"
        failed -> "Couldn't check $code availability. Tap to retry"
        else -> "Check $code availability"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 22.dp)
                .clip(PillShape)
                .background(
                    tone.copy(alpha = if (resultCategory == AvailabilityCategory.AVAILABLE) 0.20f else 0.10f),
                    PillShape
                )
                .border(1.dp, tone.copy(alpha = 0.55f), PillShape)
                .semantics { contentDescription = description }
                .combinedClickable(
                    enabled = !loading,
                    onClick = onClick,
                    onLongClick = { showExplanation = !showExplanation }
                )
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    color = tone,
                    strokeWidth = 1.5.dp
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = text,
                color = tone,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showExplanation) {
            Text(
                text = quotaExplanation(code),
                color = Glass.TextMuted,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp)
            )
        }
    }
}
