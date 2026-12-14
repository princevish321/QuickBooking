package com.quickbooking.app.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.QuickBookingApp
import com.quickbooking.app.data.local.IrctcIdentity
import com.quickbooking.app.data.local.StationRepository
import com.quickbooking.app.data.local.TrainCatalogRepository
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.InstalledUpiApp
import com.quickbooking.app.data.model.InvoiceDetails
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.data.model.Station
import com.quickbooking.app.data.model.TatkalPreWarm
import com.quickbooking.app.data.model.TrainInfo
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.navigation.HeaderClockCluster
import com.quickbooking.app.ui.library.PassengerGroupPickerDialog
import com.quickbooking.app.ui.library.PassengerLibraryPicker
import com.quickbooking.app.ui.theme.AnimatedTabs
import com.quickbooking.app.ui.theme.CollapsibleSection
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassCheckbox
import com.quickbooking.app.ui.theme.GlassDropdown
import com.quickbooking.app.ui.theme.GlassHighlightBadge
import com.quickbooking.app.ui.theme.GlassIconButton
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassRadio
import com.quickbooking.app.ui.theme.GlassSectionTitle
import com.quickbooking.app.ui.theme.GlassTextField
import com.quickbooking.app.ui.theme.GlassTextFieldValue
import com.quickbooking.app.ui.theme.GlassToggleChip
import com.quickbooking.app.ui.theme.GlassVisuals
import com.quickbooking.app.ui.theme.QbIcons
import com.quickbooking.app.ui.theme.ShapeTokens
import com.quickbooking.app.ui.theme.pagerParallaxFor
import com.quickbooking.app.ui.theme.pagerDepthScaleFor
import com.quickbooking.app.ui.theme.pagerAlphaFor
import androidx.compose.ui.graphics.graphicsLayer
import com.quickbooking.app.ui.theme.SpringVisibility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private const val AUTOCOMPLETE_DEBOUNCE_MS = 180L

private val NO_CONCESSION_OPTIONS = listOf("No Concession")

@Composable
private fun InstalledUpiAppSelector(
    installedApps: List<InstalledUpiApp>,
    preferredPackage: String,
    onPreferredPackage: (String) -> Unit
) {
    val options = remember(installedApps) {
        listOf("Ask every time" to "") + installedApps.map { app -> "${app.label} (${app.packageName})" to app.packageName }
    }
    val selectedLabel = remember(options, preferredPackage) {
        options.firstOrNull { it.second == preferredPackage }?.first ?: "Ask every time"
    }
    GlassDropdown(
        label = "Installed UPI app (direct launch)",
        options = remember(options) { options.map { it.first } },
        selected = selectedLabel,
        onSelected = { label ->
            val pkg = options.firstOrNull { it.first == label }?.second.orEmpty()
            onPreferredPackage(pkg)
        },
        pillLabel = false
    )
    if (preferredPackage.isNotBlank()) {
        Text(
            text = "Selected app opens directly on the UPI PIN screen (no chooser).",
            color = Glass.TextMuted,
            fontSize = 11.sp
        )
    }
}

private fun safeStr(s: String?): String = s ?: ""

/**
 * Form-editor text fields: the shared Glass fields plus bring-into-view on
 * focus, so EVERY editor field scrolls above the soft keyboard instead of
 * being covered by it (the definition lives in ui.theme; this screen-local
 * wrapper owns the keyboard behaviour for all form fields).
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun FormGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    placeholder: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    pillLabel: Boolean = false
) {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    GlassTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier
            .bringIntoViewRequester(requester)
            .onFocusChanged { focus ->
                if (focus.isFocused) {
                    scope.launch {
                        delay(120)
                        runCatching { requester.bringIntoView() }
                    }
                }
            },
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        readOnly = readOnly,
        enabled = enabled,
        placeholder = placeholder,
        keyboardOptions = keyboardOptions,
        pillLabel = pillLabel
    )
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun FormGlassTextFieldValue(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    placeholder: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    pillLabel: Boolean = false
) {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    GlassTextFieldValue(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier
            .bringIntoViewRequester(requester)
            .onFocusChanged { focus ->
                if (focus.isFocused) {
                    scope.launch {
                        delay(120)
                        runCatching { requester.bringIntoView() }
                    }
                }
            },
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        readOnly = readOnly,
        enabled = enabled,
        placeholder = placeholder,
        keyboardOptions = keyboardOptions,
        pillLabel = pillLabel
    )
}

/**
 * Booking-window banner text from the shared matrix (TatkalPreWarm.openMinutes /
 * isTatkalWindow, mirrored by BookingCountdown): GN opens 08:00; TQ/PT opens
 * 11:00 only for SL/FC/2S, 10:00 for every other class. Other quotas: no banner.
 */
private fun bookingWindowBannerText(travelClass: String, quota: String): String? {
    val openMinutes = TatkalPreWarm.openMinutes(travelClass, quota)
    val openTime = String.format(Locale.ROOT, "%02d:%02d", openMinutes / 60, openMinutes % 60)
    val qCode = quotaCode(quota)
    return when {
        TatkalPreWarm.isTatkalWindow(travelClass, quota) -> {
            val cls = travelClass.trim().uppercase(Locale.ROOT)
            val quotaName = if (qCode == "PT") "Premium Tatkal" else "Tatkal"
            if (cls in setOf("SL", "FC", "2S")) {
                "Non-AC $quotaName opens $openTime"
            } else {
                "AC $quotaName opens $openTime"
            }
        }
        qCode == "GN" -> "General booking opens $openTime"
        else -> null
    }
}

/** Display-only label for a stored auto-refresh value; the VM keeps the raw value. */
private fun autoRefreshTriggerLabel(raw: String): String =
    when (BookingOptions.normalizeRefreshTime(raw)) {
        "59:56" -> "Trigger at :59:56 (4s before gate open)"
        "59:58" -> "Trigger at :59:58 (2s before gate open)"
        "59:59" -> "Trigger at :59:59 (1s before gate open)"
        "00:00" -> "Trigger at :00:00 (at gate open)"
        else -> "Trigger at :59:57 (3s before gate open)"
    }

private fun autoRefreshTriggerCaption(normalized: String): String =
    when (BookingOptions.normalizeRefreshTime(normalized)) {
        "59:56" -> "Fires the availability click at 59:56 of the minute before the window opens."
        "59:58" -> "Fires the availability click at 59:58 of the minute before the window opens."
        "59:59" -> "Fires the availability click at 59:59 of the minute before the window opens."
        "00:00" -> "Fires the availability click at 00:00 when the window opens."
        else -> "Fires the availability click at 59:57 of the minute before the window opens."
    }

/**
 * LazyColumn item keys visible per editor tab (0=Login, 1=Journey,
 * 2=Passengers, 3=Payment). "errors" is included in every tab iff
 * [hasErrors]. Pure/deterministic: the editor renders only items whose
 * key is in this set for the selected tab.
 */
internal fun visibleItemKeys(tab: Int, hasErrors: Boolean): Set<String> {
    val keys = when (tab) {
        0 -> setOf("form_name", "account")
        1 -> setOf("route_train")
        2 -> setOf("passengers", "children", "gst", "miscellaneous")
        3 -> setOf("payment", "automation")
        else -> emptySet()
    }
    return if (hasErrors) keys + "errors" else keys
}

/** Pager page -> editor tab (pages and tabs share the 0..3 section order). */
internal fun tabForPage(page: Int): Int = page.coerceIn(0, 3)

/** Editor tab -> pager page (pages and tabs share the 0..3 section order). */
internal fun pageForTab(tab: Int): Int = tab.coerceIn(0, 3)

object StationInputCursor {
    fun withCursorAtEnd(text: String): TextFieldValue =
        TextFieldValue(text = text, selection = TextRange(text.length), composition = null)

    fun applySelection(station: Station): TextFieldValue =
        withCursorAtEnd(station.display())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormEditorScreen(
    viewModel: FormEditorViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val identities by viewModel.identities.collectAsState()
    val navEvent by viewModel.navEvent.collectAsState()
    // Deliberately not read in this scope: every consumer reads .value in its own scope so a
    // keystroke only invalidates the affected section instead of the whole screen.
    val state = viewModel.state.collectAsState()
    val container = (LocalContext.current.applicationContext as QuickBookingApp).container
    val stations = container.stations
    val trainCatalog = container.trainCatalog

    var showDatePicker by remember { mutableStateOf(false) }
    val openDatePicker: () -> Unit = remember { { showDatePicker = true } }
    val closeDatePicker: () -> Unit = remember { { showDatePicker = false } }
    val snackbarHostState = remember { SnackbarHostState() }

    // Back = save-then-pop (master audit P1): unsaved edits must not be
    // silently discarded over the pre-persisted bare shell from Create.
    val editorScope = rememberCoroutineScope()
    val saveThenBack: () -> Unit = remember(viewModel, onBack) {
        {
            editorScope.launch {
                if (viewModel.saveForBackNavigation()) onBack()
            }
        }
    }
    BackHandler { saveThenBack() }

    LaunchedEffect(navEvent) {
        val route = navEvent ?: return@LaunchedEffect
        viewModel.consumeNav()
        onNavigate(route)
    }

    ToastEffect(state = state, snackbarHostState = snackbarHostState, viewModel = viewModel)

    GlassAmbientBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { EditorSnackbarHost(hostState = snackbarHostState) },
            topBar = { EditorTopBar(state = state, viewModel = viewModel, onBack = saveThenBack) },
            bottomBar = { EditorBottomBar(state = state, viewModel = viewModel) }
        ) { padding ->
            EditorContent(
                padding = padding,
                state = state,
                identities = identities,
                stations = stations,
                trainCatalog = trainCatalog,
                viewModel = viewModel,
                onPickDate = openDatePicker
            )
        }
    }

    if (showDatePicker) {
        EditorDatePicker(state = state, viewModel = viewModel, onDismiss = closeDatePicker)
    }

    EditorDialogs(state = state, viewModel = viewModel)
}

@Composable
private fun ToastEffect(
    state: State<EditorState>,
    snackbarHostState: SnackbarHostState,
    viewModel: FormEditorViewModel
) {
    val toast by remember(state) { derivedStateOf { state.value.toast } }
    LaunchedEffect(toast) {
        val msg = toast ?: return@LaunchedEffect
        try {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
        } finally {
            viewModel.consumeToast()
        }
    }
}

