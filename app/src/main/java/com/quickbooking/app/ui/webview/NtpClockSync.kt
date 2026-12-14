package com.quickbooking.app.ui.webview

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Proxy
import java.net.URL

/**
 * NTP atomic clock sync for millisecond-exact Tatkal triggers.
 *
 * Queries SNTP over UDP (time.google.com / time.cloudflare.com / pool.ntp.org,
 * 1.5s timeout each) and falls back to HTTPS `Date` headers (IRCTC, then
 * Google) when UDP is blocked on carrier networks. The resulting offset
 * (`serverTime - deviceTime`) is:
 * - exposed via [offsetMs] for Home/Grid status pills,
 * - persisted to `filesDir/ntp_offset.txt` so every `:slotN` process and
 *   cold start can reuse a fresh (<24h) calibration instantly,
 * - fed into the existing `serverOffsetMs` plumbing (TatkalPreWarm windows
 *   and the JS `DATA.serverOffsetMs` availability scheduler).
 * Never throws; null when every source fails.
 */
object NtpClockSync {

    private const val TAG = "QBNtp"
    private const val NTP_EPOCH_OFFSET_SEC = 2_208_988_800L
    private const val SNTP_PORT = 123
    private const val QUERY_TIMEOUT_MS = 1_500
    private const val PERSIST_MAX_AGE_MS = 24 * 3600_000L
    private const val FILE_NAME = "ntp_offset.txt"
    private const val MAX_SANE_OFFSET_MS = 6L * 3_600_000L

    /** Priority tier of an offset reading. Lower tier number wins:
     *  IRCTC_BACKEND (in-page DOM clock / NGET API `timeStamp`) >
     *  MANUAL_TRIM (user ±0.5s) > CDN_FALLBACK (HTTP Date / SNTP). */
    enum class Source { IRCTC_BACKEND, MANUAL_TRIM, CDN_FALLBACK }

    /** One recorded clock calibration: [offsetMs] measured at
     *  [calibratedAtWallMs] (device wall-clock ms at record time), tagged
     *  with its [source] tier. */
    data class Calibration(
        val baseOffsetMs: Long,
        val manualTrimMs: Long = 0L,
        val calibratedAtWallMs: Long,
        val source: Source = Source.CDN_FALLBACK
    ) {
        /** Effective offset applied everywhere: backend base + user trim. */
        val offsetMs: Long get() = baseOffsetMs + manualTrimMs
    }

    /** Clamps a manual trim to ±10s (pure; unit-tested). */
    internal fun clampedTrim(currentTrimMs: Long, deltaMs: Long): Long =
        (currentTrimMs + deltaMs).coerceIn(-10_000L, 10_000L)

    /**
     * Tier guard (pure): Tier1/Tier2 writes always land; a Tier3 (CDN)
     * reading lands only when nothing better was ever recorded, or the
     * stored record is itself Tier3 (refresh within tier). This is what
     * stops an Akamai CDN `Date` (+0.4s) from wiping the real IRCTC
     * backend offset (+8.0s).
     */
    fun canOverwrite(stored: Source?, incoming: Source): Boolean = when (incoming) {
        Source.IRCTC_BACKEND, Source.MANUAL_TRIM -> true
        Source.CDN_FALLBACK -> stored == null || stored == Source.CDN_FALLBACK
    }

    /** True when a CDN-tier reading may currently be applied. */
    fun acceptsCdn(): Boolean =
        canOverwrite(currentCalibration?.source, Source.CDN_FALLBACK)

    @Volatile
    private var currentCalibration: Calibration? = null

    /** Current in-memory calibration, or null when nothing recorded/loaded yet. */
    fun calibration(): Calibration? = currentCalibration

    private val SERVERS = listOf("time.google.com", "time.cloudflare.com", "pool.ntp.org")

