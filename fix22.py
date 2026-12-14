import pathlib, sys

def edit(path, pairs):
    p = pathlib.Path(path); s = p.read_text()
    for old, new, name in pairs:
        c = s.count(old)
        if c != 1:
            print(f"FAIL {name} count={c} in {path}"); sys.exit(1)
        s = s.replace(old, new, 1); print("OK", name)
    p.write_text(s)

# --- Manifest: FGS permission + service ---
edit("app/src/main/AndroidManifest.xml", [
    ("""    <uses-permission android:name="android.permission.USE_BIOMETRIC" />""",
     """    <uses-permission android:name="android.permission.USE_BIOMETRIC" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />""", "manifest-fgs-perms"),
    ("""    </application>""",
     """        <service
            android:name=".ui.slots.MultiSlotActiveService"
            android:exported="false"
            android:foregroundServiceType="dataSync" />
    </application>""", "manifest-service"),
])

# --- IrctcProxyValidator: shouldDropProxy pure decision ---
edit("app/src/main/java/com/quickbooking/app/ui/slots/IrctcProxyValidator.kt", [
    ("""    fun isBlockedBody(body: String?): Boolean = ProxyBlockDetector.isBlockBodyText(body)""",
     """    fun isBlockedBody(body: String?): Boolean = ProxyBlockDetector.isBlockBodyText(body)

    /** Dead/unreachable/Akamai-blocked checks drop the proxy (fail fast to direct). */
    fun shouldDropProxy(check: IrctcCheck?): Boolean = check == null || !check.ok""", "validator-drop"),
])

# --- SlotActivities: service lifecycle + reachability gate ---
A = "app/src/main/java/com/quickbooking/app/ui/slots/SlotActivities.kt"
edit(A, [
    ("""    proxyErrorState.value = initProxy(cfg.proxy)""",
     """    proxyErrorState.value = initProxy(resolveUsableProxy(cfg))""", "act-resolve-1"),
])
p = pathlib.Path(A); s = p.read_text()
assert s.count("proxyErrorState.value = initProxy(cfg.proxy)") == 1
s = s.replace("proxyErrorState.value = initProxy(cfg.proxy)",
              "proxyErrorState.value = initProxy(resolveUsableProxy(cfg))", 1)
p.write_text(s); print("OK act-resolve-2")

edit(A, [
    ("""        container = (applicationContext as QuickBookingApp).container""",
     """        container = (applicationContext as QuickBookingApp).container
        // Keep this slot process unthrottled while backgrounded.
        MultiSlotServiceManager.start(this)""", "act-service-start"),
    ("""    override fun onDestroy() {
        runCatching { socksBridge?.close() }""",
     """    override fun onDestroy() {
        MultiSlotServiceManager.stop(this)
        runCatching { socksBridge?.close() }""", "act-service-stop"),
    ("""    private fun initProxy(proxy: ProxyConfig): String? {""",
     """    /**
     * Fast proxy reachability gate (5s, IRCTC-aware) run before routing:
     * a dead/Akamai-blocked proxy is cleared from the saved config and the
     * slot proceeds DIRECT instead of stalling ~30-60s on doomed loads.
     * Unconfigured proxies pass straight through with no check cost.
     */
    private suspend fun resolveUsableProxy(cfg: com.quickbooking.app.data.model.SlotConfig): ProxyConfig {
        val proxy = cfg.proxy
        if (!proxy.isConfigured()) return proxy
        val check = withContext(Dispatchers.IO) {
            runCatching { IrctcProxyValidator.check(proxy, timeoutMs = 5000L) }.getOrNull()
        }
        if (IrctcProxyValidator.shouldDropProxy(check)) {
            container.slotConfigs.save(cfg.copy(proxy = ProxyConfig()))
            return ProxyConfig()
        }
        return proxy
    }

    private fun initProxy(proxy: ProxyConfig): String? {""", "act-resolve-helper"),
])

# --- Screen: ON_PAUSE keep timers alive for background slots ---
edit("app/src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt", [
    ("""        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                manager.onHostResumed()
            }
        }""",
     """        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                manager.onHostResumed()
            }
            if (event == Lifecycle.Event.ON_PAUSE && slotIndex in 1..4) {
                // Background slot: keep JS timers/automation ticking while
                // another slot is in the foreground (counteracts Chromium
                // background throttling of this WebView).
                manager.keepWebViewAliveForPayment()
            }
        }""", "screen-onpause-keepalive"),
])

# --- Dialog: Clear All Proxies (All Direct) pill ---
T = "app/src/main/java/com/quickbooking/app/ui/slots/SlotSettingsScreen.kt"
edit(T, [
    ("""    var launching by remember { mutableStateOf(false) }""",
     """    var launching by remember { mutableStateOf(false) }
    var proxiesCleared by remember { mutableStateOf(false) }""", "dialog-state"),
])
p = pathlib.Path(T); s = p.read_text()
anchor = """                }
            }
        },
        confirmButton = {"""
assert s.count(anchor) == 1, s.count(anchor)
insert = """                }
                GlassPillButton(
                    text = "Clear All Proxies (All Direct)",
                    enabled = !launching,
                    onClick = {
                        scope.launch {
                            for (slot in 1..4) {
                                val cur = store.cached(slot)
                                if (cur.proxy.isConfigured()) {
                                    store.save(cur.copy(proxy = ProxyConfig()))
                                }
                            }
                            proxiesCleared = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (proxiesCleared) {
                    Text(
                        text = "All slots set to Direct (no proxy)",
                        color = Glass.Emerald,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {"""
s = s.replace(anchor, insert, 1)
p.write_text(s); print("OK dialog-clear-all")
print("ALL OK")