@Composable
private fun EditorSnackbarHost(hostState: SnackbarHostState) {
    val shape = ShapeTokens.pill
    SnackbarHost(hostState = hostState) { data ->
        Snackbar(
            containerColor = Glass.CanvasVariant,
            contentColor = Glass.Cyan,
            shape = shape,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
        ) {
            Text(data.visuals.message, fontSize = 13.sp, color = Glass.Cyan)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorTopBar(
    state: State<EditorState>,
    viewModel: FormEditorViewModel,
    onBack: () -> Unit
) {
    val profileName by remember(state) { derivedStateOf { state.value.profile.name } }
    val fromCode by remember(state) { derivedStateOf { state.value.profile.journey.fromCode } }
    val toCode by remember(state) { derivedStateOf { state.value.profile.journey.toCode } }
    val isEditMode by remember(state) { derivedStateOf { state.value.isEditMode } }
    val isLoading by remember(state) { derivedStateOf { state.value.isLoading } }

    val routePreview = remember(fromCode, toCode) {
        if (fromCode.isNotBlank() && toCode.isNotBlank()) "${fromCode} → ${toCode}" else null
    }
    val title = remember(profileName, isEditMode) {
        profileName.ifBlank { if (isEditMode) "Edit Form" else "New Form" }
    }
    val subtitle = remember(isEditMode, routePreview) {
        when {
            isEditMode && routePreview != null -> "Saved Form • $routePreview"
            isEditMode -> "Saved Form"
            else -> "New Form"
        }
    }
    val onSaveClick: () -> Unit = remember(viewModel) { { viewModel.save() } }
    val onBackClick = remember(onBack) { onBack }
    val topBarColor = remember { Glass.Canvas.copy(alpha = 0.92f) }

    TopAppBar(
        // Single inset owner: the outer Scaffold applies status-bar
        // padding once (no standalone clock strip); zero ours.
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = topBarColor,
            titleContentColor = Glass.TextPrimary
        ),
        navigationIcon = {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.semantics { contentDescription = "Back" }
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Glass.TextPrimary)
            }
        },
        title = {
            Column {
                Text(
                    text = title,
                    color = Glass.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = Glass.Cyan,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        },
        actions = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeaderClockCluster(showToggle = false)
                TextButton(onClick = onSaveClick, enabled = !isLoading) {
                    Text("Save", color = Glass.Cyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    )
}

@Composable
private fun EditorBottomBar(
    state: State<EditorState>,
    viewModel: FormEditorViewModel
) {
    val isLoading by remember(state) { derivedStateOf { state.value.isLoading } }
    val onBookNow: () -> Unit = remember(viewModel) { { viewModel.startBooking() } }
    val surfaceColor = remember { Glass.GlassTop.copy(alpha = 0.92f) }
    val topHairline = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Glass.Cyan.copy(alpha = 0.45f),
                Glass.Primary.copy(alpha = 0.35f),
                Glass.Cyan.copy(alpha = 0.20f)
            )
        )
    }

    // No navigationBarsPadding here (audit P1-1): outer shell already
    // applies the bottom inset; stacking lifted Book Now a nav-height high.
    Column(modifier = Modifier.background(surfaceColor)) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(topHairline)
        )
        GlassPillButton(
            text = "Book Now",
            enabled = !isLoading,
            primary = true,
            onClick = onBookNow,
            modifier = Modifier
                .fillMaxWidth()
                .clip(ShapeTokens.pill)
                .padding(horizontal = 14.dp, vertical = 7.5.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorContent(
    padding: PaddingValues,
    state: State<EditorState>,
    identities: List<IrctcIdentity>,
    stations: StationRepository,
    trainCatalog: TrainCatalogRepository,
    viewModel: FormEditorViewModel,
    onPickDate: () -> Unit
) {
    val isLoading by remember(state) { derivedStateOf { state.value.isLoading } }

    if (isLoading) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(color = Glass.Cyan)
            Spacer(modifier = Modifier.height(7.5.dp))
            Text("Loading saved form...", color = Glass.TextSecondary, fontSize = 13.sp)
        }
        return
    }

    // One derived state per consumer: a derived state only invalidates its readers when the
    // selected slice actually changes, so editing a passenger does not recompose the route
    // section, and so on.
    val errors by remember(state) { derivedStateOf { state.value.errors } }
    val profileId by remember(state) { derivedStateOf { state.value.profile.id } }
    val formName by remember(state) { derivedStateOf { state.value.profile.name } }
    val username by remember(state) { derivedStateOf { state.value.profile.journey.username } }
    val password by remember(state) { derivedStateOf { state.value.profile.journey.password } }
    val loginManually by remember(state) { derivedStateOf { state.value.profile.journey.loginManually } }
    val journey by remember(state) { derivedStateOf { state.value.profile.journey } }
    val quota by remember(state) { derivedStateOf { state.value.profile.journey.quota } }
    val paymentMode by remember(state) { derivedStateOf { state.value.profile.journey.paymentMode } }
    val passengers by remember(state) { derivedStateOf { state.value.profile.passengers } }
    val children by remember(state) { derivedStateOf { state.value.profile.children } }
    val invoice by remember(state) { derivedStateOf { state.value.profile.invoice } }
    val payment by remember(state) { derivedStateOf { state.value.profile.payment } }
    val masked by remember(state) { derivedStateOf { state.value.masked } }

    val contentPadding = remember { PaddingValues(horizontal = 12.dp, vertical = 6.dp) }
    val itemArrangement = remember { Arrangement.spacedBy(7.5.dp) }
    val hasErrors = errors.isNotEmpty()
    val sectionTabs = remember { listOf("Login", "Journey", "Passengers", "Payment") }
    // One pager page per tab (see visibleItemKeys): page i renders only its
    // own sections. beyondViewportPageCount = 3 keeps every page composed
    // for the pager's lifetime. All field values are VM-backed (the derived
    // slices above), and the only page-local text holders (the station/train
    // autocomplete TextFieldValues — a partial train number under 4 digits
    // never reaches the VM) must not be disposed mid-edit, so no page is
    // ever recycled while this pager is on screen.
    val pagerState = rememberPagerState { 4 }
    var selectedTab by remember { mutableIntStateOf(0) }
    val pagerScope = rememberCoroutineScope()

    // Pager -> tab: swiping updates currentPage (and with it selectedTab).
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            val tab = tabForPage(page)
            if (tab != selectedTab) selectedTab = tab
        }
    }
    // Tab -> pager: selection is set immediately so the indicator responds
    // now; the pager animates after it, and only when the target page is not
    // already current. This handler is the only place that animates, and the
    // snapshotFlow above never animates back — no feedback loop.
    val onSelectTab: (Int) -> Unit = { idx ->
        val tab = tabForPage(idx)
        selectedTab = tab
        if (tab != pagerState.currentPage) {
            pagerScope.launch { pagerState.animateScrollToPage(pageForTab(tab)) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            AnimatedTabs(tabs = sectionTabs, selectedIndex = selectedTab, onSelect = onSelectTab)
        }
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 3,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            val pageKeys = visibleItemKeys(page, hasErrors)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val offset = pagerState.getOffsetDistanceInPages(page)
                        val scale = pagerDepthScaleFor(offset)
                        scaleX = scale
                        scaleY = scale
                        alpha = pagerAlphaFor(offset)
                        translationX = pagerParallaxFor(offset) * size.width
                    }
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(contentPadding),
                verticalArrangement = itemArrangement
            ) {
                if ("errors" in pageKeys) {
                    val errorText = remember(errors) { errors.joinToString("\n") { "• $it" } }
                    GlassBanner(
                        text = errorText,
                        tone = Glass.Error,
                        title = "Check Required Fields"
                    )
                }

                if ("form_name" in pageKeys) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        FormGlassTextField(
                            value = formName,
                            onValueChange = remember(viewModel) { viewModel::setName },
                            label = "Form Name",
                            pillLabel = false
                        )
                    }
                }

                if ("account" in pageKeys) {
                    AccountSection(
                        username = username,
                        password = password,
                        loginManually = loginManually,
                        identities = identities,
                        masked = masked,
                        viewModel = viewModel
                    )
                }

                if ("route_train" in pageKeys) {
                    RouteAndTrainSection(
                        profileId = profileId,
                        journey = journey,
                        stations = stations,
                        trainCatalog = trainCatalog,
                        viewModel = viewModel,
                        onPickDate = onPickDate
                    )
                }

                if ("passengers" in pageKeys) {
                    PassengersSection(passengers = passengers, quota = quota, viewModel = viewModel)
                }

                if ("children" in pageKeys) {
                    ChildDetailsSection(children = children, viewModel = viewModel)
                }

                if ("gst" in pageKeys) {
                    val gstin = invoice.gstin
                    CollapsibleSection(
                        title = "GST Details (Optional)",
                        subtitle = remember(gstin) {
                            gstin.ifBlank { "Tap to add GSTIN / company invoice address" }
                        },
                        initiallyExpanded = gstin.isNotBlank(),
                        resetKey = profileId
                    ) {
                        GstDetailsContent(inv = invoice, viewModel = viewModel)
                    }
                }

                if ("miscellaneous" in pageKeys) {
                    MiscellaneousSection(journey = journey, viewModel = viewModel)
                }

                if ("payment" in pageKeys) {
                    PaymentSection(
                        profileId = profileId,
                        journeyPaymentMode = paymentMode,
                        payment = payment,
                        masked = masked,
                        viewModel = viewModel
                    )
                }

                if ("automation" in pageKeys) {
                    AutomationSection(journey = journey, viewModel = viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorDatePicker(
    state: State<EditorState>,
    viewModel: FormEditorViewModel,
    onDismiss: () -> Unit
) {
    val journeyDate by remember(state) { derivedStateOf { state.value.profile.journey.date } }
    val today = remember { LocalDate.now() }
    val todayUtcMillis = remember(today) {
        today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val initialMillis = Validation.dateToUtcMillis(journeyDate) ?: todayUtcMillis
    val selectableDates = remember(todayUtcMillis) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                utcTimeMillis >= todayUtcMillis
        }
    }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = initialMillis.coerceAtLeast(todayUtcMillis),
        selectableDates = selectableDates
    )
    val onConfirm = remember(viewModel, dateState, onDismiss) {
        {
            dateState.selectedDateMillis?.let { millis ->
                viewModel.setDate(Validation.utcMillisToDateString(millis))
            }
            onDismiss()
        }
    }

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("OK", color = Glass.Cyan, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Glass.TextSecondary)
            }
        }
    ) {
        DatePicker(state = dateState)
    }
}

