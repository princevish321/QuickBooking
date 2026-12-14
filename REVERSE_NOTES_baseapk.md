# REVERSE_NOTES_baseapk.md — Target app static analysis (Sub-Agent 1, "REA analyst")

Target: `com.tatkal.train.quick` v26.12.1 (versionCode 480), minSdk 26, targetSdk 36.
Device APK path: `/data/app/~~VputzGXJJUCrrODT_YDGtA==/com.tatkal.train.quick-vDtTgV32JOTwSLVhO1XhaA==/base.apk`
SHA-256: `4a37e4410a46dbb1336d6a8fd5b0da3ecd8bbee09ca3e72cb2fdc2afb74a2309`, size 133,071,820 bytes.
**Static analysis only. The app was never launched/installed/run.**

Fact labels: **[observed]** = directly seen in artifact bytes/decompiled refs. **[inferred]** = deduced from register flow / semantics. **[unknown]** = not established.

## 0. Method, tooling, coverage limits

- REA (`reverse-engineer-anything` skill loaded first): `decode_android_resources` (apktool 3.0.3) and `inspect_artifact` **worked** (Evidence `ev_f65e8694…` resources, `ev_1f07cdd0…` inventory, manifest view `ev_1a2501fd…`, 8,108 examined entries / 2,753 occurrences).
- REA JADX family (`inspect_android_package`, `search_android_classes`, `trace_android_references`, `inspect_android_class/method`) **failed**: `capability_unavailable … Expected engine 0.8.0; JAR reported 0.7.1` (JADX MCP JAR mismatch). Fallback used per instructions.
- Fallback: `adb -s emulator-5554 pull` to tmp, local JADX 1.5.7 (`--no-res`), apktool 3.0.3-dirty, plus a custom tolerant DEX sequential scanner (tmp `dexxref.py`/`disasm.py`) — see below.
- **YRF obfuscation [observed]**: virtually every method in `classes.dex`/`classes3.dex` ends with a fill-array-data payload (ident `0x0300`) whose `element_width` is invalid (baksmali: `Invalid element width: 3/17…`; JADX: `newPosition < 0`). JADX/baksmali therefore drop most app classes (`WebActivity`, almost all `com.tatkal.*` smali skipped). Decoy strings `Obfuscation by YRF`, junk paired `const/4`s (final write wins), reversed token strings (`diordnA`/`eliboM`) are rotation throughout. Native lib `lib/arm64-v8a/libyrf.so` ships in the APK. Manifest `android:name="com.pairip.application.Application"` (PairIP) **[observed]**.
- Custom scanner sequentially decodes each method's instruction stream and stops at the trailing corrupt payload. Result (classes3.dex): 20,343 methods stop at payload_3, 664 at packed-switch payload (partial — refs after that payload in the same method may be missed), 64 at sparse-switch, 1,350 no-code; **zero desync errors** → instruction sizes/table correct, refs before payload are trustworthy. classes.dex similar (51,518 payload_3). `classes2.dex` (PairIP stub, 44 KB) decodes cleanly.
- All class/method names of app code are R8/YRF-obfuscated (`WebActivity.L()`, `defpackage.Lb85;`, fields `Z0/a1/b1…`). Lifecycle names preserved. DEXes: `classes.dex` 15,664,620 B (GeckoView lib + libs), `classes2.dex` 44,144 B, `classes3.dex` 6,497,312 B (app `com.tatkal.*` + GeckoView API + Firebase/Play-Integrity).

---

## 1. Browser engine — GeckoView (primary) + Android WebView (secondary)

### 1a. Gecko path is the booking-automation engine — **[observed]**

- Manifest: `android:zygotePreloadName="org.mozilla.gecko.process.ZygotePreload"`, 40+ `org.mozilla.gecko.process.GeckoChildProcessServices$tab*` / `isolatedTab*` / `gpu` / `socket` / `rdd` services, `org.mozilla.gecko.crashhelper.CrashHelper`. `android:usesCleartextTraffic="true"`.
- Native: `lib/arm64-v8a/libxul.so` (152,162,632 B), `libmozglue.so`, `libmozavcodec.so`, `libmozavutil.so`, `libnss3.so`, `libfreebl3.so`, `libsoftokn3.so`, `libgkcodecs.so`, `liblgpllibs.so`, `assets/omni.ja` (14,598,497 B).
- Library version [observed, JADX `org/mozilla/geckoview/BuildConfig.java`]: `GRE_MILESTONE="152.0.4"`, `MOZ_APP_VERSION="152.0.4"`, `BUILD_TYPE="debug"`, `DEBUG=true`, `USER_AGENT_GECKOVIEW_MOBILE_ANDROID_10="Mozilla/5.0 (Android 10; Mobile; rv:152.0) Gecko/152.0 Firefox/152.0"`.
- `com.tatkal.train.quick.WebActivity` fields: `GeckoRuntime Z0`, `GeckoSession a1`, `MyGeckoView b1` (`com.tatkal.train.util.MyGeckoView extends org.mozilla.geckoview.GeckoView`; its `onCreateInputConnection` calls super and caches the `InputConnection` for the custom keyboard — observed via disasm).
- Layout `R.id.gecko_view` → `MyGeckoView`, `SessionTextInput.setView(...)` wired in `WebActivity.onCreate` @3206–3212.

**Runtime creation — `defpackage.Ljz3;->a(ContextWrapper):GeckoRuntime` [observed]:**
singleton, double-checked locking; if off main thread, posts creation to main `Handler` + `CountDownLatch.await()`. Builder: `GeckoRuntimeSettings.Builder.consoleOutput(false)` @103, `.remoteDebuggingEnabled(false)` @108, `GeckoRuntime.create(applicationContext, settings)` @126. Called from `QuickTatkalApp.onCreate()` @575 (app-process warm-up; `QuickTatkalApp extends MultiDexApplication` — PairIP Application delegation **[inferred]**) and again (cached) from `WebActivity.onCreate` @3264.

**`WebActivity.onCreate` Gecko setup [observed, IPs are code-unit offsets in method]:**
- `GeckoSessionSettings.Builder.usePrivateMode(e0)` @3177/@3192 — built twice identically; the session uses the first build's result (register flow **[inferred]**). `e0` = intent extra `type` equals `"incognito"` (@428–438; key register `v24` = `"type"`, corroborated by menu handler putting `type=incognito` @327–333 of `onOptionsItemSelected`).
- `new GeckoSession(settings)` → field `a1` @3201–3204.
- Delegates: `setProgressDelegate(new Ly75)` @3231, `setPromptDelegate(new La85)` @3241, `setNavigationDelegate(new Lb85)` @3251, `setPermissionDelegate(new Lc85)` @3261.
- `runtime.getSettings().getContentBlocking().setAntiTracking(766)` @3282 and `.setEnhancedTrackingProtectionLevel(2)` @3288. Constants from bundled lib [observed]: `ContentBlocking.AntiTracking.STRICT=766` (bitmask AD|ANALYTIC|SOCIAL|CONTENT|TEST|CRYPTOMINING|FINGERPRINTING|STP|EMAIL), `ContentBlocking.EtpLevel.STRICT=2`.
- `settings.setLoginAutofillEnabled(false)` @3299, `settings.setAutomaticFontSizeAdjustment(false)` @3308 (arg register `v13=0` both).
- `runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/web_extension/", "booking@quicktatkal")` @3317–3321, chained `.then(xt4 kind5)` / `.exceptionally(gv4 kind11)` @3332–3345.
- `session.open(runtime)` @3352, `geckoView.setSession(session)` @3359.
- If a stored extension `Port` exists (`Laf3;->a()`), `port.setDelegate(new Li85)` @3373 and `L()` @3376 (see §3/§4).

