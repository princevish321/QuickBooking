package com.quickbooking.app

import com.quickbooking.app.ui.webview.IrctcBrowserStealthConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM contract tests for [IrctcBrowserStealthConfig.viewportJs]
 * (ui.webview): grid/expanded meta-viewport contents and the
 * touch-action neutralization rule.
 *
 * These complement IrctcBrowserStealthTest's earlier width checks with
 * the zoom-range contract (maximum-scale=4.0 in both modes,
 * minimum-scale=0.5 expanded, user-scalable=yes in both) and the
 * `touch-action: ... pinch-zoom` style rule stamped by the same JS.
 *
 * Pinch forwarding itself (WebView gesture handling for the stamped
 * meta/style) is Android-bound and intentionally not exercised here;
 * the JS string contract is what is pinned.
 */
class IrctcViewportContractTest {

    @Test
    fun viewportJsGridContainsWidth1280MaximumScale4AndScalableYes() {
        val viewport = IrctcBrowserStealthConfig.viewportJs(grid = true)
        assertTrue("grid viewport must contain width=1280: $viewport", viewport.contains("width=1280"))
        assertTrue(
            "grid viewport must contain maximum-scale=4.0: $viewport",
            viewport.contains("maximum-scale=4.0")
        )
        assertTrue(
            "grid viewport must contain user-scalable=yes: $viewport",
            viewport.contains("user-scalable=yes")
        )
    }

    @Test
    fun viewportJsExpandedContains1280AndZoomRange() {
        val viewport = IrctcBrowserStealthConfig.viewportJs(grid = false)
        assertTrue(
            "expanded viewport must contain width=1280: $viewport",
            viewport.contains("width=1280")
        )
        assertTrue(
            "expanded viewport must contain minimum-scale=0.25: $viewport",
            viewport.contains("minimum-scale=0.25")
        )
        assertTrue(
            "expanded viewport must contain maximum-scale=4.0: $viewport",
            viewport.contains("maximum-scale=4.0")
        )
        assertTrue(
            "expanded viewport must contain user-scalable=yes: $viewport",
            viewport.contains("user-scalable=yes")
        )
    }

    @Test
    fun viewportJsGridDoesNotUseDeviceWidth() {
        val viewport = IrctcBrowserStealthConfig.viewportJs(grid = true)
        assertFalse(
            "grid viewport must not contain width=device-width: $viewport",
            viewport.contains("width=device-width")
        )
    }

    @Test
    fun viewportJsExpandedDoesNotUseFixed980Width() {
        val viewport = IrctcBrowserStealthConfig.viewportJs(grid = false)
        assertFalse(
            "expanded viewport must not contain width=980: $viewport",
            viewport.contains("width=980")
        )
    }

    @Test
    fun viewportJsContainsTouchActionPinchZoomNeutralizationInBothModes() {
        for (grid in listOf(true, false)) {
            val viewport = IrctcBrowserStealthConfig.viewportJs(grid = grid)
            assertTrue(
                "viewportJs(grid=$grid) must stamp a touch-action rule: $viewport",
                viewport.contains("touch-action")
            )
            assertTrue(
                "viewportJs(grid=$grid) touch-action rule must allow pinch-zoom: $viewport",
                viewport.contains("pinch-zoom")
            )
        }
    }
}