    private val _offsetMs = MutableStateFlow<Long?>(null)
    val offsetMs: StateFlow<Long?> = _offsetMs.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /**
     * Rehearsal-mode simulated offset (ms), or null when inactive. Simulated
     * time replaces the tier offset for [correctedNowMs] ONLY: it is never
     * persisted to the tier file and never alters tier records, so clearing
     * it (null) resumes the real calibration on the next sync/sample.
     */
    private val _simulatedOffsetMs = MutableStateFlow<Long?>(null)
    val simulatedOffsetMs: StateFlow<Long?> = _simulatedOffsetMs.asStateFlow()

    /** Sets (or clears, with null) the rehearsal simulated offset. */
    fun setSimulatedOffsetMs(v: Long?) {
        _simulatedOffsetMs.value = v
    }

    /** Offset that makes device-now read as [targetEpochMs] (pure). */
    internal fun simulatedOffsetFor(targetEpochMs: Long, nowMs: Long): Long =
        targetEpochMs - nowMs

    /** Simulates the clock so "now" reads [targetEpochMs] from this moment on. */
    fun simulateClockTo(targetEpochMs: Long) {
        setSimulatedOffsetMs(simulatedOffsetFor(targetEpochMs, System.currentTimeMillis()))
    }

    /** "⏱ Synced ±12ms" / "⏱ Offset +1.4s" / "⏱ Clock" display label. */
    fun formatOffset(ms: Long?): String {
        if (ms == null) return "⏱ Clock"
        val abs = kotlin.math.abs(ms)
        return if (abs < 1_000L) {
            "⏱ Synced ±${abs}ms"
        } else {
            val sign = if (ms >= 0) "+" else "-"
            "⏱ Offset $sign${"%.1f".format(abs / 1000.0)}s"
        }
    }

    /**
     * Records an externally measured offset (IRCTC page-header clock or
     * HTTP Date sample) as the current calibration: updates state and
     * persists it so every process (Home / grid / slots) converges on the
     * same clock via [loadPersisted]. Insane values are dropped.
     */
    fun recordExternalOffset(context: Context, offsetMs: Long) {
        recordIrctcCalibration(context, offsetMs)
    }

    /**
     * Records an IRCTC-derived offset (page-header/API/HTTP-Date clock) as
     * the current calibration: updates state + [calibration] (calibratedAt =
     * now) and persists the 4-field file so every process converges via
     * [loadPersisted]. Insane values (|offset| > 6h) are dropped.
     */
    fun recordIrctcCalibration(context: Context, offsetMs: Long) {
        // Slot/page Tier-1 samples update the BASE only; user trim survives.
        val keptTrim = currentCalibration?.manualTrimMs ?: 0L
        if (applyCalibration(context, offsetMs, keptTrim, Source.IRCTC_BACKEND)) {
            Log.w(TAG, "IRCTC calibration recorded ${formatOffset(offsetMs)}")
        }
    }

    /**
     * Records a Tier-3 CDN/SNTP fallback offset. Refused (returns false,
     * state untouched) when a Tier-1/2 calibration exists.
     */
    fun recordCdnFallback(context: Context, offsetMs: Long): Boolean =
        applyCalibration(
            context, offsetMs,
            currentCalibration?.manualTrimMs ?: 0L,
            Source.CDN_FALLBACK
        )

    /** Genuine IRCTC backend capture (Re-Sync probe success): updates the
     *  base AND resets manual trim to 0 — the only path that clears trim. */
    private fun recordBackendResetTrim(context: Context, baseOffsetMs: Long): Boolean =
        applyCalibration(context, baseOffsetMs, 0L, Source.IRCTC_BACKEND)

    private fun applyCalibration(
        context: Context,
        baseOffsetMs: Long,
        trimMs: Long,
        source: Source,
        calibratedAtWallMs: Long = System.currentTimeMillis()
    ): Boolean {
        val effectiveMs = baseOffsetMs + trimMs
        if (kotlin.math.abs(effectiveMs) > MAX_SANE_OFFSET_MS) {
            Log.w(TAG, "Calibration rejected (insane): $effectiveMs")
            return false
        }
        val stored = currentCalibration?.source
        if (!canOverwrite(stored, source)) {
            Log.w(TAG, "Calibration $source REFUSED (stored=$stored wins): $effectiveMs")
            return false
        }
        _offsetMs.value = effectiveMs
        persist(context, baseOffsetMs, calibratedAtWallMs, source, trimMs)
        return true
    }

