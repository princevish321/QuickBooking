package com.quickbooking.app.ui.webview

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.util.Log
import android.webkit.ConsoleMessage
import com.quickbooking.app.BuildConfig
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.HttpAuthHandler
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.quickbooking.app.data.local.UpiAppResolver
import com.quickbooking.app.data.model.ProxyConfig

class BookingWebViewManager(
    private val context: Context,
    private val onEvent: (String, String) -> Unit,
    private val onUrlChanged: (String) -> Unit,
    private val onProgressChanged: (Int) -> Unit,
    private val onPageStarted: (String) -> Unit,
    private val onPageFinished: (String) -> Unit,
    private val preferredUpiPackageProvider: () -> String = { "" },
    private val slotMode: Boolean = false,
    private val slotUserAgent: String? = null,
    private val fingerprintScript: String? = null,
    proxyAuth: ProxyConfig? = null
) {
    /** Mutable copy of the constructor proxy snapshot; cleared on
     *  switch-to-direct so stale creds can never answer later challenges. */
    private var activeProxyAuth: ProxyConfig? = proxyAuth

    /** Drops stored proxy credentials (switch-to-direct). */
    fun clearProxyAuth() {
        activeProxyAuth = null
    }
    /** Slot activities only (UA/fingerprint injected): Akamai-block signals
     *  are reported for slots regardless of proxy state; main-process booking
     *  (both null) never emits them. */
    private val isSlotMode: Boolean =
        slotMode || slotUserAgent != null || fingerprintScript != null

    // NOTE (master audit P0): there is deliberately NO silent-recovery state
    // here any more. The old flow wiped all cookies + reloaded the portal on
    // the first main-frame failure, destroying authenticated sessions. Load
    // failures now surface the user-directed recovery overlay only.

    @Volatile
    private var emittedErrorThisLoad: Boolean = false

    // Live popup bridge WebView (window.open), tracked for cleanup so a
    // never-navigating popup cannot leak (master audit D3).
    private var livePopup: android.webkit.WebView? = null

    // Throttled subresource-failure diagnostics (log-only, max 5 per load).
    @Volatile
    private var subresourceLogCount: Int = 0

    @Volatile
    private var currentLoadFailed: Boolean = false

    @Volatile
    private var lastFailedUrl: String = ""

    @Volatile
    private var lastHttpErrorCode: Int = 0

    private var lastVisitedUrl: String = ""
    private var lastVisitedAtMs: Long = 0L
    private var lastPageStartedUrl: String = ""
    private var mainPageFinishedOnce: Boolean = false
    private var injectedForCurrentLoad: Boolean = false
    private var lastBridgeEventKey: String = ""
    private var lastBridgeEventAtMs: Long = 0L
    private val eventLock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    // Document-start fingerprint script (slot processes only): held as Any so
    // this compiles regardless of the exact disposable type in webkit 1.11;
    // closed best-effort in destroy(). Null fingerprintScript => both stay null
    // and main-process behavior is unchanged.
    private var startScriptDisposable: Any? = null
    private var fingerprintScriptFallback: String? = null

    /**
     * Set by the hosting screen (WebView Activity) to an ActivityResultLauncher
     * launch lambda. UPI intents are launched through it WITHOUT
     * FLAG_ACTIVITY_NEW_TASK so the UPI app stays in our task and returns its
     * result (and control) straight back to the WebView when the PIN flow ends.
     * Null when no Activity launcher is registered (fallback: startActivity).
     */
    var upiActivityLauncher: ((Intent) -> Boolean)? = null

    @Volatile
    var upiPaymentInFlight: Boolean = false
        private set

    private val postPaymentScanRunnables = mutableListOf<Runnable>()

    /** Never pause JS timers / drop the gateway session during a UPI payment. */
    fun keepWebViewAliveForPayment() {
        runCatching { webView.resumeTimers() }
        runCatching { webView.onResume() }
        runCatching { webView.requestFocus() }
    }

    /**
     * Called from the ActivityResultLauncher callback (and, if the callback was
     * missed, from host ON_RESUME via [onHostResumed]). Parses the UPI result,
     * brings the WebView back to the foreground alive, notifies the UI, then
     * scans the page for the IRCTC booking outcome.
     */
    fun onUpiActivityResult(resultCode: Int, data: Intent?) {
        val info = UpiPaymentResultParser.parse(
            resultCode = resultCode,
            response = data?.getStringExtra("response")
        )
        upiPaymentInFlight = false
        keepWebViewAliveForPayment()
        val payload = JsonObject().apply {
            addProperty("status", info.status.name)
            addProperty("txnRef", info.txnRef)
            addProperty("txnId", info.txnId)
            addProperty("approvalRef", info.approvalRef)
            addProperty("reason", info.reason)
            addProperty("message", info.message)
        }.toString()
        dispatchEvent("upi_return", payload)
        schedulePostPaymentScans()
    }

    /**
     * Host ON_RESUME hook. Always keeps timers alive; only synthesizes a UPI
     * return when we launched a payment and the launcher callback never fired
     * (e.g. the UPI app closed without delivering a result).
     */
    fun onHostResumed() {
        keepWebViewAliveForPayment()
        if (upiPaymentInFlight) {
            onUpiActivityResult(UpiPaymentResultParser.RESULT_CANCELED, null)
        }
    }

    /** Repeated DOM scans after UPI return while the gateway redirects to IRCTC. */
    fun schedulePostPaymentScans() {
        cancelPostPaymentScans()
        val delays = listOf(0L, 2_500L, 6_000L, 12_000L)
        delays.forEach { delayMs ->
            val runnable = Runnable { scanPaymentOutcomeNow() }
            postPaymentScanRunnables += runnable
            mainHandler.postDelayed(runnable, delayMs)
        }
    }

    private fun cancelPostPaymentScans() {
        postPaymentScanRunnables.forEach { mainHandler.removeCallbacks(it) }
        postPaymentScanRunnables.clear()
    }

    fun scanPaymentOutcomeNow() {
        keepWebViewAliveForPayment()
        runCatching {
            webView.evaluateJavascript(buildPostPaymentScanScript(), null)
        }
    }

    private fun dispatchEvent(type: String, payload: String) {
        val safeType = type.trim()
        if (safeType.isEmpty()) return
        val safePayload = payload.trim()
        val now = System.currentTimeMillis()
        synchronized(eventLock) {
            val key = "$safeType|$safePayload"
            if (key == lastBridgeEventKey && (now - lastBridgeEventAtMs) < 300L) {
                return
            }
            lastBridgeEventKey = key
            lastBridgeEventAtMs = now
        }
        mainHandler.post {
            if (safeType == "qr_code" && !safePayload.contains("\"clear\"")) {
                // Real QR DOM detected at 6/6: lock auto-fit zoom so pane
                // relayouts / viewport restamps don't zoom it back out.
                autoFitLockedForQr = true
                // Native zoom-to-fit (crisp re-rasterization, zero DOM
                // clipping of the QR quiet zone): step page zoom by the
                // detector-computed factor once per signature. The factor
                // targets <=72% of both visible dimensions, so the full
                // QR square + white quiet zone stays inside the tile.
                runCatching {
                    val zObj = JsonParser.parseString(safePayload).asJsonObject
                    val factor = zObj.get("zoomFactor")
                        ?.takeIf { it.isJsonPrimitive }?.asDouble ?: 1.0
                    val sig = zObj.get("zoomSig")
                        ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    if (sig.isNotBlank() && sig != lastQrZoomSig && (factor > 1.02 || factor < 0.98)) {
                        lastQrZoomSig = sig
                        val cur = webView.scale
                        if (cur > 0f) {
                            zoomToScale((cur * factor.toFloat()).coerceIn(cur * 0.25f, cur * 4f))
                        }
                    }
                }
            }
            onEvent(safeType, safePayload)
        }
    }

    /** Current viewport mode: true = grid/quadrant (1280px desktop
     *  layout), false = expanded (1280px auto-fit). Re-applied on load. */
    @Volatile
    private var viewportGridMode: Boolean = false

    @Volatile
    private var lastPaneWidthPx: Int = 0

    @Volatile
    private var lastPaneHeightPx: Int = 0

    /** Latest AutoFit plan scale (percent). Single scale authority: the grid
     *  meta viewport initial-scale derives from this, matching
     *  setInitialScale (master audit R1). */
    @Volatile
    private var lastPlanScalePercent: Int = 100

    /** True while the QR card is zoom-locked at 6/6 (detector zoom-to-fit):
     *  pane relayouts must not zoom it back out. Set when a real QR is
     *  detected (qr_code bridge event); cleared by manual Fit/-/＋ taps
     *  or any non-gateway navigation (incl. post-payment PNR/CNF). */
    @Volatile
    var autoFitLockedForQr: Boolean = false
        private set

    /** Last detector zoom signature applied via native zoom (dedupes
     *  repeated qr_code posts; cleared on manual zoom/unlock). */
    @Volatile
    private var lastQrZoomSig: String? = null

    /**
     * Rewrites IRCTC's meta viewport in the DOM (IRCTC ships
     * `user-scalable=no`, which defeats overview fit and pinch zoom):
     * grid panes get a 1280px desktop layout at fit scale (auto-fitted
     * to the tile width by the pane plan) with zoom allowed; the
     * expanded view gets the same 1280px layout auto-fitted to the
     * screen width in-page. A MutationObserver re-stamps the meta if
     * the page rewrites it.
     * Main thread only; harmless on non-IRCTC pages.
     */
    fun applyViewportOverride(grid: Boolean) {
        viewportGridMode = grid
        // Capture pinch zoom before the meta restamp (master audit R1/V3):
        // changing initial-scale can snap the effective scale back on the
        // next layout, losing the user's zoom across Expand<->Grid.
        val preScale = runCatching { webView.scale }.getOrDefault(0f)
        val js = IrctcBrowserStealthConfig.viewportJs(
            grid, lastPlanScalePercent / 100f
        )
        runCatching { webView.evaluateJavascript(js, null) }
        android.util.Log.w(
            "QBWebView",
            "viewport grid=$grid planScale=$lastPlanScalePercent preScale=$preScale"
        )
        if (preScale > 0f) {
            webView.postDelayed({ zoomToScale(preScale) }, 150L)
        }
    }

    private fun reapplyViewportJs() {
        // Cheap re-stamp on page loads with the current mode (no log spam:
        // applyViewportOverride logs; this path stays quiet).
        val js = IrctcBrowserStealthConfig.viewportJs(
            viewportGridMode, lastPlanScalePercent / 100f
        )
        runCatching { webView.evaluateJavascript(js, null) }
    }

    /** Bounded zoom stepping toward [target] (Chromium steps ~10%/call). */
    private fun zoomToScale(target: Float) {
        runCatching {
            var guard = 0
            while (webView.scale > target * 1.06f && guard++ < 30) {
                if (!webView.zoomOut()) break
            }
            guard = 0
            while (webView.scale < target * 0.94f && guard++ < 30) {
                if (!webView.zoomIn()) break
            }
        }
    }

    fun zoomInStep() {
        autoFitLockedForQr = false // manual zoom releases the QR zoom lock
        lastQrZoomSig = null
        runCatching { webView.evaluateJavascript("window.__qbQrZoomUnlock && window.__qbQrZoomUnlock()", null) }
        runCatching { webView.zoomIn() }
        android.util.Log.w("QBWebView", "zoom in scale=${webView.scale}")
    }

    fun zoomOutStep() {
        autoFitLockedForQr = false // manual zoom releases the QR zoom lock
        lastQrZoomSig = null
        runCatching { webView.evaluateJavascript("window.__qbQrZoomUnlock && window.__qbQrZoomUnlock()", null) }
        runCatching { webView.zoomOut() }
        android.util.Log.w("QBWebView", "zoom out scale=${webView.scale}")
    }

    /** Fit: re-apply the pane plan, then step zoom back to the pane's
     *  initial scale (bounded both directions). With no known pane, Fit is
     *  a no-op (master audit R5: the old fallback zoomed to 100% and
     *  cropped quadrant content). */
    fun fitAutoFitZoom() {
        autoFitLockedForQr = false // manual Fit tap releases the QR zoom lock
        lastQrZoomSig = null
        runCatching { webView.evaluateJavascript("window.__qbQrZoomUnlock && window.__qbQrZoomUnlock()", null) }
        if (lastPaneWidthPx <= 0 || lastPaneHeightPx <= 0) {
            android.util.Log.w(
                "QBWebView",
                "zoom fit skipped (pane unknown) scale=${runCatching { webView.scale }.getOrNull()}"
            )
            return
        }
        val dm = context.resources.displayMetrics
        val plan = WebViewAutoFit.planForPane(
            lastPaneWidthPx, lastPaneHeightPx, dm.widthPixels, dm.heightPixels
        )
        WebViewAutoFit.applyTo(webView, plan)
        lastPlanScalePercent = plan.initialScalePercent
        val target = plan.initialScalePercent / 100f
        android.util.Log.w(
            "QBWebView",
            "autofit pane=${lastPaneWidthPx}x${lastPaneHeightPx} scale=${plan.initialScalePercent} zoom=true"
        )
        zoomToScale(target)
        android.util.Log.w("QBWebView", "zoom fit target=$target scale=${webView.scale}")
    }

    /** Re-applies the auto-fit plan for a new pane size (grid relayout).
     *  Main thread only (engine posts relayouts to the main looper). */
    fun applyAutoFitForPane(paneWidthPx: Int, paneHeightPx: Int) {
        lastPaneWidthPx = paneWidthPx
        lastPaneHeightPx = paneHeightPx
        val dm = context.resources.displayMetrics
        val plan = WebViewAutoFit.planForPane(
            paneWidthPx, paneHeightPx, dm.widthPixels, dm.heightPixels
        )
        lastPlanScalePercent = plan.initialScalePercent
        if (autoFitLockedForQr) {
            // QR zoom lock at 6/6: keep the pane bookkeeping above, but
            // don't re-apply the fit plan / viewport restamp — either
            // would zoom the scannable QR back out mid-scan.
            android.util.Log.w(
                "QBWebView",
                "autofit pane relayout held (QR zoom lock) pane=${paneWidthPx}x${paneHeightPx}"
            )
            return
        }
        WebViewAutoFit.applyTo(webView, plan)
        // Keep the grid meta viewport's initial-scale aligned with the plan
        // (single scale authority, master audit R1). Same-string restamps
        // are no-ops in-page, so this only fires on actual pane changes.
        if (viewportGridMode) reapplyViewportJs()
        android.util.Log.w(
            "QBWebView",
            "autofit pane=${paneWidthPx}x${paneHeightPx} scale=${plan.initialScalePercent} zoom=true"
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    val webView: WebView = WebView(context).apply {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        if (!BuildConfig.DEBUG) {
            runCatching { WebView.setWebContentsDebuggingEnabled(false) }
        }
        applyRequestedWithSuppression(settings)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // UA is applied below via IrctcBrowserStealthConfig.applyTo
            // (after WebViewAutoFit, so zoom settings stay AutoFit-owned):
            // fixed desktop-mode UA so payment/QR pages render their
            // desktop UI in-tab; Sec-CH-UA hints derive from the same
            // string inside applyTo.
        }
        // Auto-fit overview + pinch zoom (plan also re-applied on every
        // grid pane relayout via applyAutoFitForPane).
        val dm0 = context.resources.displayMetrics
        WebViewAutoFit.applyTo(
            this,
            WebViewAutoFit.planForPane(
                dm0.widthPixels, dm0.heightPixels, dm0.widthPixels, dm0.heightPixels
            )
        )
        android.util.Log.w(
            "QBWebView",
            "autofit initial scale=100 zoom=true wideViewPort=true overview=true"
        )
        // Stealth UA / X-Requested-With / cookies after WebViewAutoFit
        // (zoom/initialScale above); applyTo does not reset zoom settings.
        IrctcBrowserStealthConfig.applyTo(this)
        addJavascriptInterface(QbBridge(::dispatchEvent), "QbBridge")
        webChromeClient = object : WebChromeClient() {
            // Page-initiated window.close(): clean up the tracked popup so
            // it cannot leak as an invisible orphan (master audit D3).
            override fun onCloseWindow(window: WebView?) {
                val popup = livePopup
                livePopup = null
                if (popup != null && popup !== window) {
                    runCatching { popup.destroy() }
                }
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onProgressChanged(newProgress)
                if (newProgress >= 85 && !injectedForCurrentLoad) {
                    val curUrl = view?.url.orEmpty()
                    if (curUrl.startsWith("http://", ignoreCase = true) ||
                        curUrl.startsWith("https://", ignoreCase = true)
                    ) {
                        notifyPageReady(curUrl, markFinished = false)
                    }
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val mainView = view ?: return false
                val popupBridge = WebView(context).apply {
                    applyRequestedWithSuppression(settings)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    // Same stealth UA / X-Requested-With / cookies as the
                    // main slot WebView (does not touch the zoom settings above).
                    IrctcBrowserStealthConfig.applyTo(this)
                    webViewClient = object : WebViewClient() {
                        // Popup failure handling (master audit D3): a dead or
                        // failed popup must never kill the host process
                        // (platform default on renderer-gone) or strand a
                        // blank orphan — destroy it and surface on the main
                        // view once, like a main-frame failure.
                        private fun failPopup() {
                            runCatching { destroy() }
                            if (livePopup === this@apply) livePopup = null
                            currentLoadFailed = true
                            if (!emittedErrorThisLoad) {
                                emittedErrorThisLoad = true
                                onEvent("http_error", "0")
                            }
                        }

                        override fun onReceivedError(
                            popup: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) failPopup()
                        }

                        override fun onReceivedHttpError(
                            popup: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: android.webkit.WebResourceResponse?
                        ) {
                            val status = runCatching { errorResponse?.statusCode }.getOrNull()
                            if (request?.isForMainFrame == true && status != null && status >= 400) {
                                failPopup()
                            }
                        }

                        override fun onReceivedSslError(
                            popup: WebView?,
                            handler: android.webkit.SslErrorHandler?,
                            error: android.net.http.SslError?
                        ) {
                            runCatching { handler?.cancel() }
                            failPopup()
                        }

                        override fun onRenderProcessGone(
                            popup: WebView?,
                            detail: android.webkit.RenderProcessGoneDetail?
                        ): Boolean {
                            failPopup()
                            return true
                        }

                        override fun shouldOverrideUrlLoading(
                            popup: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            // Only main-frame popup navigations transfer to
                            // the main view; subresources/iframes stay local.
                            if (request?.isForMainFrame == false) return false
                            val popupUrl = request?.url?.toString().orEmpty()
                            if (popupUrl.startsWith("http://", ignoreCase = true) ||
                                popupUrl.startsWith("https://", ignoreCase = true)
                            ) {
                                mainView.loadUrl(popupUrl)
                            } else {
                                launchExternalPaymentUri(popupUrl)
                            }
                            runCatching { destroy() }
                            if (livePopup === this@apply) livePopup = null
                            return true
                        }
                    }
                }
                livePopup = popupBridge
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                if (transport == null) {
                    runCatching { popupBridge.destroy() }
                    if (livePopup === popupBridge) livePopup = null
                    return false
                }
                transport.webView = popupBridge
                resultMsg.sendToTarget()
                return true
            }

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                val msg = consoleMessage?.message()?.trim().orEmpty()
                if (msg.isBlank()) return true
                val bridgeEvent = parseBridgeConsoleEvent(msg)
                if (bridgeEvent != null) {
                    dispatchEvent(bridgeEvent.first, bridgeEvent.second)
                    return true
                }
                val isError = consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR
                if (shouldForwardConsoleMessage(msg, isError)) {
                    dispatchEvent("log", "[console] $msg")
                }
                if (isError) {
                    val currentUrl = runCatching { this@apply.url }.getOrNull().orEmpty()
                        .ifBlank { lastVisitedUrl.ifBlank { lastPageStartedUrl } }
                    val json = JsonObject().apply {
                        addProperty("src", "webview_console")
                        addProperty("msg", msg)
                        addProperty("url", currentUrl)
                    }.toString()
                    dispatchEvent("diag_error", json)
                }
                return true
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                if (url.startsWith("https://") || url.startsWith("http://") || url == "about:blank") {
                    return false
                }
                if (isExternalPaymentScheme(url)) {
                    launchExternalPaymentUri(url)
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                // Browser stealth first (webdriver/chrome/plugins/languages),
                // before the slot fingerprint fallback below. Idempotent per
                // page via the JS-side window.__qbStealth guard.
                val startedUrl = url.orEmpty()
                if (startedUrl.startsWith("http://", ignoreCase = true) ||
                    startedUrl.startsWith("https://", ignoreCase = true)
                ) {
                    runCatching {
                        view?.evaluateJavascript(IrctcBrowserStealthConfig.stealthJs(), null)
                    }
                }
                fingerprintScriptFallback?.let { script ->
                    runCatching { view?.evaluateJavascript(script, null) }
                }
                runCatching { reapplyViewportJs() }
                val safeUrl = url.orEmpty()
                if (safeUrl.isNotBlank() && safeUrl != "about:blank") {
                    // A fresh navigation re-arms error emission for this load.
                    // Chromium may commit an error page as a second navigation;
                    // the error callbacks fire again for that commit and
                    // re-mark currentLoadFailed before onPageFinished.
                    emittedErrorThisLoad = false
                    currentLoadFailed = false
                    lastHttpErrorCode = 0
                    subresourceLogCount = 0
                    lastPageStartedUrl = safeUrl
                    lastVisitedUrl = ""
                    mainPageFinishedOnce = false
                    injectedForCurrentLoad = false
                }
                val lowerUrl = safeUrl.lowercase()
                val isQrGatewayPage = lowerUrl.contains("mercury-t2.phonepe.com") ||
                    lowerUrl.contains("payu") || lowerUrl.contains("paytm") ||
                    lowerUrl.contains("irctcipay") || lowerUrl.contains("paymx")
                if (!isQrGatewayPage) {
                    // Any non-gateway navigation (incl. the post-payment
                    // PNR/CNF confirmation redirect) releases the QR lock.
                    autoFitLockedForQr = false
                    lastQrZoomSig = null
                }
                onUrlChanged(safeUrl)
                onPageStarted(safeUrl)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                runCatching { reapplyViewportJs() }
                // Browser stealth re-check (http/https only; JS-side
                // window.__qbStealth guard makes it idempotent) before the
                // QR detector below.
                val finishedUrl = url.orEmpty()
                if (finishedUrl.startsWith("http://", ignoreCase = true) ||
                    finishedUrl.startsWith("https://", ignoreCase = true)
                ) {
                    runCatching {
                        view?.evaluateJavascript(IrctcBrowserStealthConfig.stealthJs(), null)
                    }
                }
                // Read-only QR detector (slot mode only): inject before
                // notifyPageReady so its interval is installed ahead of the
                // automation injection that callback may trigger. Idempotent
                // per page via window.__qbQrInstalled.
                if (isSlotMode) {
                    runCatching { view?.evaluateJavascript(QrDetectorScript.SNIPPET, null) }
                }
                notifyPageReady(url.orEmpty(), markFinished = true)
                // DOM block detection: some Akamai block pages arrive with a
                // 200 shell whose body says Access Denied / edgesuite. Scan
                // main-frame IRCTC/edgesuite pages only, slot mode only.
                if (isSlotMode) {
                    val finishUrl = url.orEmpty()
                    if (finishUrl.contains("irctc.co.in") || finishUrl.contains("edgesuite.net")) {
                        runCatching {
                            view?.evaluateJavascript(
                                "(function(){try{return document.body?document.body.innerText.slice(0,4000):'';}catch(e){return '';}})()",
                                android.webkit.ValueCallback<String?> { result ->
                                    val text = runCatching {
                                        if (result.isNullOrBlank() || result == "null") ""
                                        else JsonParser.parseString(result).asString
                                    }.getOrDefault(result.orEmpty().trim('"'))
                                    if (ProxyBlockDetector.isBlockBodyText(text)) {
                                        val via = if (activeProxyAuth?.isConfigured() == true) "proxy" else "direct"
                                        dispatchEvent("http_error", lastHttpErrorCode.toString())
                                        dispatchEvent("proxy_blocked", "$finishUrl|${lastHttpErrorCode}|$via")
                                    }
                                }
                            )
                        }
                    }
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                val safeUrl = url.orEmpty()
                if (!isReload &&
                    safeUrl.isNotBlank() &&
                    safeUrl != "about:blank" &&
                    (mainPageFinishedOnce || (view?.progress ?: 0) >= 85) &&
                    safeUrl != lastVisitedUrl
                ) {
                    injectedForCurrentLoad = false
                    notifyPageReady(safeUrl, markFinished = mainPageFinishedOnce)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                // Subresource failures (images/ads/analytics/third-party)
                // are diagnostics ONLY — never a main-page failure (D15).
                if (request?.isForMainFrame == false) {
                    if (subresourceLogCount++ < 5) {
                        Log.w(
                            "QBWebView",
                            QBNetDiag.format(
                                event = "subresource_error",
                                slotMode = isSlotMode,
                                category = QBNetDiag.classifyError(
                                    runCatching { error?.errorCode }.getOrNull()
                                ),
                                errorCode = runCatching { error?.errorCode }.getOrNull(),
                                url = request.url?.toString().orEmpty(),
                                mainFrame = false
                            )
                        )
                    }
                    return
                }
                if (request?.isForMainFrame == true) {
                    val errCode = runCatching { error?.errorCode }.getOrNull()
                    val errUrl = request.url?.toString().orEmpty()
                    // Redacted diagnostic only (host class + path template;
                    // never the full URL/query). Category D for
                    // timeout/DNS/connect/SSL, G for invalid navigation, etc.
                    Log.w(
                        "QBWebView",
                        QBNetDiag.format(
                            event = "received_error",
                            slotMode = isSlotMode,
                            category = QBNetDiag.classifyError(errCode),
                            errorCode = errCode,
                            url = errUrl
                        )
                    )
                    val desc = error?.description?.toString().orEmpty()
                    if (desc.isNotBlank()) {
                        onEvent("error", "Page load issue: $desc")
                    }
                    // NO automatic cookie wipe / reload (master audit P0): a
                    // wiped jar after login manufactures "logged out". The
                    // failure is surfaced once per load via http_error so the
                    // user-directed recovery overlay (keep-session retry, or
                    // an explicit cookie reset) decides what happens next.
                    // Direct onEvent call: this callback is already on the main
                    // thread, and the VM must see it BEFORE onPageFinished runs
                    // (dispatchEvent posts async and loses that race).
                    // All modes (master audit D6): slot-0 main-frame failures
                    // must also suppress injection into the error document
                    // and engage the VM http-error guards. The Compose
                    // recovery overlay itself remains slot-gated.
                    runCatching {
                        currentLoadFailed = true
                        lastFailedUrl = errUrl
                        lastHttpErrorCode = 0
                        if (!emittedErrorThisLoad) {
                            emittedErrorThisLoad = true
                            onEvent("http_error", "0")
                        }
                    }
                    // Akamai block via a configured slot proxy (e.g.
                    // ERR_HTTP_RESPONSE_CODE_FAILURE): surface it so the UI can
                    // offer switch-to-direct / try-another-proxy. Only ever
                    // fires when a proxy is configured, so direct (main
                    // process) booking is unaffected. Guarded best-effort.
                    runCatching {
                        if (isSlotMode) {
                            val code = errCode
                            if (ProxyBlockDetector.isProxyBlockSignal(errUrl, null, desc, code)) {
                                emittedErrorThisLoad = true
                                val via = if (activeProxyAuth?.isConfigured() == true) "proxy" else "direct"
                                dispatchEvent("proxy_blocked", "$errUrl|${code ?: 0}|$via")
                            }
                        }
                    }
                }
            }

            // Logging-only SSL hook: explicitly cancel (never proceed) and
            // record the primary-error enum. The platform default already
            // cancels; this makes SSL failures distinguishable from
            // timeout/DNS/proxy failures in diagnostics (category D).
            override fun onReceivedSslError(
                view: WebView?,
                handler: android.webkit.SslErrorHandler?,
                error: android.net.http.SslError?
            ) {
                val primary = runCatching { error?.primaryError }.getOrNull()
                Log.w(
                    "QBWebView",
                    QBNetDiag.format(
                        event = "received_ssl_error",
                        slotMode = isSlotMode,
                        category = QBNetDiag.Category.D,
                        url = runCatching { error?.url }.getOrNull(),
                        extra = "sslPrimary=$primary cancel=1"
                    )
                )
                runCatching { handler?.cancel() }
                // Main-frame SSL failure (master audit D2): mark the load
                // failed + surface http_error so automation never injects
                // into the interstitial and the user gets recovery actions.
                // Subresource SSL cancels stay invisible (no main signal).
                val errUrl = runCatching { error?.url }.getOrNull().orEmpty()
                val hostOf = { u: String ->
                    u.substringAfter("://").substringBefore("/").substringBefore(":").lowercase()
                }
                val isMainFrameSsl = errUrl.isNotBlank() &&
                    (lastPageStartedUrl.isBlank() ||
                        errUrl == lastPageStartedUrl ||
                        hostOf(errUrl) == hostOf(lastPageStartedUrl))
                if (isMainFrameSsl) {
                    runCatching {
                        currentLoadFailed = true
                        lastFailedUrl = errUrl
                        lastHttpErrorCode = 0
                        if (!emittedErrorThisLoad) {
                            emittedErrorThisLoad = true
                            onEvent("http_error", "0")
                        }
                    }
                }
            }

            // Renderer-process death (OOM/kill): the WebView is dead/black
            // with no automatic recreation path. Log it (category C) and
            // surface the recovery overlay instead of leaving a silent black
            // tab. Returning true = handled; the dead WebView still needs a
            // user-directed slot restart. No silent reload loop.
            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                Log.w(
                    "QBWebView",
                    QBNetDiag.format(
                        event = "render_process_gone",
                        slotMode = isSlotMode,
                        category = QBNetDiag.Category.C,
                        url = view?.url,
                        extra = "didCrash=${runCatching { detail?.didCrash() }.getOrNull()}"
                    )
                )
                runCatching {
                    currentLoadFailed = true
                    if (!emittedErrorThisLoad) {
                        emittedErrorThisLoad = true
                        // Distinct event (master audit D1): a dead renderer
                        // cannot be revived by loadUrl — the UI must offer
                        // activity recreate, not keep-session retry.
                        onEvent("renderer_gone", "1")
                    }
                }
                return true
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                // Main-frame HTTP error. Classification is status-driven and
                // deliberately distinct (QBNetDiag): 401 -> E (server auth
                // rejection), 403/429 -> F (traffic/security restriction),
                // 404 -> G (invalid navigation), 5xx -> D/H. A 403 is NEVER
                // auto-interpreted as an expired session, and no cookies are
                // ever wiped or reloads auto-issued from here (master audit
                // P0): slot failures surface the user-directed overlay.
                runCatching {
                    if (request?.isForMainFrame == true) {
                        val url = request.url?.toString().orEmpty()
                        val status = runCatching { errorResponse?.statusCode }.getOrNull()
                        if (status != null && status >= 400) {
                            // Redacted diagnostic for every mode (incl. slot 0,
                            // which previously logged nothing here).
                            Log.w(
                                "QBWebView",
                                QBNetDiag.format(
                                    event = "received_http_error",
                                    slotMode = isSlotMode,
                                    category = QBNetDiag.classifyHttp(status),
                                    httpStatus = status,
                                    url = url,
                                    extra = "cookies=" + cookiePresenceForLog(url)
                                )
                            )
                        }
                    }
                    // All modes (master audit D6): flags + VM emission engage
                    // the injection guards on slot 0 too; the proxy_blocked
                    // banner signal stays slot-only below.
                    if (request?.isForMainFrame == true) {
                        val url = request.url?.toString().orEmpty()
                        val status = runCatching { errorResponse?.statusCode }.getOrNull()
                        if (status != null && status >= 400) {
                            currentLoadFailed = true
                            lastHttpErrorCode = status
                            lastFailedUrl = url
                            if (!emittedErrorThisLoad) {
                                // Compose overlay state (covers the white error page).
                                // Synchronous onEvent: must land BEFORE the VM's
                                // onPageFinished pause check (posted events race it).
                                emittedErrorThisLoad = true
                                onEvent("http_error", status.toString())
                            }
                        }
                        if (isSlotMode &&
                            ProxyBlockDetector.isProxyBlockSignal(url, status, null, null)
                        ) {
                            emittedErrorThisLoad = true
                            val via = if (activeProxyAuth?.isConfigured() == true) "proxy" else "direct"
                            dispatchEvent("proxy_blocked", "$url|${status ?: 0}|$via")
                        }
                    } else if (request?.isForMainFrame == false) {
                        // Subresource HTTP failure: log-only (throttled).
                        val status = runCatching { errorResponse?.statusCode }.getOrNull()
                        if (status != null && status >= 400 && subresourceLogCount++ < 5) {
                            Log.w(
                                "QBWebView",
                                QBNetDiag.format(
                                    event = "subresource_http_error",
                                    slotMode = isSlotMode,
                                    category = QBNetDiag.classifyHttp(status),
                                    httpStatus = status,
                                    url = request.url?.toString().orEmpty(),
                                    mainFrame = false
                                )
                            )
                        }
                    }
                }
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView?,
                handler: HttpAuthHandler?,
                host: String?,
                realm: String?
            ) {
                val pa = activeProxyAuth
                // Only ever answer challenges from the configured proxy host
                // (never an origin's): proxy creds must not leak to sites.
                val proxyHost = pa?.host?.trim()?.removePrefix("[" )?.removeSuffix("]")
                val hostMatchesProxy = pa != null && host != null &&
                    host.equals(proxyHost, ignoreCase = true)
                // Decision log: booleans only, never credentials. The old
                // host==null fallback (answer with proxy creds when the
                // challenge carried no host) is removed: credentials are
                // only ever offered to the configured proxy host.
                Log.w(
                    "QBWebView",
                    QBNetDiag.format(
                        event = "http_auth_request",
                        slotMode = isSlotMode,
                        category = QBNetDiag.Category.E,
                        url = "https://" + (host ?: ""),
                        extra = "hostMatch=${if (hostMatchesProxy) 1 else 0} realm=${if (realm.isNullOrBlank()) 0 else 1}"
                    )
                )
                if (hostMatchesProxy && pa.username.isNotBlank()) {
                    handler?.proceed(pa.username, pa.password)
                } else {
                    super.onReceivedHttpAuthRequest(view, handler, host, realm)
                }
            }
        }
        // Slot-only fingerprint: document-start script where supported,
        // otherwise evaluated at every onPageStarted (see fallback field).
        fingerprintScript?.let { script ->
            val supported = runCatching {
                WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            }.getOrDefault(false)
            if (supported) {
                startScriptDisposable = runCatching {
                    WebViewCompat.addDocumentStartJavaScript(this@apply, script, setOf("*"))
                }.getOrNull()
                if (startScriptDisposable == null) {
                    fingerprintScriptFallback = script
                }
            } else {
                fingerprintScriptFallback = script
            }
        }
    }

    /** Presence-only cookie diagnostic (names -> present/absent). NEVER
     *  returns or logs cookie values. Best-effort, error paths only. */
    private fun cookiePresenceForLog(url: String): String {
        val jar = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        if (jar.isBlank()) return "none"
        fun present(name: String): Int = if (jar.contains("$name=")) 1 else 0
        return "_abck=${present("_abck")} bm_sz=${present("bm_sz")} jsession=${present("JSESSIONID")}"
    }

    private fun notifyPageReady(safeUrl: String, markFinished: Boolean = false) {
        if (safeUrl.isBlank() || safeUrl == "about:blank") return
        if (markFinished) {
            mainPageFinishedOnce = true
        }
        val now = System.currentTimeMillis()
        if (injectedForCurrentLoad && safeUrl == lastVisitedUrl) {
            onUrlChanged(safeUrl)
            return
        }
        if (safeUrl == lastVisitedUrl && (now - lastVisitedAtMs) < 350L) {
            return
        }
        injectedForCurrentLoad = true
        lastVisitedUrl = safeUrl
        lastVisitedAtMs = now
        onUrlChanged(safeUrl)
        if (currentLoadFailed && emittedErrorThisLoad) {
            // Failed load (incl. its error-page commit): never let the VM
            // inject automation into it. The user-directed recovery overlay
            // owns what happens next; a fresh successful navigation resets
            // both flags in onPageStarted.
            return
        }
        // Successful finish (master audit D4.1): tell the VM to clear any
        // latched HTTP-error state from a PREVIOUS failed load, otherwise a
        // good page the user navigated to stays trapped behind the overlay.
        onEvent("page_ok", safeUrl)
        onPageFinished(safeUrl)
    }

    private fun isExternalPaymentScheme(url: String): Boolean = isExternalPaymentSchemeUrl(url)

    /**
     * Launches a UPI intent in OUR task (no FLAG_ACTIVITY_NEW_TASK) via the
     * ActivityResultLauncher when registered, so the UPI app finishes its PIN
     * activity and returns straight to this WebView with a result. Falls back
     * cleanly to a NEW_TASK startActivity only when the same-task launch fails
     * (apps that require a new task, no Activity context, no handler).
     */
    private fun tryLaunchUpiIntent(intent: Intent): Boolean {
        keepWebViewAliveForPayment()
        intent.flags = upiLaunchFlags(intent.flags, includeNewTask = false)
        val launcher = upiActivityLauncher
        val launched = if (launcher != null) {
            runCatching { launcher(intent) }.getOrDefault(false)
        } else {
            tryStartActivity(intent)
        }
        if (launched) {
            upiPaymentInFlight = true
            return true
        }
        intent.flags = upiLaunchFlags(intent.flags, includeNewTask = true)
        if (tryStartActivity(intent)) {
            upiPaymentInFlight = true
            return true
        }
        return false
    }

    private fun tryStartActivity(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }

    private fun launchExternalPaymentUri(url: String) {
        if (url.isBlank()) return
        fun buildIntent(targetUrl: String = url): Intent? = try {
            if (targetUrl.startsWith("intent://", ignoreCase = true)) {
                Intent.parseUri(targetUrl, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
            }
        } catch (_: Exception) {
            null
        }

        val preferredPkg = resolveDirectLaunchPackage(
            url = url,
            preferredPackage = preferredUpiPackageProvider(),
            isInstalled = { pkg -> UpiAppResolver.isInstalled(context, pkg) }
        )
        if (preferredPkg != null) {
            // A gateway-specific scheme (phonepe://, paytmmp://, tez://, ..) can only be
            // opened by its native app. If the user picked a different UPI app, rewrite
            // to the generic upi://pay deep link before forcing the package.
            val launchUrl = normalizeUpiIntentForPackage(url, preferredPkg)
            val targeted = buildIntent(launchUrl)
            if (targeted != null) {
                if (launchUrl != url) {
                    targeted.addCategory(Intent.CATEGORY_DEFAULT)
                    targeted.addCategory(Intent.CATEGORY_BROWSABLE)
                }
                targeted.setPackage(preferredPkg)
                if (tryLaunchUpiIntent(targeted)) return
                // Preferred app not launchable for this URI; fall through to normal flow.
            }
        }

        val primary = buildIntent()
        if (primary != null && tryLaunchUpiIntent(primary)) return
        // Retry once with a chooser so the user can pick an installed UPI app
        // instead of hitting a silent WebView error. Covers ACTION_VIEW URIs
        // (and the VIEW intent parsed out of an intent:// URI, whose launch
        // can fail the same way when no handler is installed).
        val chooserBase = primary ?: buildIntent()
        if (chooserBase != null) {
            val chooser = Intent.createChooser(chooserBase, "Pay with UPI app")
            if (tryLaunchUpiIntent(chooser)) return
        }
        dispatchEvent(
            "attention",
            "No UPI app found — install a UPI app (PhonePe/GPay/Paytm) to complete payment"
        )
        dispatchEvent(
            "log",
            "No UPI app found for payment link — install a UPI app (PhonePe/GPay/Paytm) to complete payment"
        )
    }

    /**
     * Suppress the X-Requested-With header (WebView sends our package name by
     * default; IRCTC's Akamai WAF 403s it). Empty allow-list = never send it.
     * Guarded by feature support; silently no-ops on older WebViews.
     */
    // trySilentRecover() was deleted in the master audit (P0): it wiped all
    // cookies and reloaded the portal automatically on load failure, which
    // destroyed authenticated sessions (manufactured logout). Failures now
    // surface the user-directed recovery overlay via http_error events.

    private fun applyRequestedWithSuppression(settings: WebSettings) {
        // Try the call directly: isFeatureSupported can lag provider rollout
        // even when the provider implements it. Failure is logged, never fatal.
        val supported = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)
        }.getOrDefault(false)
        var applied = runCatching {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
            true
        }.getOrDefault(false)
        if (!applied) {
            // Android 15+ exposes this as a public WebSettings API; AndroidX's
            // compat layer may still report unsupported on some providers.
            // Try it reflectively before giving up (compileSdk is 34).
            applied = runCatching {
                val method = settings.javaClass.getMethod(
                    "setRequestedWithHeaderOriginAllowList",
                    MutableSet::class.java
                )
                method.invoke(settings, emptySet<String>())
                true
            }.onFailure {
                Log.w("QBWebView", "X-Requested-With reflective apply failed: ${it.message}")
            }.getOrDefault(false)
        }
        Log.w("QBWebView", "X-Requested-With suppression supported=$supported applied=$applied")
    }

    fun loadUrl(url: String) {
        // No auto-purge (master audit P0): a previous HTTP error never wipes
        // this slot's cookies on a later load. Cookie resets are explicit
        // user choices via the recovery overlay / slot commands only.
        if (webView.url != url) {
            webView.loadUrl(url)
        }
    }

    fun evaluateScript(script: String) {
        if (script.isBlank()) return
        webView.evaluateJavascript(script) { rawResult ->
            val trimmed = rawResult?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed == "null") {
                injectedForCurrentLoad = false
                dispatchEvent("log", "[webview] Script evaluation did not confirm boot ($trimmed)")
            }
        }
    }

    fun pauseScript() {
        webView.evaluateJavascript("window.__qbPaused = true; if (window.__qbState) window.__qbState.halted = true;", null)
    }

    fun resumeScript() {
        webView.evaluateJavascript("window.__qbPaused = false; if (window.__qbState) window.__qbState.halted = false;", null)
    }

    fun retryStep() {
        webView.evaluateJavascript("if (window.__qbStepRetry) window.__qbStepRetry();", null)
    }

    fun reload() {
        webView.reload()
    }

    fun goBack(): Boolean {
        return if (webView.canGoBack()) {
            webView.goBack()
            true
        } else {
            false
        }
    }

    fun destroy() {
        cancelPostPaymentScans()
        runCatching {
            val disposable = startScriptDisposable ?: return@runCatching
            (disposable as? AutoCloseable)?.close()
                ?: disposable.javaClass.methods
                    .firstOrNull { it.name == "close" && it.parameterCount == 0 }
                    ?.invoke(disposable)
        }
        startScriptDisposable = null
        fingerprintScriptFallback = null
        mainHandler.removeCallbacksAndMessages(null)
        // Persist cookies before teardown so a session established just
        // before destroy/recreate is durable (Chromium persists lazily).
        runCatching { CookieManager.getInstance().flush() }
        runCatching { livePopup?.destroy() }
        livePopup = null
        runCatching { webView.stopLoading() }
        runCatching { webView.loadUrl("about:blank") }
        runCatching { webView.clearHistory() }
        runCatching { webView.removeJavascriptInterface("QbBridge") }
        // Detach from any parent (Compose/SCVH host) before destroy so the
        // native view cannot outlive its window (leak/crash guard).
        runCatching { (webView.parent as? android.view.ViewGroup)?.removeView(webView) }
        // Destroy of a gone-renderer view is the prescribed path; attempt
        // last, best-effort, never throw through Compose disposal (D14).
        runCatching { webView.destroy() }
    }

    companion object {
        const val BRIDGE_CONSOLE_PREFIX = "__QB_EVT__:"

        // Intent.FLAG_ACTIVITY_NEW_TASK == 0x10000000. Mirrored as a literal so the
        // flag math stays JVM-testable without touching android stubs.
        internal const val FLAG_ACTIVITY_NEW_TASK_VALUE = 268435456

        /**
         * UPI launch flags: by default NEVER FLAG_ACTIVITY_NEW_TASK (the UPI app
         * must stay in our task so it returns here with a result). The fallback
         * path explicitly opts back in. All other flags are preserved.
         */
        internal fun upiLaunchFlags(currentFlags: Int, includeNewTask: Boolean): Int =
            if (includeNewTask) {
                currentFlags or FLAG_ACTIVITY_NEW_TASK_VALUE
            } else {
                currentFlags and FLAG_ACTIVITY_NEW_TASK_VALUE.inv()
            }

        /**
         * Standalone post-payment DOM scan (independent of the auto-fill script's
         * halted state). Mirrors [PaymentOutcomeDetector]: emits `payment_outcome`
         * with kind BOOKED/FAILED/PENDING, the 10-digit PNR when present, and a
         * human-readable message. Each outcome kind is emitted at most once per
         * page load; PENDING may later upgrade to BOOKED/FAILED.
         */
        fun buildPostPaymentScanScript(): String = """
(function() {
  try {
    var t = (document.body ? (document.body.innerText || document.body.textContent) : '') || '';
    t = String(t).slice(0, 20000);
    var up = t.toUpperCase().replace(/\s+/g, ' ');
    var pnr = '';
    var pnrMatch = up.match(/PNR[^0-9]{0,24}?([0-9]{10})/);
    if (pnrMatch) pnr = pnrMatch[1];
    var bookedPhrases = ['BOOKING CONFIRMATION', 'TICKET BOOKED', 'SUCCESSFULLY BOOKED', 'YOUR TICKET HAS BEEN BOOKED', 'BOOKING SUCCESSFUL', 'TICKET CONFIRMED'];
    var isBooked = !!pnr;
    for (var i = 0; i < bookedPhrases.length && !isBooked; i++) {
      if (up.indexOf(bookedPhrases[i]) !== -1) isBooked = true;
    }
    if (!isBooked && document.querySelector && document.querySelector('app-booking-confirmation')) isBooked = true;
    var failedPhrases = ['TRANSACTION FAILED', 'PAYMENT FAILED', 'BOOKING FAILED', 'PAYMENT DECLINED', 'TRANSACTION DECLINED', 'PAYMENT UNSUCCESSFUL', 'TXN FAILED', 'BOOKING CANNOT BE COMPLETED'];
    var failPhrase = '';
    for (var j = 0; j < failedPhrases.length; j++) {
      if (up.indexOf(failedPhrases[j]) !== -1) { failPhrase = failedPhrases[j]; break; }
    }
    var paidPhrases = ['PAYMENT SUCCESSFUL', 'PAYMENT COMPLETED', 'TRANSACTION SUCCESSFUL', 'PAYMENT PENDING', 'TRANSACTION PENDING', 'PAYMENT IS BEING PROCESSED', 'CHECKING PAYMENT STATUS'];
    var isPaid = false;
    for (var k = 0; k < paidPhrases.length; k++) {
      if (up.indexOf(paidPhrases[k]) !== -1) { isPaid = true; break; }
    }
    var kind = '';
    var message = '';
    if (isBooked) {
      kind = 'BOOKED';
      message = pnr ? ('Ticket Booked! PNR: ' + pnr) : 'Ticket Booked — booking confirmation reached';
    } else if (failPhrase) {
      kind = 'FAILED';
      var idx = up.indexOf(failPhrase);
      var start = Math.max(0, idx - 40);
      var snippet = t.slice(start, idx + failPhrase.length + 180).replace(/\s+/g, ' ').trim();
      message = 'Payment/Booking Failed: ' + (snippet || failPhrase);
    } else if (isPaid) {
      kind = 'PENDING';
      message = 'Payment completed — checking IRCTC ticket confirmation...';
    }
    if (!kind) return kind;
    if (window.__qbPaymentOutcomeKind === kind) return kind;
    window.__qbPaymentOutcomeKind = kind;
    // Rich ticket fields (best-effort DOM text mining; empty when absent).
    var trainMatch = up.match(/(\d{5})\s*[-–—]\s*([A-Z][A-Z ]{2,40})/);
    var dateMatch = up.match(/(\d{2}[\/-][A-Z]{3}[\/-]\d{4}|\d{2}[\/-]\d{2}[\/-]\d{4})/);
    var coachMatch = up.match(/(?:COACH|BERTH|SEAT)\s*[:\-]?\s*([A-Z0-9][A-Z0-9\- ]{1,18})/);
    var classMatch = up.match(/\b(1A|2A|3A|3E|CC|EC|SL|FC|2S|VS|EV|EA)\b/);
    var quotaMatch = up.match(/\b(PREMIUM TATKAL|TATKAL|GENERAL|TQ|PT|GN|LD|SS|HP)\b/);
    var routeMatch = up.match(/([A-Z]{2,5})\s*(?:->|→|TO)\s*([A-Z]{2,5})/);
    var fareMatch = up.match(/FARE\s*[:\-]?\s*(RS\.?\s*[0-9,]+)/i);
    var statusMatch = up.match(/BOOKING STATUS\s*[:\-]?\s*(CNF|RAC|WL|REGRET|CONFIRMED)/i);
    var payload = JSON.stringify({
      kind: kind, pnr: pnr, message: message,
      url: (window.location && window.location.href) || '',
      trainNumber: trainMatch ? trainMatch[1] : '',
      trainName: trainMatch ? trainMatch[2].trim() : '',
      date: dateMatch ? dateMatch[1] : '',
      coachBerth: coachMatch ? coachMatch[1].trim() : '',
      travelClass: classMatch ? classMatch[1] : '',
      quota: quotaMatch ? quotaMatch[1] : '',
      fromCode: routeMatch ? routeMatch[1].trim() : '',
      toCode: routeMatch ? routeMatch[2].trim() : '',
      fare: fareMatch ? fareMatch[1].trim() : '',
      statusText: statusMatch ? statusMatch[1].trim() : ''
    });
    var delivered = false;
    try {
      if (window.QbBridge && typeof window.QbBridge.post === 'function') { window.QbBridge.post('payment_outcome', payload); delivered = true; }
    } catch (e) { delivered = false; }
    if (!delivered) {
      try { console.log('__QB_EVT__:' + JSON.stringify({ t: 'payment_outcome', p: payload })); } catch (e2) {}
    }
    return kind;
  } catch (e) {
    return '';
  }
})();
""".trimIndent()

        // Pure string logic (no Android runtime) so JVM unit tests can assert
        // UPI/external scheme handling directly.
        internal fun isExternalPaymentSchemeUrl(url: String): Boolean {
            val lower = url.lowercase()
            return lower.startsWith("upi://") ||
                lower.startsWith("intent://") ||
                lower.startsWith("tez://") ||
                lower.startsWith("tezupi://") ||
                lower.startsWith("phonepe://") ||
                lower.startsWith("paytmmp://") ||
                lower.startsWith("paytm://") ||
                lower.startsWith("gpay://") ||
                lower.startsWith("bhim://") ||
                lower.startsWith("credpay://")
        }

        /**
         * Returns the package to force-launch for a UPI/deep-link payment URL, or null when
         * no direct launch should be forced (blank preference, non-payment URL, or not installed).
         * Pure/string-based so JVM tests can supply a fake [isInstalled] predicate.
         */
        internal fun resolveDirectLaunchPackage(
            url: String,
            preferredPackage: String,
            isInstalled: (String) -> Boolean
        ): String? {
            val pkg = preferredPackage.trim()
            if (pkg.isEmpty()) return null
            if (!isExternalPaymentSchemeUrl(url)) return null
            if (!isInstalled(pkg)) return null
            return pkg
        }

        /**
         * URL to pass to setPackage when force-launching the user's preferred UPI app.
         *
         * Gateway-specific schemes (paytmmp://, phonepe://, tez://, gpay://, credpay://,
         * bhim://, or an intent:// wrapper around them) are only understood by their own
         * app. When the saved preference points at a different app, rewrite to the generic
         * upi://pay deep link, keeping the original query parameters. Generic upi:// URLs
         * and URLs whose native app matches the saved package are left untouched.
         * Pure/string-based so JVM unit tests can assert it without an Android runtime.
         */
        internal fun normalizeUpiIntentForPackage(url: String, savedPackage: String): String {
            val raw = url.trim()
            val pkg = savedPackage.trim()
            if (raw.isEmpty() || pkg.isEmpty()) return url
            val lower = raw.lowercase()
            if (lower.startsWith("upi://")) return raw

            if (lower.startsWith("intent://")) {
                // Some gateways put the real UPI deep link inside an extra (S.url / S.upi).
                val embedded = extractEmbeddedUpiUrl(raw)
                if (embedded != null) return embedded
                val scheme = intentScheme(raw)
                val native = scheme?.let(::nativePackageForScheme)
                return if (native != null && native == pkg) raw else upiPayFromQuery(raw)
            }

            val scheme = lower.substringBefore("://", "")
            val native = nativePackageForScheme(scheme)
            if (native == null || native == pkg) return raw
            return upiPayFromQuery(raw)
        }

        private fun nativePackageForScheme(scheme: String): String? =
            when (scheme.trim().lowercase()) {
                "paytmmp", "paytm" -> "net.one97.paytm"
                "phonepe" -> "com.phonepe.app"
                "tez", "tezupi", "gpay" -> "com.google.android.apps.nbu.paisa.user"
                "credpay" -> "com.dreamplug.androidapp"
                "bhim" -> "in.org.npci.upiapp"
                else -> null
            }

        /** Builds `upi://pay?...` from the original URL/intent query, if any. */
        private fun upiPayFromQuery(raw: String): String {
            val body = raw.substringBefore('#')
            val query = if ('?' in body) body.substringAfter('?') else ""
            return if (query.isEmpty()) "upi://pay" else "upi://pay?$query"
        }

        private fun intentScheme(raw: String): String? {
            val marker = "scheme="
            val hash = raw.indexOf('#')
            val fragment = if (hash >= 0) raw.substring(hash + 1) else raw
            val idx = fragment.lowercase().indexOf(marker)
            if (idx < 0) return null
            return fragment.substring(idx + marker.length)
                .takeWhile { it != ';' && it != '&' && it != '#' }
                .trim()
                .takeIf { it.isNotEmpty() }
        }

        private fun extractEmbeddedUpiUrl(raw: String): String? {
            val lower = raw.lowercase()
            val idx = lower.indexOf("upi%3a%2f%2f").takeIf { it >= 0 }
                ?: lower.indexOf("upi://").takeIf { it >= 0 }
                ?: return null
            val end = raw.substring(idx).indexOfAny(
                charArrayOf(';', '#', '"', '\'', ' ', '\n', '\r', '<', '>')
            )
            val candidate = if (end >= 0) raw.substring(idx, idx + end) else raw.substring(idx)
            val decoded = decodePercentEscapes(candidate)
            return decoded.takeIf { it.lowercase().startsWith("upi://") }
        }

        /** Minimal %XX decoder that does not turn '+' into a space (UPI params use '+'). */
        private fun decodePercentEscapes(raw: String): String {
            val out = StringBuilder(raw.length)
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                if (c == '%' && i + 2 < raw.length) {
                    val hi = Character.digit(raw[i + 1], 16)
                    val lo = Character.digit(raw[i + 2], 16)
                    if (hi >= 0 && lo >= 0) {
                        out.append(((hi shl 4) or lo).toChar())
                        i += 3
                        continue
                    }
                }
                out.append(c)
                i++
            }
            return out.toString()
        }

        internal fun parseBridgeConsoleEvent(message: String): Pair<String, String>? {
            if (!message.startsWith(BRIDGE_CONSOLE_PREFIX)) return null
            val rawJson = message.substring(BRIDGE_CONSOLE_PREFIX.length).trim()
            if (rawJson.isEmpty()) return null
            return runCatching {
                val obj = JsonParser.parseString(rawJson).asJsonObject
                val typeEl = obj.get("t") ?: return null
                val type = typeEl.asString.trim()
                if (type.isEmpty()) return null
                val payload = obj.get("p")?.let { if (it.isJsonNull) "" else it.asString.trim() }.orEmpty()
                type to payload
            }.getOrNull()
        }

        internal fun shouldForwardConsoleMessage(message: String, isError: Boolean): Boolean {
            if (message.isBlank()) return false
            if (message.contains("Mixed Content", ignoreCase = true)) return false
            return isError ||
                message.contains("IRCTC", ignoreCase = true) ||
                message.contains("Selected", ignoreCase = true) ||
                message.contains("Error", ignoreCase = true)
        }
    }
}
