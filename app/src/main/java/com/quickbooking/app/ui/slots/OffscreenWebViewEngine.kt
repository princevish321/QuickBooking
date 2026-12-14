package com.quickbooking.app.ui.slots

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import java.io.File

/**
 * Keeps one slot [WebView] rendering (and its JS timers/BeginFrame alive)
 * while its host Activity is occluded by the multi-slot grid, by moving
 * the WebView into a [Presentation] on a 540x960 virtual display backed
 * by an [ImageReader], and writing grid previews from the frames that
 * arrive there instead of from `WebView.draw()`.
 *
 * Why: when the slot Activity stops, its window surface is destroyed and
 * Chromium throttles JS timers and stops drawing, so background slots
 * stall and grid previews freeze. On a virtual display the WebView stays
 * "visible" to Chromium, so drawing (and therefore timers/automation)
 * continues; the ImageReader listener turns those frames into the same
 * `files/slot_preview_<slot>.jpg` thumbnails the foreground capture loop
 * writes, at most once every 350 ms and only when the frame changed.
 *
 * Lifecycle contract for the calling screen (S3, `BookingWebViewScreen`):
 * - Create one engine per slot, e.g.
 *   `remember(slotIndex) { OffscreenWebViewEngine(context, manager.webView, slotIndex) }`
 *   for `slotIndex in 1..4`.
 * - [attachOffscreen] on lifecycle `ON_STOP` (slot occluded/backgrounded),
 *   [detachToForeground] on `ON_START` (slot visible again), and
 *   [release] when the screen is disposed for good. All three MUST be
 *   called on the main thread. [release] is idempotent and implies detach.
 * - While [isOffscreen] is true the screen should SKIP its draw-based
 *   capture loop (`captureIfChanged` + `keepWebViewAliveForPayment()`):
 *   the ImageReader listener writes the preview file instead, and the
 *   WebView no longer belongs to the foreground hierarchy until detach.
 * - If [attachOffscreen] returns false the engine stays disabled and the
 *   WebView is left usable in the foreground: the screen should simply
 *   keep running its existing capture loop (the pre-existing behaviour).
 * - If [detachToForeground] returns false the WebView could not be
 *   re-added to its original parent (logged under [TAG]); the engine is
 *   already fully released/off-screen, so the screen must treat the
 *   WebView as detached (e.g. let Compose/the next ON_START recreate it).
 *
 * Threading: the ImageReader listener runs on the engine's own
 * [HandlerThread] and touches only the reader, bitmaps and the preview
 * file ([SlotPreviewCapture.encodeBitmapIfChanged]); it never touches the
 * WebView or any view-hierarchy state. Every public entry point is
 * guarded with `runCatching`/try-catch and never throws: the worst case
 * is "engine disabled, foreground capture loop continues".
 */
