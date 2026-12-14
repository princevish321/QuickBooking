package com.quickbooking.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Window-size derived layout metrics (pure function of the window size in dp).
 *
 * Breakpoints (strict, per spec):
 * - compact width: width < 380dp (380dp itself is standard)
 * - expanded width: width >= 600dp (600dp itself is expanded)
 * - compact height: height < 700dp (700dp itself is not compact)
 *
 * Negative or zero dimensions are clamped to 0, which treats them as the
 * compact minimums (compact width + compact height) rather than crashing or
 * producing negative margins.
 */
data class ResponsiveMetrics(
    val widthDp: Int,
    val heightDp: Int,
    val isCompactWidth: Boolean,
    val isExpandedWidth: Boolean,
    val isCompactHeight: Boolean,
    val horizontalMargin: Dp,
    val cardSpacing: Dp,
    val controlHeight: Dp
)

/** Pure mapping from window size (dp) to [ResponsiveMetrics]; safe for any input. */
fun responsiveMetricsFor(widthDp: Int, heightDp: Int): ResponsiveMetrics {
    val safeWidthDp = widthDp.coerceAtLeast(0)
    val safeHeightDp = heightDp.coerceAtLeast(0)
    val compactWidth = safeWidthDp < 380
    val expandedWidth = safeWidthDp >= 600
    val compactHeight = safeHeightDp < 700
    return ResponsiveMetrics(
        widthDp = safeWidthDp,
        heightDp = safeHeightDp,
        isCompactWidth = compactWidth,
        isExpandedWidth = expandedWidth,
        isCompactHeight = compactHeight,
        horizontalMargin = when {
            compactWidth -> 12.dp
            expandedWidth -> 24.dp
            else -> 16.dp
        },
        cardSpacing = if (compactWidth || compactHeight) 8.dp else 12.dp,
        controlHeight = when {
            compactWidth -> 40.dp
            expandedWidth -> 46.dp
            else -> 44.dp
        }
    )
}

/** [ResponsiveMetrics] for the current window size; recomputed only when it changes. */
@Composable
fun rememberResponsiveMetrics(): ResponsiveMetrics {
    val configuration = LocalConfiguration.current
    val widthDp = configuration.screenWidthDp
    val heightDp = configuration.screenHeightDp
    return remember(widthDp, heightDp) { responsiveMetricsFor(widthDp, heightDp) }
}
