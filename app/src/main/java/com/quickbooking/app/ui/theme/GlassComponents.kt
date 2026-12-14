package com.quickbooking.app.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickbooking.app.R

// Pill geometry comes from ShapeTokens (buttons/chips = CircleShape pills,
// fields = 26dp input pill, cards = 24dp). Icon buttons are pills and
// banners step up to the card corner; the 3dp accent bar keeps its 2dp
// radius (already effectively pill-ended at that width) and the app emblem
// keeps its caller-supplied corner (API preserved).
private val CardShape = ShapeTokens.card
private val PillShape = ShapeTokens.pill
private val IconShape = ShapeTokens.pill
private val FieldShape = ShapeTokens.inputPill
private val BannerShape = ShapeTokens.card
private val ChipShape = ShapeTokens.pill
private val AccentBarShape = RoundedCornerShape(2.dp)

// NOTE: no top-level cached brushes any more. Brushes built from Glass.*
// colours must be remembered inside each composable (keyed on those colours)
// so they rebuild when the day/night palette switches; a top-level val would
// freeze the first (night) palette forever.

/**
 * Static ambient backdrop. All gradients are cached so scrolling and animations
 * above it never rebuild a Brush.
 */
@Composable
fun GlassAmbientBackground(content: @Composable () -> Unit) {
    val dark = Glass.currentPalette.dark
    val backdrop = remember(Glass.Canvas, Glass.CanvasElevated, Glass.CanvasVariant, dark) {
        if (dark) {
            Brush.verticalGradient(
                colors = listOf(SuperLiquidGlass.NightCanvasStart, SuperLiquidGlass.NightCanvasEnd)
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(SuperLiquidGlass.DayCanvasStart, SuperLiquidGlass.DayCanvasEnd)
            )
        }
    }
    val cyan = Glass.Cyan
    val primary = Glass.Primary
    val gold = Glass.Gold
    val glassTop = Glass.GlassTop
    // WindowInsets.statusBars is a @Composable getter in foundation 1.7.3, so
    // read it here (composition) and capture the px value for drawWithCache.
    val statusBarTopPx = WindowInsets.statusBars.getTop(LocalDensity.current)
    val firstOrb = if (dark) SuperLiquidGlass.NightOrbStart else SuperLiquidGlass.DayOrbStart
    val secondOrb = if (dark) SuperLiquidGlass.NightOrbEnd else SuperLiquidGlass.DayOrbEnd
    // key() forces drawWithCache to rebuild when the palette flips.
    key(cyan, primary, gold, glassTop, dark, firstOrb, secondOrb, statusBarTopPx) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdrop)
            .drawWithCache {
                val cyanOrb = Brush.radialGradient(
                    colors = listOf(firstOrb.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.10f),
                    radius = size.maxDimension * 0.55f
                )
                val violetOrb = Brush.radialGradient(
                    colors = listOf(secondOrb.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.82f),
                    radius = size.maxDimension * 0.62f
                )
                val goldOrb = Brush.radialGradient(
                    colors = listOf(gold.copy(alpha = 0.03f), Color.Transparent),
                    center = Offset(size.width * 0.84f, size.height * 0.10f),
                    radius = size.maxDimension * 0.38f
                )
                val vignette = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = if (dark) 0.28f else 0.06f)
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.45f),
                    radius = size.maxDimension * 0.85f
                )
                val insetTopPx = statusBarTopPx.toFloat()
                val scrimHeightPx = statusScrimHeightPx(insetTopPx, 4.dp.toPx())
                val statusBarScrim = Brush.verticalGradient(
                    colors = listOf(statusBarScrimColor(dark), Color.Transparent),
                    startY = 0f,
                    endY = scrimHeightPx
                )
                onDrawBehind {
                    drawRect(cyanOrb)
                    drawRect(violetOrb)
                    drawRect(goldOrb)
                    drawRect(vignette)
                    drawRect(
                        brush = statusBarScrim,
                        topLeft = Offset.Zero,
                        size = Size(size.width, scrimHeightPx)
                    )
                }
            }
    ) {
        content()
    }
    }
}

/**
 * App logo emblem with a thin cached cyan-to-violet border. Shape/border are
 * remembered per corner size; no per-frame allocation.
 */