**Negatives in Gecko path [observed, 0 matching refs by app/defpackage code in either dex]:** no `setUserAgentMode`, no `StorageController`/cookie-store calls, no `GeckoWebExecutor`, no `evaluateJS`, no `ContentDelegate`/`HistoryDelegate`, no per-request header API. Cookie/cache/DOM-storage behavior is therefore Gecko defaults under ETP-STRICT + AntiTracking-STRICT (exact cookie-behavior enum **[unknown]** — app never sets `ContentBlocking.CookieBehavior`). `usePrivateMode` only when `type=incognito`.

Gecko delegate behaviors [observed]:
- `Lb85` NavigationDelegate — see §2 (UA override) and §3 (external schemes).
- `Ly75` ProgressDelegate: `onPageStart` shows bar; `onPageStop(session, success)` hides bars (the `success` boolean is **not read**) and increments `L1`; when `L1==2` sets `K1=true` and calls `WebActivity.K()`; `onProgressChange`: at 100 and `!J1` calls `K()`. `K()` only sets `J1=true` and hides the loading layout if the extension port is non-null. Pure UI gating — **no error/403 handling**.
- `La85` PromptDelegate: `onAlertPrompt` logs `alert payload: …` (`Log.i "Web Content1"`) and auto-`dismiss()`es every alert; `onChoicePrompt` shows a single-choice `AlertDialog`.
- `Lc85` PermissionDelegate: returns `GeckoResult.fromValue(2)` for every `onContentPermissionRequest`. Bundled-lib constants [observed]: `ContentPermission.VALUE_ALLOW=1, VALUE_DENY=2, VALUE_PROMPT=3` → **denies all** site-permission requests (geo/camera/mic/notifications…).
- `Lb85.onNewSession`: creates a new `GeckoSession` sharing the old session's settings, same navigation delegate, swaps it into the view (window.open handling).

### 1b. Android WebView path (secondary flows) — **[observed]**

`com.tatkal.train.quick.AdvancedWebView extends android.webkit.WebView` (a bundled generic WebView component). Used by `MainActivity`, `BookingActivity`, `MultipleBookingActivity`, `LegalActivity`, `MyAccessibilityService` (own instance), plus plain `android.webkit.WebView` in `PNRResult`.

`AdvancedWebView.b(Context)` central settings [observed]:
- `setAllowFileAccess(false)`, `setAllowFileAccessFromFileURLs(false)`, `setAllowUniversalAccessFromFileURLs(false)` (arg register 0), `setBuiltInZoomControls(false)` (arg register 0 **[inferred]** from flow; YRF decoy consts nearby), `setJavaScriptEnabled(true)`, `setDomStorageEnabled(true)`, `setDatabaseEnabled(true)`, `setUseWideViewPort(true)`, `setLoadWithOverviewMode(true)`, `setCacheMode(-1)` (= `LOAD_DEFAULT`), `setMixedContentMode(0)` (= `MIXED_CONTENT_ALWAYS_ALLOW`), `setSupportMultipleWindows(true)`.
- `setUserAgentString("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Mobile Safari/537.36")` @132–135 — hardcoded.
- `setThirdPartyCookiesEnabled(true)` → `CookieManager.setAcceptThirdPartyCookies(this, true)`.
- Clients: `WebViewClient = new Ll6(this, 0)`, `WebChromeClient = new Lm6(...)`, `DownloadListener = new Ln6(...)`.
- Persistent additional-headers field `I: HashMap`; `loadUrl(String)` override merges `I` when non-empty; `loadUrl(String, Map)` merges `I` into the caller's map (caller wins on ordering of putAll — **[inferred]**).

Cookie switches in flows [observed]: `setCookiesEnabled(true)` → `CookieManager.setAcceptCookie(true)` and `setThirdPartyCookiesEnabled(true)` in `MainActivity` (@2675–2680), `BookingActivity` (@111–118), `MultipleBookingActivity.k0` (@17–21 and direct `CookieManager.setAcceptThirdPartyCookies(view,true)` @89), `LegalActivity` (@422–429).

**Negatives [observed, 0 refs in app code]:** no `WebViewAssetLoader`, no `ServiceWorkerController` (incl. `setServiceWorkerClient`), no `WebSettingsCompat`, no `setRequestedWithHeaderOriginAllowList` anywhere.

`PNRResult` plain WebView [observed]: JS on, DOM storage on, images auto, `Step` JS bridge, loads `http://www.indianrail.gov.in/enquiry/PNR/PnrEnquiry.html?locale=en` (@306–309), client `Ll6(kind=4)` (§4).

---

## 2. User-Agent & headers

### Gecko path [observed]

- **No `; wv)` stripping exists** — the string `; wv)` occurs 0 times in both dex string pools, and no app code calls `WebSettings.getDefaultUserAgent` (only library code in `classes.dex` does). UA is never derived from WebView defaults.
- Default (all IRCTC pages): GeckoView built-in `Mozilla/5.0 (Android 10; Mobile; rv:152.0) Gecko/152.0 Firefox/152.0` [observed in `BuildConfig` / `GeckoSession.getDefaultUserAgent`].
- Per-navigation override — **only** in `Lb85.onLoadRequest(GeckoSession, LoadRequest)` [observed]:
  1. `uri.toLowerCase(Locale.ROOT)` contains any of `paytm`, `phonepe`, `irctcipay`, `irctcpayments`, `razorpay`, `payu` → payment branch:
     - `WebActivity.S0` (DB `QR_PYMT` int) `== 1` → `session.getSettings().setUserAgentOverride("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36")` @112–115 (desktop macOS Chrome).
     - else → `setUserAgentOverride("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Mobile Safari/537.36")` @126–129.
  2. Otherwise → `setUserAgentOverride(null)` @87–95 (UA arg register loaded with `const/4 …0`; no string loaded) — **[inferred]** resets to the Firefox/Gecko default above.
  3. Then: `http…`/`file…` → `ALLOW`; anything else → external-intent handling (§3).
- These are the **only** 3 `setUserAgentOverride` call sites in app/defpackage code (verified by method-ref index). No other Gecko header manipulation: GeckoView exposes no per-request header injection and the app uses none.

### `X-Requested-With` verdict — **[observed]**

