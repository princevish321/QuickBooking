package com.quickbooking.app.ui.home

import android.content.Context
import android.os.PowerManager
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.SlotConfigStore
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.data.model.SlotConfig
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.slots.IrctcCheck
import com.quickbooking.app.ui.webview.NtpClockSync
import java.net.HttpURLConnection
import java.net.URL
import com.quickbooking.app.ui.slots.IrctcProxyValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Suggested remediation for a failed Tatkal pre-flight check. */
enum class TatkalFix {
    ASSIGN_PROXIES,
    OPEN_LAUNCHER_STAGGER,
    SYNC_CLOCK,
    OPEN_BATTERY_SETTINGS,
    NONE
}

/**
 * One pre-flight result. [ok] is true (pass), false (fail) or null (unknown /
 * could not be measured). [fix] is the action the UI should offer, if any.
 */
data class TatkalCheckItem(
    val key: String,
    val label: String,
    val ok: Boolean?,
    val detail: String,
    val fix: TatkalFix = TatkalFix.NONE
)

/**
 * Pure-ish Tatkal readiness diagnostics (no Compose UI). [runChecks] always
 * returns exactly five items, in order: exit-ip-isolation, latency, clock,
 * forms, battery. It never throws for I/O or probe failures — a failing probe
 * degrades its own item to `ok = null` (unknown) instead of aborting the rest.
 */
object TatkalCheck {

    private const val KEY_EXIT_IP = "exit-ip-isolation"
    private const val KEY_LATENCY = "latency"
    const val KEY_CLOCK = "clock"
    private const val KEY_FORMS = "forms"
    const val KEY_BATTERY = "battery"

    private const val LATENCY_OK_MS = 800L
    private const val LATENCY_SLOW_MS = 1200L
    private const val PROXY_TIMEOUT_MS = 4000L
    private const val CLOCK_OK_MS = 2000L

    /**
     * Runs all five checks on [Dispatchers.IO] (exit-IP and proxy-latency
     * probes run in parallel). [clockOffsetMs] is the caller's NTP/server
     * clock offset in ms, or null when no sync has happened yet.
     * [exitIpForSlot] resolves the exit IP seen through a slot's proxy and
     * returns blank/throws when it cannot.
     */
    suspend fun runChecks(
        context: Context,
        slotConfigs: SlotConfigStore,
        profiles: ProfileStore,
        clockOffsetMs: Long?,
        clockSource: NtpClockSync.Source? = null,
        exitIpForSlot: suspend (Int, ProxyConfig) -> String
    ): List<TatkalCheckItem> = withContext(Dispatchers.IO) {
        awaitLoadQuietly { slotConfigs.awaitLoad() }
        awaitLoadQuietly { profiles.awaitLoad() }

        val configs = (1..4).map { slotConfigs.cached(it) }
        val bound = configs.filter { it.formId.isNotBlank() }
        // Latency matters for slots that will actually book (bound) and for
        // slots already given a proxy (worth probing before binding).
        val latencySlots = configs.filter { it.formId.isNotBlank() || it.proxy.isConfigured() }

        coroutineScope {
            val exitResults = async { fetchExitIps(bound, exitIpForSlot) }
            val latencyResults = async { fetchLatencies(latencySlots) }
            // Direct-only slots: measure live IRCTC reachability so the
            // latency row has a real green/red answer instead of grey.
            val directLatency = async {
                if (latencySlots.any { it.proxy.isConfigured() }) null
                else measureDirectLatencyMs()
            }
            listOf(
                safeItem(KEY_EXIT_IP, "Exit IP isolation") { exitIpItem(exitResults.await()) },
                safeItem(KEY_LATENCY, "Proxy latency") {
                    latencyItem(latencyResults.await(), directLatency.await())
                },
                safeItem(KEY_CLOCK, "Device clock") { clockItem(clockOffsetMs, clockSource) },
                safeItem(KEY_FORMS, "Bound forms") { formsItem(bound, profiles) },
                safeItem(KEY_BATTERY, "Battery optimization") { batteryItem(context) }
            )
        }
    }

    /**
     * Formats a clock offset for display: null -> "Not synced", sub-second
     * offsets keep their sign and ms precision ("+12ms", "-12ms"), larger
     * offsets round to one decimal second ("+1.4s"). Zero shows as "±0ms".
     */
    fun formatClockOffset(ms: Long?): String {
        if (ms == null) return "Not synced"
        if (ms == 0L) return "±0ms"
        val sign = if (ms > 0) "+" else "-"
        val magnitude = absMs(ms)
        if (magnitude < 1000L) return "$sign${magnitude}ms"
        val tenths = magnitude / 100L
        val roundedTenths = if (magnitude % 100L >= 50L) tenths + 1L else tenths
        return "$sign${roundedTenths / 10L}.${roundedTenths % 10L}s"
    }