@Composable
fun GlassAppEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    corner: Dp = 14.dp
) {
    val shape = remember(corner) { RoundedCornerShape(corner) }
    val emblemBorder = remember(Glass.Cyan, Glass.Primary) {
        BorderStroke(
            1.dp,
            Brush.horizontalGradient(
                listOf(Glass.Cyan.copy(alpha = 0.75f), Glass.Primary.copy(alpha = 0.55f))
            )
        )
    }
    Image(
        painter = painterResource(R.drawable.ic_app_logo),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(shape)
            .border(emblemBorder, shape)
    )
}

@Composable
fun GlassBanner(
    text: String,
    tone: Color,
    modifier: Modifier = Modifier,
    title: String? = null
) {
    // Frosted tinted surface for every layout (banner alphas are not pinned
    // by SuperLiquidGlassHudTest/UiThemeAndTabsTest); text colours unchanged.
    val fill = remember(tone) {
        Brush.verticalGradient(
            colors = listOf(tone.copy(alpha = 0.18f), tone.copy(alpha = 0.12f))
        )
    }
    val border = remember(tone) { BorderStroke(1.dp, tone.copy(alpha = 0.55f)) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(BannerShape)
            .background(fill, BannerShape)
            .border(border, BannerShape)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    color = tone,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = text,
                color = Glass.TextPrimary,
                fontSize = 12.sp
            )
        }
    }
}

/**
 * Frosted glass card. Backdrop uses matchParentSize() so wrap-content cards never
 * expand to fill a parent Column and squash siblings.
 *
 * Surface, border and shape are cached/static: no per-recomposition allocations.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    // Layout-aware corner: AURORA_GLASS keeps today's CardShape verbatim;
    // other layouts shift it subtly (BENTO +4dp, COCKPIT -4dp, RAIL +6dp
    // vs the 24.dp ShapeTokens.card default).
    val layoutStyle = LocalLayoutStyle.current
    val cardShape = remember(layoutStyle) {
        when (layoutStyle) {
            LayoutStyle.AURORA_GLASS -> CardShape
            LayoutStyle.BENTO_EXPRESS -> RoundedCornerShape(28.dp)
            LayoutStyle.COCKPIT_PRO -> RoundedCornerShape(20.dp)
            LayoutStyle.RAIL_PASS -> RoundedCornerShape(30.dp)
        }
    }
    val baseModifier = modifier
        .clip(cardShape)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
    // Palette-derived surface/edge: remembered on the palette colours so a
    // day/night switch rebuilds both (night keeps the specular cyan lip over
    // violet; day uses the spec border travelling through cobalt).
    // COCKPIT_PRO additionally strengthens the edge alphas; AURORA_GLASS
    // (and the other layouts) keep the original stops verbatim.
    val dark = Glass.currentPalette.dark
    val cardSurfaceBrush = remember(Glass.GlassTop, Glass.GlassBottom, Glass.CanvasElevated) {
        Brush.verticalGradient(
            colors = listOf(Glass.GlassTop, Glass.GlassBottom, Glass.CanvasElevated)
        )
    }
    val cockpitEdgeBoost = layoutStyle == LayoutStyle.COCKPIT_PRO
    val cardEdgeBrush = remember(Glass.Cyan, Glass.Primary, Glass.GlassStroke, dark, cockpitEdgeBoost) {
        if (dark) {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = if (cockpitEdgeBoost) 0.50f else 0.35f),
                    0.12f to Glass.Cyan.copy(alpha = if (cockpitEdgeBoost) 0.48f else 0.32f),
                    0.45f to Glass.Primary.copy(alpha = if (cockpitEdgeBoost) 0.28f else 0.15f),
                    1f to Color.White.copy(alpha = if (cockpitEdgeBoost) 0.16f else 0.08f)
                ),
                start = Offset.Zero,
                end = Offset(1200f, 1200f)
            )
        } else {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = if (cockpitEdgeBoost) 1f else 0.95f),
                    0.15f to Glass.GlassStroke,
                    0.6f to Glass.Cyan.copy(alpha = if (cockpitEdgeBoost) 0.55f else 0.35f),
                    1f to Glass.GlassStroke
                ),
                start = Offset.Zero,
                end = Offset(1200f, 1200f)
            )
        }
    }
    val cardBorder = remember(cardEdgeBrush) { BorderStroke(SuperLiquidGlass.SpecularBorderWidth, cardEdgeBrush) }

    Box(modifier = baseModifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(cardSurfaceBrush, cardShape)
                .border(cardBorder, cardShape)
                .drawWithCache {
                    val sheen = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.06f),
                            Color.Transparent,
                            Color.Transparent
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width * 0.55f, size.height * 0.55f)
                    )
                    onDrawBehind {
                        drawRect(sheen)
                    }
                }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.5.dp),
            content = content
        )
    }
}

/** Liquid-glass alias for [GlassCard]; identical surface, rim and padding. */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassCard(modifier = modifier, onClick = onClick, content = content)
}

