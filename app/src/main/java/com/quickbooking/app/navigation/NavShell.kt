package com.quickbooking.app.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.ui.home.IrctcClockPopover
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.LiquidGlassDock
import com.quickbooking.app.ui.theme.QbIcons
import com.quickbooking.app.ui.theme.ShapeTokens
import com.quickbooking.app.ui.theme.ThemeMode
import com.quickbooking.app.ui.slots.SlotLabelPrefs
import com.quickbooking.app.ui.slots.SlotQrPayPrefs
import com.quickbooking.app.ui.theme.ThemePrefs
import com.quickbooking.app.ui.theme.rememberResponsiveMetrics
import com.quickbooking.app.ui.theme.resolveDarkMode
import com.quickbooking.app.ui.webview.IrctcPageClock
import com.quickbooking.app.ui.webview.NtpClockSync
import kotlinx.coroutines.delay

/**
 * Self-contained header cluster for a screen's own single-row TopAppBar:
 * the IRCTC clock chip (+ optional one-tap sun/moon toggle). Tapping the
 * chip opens the shared IrctcClockPopover (owned by HomeScreen.kt, reused
 * here — not duplicated), hosted by this composable's own state. Colour
 * tiers: green = IRCTC_BACKEND / MANUAL_TRIM calibrated (backend lock is
 * the truth, regardless of drift magnitude), amber = CDN synced, red =
 * not synced / no calibration.
 *
 * Theme is read from the shared [ThemePrefs.modeFlow] (seeded via
 * [ThemePrefs.initFromPrefs]); the toggle persists the explicit opposite
 * of the currently resolved mode (LIGHT if dark else DARK) via
 * ThemePrefs.save, which updates the flow. Sun/moon are text glyphs
 * because material-icons-core has no LightMode/DarkMode icons (verified
 * against the cached 1.7.3 jar).
 */
/** Set to false by nested horizontal lists (date strip / class row) while
 *  touched, so the tab HorizontalPager does not steal their drags. */
val LocalTabPagerScrollEnabled = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.MutableState<Boolean>> {
    androidx.compose.runtime.mutableStateOf(true)
}

