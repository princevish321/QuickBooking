package com.quickbooking.app.ui.slots

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.SurfaceControlViewHost
import java.util.concurrent.ConcurrentHashMap

/**
 * Main-process client that binds to each slot process's surface service
 * (SlotSurfaceService1..4 in :slot1..:slot4) and polls for the live
 * [SurfaceControlViewHost.SurfacePackage] of each hosted slot WebView.
 * Packages are pushed to registered callbacks (same-thread, main looper)
 * so MultiSlotGridActivity can call SurfaceView.setChildSurfacePackage().
 *
 * Polling (600ms) is needed because a package only exists after the slot
 * screen hosts its WebView (ON_STOP when the grid opens); Binder has no
 * listener registration in this AIDL. Polls stop when [stop] is called.
 * API 30+ only; below that all packages stay null (bitmap fallback in grid).
 */
class SlotSurfaceClient private constructor(
    private val context: Context
) {

    private val services = ConcurrentHashMap<Int, ISlotSurfaceService?>()
    private val connections = ConcurrentHashMap<Int, ServiceConnection>()
    private val packageCallbacks = ConcurrentHashMap<Int, (SurfaceControlViewHost.SurfacePackage?, Int, Int) -> Unit>()
    private val sizes = ConcurrentHashMap<Int, Long>()
    private val packages = ConcurrentHashMap<Int, SurfaceControlViewHost.SurfacePackage>()
    private val generations = ConcurrentHashMap<Int, Long>()
    private val handler = Handler(Looper.getMainLooper())

    private var started: Boolean = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!started) return
            (1..4).forEach { refreshPackage(it) }
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    fun start() {
        if (started) return
        started = true
        if (Build.VERSION.SDK_INT >= 30) {
            (1..4).forEach { bindSlot(it) }
            handler.post(pollRunnable)
        }
    }

    fun stop() {
        started = false
        handler.removeCallbacks(pollRunnable)
        (1..4).forEach { unbindSlot(it) }
        // Drop callbacks so a recreated grid never publishes to a dead VM.
        packageCallbacks.clear()
        generations.clear()
        packages.clear()
        sizes.clear()
    }

    /** Register a callback invoked whenever [slot]'s package changes.
     *  Invoked immediately with the current value. Main thread. */
    fun onPackage(
        slot: Int,
        callback: (SurfaceControlViewHost.SurfacePackage?, Int, Int) -> Unit
    ) {
        packageCallbacks[slot] = callback
        val packed = sizes[slot] ?: 0L
        callback(packages[slot], (packed ushr 32).toInt(), (packed and 0xFFFFFFFFL).toInt())
    }

    fun packageFor(slot: Int): SurfaceControlViewHost.SurfacePackage? = packages[slot]

    /** Synchronous fresh parcel copy (bypasses the generation gate and the
     *  publish cache). Used when a grid cell's SurfaceView is remounted
     *  (layout-mode switch) and must bind a not-yet-consumed package copy:
     *  the framework nulls/releases a copy's control once bound. Main
     *  thread; Binder call is a single parcel round-trip. */
    fun fetchFreshPackage(slot: Int): SurfaceControlViewHost.SurfacePackage? {
        val svc = services[slot] ?: return null
        return try {
            svc.getSurfacePackage(slot)
        } catch (t: Throwable) {
            Log.w(TAG, "fetchFreshPackage failed slot=$slot", t)
            null
        }
    }

    /** Relay quadrant pixel size to the slot host for relayout (no clipping). */
    fun notifySize(slot: Int, widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        try {
            services[slot]?.setSurfaceSize(slot, widthPx, heightPx)
        } catch (t: Throwable) {
            Log.w(TAG, "setSurfaceSize failed slot=$slot", t)
        }
    }

    /** Manual touch fallback: forwards quadrant touches to the slot host
     *  (used only when the remote SurfaceView receives the touch itself,
     *  i.e. system input-transfer did not claim it — never double-fires). */
    fun forwardTouch(slot: Int, normalizedX: Float, normalizedY: Float, action: Int) {
        try {
            services[slot]?.forwardTouchEvent(slot, normalizedX, normalizedY, action)
        } catch (t: Throwable) {
            Log.w(TAG, "forwardTouch failed slot=$slot", t)
        }
    }

    /** Multi-pointer forwarding (pinch): normalized 0..1 coords per pointer. */
    fun forwardTouchMulti(
        slot: Int, action: Int, actionIndex: Int, downTimeMs: Long, eventTimeMs: Long,
        xs: FloatArray, ys: FloatArray, ids: IntArray
    ) {
        try {
            services[slot]?.forwardTouchMulti(slot, action, actionIndex, downTimeMs, eventTimeMs, xs, ys, ids)
        } catch (t: Throwable) {
            Log.w(TAG, "forwardTouchMulti failed slot=$slot", t)
        }
    }

    /** Grid zoom pills: +1 in, -1 out, 0 fit. */
    fun zoomCommand(slot: Int, direction: Int) {
        try {
            services[slot]?.zoomCommand(slot, direction)
        } catch (t: Throwable) {
            Log.w(TAG, "zoomCommand failed slot=$slot", t)
        }
    }

    /** Latch grid binding for [slot] in its process. */
    fun notifyBound(slot: Int, bound: Boolean) {
        try {
            services[slot]?.setSurfaceBound(slot, bound)
        } catch (t: Throwable) {
            Log.w(TAG, "setSurfaceBound failed slot=$slot", t)
        }
    }

    private fun bindSlot(slot: Int) {
        val serviceClass = SlotSurfaceService.serviceClassFor(slot)
        val intent = Intent(context, serviceClass)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                services[slot] = SlotSurfaceInterface.asInterface(service)
                Log.d(TAG, "Bound to slot $slot surface service")
                refreshPackage(slot)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                services.remove(slot)
                generations.remove(slot)
                sizes.remove(slot)
                publish(slot, null)
            }
        }
        connections[slot] = conn
        val bound = context.bindService(
            intent, conn,
            Context.BIND_AUTO_CREATE or Context.BIND_WAIVE_PRIORITY
        )
        Log.d(TAG, "bindService slot=$slot bound=$bound")
    }

    private fun unbindSlot(slot: Int) {
        val conn = connections.remove(slot)
        if (conn != null) {
            runCatching { context.unbindService(conn) }
        }
        services.remove(slot)
        generations.remove(slot)
        sizes.remove(slot)
        publish(slot, null)
    }

    private fun refreshPackage(slot: Int) {
        val svc = services[slot] ?: return
        // Generation gate: only fetch/publish when the host attached or
        // detached. A fresh parcel copy per poll would otherwise churn
        // setChildSurfacePackage (framework releases the previous package).
        val gen = try {
            svc.getSurfaceGeneration(slot)
        } catch (t: Throwable) {
            Log.w(TAG, "getSurfaceGeneration failed slot=$slot", t)
            -2L
        }
        if (gen >= 0 && generations[slot] == gen) return
        if (gen >= 0) generations[slot] = gen
        val pkg = try {
            svc.getSurfacePackage(slot)
        } catch (t: Throwable) {
            Log.w(TAG, "getSurfacePackage failed slot=$slot", t)
            null
        }
        val packed = try {
            svc.getSurfaceSize(slot)
        } catch (t: Throwable) {
            Log.w(TAG, "getSurfaceSize failed slot=$slot", t)
            0L
        }
        if (packed != 0L) sizes[slot] = packed else sizes.remove(slot)
        publish(slot, pkg)
    }

    private fun publish(slot: Int, pkg: SurfaceControlViewHost.SurfacePackage?) {
        // ConcurrentHashMap rejects null values: remove instead of put(null).
        val prev = packages[slot]
        if (pkg == null) {
            packages.remove(slot)
        } else {
            packages[slot] = pkg
        }
        if (pkg == null && prev == null) return
        val packed = sizes[slot] ?: 0L
        val w = (packed ushr 32).toInt()
        val h = (packed and 0xFFFFFFFFL).toInt()
        Log.d(TAG, "SurfacePackage slot=$slot ready=${pkg != null} host=${w}x$h")
        packageCallbacks[slot]?.invoke(pkg, w, h)
    }

    companion object {
        private const val TAG = "QBSurfaceClient"
        private const val POLL_INTERVAL_MS = 600L

        @Volatile
        private var instance: SlotSurfaceClient? = null

        fun init(context: Context): SlotSurfaceClient {
            return instance ?: synchronized(this) {
                instance ?: SlotSurfaceClient(context.applicationContext).also { instance = it }
            }
        }

        fun get(): SlotSurfaceClient =
            instance ?: error("SlotSurfaceClient not initialized")
    }
}