@Composable
fun GlassSectionTitle(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = Glass.Cyan,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
    )
}

/**
 * Lightweight capsule chip for floating field titles. Shape is a cached top-level
 * value and the fill/border are remembered per tone, so recomposition allocates
 * nothing extra (no blur, no shadow, no per-frame brushes).
 */
@Composable
fun GlassFieldTitle(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color = Glass.Cyan
) {
    val accentFill = remember(tone) { tone.copy(alpha = 0.16f) }
    val border = remember(tone) { BorderStroke(0.75.dp, tone.copy(alpha = 0.42f)) }
    // Solid base masks the field border behind the pill; accent is drawn on top.
    // Outer wrapper stays transparent so only the rounded pill shape is visible.
    Row(
        modifier = modifier
            .clip(ChipShape)
            .background(Glass.CanvasElevated, ChipShape)
            .background(accentFill, ChipShape)
            .border(border, ChipShape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = tone,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.3.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Top-level section header: accent bar, title, optional subtitle and trailing slot.
 */
@Composable
fun GlassSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val accentBarBrush = remember(Glass.Cyan, Glass.Primary) {
        Brush.verticalGradient(listOf(Glass.Cyan, Glass.Primary))
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(18.dp)
                .clip(AccentBarShape)
                .background(accentBarBrush)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = Glass.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = Glass.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    leading: String? = null,
    trailing: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 13.sp,
    horizontalPadding: androidx.compose.ui.unit.Dp = 14.dp
) {
    // Fills/borders are palette-derived and remembered on their colours so a
    // day/night switch rebuilds them; night values are the original brushes.
    val dark = Glass.currentPalette.dark
    val primaryFill = remember(Glass.Cyan, dark) {
        Brush.horizontalGradient(
            colors = listOf(
                Glass.Cyan,
                if (dark) Color(0xFF4DD8FF) else Color(0xFF38BDF8)
            )
        )
    }
    val secondaryFill = remember(Glass.CanvasElevated, Glass.CanvasVariant, dark) {
        if (dark) {
            Brush.verticalGradient(colors = listOf(Color(0xFF241E4A), Color(0xFF161233)))
        } else {
            Brush.verticalGradient(
                colors = listOf(Glass.CanvasElevated, Glass.CanvasVariant)
            )
        }
    }
    val disabledFill = remember(Glass.CanvasVariant, dark) {
        if (dark) {
            Brush.verticalGradient(colors = listOf(Color(0xFF151A24), Color(0xFF10141C)))
        } else {
            Brush.verticalGradient(colors = listOf(Color(0xFFE2E8F0), Color(0xFFEDF2F7)))
        }
    }
    val primaryBorder = remember(Glass.Cyan, dark) {
        BorderStroke(
            SuperLiquidGlass.SpecularBorderWidth,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (dark) 0.60f else 0.35f),
                    Glass.Cyan.copy(alpha = 0.35f)
                )
            )
        )
    }
    val secondaryBorder = remember(Glass.PrimaryVariant, Glass.Cyan) {
        BorderStroke(
            SuperLiquidGlass.SpecularBorderWidth,
            Brush.verticalGradient(
                listOf(
                    Glass.PrimaryVariant.copy(alpha = 0.55f),
                    Glass.Cyan.copy(alpha = 0.18f)
                )
            )
        )
    }
    val disabledBorder = remember(Glass.TextMuted, dark) {
        BorderStroke(
            1.dp,
            if (dark) {
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.03f))
                )
            } else {
                Brush.verticalGradient(
                    listOf(
                        Glass.TextMuted.copy(alpha = 0.45f),
                        Glass.TextMuted.copy(alpha = 0.25f)
                    )
                )
            }
        )
    }
    val fill = when {
        !enabled -> disabledFill
        primary -> primaryFill
        else -> secondaryFill
    }
    val contentColor = when {
        !enabled -> Glass.TextMuted
        // Night: dark ink on bright cyan. Day: white ink on cobalt.
        primary -> if (dark) Color(0xFF061018) else Color.White
        else -> Glass.TextPrimary
    }
    val border = when {
        !enabled -> disabledBorder
        primary -> primaryBorder
        else -> secondaryBorder
    }
    // Tactile press: quiet scale settle while pressed; disabled never scales.
    val pressInteractionSource = remember { MutableInteractionSource() }
    val isPressed by pressInteractionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (enabled && isPressed) ShapeTokens.PressScale else 1f,
        animationSpec = ShapeTokens.pressSpring,
        label = "GlassPillButtonPressScale"
    )

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Row(
            modifier = modifier
                // Layer first so fill/border/content/ripple scale together;
                // layout and touch target are unchanged.
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .defaultMinSize(minHeight = 44.dp)
                .clip(PillShape)
                .background(fill, PillShape)
                .border(border, PillShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = pressInteractionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(6.dp))
            } else if (!leading.isNullOrBlank()) {
                Text(text = leading, fontSize = 13.sp)
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(6.dp))
                trailingIcon()
            } else if (!trailing.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = trailing, fontSize = 13.sp)
            }
        }
    }
}