@Composable
private fun EditorDialogs(
    state: State<EditorState>,
    viewModel: FormEditorViewModel
) {
    val quotaInfoMessage by remember(state) { derivedStateOf { state.value.quotaInfoMessage } }
    val pendingBookingId by remember(state) { derivedStateOf { state.value.pendingBookingId } }
    val tatkalWaitMessage by remember(state) { derivedStateOf { state.value.tatkalWaitMessage } }
    val showAddIdDialog by remember(state) { derivedStateOf { state.value.showAddIdDialog } }
    var newIdUser by remember { mutableStateOf("") }
    var newIdPass by remember { mutableStateOf("") }
    // Clear only once the dialog closes (saved or cancelled), so a failed
    // save keeps the typed credentials on screen for a retry.
    LaunchedEffect(showAddIdDialog) {
        if (!showAddIdDialog) {
            newIdUser = ""
            newIdPass = ""
        }
    }

    quotaInfoMessage?.let { msg ->
        val isBookingConfirm = pendingBookingId != null
        val onDismiss = remember(viewModel) { { viewModel.dismissQuotaInfo() } }
        val onConfirm = remember(viewModel, isBookingConfirm) {
            {
                if (isBookingConfirm) viewModel.confirmQuotaBooking() else viewModel.dismissQuotaInfo()
            }
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Glass.CanvasVariant,
            title = { Text("Info", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(msg, color = Glass.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = onConfirm) {
                    Text("OK", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = if (isBookingConfirm) {
                {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = Glass.TextSecondary)
                    }
                }
            } else null
        )
    }

    tatkalWaitMessage?.let { msg ->
        val onDismiss = remember(viewModel) { { viewModel.dismissTatkalWait() } }
        val onConfirm = remember(viewModel) { { viewModel.confirmTatkalWaitBooking() } }
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Glass.CanvasVariant,
            title = { Text("Please wait", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(msg, color = Glass.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = onConfirm) {
                    Text("Continue", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("Wait", color = Glass.TextSecondary)
                }
            }
        )
    }

    if (showAddIdDialog) {
        val onDismiss = remember(viewModel) { { viewModel.setShowAddIdDialog(false) } }
        val onUserChange = remember { { v: String -> newIdUser = v } }
        val onPassChange = remember { { v: String -> newIdPass = v } }
        val onSave = remember(viewModel) {
            {
                if (newIdUser.isNotBlank()) {
                    viewModel.saveIrctcIdentity(newIdUser, newIdPass)
                }
            }
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Glass.CanvasVariant,
            title = { Text("Save IRCTC ID", color = Glass.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormGlassTextField(
                        value = newIdUser,
                        onValueChange = onUserChange,
                        label = "IRCTC Username",
                        pillLabel = false
                    )
                    FormGlassTextField(
                        value = newIdPass,
                        onValueChange = onPassChange,
                        label = "Password",
                        visualTransformation = GlassVisuals.Dots,
                        pillLabel = false
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onSave) {
                    Text("Save", color = Glass.Cyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = Glass.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun AccountSection(
    username: String,
    password: String,
    loginManually: Boolean,
    identities: List<IrctcIdentity>,
    masked: Boolean,
    viewModel: FormEditorViewModel
) {
    val identityUsernames = remember(identities) { identities.map { it.username } }
    val selectedIdentity = remember(username, identityUsernames) {
        username.takeIf { u -> identityUsernames.any { it == u } }.orEmpty()
    }
    val onAddId = remember(viewModel) { { viewModel.setShowAddIdDialog(true) } }
    val onUsername = remember(viewModel) { viewModel::setUsername }
    val onPassword = remember(viewModel) { viewModel::setPassword }
    val onLoginManually = remember(viewModel) { viewModel::setLoginManually }
    val onShowPassword = remember(viewModel, masked) {
        { show: Boolean -> if (show == masked) viewModel.toggleMasked() }
    }
    val passwordTransformation = remember(masked) {
        if (masked) GlassVisuals.Dots else VisualTransformation.None
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassSectionTitle("IRCTC Login")
            TextButton(onClick = onAddId) {
                Text("+ Save ID", color = Glass.Cyan, fontSize = 12.sp)
            }
        }
        if (identityUsernames.isNotEmpty()) {
            GlassDropdown(
                label = "Saved IRCTC IDs",
                options = identityUsernames,
                selected = selectedIdentity,
                onSelected = onUsername,
                pillLabel = false
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FormGlassTextField(
                value = username,
                onValueChange = onUsername,
                label = "Username",
                modifier = Modifier.weight(1f),
                pillLabel = false
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FormGlassTextField(
                    value = password,
                    onValueChange = onPassword,
                    label = "Password",
                    visualTransformation = passwordTransformation,
                    pillLabel = false
                )
                ShowPasswordPill(checked = !masked, onCheckedChange = onShowPassword)
            }
        }
        GlassCheckbox(
            label = "Login manually",
            checked = loginManually,
            onCheckedChange = onLoginManually
        )
    }
}

@Composable
private fun AutomationSection(
    journey: Journey,
    viewModel: FormEditorViewModel
) {
    val onAutoSubmitCaptcha = remember(viewModel) { viewModel::setAutoSubmitCaptcha }
    val onAutoRefresh = remember(viewModel) { viewModel::setAutoRefreshTime }
    val onLoadHint = remember(viewModel) { { viewModel.setAvailabilityTiming("ON_LOAD") } }
    val hintShape = ShapeTokens.pill
    val dividerColor = remember { Glass.TextMuted.copy(alpha = 0.2f) }
    val timingLabels = remember(journey.travelClass, journey.quota) {
        BookingOptions.AVAILABILITY_TIMINGS.associateWith { timing ->
            BookingOptions.availabilityTimingLabel(timing, journey.travelClass, journey.quota)
        }
    }
    val normalizedRefresh = remember(journey.autoRefreshTime) {
        BookingOptions.normalizeRefreshTime(journey.autoRefreshTime)
    }
    val refreshCaption = remember(normalizedRefresh) { autoRefreshTriggerCaption(normalizedRefresh) }
    val triggerLabelMapper = remember { { raw: String -> autoRefreshTriggerLabel(raw) } }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        GlassSectionTitle("Automation")

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Auto-submit CAPTCHA",
                    color = Glass.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Submits the login CAPTCHA once the entered code stabilises.",
                    color = Glass.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = journey.autoSubmitCaptcha,
                onCheckedChange = onAutoSubmitCaptcha,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = Glass.Primary,
                    checkedThumbColor = Glass.TextPrimary,
                    uncheckedTrackColor = Glass.CanvasElevated,
                    uncheckedThumbColor = Glass.TextMuted
                )
            )
        }

        HorizontalDivider(color = dividerColor)

        Text(
            text = "Availability auto-trigger",
            color = Glass.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        BookingOptions.AVAILABILITY_TIMINGS.forEach { timing ->
            GlassRadio(
                label = timingLabels.getValue(timing),
                selected = journey.availabilityTiming == timing,
                onClick = remember(viewModel, timing) { { viewModel.setAvailabilityTiming(timing) } }
            )
        }

        GlassDropdown(
            label = "Auto refresh time",
            options = BookingOptions.AUTO_REFRESH_TIMES,
            selected = normalizedRefresh,
            onSelected = onAutoRefresh,
            pillLabel = false,
            labelMapper = triggerLabelMapper
        )
        Text(
            text = refreshCaption,
            color = Glass.TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (journey.availabilityTiming == "ON_LOAD") {
            GlassHighlightBadge(
                text = "* Immediate mode (ON_LOAD): AVAILABILITY clicks as soon as the page loads.",
                tone = Glass.Cyan
            )
        } else {
            Text(
                text = "Booking already open? Tap to click AVAILABILITY on page load (ON_LOAD) →",
                color = Glass.Cyan,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(hintShape)
                    .clickable(onClick = onLoadHint)
                    .padding(vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun RouteAndTrainSection(
    profileId: String,
    journey: Journey,
    stations: StationRepository,
    trainCatalog: TrainCatalogRepository,
    viewModel: FormEditorViewModel,
    onPickDate: () -> Unit
) {
    val swapTickState = remember { mutableIntStateOf(0) }
    val catalogTrains by trainCatalog.trains.collectAsState()

    val onSwap: () -> Unit = remember(
        viewModel,
        journey.fromCode,
        journey.fromName,
        journey.toCode,
        journey.toName
    ) {
        {
            val fromCode = journey.fromCode
            val fromName = journey.fromName
            viewModel.setFrom(journey.toCode, journey.toName)
            viewModel.setTo(fromCode, fromName)
            swapTickState.intValue++
        }
    }
    val onFromSelected = remember(viewModel) { { st: Station -> viewModel.setFrom(st.code, st.name) } }
    val onToSelected = remember(viewModel) { { st: Station -> viewModel.setTo(st.code, st.name) } }
    val onDateChange = remember(viewModel) { viewModel::setDate }
    val pickDate = remember(onPickDate) { onPickDate }
    val onClassSelected = remember(viewModel) { viewModel::setClass }
    val onQuotaSelected = remember(viewModel) { viewModel::setQuota }
    val onFareLimit = remember(viewModel) { viewModel::setFareLimit }
    val onTrainPicked = remember(viewModel) {
        { number: String, name: String -> viewModel.setTrain(number, name) }
    }
    val onTrainSearch: () -> Unit = remember(viewModel) { { viewModel.saveAndSearch() } }
    val onBoarding = remember(viewModel) { viewModel::setBoarding }
    val onFallbackAutoSwitch = remember(viewModel) { viewModel::setFallbackAutoSwitch }
    val onBackupClasses = remember(viewModel) { viewModel::setBackupClasses }
    val onBackupTrainNumber: (String) -> Unit = remember(viewModel) {
        { v -> viewModel.setBackupTrain(v) }
    }
    val onBackupTrainName = remember(viewModel, journey.backupTrainNumber) {
        { v: String -> viewModel.setBackupTrain(journey.backupTrainNumber, v) }
    }
    val windowBannerText = remember(journey.travelClass, journey.quota) {
        bookingWindowBannerText(journey.travelClass, journey.quota)
    }
    val optionalPlaceholder: @Composable () -> Unit = { Text("Optional", fontSize = 12.sp) }
    val boardingPlaceholder: @Composable () -> Unit = {
        Text("Optional station code or name", fontSize = 12.sp)
    }
    val fromProfileKey = remember(profileId) { "${profileId}_from" }
    val toProfileKey = remember(profileId) { "${profileId}_to" }
    val trainProfileKey = remember(profileId) { "${profileId}_train" }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassSectionTitle("Journey Details")
            TextButton(onClick = onSwap) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = QbIcons.Swap,
                        contentDescription = null,
                        tint = Glass.Cyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text("Swap", color = Glass.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        StationField(
            profileKey = fromProfileKey,
            swapTick = swapTickState.intValue,
            label = "From",
            code = journey.fromCode,
            displayName = journey.fromName,
            stations = stations,
            onSelect = onFromSelected
        )

        StationField(
            profileKey = toProfileKey,
            swapTick = swapTickState.intValue,
            label = "To",
            code = journey.toCode,
            displayName = journey.toName,
            stations = stations,
            onSelect = onToSelected
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FormGlassTextField(
                value = journey.date,
                onValueChange = onDateChange,
                label = "Date (DD-MM-YYYY)",
                modifier = Modifier.weight(1f),
                pillLabel = false
            )
            GlassIconButton(
                icon = Icons.Default.DateRange,
                contentDescription = "Pick journey date",
                onClick = pickDate,
                tint = Glass.Cyan
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassDropdown(
                label = "Class",
                options = BookingOptions.TRAVEL_CLASSES,
                selected = journey.travelClass,
                onSelected = onClassSelected,
                modifier = Modifier.weight(0.85f),
                pillLabel = false
            )
            GlassDropdown(
                label = "Quota",
                options = BookingOptions.QUOTAS,
                selected = journey.quota,
                onSelected = onQuotaSelected,
                modifier = Modifier.weight(1.45f),
                pillLabel = false
            )
        }

        FormGlassTextField(
            value = if (journey.fareLimit > 0) journey.fareLimit.toString() else "",
            onValueChange = onFareLimit,
            label = "Fare Limit (Per passenger)",
            placeholder = optionalPlaceholder,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            pillLabel = false
        )

        TrainAutocompleteField(
            profileKey = trainProfileKey,
            trainNumber = journey.trainNumber,
            trainName = journey.trainName,
            trainCatalog = trainCatalog,
            catalogSize = catalogTrains.size,
            onPicked = onTrainPicked,
            onSearchClick = onTrainSearch
        )

        FormGlassTextField(
            value = journey.boardingPoint,
            onValueChange = onBoarding,
            label = "Boarding Stn",
            placeholder = boardingPlaceholder,
            pillLabel = false
        )

        if (windowBannerText != null) {
            GlassBanner(
                text = windowBannerText,
                tone = Glass.Warning
            )
        }

        GlassSectionTitle("Backup Train")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ShapeTokens.pill)
                .background(
                    if (journey.fallbackAutoSwitch) Glass.Cyan.copy(alpha = 0.14f)
                    else Glass.Canvas.copy(alpha = 0.35f),
                    ShapeTokens.pill
                )
                .border(
                    1.dp,
                    if (journey.fallbackAutoSwitch) Glass.Cyan.copy(alpha = 0.60f)
                    else Glass.TextMuted.copy(alpha = 0.35f),
                    ShapeTokens.pill
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Auto-switch to backup",
                color = Glass.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = journey.fallbackAutoSwitch,
                onCheckedChange = onFallbackAutoSwitch,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = Glass.Primary,
                    checkedThumbColor = Glass.TextPrimary,
                    uncheckedTrackColor = Glass.CanvasElevated,
                    uncheckedThumbColor = Glass.TextMuted
                )
            )
        }
        FormGlassTextField(
            value = journey.backupTrainNumber,
            onValueChange = onBackupTrainNumber,
            label = "Backup train number",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            pillLabel = false
        )
        FormGlassTextField(
            value = journey.backupTrainName,
            onValueChange = onBackupTrainName,
            label = "Backup train name (optional)",
            pillLabel = false
        )
        FormGlassTextField(
            value = journey.backupClasses,
            onValueChange = onBackupClasses,
            label = "Backup classes",
            placeholder = { Text("3E, SL", fontSize = 12.sp) },
            pillLabel = false
        )
    }
}

@Composable
private fun TrainAutocompleteField(
    profileKey: String,
    trainNumber: String,
    trainName: String,
    trainCatalog: TrainCatalogRepository,
    catalogSize: Int,
    onPicked: (String, String) -> Unit,
    onSearchClick: () -> Unit
) {
    val externalDisplay = remember(profileKey, trainNumber, trainName) {
        when {
            trainNumber.isBlank() -> ""
            trainName.isBlank() -> trainNumber.trim()
            else -> "${trainNumber.trim()} - ${trainName.trim()}"
        }
    }
    var fieldValue by remember(profileKey) {
        mutableStateOf(StationInputCursor.withCursorAtEnd(externalDisplay))
    }
    var expanded by remember(profileKey) { mutableStateOf(false) }
    var forceCursorToEnd by remember(profileKey) { mutableStateOf(false) }
    var isFocused by remember(profileKey) { mutableStateOf(false) }
    var snapOnInitialFocus by remember(profileKey) { mutableStateOf(false) }
    var trainOptions by remember(profileKey) { mutableStateOf<List<TrainInfo>>(emptyList()) }

    LaunchedEffect(snapOnInitialFocus) {
        if (snapOnInitialFocus) {
            delay(350)
            snapOnInitialFocus = false
        }
    }

    LaunchedEffect(profileKey, externalDisplay) {
        val currentNo = fieldValue.text.trim().substringBefore(" - ").trim()
        val targetNo = trainNumber.trim()
        if (externalDisplay.isNotBlank() && currentNo != targetNo) {
            fieldValue = StationInputCursor.withCursorAtEnd(externalDisplay)
            expanded = false
            snapOnInitialFocus = false
            forceCursorToEnd = true
        } else if (externalDisplay.isBlank() && targetNo.isBlank() && fieldValue.text.isNotEmpty()) {
            fieldValue = StationInputCursor.withCursorAtEnd("")
            expanded = false
            snapOnInitialFocus = false
            forceCursorToEnd = true
        }
    }

    LaunchedEffect(forceCursorToEnd, fieldValue.text) {
        if (forceCursorToEnd) {
            val end = fieldValue.text.length
            if (fieldValue.selection != TextRange(end) || fieldValue.composition != null) {
                fieldValue = StationInputCursor.withCursorAtEnd(fieldValue.text)
            }
            forceCursorToEnd = false
        }
    }

    // Debounced lookup off the main thread; the catalog reads a StateFlow snapshot.
    LaunchedEffect(profileKey, fieldValue.text, catalogSize) {
        val query = fieldValue.text.trim()
        if (query.length < 2) {
            trainOptions = emptyList()
            return@LaunchedEffect
        }
        delay(AUTOCOMPLETE_DEBOUNCE_MS)
        trainOptions = withContext(Dispatchers.Default) {
            trainCatalog.search(query, limit = 8)
        }
    }

    val onValueChange = remember(profileKey, externalDisplay, trainNumber, trainCatalog, onPicked) {
        { incoming: TextFieldValue ->
            val isPreFilled = trainNumber.isNotBlank() && incoming.text == externalDisplay && incoming.text.isNotEmpty()
            if (incoming.text == fieldValue.text) {
                if ((snapOnInitialFocus || (!isFocused && isPreFilled)) &&
                    (incoming.selection != TextRange(incoming.text.length) || incoming.composition != null)
                ) {
                    fieldValue = StationInputCursor.withCursorAtEnd(incoming.text)
                    forceCursorToEnd = true
                    snapOnInitialFocus = false
                } else {
                    snapOnInitialFocus = false
                    fieldValue = incoming
                }
            } else {
                snapOnInitialFocus = false
                fieldValue = incoming
                val q = incoming.text.trim()
                expanded = q.length >= 2
                val token = q.substringBefore(" - ").trim()
                val exact = if (token.length >= 4) trainCatalog.find(token) else null
                if (exact != null) {
                    onPicked(exact.number, exact.name)
                } else if (q.isBlank()) {
                    onPicked("", "")
                } else {
                    val digits = token.filter { it.isDigit() }
                    if (digits.length in 4..5) {
                        onPicked(digits, q.substringAfter(" - ", "").trim())
                    } else {
                        onPicked("", "")
                    }
                }
            }
        }
    }
    val onClear = remember(profileKey, onPicked) {
        {
            snapOnInitialFocus = false
            fieldValue = StationInputCursor.withCursorAtEnd("")
            expanded = false
            forceCursorToEnd = true
            onPicked("", "")
        }
    }
    val onFocusChanged = remember(profileKey, trainNumber, externalDisplay) {
        { focusState: FocusState ->
            if (!isFocused && focusState.isFocused) {
                isFocused = true
                if (trainNumber.isNotBlank() && fieldValue.text == externalDisplay && fieldValue.text.isNotEmpty()) {
                    snapOnInitialFocus = true
                    fieldValue = StationInputCursor.withCursorAtEnd(fieldValue.text)
                    forceCursorToEnd = true
                }
            } else if (!focusState.isFocused) {
                isFocused = false
                expanded = false
                snapOnInitialFocus = false
            }
        }
    }
    val onSearch = remember(onSearchClick) {
        {
            expanded = false
            onSearchClick()
        }
    }

    val suggestionShape = ShapeTokens.card
    val suggestionBorder = remember { BorderStroke(1.dp, Glass.Cyan.copy(alpha = 0.35f)) }
    val suggestionBackground = remember { Glass.CanvasVariant }
    val fieldSpacing = remember { Arrangement.spacedBy(4.dp) }
    val trainPlaceholder: @Composable () -> Unit = {
        Text("Search or type number (e.g. 16554)", fontSize = 12.sp)
    }

    Column(verticalArrangement = fieldSpacing) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FormGlassTextFieldValue(
                value = fieldValue,
                onValueChange = onValueChange,
                label = "Train No",
                placeholder = trainPlaceholder,
                trailingIcon = if (fieldValue.text.isNotEmpty()) {
                    {
                        IconButton(onClick = onClear) {
                            Text("✕", color = Glass.TextMuted, fontSize = 13.sp)
                        }
                    }
                } else null,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged(onFocusChanged),
                    pillLabel = false
            )
            GlassIconButton(
                icon = Icons.Default.Search,
                contentDescription = "Search trains",
                onClick = onSearch,
                tint = Glass.Cyan
            )
        }

        if (expanded && trainOptions.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(suggestionShape)
                    .background(suggestionBackground)
                    .border(suggestionBorder, suggestionShape)
                    .padding(vertical = 3.dp)
            ) {
                trainOptions.forEach { train ->
                    key(train.number) {
                        val label = remember(train) { "${train.number} - ${train.name}" }
                        val onPick = remember(train, onPicked) {
                            {
                                snapOnInitialFocus = false
                                fieldValue = StationInputCursor.withCursorAtEnd(label)
                                expanded = false
                                forceCursorToEnd = true
                                onPicked(train.number, train.name)
                            }
                        }
                        Text(
                            text = label,
                            color = Glass.TextPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onPick)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StationField(
    profileKey: String,
    swapTick: Int,
    label: String,
    code: String,
    displayName: String,
    stations: StationRepository,
    onSelect: (Station) -> Unit
) {
    val stationsLoaded by stations.loaded.collectAsState()
    val externalDisplay = remember(profileKey, code, displayName) {
        when {
            code.isBlank() && displayName.isNotBlank() -> displayName
            code.isBlank() -> ""
            displayName.isBlank() -> code
            else -> "$displayName - $code"
        }
    }
    var fieldValue by remember(profileKey) {
        mutableStateOf(StationInputCursor.withCursorAtEnd(externalDisplay))
    }
    var expanded by remember(profileKey) { mutableStateOf(false) }
    var forceCursorToEnd by remember(profileKey) { mutableStateOf(false) }
    var isFocused by remember(profileKey) { mutableStateOf(false) }
    var snapOnInitialFocus by remember(profileKey) { mutableStateOf(false) }
    var stationOptions by remember(profileKey) { mutableStateOf<List<Station>>(emptyList()) }

    LaunchedEffect(snapOnInitialFocus) {
        if (snapOnInitialFocus) {
            delay(350)
            snapOnInitialFocus = false
        }
    }

    LaunchedEffect(swapTick) {
        if (swapTick > 0) {
            expanded = false
            snapOnInitialFocus = false
            fieldValue = StationInputCursor.withCursorAtEnd(externalDisplay)
            forceCursorToEnd = true
        }
    }

    // Only sync when external state changes outside active typing (e.g. form load)
    LaunchedEffect(profileKey, externalDisplay) {
        val currentCode = Validation.extractStationCode(fieldValue.text)
        if (externalDisplay.isNotBlank() && code.isNotBlank() && currentCode != code) {
            expanded = false
            snapOnInitialFocus = false
            fieldValue = StationInputCursor.withCursorAtEnd(externalDisplay)
            forceCursorToEnd = true
        } else if (externalDisplay.isBlank() && code.isBlank() && fieldValue.text.isNotEmpty()) {
            expanded = false
            snapOnInitialFocus = false
            fieldValue = StationInputCursor.withCursorAtEnd("")
            forceCursorToEnd = true
        }
    }

    LaunchedEffect(forceCursorToEnd, fieldValue.text) {
        if (forceCursorToEnd) {
            val end = fieldValue.text.length
            if (fieldValue.selection != TextRange(end) || fieldValue.composition != null) {
                fieldValue = StationInputCursor.withCursorAtEnd(fieldValue.text)
            }
            forceCursorToEnd = false
        }
    }

    // Debounced station lookup: StationRepository.search ranks over a volatile snapshot and is
    // safe to run on a background dispatcher, keeping ~8000-station scans off the main thread.
    // Depends on `stationsLoaded` (not the full list) to avoid copying/comparing ~8000 stations per recomposition.
    LaunchedEffect(profileKey, fieldValue.text, stationsLoaded) {
        val query = fieldValue.text.trim()
        if (query.length < 2) {
            stationOptions = emptyList()
            return@LaunchedEffect
        }
        delay(AUTOCOMPLETE_DEBOUNCE_MS)
        stationOptions = withContext(Dispatchers.Default) {
            stations.search(query, limit = 8)
        }
    }

    val onValueChange = remember(profileKey, code, externalDisplay, stations, onSelect) {
        { incoming: TextFieldValue ->
            val isPreFilled = code.isNotBlank() && incoming.text == externalDisplay && incoming.text.isNotEmpty()
            if (incoming.text == fieldValue.text) {
                if ((snapOnInitialFocus || (!isFocused && isPreFilled)) &&
                    (incoming.selection != TextRange(incoming.text.length) || incoming.composition != null)
                ) {
                    fieldValue = StationInputCursor.withCursorAtEnd(incoming.text)
                    forceCursorToEnd = true
                    snapOnInitialFocus = false
                } else {
                    snapOnInitialFocus = false
                    fieldValue = incoming
                }
            } else {
                snapOnInitialFocus = false
                fieldValue = incoming
                expanded = incoming.text.trim().length >= 2
                val direct = Validation.extractStationCode(incoming.text)
                val exact = if (direct.length in 1..6) stations.find(direct) else null
                if (exact != null) {
                    onSelect(exact)
                } else if (incoming.text.isBlank()) {
                    onSelect(Station())
                } else {
                    onSelect(Station(code = "", name = incoming.text.trim()))
                }
            }
        }
    }
    val onClear = remember(profileKey, onSelect) {
        {
            snapOnInitialFocus = false
            fieldValue = StationInputCursor.withCursorAtEnd("")
            expanded = false
            forceCursorToEnd = true
            onSelect(Station())
        }
    }
    val onFocusChanged = remember(profileKey, code, externalDisplay) {
        { focusState: FocusState ->
            if (!isFocused && focusState.isFocused) {
                isFocused = true
                if (code.isNotBlank() && fieldValue.text == externalDisplay && fieldValue.text.isNotEmpty()) {
                    snapOnInitialFocus = true
                    fieldValue = StationInputCursor.withCursorAtEnd(fieldValue.text)
                    forceCursorToEnd = true
                }
            } else if (!focusState.isFocused) {
                isFocused = false
                expanded = false
                snapOnInitialFocus = false
            }
        }
    }

    val suggestionShape = ShapeTokens.card
    val suggestionBorder = remember { BorderStroke(1.dp, Glass.Cyan.copy(alpha = 0.35f)) }
    val suggestionBackground = remember { Glass.CanvasVariant }
    val fieldSpacing = remember { Arrangement.spacedBy(4.dp) }
    val stationPlaceholder: @Composable () -> Unit = {
        Text("Type code or name – e.g. TNA", fontSize = 12.sp)
    }

    Column(verticalArrangement = fieldSpacing) {
        FormGlassTextFieldValue(
            value = fieldValue,
            onValueChange = onValueChange,
            label = label,
            placeholder = stationPlaceholder,
            trailingIcon = if (fieldValue.text.isNotEmpty()) {
                {
                    IconButton(onClick = onClear) {
                        Text("✕", color = Glass.TextMuted, fontSize = 13.sp)
                    }
                }
            } else null,
            modifier = Modifier.onFocusChanged(onFocusChanged),
            pillLabel = false
        )
        if (expanded && stationOptions.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(suggestionShape)
                    .background(suggestionBackground)
                    .border(suggestionBorder, suggestionShape)
                    .padding(vertical = 3.dp)
            ) {
                stationOptions.forEach { station ->
                    key(station.code) {
                        val display = remember(station) { station.display() }
                        val onPick = remember(station, onSelect) {
                            {
                                val nextVal = StationInputCursor.applySelection(station)
                                snapOnInitialFocus = false
                                fieldValue = nextVal
                                expanded = false
                                forceCursorToEnd = true
                                onSelect(station)
                            }
                        }
                        Text(
                            text = display,
                            color = Glass.TextPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onPick)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowPasswordPill(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(ShapeTokens.pill)
            .background(
                if (checked) Glass.Cyan.copy(alpha = 0.14f)
                else Glass.Canvas.copy(alpha = 0.35f),
                ShapeTokens.pill
            )
            .border(
                1.dp,
                if (checked) Glass.Cyan.copy(alpha = 0.60f)
                else Glass.TextMuted.copy(alpha = 0.35f),
                ShapeTokens.pill
            )
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = Glass.Primary,
                uncheckedColor = Glass.TextMuted,
                checkmarkColor = Glass.TextPrimary
            ),
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = "Show password",
            color = Glass.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Pill action button: small font/padding, softWrap=false with a single-line
 * ellipsis when the label exceeds its width. Touch height stays >= 44dp.
 */
@Composable
private fun EditorPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(ShapeTokens.pill)
            .background(Glass.Canvas.copy(alpha = 0.35f), ShapeTokens.pill)
            .border(1.dp, Glass.Cyan.copy(alpha = 0.45f), ShapeTokens.pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = Glass.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PassengersSection(
    passengers: List<Passenger>,
    quota: String,
    viewModel: FormEditorViewModel
) {
    val onAdd = remember(viewModel) { { viewModel.addPassenger() } }
    val appContext = LocalContext.current.applicationContext
    val library = remember(appContext) {
        (appContext as? QuickBookingApp)?.container?.passengerLibrary
    }
    val groupStore = remember(appContext) {
        (appContext as? QuickBookingApp)?.container?.passengerGroups
    }
    val savedGroups by groupStore?.groups?.collectAsState()
        ?: remember { mutableStateOf(emptyList<com.quickbooking.app.data.model.PassengerGroup>()) }
    var showLibraryPicker by remember { mutableStateOf(false) }
    var showGroupPicker by remember { mutableStateOf(false) }
    val title = remember(passengers.size) {
        "Passenger Details (${passengers.size}/${Validation.MAX_PASSENGERS})"
    }
    val canRemove = passengers.size > 1
    val dividerColor = remember { Glass.TextMuted.copy(alpha = 0.2f) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        GlassSectionTitle(title)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (library != null) {
                EditorPillButton(
                    text = "From Library",
                    onClick = { showLibraryPicker = true },
                    modifier = Modifier.weight(1f)
                )
            }
            if (groupStore != null) {
                EditorPillButton(
                    text = "Groups",
                    onClick = { showGroupPicker = true },
                    modifier = Modifier.weight(1f)
                )
            }
            EditorPillButton(
                text = "+ Passenger",
                onClick = onAdd,
                modifier = Modifier.weight(1f)
            )
        }

        passengers.forEachIndexed { idx, passenger ->
            if (idx > 0) {
                HorizontalDivider(color = dividerColor)
            }
            key(idx) {
                CompactPassengerRow(
                    index = idx,
                    passenger = passenger,
                    quota = quota,
                    canRemove = canRemove,
                    onChange = remember(viewModel, idx) {
                        { updated: Passenger -> viewModel.updatePassenger(idx, updated) }
                    },
                    onRemove = remember(viewModel, idx) { { viewModel.removePassenger(idx) } }
                )
            }
        }
        if (showGroupPicker) {
            PassengerGroupPickerDialog(
                groups = savedGroups,
                onDismiss = { showGroupPicker = false },
                onPick = { group, replace ->
                    viewModel.applyPassengerGroup(group, replace)
                    showGroupPicker = false
                }
            )
        }
        if (showLibraryPicker && library != null) {
            PassengerLibraryPicker(
                library = library,
                onDismiss = { showLibraryPicker = false },
                onPick = { picked ->
                    viewModel.insertMasterPassenger(picked)
                    showLibraryPicker = false
                }
            )
        }
    }
}

@Composable
private fun ChildDetailsSection(
    children: List<Passenger>,
    viewModel: FormEditorViewModel
) {
    val onAdd = remember(viewModel) { { viewModel.addChild() } }
    val title = remember(children.size) {
        "Child Details (${children.size}/${Validation.MAX_CHILDREN})"
    }
    val dividerColor = remember { Glass.TextMuted.copy(alpha = 0.2f) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassSectionTitle(title)
            if (children.size < Validation.MAX_CHILDREN) {
                EditorPillButton(text = "+ Child", onClick = onAdd)
            }
        }
        if (children.isEmpty()) {
            Text(
                text = "Optional: Add child passenger below 5 years (no berth).",
                color = Glass.TextMuted,
                fontSize = 12.sp
            )
        } else {
            children.forEachIndexed { idx, child ->
                if (idx > 0) {
                    HorizontalDivider(color = dividerColor)
                }
                key(idx) {
                    CompactChildRow(
                        index = idx,
                        child = child,
                        onChange = remember(viewModel, idx) {
                            { updated: Passenger -> viewModel.updateChild(idx, updated) }
                        },
                        onRemove = remember(viewModel, idx) { { viewModel.removeChild(idx) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactPassengerRow(
    index: Int,
    passenger: Passenger,
    quota: String,
    canRemove: Boolean,
    onChange: (Passenger) -> Unit,
    onRemove: () -> Unit
) {
    val qCode = remember(quota) { quotaCode(quota) }
    val ageVal = passenger.age ?: 0
    val isSenior = remember(passenger.gender, ageVal) {
        (passenger.gender.equals("Male", ignoreCase = true) && ageVal >= 60) ||
            (passenger.gender.equals("Female", ignoreCase = true) && ageVal >= 45)
    }
    val isHp = qCode == "HP"
    val nationality = remember(passenger.nationality) {
        passenger.nationality.ifBlank { "India" }
    }
    val needsIdCard = remember(passenger.idType, nationality, isHp, passenger.concession) {
        (passenger.idType.isNotBlank() && passenger.idType != "ID Type") ||
            !nationality.equals("India", ignoreCase = true) ||
            (isHp && passenger.concession == "Escort")
    }
    val rowTitle = remember(index) { "Passenger ${index + 1}" }

    val onName = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(name = v)) }
    }
    val onAge = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(age = v.filter { it.isDigit() }.take(3).toIntOrNull())) }
    }
    val onGender = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(gender = v)) }
    }
    val onOptBerth = remember(onChange, passenger) {
        { v: Boolean -> onChange(passenger.copy(optBerth = v)) }
    }
    val onBerth = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(berth = v)) }
    }
    val onMeal = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(meal = v)) }
    }
    val onNationality = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(nationality = v)) }
    }
    val onIdType = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(idType = v)) }
    }
    val onIdNumber = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(idNumber = v)) }
    }
    val onBedRoll = remember(onChange, passenger) {
        { v: Boolean -> onChange(passenger.copy(bedRoll = v)) }
    }
    val onCardNo = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(cardNo = v)) }
    }
    val onCardValidity = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(cardValidity = v)) }
    }
    val onDob = remember(onChange, passenger) {
        { v: String -> onChange(passenger.copy(dob = v)) }
    }

    val concessionOptions = remember(isHp, isSenior) {
        when {
            isHp -> BookingOptions.HP_CONCESSIONS
            isSenior -> BookingOptions.SENIOR_CONCESSIONS
            else -> NO_CONCESSION_OPTIONS
        }
    }
    val concessionSelected = remember(isHp, isSenior, passenger.concession) {
        when {
            isHp -> passenger.concession.ifBlank { BookingOptions.HP_CONCESSIONS.first() }
            isSenior -> passenger.concession.ifBlank { BookingOptions.SENIOR_CONCESSIONS.first() }
            else -> "No Concession"
        }
    }
    val concessionEnabled = isHp || isSenior
    val onConcession = remember(onChange, passenger, concessionEnabled) {
        { v: String ->
            if (concessionEnabled) onChange(passenger.copy(concession = v))
        }
    }
    val idNumberLabel = remember(nationality) {
        if (!nationality.equals("India", ignoreCase = true)) "Passport / ID Number" else "ID Card Number"
    }

    Column(verticalArrangement = remember { Arrangement.spacedBy(4.5.dp) }) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = rowTitle,
                color = Glass.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
            if (canRemove) {
                TextButton(onClick = onRemove) {
                    Text("Remove", color = Glass.Error, fontSize = 11.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FormGlassTextField(
                value = passenger.name,
                onValueChange = onName,
                label = "Name",
                modifier = Modifier.weight(1.55f),
                pillLabel = false
            )
            FormGlassTextField(
                value = passenger.age?.toString().orEmpty(),
                onValueChange = onAge,
                label = "Age",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(0.55f),
                pillLabel = false
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassDropdown(
                label = "Gender",
                options = BookingOptions.GENDERS,
                selected = passenger.gender,
                onSelected = onGender,
                modifier = Modifier.weight(1f),
                pillLabel = false
            )
            GlassToggleChip(
                label = "Opt Berth",
                checked = passenger.optBerth,
                onCheckedChange = onOptBerth,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassDropdown(
                label = "Berth Preference",
                options = BookingOptions.BERTHS,
                selected = passenger.berth,
                onSelected = onBerth,
                modifier = Modifier.weight(1f),
                pillLabel = false
            )
            GlassDropdown(
                label = "Meal",
                options = BookingOptions.MEALS,
                selected = passenger.meal,
                onSelected = onMeal,
                modifier = Modifier.weight(1f),
                pillLabel = false
            )
        }

        // Full-width Concession field so long option labels are never ellipsized.
        GlassDropdown(
            label = "Concession",
            options = concessionOptions,
            selected = concessionSelected,
            onSelected = onConcession,
            enabled = concessionEnabled,
            modifier = Modifier.fillMaxWidth(),
            pillLabel = false
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassDropdown(
                label = "Nationality",
                options = BookingOptions.NATIONALITIES,
                selected = nationality,
                onSelected = onNationality,
                modifier = Modifier.weight(1f),
                pillLabel = false
            )
            GlassDropdown(
                label = "ID Type (Optional)",
                options = BookingOptions.ID_TYPES,
                selected = passenger.idType.ifBlank { BookingOptions.ID_TYPES.first() },
                onSelected = onIdType,
                modifier = Modifier.weight(1f),
                pillLabel = false
            )
        }

        if (needsIdCard) {
            FormGlassTextField(
                value = passenger.idNumber,
                onValueChange = onIdNumber,
                label = idNumberLabel,
                pillLabel = false
            )
        }

        GlassToggleChip(
            label = "Bed Roll",
            checked = passenger.bedRoll,
            onCheckedChange = onBedRoll,
            modifier = Modifier.fillMaxWidth()
        )

        if (isHp) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormGlassTextField(
                    value = safeStr(passenger.cardNo),
                    onValueChange = onCardNo,
                    label = "Card Number",
                    modifier = Modifier.weight(1f),
                    pillLabel = false
                )
                FormGlassTextField(
                    value = safeStr(passenger.cardValidity),
                    onValueChange = onCardValidity,
                    label = "Card Validity",
                    modifier = Modifier.weight(1f),
                    pillLabel = false
                )
            }
            FormGlassTextField(
                value = passenger.dob,
                onValueChange = onDob,
                label = "Date Of Birth (DD-MM-YYYY)",
                pillLabel = false
            )
        }
    }
}

