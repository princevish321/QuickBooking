package com.quickbooking.app.ui.webview

import android.annotation.TargetApi
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.EnumMap
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Logcat tag for the test-report channel (sink writes + timeline mirror). */
private const val TAG = "QBReport"

enum class BookingPipelineStage {
    INIT,
    POPUP_DISMISS,
    LOGIN,
    JOURNEY_SEARCH,
    TRAIN_LIST,
    CLASS_AVAILABILITY,
    PASSENGER_FILL,
    REVIEW,
    PAYMENT
}

fun interface ReportSink {
    fun writeReport(content: String)
}

object NoOpReportSink : ReportSink {
    override fun writeReport(content: String) = Unit
}

class AndroidDownloadsReportSink(context: Context) : ReportSink {

    private val appContext: Context = context.applicationContext ?: context
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "qb-report-writer").apply { isDaemon = true }
    }

    private val lock = Any()
    private var pendingContent: String? = null
    private var workerScheduled: Boolean = false
    private var inFlightFuture: Future<*>? = null

    override fun writeReport(content: String) {
        synchronized(lock) {
            pendingContent = content
            if (!workerScheduled) {
                workerScheduled = true
                inFlightFuture = runCatching {
                    executor.submit { drainLoop() }
                }.getOrElse {
                    workerScheduled = false
                    null
                }
            }
        }
    }

    fun flushBlockingForTest() {
        while (true) {
            val future = synchronized(lock) {
                if (!workerScheduled && pendingContent == null) return
                inFlightFuture
            } ?: return
            runCatching { future.get() }
        }
    }

    private fun drainLoop() {
        var completedNormally = false
        try {
            while (true) {
                val nextContent = synchronized(lock) {
                    val next = pendingContent
                    if (next == null) {
                        workerScheduled = false
                        completedNormally = true
                        return
                    }
                    pendingContent = null
                    next
                }
                runCatching { writeSynchronously(nextContent) }
            }
        } finally {
            if (!completedNormally) {
                synchronized(lock) {
                    workerScheduled = false
                }
            }
        }
    }

    private fun writeSynchronously(content: String) {
        val outcome = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && writeViaMediaStore(content)) {
                "media"
            } else if (writeViaDirectFile(content)) {
                "direct"
            } else {
                "no-path"
            }
        }.getOrElse { e -> "exception:$e" }
        if (outcome == "media" || outcome == "direct") {
            Log.d(TAG, "report written via $outcome")
        } else {
            // Diagnosis aid: this sink used to fail silently since 2026-12-12
            // (stale qb_test_report.txt). Surface the reason in logcat.
            Log.w(TAG, "report write FAILED ($outcome)")
        }
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private fun writeViaMediaStore(content: String): Boolean {
        val resolver = appContext.contentResolver ?: return false
        val bytes = content.toByteArray(Charsets.UTF_8)
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
        val selectionArgs = arrayOf(REPORT_FILE_NAME)
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"

        val existingUris = mutableListOf<Uri>()
        runCatching {
            resolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                if (idCol >= 0) {
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        existingUris.add(ContentUris.withAppendedId(collection, id))
                    }
                }
            }
        }

        for (uri in existingUris) {
            if (tryOverwriteUri(resolver, uri, bytes)) {
                return true
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, REPORT_FILE_NAME)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val insertedUri = runCatching { resolver.insert(collection, values) }.getOrNull()
        if (insertedUri == null) {
            Log.w(TAG, "media-store insert returned null (name=$REPORT_FILE_NAME)")
            return false
        }
        val wrote = runCatching {
            resolver.openOutputStream(insertedUri, "w")?.use { out ->
                out.write(bytes)
                out.flush()
                true
            } ?: false
        }.getOrElse { e ->
            Log.w(TAG, "media-store open/write failed: $e")
            false
        }
        if (!wrote) Log.w(TAG, "media-store write returned false for $insertedUri")
        return wrote
    }

    private fun tryOverwriteUri(
        resolver: ContentResolver,
        uri: Uri,
        bytes: ByteArray
    ): Boolean {
        for (mode in listOf("rwt", "wt", "w")) {
            try {
                val stream = resolver.openOutputStream(uri, mode) ?: continue
                stream.use { out ->
                    out.write(bytes)
                    out.flush()
                }
                return true
            } catch (se: SecurityException) {
                Log.w(TAG, "overwrite denied for existing report row: ${se.message}")
                return false
            } catch (_: IllegalArgumentException) {
                // Mode not supported by this provider; try next fallback mode.
            } catch (_: UnsupportedOperationException) {
                // Mode not supported by this provider; try next fallback mode.
            } catch (_: IOException) {
                // Stale row or transient I/O issue; try next mode or fall back to insert.
            }
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun writeViaDirectFile(content: String): Boolean {
        val downloadsDir: File = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS
        ) ?: return false
        if (!downloadsDir.exists()) {
            downloadsDir.mkdirs()
        }
        val target = File(downloadsDir, REPORT_FILE_NAME)
        if (target.exists() && !target.canWrite()) {
            return false
        }
        target.writeText(content, Charsets.UTF_8)
        return true
    }

    companion object {
        const val REPORT_FILE_NAME = "qb_test_report.txt"
        const val PUBLIC_REPORT_PATH = "/sdcard/Download/qb_test_report.txt"
    }
}