/** Liquid-glass alias for [GlassPillButton] with the simple pill signature. */
@Composable
fun LiquidGlassPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false
) {
    GlassPillButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        primary = primary
    )
}

/**
 * Floating pill dock container: translucent vertical glass fill with a
 * diagonal specular rim, no shadow/blur (cheap at 120Hz). Content receives
 * [RowScope] so callers can weight items evenly.
 */
@Composable
fun LiquidGlassDock(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val dark = Glass.currentPalette.dark
    val dockBrush = remember(Glass.GlassTop, Glass.GlassBottom) {
        Brush.verticalGradient(colors = listOf(Glass.GlassTop, Glass.GlassBottom))
    }
    val dockBorderBrush = remember(Glass.Cyan, Glass.Primary, Glass.GlassStroke, dark) {
        if (dark) {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.35f),
                    0.12f to Glass.Cyan.copy(alpha = 0.32f),
                    0.45f to Glass.Primary.copy(alpha = 0.15f),
                    1f to Color.White.copy(alpha = 0.08f)
                ),
                start = Offset.Zero,
                end = Offset(1200f, 1200f)
            )
        } else {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.95f),
                    0.15f to Glass.GlassStroke,
                    0.6f to Glass.Cyan.copy(alpha = 0.35f),
                    1f to Glass.GlassStroke
                ),
                start = Offset.Zero,
                end = Offset(1200f, 1200f)
            )
        }
    }
    val dockBorder = remember(dockBorderBrush) { BorderStroke(SuperLiquidGlass.SpecularBorderWidth, dockBorderBrush) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(dockBrush, CircleShape)
            .border(dockBorder, CircleShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Compact 44dp touch target for card-level actions (edit, duplicate, delete).
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Glass.TextSecondary,
    enabled: Boolean = true
) {
    val iconTint = if (enabled) tint else Glass.TextMuted.copy(alpha = 0.45f)
    val bg = remember(tint) { tint.copy(alpha = 0.08f) }
    val border = remember(tint) { BorderStroke(1.dp, tint.copy(alpha = 0.14f)) }
    // Tactile press: quiet scale settle while pressed; disabled never scales.
    val pressInteractionSource = remember { MutableInteractionSource() }
    val isPressed by pressInteractionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (enabled && isPressed) ShapeTokens.PressScale else 1f,
        animationSpec = ShapeTokens.pressSpring,
        label = "GlassIconButtonPressScale"
    )
    Box(
        modifier = modifier
            // Layer first so fill/border/content/ripple scale together;
            // layout and touch target are unchanged.
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .size(44.dp)
            .clip(IconShape)
            .background(bg, IconShape)
            .border(border, IconShape)
            .clickable(
                enabled = enabled,
                interactionSource = pressInteractionSource,
                    indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Small metadata chip used for route, train, class, date and passenger counts.
 */
@Composable
fun GlassInfoPill(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color = Glass.TextSecondary,
    icon: ImageVector? = null
) {
    val fill = remember(tone) { tone.copy(alpha = 0.10f) }
    val border = remember(tone) { BorderStroke(1.dp, tone.copy(alpha = 0.24f)) }
    Row(
        modifier = modifier
            .clip(ChipShape)
            .background(fill, ChipShape)
            .border(border, ChipShape)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(11.dp)
            )
        }
        Text(
            text = text,
            color = tone,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Wrapping row for [GlassInfoPill]s so badges never clip on narrow screens.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassPillRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        content()
    }
}

@Composable
fun GlassTextField(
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
    // Floating pill label is AURORA_GLASS-only; other layouts (and the
    // pillLabel=false default) use the clean inset top label below.
    val usePillLabel = pillLabel && LocalLayoutStyle.current == LayoutStyle.AURORA_GLASS
    if (usePillLabel) {
        Box(modifier = modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 7.5.dp),
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                trailingIcon = trailingIcon,
                readOnly = readOnly,
                enabled = enabled,
                placeholder = placeholder,
                keyboardOptions = keyboardOptions,
                shape = FieldShape,
                colors = glassFieldColors()
            )
            GlassFieldTitle(
                text = label,
                modifier = Modifier.padding(start = 14.dp)
            )
        }
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = modifier.fillMaxWidth(),
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            trailingIcon = trailingIcon,
            readOnly = readOnly,
            enabled = enabled,
            placeholder = placeholder,
            keyboardOptions = keyboardOptions,
            shape = FieldShape,
            colors = glassFieldColors()
        )
    }
}

