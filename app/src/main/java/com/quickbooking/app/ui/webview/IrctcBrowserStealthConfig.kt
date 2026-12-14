package com.quickbooking.app.ui.webview

import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/** Top-level alias so callers/tests can use either plain `UaClientHints` in
 *  this package or the nested `IrctcBrowserStealthConfig.UaClientHints`. */
typealias UaClientHints = IrctcBrowserStealthConfig.UaClientHints

/** Top-level delegate for [IrctcBrowserStealthConfig.clientHintsFor]. */
fun clientHintsFor(ua: String?): UaClientHints? =
    IrctcBrowserStealthConfig.clientHintsFor(ua)

/**
 * Browser-stealth configuration shared by every booking WebView (the main
 * slot WebView used in both the :slot1-:slot4 grid and the expanded view,
 * plus the popup bridge WebView).
 *
 * Scope is deliberately narrow:
 *  - User-Agent: fixed desktop-mode UA ([DESKTOP_USER_AGENT]) on every
 *    WebView, so payment gateways render their desktop UI (scannable QR)
 *    in-tab. Sec-CH-UA hints derive from the same string
 *    ([clientHintsFor]: Chrome 131, Linux, not mobile) so HTTP UA and
 *    hints stay consistent.
 *  - X-Requested-With: suppressed via an empty origin allow-list where the
 *    provider supports it (zero header leak of the app package name).
 *  - Sec-CH-UA client hints: [clientHintsFor] parses the cleaned real UA
 *    (never a hardcoded version) and, where USER_AGENT_METADATA is
 *    supported, [applyTo] mirrors it into UserAgentMetadata so the
 *    low/full client-hint headers match the HTTP UA.
 *  - Cookies / storage / cache / mixed content: idempotent values matching
 *    what BookingWebViewManager already set at creation.
 *  - [stealthJs]: minimal navigator/window patches (webdriver, chrome stub,
 *    plugins, languages), each guarded and idempotent.
 *
 * Intentionally NOT touched:
 *  - Zoom / wide-viewport / overview settings: owned by [WebViewAutoFit].
 *  - ServiceWorkerController: left on its default client. Installing a
 *    blocking client could break IRCTC portal/payment service-worker flows
 *    and is not needed for X-Requested-With suppression (set above at the
 *    WebSettings level).
 *  - WebGL renderer/vendor and canvas noise: device GPUs vary
 *    (Adreno / Mali / Tensor), so hardcoding e.g. a Qualcomm/Adreno string
 *    could mismatch the device model in the preserved UA and create a new
 *    fingerprint inconsistency. The per-slot experimental
 *    [FingerprintScript] already patches GPU/canvas per profile when
 *    enabled; stealth keeps clear of it and injects before that fallback.
 */
object IrctcBrowserStealthConfig {

    /** Canonical IRCTC entry point for slot/main WebView loads. */
    const val ENTRY_URL = "https://www.irctc.co.in/nget/train-search"

    /** Accept-Language value matching the [stealthJs] navigator languages. */
    const val ACCEPT_LANGUAGE = "en-IN,en;q=0.9"

    /** Desktop-mode UA applied to every booking WebView (main slot,
     *  popup bridge, single-tab): desktop Chromium with no Mobile and
     *  no "; wv)" tokens, so payment gateways (IRCTC paymx, PhonePe
     *  Checkout, PayU, Paytm, iPay) render their desktop UI — with the
     *  scannable UPI QR inside the tab — instead of mobile/app flows. */
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    /** Parsed Sec-CH-UA hints derived purely from a UA string. */
    data class UaClientHints(
        val majorVersion: Int,
        val fullVersion: String,
        val mobile: Boolean,
        val platform: String
    )

    /**
     * Pure UA -> client-hints parser (no Android runtime, JVM-testable):
     * parses Chrome/<fullVersion> (major is the part before the first '.');
     * mobile when the UA contains "Mobile"; platform is "Android" if it
     * contains Android, else "Windows" if it contains Windows, else "macOS"
     * if it contains "Mac OS X", else "Chrome OS" if it contains CrOS,
     * else "Linux". Returns null for blank input or no Chrome token.
     */
    fun clientHintsFor(ua: String?): UaClientHints? {
        val raw = ua?.trim().orEmpty()
        if (raw.isBlank()) return null
        val chromeIdx = raw.indexOf("Chrome/")
        if (chromeIdx < 0) return null
        val fullVersion = raw.substring(chromeIdx + "Chrome/".length)
            .takeWhile { it != ' ' && it != ')' && it != ';' }
            .trim()
        if (fullVersion.isBlank()) return null
        val majorVersion = fullVersion.substringBefore('.').toIntOrNull() ?: return null
        val platform = when {
            raw.contains("Android") -> "Android"
            raw.contains("Windows") -> "Windows"
            raw.contains("Mac OS X") -> "macOS"
            raw.contains("CrOS") -> "Chrome OS"
            else -> "Linux"
        }
        return UaClientHints(
            majorVersion = majorVersion,
            fullVersion = fullVersion,
            mobile = raw.contains("Mobile"),
            platform = platform
        )
    }

