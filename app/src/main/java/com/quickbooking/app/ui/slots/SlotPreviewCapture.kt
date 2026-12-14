package com.quickbooking.app.ui.slots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.WebView
import java.io.File
import java.io.FileOutputStream

/**
 * Read-only preview snapshot of a slot [WebView] for the multi-slot grid.
 *
 * Draw-based entry points ([capture]/[captureIfChanged]) must be called
 * on the main thread (WebView drawing is main-thread only); the slot
 * capture loop (S1) owns thread scheduling. This helper never touches
 * WebView state — it only draws the current frame. [encodeBitmapIfChanged]
 * and [purgePreview] take an already-rasterised bitmap / plain files and
 * may run on any thread (e.g. the off-screen engine's ImageReader thread).
 *
 * Writes a JPEG (quality 70) downscaled to [TARGET_WIDTH_PX] wide via
 * tmp-file + rename so the main process never reads a half-written file.
 * Never throws; returns false on any failure (zero size, compress error).
 */
object SlotPreviewCapture {

    const val TARGET_WIDTH_PX = 360
    const val JPEG_QUALITY = 70

    /**
     * Draws the WebView, hashes sampled pixels, and only writes the JPEG
     * when the frame actually changed since [previousHash]. Returns the new
     * hash when written, [previousHash] when unchanged, -1 on failure/blank.
     * Call on the main thread (same as [capture]).
     */
    fun captureIfChanged(webView: WebView, outFile: File, previousHash: Int): Int = runCatching {
        val sourceWidth = webView.width
        val sourceHeight = webView.height
        if (sourceWidth <= 0 || sourceHeight <= 0) return@runCatching -1
        val scale = TARGET_WIDTH_PX.toFloat() / sourceWidth.toFloat()
        val targetHeight = (sourceHeight * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(TARGET_WIDTH_PX, targetHeight, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.save()
            canvas.scale(scale, scale)
            webView.draw(canvas)
            canvas.restore()
            // encodeBitmapIfChanged owns the blank-frame guard, hashing and
            // the tmp+rename write shared with the off-screen engine.
            encodeBitmapIfChanged(bitmap, outFile, previousHash)
        } finally {
            runCatching { bitmap.recycle() }
        }
    }.getOrDefault(-1)

    /**
     * Encodes an already-rasterised [bitmap] to [outFile] (JPEG q70,
     * tmp+rename, same as [capture]) only when its sampled frame hash
     * differs from [previousHash]. Blank frames (see [isBlankFrameBitmap])
     * return -1 and never overwrite the last good preview.
     *
     * Returns the new hash when written, [previousHash] when unchanged,
     * -1 on blank/compress failure. The caller keeps ownership of
     * [bitmap] (this function never recycles it) and may call this from
     * any thread — e.g. the off-screen engine's ImageReader thread.
     */
    fun encodeBitmapIfChanged(bitmap: Bitmap, outFile: File, previousHash: Int): Int = runCatching {
        if (isBlankFrameBitmap(bitmap)) return@runCatching -1
        val hash = frameHash(samplePixels(bitmap))
        if (hash == previousHash) return@runCatching previousHash
        if (!writeJpeg(bitmap, outFile)) return@runCatching -1
        hash
    }.getOrDefault(-1)

    /**
     * Deletes [outFile] and its `.tmp` sibling. Returns true when anything
     * was removed or both were already absent; false only when a present
     * file could not be deleted. Never throws; safe from any thread.
     */
    fun purgePreview(outFile: File): Boolean = runCatching {
        val tmp = tmpFileFor(outFile)
        val mainRemoved = !outFile.exists() || outFile.delete()
        val tmpRemoved = !tmp.exists() || tmp.delete()
        mainRemoved && tmpRemoved && !outFile.exists() && !tmp.exists()
    }.getOrDefault(false)

    /** Sibling tmp file used by the tmp+rename write in [writeJpeg]. */
    private fun tmpFileFor(outFile: File): File =
        File(outFile.absoluteFile.parentFile, outFile.name + ".tmp")

    /** Shared JPEG q70 tmp+rename write used by every capture path. */
    private fun writeJpeg(bitmap: Bitmap, outFile: File): Boolean {
        val dir = outFile.absoluteFile.parentFile
        if (dir != null && !dir.exists()) dir.mkdirs()
        val tmp = tmpFileFor(outFile)
        val compressed = FileOutputStream(tmp).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        }
        if (!compressed) {
            tmp.delete()
            return false
        }
        if (!tmp.renameTo(outFile)) {
            tmp.copyTo(outFile, overwrite = true)
            tmp.delete()
        }
        return true
    }