@Composable
fun GlassTextFieldValue(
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
    // Floating pill label is AURORA_GLASS-only; other layouts (and the
    // pillLabel=false default) use the clean inset top label below.
    val usePillLabel = pillLabel && LocalLayoutStyle.current == LayoutStyle.AURORA_GLASS
    if (usePillLabel) {
        Box(modifier = modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 7.5.dp),
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                trailingIcon = trailingIcon,
                readOnly = readOnly,
                enabled = enabled,
                placeholder = placeholder,
                keyboardOptions = keyboardOptions,
                shape = FieldShape,
                colors = glassFieldColors()
            )
            GlassFieldTitle(
                text = label,
                modifier = Modifier.padding(start = 14.dp)
            )
        }
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = modifier.fillMaxWidth(),
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            trailingIcon = trailingIcon,
            readOnly = readOnly,
            enabled = enabled,
            placeholder = placeholder,
            keyboardOptions = keyboardOptions,
            shape = FieldShape,
            colors = glassFieldColors()
        )
    }
}

@Composable
private fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Glass.TextPrimary,
    unfocusedTextColor = Glass.TextPrimary,
    disabledTextColor = Glass.TextMuted,
    focusedBorderColor = Glass.Cyan,
    unfocusedBorderColor = Glass.TextMuted.copy(alpha = 0.45f),
    disabledBorderColor = Glass.TextMuted.copy(alpha = 0.25f),
    focusedLabelColor = Glass.Cyan,
    unfocusedLabelColor = Glass.TextSecondary,
    disabledLabelColor = Glass.TextMuted,
    focusedPlaceholderColor = Glass.TextMuted,
    unfocusedPlaceholderColor = Glass.TextMuted,
    cursorColor = Glass.Cyan,
    focusedContainerColor = Glass.Canvas.copy(alpha = 0.55f),
    unfocusedContainerColor = Glass.Canvas.copy(alpha = 0.35f),
    disabledContainerColor = Glass.Canvas.copy(alpha = 0.22f),
    disabledTrailingIconColor = Glass.TextMuted
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassDropdown(
    label: String,
    options: List<String>,
    selected: String,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    labelMapper: (String) -> String = { it },
    pillLabel: Boolean = false
) {
    var expanded by remember(options, selected) { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        if (pillLabel) {
            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = labelMapper(selected),
                    onValueChange = {},
                    readOnly = true,
                    enabled = enabled,
                    label = null,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    singleLine = true,
                    shape = FieldShape,
                    colors = glassFieldColors(),
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled)
                        .fillMaxWidth()
                        .padding(top = 7.5.dp)
                )
                GlassFieldTitle(
                    text = label,
                    modifier = Modifier.padding(start = 14.dp)
                )
            }
        } else {
            OutlinedTextField(
                value = labelMapper(selected),
                onValueChange = {},
                readOnly = true,
                enabled = enabled,
                label = { Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                singleLine = true,
                shape = FieldShape,
                colors = glassFieldColors(),
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled)
                    .fillMaxWidth()
            )
        }
        ExposedDropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false },
            containerColor = Glass.CanvasElevated
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = labelMapper(option),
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

@Composable
fun GlassCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = ChipShape
    Row(
        modifier = modifier
            .clip(shape)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = Glass.Primary,
                uncheckedColor = Glass.TextMuted,
                // onPrimary tracks the palette (pale on violet at night,
                // white on cobalt by day); TextPrimary would be dark-on-
                // cobalt and illegible in light mode.
                checkmarkColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = Glass.TextPrimary,
            fontSize = 13.sp
        )
    }
}