@Composable
fun HeaderClockCluster(showToggle: Boolean = true, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    ThemePrefs.initFromPrefs(context)
    SlotLabelPrefs.initFromPrefs(context)
    SlotQrPayPrefs.initFromPrefs(context)
    val themeMode by ThemePrefs.modeFlow.collectAsState()
    val isDark = resolveDarkMode(themeMode, isSystemInDarkTheme())
    var showClockPopover by remember { mutableStateOf(false) }
    val offsetMs by NtpClockSync.offsetMs.collectAsState()
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var calibration by remember { mutableStateOf<NtpClockSync.Calibration?>(null) }
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            nowMs = System.currentTimeMillis()
            calibration = runCatching { NtpClockSync.calibration() }.getOrNull()
            // Pick up offsets persisted by slot processes (same cadence the
            // old Home clock pill used).
            if (tick++ % 10 == 0) {
                runCatching { NtpClockSync.loadPersisted(context) }
            }
            delay(1_000L)
        }
    }
    val effectiveOffsetMs = offsetMs ?: calibration?.offsetMs
    val correctedMs = nowMs + (effectiveOffsetMs ?: 0L)
    val tone = when {
        effectiveOffsetMs == null -> Glass.Error
        calibration?.source == NtpClockSync.Source.IRCTC_BACKEND ||
            calibration?.source == NtpClockSync.Source.MANUAL_TRIM -> Glass.Emerald
        else -> Glass.Amber
    }
    val chipTextFull = IrctcPageClock.formatPillClock(correctedMs, effectiveOffsetMs)
    // Truncation-safe on compact widths (<380dp, responsiveMetricsFor tier):
    // formatPillClock is "HH:mm:ss ±X.Xs", so its first 5 chars are the
    // HH:mm clock without seconds/offset. Full text stays in the semantics
    // description and the tap popover keeps the exact values.
    val metrics = rememberResponsiveMetrics()
    val chipText = if (metrics.isCompactWidth) chipTextFull.take(5) else chipTextFull
    // Breathing pulse on the status dot only: alpha 0.55..1.0 (700ms legs,
    // ~1400ms full cycle) with a matching 0.92..1.0 scale. No layout change.
    val dotTransition = rememberInfiniteTransition(label = "HeaderClockDotPulse")
    val dotAlpha by dotTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "HeaderClockDotAlpha"
    )
    // NOTE: dotAlpha/dotScale must ONLY be read inside graphicsLayer below
    // (draw phase). Reading the infinite-animation value during composition
    // recomposes this cluster at display rate forever and starves the 1s
    // tick loop above (lead fix: frozen clock + 120fps spin).
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val shape = ShapeTokens.pill
        Row(
            modifier = Modifier
                .clip(shape)
                .background(Glass.CanvasElevated.copy(alpha = 0.85f), shape)
                .border(1.dp, tone.copy(alpha = 0.55f), shape)
                .semantics {
                    contentDescription = "IRCTC clock $chipTextFull. Tap for clock details."
                }
                .clickable(
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClick = { showClockPopover = true }
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        val a = dotAlpha
                        alpha = a
                        val s = 0.92f + 0.08f * ((a - 0.55f) / 0.45f)
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(tone, CircleShape)
            )
            Text(
                text = chipText,
                color = Glass.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showToggle) {
            Spacer(modifier = Modifier.width(8.dp))
            // One-tap day/night toggle: sun glyph while dark (tap → light),
            // moon glyph while light (tap → dark). Persists the explicit
            // opposite of the resolved mode; ThemePrefs.save updates the
            // shared modeFlow all readers collect.
            Row(
                modifier = Modifier
                    .clip(ShapeTokens.pill)
                    .background(Glass.CanvasElevated.copy(alpha = 0.85f), ShapeTokens.pill)
                    .border(1.dp, Glass.Cyan.copy(alpha = 0.55f), ShapeTokens.pill)
                    .semantics {
                        contentDescription =
                            if (isDark) "Switch to light theme" else "Switch to dark theme"
                    }
                    .clickable(onClick = {
                        ThemePrefs.save(
                            context,
                            if (isDark) ThemeMode.LIGHT else ThemeMode.DARK
                        )
                    })
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isDark) "\u2600" else "\u263E",
                    color = Glass.Cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
    if (showClockPopover) {
        IrctcClockPopover(onDismiss = { showClockPopover = false })
    }
}

/**
 * Compatibility wrapper for the former standalone scaffold header row:
 * right-aligned [HeaderClockCluster] on a full-width canvas strip. The
 * cluster is self-contained (own popover state + theme toggle), so the
 * former [onClick]/[isDark]/[onToggleTheme] host callbacks are unused.
 * New screens should host [HeaderClockCluster] in their own TopAppBar.
 */
@Composable
fun ClockHeaderRow(
    onClick: () -> Unit,
    isDark: Boolean = true,
    onToggleTheme: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Glass.Canvas)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        HeaderClockCluster()
    }
}

/**
 * Icon wrapper that pulses to 1.12x with a medium-bouncy spring when it
 * becomes selected, then settles back to 1.0 (a persistent larger selected
 * icon would be wrong). Deselecting mid-pulse also settles back to 1.0.
 */
