package com.quickbooking.app.ui.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Shared pill geometry for the whole app: buttons/chips/tabs are true pills
 * ([CircleShape]), text fields use a deep [inputPill] corner, cards and
 * dialogs step up from there. The dp constants mirror the shapes for call
 * sites that need a plain number (e.g. tests, canvas radii).
 */
object ShapeTokens {
    val pill: Shape = CircleShape
    val inputPill: Shape = RoundedCornerShape(26.dp)
    val card: Shape = RoundedCornerShape(24.dp)
    val dialog: Shape = RoundedCornerShape(28.dp)
    const val InputPillDp = 26
    const val CardDp = 24
    const val DialogDp = 28

    // Shared tactile press feedback: a quiet 4% settle on press, sprung back
    // on release. Geometry-only (graphicsLayer scale); layout is untouched.
    const val PressScale = 0.96f
    val pressSpring: AnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
}

/**
 * Notification-shade style pager depth effects, pure functions of the
 * page's offset distance in pages (see PagerState.getOffsetDistanceInPages).
 * All three clamp the magnitude to [0,1] so beyond-adjacent pages sit at
 * the resting depth values. Read these inside `graphicsLayer` (draw phase)
 * at call sites — never during composition.
 */
fun pagerDepthScaleFor(pageOffsetDistance: Float): Float {
    val t = abs(pageOffsetDistance).coerceIn(0f, 1f)
    return 1f + (0.93f - 1f) * t
}

fun pagerAlphaFor(pageOffsetDistance: Float): Float {
    val t = abs(pageOffsetDistance).coerceIn(0f, 1f)
    return 1f + (0.72f - 1f) * t
}

/** Parallax translation as a fraction of page width (signed, clamped). */
fun pagerParallaxFor(pageOffsetDistance: Float): Float =
    -pageOffsetDistance.coerceIn(-1f, 1f) * 0.05f