@Composable
private fun CompactChildRow(
    index: Int,
    child: Passenger,
    onChange: (Passenger) -> Unit,
    onRemove: () -> Unit
) {
    val rowTitle = remember(index) { "Child ${index + 1}" }
    val onName = remember(onChange, child) {
        { v: String -> onChange(child.copy(name = v)) }
    }
    val onAge = remember(onChange, child) {
        { v: String -> onChange(child.copy(age = v.filter { it.isDigit() }.take(1).toIntOrNull())) }
    }
    val onGender = remember(onChange, child) {
        { v: String -> onChange(child.copy(gender = v)) }
    }

    Column(verticalArrangement = remember { Arrangement.spacedBy(4.5.dp) }) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(rowTitle, color = Glass.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            TextButton(onClick = onRemove) {
                Text("Remove", color = Glass.Error, fontSize = 11.sp)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FormGlassTextField(
                value = child.name,
                onValueChange = onName,
                label = "Child Name",
                modifier = Modifier.weight(1.4f),
                pillLabel = false
            )
            FormGlassTextField(
                value = child.age?.toString().orEmpty(),
                onValueChange = onAge,
                label = "Age (0-4)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(0.65f),
                pillLabel = false
            )
            GlassDropdown(
                label = "Gender",
                options = BookingOptions.GENDERS,
                selected = child.gender,
                onSelected = onGender,
                modifier = Modifier.weight(0.95f),
                pillLabel = false
            )
        }
    }
}

