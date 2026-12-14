# QuickBooking release rules (R8/proguard)

# Keep JS bridge methods used by WebView evaluateJavascript/addJavascriptInterface.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class * {
    void on*(...);
}
-keep class com.quickbooking.app.ui.webview.** { *; }

# Gson DTOs / enums serialized via reflection (profiles, IRCTC IDs, payment/report models).
-keep class com.quickbooking.app.data.model.** { *; }
-keep class com.quickbooking.app.data.local.IrctcIdentity { *; }
-keepclassmembers class com.quickbooking.app.data.model.PaymentDetails { <fields>; }
-keepclassmembers class com.quickbooking.app.data.model.PaymentDetails { *; }
-keepclassmembers enum * { *; }
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod

# Feature-suite stores/workers: data.local holds Gson TypeToken stores
# (profiles, master passengers, PNR records, pinned seat drops) and the
# pure-JVM BackupCodec envelope type; com.quickbooking.app.work holds
# WorkManager workers instantiated by the framework. Biometric and
# WorkManager consumer rules ship with their libraries (no extra
# -dontwarn needed; org.conscrypt is already covered below).
-keep class com.quickbooking.app.data.local.** { *; }
-keep class com.quickbooking.app.work.** { *; }

# WebView payload DTOs serialized to JSON via Gson for evaluateJavascript.
# Already covered by the ui.webview.** keep above; listed explicitly so
# the new END fields (dryRun/preWarmLogin/backup*/fallbackAutoSwitch)
# are never stripped or renamed independently of that wildcard keep.
-keep class com.quickbooking.app.ui.webview.WebBookingPayload { *; }
-keep class com.quickbooking.app.ui.webview.PayloadPassenger { *; }

# PNR status DTO parsed from IRCTC responses (defensive: if it lives in
# data.model it is already kept by the data.model.** rule above).
-keep class com.quickbooking.app.data.remote.PnrStatusInfo { *; }

# Preserve line numbers for crash traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Optional/unused platform classes.
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# --- 4-Slot feature (ui.slots, fingerprint/proxy/WebKit) ---
# Slot activities run in isolated :slot1..:slot4 processes hosting the
# Compose booking UI. Manifest activities are also kept by the aapt-generated
# R8 rules, but list them explicitly so a slot process can never lose its
# entry activity to shrinking/renaming.
-keep class com.quickbooking.app.ui.slots.** { *; }
-keep class com.quickbooking.app.ui.slots.BookingSlot1Activity { *; }
-keep class com.quickbooking.app.ui.slots.BookingSlot2Activity { *; }
-keep class com.quickbooking.app.ui.slots.BookingSlot3Activity { *; }
-keep class com.quickbooking.app.ui.slots.BookingSlot4Activity { *; }

# Slot/device models are Gson-serialized (FingerprintScript profile map,
# persisted SlotConfig) and read via fields/reflection. The data.model.**
# keep above already covers them; these explicit keeps are belt-and-braces
# so their field names can never be stripped independently of that wildcard.
-keep class com.quickbooking.app.data.model.SlotConfig { *; }
-keep class com.quickbooking.app.data.model.ProxyConfig { *; }
-keep class com.quickbooking.app.data.model.DeviceProfile { *; }
-keep class com.quickbooking.app.data.model.DeviceProfileGenerator { *; }
-keep class com.quickbooking.app.data.model.SlotProcess { *; }

# Document-start fingerprint shim: a Kotlin object building JS via Gson.
# Its WebView payload/bridge types are already kept via ui.webview.** above;
# list the shim explicitly so it is never stripped independently of that rule.
-keep class com.quickbooking.app.ui.webview.FingerprintScript { *; }

# AndroidX WebKit: per-slot proxy (ProxyController) and document-start /
# WebView feature APIs. The library ships consumer keep rules, so keep only
# the entry points this app touches instead of -keep class androidx.webkit.**
# (which would defeat shrinking of the whole library). Members-only keep for
# reachable WebKit classes preserves reflective/service entry points without
# retaining otherwise-unreachable classes.
-keep class androidx.webkit.ProxyController { *; }
-keep class androidx.webkit.ProxyConfig { *; }
-keep class androidx.webkit.WebViewCompat { *; }
-keep class androidx.webkit.WebViewFeature { *; }
-keepclassmembers class androidx.webkit.** { *; }