    /**
     * Nudges the current calibration by [deltaMs] (manual ± trim): base is
     * the current [calibration] offset (falling back to [offsetMs] state,
     * then 0); the result is clamped to ±6h and recorded/persisted via
     * [recordIrctcCalibration].
     */
    fun adjustTrimMs(context: Context, deltaMs: Long) {
        val cur = calibration()
        applyCalibration(
            context = context,
            baseOffsetMs = cur?.baseOffsetMs ?: 0L,
            trimMs = clampedTrim(cur?.manualTrimMs ?: 0L, deltaMs),
            source = cur?.source ?: Source.MANUAL_TRIM,
            calibratedAtWallMs = cur?.calibratedAtWallMs ?: System.currentTimeMillis()
        )
    }

    /** Outcome of [resyncNow], for honest user feedback. */
    sealed interface ResyncOutcome {
        /** Hidden probe read the real IRCTC backend clock (Tier 1). */
        data class BackendSynced(val offsetMs: Long) : ResyncOutcome

        /** A slot's live Tier-1 calibration was already fresh; kept as-is. */
        data class SlotLiveKept(val offsetMs: Long) : ResyncOutcome

        /** Probe failed; previously saved calibration kept untouched. */
        data class KeptSaved(val offsetMs: Long, val source: Source) : ResyncOutcome

        /** Backend unreachable and nothing saved to keep. */
        data object FailedNoSaved : ResyncOutcome
    }

    /**
     * Re-Sync Now: refresh the calibration from IRCTC's REAL backend clock,
     * never from the Akamai CDN `Date` header when a backend/manual offset
     * exists. Order: (1) a slot's fresh Tier-1 calibration is already live —
     * keep it; (2) hidden-WebView probe of the rendered `[HH:MM:SS]` clock
     * -> Tier 1; (3) probe failed -> keep any saved calibration untouched;
     * (4) only when nothing was ever recorded, CDN/SNTP fallback (Tier 3).
     */
    suspend fun resyncNow(context: Context): ResyncOutcome {
        val cal = calibration()
        // Step A: a slot currently has IRCTC loaded — its Tier-1 samples
        // keep this calibration fresh; keep it (incl. user trim).
        if (cal != null && cal.source == Source.IRCTC_BACKEND &&
            System.currentTimeMillis() - cal.calibratedAtWallMs < 10 * 60_000L
        ) {
            return ResyncOutcome.SlotLiveKept(cal.offsetMs)
        }
        // Step B: no live slot sample — hidden-WebView probe (6s) for the
        // real rendered backend clock. Success is the ONLY path that
        // resets manual trim to 0.
        val probed = runCatching { probeIrctcBackendClock(context) }.getOrNull()
            ?.takeIf { IrctcPageClock.isSaneOffset(it) }
        if (probed != null) {
            recordBackendResetTrim(context, probed)
            return ResyncOutcome.BackendSynced(probed)
        }
        // Step C: probe blocked/timed out — NEVER overwrite with CDN/NTP
        // time. Keep any saved calibration (any tier) untouched; with
        // nothing saved there is simply nothing to apply.
        val saved = calibration()
        return if (saved != null) {
            ResyncOutcome.KeptSaved(saved.offsetMs, saved.source)
        } else {
            ResyncOutcome.FailedNoSaved
        }
    }

