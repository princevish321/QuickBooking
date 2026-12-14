package com.quickbooking.app.ui.slots

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.Window

/**
 * Unlocks the device's highest supported display refresh rate (60/90/120/
 * 144+ Hz) instead of capping at 60/90:
 * - picks the supported mode with max refreshRate at the CURRENT physical
 *   width×height (falling back to all modes when none match),
 * - sets `preferredDisplayModeId` + `preferredRefreshRate` (API 30+) on the
 *   window,
 * - votes for the high frame-rate category on the decor view (API 31+,
 *   relevant to Android 15+/16+/17 ARR defaults).
 * Pure mode selection ([selectBestMode]) is JVM-unit-testable with fake
 * [ModeInfo] values; all Android calls are guarded and never throw.
 */
object DisplayRefresh {

    data class ModeInfo(
        val modeId: Int,
        val widthPx: Int,
        val heightPx: Int,
        val refreshRate: Float
    )

    /** Highest-refresh mode at the current physical size; falls back to the
     *  highest-refresh mode overall. Ties break to the lowest mode id. */
    fun selectBestMode(
        modes: List<ModeInfo>,
        currentWidthPx: Int,
        currentHeightPx: Int
    ): ModeInfo? {
        if (modes.isEmpty()) return null
        val sameSize = modes.filter { it.widthPx == currentWidthPx && it.heightPx == currentHeightPx }
        val pool = if (sameSize.isNotEmpty()) sameSize else modes
        return pool.sortedWith(
            compareByDescending<ModeInfo> { it.refreshRate }.thenBy { it.modeId }
        ).firstOrNull()
    }

    /** Max refresh rate (Hz) of the default display at its current physical
     *  size, or 0f when unavailable. */
    fun maxRefreshRate(context: Context): Float {
        return try {
            val display = defaultDisplay(context) ?: return 0f
            val mode = display.mode ?: return 0f
            val best = selectBestMode(
                modes = display.supportedModes.map {
                    ModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
                },
                currentWidthPx = mode.physicalWidth,
                currentHeightPx = mode.physicalHeight
            )
            best?.refreshRate ?: 0f
        } catch (t: Throwable) {
            Log.w(TAG, "maxRefreshRate failed", t)
            0f
        }
    }

    /** Applies max-refresh window attributes + ARR high-rate vote. Returns
     *  the applied refresh rate (Hz), 0f when nothing could be applied.
     *  Safe to call repeatedly (onCreate + onConfigurationChanged). */
    @Suppress("DEPRECATION")
    fun applyMaxRefreshRate(window: Window, context: Context): Float {
        return try {
            val display = defaultDisplay(context) ?: return 0f
            val mode = display.mode ?: return 0f
            val best = selectBestMode(
                modes = display.supportedModes.map {
                    ModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
                },
                currentWidthPx = mode.physicalWidth,
                currentHeightPx = mode.physicalHeight
            ) ?: return 0f
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = best.modeId
                if (Build.VERSION.SDK_INT >= 30) {
                    preferredRefreshRate = best.refreshRate
                }
            }
            // ARR high-rate vote: View.setRequestedFrameRate is API 35+ and
            // absent from compileSdk 34 stubs, so invoke reflectively (the
            // device runs API 37; older runtimes simply no-op via runCatching).
            voteHighFrameRateCategory(window.decorView)
            Log.w(TAG, "max refresh applied rate=${best.refreshRate} mode=${best.modeId} " +
                "size=${best.widthPx}x${best.heightPx}")
            best.refreshRate
        } catch (t: Throwable) {
            Log.w(TAG, "applyMaxRefreshRate failed", t)
            0f
        }
    }

    /** Votes for the high frame-rate category on [view] via reflection
     *  (API 35+ `View.setRequestedFrameRate(-1f)`; category HIGH == -1f).
     *  No-op on older runtimes; never throws. */
    fun voteHighFrameRateCategory(view: android.view.View) {
        if (Build.VERSION.SDK_INT < 35) return
        runCatching {
            val m = view.javaClass.getMethod(
                "setRequestedFrameRate", Float::class.javaPrimitiveType
            )
            m.invoke(view, -1f)
        }
    }

    /** Sets a Surface's frame-rate vote to [refreshRateHz] (API 30+).
     *  No-op for rate <= 0 or below API 30; never throws. */
    fun setSurfaceFrameRate(surface: Surface?, refreshRateHz: Float) {
        if (Build.VERSION.SDK_INT < 30 || surface == null || refreshRateHz <= 0f) return
        runCatching {
            surface.setFrameRate(
                refreshRateHz,
                Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                Surface.CHANGE_FRAME_RATE_ALWAYS
            )
        }.onFailure { Log.w(TAG, "setFrameRate failed rate=$refreshRateHz", it) }
    }

    private fun defaultDisplay(context: Context): Display? =
        runCatching {
            val dm = context.getSystemService(DisplayManager::class.java) ?: return null
            @Suppress("DEPRECATION")
            (dm.getDisplay(Display.DEFAULT_DISPLAY)
                ?: (context as? android.app.Activity)?.windowManager?.defaultDisplay)
        }.getOrNull()

    private const val TAG = "QBRefreshRate"
}