# --- Bug-sweep proxy-block hardening (ProxyBlockDetector / IrctcProxyValidator) ---
# Both singletons are already covered by the ui.webview.** and ui.slots.**
# wildcard keeps above (BookingViewModel.proxyBlocked likewise via
# ui.webview.**); listed explicitly, in the same belt-and-braces style as
# FingerprintScript above, so the new block-detection entry points — and
# IrctcProxyValidator's nested result DTO — can never be stripped or
# renamed independently of those wildcards.
-keep class com.quickbooking.app.ui.webview.ProxyBlockDetector { *; }
-keep class com.quickbooking.app.ui.slots.IrctcProxyValidator { *; }
-keep class com.quickbooking.app.ui.slots.IrctcProxyValidator$IrctcCheck { *; }

# --- 2x2 Multi-Slot Grid (MultiSlotGridActivity / SlotPreviewCapture / QR detector) ---
# The grid activity, its ViewModel/screen classes, and SlotPreviewCapture
# live under ui.slots.** and are already kept by the wildcard keep above;
# listed explicitly (same belt-and-braces style as the slot activities and
# FingerprintScript) so the grid entry activity and the preview capture can
# never be stripped or renamed independently of that wildcard. The QR
# detector script holder is likewise already covered by ui.webview.**;
# listed explicitly so its SNIPPET entry point is never stripped on its own.
-keep class com.quickbooking.app.ui.slots.MultiSlotGridActivity { *; }
-keep class com.quickbooking.app.ui.slots.SlotPreviewCapture { *; }
-keep class com.quickbooking.app.ui.webview.QrDetectorScript { *; }

# --- VirtualDisplay live engine (OffscreenWebViewEngine) ---
# The engine (VirtualDisplay/ImageReader/Presentation hosting of a slot
# WebView) lives under ui.slots.** and is already kept by the wildcard keep
# above; listed explicitly (same belt-and-braces style as the slot
# activities above) so it can never be stripped or renamed independently of
# that wildcard. The $** rule covers any inner listener classes (e.g. an
# ImageReader.OnImageAvailableListener or display listener registered while
# offscreen) whether they land as named inners or anonymous classes; it is
# a no-op pattern if the engine ends up with no inner classes. No separate
# rule is needed for SlotPreviewCapture's purgePreview/encodeBitmapIfChanged
# members: the explicit { *; } keep directly above already retains every
# member of that object.
-keep class com.quickbooking.app.ui.slots.OffscreenWebViewEngine { *; }
-keep class com.quickbooking.app.ui.slots.OffscreenWebViewEngine$** { *; }

# --- SurfaceControlViewHost live surface engine (API 30+) ---
# SurfaceControlViewHost, SurfacePackage and the cross-surface IPC binder
# must be preserved so the 2x2 grid can bind each quadrant SurfaceView to a
# slot process's live WebView surface. Keep the service, engine, client and
# AIDL binder interface intact under R8 shrinking/obfuscation.
-keep class com.quickbooking.app.ui.slots.SlotSurfaceService { *; }
-keep class com.quickbooking.app.ui.slots.SlotSurfaceService$** { *; }
-keep class com.quickbooking.app.ui.slots.SurfaceControlViewHostEngine { *; }
-keep class com.quickbooking.app.ui.slots.SurfaceControlViewHostEngine$** { *; }
-keep class com.quickbooking.app.ui.slots.SlotSurfaceClient { *; }
-keep class com.quickbooking.app.ui.slots.SlotSurfaceClient$** { *; }
-keep class com.quickbooking.app.ui.slots.ISlotSurfaceService { *; }
-keep class com.quickbooking.app.ui.slots.ISlotSurfaceService$** { *; }
-keep class com.quickbooking.app.ui.slots.SlotSurfaceStub { *; }
-keep class com.quickbooking.app.ui.slots.SlotSurfaceProxy { *; }
-keep class com.quickbooking.app.ui.slots.SlotSurfaceInterface { *; }
-keep class com.quickbooking.app.ui.slots.SlotSurfaceRegistry { *; }
-keep class android.view.SurfaceControlViewHost { *; }
-keep class android.view.SurfaceControlViewHost$SurfacePackage { *; }
-keepclassmembers class android.view.SurfaceView {
    void setChildSurfacePackage(android.view.SurfaceControlViewHost$SurfacePackage);
}