    /**
     * Cleans a raw default WebView UA for slot use: null/blank -> null,
     * otherwise delegates to [UserAgentPolicy.sanitizeDefaultUserAgent]
     * (strips "; wv)") and additionally strips the "; wv;"/" wv;" token
     * variants. The device Chrome major version is always preserved.
     */
    fun cleanUserAgent(raw: String?): String? {
        val delegated = UserAgentPolicy.sanitizeDefaultUserAgent(raw) ?: return null
        val cleaned = delegated
            .replace("; wv;", ";")
            .replace("; wv)", ")")
            .replace(" wv)", ")")
            .replace(" wv;", "")
            .trim()
        return cleaned.takeIf { it.isNotBlank() }
    }

    /**
     * Applies UA, X-Requested-With suppression, cookies and idempotent
     * storage/cache/mixed-content settings to [webView]. Never throws and
     * never touches zoom/wide-viewport/overview settings (WebViewAutoFit
     * owns those, and is applied before this at creation).
     */
    fun applyTo(webView: WebView) {
        // UA: desktop-mode UA for every WebView (main slot + popup), so
        // payment/QR pages render their desktop UI inside the tab.
        var cleanedUa: String? = null
        runCatching {
            webView.settings.userAgentString = DESKTOP_USER_AGENT
            cleanedUa = DESKTOP_USER_AGENT
        }

        val settings = runCatching { webView.settings }.getOrNull()
        if (settings != null) {
            // Sec-CH-UA parity: mirror the cleaned UA into UserAgentMetadata.
            // API verified via javap on androidx.webkit 1.12.0:
            // WebViewFeature.USER_AGENT_METADATA,
            // WebSettingsCompat.setUserAgentMetadata(settings, metadata),
            // UserAgentMetadata.Builder.setBrandVersionList/setFullVersion/
            // setPlatform/setMobile, and nested
            // UserAgentMetadata.BrandVersion.Builder.setBrand/
            // setMajorVersion/setFullVersion. Brands mirror Chromium GREASE.
            // Never hardcoded versions: major/full come from the cleaned UA.
            val hints = cleanedUa?.let { clientHintsFor(it) }
            if (hints == null) {
                Log.w("QBStealth", "metadata skipped: no Chrome token in cleaned UA")
            } else {
                val metadataSupported = runCatching {
                    WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)
                }.getOrDefault(false)
                if (!metadataSupported) {
                    Log.w(
                        "QBStealth",
                        "metadata unsupported major=" + hints.majorVersion +
                            " mobile=" + hints.mobile + " platform=" + hints.platform
                    )
                } else {
                    val metadataApplied = runCatching {
                        val major = hints.majorVersion.toString()
                        val brands = listOf(
                            UserAgentMetadata.BrandVersion.Builder()
                                .setBrand("Not/A)Brand")
                                .setMajorVersion("8")
                                .setFullVersion("8.0.0.0")
                                .build(),
                            UserAgentMetadata.BrandVersion.Builder()
                                .setBrand("Chromium")
                                .setMajorVersion(major)
                                .setFullVersion(hints.fullVersion)
                                .build(),
                            UserAgentMetadata.BrandVersion.Builder()
                                .setBrand("Google Chrome")
                                .setMajorVersion(major)
                                .setFullVersion(hints.fullVersion)
                                .build()
                        )
                        val metadata = UserAgentMetadata.Builder()
                            .setBrandVersionList(brands)
                            .setFullVersion(hints.fullVersion)
                            .setPlatform(hints.platform)
                            .setMobile(hints.mobile)
                            .build()
                        WebSettingsCompat.setUserAgentMetadata(settings, metadata)
                        true
                    }.onFailure {
                        Log.w(
                            "QBStealth",
                            "metadata apply failed major=" + hints.majorVersion +
                                " mobile=" + hints.mobile + " platform=" + hints.platform +
                                ": " + it.message
                        )
                    }.getOrDefault(false)
                    if (metadataApplied) {
                        Log.w(
                            "QBStealth",
                            "metadata applied major=" + hints.majorVersion +
                                " mobile=" + hints.mobile + " platform=" + hints.platform
                        )
                    }
                }
            }
            // X-Requested-With suppression: empty allow-list = never send the
            // header (WebView would otherwise leak our package name, which
            // IRCTC's Akamai WAF 403s). Feature-gated first, then a direct
            // best-effort try (the feature flag can lag provider rollout;
            // mirrors BookingWebViewManager.applyRequestedWithSuppression),
            // then the reflective Android 15+ fallback. Logged, never fatal.
            // NOTE: in androidx.webkit 1.12.0 the feature constant is
            // REQUESTED_WITH_HEADER_ALLOW_LIST (the setter keeps the
            // "Origin" in its name).
            val supported = runCatching {
                WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)
            }.getOrDefault(false)
            var applied = false
            if (supported) {
                applied = runCatching {
                    WebSettingsCompat.setRequestedWithHeaderOriginAllowList(
                        settings, emptySet<String>()
                    )
                    true
                }.getOrDefault(false)
            }
            if (!applied) {
                applied = runCatching {
                    WebSettingsCompat.setRequestedWithHeaderOriginAllowList(
                        settings, emptySet<String>()
                    )
                    true
                }.getOrDefault(false)
            }
            if (!applied) {
                // Correct reflective signature (javap-verified on webkit
                // 1.12.0): WebSettingsCompat.setRequestedWithHeaderOrigin-
                // AllowList first checks isSupportedByWebView(), then
                // delegates via its private getAdapter(settings) to
                // WebSettingsAdapter.setRequestedWithHeaderOriginAllowList(
                // java.util.Set), which calls the provider boundary
                // interface. The previous attempt invoked (MutableSet) on
                // the settings impl itself (ContentSettingsAdapter) and
                // failed NoSuchMethod on this provider. Reflect through
                // getAdapter + (Set) here instead; this bypasses only the
                // feature-flag check and the provider still decides, so a
                // provider without the boundary method fails logged/no-op.
                applied = runCatching {
                    val compatClass = Class.forName("androidx.webkit.WebSettingsCompat")
                    val getAdapter = compatClass.getDeclaredMethod(
                        "getAdapter", WebSettings::class.java
                    )
                    getAdapter.isAccessible = true
                    val adapter = getAdapter.invoke(null, settings)
                    val method = adapter.javaClass.getMethod(
                        "setRequestedWithHeaderOriginAllowList",
                        Set::class.java
                    )
                    method.invoke(adapter, emptySet<String>())
                    true
                }.onFailure {
                    Log.w("QBStealth", "X-Requested-With reflective apply failed: " + it.message)
                }.getOrDefault(false)
            }
            Log.w(
                "QBStealth",
                "X-Requested-With suppression supported=" + supported + " applied=" + applied
            )