    // Extraction script for the probe WebView: returns [clockText, jsNowMs]
    // for the first trustworthy IRCTC DOM clock, else null. Full datetimes
    // anywhere in short elements; time-only only inside header containers.
    private const val PROBE_JS = """(function(){
      var nameRe=/(\d{1,2})[- ]([A-Za-z]{3,9})[- ](\d{4})[,\s]*\[?\s*(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?\s*\]?/;
      var numRe=/(\d{1,2})[-/](\d{1,2})[-/](\d{4})[,\s]*\[?\s*(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?\s*\]?/;
      var timeRe=/(\d{1,2}):(\d{2}):(\d{2})(?:\s*([AaPp][Mm]))?\s*\]?/;
      var sels='header, nav, app-header, [class*="header" i], [id*="header" i], [class*="navbar" i], [class*="topbar" i], [class*="time" i], [class*="date" i], [class*="clock" i]';
      var nodes=document.querySelectorAll(sels); var ht='';
      for(var i=0;i<nodes.length;i++){var t=(nodes[i].innerText||nodes[i].textContent||''); if(t) ht+=' '+t.slice(0,4000);}
      var m=ht.match(nameRe)||ht.match(numRe);
      if(m) return [m[0], Date.now()];
      var tm=ht.match(timeRe); if(tm) return [tm[0], Date.now()];
      return null;
    })()"""