    /** 8x8 sampled ARGB pixels used for change detection. */
    fun samplePixels(bitmap: Bitmap): List<Int> {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return emptyList()
        val stepX = maxOf(1, w / 8)
        val stepY = maxOf(1, h / 8)
        val out = mutableListOf<Int>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                out += bitmap.getPixel(x, y)
                x += stepX
            }
            y += stepY
        }
        return out
    }

    /** Pure rolling hash over sampled ARGB pixels (JVM-testable). */
    fun frameHash(samples: List<Int>): Int {
        var hash = 1
        for (px in samples) hash = 31 * hash + px
        return hash
    }

    fun capture(webView: WebView, outFile: File): Boolean = runCatching {
        val sourceWidth = webView.width
        val sourceHeight = webView.height
        if (sourceWidth <= 0 || sourceHeight <= 0) return@runCatching false
        val scale = TARGET_WIDTH_PX.toFloat() / sourceWidth.toFloat()
        val targetHeight = (sourceHeight * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(TARGET_WIDTH_PX, targetHeight, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.save()
            canvas.scale(scale, scale)
            webView.draw(canvas)
            canvas.restore()
            // Backgrounded WebViews draw solid white/black frames: never
            // overwrite the last good preview with a blank one.
            if (isBlankFrameBitmap(bitmap)) return@runCatching false

            writeJpeg(bitmap, outFile)
        } finally {
            runCatching { bitmap.recycle() }
        }
    }.getOrDefault(false)

    /** True when >98% of sampled pixels are near-white (backgrounded WebView frame). */
    fun isBlankWhiteBitmap(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return true
        val stepX = maxOf(1, w / 12)
        val stepY = maxOf(1, h / 12)
        val samples = mutableListOf<Int>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                samples += bitmap.getPixel(x, y)
                x += stepX
            }
            y += stepY
        }
        return isBlankWhiteSamples(samples)
    }

    /** True when >98% of sampled pixels are near-black (unready surface frame). */
    fun isBlankFrameBitmap(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return true
        val stepX = maxOf(1, w / 12)
        val stepY = maxOf(1, h / 12)
        val samples = mutableListOf<Int>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                samples += bitmap.getPixel(x, y)
                x += stepX
            }
            y += stepY
        }
        return isBlankFrameSamples(samples)
    }

    /** Pure predicate: >98% near-white OR >98% near-black sampled pixels. */
    fun isBlankFrameSamples(samples: List<Int>): Boolean {
        if (samples.isEmpty()) return true
        fun channel(px: Int, shift: Int) = (px ushr shift) and 0xFF
        val white = samples.count { px ->
            channel(px, 24) > 200 && channel(px, 16) > 245 &&
                channel(px, 8) > 245 && channel(px, 0) > 245
        }
        if (white.toDouble() / samples.size > 0.98) return true
        val black = samples.count { px ->
            channel(px, 16) < 12 && channel(px, 8) < 12 && channel(px, 0) < 12
        }
        return black.toDouble() / samples.size > 0.98
    }

    /** Pure predicate (ARGB ints) — JVM-testable without a real Bitmap. */
    fun isBlankWhiteSamples(samples: List<Int>): Boolean {
        if (samples.isEmpty()) return true
        val white = samples.count { px ->
            val a = (px ushr 24) and 0xFF
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            a > 200 && r > 245 && g > 245 && b > 245
        }
        return white.toDouble() / samples.size > 0.98
    }
}