@Composable
private fun MiscellaneousSection(
    journey: Journey,
    viewModel: FormEditorViewModel
) {
    val onNoFood = remember(viewModel) { viewModel::setNoFood }
    val onAutoUpgradation = remember(viewModel) { viewModel::setAutoUpgradation }
    val onBookOnlyIfConfirmed = remember(viewModel) { viewModel::setBookOnlyIfConfirmed }
    val onAutoRetryOnError = remember(viewModel) { viewModel::setAutoRetryOnError }
    val onInsuranceYes = remember(viewModel) { { viewModel.setTravelInsurance(true) } }
    val onInsuranceNo = remember(viewModel) { { viewModel.setTravelInsurance(false) } }
    val onCoachPreferred = remember(viewModel) { viewModel::setCoachPreferred }
    val onCoachId = remember(viewModel) { viewModel::setCoachId }
    val onMobile = remember(viewModel) { viewModel::setMobile }
    val onAutofillCaptchas = remember(viewModel) { viewModel::setAutofillCaptchas }
    val onPreWarmLogin = remember(viewModel) { viewModel::setPreWarmLogin }
    val onDryRun = remember(viewModel) { viewModel::setDryRun }
    val normalizedChoice = remember(journey.bookingOption) {
        when (journey.bookingOption) {
            "Book only if all berths are in same coach" -> BookingOptions.BOOKING_CHOICES[1]
            "Book, only if 1 Lower Berth is allotted" -> BookingOptions.BOOKING_CHOICES[2]
            "Book, only if 2 Lower Berths are allotted" -> BookingOptions.BOOKING_CHOICES[3]
            else -> journey.bookingOption.takeIf { it in BookingOptions.BOOKING_CHOICES }
                ?: BookingOptions.BOOKING_CHOICES[0]
        }
    }
    val optionalMobilePlaceholder: @Composable () -> Unit = {
        Text("Optional (10 digits)", fontSize = 12.sp)
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        GlassSectionTitle("Miscellaneous")

        GlassCheckbox("No food", journey.noFood, onNoFood)
        GlassCheckbox("Consider Auto upgradation", journey.autoUpgradation, onAutoUpgradation)
        GlassCheckbox(
            "Book only if confirm berths are allotted",
            journey.bookOnlyIfConfirmed,
            onBookOnlyIfConfirmed
        )
        GlassCheckbox(
            "Auto retry on error at passenger page",
            journey.autoRetryOnError,
            onAutoRetryOnError
        )

        GlassSectionTitle("Travel Insurance")
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            GlassRadio(
                label = "Yes",
                selected = journey.travelInsurance,
                onClick = onInsuranceYes
            )
            GlassRadio(
                label = "No",
                selected = !journey.travelInsurance,
                onClick = onInsuranceNo
            )
        }

        GlassSectionTitle("Booking Option")
        BookingOptions.BOOKING_CHOICES.forEach { choice ->
            GlassRadio(
                label = choice,
                selected = normalizedChoice == choice,
                onClick = remember(viewModel, choice) { { viewModel.setBookingOption(choice) } }
            )
        }

        GlassCheckbox("Coach Preferred", journey.coachPreferred, onCoachPreferred)
        SpringVisibility(journey.coachPreferred) {
            FormGlassTextField(journey.coachId, onCoachId, "Coach Id (e.g. B2)", pillLabel = false)
        }

        FormGlassTextField(
            value = journey.mobile,
            onValueChange = onMobile,
            label = "Mobile No",
            placeholder = optionalMobilePlaceholder,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            pillLabel = false
        )

        GlassCheckbox("Autofill Captchas", journey.autofillCaptchas, onAutofillCaptchas)

        GlassSectionTitle("Tatkal Speed & Backup")
        GlassToggleChip("Pre-warm login (Tatkal)", journey.preWarmLogin, onPreWarmLogin)
        GlassToggleChip("Dry-run / Quick Test", journey.dryRun, onDryRun)
    }
}