    /**
     * Hidden-WebView probe: loads ONE lightweight IRCTC page in-process
     * and extracts the rendered backend clock from the DOM (never the CDN
     * Date header). Returns the backend offset ms, or null when blocked /
     * timed out / no clock rendered. Main thread; the WebView is always
     * destroyed. One page load per call (user-initiated Re-Sync only).
     */
    private suspend fun probeIrctcBackendClock(context: Context): Long? =
        withContext(Dispatchers.Main) {
            var webView: WebView? = null
            try {
                withTimeoutOrNull(6_000L) {
                    suspendCancellableCoroutine { cont ->
                        val wv = WebView(context.applicationContext)
                        webView = wv
                        wv.settings.javaScriptEnabled = true
                        wv.settings.domStorageEnabled = true
                        val handler = Handler(Looper.getMainLooper())
                        var attempts = 0
                        var poller: Runnable? = null
                        fun finish(value: Long?) {
                            runCatching { poller?.let { handler.removeCallbacks(it) } }
                            if (cont.isActive) cont.resume(value)
                        }
                        val poll = object : Runnable {
                            override fun run() {
                                if (!cont.isActive) return
                                if (++attempts > 12) {
                                    finish(null)
                                    return
                                }
                                runCatching {
                                    wv.evaluateJavascript(PROBE_JS) { result ->
                                        val arr = runCatching {
                                            org.json.JSONArray(result)
                                        }.getOrNull()
                                        val text = arr?.optString(0)?.trim().orEmpty()
                                        val jsNow = arr?.optLong(1, 0L) ?: 0L
                                        if (text.isNotEmpty() && jsNow > 0L) {
                                            val pageMs = IrctcPageClock.parseHeaderClockText(
                                                text, jsNow
                                            )
                                            val off = pageMs?.let {
                                                IrctcPageClock.offsetFromPageTime(it, jsNow)
                                            }
                                            if (off != null && IrctcPageClock.isSaneOffset(off)) {
                                                finish(off)
                                                return@evaluateJavascript
                                            }
                                        }
                                        handler.postDelayed(this, 700L)
                                    }
                                }.onFailure { handler.postDelayed(this, 700L) }
                            }
                        }
                        poller = poll
                        wv.webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                handler.postDelayed(poll, 500L)
                            }
                        }
                        cont.invokeOnCancellation { runCatching { wv.destroy() } }
                        wv.loadUrl("https://www.irctc.co.in/nget/train-search")
                    }
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { webView?.destroy() }
            }
        }

    /** Loads a persisted fresh (<24h) offset into state (and [calibration]);
     *  returns it or null. */
    fun loadPersisted(context: Context): Long? {
        val parsed = readPersisted(context) ?: return null
        _offsetMs.value = parsed.offsetMs
        currentCalibration = parsed
        return parsed.offsetMs
    }

    /**
     * Parses one persisted line ("offset|wall|elapsed|calibratedAt|SOURCE").
     * Legacy 3/4-field lines default calibratedAt to the wall field and
     * source to CDN_FALLBACK. Pure — unit-tested.
     */
    internal fun parsePersistedLine(line: String): Calibration? {
        val parts = line.trim().split("|")
        val base = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val wall = parts.getOrNull(1)?.toLongOrNull() ?: return null
        val calibratedAt = parts.getOrNull(3)?.toLongOrNull() ?: wall
        val source = runCatching {
            Source.valueOf(parts.getOrNull(4).orEmpty().trim().uppercase())
        }.getOrNull() ?: Source.CDN_FALLBACK
        val trim = (parts.getOrNull(5)?.toLongOrNull() ?: 0L)
            .coerceIn(-10_000L, 10_000L)
        return Calibration(
            baseOffsetMs = base,
            manualTrimMs = trim,
            calibratedAtWallMs = calibratedAt,
            source = source
        )
    }

    // Legacy 3/4-field files parse via parsePersistedLine (source defaults
    // to CDN_FALLBACK); 5-field files carry the tier explicitly as field 5.
    private fun readPersisted(context: Context): Calibration? = runCatching {
        val f = File(context.filesDir, FILE_NAME)
        if (!f.isFile) return null
        val parts = f.readText(Charsets.UTF_8).trim().split("|")
        val offset = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val atMs = parts.getOrNull(1)?.toLongOrNull() ?: return null
        // Age by elapsedRealtime when recorded (immune to wall-clock jumps
        // backwards making a stale offset immortal); wall clock fallback
        // for legacy 2-field files.
        val elapsedAt = parts.getOrNull(2)?.toLongOrNull()
        val ageMs = if (elapsedAt != null) {
            android.os.SystemClock.elapsedRealtime() - elapsedAt
        } else {
            System.currentTimeMillis() - atMs
        }
        if (ageMs < 0L || ageMs > PERSIST_MAX_AGE_MS) return null
        parsePersistedLine(f.readText(Charsets.UTF_8))
    }.getOrNull()

    // File format "offset|wallMs|elapsedMs|calibratedAtWallMs|SOURCE"
    // (5th field = tier; legacy 3/4-field files still parse — see
    // parsePersistedLine). Also latches the in-memory [calibration] so
    // every record path updates calibration().
    private fun persist(
        context: Context,
        baseOffsetMs: Long,
        calibratedAtWallMs: Long = System.currentTimeMillis(),
        source: Source = Source.CDN_FALLBACK,
        trimMs: Long = 0L
    ) {
        currentCalibration = Calibration(baseOffsetMs, trimMs, calibratedAtWallMs, source)
        runCatching {
            File(context.filesDir, FILE_NAME).writeText(
                "$baseOffsetMs|${System.currentTimeMillis()}|" +
                    "${android.os.SystemClock.elapsedRealtime()}|$calibratedAtWallMs|${source.name}|$trimMs",
                Charsets.UTF_8
            )
        }
    }

    /** Full sync: SNTP servers in order, then HTTPS Date fallbacks.
     *  Updates [offsetMs], persists on success, returns the offset. */
    suspend fun sync(context: Context, httpsProxy: Proxy? = null): Long? =
        withContext(Dispatchers.IO) {
            if (_syncing.value) {
                return@withContext _offsetMs.value
            }
            _syncing.value = true
            try {
                // Median-of-3 with RTT bound: one lying/slow server cannot
                // skew the trigger (samples with RTT > 1000ms discarded).
                val samples = mutableListOf<Long>()
                for (server in SERVERS) {
                    val sample = querySntp(server, QUERY_TIMEOUT_MS) ?: continue
                    if (sample.second <= 1_000L) samples += sample.first
                }
                if (samples.isNotEmpty()) {
                    val offset = samples.sorted()[samples.size / 2]
                    recordCdnFallback(context, offset)
                    Log.w(TAG, "SNTP synced median offset=${formatOffset(offset)} samples=$samples")
                    return@withContext _offsetMs.value
                }
                // UDP blocked (carrier NAT): HTTPS Date fallbacks.
                val httpsOffset = fetchHttpsOffset(httpsProxy)
                if (httpsOffset != null) {
                    recordCdnFallback(context, httpsOffset)
                    Log.w(TAG, "HTTPS clock synced offset=${formatOffset(httpsOffset)}")
                    return@withContext _offsetMs.value
                }
                // Last resort: previously persisted calibration.
                loadPersisted(context.applicationContext)
            } catch (t: Throwable) {
                Log.w(TAG, "NTP sync failed", t)
                _offsetMs.value
            } finally {
                _syncing.value = false
            }
        }

    /** Single SNTP query; returns (offsetMs, roundTripMs) or null. */
    private fun querySntp(server: String, timeoutMs: Int): Pair<Long, Long>? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket().apply { soTimeout = timeoutMs }
            val packet = ByteArray(48)
            packet[0] = 0x23 // LI=0, VN=4, Mode=3 (client)
            val nowMs = System.currentTimeMillis()
            writeNtpTimestamp(packet, 40, nowMs)
            val request = DatagramPacket(packet, packet.size, InetAddress.getByName(server), SNTP_PORT)
            val t1 = System.currentTimeMillis()
            socket.send(request)
            val responsePacket = DatagramPacket(ByteArray(48), 48)
            socket.receive(responsePacket)
            val t4 = System.currentTimeMillis()
            val data = responsePacket.data
            if (data.size < 48) return null
            val t2 = readNtpTimestamp(data, 32)
            val t3 = readNtpTimestamp(data, 40)
            if (t2 == 0L || t3 == 0L) return null
            ((t2 - t1) + (t3 - t4)) / 2 to (t4 - t1)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun writeNtpTimestamp(packet: ByteArray, offset: Int, epochMs: Long) {
        val sec = epochMs / 1000 + NTP_EPOCH_OFFSET_SEC
        val frac = ((epochMs % 1000) * (1L shl 32) / 1000)
        packet[offset] = ((sec shr 24) and 0xFF).toByte()
        packet[offset + 1] = ((sec shr 16) and 0xFF).toByte()
        packet[offset + 2] = ((sec shr 8) and 0xFF).toByte()
        packet[offset + 3] = (sec and 0xFF).toByte()
        packet[offset + 4] = ((frac shr 24) and 0xFF).toByte()
        packet[offset + 5] = ((frac shr 16) and 0xFF).toByte()
        packet[offset + 6] = ((frac shr 8) and 0xFF).toByte()
        packet[offset + 7] = (frac and 0xFF).toByte()
    }

    private fun readNtpTimestamp(packet: ByteArray, offset: Int): Long {
        fun u(i: Int) = packet[offset + i].toLong() and 0xFF
        val sec = (u(0) shl 24) or (u(1) shl 16) or (u(2) shl 8) or u(3)
        val frac = (u(4) shl 24) or (u(5) shl 16) or (u(6) shl 8) or u(7)
        if (sec == 0L) return 0L
        return (sec - NTP_EPOCH_OFFSET_SEC) * 1000 + frac * 1000 / (1L shl 32)
    }

    /** HTTPS Date-header offset: IRCTC first (also the slot proxy route),
     *  then Google. Returns server-device offset ms or null. */
    private fun fetchHttpsOffset(proxy: Proxy?): Long? {
        val targets = listOf(
            "https://www.irctc.co.in/nget/train-search",
            "https://www.google.com/generate_204"
        )
        for (target in targets) {
            try {
                val url = URL(target)
                val conn = (if (proxy != null) {
                    url.openConnection(proxy)
                } else {
                    url.openConnection()
                } as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 5_000
                    readTimeout = 5_000
                    instanceFollowRedirects = false
                }
                val serverMs = conn.getHeaderFieldDate("Date", 0L)
                conn.disconnect()
                if (serverMs > 0L) {
                    // Header is whole-second: midpoint estimate (+500ms).
                    return serverMs + 500L - System.currentTimeMillis()
                }
            } catch (_: Throwable) {
                continue
            }
        }
        return null
    }

    /**
     * Current corrected epoch ms using the best known offset (0 if none).
     * An active rehearsal simulated offset replaces the tier offset here.
     */
    fun correctedNowMs(): Long =
        System.currentTimeMillis() + (_simulatedOffsetMs.value ?: (_offsetMs.value ?: 0L))
}