            // Idempotent browser settings (already set at manager creation;
            // repeated here so applyTo is self-contained for any WebView,
            // e.g. the popup bridge). LOAD_DEFAULT is the WebSettings
            // default cache mode; mixed content keeps the manager's
            // existing COMPATIBILITY behaviour.
            runCatching {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
        }

        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, true)
        }
        // ServiceWorkerController deliberately untouched: see class doc.
    }

    /**
     * Minimal, guarded, idempotent JS stealth patch. The
     * `window.__qbStealth` guard makes re-injection on page finish (and any
     * repeated evaluateJavascript) a no-op within the same page.
     */
    fun stealthJs(): String = STEALTH_JS

    // NOTE: plain Kotlin string literal only -- no interpolation, and the JS
    // below must stay free of the dollar-sign character (no template
    // literals / regex anchors) so the literal can never mis-parse.
    // WebGL vendor/renderer are deliberately NOT patched (master audit):
    // the previous hardcoded Intel/ANGLE GPU strings made an Android
    // device claim desktop Intel graphics, contradicting the preserved
    // real UA. GPU strings now remain the device's genuine values.
    private const val STEALTH_JS = """(function(){try{
if(window.__qbStealth)return;
window.__qbStealth=true;
try{delete navigator.webdriver;}catch(e0){}
try{if('webdriver' in navigator){Object.defineProperty(navigator,'webdriver',{get:function(){return false;},configurable:true});}}catch(e1){}
try{
if(!window.chrome){window.chrome={runtime:{},loadTimes:function(){return{};},csi:function(){return{};}};}
else{
if(!window.chrome.runtime){try{window.chrome.runtime={};}catch(e2a){}}
if(typeof window.chrome.loadTimes!=='function'){try{window.chrome.loadTimes=function(){return{};};}catch(e2b){}}
if(typeof window.chrome.csi!=='function'){try{window.chrome.csi=function(){return{};};}catch(e2c){}}
}
}catch(e2){}
try{
var pluginData=[
{name:'Chrome PDF Viewer',filename:'internal-pdf-viewer',description:'Portable Document Format'},
{name:'Chromium PDF Viewer',filename:'internal-chromium-pdf-viewer',description:'Portable Document Format'},
{name:'Android PDF Viewer',filename:'internal-android-pdf-viewer',description:'Portable Document Format'}
];
var plugins={};
for(var pi=0;pi<pluginData.length;pi++){
var pd=pluginData[pi];
var mime={type:'application/pdf',suffixes:'pdf',description:pd.description};
var plugin={name:pd.name,filename:pd.filename,description:pd.description,length:1};
plugin[0]=mime;
plugins[pi]=plugin;
plugins[pd.name]=plugin;
}
Object.defineProperty(plugins,'length',{get:function(){return pluginData.length;},configurable:true});
plugins.item=function(idx){return plugins[idx]||null;};
plugins.namedItem=function(nm){return plugins[nm]||null;};
plugins.refresh=function(){};
try{Object.defineProperty(navigator,'plugins',{value:plugins,configurable:true});}catch(e3a){try{navigator.plugins=plugins;}catch(e3b){}}
}catch(e3){}
try{Object.defineProperty(navigator,'languages',{value:['en-IN','en-US','en'],configurable:true});}catch(e4a){try{navigator.languages=['en-IN','en-US','en'];}catch(e4b){}}
try{Object.defineProperty(navigator,'language',{value:'en-IN',configurable:true});}catch(e5a){try{navigator.language='en-IN';}catch(e5b){}}
}catch(e){}})()"""

    /**
     * Meta-viewport override JS (moved verbatim-semantics from
     * BookingWebViewManager's inline applyViewportOverride/reapplyViewportJs):
     * grid panes get the 1280px desktop layout at fit scale with zoom
     * allowed; the expanded view gets the same 1280px layout auto-fitted
     * to the screen width in-page; a MutationObserver re-stamps the meta
     * if the page rewrites it. Returns the full `(function(){...})()`.
     */
    fun viewportJs(grid: Boolean, gridInitialScale: Float = 0.48f): String {
        // Grid initial-scale derives from the manager's pane plan
        // (WebViewAutoFit.overviewScalePercent) so the meta viewport and
        // setInitialScale are ONE authority instead of competing (master
        // audit R1: fixed 0.48 meta vs 35-36% plan caused Expand/Grid zoom
        // snap-back and cropped panes). Default keeps the legacy 0.48.
        val gridScale = String.format(
            java.util.Locale.US, "%.2f", gridInitialScale.coerceIn(0.35f, 1.0f)
        )
        val content = if (grid) {
            "width=${WebViewAutoFit.VIEWPORT_LAYOUT_WIDTH_PX}, initial-scale=$gridScale, minimum-scale=0.35, maximum-scale=4.0, user-scalable=yes"
        } else {
            "width=${WebViewAutoFit.VIEWPORT_LAYOUT_WIDTH_PX}, initial-scale=1.0, minimum-scale=0.25, maximum-scale=4.0, user-scalable=yes"
        }
        // Expanded (non-grid) panes auto-fit the 1280px desktop layout to
        // the screen width in-page (screen.width is stable across the
        // meta restamp; innerWidth is not).
        val fitFlag = if (grid) "" else "window.__qbVpFit1280=true;"
        val js = "(function(){try{window.__qbVpContent='" + content + "';" + fitFlag +
            "function stamp(){var c=window.__qbVpContent;" +
            "if(window.__qbVpFit1280){var iw=(window.screen&&window.screen.width)||window.innerWidth||1280;var sc=iw/1280;if(sc<0.25)sc=0.25;if(sc>1)sc=1;c='width=1280, initial-scale='+sc.toFixed(3)+', minimum-scale=0.25, maximum-scale=4.0, user-scalable=yes';}" +
            "if(!c)return;" +
            "var m=document.querySelector('meta[name=\"viewport\"]');" +
            "if(!m){m=document.createElement('meta');m.setAttribute('name','viewport');" +
            "(document.head||document.documentElement).appendChild(m);}" +
            "if(m.getAttribute('content')!==c)m.setAttribute('content',c);" +
            "var ts=document.getElementById('__qbTouchFixStyle');" +
            "if(!ts){ts=document.createElement('style');ts.setAttribute('id','__qbTouchFixStyle');" +
            "ts.textContent='html,body,*{touch-action:pan-x pan-y pinch-zoom !important}';" +
            "(document.head||document.documentElement).appendChild(ts);window.__qbTouchFix=true;}" +
            "else if(!window.__qbTouchFix){window.__qbTouchFix=true;}}" +
            "stamp();" +
            "if(!window.__qbVpObs){window.__qbVpObs=new MutationObserver(function(){stamp();});" +
            "try{window.__qbVpObs.observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['content']});}catch(e){}" +
            "}}catch(e){}})()"
        return js
    }
}