@Composable
fun GlassRadio(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = ChipShape
    Row(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = Glass.Cyan,
                unselectedColor = Glass.TextMuted
            ),
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = if (selected) Glass.TextPrimary else Glass.TextSecondary,
            fontSize = 13.sp
        )
    }
}

@Composable
fun SpringVisibility(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(110)) + expandVertically(animationSpec = tween(120)),
        exit = fadeOut(animationSpec = tween(90)) + shrinkVertically(animationSpec = tween(110))
    ) {
        content()
    }
}

@Composable
fun GlassToggleChip(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = ChipShape
    val fill = remember(checked) {
        if (checked) Glass.Cyan.copy(alpha = 0.14f) else Glass.Canvas.copy(alpha = 0.35f)
    }
    val border = remember(checked) {
        BorderStroke(
            1.dp,
            if (checked) Glass.Cyan.copy(alpha = 0.6f) else Glass.TextMuted.copy(alpha = 0.45f)
        )
    }
    Row(
        modifier = modifier
            .padding(top = 6.dp)
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(fill, shape)
            .border(border, shape)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = Glass.Cyan,
                uncheckedColor = Glass.TextMuted,
                checkmarkColor = Glass.Canvas
            ),
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = if (checked) Glass.TextPrimary else Glass.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GlassHighlightBadge(
    text: String,
    tone: Color = Glass.Cyan,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val shape = ChipShape
    val fill = remember(tone) { tone.copy(alpha = 0.12f) }
    val border = remember(tone) { BorderStroke(1.dp, tone.copy(alpha = 0.38f)) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill, shape)
            .border(border, shape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leadingIcon != null) {
            leadingIcon()
        }
        Text(
            text = text,
            color = tone,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun CollapsibleSection(
    title: String,
    subtitle: String? = null,
    initiallyExpanded: Boolean = false,
    resetKey: Any = title,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember(title, resetKey) { mutableStateOf(initiallyExpanded) }
    val shape = CardShape
    val border = remember { BorderStroke(1.dp, Glass.TextMuted.copy(alpha = 0.28f)) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Glass.Canvas.copy(alpha = 0.42f), shape)
            .border(border, shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Glass.Cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (!subtitle.isNullOrBlank() && !expanded) {
                    Text(
                        text = subtitle,
                        color = Glass.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = Glass.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        SpringVisibility(expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimatedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    // Track and selected indicator are both full pills (CircleShape).
    val outerShape = ShapeTokens.pill
    val tabShape = ShapeTokens.pill
    val border = remember(Glass.TextMuted) { BorderStroke(1.dp, Glass.TextMuted.copy(alpha = 0.25f)) }
    val tabCount = tabs.size.coerceAtLeast(1)
    val coercedSelected = if (tabs.isEmpty()) 0 else selectedIndex.coerceIn(0, tabs.lastIndex)
    // Tactile pulse on the newly selected pill: fast pop out, springy settle.
    val pillScale = remember { Animatable(1f) }
    LaunchedEffect(selectedIndex) {
        pillScale.snapTo(1f)
        pillScale.animateTo(1.06f, tween(90))
        pillScale.animateTo(
            1f,
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(Glass.CanvasVariant, outerShape)
            .border(border, outerShape)
            .padding(4.dp)
    ) {
        val spacing = 4.dp
        val tabWidth = (maxWidth - spacing * (tabCount - 1)) / tabCount
        val indicatorSpring = spring<Dp>(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        )
        val indicatorOffset by animateDpAsState(
            targetValue = (tabWidth + spacing) * coercedSelected,
            animationSpec = indicatorSpring,
            label = "AnimatedTabsIndicatorOffset"
        )
        val indicatorWidth by animateDpAsState(
            targetValue = tabWidth,
            animationSpec = indicatorSpring,
            label = "AnimatedTabsIndicatorWidth"
        )
        if (tabs.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(indicatorWidth)
                    .height(44.dp)
                    .clip(tabShape)
                    .background(Glass.Primary, tabShape)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing)
        ) {
            tabs.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(tabShape)
                        .semantics { this.selected = selected }
                        .clickable(role = Role.Tab) { onSelect(idx) }
                        .graphicsLayer {
                            if (selected) {
                                scaleX = pillScale.value
                                scaleY = pillScale.value
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        // onPrimary tracks the palette (pale ink on violet at
                        // night, white on cobalt by day) and keeps the
                        // selected tab legible in both modes.
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            Glass.TextSecondary
                        },
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
