package com.quickbooking.app.ui.slots

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceControlViewHost
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout

/**
 * Hosts one slot's live [WebView] in a [SurfaceControlViewHost] (API 30+,
 * public API: `SurfaceControlViewHost(context, display, hostToken)`,
 * `setView(view, w, h)`, `getSurfacePackage()`, `relayout(w, h)`, `release()`).
 *
 * While hosted, the WebView renders into its own SurfaceControl tree which
 * the main process binds into a 2x2 quadrant via
 * `SurfaceView.setChildSurfacePackage(pkg)` — true live hardware rendering,
 * zero bitmap encode/decode, zero disk I/O. Touch on the quadrant
 * SurfaceView is forwarded to the hosted hierarchy by the system via the
 * SurfacePackage input-transfer token (no manual injection needed).
 *
 * Foreground use is untouched: the engine only takes ownership of the
 * WebView from ON_STOP (slot backgrounded / grid visible) and hands it back
 * to its captured original parent on ON_START (Expand) with NO reload —
 * the same reparent-without-reload contract as OffscreenWebViewEngine.
 * If hosting fails, [attachOffscreenToHost] returns false and the caller
 * falls back to the VirtualDisplay/bitmap path. Never throws.
 */
@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.R)
class SurfaceControlViewHostEngine(
    private val context: Context,
    private val webView: WebView,
    val slot: Int
) {

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= 30

    @Volatile
    var isHosted: Boolean = false
        private set

    @Volatile
    var surfacePackage: SurfaceControlViewHost.SurfacePackage? = null
        private set

    /** Bumped on every successful attach/detach so the main-process client
     *  can dedup Binder polls (a fresh parcel copy per poll must NOT churn
     *  setChildSurfacePackage). Read via SlotSurfaceService. */
    @Volatile
    var hostGeneration: Long = 0L
        private set

    @Volatile
    var requestedWidthPx: Int = 0
        private set

    @Volatile
    var requestedHeightPx: Int = 0
        private set

    private var host: SurfaceControlViewHost? = null
    private var originalParent: ViewGroup? = null
    private var originalLayoutParams: ViewGroup.LayoutParams? = null
    private val placeholderView = FrameLayout(context).apply { visibility = View.GONE }
    private var touchDownTimeMs: Long = 0L
    private var origWidthPx: Int = 0
    private var origHeightPx: Int = 0
    private var origScale: Float = 1f

    /** Host buffer size actually used at attach (fullscreen WebView size).
     *  The grid scales this surface into its quadrant at the compositor
     *  level, so the page layout/scale never changes (no reflow, no
     *  meta-viewport zoom fights). */
    /** Invoked (main thread) after every successful relayout with the new
     *  pane size, so the owner can re-apply pane-matched WebView settings
     *  (auto-fit initial scale). */
    var onPaneSizeChanged: ((Int, Int) -> Unit)? = null

    /** Grid zoom pills (-1 out / 0 fit / +1 in), invoked on the main
     *  thread via the slot surface service. Wired by the booking screen
     *  to the WebView zoom APIs. */
    var onZoomCommand: ((Int) -> Unit)? = null

    @Volatile var hostWidthPx: Int = 0
    @Volatile var hostHeightPx: Int = 0


    init {
        SlotSurfaceRegistry.register(this)
    }

    /** Quadrant size relayed from the grid via [SlotSurfaceClient] ->
     *  SlotSurfaceService. Main thread only (Binder thread hops via handler
     *  in caller if needed; relayout is safe to request from any thread as
     *  ViewRootImpl queues it, but we call from the service binder thread —
     *  post to main looper to be safe). */
    fun setRequestedSize(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        if (widthPx == requestedWidthPx && heightPx == requestedHeightPx) return
        requestedWidthPx = widthPx
        requestedHeightPx = heightPx
        // Resize the hosted WebView to the grid cell via SCVH relayout —
        // the supported size path. (Compositor scaling is impossible:
        // the framework fits/crops the child only at bind time, the
        // slot-side SurfaceControl is released at handoff, and the
        // parcelled grid copy's is null; verified live via SF dumps —
        // without relayout, mode switches left stale geometry and the
        // surfaces dropped out of composition entirely = black tabs.)
        val doRelayout = Runnable {
            val h = host
            if (h != null && isHosted) {
                runCatching { h.relayout(widthPx, heightPx) }
                    .onFailure { Log.w(TAG, "relayout failed slot=$slot", it) }
                    .onSuccess {
                        Log.w(TAG, "relayout slot=$slot ${widthPx}x${heightPx}")
                        runCatching { onPaneSizeChanged?.invoke(widthPx, heightPx) }
                    }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) doRelayout.run()
        else Handler(Looper.getMainLooper()).post(doRelayout)
    }

    /** SCVH's CURRENT package instance (SCVH returns a fresh wrapper per
     *  getSurfacePackage() call; the instance captured at attach can hold
     *  a released control after handoff/relayout). */
    fun currentSurfacePackage(): SurfaceControlViewHost.SurfacePackage? {
        val fresh = runCatching { host?.getSurfacePackage() }.getOrNull()
        return fresh ?: surfacePackage
    }

    /**
     * Moves [webView] into the SurfaceControlViewHost surface tree.
     * Main thread only. Returns true when already hosted or on success.
     * On failure the WebView is restored to its original parent and false
     * is returned (caller uses the VirtualDisplay/bitmap fallback).
     */
    fun attachOffscreenToHost(): Boolean {
        if (!isSupported) return false
        if (isHosted) return true
        // Capture the foreground home first, before anything moves the WebView.
        originalParent = webView.parent as? ViewGroup
        originalLayoutParams = webView.layoutParams
        origWidthPx = webView.width
        origHeightPx = webView.height
        runCatching { origScale = webView.scale }.onFailure { origScale = 1f }
        return try {
            val displayManager =
                context.getSystemService(DisplayManager::class.java)
                    ?: return false.also { restoreToOriginalParent() }
            val display: Display =
                displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return false.also { restoreToOriginalParent() }
            // Null hostToken: the remote SurfaceView's token is dispatched to
            // us via onDispatchAttachedToWindow, enabling input transfer.
            val newHost = SurfaceControlViewHost(context, display, null as android.os.IBinder?)
            host = newHost
            val w = when {
                origWidthPx > 0 -> origWidthPx
                webView.width > 0 -> webView.width
                else -> DEFAULT_HOST_WIDTH_PX
            }
            val h = when {
                origHeightPx > 0 -> origHeightPx
                webView.height > 0 -> webView.height
                else -> DEFAULT_HOST_HEIGHT_PX
            }
            hostWidthPx = w
            hostHeightPx = h
            // A View may have only one parent: detach from the foreground
            // hierarchy before joining the windowless host hierarchy.
            (webView.parent as? ViewGroup)?.removeView(webView)
            newHost.setView(webView, w, h)
            surfacePackage = newHost.getSurfacePackage()
            val hosted = surfacePackage != null && newHost.getView() === webView
            if (!hosted) {
                Log.w(TAG, "SCVH host did not take WebView slot=$slot")
                runCatching { newHost.setView(placeholderView, 1, 1) }
                runCatching { newHost.release() }
                host = null
                clearPackage()
                restoreToOriginalParent()
                return false
            }
            isHosted = true
            requestedWidthPx = 0
            requestedHeightPx = 0
            hostGeneration++
            Log.w(TAG, "SCVH hosted slot=$slot size=${w}x$h orig=${origWidthPx}x${webView.height} scale0=$origScale gen=$hostGeneration")
            // No zoom/layout changes: grid scales the surface (compositor).
            true
        } catch (t: Throwable) {
            Log.w(TAG, "attachOffscreenToHost failed slot=$slot; restoring WebView", t)
            runCatching { host?.setView(placeholderView, 1, 1) }
            runCatching { host?.release() }
            host = null
            clearPackage()
            isHosted = false
            restoreToOriginalParent()
            false
        }
    }

    /**
     * Hands the WebView back to its captured foreground parent (Expand /
     * tab switch) WITHOUT reloading: the browser state, DOM, timers and
     * automation scripts are untouched. Main thread only. Returns true when
     * not hosted or when restored. Never throws.
     */
    fun detachToForeground(): Boolean {
        if (!isHosted) return true
        isHosted = false
        runCatching { host?.setView(placeholderView, 1, 1) }
            .onFailure { Log.w(TAG, "SCVH placeholder swap failed slot=$slot", it) }
        runCatching { host?.release() }
        host = null
        clearPackage()
        hostGeneration++
        val restored = restoreToOriginalParent()
        originalParent = null
        originalLayoutParams = null
        if (!restored) {
            Log.w(TAG, "detachToForeground: WebView not re-added slot=$slot parent=${webView.parent}")
        } else {
            Log.w(TAG, "SCVH detached slot=$slot restored=$restored")
        }
        return restored
    }

    /** Detach (when hosted), unregister and release. Idempotent. */
    fun release() {
        runCatching { if (isHosted) detachToForeground() }
        runCatching { host?.release() }
        host = null
        clearPackage()
        isHosted = false
        SlotSurfaceRegistry.unregister(this)
    }

    /** Fallback touch injection for OEMs without input-transfer forwarding.
     *  Coordinates are normalized 0..1 in quadrant space. Dispatches a
     *  synthesized single-pointer MotionEvent into the WebView. Main thread.
     *  The grid normally relies on system input transfer and does NOT call
     *  this; it exists so direct quadrant interaction still works if the
     *  embedded input channel is unavailable. */
    fun dispatchTouch(normalizedX: Float, normalizedY: Float, action: Int) {
        if (!isHosted) return
        runCatching {
            val w = webView.width.takeIf { it > 0 } ?: requestedWidthPx
            val h = webView.height.takeIf { it > 0 } ?: requestedHeightPx
            if (w <= 0 || h <= 0) return
            val x = normalizedX.coerceIn(0f, 1f) * w
            val y = normalizedY.coerceIn(0f, 1f) * h
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) touchDownTimeMs = now
            val ev = MotionEvent.obtain(
                touchDownTimeMs, now, action, x, y, 1.0f, 1.0f, 0, 0f, 0f, 0, 0
            )
            webView.dispatchTouchEvent(ev)
            ev.recycle()
        }
    }

    /** Multi-pointer touch forwarding (pinch-to-zoom): builds a real
     *  multi-pointer MotionEvent in WebView-local px from normalized
     *  quadrant coords. Main thread. */
    fun dispatchTouchMulti(
        action: Int,
        actionIndex: Int,
        downTimeMs: Long,
        eventTimeMs: Long,
        normalizedXs: FloatArray,
        normalizedYs: FloatArray,
        pointerIds: IntArray
    ) {
        if (!isHosted) return
        runCatching {
            val w = webView.width.takeIf { it > 0 } ?: requestedWidthPx
            val h = webView.height.takeIf { it > 0 } ?: requestedHeightPx
            if (w <= 0 || h <= 0) return
            val n = minOf(normalizedXs.size, normalizedYs.size, pointerIds.size)
            if (n <= 0) return
            // Latch the gesture downTime (master audit R3b): the single-touch
            // path only sets it on ACTION_DOWN, so after a pinch it carried a
            // stale/epoch value into resumed moves (jump/long-press artefacts).
            if (downTimeMs > 0L) touchDownTimeMs = downTimeMs
            // ACTION_POINTER_DOWN/UP need actionIndex packed into the action
            // word; forwarding the bare masked action misidentifies the
            // lifting finger (master audit R3a).
            val packedAction = if (
                action == MotionEvent.ACTION_POINTER_DOWN ||
                action == MotionEvent.ACTION_POINTER_UP
            ) {
                action or (actionIndex.coerceIn(0, n - 1) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            } else {
                action
            }
            val props = Array(n) { i ->
                MotionEvent.PointerProperties().apply {
                    id = pointerIds[i]
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                }
            }
            val coords = Array(n) { i ->
                MotionEvent.PointerCoords().apply {
                    x = normalizedXs[i].coerceIn(0f, 1f) * w
                    y = normalizedYs[i].coerceIn(0f, 1f) * h
                    pressure = 1.0f
                    size = 1.0f
                }
            }
            val ev = MotionEvent.obtain(
                downTimeMs, eventTimeMs, packedAction, n, props, coords,
                0, 0, 1.0f, 1.0f, 0, 0, 0, 0
            )
            try {
                webView.dispatchTouchEvent(ev)
            } finally {
                ev.recycle()
            }
        }.onFailure {
            Log.w(TAG, "dispatchTouchMulti failed slot=$slot", it)
        }
    }

    /** Zoom the hosted WebView so its fullscreen layout fits [hostWidthPx]:
     *  desired scale = origScale * hostWidth / origWidth. zoomIn/zoomOut
     *  step by ~10% in Chromium, hence the bounded loops. */
    private fun adjustZoomToFit(hostWidthPx: Int) {
        if (origWidthPx <= 0 || hostWidthPx <= 0) return
        val desired = (origScale * hostWidthPx.toFloat() / origWidthPx.toFloat())
            .coerceIn(0.1f, origScale)
        adjustZoomToScale(desired)
    }

    private fun adjustZoomToScale(desired: Float) {
        runCatching {
            var guard = 0
            while (webView.scale > desired * 1.03f && guard++ < 40) {
                if (!webView.zoomOut()) break
            }
            guard = 0
            while (webView.scale < desired * 0.97f && guard++ < 40) {
                if (!webView.zoomIn()) break
            }
            Log.w(TAG, "SCVH zoom slot=$slot scale=${webView.scale} desired=$desired")
        }
    }

    private fun clearPackage() {
        runCatching { surfacePackage?.release() }
        surfacePackage = null
    }

    /** Retry re-parenting to the captured foreground parent (Expand safety
     *  net if detach raced Compose). Returns true when parented correctly. */
    fun retryRestore(): Boolean {
        if (isHosted) return false
        if (webView.parent != null) return true
        return restoreToOriginalParent()
    }

    private fun restoreToOriginalParent(): Boolean {
        val parent = originalParent ?: return false
        if (webView.parent === parent) return true
        return try {
            (webView.parent as? ViewGroup)?.removeView(webView)
            parent.addView(
                webView,
                originalLayoutParams ?: ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            webView.parent === parent
        } catch (t: Throwable) {
            Log.w(TAG, "restore to original parent failed slot=$slot", t)
            false
        }
    }

    companion object {
        private const val TAG = "QBSVHEngine"
        private const val DEFAULT_HOST_WIDTH_PX = 540
        private const val DEFAULT_HOST_HEIGHT_PX = 960
    }
}
