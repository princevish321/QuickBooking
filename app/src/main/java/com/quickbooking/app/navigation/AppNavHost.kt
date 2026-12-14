package com.quickbooking.app.navigation

import android.net.Uri
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.quickbooking.app.AppContainer
import com.quickbooking.app.QuickBookingApp
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.ui.availability.AvailabilityScreen
import com.quickbooking.app.ui.availability.AvailabilityViewModel
import com.quickbooking.app.ui.availability.StripRect
import com.quickbooking.app.ui.backup.BackupScreen
import com.quickbooking.app.ui.backup.BackupViewModel
import com.quickbooking.app.ui.home.FormsListScreen
import com.quickbooking.app.ui.home.HomeScreen
import com.quickbooking.app.ui.home.HomeViewModel
import com.quickbooking.app.ui.library.PassengerLibraryScreen
import com.quickbooking.app.ui.library.PassengerLibraryViewModel
import com.quickbooking.app.ui.slots.SlotLabelPrefs
import com.quickbooking.app.ui.slots.SlotQrPayPrefs
import com.quickbooking.app.ui.slots.SlotLaunch
import com.quickbooking.app.ui.slots.SlotsOverviewScreen
import com.quickbooking.app.ui.profile.FormEditorScreen
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.pagerParallaxFor
import com.quickbooking.app.ui.theme.pagerDepthScaleFor
import com.quickbooking.app.ui.theme.pagerAlphaFor
import androidx.compose.ui.graphics.graphicsLayer
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassDark
import com.quickbooking.app.ui.theme.GlassLight
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.LayoutPrefs
import com.quickbooking.app.ui.theme.QuickBookingTheme
import com.quickbooking.app.ui.theme.ThemeMode
import com.quickbooking.app.ui.theme.ThemePrefs
import com.quickbooking.app.ui.theme.resolveDarkMode
import com.quickbooking.app.ui.vault.PnrVaultScreen
import com.quickbooking.app.ui.vault.PnrVaultViewModel
import com.quickbooking.app.ui.webview.BookingViewModel
import com.quickbooking.app.ui.webview.BookingWebViewScreen
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Top-level destinations that keep the bottom bar and may cross-fade. */
private fun isTopLevelRoute(route: String?): Boolean =
    route == "pager" ||
        route == "home" ||
        route == "slots" ||
        route == "vault" ||
        route == "backup" ||
        route == "library" ||
        route == "forms" ||
        route?.startsWith("availability") == true

/**
 * Pager page for a (legacy) top-level route string. "pager" itself maps to
 * -1 because its page is derived from the hoisted PagerState, not the route;
 * editor/booking/unknown also map to -1.
 */
internal fun topLevelPageForRoute(route: String?): Int = when {
    route == "home" || route == "forms" -> 0
    route == "slots" -> 1
    route?.startsWith("availability") == true -> 2
    route == "vault" || route == "library" -> 3
    route == "backup" -> 4
    else -> -1
}

/** Legacy top-level route string for a pager page (null page -> null). */
internal fun routeForTopLevelPage(page: Int, trainsId: String?): String? = when (page) {
    0 -> "home"
    1 -> "slots"
    2 -> trainsId?.let { "availability/$it" }
    3 -> "vault"
    4 -> "backup"
    else -> null
}