@Composable
private fun PaymentSection(
    profileId: String,
    journeyPaymentMode: String,
    payment: PaymentDetails,
    masked: Boolean,
    viewModel: FormEditorViewModel
) {
    val context = LocalContext.current
    val installedUpiApps by viewModel.installedUpiApps.collectAsState()
    LaunchedEffect(Unit) {
        viewModel.loadInstalledUpiApps(context)
    }
    val activeMethod = remember(payment.method) {
        BookingOptions.normalizePaymentMethod(payment.method)
    }
    val passengerModeLabel = remember(journeyPaymentMode) {
        if (BookingOptions.normalizePassengerPaymentMode(journeyPaymentMode) ==
            BookingOptions.PASSENGER_PAYMENT_MODES[1]
        ) {
            "Passenger page: BHIM / UPI"
        } else {
            "Passenger page: other payment options"
        }
    }
    val methodGroups = remember {
        listOf(
            "Recommended" to listOf("IRCTC_IPAY", "UPI_VPA"),
            "Cards" to listOf("DEBIT_CARD", "CREDIT_CARD", "MULTIPLE_GATEWAY"),
            "Other" to listOf("NETBANKING", "CASH_CARD", "E_WALLET", "SCAN_AND_PAY", "COD")
        )
    }
    val methodOnClick = remember(viewModel) {
        BookingOptions.PAYMENT_METHODS.associateWith { method ->
            { viewModel.setPaymentMethod(method) }
        }
    }
    val passwordTransformation = remember(masked) {
        if (masked) GlassVisuals.Dots else VisualTransformation.None
    }
    val onFillManually = remember(viewModel) { viewModel::setFillManually }
    val onAutofillOtp = remember(viewModel) { viewModel::setAutofillOtp }
    val onAutofillUpi = remember(viewModel) { viewModel::setAutofillUpi }
    val onAutofillCaptchaPassword = remember(viewModel) { viewModel::setAutofillCaptchaPassword }
    val onStaticPassword = remember(viewModel) { viewModel::setStaticPassword }
    val onDelaySec = remember(viewModel) { viewModel::setDelaySec }
    val onUpiMode = remember(viewModel) { viewModel::setUpiMode }
    val onUpiMethod = remember(viewModel) { viewModel::setUpiMethod }
    val onUpiApp = remember(viewModel) { viewModel::setUpiApp }
    val onPreferredUpiPackage = remember(viewModel) { viewModel::setPreferredUpiPackage }
    val onVpa = remember(viewModel) { viewModel::setVpa }
    val onUpiPin = remember(viewModel) { viewModel::setUpiPin }
    val onBank = remember(viewModel) { viewModel::setBank }
    val onBankingType = remember(viewModel) { viewModel::setBankingType }
    val onCorporateId = remember(viewModel) { viewModel::setCorporateId }
    val onNetBankingUsername = remember(viewModel) { viewModel::setNetBankingUsername }
    val onNetBankingPassword = remember(viewModel) { viewModel::setNetBankingPassword }
    val onEWallet = remember(viewModel) { viewModel::setEWallet }
    val onWalletUsername = remember(viewModel) { viewModel::setWalletUsername }
    val onWalletPassword = remember(viewModel) { viewModel::setWalletPassword }
    val onWalletAutoConfirm = remember(viewModel) { viewModel::setWalletAutoConfirm }
    val onCardGateway = remember(viewModel) { viewModel::setCardGateway }
    val onCardNumber = remember(viewModel) { viewModel::setCardNumber }
    val onNameOnCard = remember(viewModel) { viewModel::setNameOnCard }
    val onExpiryMonth = remember(viewModel) { viewModel::setExpiryMonth }
    val onExpiryYear = remember(viewModel) { viewModel::setExpiryYear }
    val onCvv = remember(viewModel) { viewModel::setCvv }
    val onCardPin = remember(viewModel) { viewModel::setCardPin }

    val selectedUpiMode = remember(payment.upiMode) {
        payment.upiMode.takeIf { it in BookingOptions.UPI_MODES } ?: "Pay using UPI app"
    }
    val selectedUpiMethod = remember(payment.upiMethod) {
        payment.upiMethod.takeIf { it in BookingOptions.UPI_METHODS }
            ?: BookingOptions.UPI_METHODS.first()
    }
    val selectedUpiApp = remember(payment.upiApp) {
        payment.upiApp.takeIf { it in BookingOptions.UPI_APPS }
            ?: BookingOptions.UPI_APPS.first()
    }
    val selectedBank = remember(payment.bank) {
        payment.bank.takeIf { it in BookingOptions.BANKS } ?: BookingOptions.BANKS.first()
    }
    val selectedBankingType = remember(payment.bankingType) {
        payment.bankingType.takeIf { it in BookingOptions.BANKING_TYPES } ?: "Personal"
    }
    val selectedEWallet = remember(payment.eWallet) {
        payment.eWallet.takeIf { it in BookingOptions.E_WALLETS }
            ?: BookingOptions.E_WALLETS.first()
    }
    val selectedCardGateway = remember(payment.cardGateway, payment.cardSegment) {
        val current = payment.cardGateway.ifBlank { payment.cardSegment }
        current.takeIf { it in BookingOptions.CARD_GATEWAYS } ?: BookingOptions.CARD_GATEWAYS.first()
    }
    val mutedDividerColor = remember { Glass.TextMuted.copy(alpha = 0.25f) }
    val selectedDelay = remember(payment.delaySec) {
        safeStr(payment.delaySec).takeIf { it in BookingOptions.DELAY_SECONDS } ?: "No delay"
    }
    val advancedSubtitle = remember(selectedDelay) { "Payment selection time: $selectedDelay" }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        GlassSectionTitle("Payment")
        GlassHighlightBadge(
            text = "Fastest with HDFC Card Static Password",
            tone = Glass.Cyan,
            leadingIcon = {
                Icon(
                    imageVector = QbIcons.Bolt,
                    contentDescription = null,
                    tint = Glass.Cyan,
                    modifier = Modifier.size(13.dp)
                )
            }
        )

        // 1-tap QR Code Pay: one tap selects BHIM/ UPI/ USSD (UPI_VPA) +
        // "Pay using QR" + PhonePe UPI (the reference QR chain), NOT
        // SCAN_AND_PAY / Bharat QR. Legacy saved SCAN_AND_PAY forms still
        // highlight the pill.
        val qrSelected = activeMethod == "SCAN_AND_PAY" ||
            (activeMethod == "UPI_VPA" && payment.upiMode.trim() == "Pay using QR")
        val onQrPayClick = remember(viewModel, payment.upiMethod) {
            {
                viewModel.setPaymentMethod("UPI_VPA")
                viewModel.setUpiMode("Pay using QR")
                if (payment.upiMethod.isBlank()) {
                    viewModel.setUpiMethod("PhonePe UPI")
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ShapeTokens.pill)
                .background(
                    if (qrSelected) Glass.Emerald.copy(alpha = 0.20f)
                    else Glass.Cyan.copy(alpha = 0.14f),
                    ShapeTokens.pill
                )
                .border(
                    1.25.dp,
                    if (qrSelected) Glass.Emerald.copy(alpha = 0.75f)
                    else Glass.Cyan.copy(alpha = 0.60f),
                    ShapeTokens.pill
                )
                .clickable(onClick = onQrPayClick)
                .semantics { contentDescription = "1-Tap QR Code Pay (Scan & Pay)" }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = QbIcons.Bolt,
                contentDescription = null,
                tint = if (qrSelected) Glass.Emerald else Glass.Cyan,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "⚡ 1-Tap QR Code Pay (Scan & Pay)",
                color = Glass.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (qrSelected) {
                Text(
                    text = "QR: ON",
                    color = Glass.Emerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        methodGroups.forEach { (groupTitle, methods) ->
            Text(
                text = groupTitle,
                color = Glass.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp)
            )
            methods.forEach { method ->
                val isSelected = activeMethod == method
                val onMethodClick = methodOnClick.getValue(method)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ShapeTokens.pill)
                        .background(
                            if (isSelected) Glass.Cyan.copy(alpha = 0.14f)
                            else Glass.Canvas.copy(alpha = 0.35f),
                            ShapeTokens.pill
                        )
                        .border(
                            1.dp,
                            if (isSelected) Glass.Cyan.copy(alpha = 0.60f)
                            else Glass.TextMuted.copy(alpha = 0.35f),
                            ShapeTokens.pill
                        )
                        .clickable(onClick = onMethodClick)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RadioButton(
                        selected = isSelected,
                        onClick = onMethodClick,
                        colors = RadioButtonDefaults.colors(
                            selectedColor = Glass.Cyan,
                            unselectedColor = Glass.TextMuted
                        ),
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = BookingOptions.paymentMethodLabel(method),
                        color = if (isSelected) Glass.TextPrimary else Glass.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
        Text(
            text = passengerModeLabel,
            color = Glass.TextMuted,
            fontSize = 11.sp
        )

        GlassCheckbox(
            label = "I will fill payment information manually",
            checked = payment.fillManually,
            onCheckedChange = onFillManually
        )

        GlassCheckbox(
            label = "Autofill OTP",
            checked = payment.autofillOtp,
            onCheckedChange = onAutofillOtp
        )

        // User-consented SMS/Notification OTP + optional UPI App Assist.
        com.quickbooking.app.ui.payment.PaymentAssistPrefs.initFromPrefs(context)
        val assistOnNow by com.quickbooking.app.ui.payment.PaymentAssistPrefs.assistFlow.collectAsState()
        LaunchedEffect(payment.upiPin, assistOnNow) {
            if (assistOnNow) {
                com.quickbooking.app.ui.payment.PaymentAssistPrefs.setUpiPin(
                    context, payment.upiPin
                )
            }
        }
        com.quickbooking.app.ui.payment.PaymentPermissionsSection(
            otpChecked = payment.autofillOtp,
            onOtpCheckedChange = onAutofillOtp,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
        )

        if (!payment.fillManually) {
            HorizontalDivider(color = mutedDividerColor)
            when (activeMethod) {
                "IRCTC_IPAY" -> {
                    Text(
                        text = "IRCTC iPay (Credit Card / Debit Card / UPI)",
                        color = Glass.Cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    GlassDropdown(
                        label = "UPI Payment Mode",
                        options = BookingOptions.UPI_MODES,
                        selected = selectedUpiMode,
                        onSelected = onUpiMode,
                        pillLabel = false
                    )
                    GlassDropdown(
                        label = "Payment Gateway / Method",
                        options = BookingOptions.UPI_METHODS,
                        selected = selectedUpiMethod,
                        onSelected = onUpiMethod,
                        pillLabel = false
                    )
                    if (selectedUpiMode == "Pay using UPI ID") {
                        FormGlassTextField(
                            value = safeStr(payment.vpa),
                            onValueChange = onVpa,
                            label = "UPI ID (VPA)",
                            pillLabel = false
                        )
                    } else if (selectedUpiMode != "Pay using QR") {
                        GlassDropdown(
                            label = "UPI App",
                            options = BookingOptions.UPI_APPS,
                            selected = selectedUpiApp,
                            onSelected = onUpiApp,
                            pillLabel = false
                        )
                        InstalledUpiAppSelector(
                            installedApps = installedUpiApps,
                            preferredPackage = payment.preferredUpiPackage,
                            onPreferredPackage = onPreferredUpiPackage
                        )
                    } else {
                        GlassBanner(
                            text = "Scan & Pay QR mode active — IRCTC iPay QR will open automatically at Stage 6/6.",
                            tone = Glass.Emerald,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    FormGlassTextField(
                        value = safeStr(payment.upiPin),
                        onValueChange = onUpiPin,
                        label = "UPI PIN (for Opt-In UPI Assist)",
                        visualTransformation = passwordTransformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        pillLabel = false
                    )
                    ShowPasswordPill(
                        checked = !masked,
                        onCheckedChange = { viewModel.toggleMasked() }
                    )
                    GlassCheckbox(
                        label = "Autofill UPI payment",
                        checked = payment.autofillUpi,
                        onCheckedChange = onAutofillUpi
                    )
                    CollapsibleSection(
                        title = "Card details (optional)",
                        resetKey = profileId
                    ) {
                        FormGlassTextField(
                            value = payment.cardNumber,
                            onValueChange = onCardNumber,
                            label = "Card Number",
                            visualTransformation = passwordTransformation,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.nameOnCard,
                            onValueChange = onNameOnCard,
                            label = "Name on Card",
                            pillLabel = false
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FormGlassTextField(
                                value = payment.expiryMonth,
                                onValueChange = onExpiryMonth,
                                label = "Exp MM",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                pillLabel = false
                            )
                            FormGlassTextField(
                                value = payment.expiryYear,
                                onValueChange = onExpiryYear,
                                label = "Exp YY/YYYY",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                pillLabel = false
                            )
                            FormGlassTextField(
                                value = payment.cvv,
                                onValueChange = onCvv,
                                label = "CVV",
                                visualTransformation = passwordTransformation,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.8f),
                                pillLabel = false
                            )
                        }
                    }
                    FormGlassTextField(
                        value = payment.staticPassword,
                        onValueChange = onStaticPassword,
                        label = "Static Password (for HDFC Bank)",
                        placeholder = { Text("Leave blank to pay by OTP", fontSize = 12.sp) },
                        visualTransformation = passwordTransformation,
                        pillLabel = false
                    )
                }
                "UPI_VPA" -> {
                    Text("BHIM / UPI / USSD", color = Glass.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    GlassDropdown(
                        label = "UPI Payment Mode",
                        options = BookingOptions.UPI_MODES,
                        selected = selectedUpiMode,
                        onSelected = onUpiMode,
                        pillLabel = false
                    )
                    GlassDropdown(
                        label = "Payment Gateway / Method",
                        options = BookingOptions.UPI_METHODS,
                        selected = selectedUpiMethod,
                        onSelected = onUpiMethod,
                        pillLabel = false
                    )
                    if (selectedUpiMode == "Pay using UPI ID") {
                        FormGlassTextField(
                            value = safeStr(payment.vpa),
                            onValueChange = onVpa,
                            label = "UPI ID (VPA)",
                            pillLabel = false
                        )
                    } else if (selectedUpiMode != "Pay using QR") {
                        GlassDropdown(
                            label = "UPI App",
                            options = BookingOptions.UPI_APPS,
                            selected = selectedUpiApp,
                            onSelected = onUpiApp,
                            pillLabel = false
                        )
                        InstalledUpiAppSelector(
                            installedApps = installedUpiApps,
                            preferredPackage = payment.preferredUpiPackage,
                            onPreferredPackage = onPreferredUpiPackage
                        )
                    }
                    if (selectedUpiMode == "Pay using QR") {
                        GlassBanner(
                            text = "Scan & Pay QR mode active — BHIM/UPI → PhonePe UPI QR will open automatically at Stage 6/6.",
                            tone = Glass.Emerald,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    FormGlassTextField(
                        value = safeStr(payment.upiPin),
                        onValueChange = onUpiPin,
                        label = "UPI PIN (for Opt-In UPI Assist)",
                        visualTransformation = passwordTransformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        pillLabel = false
                    )
                    ShowPasswordPill(
                        checked = !masked,
                        onCheckedChange = { viewModel.toggleMasked() }
                    )
                    GlassCheckbox(
                        label = "Autofill UPI payment",
                        checked = payment.autofillUpi,
                        onCheckedChange = onAutofillUpi
                    )
                }
                "DEBIT_CARD" -> {
                    Text("Debit Card with PIN", color = Glass.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    GlassDropdown(
                        label = "Debit Card Gateway",
                        options = BookingOptions.CARD_GATEWAYS,
                        selected = selectedCardGateway,
                        onSelected = onCardGateway,
                        pillLabel = false
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormGlassTextField(
                            value = payment.cardNumber,
                            onValueChange = onCardNumber,
                            label = "Card Number",
                            visualTransformation = passwordTransformation,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1.2f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.nameOnCard,
                            onValueChange = onNameOnCard,
                            label = "Name on Card",
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormGlassTextField(
                            value = payment.expiryMonth,
                            onValueChange = onExpiryMonth,
                            label = "Exp MM",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.expiryYear,
                            onValueChange = onExpiryYear,
                            label = "Exp YY/YYYY",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.cvv,
                            onValueChange = onCvv,
                            label = "CVV",
                            visualTransformation = passwordTransformation,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.8f),
                            pillLabel = false
                        )
                    }
                    FormGlassTextField(
                        value = safeStr(payment.cardPin),
                        onValueChange = onCardPin,
                        label = "ATM PIN",
                        visualTransformation = passwordTransformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        pillLabel = false
                    )
                    GlassCheckbox(
                        label = "Autofill Captcha & Password",
                        checked = payment.autofillCaptchaPassword,
                        onCheckedChange = onAutofillCaptchaPassword
                    )
                    FormGlassTextField(
                        value = payment.staticPassword,
                        onValueChange = onStaticPassword,
                        label = "Static Password (for HDFC Bank)",
                        placeholder = { Text("Leave blank to pay by OTP", fontSize = 12.sp) },
                        visualTransformation = passwordTransformation,
                        pillLabel = false
                    )
                }
                "NETBANKING" -> {
                    GlassDropdown(
                        label = "Bank",
                        options = BookingOptions.BANKS,
                        selected = selectedBank,
                        onSelected = onBank,
                        pillLabel = false
                    )
                    GlassDropdown(
                        label = "Banking Type",
                        options = BookingOptions.BANKING_TYPES,
                        selected = selectedBankingType,
                        onSelected = onBankingType,
                        pillLabel = false
                    )
                    if (selectedBankingType == "Corporate") {
                        FormGlassTextField(
                            value = safeStr(payment.corporateId),
                            onValueChange = onCorporateId,
                            label = "Corporate Id",
                            pillLabel = false
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormGlassTextField(
                            value = payment.netBankingUsername,
                            onValueChange = onNetBankingUsername,
                            label = "Username",
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.netBankingPassword,
                            onValueChange = onNetBankingPassword,
                            label = "Password",
                            visualTransformation = passwordTransformation,
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                    }
                }
                "CASH_CARD" -> {
                    GlassDropdown(
                        label = "E-Wallet",
                        options = BookingOptions.E_WALLETS,
                        selected = selectedEWallet,
                        onSelected = onEWallet,
                        pillLabel = false
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormGlassTextField(
                            value = safeStr(payment.walletUsername),
                            onValueChange = onWalletUsername,
                            label = "Mobile No / Username",
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = safeStr(payment.walletPassword),
                            onValueChange = onWalletPassword,
                            label = "Password / PIN",
                            visualTransformation = passwordTransformation,
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                    }
                    GlassCheckbox(
                        label = "Auto-confirm wallet payment",
                        checked = payment.walletAutoConfirm,
                        onCheckedChange = onWalletAutoConfirm
                    )
                    GlassCheckbox(
                        label = "Autofill Captcha & Password",
                        checked = payment.autofillCaptchaPassword,
                        onCheckedChange = onAutofillCaptchaPassword
                    )
                }
                "E_WALLET" -> {
                    FormGlassTextField(
                        value = safeStr(payment.walletUsername),
                        onValueChange = onWalletUsername,
                        label = "eWallet Mobile Number",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        pillLabel = false
                    )
                    FormGlassTextField(
                        value = payment.staticPassword,
                        onValueChange = onStaticPassword,
                        label = "IRCTC eWallet Transaction Password",
                        visualTransformation = passwordTransformation,
                        pillLabel = false
                    )
                    GlassCheckbox(
                        label = "Auto-confirm wallet payment",
                        checked = payment.walletAutoConfirm,
                        onCheckedChange = onWalletAutoConfirm
                    )
                }
                "CREDIT_CARD" -> {
                    GlassDropdown(
                        label = "Payment Gateway",
                        options = BookingOptions.CARD_GATEWAYS,
                        selected = selectedCardGateway,
                        onSelected = onCardGateway,
                        pillLabel = false
                    )
                    GlassDropdown(
                        label = "Bank",
                        options = BookingOptions.BANKS,
                        selected = selectedBank,
                        onSelected = onBank,
                        pillLabel = false
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormGlassTextField(
                            value = payment.cardNumber,
                            onValueChange = onCardNumber,
                            label = "Card Number",
                            visualTransformation = passwordTransformation,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1.2f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.nameOnCard,
                            onValueChange = onNameOnCard,
                            label = "Name on Card",
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormGlassTextField(
                            value = payment.expiryMonth,
                            onValueChange = onExpiryMonth,
                            label = "Exp MM",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.expiryYear,
                            onValueChange = onExpiryYear,
                            label = "Exp YY/YYYY",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.cvv,
                            onValueChange = onCvv,
                            label = "CVV",
                            visualTransformation = passwordTransformation,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.8f),
                            pillLabel = false
                        )
                    }
                    FormGlassTextField(
                        value = payment.staticPassword,
                        onValueChange = onStaticPassword,
                        label = "Static Password (for HDFC Bank)",
                        placeholder = { Text("Leave blank to pay by OTP", fontSize = 12.sp) },
                        visualTransformation = passwordTransformation,
                        pillLabel = false
                    )
                    GlassCheckbox(
                        label = "Autofill Captcha & Password",
                        checked = payment.autofillCaptchaPassword,
                        onCheckedChange = onAutofillCaptchaPassword
                    )
                }
                "MULTIPLE_GATEWAY" -> {
                    GlassDropdown(
                        label = "Payment Gateway",
                        options = BookingOptions.CARD_GATEWAYS,
                        selected = selectedCardGateway,
                        onSelected = onCardGateway,
                        pillLabel = false
                    )
                    GlassDropdown(
                        label = "Bank",
                        options = BookingOptions.BANKS,
                        selected = selectedBank,
                        onSelected = onBank,
                        pillLabel = false
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormGlassTextField(
                            value = payment.cardNumber,
                            onValueChange = onCardNumber,
                            label = "Card Number",
                            visualTransformation = passwordTransformation,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1.2f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.nameOnCard,
                            onValueChange = onNameOnCard,
                            label = "Name on Card",
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormGlassTextField(
                            value = payment.expiryMonth,
                            onValueChange = onExpiryMonth,
                            label = "Exp MM",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.expiryYear,
                            onValueChange = onExpiryYear,
                            label = "Exp YY/YYYY",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            pillLabel = false
                        )
                        FormGlassTextField(
                            value = payment.cvv,
                            onValueChange = onCvv,
                            label = "CVV",
                            visualTransformation = passwordTransformation,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.8f),
                            pillLabel = false
                        )
                    }
                    GlassDropdown(
                        label = "UPI App",
                        options = BookingOptions.UPI_APPS,
                        selected = selectedUpiApp,
                        onSelected = onUpiApp,
                        pillLabel = false
                    )
                    InstalledUpiAppSelector(
                        installedApps = installedUpiApps,
                        preferredPackage = payment.preferredUpiPackage,
                        onPreferredPackage = onPreferredUpiPackage
                    )
                    FormGlassTextField(
                        value = safeStr(payment.vpa),
                        onValueChange = onVpa,
                        label = "UPI ID (VPA)",
                        pillLabel = false
                    )
                    FormGlassTextField(
                        value = safeStr(payment.upiPin),
                        onValueChange = onUpiPin,
                        label = "UPI PIN (for Opt-In UPI Assist)",
                        visualTransformation = passwordTransformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        pillLabel = false
                    )
                    ShowPasswordPill(
                        checked = !masked,
                        onCheckedChange = { viewModel.toggleMasked() }
                    )
                    FormGlassTextField(
                        value = payment.staticPassword,
                        onValueChange = onStaticPassword,
                        label = "Static Password (for HDFC Bank)",
                        placeholder = { Text("Leave blank to pay by OTP", fontSize = 12.sp) },
                        visualTransformation = passwordTransformation,
                        pillLabel = false
                    )
                }
                "SCAN_AND_PAY" -> {
                    GlassBanner(
                        text = "Scan & Pay QR mode active — BHIM/UPI → PhonePe UPI QR will open automatically at Stage 6/6. Scan it with any UPI app; no app is opened for you.",
                        tone = Glass.Emerald,
                        modifier = Modifier.fillMaxWidth()
                    )
                    GlassDropdown(
                        label = "Payment Gateway / Method",
                        options = BookingOptions.UPI_METHODS,
                        selected = selectedUpiMethod,
                        onSelected = onUpiMethod,
                        pillLabel = false
                    )
                    GlassDropdown(
                        label = "UPI App (optional)",
                        options = BookingOptions.UPI_APPS,
                        selected = selectedUpiApp,
                        onSelected = onUpiApp,
                        pillLabel = false
                    )
                    FormGlassTextField(
                        value = safeStr(payment.vpa),
                        onValueChange = onVpa,
                        label = "UPI ID (VPA) for collect requests",
                        pillLabel = false
                    )
                }
                "COD" -> {
                    Text(
                        text = "Pay after booking (Pay-on-Delivery / Pay later).",
                        color = Glass.TextSecondary,
                        fontSize = 12.sp
                    )
                    GlassDropdown(
                        label = "POD Provider",
                        options = BookingOptions.POD_PROVIDERS,
                        selected = payment.bank.takeIf { it in BookingOptions.POD_PROVIDERS }
                            ?: BookingOptions.POD_PROVIDERS.first(),
                        onSelected = onBank,
                        pillLabel = false
                    )
                }
            }
        }

        CollapsibleSection(
            title = "Advanced",
            subtitle = advancedSubtitle,
            initiallyExpanded = selectedDelay != "No delay",
            resetKey = profileId
        ) {
            GlassDropdown(
                label = "Payment selection time",
                options = BookingOptions.DELAY_SECONDS,
                selected = selectedDelay,
                onSelected = onDelaySec,
                pillLabel = false
            )
        }

        Text(
            text = "* Your complete payment information is encrypted and secured locally.",
            color = Glass.TextMuted,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun GstDetailsContent(
    inv: InvoiceDetails,
    viewModel: FormEditorViewModel
) {
    FormGlassTextField(inv.gstin, remember(viewModel) { viewModel::setGstin }, "GSTIN", pillLabel = false)
    FormGlassTextField(inv.name, remember(viewModel) { viewModel::setInvoiceName }, "Name", pillLabel = false)
    FormGlassTextField(inv.flatOrBlock, remember(viewModel) { viewModel::setFlatBlock }, "Flat / Door / Block", pillLabel = false)
    FormGlassTextField(inv.streetOrLane, remember(viewModel) { viewModel::setStreetLane }, "Street / Lane", pillLabel = false)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FormGlassTextField(
            value = inv.pin,
            onValueChange = remember(viewModel) { viewModel::setPin },
            label = "PIN",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(0.8f),
            pillLabel = false
        )
        FormGlassTextField(inv.city, remember(viewModel) { viewModel::setCity }, "City", modifier = Modifier.weight(1.2f), pillLabel = false)
    }
    FormGlassTextField(inv.areaOrLocality, remember(viewModel) { viewModel::setAreaLocality }, "Area / Locality", pillLabel = false)
}