class BookingTestReportLogger(
    private val sink: ReportSink,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private data class StageResult(
        val stage: BookingPipelineStage,
        val status: String,
        val elapsedMs: Long,
        val detail: String,
        val url: String
    )

    private data class ErrorRecord(
        val timestamp: String,
        val elapsedMs: Long,
        val source: String,
        val message: String,
        val url: String,
        val fatal: Boolean
    )

    private val writeLock = Any()

    private var hasStarted: Boolean = false
    private var runStartMs: Long = 0L
    private var lastUpdatedMs: Long = 0L
    private var startedTimestamp: String = ""
    private var updatedTimestamp: String = ""
    private var profileName: String = ""
    private var route: String = ""
    private var trainNumber: String = ""
    private var travelClass: String = ""
    private var quota: String = ""
    private val stageResults = EnumMap<BookingPipelineStage, StageResult>(BookingPipelineStage::class.java)
    private val timeline = mutableListOf<String>()
    private val errors = mutableListOf<ErrorRecord>()
    private var activeStage: BookingPipelineStage? = null

    fun startRun(
        profileName: String,
        fromCode: String,
        toCode: String,
        trainNumber: String,
        travelClass: String,
        quota: String
    ) {
        synchronized(writeLock) {
            val snapshot = synchronized(this) {
                val nowMs = clockMillis()
                val ts = formatTimestamp(nowMs)
                hasStarted = true
                runStartMs = nowMs
                lastUpdatedMs = nowMs
                startedTimestamp = ts
                updatedTimestamp = ts
                this.profileName = cleanSingleLine(profileName).ifBlank { "-" }
                val cleanFrom = cleanSingleLine(fromCode).ifBlank { "?" }
                val cleanTo = cleanSingleLine(toCode).ifBlank { "?" }
                this.route = "$cleanFrom -> $cleanTo"
                this.trainNumber = cleanSingleLine(trainNumber).ifBlank { "manual" }
                this.travelClass = cleanSingleLine(travelClass).ifBlank { "-" }
                this.quota = cleanSingleLine(quota).ifBlank { "-" }
                stageResults.clear()
                timeline.clear()
                errors.clear()

                val initDetail = "Automation session initialized"
                stageResults[BookingPipelineStage.INIT] = StageResult(
                    stage = BookingPipelineStage.INIT,
                    status = STATUS_PASS,
                    elapsedMs = 0L,
                    detail = initDetail,
                    url = ""
                )
                activeStage = BookingPipelineStage.INIT
                appendTimelineLocked(
                    formatTimelineLine(ts, 0L, BookingPipelineStage.INIT.name, STATUS_PASS, initDetail, "")
                )
                renderReportLocked()
            }
            sink.writeReport(snapshot)
            Log.d(TAG, "run started: profile=$profileName route=$route train=$trainNumber class=$travelClass quota=$quota")
        }
    }

    fun recordStage(stageName: String, status: String, detail: String, url: String) {
        val stage = parseStage(stageName) ?: return
        synchronized(writeLock) {
            val snapshot = synchronized(this) {
                val nowMs = clockMillis()
                val ts = formatTimestamp(nowMs)
                ensureRunStartedLocked(nowMs, ts)
                val elapsedMs = (nowMs - runStartMs).coerceAtLeast(0L)
                lastUpdatedMs = nowMs
                updatedTimestamp = ts

                val normStatus = normalizeStatus(status)
                val cleanDetail = cleanSingleLine(detail).ifBlank { normStatus }
                val cleanUrl = cleanSingleLine(url)

                stageResults[stage] = StageResult(
                    stage = stage,
                    status = normStatus,
                    elapsedMs = elapsedMs,
                    detail = cleanDetail,
                    url = cleanUrl
                )
                activeStage = stage
                val timelineLine =
                    formatTimelineLine(ts, elapsedMs, stage.name, normStatus, cleanDetail, cleanUrl)
                appendTimelineLocked(timelineLine)
                // Mirror every stage record to logcat: the file sink has been
                // failing silently, and this is the live diag channel.
                // (Must stay BEFORE renderReportLocked: synchronized() returns
                // its last expression, which must remain the report String.)
                Log.d(TAG, timelineLine)
                renderReportLocked()
            }
            sink.writeReport(snapshot)
        }
    }

    fun recordError(source: String, message: String, url: String) {
        synchronized(writeLock) {
            val snapshot = synchronized(this) {
                val nowMs = clockMillis()
                val ts = formatTimestamp(nowMs)
                ensureRunStartedLocked(nowMs, ts)
                val elapsedMs = (nowMs - runStartMs).coerceAtLeast(0L)
                lastUpdatedMs = nowMs
                updatedTimestamp = ts

                val cleanSource = cleanSingleLine(source).ifBlank { "unknown" }
                val cleanMessage = cleanSingleLine(message).ifBlank { "Unknown error" }
                val cleanUrl = cleanSingleLine(url)
                val isFatal = !isThirdPartyNoise(cleanSource, cleanMessage)

                if (errors.size < MAX_ERRORS) {
                    errors.add(
                        ErrorRecord(
                            timestamp = ts,
                            elapsedMs = elapsedMs,
                            source = cleanSource,
                            message = cleanMessage,
                            url = cleanUrl,
                            fatal = isFatal
                        )
                    )
                }
                val tag = if (isFatal) "ERROR" else "WARN_3P"
                val errLine = formatTimelineLine(ts, elapsedMs, tag, cleanSource, cleanMessage, cleanUrl)
                appendTimelineLocked(errLine)
                Log.d(TAG, errLine)

                val currentActive = activeStage
                if (isFatal && currentActive != null) {
                    val existing = stageResults[currentActive]
                    if (existing == null) {
                        stageResults[currentActive] = StageResult(
                            stage = currentActive,
                            status = STATUS_FAIL,
                            elapsedMs = elapsedMs,
                            detail = "[$cleanSource] $cleanMessage",
                            url = cleanUrl
                        )
                    }
                }
                renderReportLocked()
            }
            sink.writeReport(snapshot)
        }
    }

    @Synchronized
    fun renderReport(): String = renderReportLocked()

    private fun renderReportLocked(): String {
        val elapsedMs = if (hasStarted) (lastUpdatedMs - runStartMs).coerceAtLeast(0L) else 0L
        val hasFailure = stageResults.values.any { it.status == STATUS_FAIL } || errors.any { it.fatal }
        val overallStatus = when {
            hasFailure -> STATUS_FAIL
            stageResults[BookingPipelineStage.PAYMENT]?.status == STATUS_PASS -> STATUS_PASS
            else -> "IN_PROGRESS"
        }

        return buildString {
            appendLine("QuickBooking Auto-Fill Test Report")
            appendLine("==================================")
            appendLine("Started: ${startedTimestamp.ifBlank { "-" }}")
            appendLine("Updated: ${updatedTimestamp.ifBlank { "-" }}")
            appendLine("Profile: ${profileName.ifBlank { "-" }}")
            appendLine("Route: ${route.ifBlank { "-" }}")
            appendLine("Train: ${trainNumber.ifBlank { "-" }}")
            appendLine("Class: ${travelClass.ifBlank { "-" }}")
            appendLine("Quota: ${quota.ifBlank { "-" }}")
            appendLine("ElapsedMs: $elapsedMs")
            appendLine("OverallStatus: $overallStatus")
            appendLine()
            appendLine("STAGE SUMMARY")
            appendLine("-------------")
            for (stage in BookingPipelineStage.values()) {
                val rec = stageResults[stage]
                val stageLabel = stage.name.padEnd(20)
                if (rec != null) {
                    val statusLabel = rec.status.padEnd(7)
                    val elapsedLabel = formatElapsed(rec.elapsedMs).padStart(8)
                    val urlSuffix = if (rec.status == STATUS_FAIL && rec.url.isNotBlank()) " (url=${rec.url})" else ""
                    appendLine("$stageLabel | $statusLabel | $elapsedLabel | ${rec.detail}$urlSuffix")
                } else {
                    appendLine("$stageLabel | PENDING |        - | -")
                }
            }
            appendLine()
            appendLine("TIMELINE")
            appendLine("--------")
            if (timeline.isEmpty()) {
                appendLine("(none)")
            } else {
                for (entry in timeline) {
                    appendLine(entry)
                }
            }
            appendLine()
            appendLine("ERRORS & MISSING SELECTORS")
            appendLine("--------------------------")
            if (errors.isEmpty()) {
                appendLine("(none)")
            } else {
                for (err in errors) {
                    val elapsedStr = formatElapsed(err.elapsedMs)
                    val urlStr = err.url.ifBlank { "-" }
                    val severity = if (err.fatal) "FATAL" else "3P_WARN"
                    appendLine("[${err.timestamp}] [$elapsedStr] [$severity] [${err.source}] ${err.message} | url=$urlStr")
                }
            }
        }
    }

    private fun ensureRunStartedLocked(nowMs: Long, ts: String) {
        if (!hasStarted) {
            hasStarted = true
            runStartMs = nowMs
            startedTimestamp = ts
        }
    }

    private fun appendTimelineLocked(line: String) {
        if (timeline.size >= MAX_TIMELINE) {
            timeline.removeAt(0)
        }
        timeline.add(line)
    }

    private fun isThirdPartyNoise(source: String, message: String): Boolean {
        val src = source.lowercase(Locale.ROOT)
        if (src != "webview_console" && src != "window.onerror" && src != "console.error" && src != "unhandledrejection") {
            return false
        }
        val msg = message.lowercase(Locale.ROOT)
        return msg.contains("dishasdk") ||
            msg.contains("askdisha") ||
            msg.contains("adsbygoogle") ||
            msg.contains("googletagmanager") ||
            msg.contains("doubleclick") ||
            msg.contains("o.unsubscribe is not a function") ||
            msg == "script error."
    }

    private fun parseStage(stageName: String): BookingPipelineStage? {
        val key = stageName.trim().uppercase(Locale.ROOT)
        if (key.isEmpty()) return null
        return BookingPipelineStage.values().firstOrNull { it.name == key }
    }

    private fun normalizeStatus(status: String): String {
        val upper = status.trim().uppercase(Locale.ROOT)
        return when (upper) {
            STATUS_FAIL, "FAILED", "ERROR", "ERR", "FALSE" -> STATUS_FAIL
            else -> STATUS_PASS
        }
    }

    private fun formatTimestamp(epochMs: Long): String =
        TIMESTAMP_FMT.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

    private fun formatElapsed(elapsedMs: Long): String =
        String.format(Locale.ENGLISH, "+%04dms", elapsedMs)

    private fun formatTimelineLine(
        timestamp: String,
        elapsedMs: Long,
        stageOrTag: String,
        statusOrSource: String,
        detail: String,
        url: String
    ): String {
        val elapsedStr = formatElapsed(elapsedMs)
        val safeUrl = url.ifBlank { "-" }
        return "[$timestamp] [$elapsedStr] $stageOrTag $statusOrSource | $detail | $safeUrl"
    }

    private fun cleanSingleLine(raw: String): String {
        var sanitized = raw.replace('\r', ' ').replace('\n', ' ').trim()
        for (regex in SECRET_PATTERNS) {
            sanitized = regex.replace(sanitized, "$1***\"")
        }
        return sanitized
    }

    companion object {
        private const val STATUS_PASS = "PASS"
        private const val STATUS_FAIL = "FAIL"
        private const val MAX_TIMELINE = 500
        private const val MAX_ERRORS = 200

        private val TIMESTAMP_FMT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ENGLISH)

        private val SECRET_PATTERNS = listOf(
            Regex("(\"password\"\\s*:\\s*\")[^\"]*\""),
            Regex("(\"cvv\"\\s*:\\s*\")[^\"]*\""),
            Regex("(\"upiPin\"\\s*:\\s*\")[^\"]*\""),
            Regex("(\"staticPassword\"\\s*:\\s*\")[^\"]*\""),
            Regex("(\"cardNumber\"\\s*:\\s*\")[^\"]*\"")
        )
    }
}