class OffscreenWebViewEngine(
    context: Context,
    private val webView: WebView,
    private val slot: Int,
) {
    /** Caller-supplied context (expected: the slot Activity) for the [Presentation] window. */
    private val hostContext: Context = context

    /** Application context for services/files, so nothing here can leak the host Activity. */
    private val appContext: Context = context.applicationContext

    /** Same file the foreground capture loop writes for this slot. */
    private val previewFile: File = File(appContext.filesDir, "slot_preview_$slot.jpg")

    /** True only between a successful [attachOffscreen] and [detachToForeground]/[release]. */
    @Volatile
    var isOffscreen: Boolean = false
        private set

    // Main-thread-only engine state (attach/detach/release thread).
    private var presentation: Presentation? = null
    private var presentationFrame: FrameLayout? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var bgThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    private var originalParent: ViewGroup? = null
    private var originalLayoutParams: ViewGroup.LayoutParams? = null

    /**
     * Bumped on every attach/detach/release so a listener callback from a
     * previous attach generation (possibly in flight on the bg thread)
     * drops its frame instead of writing into the foreground preview file
     * after detach.
     */
    @Volatile
    private var generation: Int = 0

    /** Background-thread write throttle + last written frame hash (see bg listener). */
    @Volatile
    private var lastCaptureMs: Long = 0L

    @Volatile
    private var lastHash: Int = 0

    /**
     * Moves [webView] into a [Presentation] on a fresh 540x960 virtual
     * display and starts streaming its frames to [previewFile]. Lazily
     * (re)creates the handler thread, [ImageReader], virtual display and
     * presentation on first attach after construction/detach/release.
     *
     * Main thread only. Returns true when already off-screen or when the
     * move succeeded. On any failure the WebView is restored to its
     * original parent, partial resources are released and false is
     * returned with [isOffscreen] false (engine disabled; the foreground
     * capture loop is unaffected). Never throws.
     */
    fun attachOffscreen(): Boolean {
        if (isOffscreen) return true

        // Capture the foreground home first, before anything can move the WebView.
        originalParent = webView.parent as? ViewGroup
        originalLayoutParams = webView.layoutParams
        val attachGeneration = ++generation

        return try {
            val thread = HandlerThread("vb-engine-$slot-${System.identityHashCode(this)}")
            thread.start()
            bgThread = thread
            val handler = Handler(
                thread.looper ?: throw IllegalStateException("handler thread looper unavailable")
            )
            bgHandler = handler

            val reader = ImageReader.newInstance(
                VIRTUAL_WIDTH_PX,
                VIRTUAL_HEIGHT_PX,
                PixelFormat.RGBA_8888,
                MAX_IMAGES,
            )
            imageReader = reader
            reader.setOnImageAvailableListener(newImageListener(attachGeneration), handler)

            val displayManager = appContext.getSystemService(DisplayManager::class.java)
                ?: throw IllegalStateException("DisplayManager unavailable")
            val densityDpi = hostContext.resources.displayMetrics.densityDpi
            // Plain flags (0): no PUBLIC/PRESENTATION/AUTO_MIRROR virtual-display flags.
            val display = displayManager.createVirtualDisplay(
                VIRTUAL_DISPLAY_NAME,
                VIRTUAL_WIDTH_PX,
                VIRTUAL_HEIGHT_PX,
                densityDpi,
                reader.surface,
                0,
            ) ?: throw IllegalStateException("createVirtualDisplay returned null")
            virtualDisplay = display

            val frame = FrameLayout(hostContext)
            presentationFrame = frame
            val presentationDisplay = display.display
                ?: throw IllegalStateException("virtual display has no Display")
            val newPresentation = object : Presentation(hostContext, presentationDisplay) {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    // A View may have only one parent: detach from the
                    // foreground hierarchy before joining this frame.
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    frame.addView(
                        webView,
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ),
                    )
                    setContentView(frame)
                }
            }
            presentation = newPresentation
            lastCaptureMs = 0L
            lastHash = 0

            // Triggers onCreate above, which reparents the WebView.
            newPresentation.show()
            check(webView.parent === frame) { "WebView was not moved into the Presentation" }

            isOffscreen = true
            true
        } catch (t: Throwable) {
            Log.w(TAG, "attachOffscreen failed slot=$slot; restoring WebView to foreground", t)
            generation++
            isOffscreen = false
            // If onCreate already moved the WebView before failing, put it back;
            // if it never moved, restoreWebViewToOriginalParent() is a no-op.
            if (!restoreWebViewToOriginalParent()) {
                Log.w(TAG, "attachOffscreen cleanup: WebView not restored slot=$slot parent=${webView.parent}")
            }
            releasePresentationResources()
            originalParent = null
            originalLayoutParams = null
            false
        }
    }

    /**
     * Moves [webView] back to the parent/layout params captured by
     * [attachOffscreen], dismisses the presentation and fully releases the
     * virtual display, image reader and handler thread (the next attach
     * lazily re-creates them). Main thread only.
     *
     * Returns true when not off-screen or when the WebView is back in its
     * original parent. On failure the engine is still fully off/teardown
     * complete; the failure is logged under [TAG]. Never throws.
     */
    fun detachToForeground(): Boolean {
        if (!isOffscreen) return true

        generation++
        isOffscreen = false

        runCatching { presentationFrame?.removeView(webView) }
            .onFailure { Log.w(TAG, "remove WebView from presentation failed slot=$slot", it) }
        releasePresentationResources()

        val restored = restoreWebViewToOriginalParent()
        originalParent = null
        originalLayoutParams = null
        if (!restored) {
            Log.w(TAG, "detachToForeground: WebView not re-added to original parent slot=$slot")
        }
        return restored
    }

    /**
     * Detaches (when off-screen) and releases every engine resource,
     * including quitting the handler thread. Main thread only, idempotent:
     * calling it when already released/foreground is a harmless no-op
     * beyond clearing captured parent state.
     */
    fun release() {
        runCatching { if (isOffscreen) detachToForeground() }
            .onFailure { Log.w(TAG, "release detach failed slot=$slot", it) }
        generation++
        isOffscreen = false
        releasePresentationResources()
        originalParent = null
        originalLayoutParams = null
        lastCaptureMs = 0L
        lastHash = 0
    }

    /**
     * Re-adds [webView] to [originalParent] with its captured layout
     * params (MATCH_PARENT when none were captured). Main thread only.
     * Returns true when the WebView is already in that parent (never
     * moved) or is now parented by it.
     */
    private fun restoreWebViewToOriginalParent(): Boolean {
        val parent = originalParent
        if (parent == null) {
            Log.w(TAG, "no original parent captured for WebView slot=$slot (parent=${webView.parent})")
            return false
        }
        if (webView.parent === parent) return true
        return try {
            (webView.parent as? ViewGroup)?.removeView(webView)
            parent.addView(
                webView,
                originalLayoutParams
                    ?: ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
            )
            val restored = webView.parent === parent
            if (!restored) {
                Log.w(TAG, "WebView restore parent mismatch slot=$slot parent=${webView.parent}")
            }
            restored
        } catch (t: Throwable) {
            Log.w(TAG, "could not restore WebView to original parent slot=$slot", t)
            false
        }
    }

    /** Dismisses the presentation and releases display/reader/handler thread. Idempotent. */
    private fun releasePresentationResources() {
        val oldPresentation = presentation
        presentation = null
        if (oldPresentation != null) {
            runCatching { oldPresentation.dismiss() }
                .onFailure { Log.w(TAG, "presentation dismiss failed slot=$slot", it) }
        }
        val oldDisplay = virtualDisplay
        virtualDisplay = null
        if (oldDisplay != null) {
            runCatching { oldDisplay.release() }
                .onFailure { Log.w(TAG, "virtualDisplay release failed slot=$slot", it) }
        }
        val oldReader = imageReader
        imageReader = null
        if (oldReader != null) {
            runCatching { oldReader.setOnImageAvailableListener(null, null) }
            runCatching { oldReader.close() }
                .onFailure { Log.w(TAG, "imageReader close failed slot=$slot", it) }
        }
        val oldThread = bgThread
        bgThread = null
        bgHandler = null
        if (oldThread != null) {
            runCatching { oldThread.quitSafely() }
                .onFailure { Log.w(TAG, "handler thread quit failed slot=$slot", it) }
        }
        presentationFrame = null
    }

    /** Listener bound to one attach generation; stale generations drop (and drain) their frames. */
    private fun newImageListener(expectedGeneration: Int): ImageReader.OnImageAvailableListener =
        ImageReader.OnImageAvailableListener { reader ->
            handleImageAvailable(reader, expectedGeneration)
        }

    /**
     * Background thread only. Acquires the latest frame, drops it when the
     * attach generation is stale/detached or when less than
     * [MIN_CAPTURE_INTERVAL_MS] elapsed since the last conversion, else
     * converts and hands it to [SlotPreviewCapture.encodeBitmapIfChanged]
     * (which no-ops on blank/unchanged frames). The image is always closed
     * and the bitmap always recycled here. Never throws.
     */
    private fun handleImageAvailable(reader: ImageReader, expectedGeneration: Int) {
        var image: Image? = null
        var bitmap: Bitmap? = null
        try {
            image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
            if (expectedGeneration != generation || !isOffscreen) return

            val now = SystemClock.elapsedRealtime()
            if (lastCaptureMs != 0L && now - lastCaptureMs < MIN_CAPTURE_INTERVAL_MS) return
            lastCaptureMs = now

            bitmap = imageToBitmap(image)
            val frame = bitmap ?: return
            // Re-check after conversion: detach may have happened meanwhile,
            // in which case the foreground capture loop owns the file again.
            if (expectedGeneration != generation || !isOffscreen) return
            val result = SlotPreviewCapture.encodeBitmapIfChanged(frame, previewFile, lastHash)
            if (result >= 0) lastHash = result
        } catch (t: Throwable) {
            Log.w(TAG, "off-screen frame dropped slot=$slot", t)
        } finally {
            runCatching { bitmap?.recycle() }
            runCatching { image?.close() }
        }
    }

    /**
     * Converts an RGBA_8888 [Image] to an ARGB_8888 [Bitmap] row by row.
     * `rowStride` may exceed `width * 4` (surface padding), so each row is
     * read at `y * rowStride` and the padding is skipped. RGBA bytes are
     * unpacked into ARGB ints explicitly (endian-independent; a raw
     * `copyPixelsFromBuffer` would swap R/B on little-endian devices) and
     * alpha is forced opaque: a virtual-display surface is an opaque
     * screenshot, and forced alpha keeps the blank-frame guard's
     * near-white detection meaningful. Returns null (recycling the partial
     * bitmap) on any inconsistency. Caller owns/recycles the result.
     */
    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        if (plane.pixelStride != BYTES_PER_PIXEL) {
            Log.w(TAG, "unexpected pixelStride=${plane.pixelStride} slot=$slot")
            return null
        }
        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return null

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return try {
            // duplicate(): independent position, shared pixels; plane buffer is not disturbed.
            val buffer = plane.buffer.duplicate()
            val rowStride = plane.rowStride
            val rowBytes = ByteArray(width * BYTES_PER_PIXEL)
            val rowPixels = IntArray(width)
            for (y in 0 until height) {
                val rowStart = y * rowStride
                if (rowStart < 0 || rowStart + rowBytes.size > buffer.limit()) {
                    Log.w(TAG, "plane buffer too small at row=$y slot=$slot")
                    runCatching { bitmap.recycle() }
                    return null
                }
                buffer.position(rowStart)
                buffer.get(rowBytes)
                for (x in 0 until width) {
                    val i = x * BYTES_PER_PIXEL
                    val r = rowBytes[i].toInt() and 0xFF
                    val g = rowBytes[i + 1].toInt() and 0xFF
                    val b = rowBytes[i + 2].toInt() and 0xFF
                    rowPixels[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                bitmap.setPixels(rowPixels, 0, width, 0, y, width, 1)
            }
            bitmap
        } catch (t: Throwable) {
            Log.w(TAG, "imageToBitmap failed slot=$slot", t)
            runCatching { bitmap.recycle() }
            null
        }
    }

    private companion object {
        const val TAG = "QBVirtualDisplay"
        const val VIRTUAL_DISPLAY_NAME = "qb-slot-preview"
        const val VIRTUAL_WIDTH_PX = 540
        const val VIRTUAL_HEIGHT_PX = 960
        const val MIN_CAPTURE_INTERVAL_MS = 350L
        const val MAX_IMAGES = 3
        const val BYTES_PER_PIXEL = 4
    }
}