@Composable
fun AppNavHost() {
    val context = LocalContext.current.applicationContext as QuickBookingApp
    val container: AppContainer = context.container
    val navController = rememberNavController()
    val profiles by container.profiles.profiles.collectAsState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // Top-level screens keep the persistent bottom bar; booking and the
    // form editor are full-screen and hide the shell chrome. The clock
    // chip + theme toggle now live in each screen's own TopAppBar actions
    // (HeaderClockCluster) — no standalone scaffold clock strip.
    val isTopLevel = currentRoute == "pager" ||
        currentRoute == "home" ||
        currentRoute == "slots" ||
        currentRoute == "vault" ||
        currentRoute == "backup" ||
        currentRoute == "library" ||
        currentRoute == "forms" ||
        currentRoute?.startsWith("availability") == true

    // Hoisted pager for the five main tabs (Book/Slots/Trains/Vault/Settings).
    // Hoisting above the NavHost lets bottom-bar taps, in-page callbacks and
    // the editor pick flow all drive the same PagerState.
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 5 })
    // The pager's own touch gestures are disabled (userScrollEnabled=false);
    // tab swipes are driven manually by the pointerInput handler below. Nested
    // horizontal strips (date / class rows on the Trains page) register their
    // root-space bounds here so a drag starting inside one is left to its
    // LazyRow instead of flipping the tab page. pagerRootOrigin converts the
    // pointerInput node's local coordinates to that same root space.
    val innerStripBounds = remember { mutableStateOf<List<StripRect>>(emptyList()) }
    val pagerRootOrigin = remember { mutableStateOf(Offset.Zero) }
    var pagerTrainsId by remember { mutableStateOf<String?>(null) }
    // Trains launched from the main tabs has no editor entry to receive a pick.
    // Hoist the full 14-key payload here; the editor destination drains it into
    // its own savedStateHandle once it exists, then clears it (no replay).
    var pendingPick by remember { mutableStateOf<Map<String, String>?>(null) }
    val pagerScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    var lastPagerPage by remember { mutableIntStateOf(pagerState.currentPage) }
    // Swipe-driven page changes tick here (only on change, never on the
    // initial page); tap-driven changes also pass through currentPage, so
    // this single effect covers both directions of the 2-way sync.
    LaunchedEffect(pagerState.currentPage) {
        val page = pagerState.currentPage
        if (page != lastPagerPage) {
            lastPagerPage = page
            if (navController.currentDestination?.route == "pager") {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    // Hoisted theme state: collected from the shared ThemePrefs.modeFlow
    // (seeded once via initFromPrefs; save() updates the flow), applied to
    // the Glass facade on every change (recomposes all Glass.X readers),
    // and persisted on every toggle/select. QuickBookingTheme (in
    // MainActivity/other activities) reads the same prefs at startup.
    val systemDark = isSystemInDarkTheme()
    ThemePrefs.initFromPrefs(context)
    LayoutPrefs.initFromPrefs(context)
    SlotLabelPrefs.initFromPrefs(context)
    SlotQrPayPrefs.initFromPrefs(context)
    val themeMode by ThemePrefs.modeFlow.collectAsState()
    val layoutStyle by LayoutPrefs.layoutFlow.collectAsState()
    val themeDark = resolveDarkMode(themeMode, systemDark)
    SideEffect { Glass.applyPalette(if (themeDark) GlassDark else GlassLight) }

    fun setThemeMode(mode: ThemeMode) {
        ThemePrefs.save(context, mode)
    }

    fun findEditorEntry(): NavBackStackEntry? =
        navController.currentBackStack.value.lastOrNull { entry ->
            entry.destination.route?.startsWith("editor") == true
        }

    fun editorRebuiltRoute(entry: NavBackStackEntry): String {
        val editorId = entry.arguments?.getString("id") ?: "new"
        val editorName = entry.arguments?.getString("name")
        return if (editorName != null) {
            "editor?id=${Uri.encode(editorId)}&name=${Uri.encode(editorName)}"
        } else {
            "editor?id=${Uri.encode(editorId)}"
        }
    }

    fun returnToEditor(entry: NavBackStackEntry) {
        navController.navigate(editorRebuiltRoute(entry)) {
            // NavBackStackEntry.id is a String UUID in navigation 2.8; the
            // popUpTo anchor is its destination id (Int), which selects the
            // topmost editor entry and keeps that same entry (and its
            // savedStateHandle) alive under launchSingleTop.
            popUpTo(entry.destination.id) { inclusive = false }
            launchSingleTop = true
        }
    }

    /** Writes the shared pick payload into an editor entry's saved state. */
    fun Map<String, String>.writePicksTo(handle: SavedStateHandle) {
        forEach { (key, value) -> handle.set(key, value) }
    }

    fun returnFromTrains() {
        val editorEntry = findEditorEntry()
        if (editorEntry != null) {
            returnToEditor(editorEntry)
        } else {
            pagerScope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    fun goToPagerPage(page: Int) {
        if (navController.currentDestination?.route != "pager") {
            navController.navigate("pager") {
                popUpTo("pager") {
                    inclusive = false
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
        pagerScope.launch { pagerState.animateScrollToPage(page) }
    }

    fun navigateTopLevel(route: String) {
        val availabilityId = route.removePrefix("availability/")
            .takeIf { route.startsWith("availability/") }
        if (
            route == "home" || route == "slots" || route == "vault" ||
            route == "backup" || availabilityId != null
        ) {
            if (availabilityId != null) {
                pagerTrainsId = Uri.decode(availabilityId)
            }
            if (navController.currentDestination?.route != "pager") {
                navController.navigate("pager") {
                    popUpTo("pager") {
                        inclusive = false
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
            val page = topLevelPageForRoute(route).takeIf { it >= 0 } ?: 0
            pagerScope.launch { pagerState.animateScrollToPage(page) }
        } else {
            navController.navigate(route) {
                popUpTo(navController.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    // Nested theme: hoists the collected layoutStyle into LocalLayoutStyle
    // for the whole shell (MainActivity's outer QuickBookingTheme keeps the
    // default; this inner provider wins). Same mode/palette, so the default
    // layout renders unchanged.
    QuickBookingTheme(mode = themeMode, layoutStyle = layoutStyle) {
    Scaffold(
        containerColor = Glass.Canvas,
        bottomBar = {
            if (isTopLevel) {
                QuickBookingBottomBar(
                    currentRoute = currentRoute,
                    trainsDestination = profiles.firstOrNull()?.id?.let {
                        "availability/${Uri.encode(it)}"
                    },
                    onNavigate = { route -> navigateTopLevel(route) },
                    selectedPage = pagerState.currentPage
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Quiet transitions only between top-level destinations; any leg
            // touching booking/editor (and pop variants, whose NavHost
            // defaults are 700ms fades) is None so the existing
            // overridePendingTransition(0, 0) anti-ghosting is preserved.
            NavHost(
                navController = navController,
                startDestination = "pager",
                enterTransition = {
                    if (
                        isTopLevelRoute(initialState.destination.route) &&
                        isTopLevelRoute(targetState.destination.route)
                    ) {
                        fadeIn(animationSpec = tween(180)) +
                            slideInVertically(animationSpec = tween(180)) { it / 24 }
                    } else {
                        EnterTransition.None
                    }
                },
                exitTransition = {
                    if (
                        isTopLevelRoute(initialState.destination.route) &&
                        isTopLevelRoute(targetState.destination.route)
                    ) {
                        fadeOut(animationSpec = tween(180))
                    } else {
                        ExitTransition.None
                    }
                },
                popEnterTransition = {
                    if (
                        isTopLevelRoute(initialState.destination.route) &&
                        isTopLevelRoute(targetState.destination.route)
                    ) {
                        fadeIn(animationSpec = tween(180)) +
                            slideInVertically(animationSpec = tween(180)) { it / 24 }
                    } else {
                        EnterTransition.None
                    }
                },
                popExitTransition = {
                    if (
                        isTopLevelRoute(initialState.destination.route) &&
                        isTopLevelRoute(targetState.destination.route)
                    ) {
                        fadeOut(animationSpec = tween(180))
                    } else {
                        ExitTransition.None
                    }
                }
            ) {
                composable("pager") {
                    HorizontalPager(
                        state = pagerState,
                        // Touch gestures are handled manually below: a drag that
                        // starts inside a registered nested strip belongs to that
                        // strip, everything else drives the tab page. This avoids
                        // the nested-scroll pre-consume race of the old gate.
                        userScrollEnabled = false,
                        beyondViewportPageCount = 1,
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { pagerRootOrigin.value = it.positionInRoot() }
                            .pointerInput(innerStripBounds, pagerState, pagerRootOrigin) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downId = down.id
                                    val startPage = pagerState.currentPage
                                    // Strip rects are in root space; pointerInput
                                    // positions are local to this pager node.
                                    val rootDown = down.position + pagerRootOrigin.value
                                    if (innerStripBounds.value.any { it.rect.contains(rootDown) }) {
                                        // Nested strip owns the gesture: wait for
                                        // all pointers to lift, consume nothing.
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Main)
                                            if (event.changes.none { it.pressed }) break
                                        }
                                        return@awaitEachGesture
                                    }
                                    // Only horizontal drags move tabs. Vertical
                                    // gestures are left for the page's own lists.
                                    var previous = down.position
                                    var totalDx = 0f
                                    var totalDy = 0f
                                    var dragging = false
                                    var horizontal = false
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val primary = event.changes.firstOrNull {
                                            it.id == downId && it.pressed
                                        }
                                        if (primary == null) {
                                            // Wait for every pointer to lift before snapping.
                                            if (event.changes.none { it.pressed }) break
                                            continue
                                        }
                                        val dx = primary.position.x - previous.x
                                        val dy = primary.position.y - previous.y
                                        previous = primary.position
                                        if (!dragging) {
                                            totalDx += dx
                                            totalDy += dy
                                            if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                                dragging = true
                                                if (abs(totalDx) > abs(totalDy)) {
                                                    horizontal = true
                                                    down.consume()
                                                    pagerState.dispatchRawDelta(-totalDx)
                                                } else {
                                                    // Vertical: consume nothing, let the
                                                    // child scrollable handle it.
                                                    return@awaitEachGesture
                                                }
                                            }
                                        } else if (horizontal) {
                                            totalDx += dx
                                            primary.consume()
                                            pagerState.dispatchRawDelta(-dx)
                                        }
                                    }
                                    if (horizontal) {
                                        pagerScope.launch {
                                            // Deterministic snap from the drag
                                            // direction (offsetFraction sign varies
                                            // with raw-delta direction across pager
                                            // versions; this always works both ways).
                                            val threshold = 90f
                                            val target = when {
                                                totalDx < -threshold -> startPage + 1
                                                totalDx > threshold -> startPage - 1
                                                else -> startPage
                                            }.coerceIn(0, pagerState.pageCount - 1)
                                            pagerState.animateScrollToPage(target)
                                        }
                                    }
                                }
                            }
                    ) { page ->
                        // Notification-shade depth: adjacent pages scale down
                        // to 0.93, dim to 0.72 alpha and parallax-shift while
                        // the manual drag / snap animation moves the pager.
                        // Offset read stays inside graphicsLayer (draw phase).
                        Box(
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
                        ) {
                        when (page) {
                            0 -> {
                                val vm: HomeViewModel = viewModel(
                                    key = "pager-home",
                                    factory = simpleFactory { HomeViewModel(container.profiles) }
                                )
                                val appLockEnabled by container.appLock.enabled.collectAsState()
                                val scope = rememberCoroutineScope()
                                HomeScreen(
                                    viewModel = vm,
                                    onOpenSavedForms = { navController.navigate("forms") },
                                    onCreateForm = { name ->
                                        val encoded = Uri.encode(name)
                                        navController.navigate("editor?id=new&name=$encoded")
                                    },
                                    onEditForm = { id ->
                                        val encoded = Uri.encode(id)
                                        navController.navigate("editor?id=$encoded")
                                    },
                                    onBook = { id ->
                                        navController.navigate("booking/${Uri.encode(id)}")
                                    },
                                    onQuickSearch = { id ->
                                        pagerTrainsId = id
                                        goToPagerPage(2)
                                    },
                                    onOpenVault = { goToPagerPage(3) },
                                    onOpenLibrary = { navController.navigate("library") },
                                    onOpenBackup = { goToPagerPage(4) },
                                    appLockEnabled = appLockEnabled,
                                    onAppLockEnabledChange = { value ->
                                        scope.launch { container.appLock.setEnabled(value) }
                                    },
                                    onOpenSlots = { goToPagerPage(1) }
                                )
                            }

                            1 -> {
                                val activityContext = LocalContext.current
                                SlotsOverviewScreen(
                                    store = container.slotConfigs,
                                    profiles = container.profiles,
                                    onBack = { goToPagerPage(0) },
                                    onOpenSlot = { slot ->
                                        val cfg = container.slotConfigs.cached(slot)
                                        activityContext.startActivity(
                                            SlotLaunch.intent(activityContext, slot, cfg.formId, cfg.formName)
                                        )
                                    }
                                )
                            }

                            2 -> {
                                val trainsId = pagerTrainsId ?: profiles.firstOrNull()?.id
                                if (trainsId == null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(16.dp)
                                    ) {
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = "Select a form first",
                                                color = Glass.TextPrimary
                                            )
                                            Text(
                                                text = "Create or select a form on the Book tab, " +
                                                    "then open Live Trains here.",
                                                color = Glass.TextSecondary
                                            )
                                            GlassPillButton(
                                                text = "Go to Book",
                                                onClick = {
                                                    pagerScope.launch {
                                                        pagerState.animateScrollToPage(0)
                                                    }
                                                },
                                                primary = true
                                            )
                                        }
                                    }
                                } else {
                                    key(trainsId) {
                                        val vm: AvailabilityViewModel = viewModel(
                                            key = "availability/$trainsId",
                                            factory = simpleFactory {
                                                AvailabilityViewModel(trainsId, container.profiles, container.trains, seatDrops = container.seatDrops)
                                            }
                                        )
                                        fun deliverPickAndReturn(sel: SelectedTrain, pickedQuota: String?) {
                                            // One extraction path for both destinations.
                                            val payload = buildMap<String, String> {
                                                put("picked_train_number", sel.number)
                                                put("picked_train_name", sel.name)
                                                put("picked_train_class", sel.travelClass)
                                                put("picked_train_date", vm.state.value.selectedDate)
                                                // Card quota wins (PT picks must not revert to
                                                // the form quota); null keeps form quota.
                                                put(
                                                    "picked_train_quota",
                                                    pickedQuota?.takeIf { it.isNotBlank() }
                                                        ?: vm.state.value.form.quota
                                                )
                                                put("picked_train_fare", sel.fare)
                                                put("picked_train_status", sel.status)
                                                put("picked_train_departure", sel.departureTime)
                                                put("picked_train_arrival", sel.arrivalTime)
                                                put("picked_train_duration", sel.duration)
                                                put("picked_train_from_code", sel.fromCode)
                                                put("picked_train_from_name", sel.fromName)
                                                put("picked_train_to_code", sel.toCode)
                                                put("picked_train_to_name", sel.toName)
                                            }
                                            val editorEntry = findEditorEntry()
                                            if (editorEntry != null) {
                                                // Existing path: same 14 keys/values, same nav.
                                                payload.writePicksTo(editorEntry.savedStateHandle)
                                                returnToEditor(editorEntry)
                                            } else {
                                                // Launched from the main tabs: no editor entry
                                                // exists. Open the editor for the same saved
                                                // form and let it drain the hoisted payload.
                                                val formId = pagerTrainsId ?: profiles.firstOrNull()?.id
                                                if (formId == null) {
                                                    pagerScope.launch {
                                                        pagerState.animateScrollToPage(0)
                                                    }
                                                    return
                                                }
                                                pendingPick = payload
                                                navController.navigate("editor?id=${Uri.encode(formId)}")
                                            }
                                        }
                                        AvailabilityScreen(
                                            viewModel = vm,
                                            onBack = { returnFromTrains() },
                                            onPicked = { sel, quota ->
                                                deliverPickAndReturn(sel, quota)
                                            },
                                            innerStripBounds = innerStripBounds
                                        )
                                    }
                                }
                            }

                            3 -> {
                                val vm: PnrVaultViewModel = viewModel(
                                    key = "pager-vault",
                                    factory = simpleFactory { PnrVaultViewModel(container.pnrVault) }
                                )
                                PnrVaultScreen(
                                    viewModel = vm,
                                    onBack = { goToPagerPage(0) }
                                )
                            }

                            4 -> {
                                val vm: BackupViewModel = viewModel(
                                    key = "pager-backup",
                                    factory = simpleFactory {
                                        BackupViewModel(container.backup, container.appLock)
                                    }
                                )
                                BackupScreen(
                                    viewModel = vm,
                                    onBack = { goToPagerPage(0) },
                                    themeMode = themeMode,
                                    onThemeModeChange = { mode -> setThemeMode(mode) }
                                )
                            }
                        }
                        }
                    }
                }

                composable("forms") {
                    val vm: HomeViewModel = viewModel(
                        factory = simpleFactory { HomeViewModel(container.profiles) }
                    )
                    FormsListScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onEdit = { id ->
                            navController.navigate("editor?id=${Uri.encode(id)}")
                        },
                        onSearch = { id ->
                            navigateTopLevel("availability/${Uri.encode(id)}")
                        },
                        onBook = { id ->
                            navController.navigate("booking/${Uri.encode(id)}")
                        }
                    )
                }

                composable(
                    route = "editor?id={id}&name={name}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = "new" },
                        navArgument("name") { type = NavType.StringType; nullable = true; defaultValue = null }
                    )
                ) { entry ->
                    val id = entry.arguments?.getString("id")
                    val name = entry.arguments?.getString("name")
                    val vm: FormEditorViewModel = viewModel(
                        viewModelStoreOwner = entry,
                        factory = simpleFactory {
                            FormEditorViewModel(id, name, container.profiles, container.irctcIds)
                        }
                    )
                    val savedState = entry.savedStateHandle
                    // A pick launched from the main tabs has no editor entry to
                    // pre-seed, so it arrives as a hoisted payload. Prefer it on
                    // the first composition; after the apply effect clears it,
                    // these reads fall back to this editor entry's saved state
                    // (the unchanged editor-entry path).
                    val pending = pendingPick
                    val pickedNumber = pending?.get("picked_train_number") ?: savedState.get<String>("picked_train_number")
                    val pickedName = pending?.get("picked_train_name") ?: savedState.get<String>("picked_train_name")
                    val pickedClass = pending?.get("picked_train_class") ?: savedState.get<String>("picked_train_class")
                    val pickedDate = pending?.get("picked_train_date") ?: savedState.get<String>("picked_train_date")
                    val pickedQuota = pending?.get("picked_train_quota") ?: savedState.get<String>("picked_train_quota")
                    // Full lossless selection (master audit P0): fare/status/
                    // times and the picked train's OWN segment must survive.
                    // Blank segment fields keep the journey's stations
                    // (TrainSelection.apply contract).
                    val pickedFare = pending?.get("picked_train_fare") ?: savedState.get<String>("picked_train_fare")
                    val pickedStatus = pending?.get("picked_train_status") ?: savedState.get<String>("picked_train_status")
                    val pickedDeparture = pending?.get("picked_train_departure") ?: savedState.get<String>("picked_train_departure")
                    val pickedArrival = pending?.get("picked_train_arrival") ?: savedState.get<String>("picked_train_arrival")
                    val pickedDuration = pending?.get("picked_train_duration") ?: savedState.get<String>("picked_train_duration")
                    val pickedFromCode = pending?.get("picked_train_from_code") ?: savedState.get<String>("picked_train_from_code")
                    val pickedFromName = pending?.get("picked_train_from_name") ?: savedState.get<String>("picked_train_from_name")
                    val pickedToCode = pending?.get("picked_train_to_code") ?: savedState.get<String>("picked_train_to_code")
                    val pickedToName = pending?.get("picked_train_to_name") ?: savedState.get<String>("picked_train_to_name")
                    LaunchedEffect(
                        pickedNumber, pickedName, pickedClass, pickedDate, pickedQuota,
                        pickedFare, pickedStatus, pickedDeparture, pickedArrival,
                        pickedDuration, pickedFromCode, pickedFromName, pickedToCode, pickedToName
                    ) {
                        if (!pickedNumber.isNullOrBlank()) {
                            if (pending != null) {
                                // Drain the hoisted payload into this editor entry's
                                // saved state, then clear it BEFORE applying so a
                                // later recomposition cannot replay the pick.
                                pending.writePicksTo(savedState)
                                pendingPick = null
                            }
                            val activeId = id?.takeUnless { it == "new" || it.isBlank() }
                                ?: vm.state.value.profile.id
                            vm.applyTrainSelection(
                                profileId = activeId,
                                selection = SelectedTrain(
                                    number = pickedNumber,
                                    name = pickedName.orEmpty(),
                                    travelClass = pickedClass.orEmpty(),
                                    fare = pickedFare.orEmpty(),
                                    status = pickedStatus.orEmpty(),
                                    departureTime = pickedDeparture.orEmpty(),
                                    arrivalTime = pickedArrival.orEmpty(),
                                    duration = pickedDuration.orEmpty(),
                                    fromCode = pickedFromCode.orEmpty(),
                                    fromName = pickedFromName.orEmpty(),
                                    toCode = pickedToCode.orEmpty(),
                                    toName = pickedToName.orEmpty()
                                ),
                                pickedDate = pickedDate,
                                pickedQuota = pickedQuota
                            )
                            savedState.remove<String>("picked_train_number")
                            savedState.remove<String>("picked_train_name")
                            savedState.remove<String>("picked_train_class")
                            savedState.remove<String>("picked_train_date")
                            savedState.remove<String>("picked_train_quota")
                            savedState.remove<String>("picked_train_fare")
                            savedState.remove<String>("picked_train_status")
                            savedState.remove<String>("picked_train_departure")
                            savedState.remove<String>("picked_train_arrival")
                            savedState.remove<String>("picked_train_duration")
                            savedState.remove<String>("picked_train_from_code")
                            savedState.remove<String>("picked_train_from_name")
                            savedState.remove<String>("picked_train_to_code")
                            savedState.remove<String>("picked_train_to_name")
                        }
                    }
                    FormEditorScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onNavigate = { target ->
                            if (target.startsWith("availability/")) {
                                pagerTrainsId =
                                    Uri.decode(target.removePrefix("availability/"))
                                // Push "pager" above the editor (launchSingleTop
                                // only): a popUpTo("pager") here would pop and
                                // destroy the editor entry itself, losing its
                                // VM and the savedStateHandle the pick must be
                                // delivered to. The editor stays below the new
                                // pager entry until returnFromTrains() /
                                // deliverPickAndReturn() navigate back to it.
                                navController.navigate("pager") {
                                    launchSingleTop = true
                                }
                                pagerScope.launch {
                                    pagerState.animateScrollToPage(2)
                                }
                            } else {
                                navController.navigate(target)
                            }
                        }
                    )
                }

                composable(
                    route = "booking/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType })
                ) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val vm: BookingViewModel = viewModel(
                        viewModelStoreOwner = entry,
                        factory = simpleFactory { BookingViewModel(id, container.profiles, container.reportSink, pnrVault = container.pnrVault, trainRepository = container.trains) }
                    )
                    BookingWebViewScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable("library") {
                    val vm: PassengerLibraryViewModel = viewModel(
                        factory = simpleFactory { PassengerLibraryViewModel(container.passengerLibrary) }
                    )
                    PassengerLibraryScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
    }
}

private fun <T : ViewModel> simpleFactory(creator: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
    }
