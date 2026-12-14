package com.quickbooking.app.ui.slots

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.SurfaceControlViewHost

/**
 * Runs in each isolated `:slotN` process (one concrete subclass per slot,
 * declared in the manifest with android:process=":slotN"). Serves this
 * process's live [SurfaceControlViewHost.SurfacePackage] to the main-process
 * [SlotSurfaceClient] via Binder so each 2x2 grid quadrant binds its
 * SurfaceView to the slot's real WebView surface at 60-120 FPS.
 *
 * The actual host/engine lives in the slot screen
 * ([SurfaceControlViewHostEngine], registered in [SlotSurfaceRegistry]);
 * this service only relays: package retrieval, quadrant-binding latching,
 * quadrant size (for relayout), and fallback touch injection.
 *
 * API 30+ only: on older platforms getSurfacePackage returns null and the
 * grid uses the bitmap-preview fallback (never a text card).
 */
open class SlotSurfaceService : Service() {

    /** Which slot this service instance belongs to (1..4). Concrete
     *  subclasses override; the base class itself is never declared. */
    open val serviceSlot: Int = 0

    private val binder = SlotSurfaceBinder()

    override fun onBind(intent: Intent): IBinder = binder

    override fun onUnbind(intent: Intent): Boolean {
        // Started services are kept alive by SlotActivities (stopService in
        // onDestroy); a bound-only instance can stop when the grid unbinds.
        runCatching { stopSelf() }
        return true
    }

    inner class SlotSurfaceBinder : SlotSurfaceStub() {
        override fun getSurfacePackage(slot: Int): SurfaceControlViewHost.SurfacePackage? {
            if (Build.VERSION.SDK_INT < 30) return null
            // Only ever serve this process's own slot, whatever was asked.
            val engine = SlotSurfaceRegistry.engineFor(serviceSlot) ?: return null
            if (!engine.isHosted) return null
            return try {
                engine.currentSurfacePackage()
            } catch (t: Throwable) {
                Log.w("QBSurfaceSvc", "getSurfacePackage failed slot=$serviceSlot", t)
                null
            }
        }

        override fun setSurfaceBound(slot: Int, bound: Boolean) {
            // Latch only: hosting itself happens on the slot screen's
            // ON_STOP (WebView reparent). Nothing to do here beyond logging;
            // the package becomes available once hosted.
            if (bound) {
                Log.d("QBSurfaceSvc", "grid bound slot=$serviceSlot hosted=${SlotSurfaceRegistry.engineFor(serviceSlot)?.isHosted}")
            }
        }

        override fun setSurfaceSize(slot: Int, widthPx: Int, heightPx: Int) {
            SlotSurfaceRegistry.engineFor(serviceSlot)?.setRequestedSize(widthPx, heightPx)
        }

        override fun getSurfaceGeneration(slot: Int): Long {
            return SlotSurfaceRegistry.engineFor(serviceSlot)?.hostGeneration ?: -1L
        }

        override fun getSurfaceSize(slot: Int): Long {
            val engine = SlotSurfaceRegistry.engineFor(serviceSlot) ?: return 0L
            val w = engine.hostWidthPx.toLong()
            val h = engine.hostHeightPx.toLong()
            return if (w > 0 && h > 0) (w shl 32) or h else 0L
        }

        override fun forwardTouchEvent(slot: Int, x: Float, y: Float, action: Int) {
            val engine = SlotSurfaceRegistry.engineFor(serviceSlot) ?: return
            android.os.Handler(mainLooper).post {
                runCatching { engine.dispatchTouch(x, y, action) }
            }
        }

        override fun forwardTouchMulti(
            slot: Int, action: Int, actionIndex: Int, downTimeMs: Long, eventTimeMs: Long,
            xs: FloatArray, ys: FloatArray, ids: IntArray
        ) {
            val engine = SlotSurfaceRegistry.engineFor(serviceSlot) ?: return
            android.os.Handler(mainLooper).post {
                runCatching {
                    engine.dispatchTouchMulti(action, actionIndex, downTimeMs, eventTimeMs, xs, ys, ids)
                }
            }
        }

        override fun zoomCommand(slot: Int, direction: Int) {
            val engine = SlotSurfaceRegistry.engineFor(serviceSlot) ?: return
            android.os.Handler(mainLooper).post {
                runCatching { engine.onZoomCommand?.invoke(direction) }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    companion object {
        /** Concrete service class for [slot] (manifest-declared per process). */
        fun serviceClassFor(slot: Int): Class<*> = when (slot) {
            1 -> SlotSurfaceService1::class.java
            2 -> SlotSurfaceService2::class.java
            3 -> SlotSurfaceService3::class.java
            else -> SlotSurfaceService4::class.java
        }
    }
}
