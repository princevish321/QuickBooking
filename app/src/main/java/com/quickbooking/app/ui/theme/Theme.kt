package com.quickbooking.app.ui.theme

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.pow

/**
 * User theme preference. [SYSTEM] follows the Android day/night setting;
 * [LIGHT] / [DARK] pin an explicit palette. Persisted via [ThemePrefs].
 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * Active [LayoutStyle] for the composition subtree. Defaults to
 * [LayoutStyle.AURORA_GLASS] so callers that never set a layout (slot
 * activities, previews) keep the original visuals; [QuickBookingTheme]
 * provides the collected preference for the main nav host.
 */
val LocalLayoutStyle = staticCompositionLocalOf { LayoutStyle.AURORA_GLASS }

/** True when [mode] resolves to the dark palette given the system setting. */
fun resolveDarkMode(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** Light-appearance (dark icons on light bar) is wanted only in day mode. */
internal fun lightStatusBarAppearance(darkTheme: Boolean): Boolean = !darkTheme

/**
 * Canonical Super Liquid Glass colour tokens. GlassLight / GlassDark below
 * are built from these values so the ambient canvas, panels and text stay
 * in lockstep with the spec.
 */
object SuperLiquidGlass {
    val DayCanvasStart = Color(0xFFE4EDF8)
    val DayCanvasEnd = Color(0xFFD5E2F2)
    val NightCanvasStart = Color(0xFF060A11)
    val NightCanvasEnd = Color(0xFF0C1422)
    val DayPanel = Color(0xB8FFFFFF)
    val NightPanel = Color(0xAD131D2E)
    val DayTextPrimary = Color(0xFF0A1220)
    val DayTextSecondary = Color(0xFF263447)
    val NightTextPrimary = Color(0xFFF8FAFC)
    val NightTextSecondary = Color(0xFFCBD5E1)
    val DayCtaText = Color.White
    val NightCtaText = Color(0xFF04131A)
    val DayBorder = Color(0xFFC4D4E8)
    val DayOrbStart = Color(0xFFBAE6FD)
    val DayOrbEnd = Color(0xFFDDD6FE)
    val NightOrbStart = Color(0xFF38BDF8)
    val NightOrbEnd = Color(0xFF818CF8)
    val SpecularBorderWidth = 1.25.dp
}

/** sRGB channel linearization for WCAG relative luminance. */
private fun linearizeChannel(c: Double): Double =
    if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

/** WCAG relative luminance of [color] (alpha ignored; see [contrastRatio]). */
fun luminanceOf(color: Color): Double {
    val r = linearizeChannel(color.red.toDouble())
    val g = linearizeChannel(color.green.toDouble())
    val b = linearizeChannel(color.blue.toDouble())
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/**
 * WCAG contrast ratio between [foreground] and [background]. A translucent
 * foreground is first composited over the background.
 */
fun contrastRatio(foreground: Color, background: Color): Double {
    val composited = if (foreground.alpha < 1f) {
        val a = foreground.alpha.toDouble()
        val inv = 1.0 - a
        Color(
            red = (foreground.red * a + background.red * inv).toFloat(),
            green = (foreground.green * a + background.green * inv).toFloat(),
            blue = (foreground.blue * a + background.blue * inv).toFloat(),
            alpha = 1f
        )
    } else {
        foreground
    }
    val l1 = luminanceOf(composited)
    val l2 = luminanceOf(background)
    val lighter = maxOf(l1, l2)
    val darker = minOf(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
}

enum class SystemBarKind { LIGHT, DARK }

fun systemBarKindFor(darkTheme: Boolean): SystemBarKind =
    if (darkTheme) SystemBarKind.DARK else SystemBarKind.LIGHT

fun statusBarScrimColor(darkTheme: Boolean): Color = if (darkTheme) Color(0xFF070C14).copy(alpha = 0.65f) else Color.White.copy(alpha = 0.65f)

fun statusScrimHeightPx(statusBarHeightPx: Float, extraPx: Float): Float = (statusBarHeightPx + extraPx).coerceAtLeast(extraPx)

fun Activity.isDarkThemeResolved(): Boolean = resolveDarkMode(ThemePrefs.load(this), (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES)

/**
 * Applies transparent edge-to-edge system bars matching [darkTheme]: light
 * style (dark scrim handles) by day, dark style by night, for both the
 * status and navigation bars, then syncs the appearance flags.
 */
fun Activity.applyThemeSystemBars(darkTheme: Boolean) {
    val component = this as? ComponentActivity ?: return
    val style = when (systemBarKindFor(darkTheme)) {
        SystemBarKind.LIGHT -> SystemBarStyle.light(
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT
        )
        SystemBarKind.DARK -> SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
    }
    component.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    val window = component.window
    window.statusBarColor = android.graphics.Color.TRANSPARENT
    window.navigationBarColor = android.graphics.Color.TRANSPARENT
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.isAppearanceLightStatusBars = lightStatusBarAppearance(darkTheme)
    controller.isAppearanceLightNavigationBars = lightStatusBarAppearance(darkTheme)
}

/**
 * One full colour palette. Mirrors EVERY field the [Glass] facade exposes
 * (same names, same order) so the facade can delegate to the active palette;
 * [dark] is an extra discriminator for components that need mode-specific
 * treatment (brushes, vignettes) and defaults to the night palette.
 */
data class GlassPalette(
    val Canvas: Color,
    val CanvasVariant: Color,
    val CanvasElevated: Color,
    val GlassTop: Color,
    val GlassBottom: Color,
    val GlassStroke: Color,
    val Primary: Color,
    val PrimaryVariant: Color,
    val Cyan: Color,
    val Emerald: Color,
    val Amber: Color,
    val Gold: Color,
    val Lightning: Color,
    val BorderStart: Color,
    val BorderEnd: Color,
    val TextPrimary: Color,
    val TextSecondary: Color,
    val TextMuted: Color,
    val Error: Color,
    val Success: Color,
    val Warning: Color,
    val dark: Boolean = true
)

/**
 * Night palette: the original Electric Midnight look, with the canvas family
 * shifted to the spec's #060A11 / #121C2D and the spec night text/accent
 * hexes. Everything not in the night spec keeps its current value.
 */
val GlassDark = GlassPalette(
    Canvas = Color(0xFF060A11),
    CanvasVariant = Color(0xFF0C1422),
    CanvasElevated = Color(0xFF131D2E),
    GlassTop = Color(0xAD131D2E),
    GlassBottom = Color(0xCC131D2E),
    GlassStroke = Color(0x33FFFFFF),
    Primary = Color(0xFF8B5CF6),
    PrimaryVariant = Color(0xFFA78BFA),
    Cyan = Color(0xFF00E5FF),
    Emerald = Color(0xFF10B981),
    Amber = Color(0xFFF5B544),
    Gold = Color(0xFFFFD700),
    Lightning = Color(0xFFFACC15),
    BorderStart = Color(0xFF00E5FF),
    BorderEnd = Color(0xFF8B5CF6),
    TextPrimary = Color(0xFFF8FAFC),
    TextSecondary = Color(0xFFCBD5E1),
    TextMuted = Color(0xFF9FB0C9),
    Error = Color(0xFFFF6B7A),
    Success = Color(0xFF10B981),
    Warning = Color(0xFFF5B544),
    dark = true
)

/**
 * Day palette per spec: canvas #E4EDF8 / #D5E2F2, cards #FFFFFF, borders
 * #C4D4E8, text #0A1220, secondary #2D3B4E, cobalt accent #0284C7,
 * emerald #059669. Semantic hues are darkened variants that stay legible
 * on white (amber/gold #B45309, error #DC2626, muted #44546B).
 */
val GlassLight = GlassPalette(
    Canvas = Color(0xFFE4EDF8),
    CanvasVariant = Color(0xFFD5E2F2),
    CanvasElevated = Color(0xFFFFFFFF),
    GlassTop = Color(0xB8FFFFFF),
    GlassBottom = Color(0xD9FFFFFF),
    GlassStroke = Color(0xFFC4D4E8),
    // Primary is the darker cobalt step: white text on it (selected tabs,
    // checkbox) measures ~5.9:1, while Cyan keeps the spec #0284C7 accent.
    Primary = Color(0xFF0369A1),
    PrimaryVariant = Color(0xFF0284C7),
    Cyan = Color(0xFF0284C7),
    Emerald = Color(0xFF059669),
    Amber = Color(0xFFB45309),
    Gold = Color(0xFFB45309),
    Lightning = Color(0xFFB45309),
    BorderStart = Color(0xFF0284C7),
    BorderEnd = Color(0xFF0369A1),
    TextPrimary = Color(0xFF0A1220),
    TextSecondary = Color(0xFF263447),
    TextMuted = Color(0xFF44546B),
    Error = Color(0xFFDC2626),
    Success = Color(0xFF059669),
    Warning = Color(0xFFB45309),
    dark = false
)

/**
 * Colour facade kept for every existing `Glass.X` call site. Each field is a
 * computed getter over the active [GlassPalette] held in snapshot state, so
 * applying a palette ([applyPalette]) recomposes readers and switches the
 * whole app day/night without touching any call site. Defaults to [GlassDark]
 * (the current night look) before any theme is applied.
 */
object Glass {
    private var palette by mutableStateOf(GlassDark)

    internal val currentPalette: GlassPalette
        get() = palette

    internal fun applyPalette(p: GlassPalette) {
        palette = p
    }

    val Canvas: Color get() = palette.Canvas
    val CanvasVariant: Color get() = palette.CanvasVariant
    val CanvasElevated: Color get() = palette.CanvasElevated

    val GlassTop: Color get() = palette.GlassTop
    val GlassBottom: Color get() = palette.GlassBottom
    val GlassStroke: Color get() = palette.GlassStroke

    val Primary: Color get() = palette.Primary
    val PrimaryVariant: Color get() = palette.PrimaryVariant
    val Cyan: Color get() = palette.Cyan
    val Emerald: Color get() = palette.Emerald
    val Amber: Color get() = palette.Amber

    val Gold: Color get() = palette.Gold
    val Lightning: Color get() = palette.Lightning

    // Legacy aliases kept for compatibility across the codebase (cyan -> violet)
    val BorderStart: Color get() = palette.BorderStart
    val BorderEnd: Color get() = palette.BorderEnd

    val TextPrimary: Color get() = palette.TextPrimary
    val TextSecondary: Color get() = palette.TextSecondary
    val TextMuted: Color get() = palette.TextMuted
    val Error: Color get() = palette.Error
    val Success: Color get() = palette.Success
    val Warning: Color get() = palette.Warning
}

object GlassVisuals {
    val Dots: VisualTransformation = VisualTransformation { text ->
        TransformedText(
            AnnotatedString("•".repeat(text.text.length)),
            OffsetMapping.Identity
        )
    }
}

private fun quickBookingColorScheme(palette: GlassPalette, dark: Boolean) =
    if (dark) {
        darkColorScheme(
            primary = palette.Primary,
            onPrimary = palette.TextPrimary,
            secondary = palette.Cyan,
            onSecondary = palette.Canvas,
            tertiary = palette.Emerald,
            background = palette.Canvas,
            onBackground = palette.TextPrimary,
            surface = palette.CanvasVariant,
            onSurface = palette.TextPrimary,
            surfaceVariant = palette.GlassTop,
            onSurfaceVariant = palette.TextSecondary,
            error = palette.Error,
            onError = palette.TextPrimary,
            outline = palette.GlassStroke
        )
    } else {
        lightColorScheme(
            primary = palette.Primary,
            onPrimary = Color.White,
            secondary = palette.Cyan,
            onSecondary = Color.White,
            tertiary = palette.Emerald,
            background = palette.Canvas,
            onBackground = palette.TextPrimary,
            surface = palette.CanvasElevated,
            onSurface = palette.TextPrimary,
            surfaceVariant = palette.CanvasVariant,
            onSurfaceVariant = palette.TextSecondary,
            error = palette.Error,
            onError = Color.White,
            outline = palette.GlassStroke
        )
    }

/**
 * App theme. [mode] is optional for call-site compatibility: when null the
 * saved preference from [ThemePrefs] is read (defaulting to SYSTEM) and
 * resolved against the system setting. The resolved palette is applied to
 * the [Glass] facade in a [SideEffect] so every `Glass.X` reader recomposes
 * on a day/night switch, and the Material3 scheme is derived from the same
 * palette. [layoutStyle] is provided via [LocalLayoutStyle]; the default
 * path renders exactly as before.
 */
@Composable
fun QuickBookingTheme(
    mode: ThemeMode? = null,
    layoutStyle: LayoutStyle = LayoutStyle.AURORA_GLASS,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val prefsMode = remember(context) { ThemePrefs.load(context) }
    val effectiveMode = mode ?: prefsMode
    val dark = resolveDarkMode(effectiveMode, systemDark)
    val palette = if (dark) GlassDark else GlassLight
    val view = LocalView.current
    LaunchedEffect(dark) {
        if (!view.isInEditMode) {
            (view.context as? Activity)?.applyThemeSystemBars(dark)
        }
    }
    SideEffect { Glass.applyPalette(palette) }
    // Day mode needs dark status/nav icons on the light canvas; the
    // system-following style enableEdgeToEdge() installs would leave
    // light icons invisible whenever the app palette overrides the
    // system setting, so re-apply from the effective palette here.
    SideEffect {
        if (!view.isInEditMode) {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = lightStatusBarAppearance(dark)
                controller.isAppearanceLightNavigationBars = lightStatusBarAppearance(dark)
            }
        }
    }
    val scheme = remember(palette, dark) { quickBookingColorScheme(palette, dark) }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalLayoutStyle provides layoutStyle) {
            content()
        }
    }
}
