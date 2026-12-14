package com.quickbooking.app.ui.slots

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.data.model.SlotConfig
import com.quickbooking.app.data.model.SlotStatus
import com.quickbooking.app.ui.theme.Glass

/** Status dot colour for a slot. Shared with the slots overview screen. */
internal fun slotStatusColor(status: SlotStatus): Color = when (status) {
    SlotStatus.IDLE -> Glass.TextMuted
    SlotStatus.RUNNING -> Glass.Cyan
    // Palette tokens (master audit UI D1): literals stayed violet/amber in
    // Light mode; Glass.Amber/BorderEnd follow the active palette.
    SlotStatus.CAPTCHA -> Glass.Amber
    SlotStatus.PAYING -> Glass.BorderEnd
    SlotStatus.BOOKED -> Glass.Emerald
}

/**
 * Compact single-row Liquid Glass tab bar for booking slots 1..4.
 * A slim translucent capsule (cyan→violet gradient border); each slot is a
 * horizontal pill chip `[dot] Tn • tag`. The ▾/≡ handle collapses the bar
 * to a tiny corner pill; dragging anywhere on the bar moves it (clamped
 * on-screen from its bottom-start dock). Tap a chip to switch slots, tap
 * the current chip to collapse, long-press a chip for its settings.
 * [bottomClearance] optionally reserves extra transparent space below the
 * capsule (default 0.dp = current docked behaviour for existing callers).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingSlotBar(
    currentSlot: Int,
    configs: List<SlotConfig>,
    statuses: Map<Int, SlotStatus>,
    onSelect: (Int) -> Unit,
    onOpenSettings: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onOpenGrid: () -> Unit = {},
    bottomClearance: Dp = 0.dp
) {
    val pillShape = remember { RoundedCornerShape(50.dp) }
    // Keyed on palette colors so the brush rebuilds on Day/Night switch
    // (bare remember{} froze the night gradient forever).
    val gradientBrush = remember(Glass.Cyan, Glass.BorderEnd) {
        Brush.horizontalGradient(
            listOf(Glass.Cyan, Glass.BorderEnd)
        )
    }
    var expanded by remember { mutableStateOf(true) }
    var offset by remember { mutableStateOf(IntOffset.Zero) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val maxX = (configuration.screenWidthDp * density.density).toInt().coerceAtLeast(0)
    val maxY = (configuration.screenHeightDp * density.density).toInt().coerceAtLeast(0)

    val transition = rememberInfiniteTransition(label = "slotPulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "slotPulseAlpha"
    )

    var previousStatuses by remember { mutableStateOf<Map<Int, SlotStatus>>(emptyMap()) }
    LaunchedEffect(statuses) {
        val newlyCaptcha = statuses.any { (slot, status) ->
            status == SlotStatus.CAPTCHA && previousStatuses[slot] != SlotStatus.CAPTCHA
        }
        if (newlyCaptcha) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        previousStatuses = statuses
    }

    Row(
        modifier = modifier
            .offset { offset }
            .padding(bottom = bottomClearance)
            .onSizeChanged { barSize = it }
            .clip(pillShape)
            .background(Glass.CanvasElevated.copy(alpha = 0.92f), pillShape)
            .border(1.dp, gradientBrush, pillShape)
            .pointerInput(maxX, maxY, barSize.width, barSize.height) {
                // Docked bottom-start: drag right/up only, clamped by the
                // measured bar size so it can never leave the screen.
                val maxOffsetX = (maxX - barSize.width).coerceAtLeast(0)
                val maxOffsetYUp = (maxY - barSize.height).coerceAtLeast(0)
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offset = IntOffset(
                        x = (offset.x + dragAmount.x).toInt().coerceIn(0, maxOffsetX),
                        y = (offset.y + dragAmount.y).toInt().coerceIn(-maxOffsetYUp, 0)
                    )
                }
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Quick-collapse handle.
        Box(
            modifier = Modifier
                .clip(pillShape)
                .combinedClickable(
                    onClick = { expanded = !expanded },
                    onLongClick = { onOpenSettings(currentSlot) }
                )
                .padding(horizontal = 4.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (expanded) "▾" else "≡",
                color = Glass.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        // 4-grid overview entry (read-only; consumers wire the launch).
        Box(
            modifier = Modifier
                .clip(pillShape)
                .clickable(onClick = onOpenGrid)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "▦",
                color = Glass.Cyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        if (expanded) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (slot in 1..4) {
                    val cfg = configs.firstOrNull { it.slot == slot }
                    SlotTabPill(
                        modifier = Modifier.weight(1f),
                        slot = slot,
                        tagText = cfg?.displayTag().orEmpty().ifBlank { "—" },
                        status = statuses[slot] ?: SlotStatus.IDLE,
                        isCurrent = slot == currentSlot,
                        pulseAlpha = pulseAlpha,
                        pillShape = pillShape,
                        gradientBrush = gradientBrush,
                        onClick = {
                            if (slot != currentSlot) onSelect(slot) else expanded = false
                        },
                        onLongClick = { onOpenSettings(slot) }
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .combinedClickable(
                        onClick = { expanded = true },
                        onLongClick = { onOpenSettings(currentSlot) }
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (slot in 1..4) {
                    val status = statuses[slot] ?: SlotStatus.IDLE
                    val dotColor = if (status == SlotStatus.RUNNING || status == SlotStatus.CAPTCHA) {
                        slotStatusColor(status).copy(alpha = pulseAlpha)
                    } else {
                        slotStatusColor(status)
                    }
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor, CircleShape)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlotTabPill(
    modifier: Modifier = Modifier,
    slot: Int,
    tagText: String,
    status: SlotStatus,
    isCurrent: Boolean,
    pulseAlpha: Float,
    pillShape: RoundedCornerShape,
    gradientBrush: Brush,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val dotColor = if (status == SlotStatus.RUNNING || status == SlotStatus.CAPTCHA) {
        slotStatusColor(status).copy(alpha = pulseAlpha)
    } else {
        slotStatusColor(status)
    }
    Row(
        modifier = modifier
            .clip(pillShape)
            .background(
                if (isCurrent) Glass.Primary.copy(alpha = 0.32f)
                else Glass.Canvas.copy(alpha = 0.55f),
                pillShape
            )
            .border(
                width = if (isCurrent) 1.2.dp else 1.dp,
                brush = if (isCurrent) gradientBrush else Brush.linearGradient(
                    listOf(
                        Glass.TextMuted.copy(alpha = 0.35f),
                        Glass.TextMuted.copy(alpha = 0.35f)
                    )
                ),
                shape = pillShape
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor, CircleShape)
        )
        Text(
            text = "T$slot • $tagText",
            color = if (isCurrent) Glass.TextPrimary else Glass.TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.weight(1f).basicMarquee()
        )
    }
}