- **Gecko path: not sent, not handled.** (Firefox/GeckoView does not add it by default **[inferred]**; the extension's `webRequest` rewriter is dead code, §4.)
- **WebView path: never via `setRequestedWithHeaderOriginAllowList` (0 refs).** Two manual mechanisms:
  - `MainActivity.onCreate` @2695–2701: field map `S1.put("X-Requested-With", "com.android.chrome")`. (The initial `loadUrl` at @2811 uses a *different* fresh header map without XRW; `S1`'s exact consumer — presumably a later Continue/reload click path — is **[unknown]**.)
  - `LegalActivity.onCreate` @442–445 and `MultipleBookingActivity.k0` @31–34: `AdvancedWebView.I.put("X-Requested-With", "")` — explicitly blanks the header on `loadUrl(String)` loads via the persistent map.
  - Unrelated: `Lim4.run()` @48–52 sets `X-Requested-With: com.android.chrome` on an `HttpURLConnection` GET to `https://www.redbus.in/rails/api/getLiveTrainStatus?trainNo=…`.

### Explicit header maps on WebView main-frame loads — **[observed]**
(`WebView.loadUrl(url, additionalHttpHeaders)` — affects the main-frame request only.)

`MainActivity.onCreate` @2767–2811 → loads `https://www.irctc.co.in/nget/train-search`:
| Header | Value |
|---|---|
| `Sec-Ch-Ua` | `"Not;A=Brand";v="99", "Google Chrome";v="139", "Chromium";v="139"` (semicolon inside quotes, exactly as pooled) |
| `Sec-Ch-Ua-Mobile` | `?1` |
| `Sec-Ch-Ua-Platform` | `"Android"` |
| `Upgrade-Insecure-Requests` | `1` (string `'1'` loaded into `v15` @423 → `v26` @783) |
| `User-agent` | `Mozilla/5.0 (Linux; Android 6.0; Nexus 5 Build/MRA58N) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Mobile Safari/537.36` |

No `Accept`/`Accept-Language`/`Sec-Fetch-*` in this map (Chromium defaults apply **[inferred]**).

`BookingActivity.onCreate` @171–280 → loads intent extra `url`:
| Header | Value |
|---|---|
| `Accept` | `text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8` |
| `Accept-Language` | `en-US,en;q=0.9` |
| `Accept-Encoding` | `gzip, deflate, br` |
| `Sec-Ch-Ua` | `"Not A Brand";v="8", "Chromium";v="120", "Google Chrome";v="120"` |
| `Sec-Ch-Ua-Mobile` | `?0` |
| `Sec-Ch-Ua-Platform` | `"Android"` |
| `Sec-Fetch-Dest` | `document` |
| `Sec-Fetch-Mode` | `navigate` |
| `Sec-Fetch-Site` | `none` |
| `Sec-Fetch-User` | `?1` |
| `Upgrade-Insecure-Requests` | `1` |

Note version inconsistencies an Akamai sensor sees: BookingActivity UA is whatever `AdvancedWebView` set (Chrome 138 mobile) but `Sec-Ch-Ua` claims 120 and `Sec-Ch-Ua-Mobile: ?0` (desktop) **[observed]**.

`AdvancedWebView.setDesktopMode(Z)` [observed]: rewrites the current UA string by swapping tokens — desktop: `"Mobile"→"eliboM"`, `"Android"→"diordnA"`; mobile: reverse. Whether any IRCTC flow calls it: **[unknown]** (call sites not audited).

No `Referer` header is set anywhere in app code (only OkHttp HPACK-table library strings match `referer`) [observed]. No `Sec-CH-UA-Full-Version*`, `Sec-Fetch-*` beyond the map above, no `Accept` in Gecko path.

---

## 3. Entry URL & navigation

### Gecko (`WebActivity`) first load — **[observed]**, `onCreate` @3379–3428, all HTTPS:
- `type` extra `== "New Booking"` (and not Amazon modes) → `https://www.irctc.co.in/eticket/train-search` (legacy JSF) @3412.
- else → `https://www.irctc.co.in/nget/train-search` (Angular) @3418.
- Amazon modes (`f0` from `type=="Amazon"`, `g0` from `type=="Amazon Logout"`) → `https://www.amazon.in/apay/landing/add-money` @3426.
- The branch key register `v24` is the `"type"` intent extra (same key used for `"incognito"`/`"Amazon"` checks earlier in `onCreate`) **[inferred]**.
- **No warm-up/cookie seeding before `loadUri`**: the extension is only `ensureBuiltIn`-registered (async `.then/.exceptionally`, result not awaited) @3321–3345; loading proceeds immediately. `WebActivity.L()` (sends the stored booking bundle to the extension, §4) runs only if a Port already exists — a race the app tolerates **[inferred]**. The only warm-up is runtime creation in `QuickTatkalApp.onCreate` (no network) **[observed]**.
- Menu extras (`onOptionsItemSelected`): `loadUri("https://google.com")`, `loadUri("https://www.afrestudios.com/quick-tatkal/test/rzp.html")`, and an incognito relaunch (`type=incognito` + `FORM_NAME`/`LANG` extras, `finish()` + `startActivity`) @302–358.

### WebView entries — **[observed]**
- `MainActivity`: before loading it wipes state — `webView.clearCache(true)` @2624, `clearHistory()` @2629, `clearFormData()` @2634, `WebStorage.getInstance().deleteAllData()` @2641, `CookieManager.removeAllCookies(null)` + `flush()` @2650–2653 (and `removeAllCookies` again @2764) — then `loadUrl("https://www.irctc.co.in/nget/train-search", headers)` @2809–2811. Cold, cookie-less first load.
- `MyAccessibilityService.onServiceConnected`: creates its own `AdvancedWebView` (JS on, DOM on, `Step` bridge, `Ll6` kind 3), `loadUrl("https://www.irctc.co.in/nget/train-search")` @349–352.
- `BookingActivity`: `loadUrl(intent.getStringExtra("url"), headerMap)` @163–280 (falls back to a Toast + `finish()` if extras missing).
- `PNRResult`: `loadUrl("http://www.indianrail.gov.in/enquiry/PNR/PnrEnquiry.html?locale=en")` — plain HTTP @306–309.

### Navigation policy / triggers — **[observed]**
- `Lb85.onLoadRequest` non-http(s)/file URIs (e.g. `upi://`, `intent://`): `Intent.parseUri(uri, 1)` + `addFlags(0x10000000)`, `resolveActivity` → `startActivity`; else `browser_fallback_url` extra → `session.loadUri(fallback)`; else Toast `"No relevant app found"`; returns `DENY` for handled-externally, `ALLOW` for http/file.
- `Lb85.onLocationChange`: when URL contains `irctc` and `WebActivity.d0` ("Train Booking" mode) is false, once per flag: contains `train-list` → port `{action:"AUTO_TRAIN"}` (flag `N1`); contains `psgninput` → `{action:"AUTO_PASS"}` (`O1`); contains `ewallet-confirm` → `{action:"AUTO_EWALLET"}` (`P1`). These drive the extension's `login.js` automation stages.
- No referer chain is constructed by app code in any flow **[observed absent]**; referers are whatever the sites set themselves **[inferred]**.

---

## 4. Anti-detection / injected JS inventory

### 4a. Gecko built-in extension (`assets/web_extension/`, id `booking@quicktatkal`) — **[observed]**
Manifest (MV2, `"Booking Extension"`): background `background.js`; content scripts — `login.js` → `https://www.irctc.co.in/nget/*` (document_end, all_frames), `irctc_new.js` → `https://www.irctc.co.in/eticket/*`, `askdisha.js` → `https://askdisha.irctc.co.in/*`, `stub-chrome.js` → `<all_urls>` (document_start), plus 14 payment-gateway scripts. Permissions include `proxy`, `webRequest`, `webRequestBlocking`, `declarativeNetRequest`, `nativeMessaging`, `scripting`, `tabs`, `storage`, `<all_urls>`. **No declarativeNetRequest rules file ships** (only `manifest.json` in the dir) [observed].

Two stealth pieces are **dead code**:
- `stub-chrome.js` (2,968 B) is entirely inside one `/* … */` block comment → inert. Its (commented) contents: `window.chrome` stubs (`runtime`, `app.isInstalled=false`, `webstore`, `loadTimes`, `csi`), `Navigator.prototype.vendor → "Google Inc."`, a `CSS.supports()` wrapper forcing `false` for `-moz-appearance` checks, and `navigator.userAgent → "Mozilla/5.0 (Linux; Android 6.0; Nexus 5 Build/MRA58N) … Chrome/139.0.0.0 Mobile Safari/537.36"` (a commented trailing Mac-Chrome-139 UA line also sits in the comment).
- `background.js`: `pickUA(url)` body is fully commented out (it named Firefox 142 UAs) so it always returns `undefined`; the registered `webRequest.onBeforeSendHeaders` blocking listener therefore always returns `undefined` (no-op) [observed]. The file also defines — but never uses — `HEADER_MAP`: `User-Agent: …Chrome/138.0.0.0 Mobile…`, `Sec-Ch-Ua: "\"Not;A=Brand\";v=\"99\", \"Google Chrome\";v=\"139\", \"Chromium\";v=\"139\""`, `Sec-Ch-Ua-Mobile: ?1`, `Sec-Ch-Ua-Platform: "Android"`, `Upgrade-Insecure-Requests: 1`. Live duties: native port relay (`browser.runtime.connectNative("browser")`, `INIT` → `storage.local.set({bookingData})`, other actions → `tabs.sendMessage(lastTabId, …)`).

### 4b. Gecko content scripts (`login.js` 126,532 B loose / 144,381 B in the inert `web_extension.zip`; `irctc_new.js` 60,332 / 68,868 B) — **[observed]**
Heavily obfuscated (javascript-obfuscator). Role is **form automation, not stealth**: globals like `typeWithDelay=true`, `isTyping`, `clickStnItem` retries, captcha-stage flags (`bookingCaptchaFound`, `loginCaptchaFound`), `testRefreshCount`. Greps over the loose files: `webdriver` 0, `defineProperty` 0, `window.chrome` 0, canvas/WebGL/plugins spoofing 0. The single `navigator.userAgentData` hit is a diagnostic `console.log` in `autofillBeginning()` logging `typeof navigator.geckoView`, `navigator.userAgentData`, `navigator.buildID` — disclosure, not spoofing. Zip copies differ in size/content from the loose assets Gecko actually loads via `resource://android/assets/web_extension/` (**[observed]** sizes differ; no code references `web_extension.zip`).

Native↔extension channel: `WebActivity.L()` builds one large bundle (`message_type:"VAR"`, `is_gold_user`, `tickets`, `user_type`, `allow_captcha_autofill`, `username`, `password`, `disha_mobile`, `manual_login`, `no_autofill:false`, `from_stn`, `to_stn`, `boarding_stn`, `quota`, `travel_class`, `journey_date`, `train_no`, `click_option`, passengers/children/addresses arrays…) and posts it via the extension `Port` (`af3.a().postMessage`, end of `L()` @1186–1191). `onOptionsItemSelected`/location changes post `{action: AUTO_BEGIN|AUTO_CRED|AUTO_JOURNEY|AUTO_STN|AUTO_TRAIN|AUTO_PASS|AUTO_REVIEW|AUTO_PYMT|AUTO_EWALLET|SAVE_HTML}`.

### 4c. WebView injected JS — `Ll6.onPageStarted` packed-switch on client kind — **[observed]**
`Ll6` is a multiplexed `WebViewClient` (`Ll6(Object,int)` / `Ll6(MainActivity)`; field `a`=kind). Switch table parsed from the packed-switch payload: kind0→@102, kind1→@83, kind2→@54, kind3/4/5→@13 (super only), kind6→@19.

- **kind 1 — `BookingActivity` only** (`new Ll6(this, 1)` @139–146): two `evaluateJavascript` calls:
  ```js
  (function() {Object.defineProperty(navigator, 'webdriver', { get: () => false });window.chrome = { runtime: {} };Object.defineProperty(navigator, 'languages', { get: () => ['en-US','en'] });Object.defineProperty(navigator, 'plugins', { get: () => [1,2,3] });const getParameter = WebGLRenderingContext.prototype.getParameter;WebGLRenderingContext.prototype.getParameter = function(param) {  if (param === 37445) return 'Intel Inc.';  if (param === 37446) return 'Intel Iris OpenGL Engine';  return getParameter(param);};})();
  ```
  ```js
  javascript:(function() {Object.defineProperty(window, 'chrome', { value: { runtime: {} } });Object.defineProperty(navigator, 'userAgentData', {   value: { brands: [{brand: 'Chromium', version: '125'}], mobile: true } });})();
  ```
- **kind 2 — `MainActivity`** (`Ll6(MainActivity)` sets kind=2): `evaluateJavascript("Object.defineProperty(navigator, 'webdriver', {get: () => undefined});")` @59–62, plus (while static `MainActivity.d2 < 6`) `loadUrl("javascript:function guruHoJaShuru() {window.alert = function() {console.log.apply(console, arguments);};window.confirm = function() {console.log.apply(console, arguments);return true;};}guruHoJaShuru()")` @74–77 — alert/confirm suppression.
- **kind 0 — `AdvancedWebView.b()`** (`new Ll6(this, 0)`): delegates `onPageStarted` to the view's legacy client field `s` if set; no JS.
- **kind 3 — `MyAccessibilityService`**: super only.
- **kind 4 — `PNRResult`**: super `onPageStarted`; `shouldInterceptRequest` blocks `R.array.blocked_domains` hosts with an empty `text/plain` response (ad-blocking) — the only `shouldInterceptRequest` logic in `Ll6` (switch payload has the single key 4 → @14) [observed].

### 4d. JS bridges (inverse surface) — **[observed]**
`addJavascriptInterface(…, "Step")` in `MainActivity` (`Lbm2`), `MultipleBookingActivity.k0` (`Lvz2`), `PNRResult` (`Le93`), `MyAccessibilityService` (`Lk03`). The bridged classes' exact exposed methods were not audited **[unknown]** — flag for QuickBooking: a `Step` global is a conspicuous automation tell in the WebView flows.

**No canvas fingerprint spoofing, no `navigator.plugins`/`languages` spoofing, and no `navigator.webdriver` patching exists in the Gecko path at all** [observed absent]. In Gecko, page JS sees a genuine Firefox/Gecko engine (e.g. `navigator.buildID`, no Chromium `userAgentData`) under a Chrome-or-Firefox UA string depending on the §2 branch.

---

## 5. 403 / "Access Denied" (edgesuite.net) handling

**Answer: none found. [observed absent]**
- String `Access Denied` / `edgesuite` / `akamai`: 0 hits in both dex string pools and in every `assets/web_extension/**/*.js` file (plaintext grep). The single `akamai` hit in `classes.dex` is `.akamaihd.net` inside a Google Ads URI matcher (`Lh22;->h(Uri)`) — unrelated.
- No HTTP-error callbacks are wired: Gecko `ProgressDelegate.onPageStop(session, success)` ignores `success`; no title/content inspection for denial pages in any delegate; WebView `Ll6` has no `onReceivedHttpError`/`onReceivedError` handling (only `onPageStarted` + the kind-4 domain block).
- No recovery machinery: no reload-on-deny, no cookie clear on error, no UA rotation on error, no proxy switching (0 `proxy` string refs from `com.tatkal` code; the extension's `proxy` permission is unused by any shipped code/rules) [observed].
- Closest retry-like behaviors (not 403-triggered) **[observed]**: (i) `Ly75` page-stop counter → `K()` hides the loading spinner on 2nd stop / progress-100; (ii) `MainActivity` wipes cache/history/form-data/WebStorage/cookies **once at startup**, before first load; (iii) obfuscated `login.js` automation has its own typing delays, click retries and `testRefreshCount`/`isTestingAutoRefresh` refresh test globals — general form-automation loops, with the exact triggers **[unknown in obfuscated body]**.

Residual unknown: runtime-constructed strings inside obfuscated `login.js`/`irctc_new.js` cannot be 100% excluded as a denial-page check, but their plaintext string tables contain no denial markers [observed].

---

## 6. Other Akamai-relevant observations

- **TLS stacks by path** [observed/inferred]: Gecko path → Gecko/NSS (`libnss3.so` etc.) with GeckoView's own network process; WebView path → platform Chromium. Auxiliary IRCTC JSON (`/eticketing/StationLinguisticNames`, `/eticketing/trainList`) is fetched app-side via bare OkHttp `GET` with no custom headers (`Lr54/Ls54.doInBackground` via `Lx54;->a()OkHttpClient`, returns `"ERROR"` on non-2xx) — a different TLS/HTTP fingerprint from either browser, but for non-browser endpoints. Redbus status uses `HttpURLConnection` + `X-Requested-With: com.android.chrome` (§2).
- **Fingerprint randomization: none.** All UAs/header values are fixed constants (Chrome 138/139, `Sec-Ch-Ua` 120/139, Firefox 152 default). No UUID/time-seeded UA construction found in scanned refs [observed absent; obfuscated JS bodies **[unknown]**].
- **Engine/UA mismatch is the elephant**: on IRCTC pages Gecko presents Firefox UA + genuine Gecko JS surface; on payment-gateway URLs it presents a Chrome UA (`setUserAgentOverride`) while the JS engine remains Gecko (no `userAgentData`, Firefox `plugins`/`languages`, `navigator.buildID` present — `login.js` even logs these). Conversely the WebView flows are genuinely Chromium-consistent except for header-version mismatches (§2) and the JS patches (§4c).
- **Anti-analysis/anti-tamper layering** [observed]: PairIP `Application`, YRF dex obfuscation (corrupt trailing array-payloads breaking JADX/baksmali, junk consts, reversed strings, `libyrf.so`), R8-renamed app classes. Play Integrity / Firebase App Check / reCAPTCHA client libs are present in `classes3.dex` (inventory) — where/if invoked in the booking path is **[unknown]**.
- **Cleartext**: manifest `usesCleartextTraffic=true`; `network_security_config.xml` permits cleartext for `indianrail.gov.in` (+ subdomains), `indianrailapi.com`, `ixigo.com`, `afrestudios.com`, `server{1,2,3}.irapi.online`. The PNR WebView loads plain-HTTP `indianrail.gov.in` [observed]. (Gecko ignores NSC **[inferred]**.)
- **Cookie persistence**: Gecko profile persists across sessions unless `type=incognito` (`usePrivateMode`); the app never clears Gecko cookies/storage. WebView flows accept first+third-party cookies; `MainActivity` wipes them at startup (§3).

### Unknowns / limits of this pass
1. Exact consumption of `MainActivity.S1` (`X-Requested-With: com.android.chrome` map) — likely a reload/continue path **[unknown]**.
2. Whether `AdvancedWebView.setDesktopMode` is ever invoked in IRCTC flows **[unknown]**.
3. Bodies of obfuscated `login.js`/`irctc_new.js` (automation stage machine) and the `Step` JS-bridge classes (`bm2/vz2/e93/k03`) — not deobfuscated here.
4. Wire-level confirmation (TLS JA3/JA4, HTTP/2 SETTINGS, header order/casing) — impossible from static analysis; nothing in the app customizes these.
5. Methods truncated at packed-switch payloads (664 in classes3) may hide additional refs; targeted methods for all six questions were fully decoded.
6. REA JADX-family tools could not be run (engine version mismatch, §0) — all JADX-family facts above come from the local-JADX + custom-scanner fallback, cross-checked against REA's apktool/inventory evidence (same SHA-256).

### Top mechanisms QuickBooking must port (prioritized)
1. **Embed GeckoView (152.x) as the booking engine** — runtime pre-created at `Application.onCreate`, `ensureBuiltIn` extension, `Port` message channel carrying the booking bundle (`WebActivity.L()`) and `AUTO_*` stage triggers from `onLocationChange`.
2. **Per-navigation UA override in the NavigationDelegate** (`setUserAgentOverride`): Firefox-default for IRCTC, Chrome-Android-138 for payment hosts (desktop Mac-Chrome variant behind the `QR_PYMT` flag).
3. **WebView flow header maps** for Chromium entry loads (`loadUrl(url, map)`): the exact `Sec-CH-UA*` / `Sec-Fetch-*` / `Accept*` sets in §2, plus the `X-Requested-With` handling (`com.android.chrome` vs `""`).
4. **Cold-start state wipe** before the WebView entry load (cache/history/form-data/WebStorage/cookies).
5. **WebView stealth JS patches** (`Ll6` kind 1/2): `navigator.webdriver`, `window.chrome`, `languages`, `plugins=[1,2,3]`, WebGL `getParameter` (37445/37446 → Intel), fake `userAgentData`.
6. **ContentBlocking STRICT** (`setAntiTracking(766)`, `setEnhancedTrackingProtectionLevel(2)`), login-autofill off, font-size-adjustment off; permission delegate deny-all; prompt delegate auto-dismiss alerts.
7. **What NOT to copy**: the dead `background.js` header rewriter and commented-out `stub-chrome.js` (inert), the unused `web_extension.zip`, and the absence of any 403 recovery — QuickBooking will need its own (detection is not in this APK at all).

---

## Addendum — load/login deep-dive (Sub-Agent 1, delta pass)

Scope: only the five delta questions below. Method notes: REA retry attempted first — `inspect_android_package` on the installed path reproduced the exact prior failure (`capability_unavailable … Expected engine 0.8.0; JAR reported 0.7.1`, partial observation confirms target SHA-256 `4a37e441…a2309`); tmp `base.apk` hash re-verified identical (`4a37e4410a46dbb1336d6a8fd5b0da3ecd8bbee09ca3e72cb2fdc2afb74a2309`). All facts below from the local jadx 1.5.7 outputs + tolerant DEX scanner (`dexxref` indexes, `disasm.py` IP ranges) already on disk, plus a fresh deobfuscation of `assets/web_extension/login.js`: its javascript-obfuscator string table (647 strings) was extracted and the array-rotation snippet emulated in node, then all 131 decoder aliases (2,124 calls) were replaced with literals. Function names/globals in that file are not renamed by the obfuscator (`autofillBeginning`, `submitCaptcha`, `bookingStage`, …), so pacing constants below are quoted from the shipped file's logic. IPs are code-unit offsets in the named method.

### A1. Sec-CH-UA / UserAgentMetadata construction (WebView) + Gecko client hints

**MainActivity** (`MainActivity.onCreate` @2767–2811, fresh `HashMap` → `AdvancedWebView.loadUrl("https://www.irctc.co.in/nget/train-search", map)` @2811) **[observed]**:

| Header | Value (verbatim) |
|---|---|
| `Sec-Ch-Ua` | `"Not;A=Brand";v="99", "Google Chrome";v="139", "Chromium";v="139"` |
| `Sec-Ch-Ua-Mobile` | `?1` |
| `Sec-Ch-Ua-Platform` | `"Android"` |
| `Upgrade-Insecure-Requests` | `1` (string `'1'` @423 → `v15` → `v26` @783 → put @2795) |
| `User-agent` | `Mozilla/5.0 (Linux; Android 6.0; Nexus 5 Build/MRA58N) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Mobile Safari/537.36` |

No `Accept`, `Accept-Language`, `Sec-Fetch-*`, `Sec-Ch-Ua-Full-Version*`, `Sec-Ch-Ua-Model`, `X-Requested-With` in this map. Note the entry `User-agent` header (Chrome 139 / Android 6.0 Nexus 5) differs from the WebView settings UA (below).

**BookingActivity** (`BookingActivity.onCreate` @171–280, `loadUrl(intent "url" extra, map)` @280) **[observed]** — confirms the earlier v120/`?0` finding exactly:

| Header | Value (verbatim) |
|---|---|
| `Accept` | `text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8` |
| `Accept-Language` | `en-US,en;q=0.9` |
| `Accept-Encoding` | `gzip, deflate, br` |
| `Sec-Ch-Ua` | `"Not A Brand";v="8", "Chromium";v="120", "Google Chrome";v="120"` |
| `Sec-Ch-Ua-Mobile` | `?0` ← desktop flag on a mobile UA |
| `Sec-Ch-Ua-Platform` | `"Android"` |
| `Sec-Fetch-Dest` | `document` |
| `Sec-Fetch-Mode` | `navigate` |
| `Sec-Fetch-Site` | `none` |
| `Sec-Fetch-User` | `?1` |
| `Upgrade-Insecure-Requests` | `1` |

No `User-agent` key here, so the settings UA applies: `AdvancedWebView.b()` @132–135 hardcodes `Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Mobile Safari/537.36` **[observed]**.

**JS-side `userAgentData`** — only `BookingActivity`'s client kind (`Ll6` kind 1, `onPageStarted` @94) patches it **[observed]**:
```js
Object.defineProperty(navigator, 'userAgentData', { value: { brands: [{brand: 'Chromium', version: '125'}], mobile: true } });
```
No `platform`, no `getHighEntropyValues()`. So BookingActivity presents a triple mismatch to a sensor: settings UA = Chrome **138** mobile, `Sec-Ch-Ua` = **120** + `Mobile: ?0`, JS `userAgentData` = **125** + `mobile: true`. `MainActivity`'s client kind 2 patches only `navigator.webdriver → undefined` (@59) plus alert/confirm suppression while `MainActivity.d2 < 6` (@74).

`AdvancedWebView.setDesktopMode(Z)` token-swap (`Mobile`↔`eliboM`, `Android`↔`diordnA`) callers (method-ref scan) are only `MyAccessibilityService.onServiceConnected` @280/@292, `MyAccessibilityService.l`, `FloatingWidgetService.c`, `PNRDetails.y` — **never** `MainActivity`/`BookingActivity`/`LegalActivity`/`MultipleBookingActivity` **[observed in scan]**. The IRCTC WebView flows never toggle it.

**Gecko path: no client hints at all.** `Sec-CH` strings occur 0 times in `classes.dex` (GeckoView lib) and only in the two WebView maps above in `classes3.dex`; app code sets no hint headers and GeckoView does not synthesize `Sec-CH-UA*` from a UA-override string **[observed absent in app/lib code; wire behavior is the engine's — inferred]**. `navigator.userAgentData` is absent under Gecko (login.js:1319 merely logs `navigator.userAgentData` → prints `undefined`). Gecko default UA for IRCTC = built-in Firefox 152 (`Mozilla/5.0 (Android 10; Mobile; rv:152.0) Gecko/152.0 Firefox/152.0`); Chrome-138 UA override only on payment hosts (§A2).

### A2. GeckoView network/session specifics

- **Runtime** — `Ljz3;->a(ContextWrapper)` singleton (double-checked locking; off-main-thread creation via main `Handler`+`CountDownLatch.await()` @32–92). Builder sets only `consoleOutput(false)` @103 and `remoteDebuggingEnabled(false)` @108 (final-write registers). Called from `QuickTatkalApp.onCreate` @575 (app-start warm-up, no network) and reused (cached) in `WebActivity.onCreate` @3264. A complete enumeration of every `*Settings`/`ContentBlocking` invoke in app code yields exactly: `usePrivateMode`×2, `build`×2, `getContentBlocking`, `setAntiTracking`, `setEnhancedTrackingProtectionLevel`, `setLoginAutofillEnabled`, `setAutomaticFontSizeAdjustment`, `setUserAgentOverride` (in `Lb85` only) — nothing else **[observed]**.
- **ContentBlocking STRICT** — `WebActivity.onCreate` @3270–3288: `getContentBlocking().setAntiTracking(766)` then `.setEnhancedTrackingProtectionLevel(2)`. Bundled-lib constants (jadx `org/mozilla/geckoview/ContentBlocking.java` @40–53, EtpLevel @~STRICT=2): `766 = AD(2)+ANALYTIC(4)+SOCIAL(8)+CONTENT(16)+TEST(32)+CRYPTOMINING(64)+FINGERPRINTING(128)+STP(256)+EMAIL(512)` = `AntiTracking.STRICT`; `2 = EtpLevel.STRICT`. `setCookieBehavior` is **never called** (0 refs) → library default applies (lib defines `ACCEPT_ALL=0`; exact runtime pref default **[unknown]**).
- **Session/cookies** — `GeckoSessionSettings.Builder.usePrivateMode(e0)` is the only builder call; settings are built twice (@3170–3196, identical; first build's result feeds `new GeckoSession` @3201, second is discarded). `e0` = `"incognito".equals(intent "type" extra)` (@432–438). Non-incognito = default persistent profile (cookies/cache/DOM storage persist across launches; app never clears Gecko state) **[observed]**.
- **Per-navigation UA override** — `Lb85.onLoadRequest` runs on every navigation *before* the ALLOW/DENY decision: `uri.toLowerCase(Locale.ROOT)` contains any of `paytm`, `phonepe`, `irctcipay`, `irctcpayments`, `razorpay`, `payu` (whole-URI substring, query included) → `setUserAgentOverride` = Mac Chrome 138 (`Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) … Chrome/138.0.0.0 Safari/537.36`, @112–115) if `WebActivity.S0==1` (DB `QR_PYMT` int @101–104), else Android Chrome 138 (@126–129). No match → `setUserAgentOverride(null)` @87–95 (resets to Gecko/Firefox default). Then `http…`/`file…` → `ALLOW` (@249–258); anything else → external-intent/`browser_fallback_url`/Toast + `DENY`. These are the only 3 `setUserAgentOverride` sites in app code **[observed]**.
- **Permissions** — `Lc85.onContentPermissionRequest` → `GeckoResult.fromValue(2)` (`const/4 v2,2` @1) for every request = `VALUE_DENY` (lib: ALLOW=1, DENY=2, PROMPT=3) — deny-all (geo/camera/mic/notifications) **[observed]**. `setLoginAutofillEnabled(false)` @3299, `setAutomaticFontSizeAdjustment(false)` @3308 (arg `v13=0` @3297–3298). `Lb85.onNewSession` (window.open) creates a session sharing the old settings (incl. current UA override) but re-sets **only** the navigation delegate (@13–48) — progress/prompt/permission delegates are not carried over.
- **Extension install timing = async race, tolerated.** `ensureBuiltIn("resource://android/assets/web_extension/", "booking@quicktatkal")` @3321, chained `.then(xt4 kind=5)` @3327–3332 / `.exceptionally(gv4 kind=11)` @3340–3345 — **not awaited** (no latch/block). Execution continues immediately: `session.open(runtime)` @3352 → `geckoView.setSession` @3359 → (if a Port already exists: `port.setDelegate(i85)`, `L()` @3362–3376) → first `loadUri` @3414–3428. The port arrives later via `xt4.onValue` → `runOnUiThread(h85)` → `setMessageDelegate(e85 session / g85 extension)` → `g85.onConnect`: `Laf3.a = port`, `port.setDelegate(f85)`, `WebActivity.L()` posts the booking bundle → `background.js` INIT handler stores it (`storage.local.set({bookingData})`). login.js compensates by polling storage (§A3/A4). On a warm process the port may pre-exist and `L()` fires synchronously at @3376.
- **HTTP/2/TLS** — zero app-level network settings (see enumeration above); traffic uses GeckoView/NSS defaults (`libxul.so`/`libnss3.so`). No `StorageController`, `GeckoWebExecutor`, proxy, or per-request header APIs are used by app code anywhere **[observed absent]**. Wire JA3/JA4 + H2 SETTINGS remain **[unknown]** (static-only).

### A3. Entry & warm-up sequence

**Gecko (`WebActivity.onCreate`, in execution order) [observed]:**
1. Session settings + `new GeckoSession` → `a1` @3170–3204; delegates `y75` (progress) / `a85` (prompt) / `b85` (navigation) / `c85` (permission) @3224–3261; runtime `Ljz3.a()` → `Z0` @3264.
2. ContentBlocking STRICT + autofill/font flags @3270–3308.
3. `ensureBuiltIn(...).then(...).exceptionally(...)` @3317–3345 (**async, not awaited**).
4. `session.open(Z0)` @3352; `b1.setSession(a1)` @3359.
5. If `Laf3.a()` port non-null: `setDelegate(i85)` + `L()` @3362–3376.
6. **First load** (intent `type` extra, key register `v24`): `type=="New Booking"` (and not Amazon modes `f0/g0`) → `loadUri("https://www.irctc.co.in/eticket/train-search")` @3414; else → `loadUri("https://www.irctc.co.in/nget/train-search")` @3420; Amazon modes → `loadUri("https://www.amazon.in/apay/landing/add-money")` @3428.

**No pre-load cookie/session seeding, no sleeps, no warm-up requests** before `loadUri` in the Gecko path — the only warm-up is runtime creation in `QuickTatkalApp.onCreate` (no network) **[observed]**. **No `Referer` is constructed anywhere** (header maps lack it; the string `referer` in `classes3.dex` is only OkHttp's HPACK table + `mx1` lib) **[observed]**; the initial load carries no referer, later referers are whatever IRCTC sets itself **[inferred]**.

**Waits before the LOGIN modal opens** are all JS-side (native never waits): login.js injects at `document_end` (manifest) → `varInterval` polls `browser.storage.local.get("bookingData")` every **500 ms** (`0x1f4`), giving up after **10 000 ms** (`0x2710`) with `"bookingData not found in storage (timeout)"` → on success: `dismissAlerts()` starts (500 ms interval, §A4), a `MutationObserver` on `body` (childList+subtree) drives `jaiShreeRam()` → `homeScreen` flag when `.h_menu_drop_button` appears → `setTimeout(autofillBeginning, 100 ms)` → `autofillBeginning()`: dismiss `.close-btn`; blur-loop interval **50 ms** (`0x32`); tap `English` button ×2; **unless near tatkal time** (windows 07:59:30–08:30:00, 09:59:20–10:30:00, 10:59:10–11:30:00 — `isNearTatkalTime`) show welcome GIF + `await delay(4000 ms)`; `sendTap` (native synthetic tap) last `.h_menu_drop_button a`; `await delay(500 ms)`; `simpleClick` the nav-bar LOGIN button. Credentials stage fires when `input[formControlName='userid']` appears (+100 ms) → `autofillCredentials()` (unless `manual_login`), which first `await waitTillLoaderVisible()` (50 ms polls while `#preloaderP` visible) **[observed in deobfuscated login.js]**.

**WebView entry contrast [observed]:** `MainActivity` cold-wipes before loading: `clearCache(true)` @2624, `clearHistory()` @2629, `clearFormData()` @2634, `WebStorage.deleteAllData()` @2641, `CookieManager.removeAllCookies(null)+flush()` @2650–2653 (again @2764), then `loadUrl(nget, headerMap)` @2811. `MultipleBookingActivity` (via `k0`, §A5) loads `nget/train-search` @3293/@3304. `MyAccessibilityService`'s own `AdvancedWebView` loads `nget/train-search` @352 with empty persistent map.

### A4. login.js pacing (current shipped `login.js`, deobfuscated)

Stage machine: `bookingStage` INIT → `ENTER_CREDENTIALS` → `JOURNEY` (resets `noOfTries=0`) → `TRAIN_SELECTION` → `PASSENGER_DETAILS` → `AT_REVIEW` → `PAYMENT_SELECTION`, gated by `executedFlags{homeScreen,credentials,loginCaptcha,journey,train,passenger,reviewCaptcha,aadhar,payment,booked}` + a 100 ms `app-booking-confirmation` success watcher. Native port actions handled: `AUTO_BEGIN/AUTO_CRED/AUTO_JOURNEY/AUTO_STN/AUTO_TRAIN(+100 ms)/AUTO_PASS(100 ms poll)/AUTO_EWALLET/AUTO_REVIEW/AUTO_PYMT/AUTO_BOOKED`, `SUBMIT_CAPTCHA`, `TYPE_DONE`, `OTP_RECEIVED`, `SAVE_HTML`, `WEB_LOADED`, `ACCEPT/DECLINE_FARE`, `END_PYMT_WAIT` **[observed]**.

**Login attempts — the exact machinery:**
- `autofillCredentials()`: `sessionStorage.removeItem("isPostPayment")`; wait loader; `sendRealKeys(userid, …, {tap:false, delay:false})`; `await delay(20 ms)`; `sendRealKeys(password, …, {tap:false, delay:false})`; blur; `await delay(50 ms)`. If `.captcha_div` present → interval **200 ms** (`0xc8`) polls for non-empty `.captcha-img[src]` → `autofillLoginCaptcha()` (sets `capStartTime=now` "TMDR CAP START TIME"; `data:` URL + `allow_captcha_autofill` → native `CAPTCHA` solve message; `nget` URL → click `.glyphicon-repeat` refresh). Else (no captcha div): `await delay(100 ms)` + click login button.
- **`sendRealKeys` (the live one) is instant fill**: focus + `value=` + `input`/`change`/`blur` events — its options object is **ignored**. The `{delay:true, ms:150}` passed by `submitCaptcha` (0x96) is vestigial on this path **[observed]**. Real per-key typing exists in sibling functions (`sendRealKeys1`/`sendKeys`/`sendOTPKeys` → native `SEND_REAL_KEYS` → `WebActivity.C(...)` per-char `Handler.postDelayed`: **100 + random·80 ms** per char, or flat **70 ms** when the delay flag/`V1` is set — `C()` @160–185, double literal 80.0 @164) but the login/captcha path does **not** use it (only Aadhar OTP via `sendOTPKeys {delay:false, ms:200}` and fallbacks inside `sendKeys` do). `simulateHumanInput` (per-char random 8–10 ms) and `humanType` (30 ms) are defined but uncalled on the login path; `simulateClick` defaults: mousedown, random **30–90 ms**, mouseup, random **30–90 ms**, click.
- **`submitCaptcha(type=1)` pacing (TMDR gate):** constants `_0x34dfa8=1000` (`0x3e8`), `_0x3398d0=500` (`0x1f4`). Elapsed since `capStartTime`: if `<1000` wait `max(1000−elapsed, 500)`; else wait `500`. Then native `sendTap` on last `.train_Search` button (or Enter key if `usingKeyboard`).
- **Retry count = 2 login submissions:** `if (noOfTries==2) { log "Captcha max retries reached"; return; }` checked *before* increment; each submit does `noOfTries++` and logs `"Submitting login captcha: "+noOfTries` (prints 1, then 2; third attempt is refused). `noOfTries` resets to 0 on JOURNEY entry.
- **Retries are in-page; the page is never reloaded** (`location.reload` absent from login.js; only `location.href/origin` reads): (i) resubmit loop `while (!MY ACCOUNT && !isLoaderPresent() && captcha.value != '') { await delay(500); sendTap(login btn) }`; (ii) invalid-captcha watcher interval **200 ms**: if `.loginError` contains `"invalid user"` or `"attempts remaining"` → **stop entirely** (return, wrong credentials); else if not logged in → `getCaptchaSolveJS()` re-solves a fresh captcha in-page. Booking-captcha branch mirrors this (same 1000/500 TMDR; watcher success = `.bank-type.length>1`; toast+fresh-captcha → dismiss toast, re-solve in-page).
- **Toast errors** (`dismissAlerts`, interval **500 ms**): first line of `p-toastitem` → `print()` to native, click its close link, `hideLoader()`, `errorOccured=true`, native `LOG_ERROR {error, stage}`. If (and only if) on the passenger page + `bookingObj.auto_retry` + not already retrying: `retryInterval` every **1600 ms** (`0x640`): scroll-to-bottom, `await delay(100)`, native `sendTap` continue button `[1]` — in-page retry-click loop, cleared on reaching the review page (stop-button removed) or via the injected stop-refresh button. Also in the same 500 ms loop: `p-confirmdialog` YES/OK clicks, `[role=dialog]` "Startup alert found" OK click (unless text contains `no berth`), `last_txn_header` button[1], `English` tap.
- **Absent phrases (bounded negative) [observed]:** `"Opening IRCTC Login…"` — 0 hits in login.js's decoded 647-string table, in `backup/login.js`/`old_login.js` (plaintext grep), in all extension JS, and in all three dex string pools. `ERR_HTTP_RESPONSE_CODE_FAILURE`, `Access Denied`, `edgesuite` — likewise 0 hits everywhere. The only HTTP-status handling in login.js is `grabImgBytes()`: `fetch(captchaImgSrc + (_=<now>), {credentials:'include', cache:'no-store'})`, logs/throws `"HTTP "+status`, caught as `"captcha exception …"` — a solver-image fetch, not page/403 handling. (The phrase `"Opening IRCTC Login"` exists only in QuickBooking-side scratch files under the tmp dir, not in shipped target assets — do not mistake it for target evidence.)

**Other stage constants [observed]:** journey station fill: `' ⌫'` + `await delay(425)` (from) / `delay(500)` (to) then `clickStnItem`; calendar month-name poll 100 ms; passenger submit TMDR: target 4000 ms total, minimum 2000 ms dwell before submit (`wait = max(2000−elapsed, 100)`, else 100 ms), then `delay(500)` + blur; payment: bank-row click at **+200 ms**, submit at **+950 ms** (`0x3b6`, "PYMT SUBMIT"); Aadhar OTP: native keys (`ms:200, delay:false`), 200 ms poll, **+400 ms** edge-tap (x:50,y:10) submit, 100 ms resubmit loop; availability refresh (`startRefreshing`, recursive): `delay(200)` after loader clears, test mode (`isTestingAutoRefresh`) stops after `testRefreshCount>=7`; `setTimer` tatkal windows: refresh armed for (startHour−1):59:(`refresh_sec+56`) with startHour 8 (general), 10 (TQ/PT; 11 for 2S/FC/SL), capped to a 360 000 ms (0x57e40) horizon. Global `delay()` argument inventory in login.js: 20×9, 50×13, 100×43, 200×14, 250×2, 400×2, 425×1, 500×17, 600×1, 950×2, 4000×1.

### A5. X-Requested-With — exact carriers, and the MainActivity `S1` verdict

Mechanism is `AdvancedWebView.I` (persistent `HashMap` field), merged **only** at `loadUrl` time **[observed]**: `loadUrl(String)` — if `I.size()>0` → `super.loadUrl(url, I)`, else plain `super.loadUrl(url)` (@0–22). `loadUrl(String,Map)` — if caller map null use `I`; else `callerMap.putAll(I)` (**I wins on key conflict**, @17–18) then `super.loadUrl(url, map)` (@23). There is **no interceptor**: `AdvancedWebView` overrides no `shouldInterceptRequest`; `Ll6.shouldInterceptRequest` is only the kind-4 PNR domain block (no header edits); 0 refs to `setRequestedWithHeaderOriginAllowList`/`ServiceWorkerController` in app code. So any header in `I` rides **exactly one main-frame `loadUrl` request** — later in-page navigations/subresources do not carry `additionalHttpHeaders` (platform semantics) **[inferred]**.

Writers of `I` (field-xref: only two) **[observed]**:
- `LegalActivity.onCreate` @436–445: `a0.I.put("X-Requested-With", "")`, then `a0.loadUrl(String)` @479 → the `""` value rides that Legal main-frame load.
- `MultipleBookingActivity.k0` @25–34: `view.I.put("X-Requested-With", "")` (called from `onCreate` @3232/@3243), then `loadUrl("https://www.irctc.co.in/nget/train-search")` @3293/@3304 → `""` rides the MultipleBooking entry load.

**MainActivity `S1` verdict: write-only dead map [observed].** `S1` has exactly two references in the scan: allocation in `<init>` @173 and `S1.put("X-Requested-With", "com.android.chrome")` @2695–2701. It is **not** consumed by the initial load (fresh map @2767 without XRW), not by the `z()` `javascript:` loads @167/@261/@306 (MainActivity's `I` is empty → plain `loadUrl`), and not by the options-menu reload @114. Bounded negative: a read hidden after a packed-switch payload in some other method cannot be 100% excluded, but both known sites are in fully-scanned regions. BookingActivity likewise leaves `I` empty and its explicit map has no XRW → platform-default XRW (package name) on its entry load **[inferred]**. Gecko path: no XRW — `background.js` `pickUA()` is fully commented out (returns `undefined`, listener no-ops) and its `HEADER_MAP` (Chrome-138 UA + `Sec-Ch-Ua` 139 set) is defined but never referenced **[observed verbatim]**.

### A6. What QuickBooking should still adopt (prioritized)

**Adopt (compatible with keeping Android WebView + SCVH):**
1. **Deliberate XRW per entry load.** The target's `S1=com.android.chrome` is dead code — do not copy it; its `""`-blanking in Legal/Multiple is the live pattern. Decide QB's entry-load XRW explicitly (blank or Chrome value) via the `loadUrl(url,map)` map, knowing it affects only that main-frame request.
2. **Unify the UA version triad.** Target mismatches (settings UA 138 / Sec-Ch-Ua 139 / header UA 139 in MainActivity; 138 / 120+`?0` / JS-brands 125 in BookingActivity) are sensor-visible inconsistencies — pick one Chrome major and align settings UA + `Sec-CH-UA*` + JS `userAgentData` (including `platform`). Do not copy BookingActivity's 120/`?0` values.
3. **Entry hygiene:** cold wipe (cache/history/form-data/WebStorage/cookies) immediately before the WebView entry load (MainActivity sequence) — scoped to pre-first-load only, so SCVH session persistence after entry is unaffected.
4. **Login pacing constants (engine-agnostic, port freely):** captcha TMDR ≥1000 ms dwell with 500 ms floor before submit; **max 2** login-captcha submissions then stop; `.loginError` containing `invalid user`/`attempts remaining` → hard stop; toast → `LOG_ERROR`-style reporting + optional in-page retry-click loop at 1600 ms (never reload); passenger submit ≥2000 ms dwell; 100–500 ms poll intervals; optional 4000 ms off-peak settle before opening the login modal.
5. **Typing model:** target's live login typing is instant JS value-set (+input/change/blur); its `ms:150` per-char intent is dead on that path (native per-char 100+rand·80 ms typing exists only for OTP/fallbacks). Match QB's automation to whichever model it actually exercises — don't copy the vestigial option.

**Contradicts keeping Android WebView + SCVH (adopting = engine change) — flag:**
6. GeckoView per-navigation UA override (Firefox on IRCTC / Chrome-138 on payment hosts), `ContentBlocking` STRICT (766/2), deny-all permission delegate, and the `ensureBuiltIn` extension + native Port architecture (storage-mediated booking bundle, `document_end` content-script stage machine, native synthetic taps/keys via `SEND_TAP`/`SEND_REAL_KEYS`) have **no WebView/SCVH equivalent**: SCVH offers no per-navigation UA override, no extension content-script injection, and no native-message channel. Porting the *behavior* means re-implementing the glue in SCVH-injected JS — feasible, but it is a rewrite, not a copy, and synthetic-event `isTrusted` semantics will differ.

**Explicitly not present to copy:** any 403/`Access Denied` detection or recovery, any `Opening IRCTC Login (n/3)` retry banner, any referer construction, any TLS/H2 customization.

### A7. Residual unknowns
1. Exact runtime default of Gecko `CookieBehavior` (never set by app; lib constant `ACCEPT_ALL=0` exists).
2. `WebActivity.C()` per-tag branch targets are partially junk-obscured; the delay formula (100+rand·80, or 70 ms under the delay flag) is **[observed]**, per-tag device-id selection is not fully resolved.
3. Possible `S1` read hidden after a packed-switch payload (bounded negative, §A5).
4. `assets/web_extension/backup/login.js` (127 157 B, differs from live `login.js`) was plaintext-grepped (no marker phrases) but not deobfuscated; it is not in the manifest (dead asset, like `old_login.js`).
5. Wire-level JA3/JA4, HTTP/2 SETTINGS, header order/casing — impossible from static analysis; nothing in the app customizes them.