@Composable
private fun BouncyIcon(
    selected: Boolean,
    content: @Composable () -> Unit
) {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            scale.animateTo(
                1.12f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            scale.animateTo(
                1f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        } else {
            scale.animateTo(
                1f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }
    Box(
        modifier = Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
    ) {
        content()
    }
}

/**
 * Persistent bottom navigation for top-level destinations only:
 * Book (home) · Slots (slots) · Trains (availability/{firstFormId}, the
 * existing Live Trains entry — there is no standalone trains destination;
 * falls back to home when no saved form exists yet) · Vault (vault) ·
 * Settings (backup). Library ("library") stays a NavHost destination,
 * reachable via the Home "Passenger Library" link.
 *
 * The five main tabs now live in the "pager" destination's
 * HorizontalPager: when [currentRoute] is "pager", [selectedPage] (the
 * hoisted PagerState.currentPage) decides the selected tab, so swipe-driven
 * page changes update the bar too. All other routes keep the legacy mapping.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.DockTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) ShapeTokens.PressScale else 1f,
        animationSpec = ShapeTokens.pressSpring,
        label = "DockTabPressScale"
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(ShapeTokens.pill)
            // Selected background is the sliding indicator pill in
            // QuickBookingBottomBar (drawn behind this tab), not a static
            // per-tab fill, so it animates between tabs.
            .background(Color.Transparent, ShapeTokens.pill)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .semantics {
                this.selected = selected
                contentDescription = label
            }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BouncyIcon(selected = selected) { icon() }
        Text(
            text = label,
            color = if (selected) Glass.TextPrimary else Glass.TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun QuickBookingBottomBar(
    currentRoute: String?,
    trainsDestination: String?,
    onNavigate: (String) -> Unit,
    selectedPage: Int = -1
) {
    val selected = when {
        currentRoute == "pager" -> when (selectedPage) {
            0 -> "home"
            1 -> "slots"
            2 -> "trains"
            3 -> "vault"
            4 -> "backup"
            else -> null
        }
        currentRoute == "home" || currentRoute == "forms" -> "home"
        currentRoute == "slots" -> "slots"
        currentRoute?.startsWith("availability") == true -> "trains"
        currentRoute == "vault" || currentRoute == "library" -> "vault"
        currentRoute == "backup" -> "backup"
        else -> null
    }
    val selectedIndex = when (selected) {
        "home" -> 0
        "slots" -> 1
        "trains" -> 2
        "vault" -> 3
        "backup" -> 4
        else -> -1
    }
    // Floating Super Liquid Glass dock: pill container with specular rim,
    // bouncy selected pill (BouncyIcon) and tactile press-scale per tab.
    // The proper train glyph is QbIcons.Train (material-icons-core 1.7.3,
    // verified in the cached jar, ships no Train/DirectionsRailway).
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        LiquidGlassDock(modifier = Modifier.fillMaxWidth()) {
            // Sliding active-tab indicator: the five tabs are equal-weight,
            // so the pill is (inner width / 5) wide and springs by
            // tabWidth * selectedIndex. Drawn behind the tabs Row; the Row
            // gives the host Box its height (overlay uses matchParentSize).
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val tabWidth = maxWidth / 5
                val indicatorOffsetX by animateDpAsState(
                    targetValue = if (selectedIndex >= 0) tabWidth * selectedIndex else 0.dp,
                    animationSpec = spring(dampingRatio = 0.8f),
                    label = "BottomBarIndicatorOffsetX"
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (selectedIndex >= 0) {
                        Box(modifier = Modifier.matchParentSize()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .offset(x = indicatorOffsetX)
                                    .width(tabWidth)
                                    .fillMaxHeight()
                                    .clip(ShapeTokens.pill)
                                    .background(Glass.Primary.copy(alpha = 0.28f), ShapeTokens.pill)
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        DockTab(
                            label = "Book",
                            selected = selected == "home",
                            onClick = { onNavigate("home") }
                        ) {
                            Icon(
                                Icons.Default.Home,
                                contentDescription = "Book",
                                tint = if (selected == "home") Glass.Cyan else Glass.TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DockTab(
                            label = "Slots",
                            selected = selected == "slots",
                            onClick = { onNavigate("slots") }
                        ) {
                            Icon(
                                QbIcons.Copy,
                                contentDescription = "Slots",
                                tint = if (selected == "slots") Glass.Cyan else Glass.TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DockTab(
                            label = "Trains",
                            selected = selected == "trains",
                            onClick = { onNavigate(trainsDestination ?: "home") }
                        ) {
                            Icon(
                                QbIcons.Train,
                                contentDescription = "Trains",
                                tint = if (selected == "trains") Glass.Cyan else Glass.TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DockTab(
                            label = "Vault",
                            selected = selected == "vault",
                            onClick = { onNavigate("vault") }
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = "Vault",
                                tint = if (selected == "vault") Glass.Cyan else Glass.TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DockTab(
                            label = "Settings",
                            selected = selected == "backup",
                            onClick = { onNavigate("backup") }
                        ) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = if (selected == "backup") Glass.Cyan else Glass.TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
