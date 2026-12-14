package com.quickbooking.app.ui.webview

import android.webkit.WebView
import kotlin.math.roundToInt

/**
 * Auto-fit page scaling + pinch-zoom configuration for every slot
 * WebView (grid panes and expanded view share the same WebView).
 *
 * The page is laid out with a wide viewport + overview fit so almost
 * the entire width fits the pane with zero horizontal clipping by
 * default, an initial scale matched to the pane/screen ratio is
 * applied (recomputed on every grid relayout), and pinch-to-zoom is
 * enabled without on-screen zoom buttons.
 */
object WebViewAutoFit {

    data class Plan(
        val useWideViewPort: Boolean,
        val loadWithOverviewMode: Boolean,
        val supportZoom: Boolean,
        val builtInZoomControls: Boolean,
        val displayZoomControls: Boolean,
        val initialScalePercent: Int
    )

    /** Canonical desktop layout width the viewport override targets. */
    const val VIEWPORT_LAYOUT_WIDTH_PX = 1280

    /**
     * Overview scale for a pane: pages are laid out at
     * [VIEWPORT_LAYOUT_WIDTH_PX] (see the DOM viewport override), so the
     * fit percent is `paneWidthPx / 1280 * 100`, clamped to [35, 100]. A
     * fullscreen pane (pane == screen) is 100 (no scaling — expanded
     * view); a 354px quadrant floors at 35, a 748px stacked pane at 58.
     */
    fun overviewScalePercent(
        paneWidthPx: Int,
        paneHeightPx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): Int {
        if (paneWidthPx <= 0 || paneHeightPx <= 0 || screenWidthPx <= 0 || screenHeightPx <= 0) {
            return 100
        }
        if (paneWidthPx >= screenWidthPx) return 100
        return (paneWidthPx.toFloat() / VIEWPORT_LAYOUT_WIDTH_PX.toFloat() * 100f)
            .roundToInt()
            .coerceIn(35, 100)
    }

    fun planForPane(
        paneWidthPx: Int,
        paneHeightPx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): Plan = Plan(
        useWideViewPort = true,
        loadWithOverviewMode = true,
        supportZoom = true,
        builtInZoomControls = true,
        displayZoomControls = false,
        initialScalePercent = overviewScalePercent(
            paneWidthPx, paneHeightPx, screenWidthPx, screenHeightPx
        )
    )

    /** Applies [plan] to [webView]. `WebView.setInitialScale` takes effect
     *  on the next page load; callers re-apply on pane relayout so future
     *  loads open at the pane's fit scale. Never throws. */
    fun applyTo(webView: WebView, plan: Plan) {
        runCatching {
            val settings = webView.settings
            settings.useWideViewPort = plan.useWideViewPort
            settings.loadWithOverviewMode = plan.loadWithOverviewMode
            settings.setSupportZoom(plan.supportZoom)
            settings.builtInZoomControls = plan.builtInZoomControls
            settings.displayZoomControls = plan.displayZoomControls
            webView.setInitialScale(plan.initialScalePercent)
        }
    }
}