    // --- Check 1: exit IP isolation -------------------------------------

    private suspend fun fetchExitIps(
        bound: List<SlotConfig>,
        exitIpForSlot: suspend (Int, ProxyConfig) -> String
    ): List<Pair<Int, String?>> = coroutineScope {
        bound.map { cfg ->
            async { cfg.slot to fetchExitIpOrNull(cfg, exitIpForSlot) }
        }.awaitAll()
    }

    private suspend fun fetchExitIpOrNull(
        cfg: SlotConfig,
        exitIpForSlot: suspend (Int, ProxyConfig) -> String
    ): String? = try {
        exitIpForSlot(cfg.slot, cfg.proxy).trim().ifBlank { null }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun exitIpItem(results: List<Pair<Int, String?>>): TatkalCheckItem {
        if (results.isEmpty()) {
            return TatkalCheckItem(KEY_EXIT_IP, "Exit IP isolation", null, "No bound slots")
        }
        val ipCounts = results.mapNotNull { it.second }.groupingBy { it }.eachCount()
        val hasDuplicate = ipCounts.values.any { it > 1 }
        val hasFailure = results.any { it.second == null }
        val seen = mutableSetOf<String>()
        val detail = results.joinToString(" • ") { (slot, ip) ->
            when {
                ip.isNullOrBlank() -> "T$slot ⚠ unknown"
                ip in seen -> "T$slot ⚠ same IP $ip"
                else -> {
                    seen += ip
                    "T$slot ✓ $ip"
                }
            }
        }
        val ok = when {
            hasDuplicate -> false
            hasFailure -> null
            else -> true
        }
        return TatkalCheckItem(
            key = KEY_EXIT_IP,
            label = "Exit IP isolation",
            ok = ok,
            detail = detail,
            fix = if (hasDuplicate) TatkalFix.ASSIGN_PROXIES else TatkalFix.NONE
        )
    }

    // --- Check 2: proxy latency ------------------------------------------

    private suspend fun fetchLatencies(
        slots: List<SlotConfig>
    ): List<Pair<SlotConfig, IrctcCheck?>> = coroutineScope {
        slots.map { cfg ->
            async { cfg to fetchLatencyOrNull(cfg.proxy) }
        }.awaitAll()
    }

    private suspend fun fetchLatencyOrNull(proxy: ProxyConfig): IrctcCheck? {
        if (!proxy.isConfigured()) return null
        return try {
            IrctcProxyValidator.check(proxy, PROXY_TIMEOUT_MS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    internal fun latencyItem(
        results: List<Pair<SlotConfig, IrctcCheck?>>,
        directLatencyMs: Long? = null
    ): TatkalCheckItem {
        if (results.isEmpty()) {
            return TatkalCheckItem(KEY_LATENCY, "Proxy latency", null, "No bound slots")
        }
        val probed = results.filter { it.first.proxy.isConfigured() }
        if (probed.isEmpty()) {
            // Direct-only: green when reachable quickly (<800ms).
            return if (directLatencyMs != null) {
                val ok = directLatencyMs < LATENCY_OK_MS
                TatkalCheckItem(
                    KEY_LATENCY, "Proxy latency", ok,
                    "Direct Network: ${directLatencyMs}ms" + if (ok) "" else " ⚠ slow"
                )
            } else {
                TatkalCheckItem(
                    KEY_LATENCY, "Proxy latency", false,
                    "Direct Network: unreachable ⚠"
                )
            }
        }
        val latencies = probed.mapNotNull { it.second?.latencyMs }
        val hasSlow = latencies.any { it >= LATENCY_OK_MS }
        val hasFailure = probed.any { (_, check) ->
            check == null || !check.ok || check.latencyMs == null
        }
        val detail = probed.joinToString(" • ") { (cfg, check) ->
            val latency = check?.latencyMs
            when {
                latency == null -> "T${cfg.slot} Proxy: unknown ⚠"
                latency >= LATENCY_OK_MS -> "T${cfg.slot} Proxy: ${latency}ms ⚠ slow"
                else -> "T${cfg.slot} Proxy: ${latency}ms"
            }
        }
        val ok = !hasSlow && !hasFailure && latencies.size == probed.size
        return TatkalCheckItem(KEY_LATENCY, "Proxy latency", ok, detail)
    }

    /** Live direct reachability latency to IRCTC (HEAD, headers received). */
    internal suspend fun measureDirectLatencyMs(
        url: String = "https://www.irctc.co.in/nget/train-search",
        timeoutMs: Int = 4000
    ): Long? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val startMs = System.currentTimeMillis()
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "QuickBooking/Android")
            }
            conn.responseCode
            System.currentTimeMillis() - startMs
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Decision for the Auto-Assign Proxies button (pure; unit-tested). */
    enum class AutoAssignAction { ASSIGN_AND_RECHECK, TOAST_AND_OPEN_SLOTS }

    fun autoAssignAction(savedProxyCount: Int): AutoAssignAction =
        if (savedProxyCount > 0) {
            AutoAssignAction.ASSIGN_AND_RECHECK
        } else {
            AutoAssignAction.TOAST_AND_OPEN_SLOTS
        }

    // --- Check 3: device clock --------------------------------------------

    fun clockItem(
        clockOffsetMs: Long?,
        source: NtpClockSync.Source? = null
    ): TatkalCheckItem {
        val backendCalibrated = clockOffsetMs != null &&
            (source == NtpClockSync.Source.IRCTC_BACKEND ||
                source == NtpClockSync.Source.MANUAL_TRIM)
        val ok = backendCalibrated ||
            (clockOffsetMs != null && absMs(clockOffsetMs) < CLOCK_OK_MS)
        return TatkalCheckItem(
            key = KEY_CLOCK,
            label = "Device clock",
            ok = ok,
            detail = if (backendCalibrated) {
                "IRCTC Clock Calibrated (${formatClockOffset(clockOffsetMs)})"
            } else {
                formatClockOffset(clockOffsetMs)
            },
            fix = if (ok) TatkalFix.NONE else TatkalFix.SYNC_CLOCK
        )
    }

    // --- Check 4: bound forms ----------------------------------------------

    private fun formsItem(bound: List<SlotConfig>, profiles: ProfileStore): TatkalCheckItem {
        if (bound.isEmpty()) {
            return TatkalCheckItem(KEY_FORMS, "Bound forms", null, "No bound slots")
        }
        for (cfg in bound) {
            val reason = formFailure(profiles.cached(cfg.formId.trim()))
            if (reason != null) {
                return TatkalCheckItem(
                    key = KEY_FORMS,
                    label = "Bound forms",
                    ok = false,
                    detail = "T${cfg.slot} ⚠ $reason"
                )
            }
        }
        val detail = bound.joinToString(" • ") { "T${it.slot} ✓" }
        return TatkalCheckItem(KEY_FORMS, "Bound forms", true, detail)
    }

    private fun formFailure(profile: BookingProfile?): String? {
        if (profile == null) return "form missing"
        val j = profile.journey
        if (j.username.isBlank()) return "missing username"
        if (j.password.isBlank()) return "missing password"
        if (!Validation.isValidDate(j.date)) return "invalid or past date"
        if (profile.passengers.isEmpty()) return "no passengers"
        // Mirror BookingPayloadBuilder: payment.method wins, journey is fallback.
        val rawMethod = profile.payment.method.ifBlank { j.paymentMethod }
        if (rawMethod.isBlank() || BookingOptions.paymentMethodLabel(rawMethod).isBlank()) {
            return "missing payment method"
        }
        return null
    }

    // --- Check 5: battery optimization --------------------------------------

    internal fun batteryItem(context: Context): TatkalCheckItem {
        val ignoring = BatteryFix.isIgnoring(context)
        return TatkalCheckItem(
            key = KEY_BATTERY,
            label = "Battery optimization",
            ok = ignoring,
            detail = if (ignoring) {
                "Battery optimization disabled"
            } else {
                "Battery optimization is on"
            },
            fix = if (ignoring) TatkalFix.NONE else TatkalFix.OPEN_BATTERY_SETTINGS
        )
    }

    // --- Helpers --------------------------------------------------------------

    private suspend fun safeItem(
        key: String,
        label: String,
        block: suspend () -> TatkalCheckItem
    ): TatkalCheckItem = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        TatkalCheckItem(
            key = key,
            label = label,
            ok = null,
            detail = "Check failed: ${e.message ?: e.javaClass.simpleName}"
        )
    }

    private suspend fun awaitLoadQuietly(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Snapshot falls back to whatever is already cached.
        }
    }

    private fun absMs(ms: Long): Long =
        if (ms == Long.MIN_VALUE) Long.MAX_VALUE else abs(ms)
}
