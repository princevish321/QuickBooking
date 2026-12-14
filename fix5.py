import pathlib, sys

def edit(path, pairs):
    p = pathlib.Path(path); s = p.read_text()
    for old, new, name in pairs:
        c = s.count(old)
        if c != 1:
            print(f"FAIL {name} count={c} in {path}"); sys.exit(1)
        s = s.replace(old, new, 1); print("OK", name)
    p.write_text(s)

# --- SlotSettingsScreen: param + restart card + overview wiring ---
edit("app/src/main/java/com/quickbooking/app/ui/slots/SlotSettingsScreen.kt", [
    ("""fun SlotSettingsScreen(
    store: SlotConfigStore,
    slot: Int,
    onBack: () -> Unit
) {""",
     """fun SlotSettingsScreen(
    store: SlotConfigStore,
    slot: Int,
    onBack: () -> Unit,
    onRestartSlot: () -> Unit = {}
) {""", "settings-param"),

    ("""                item(key = "spacer") { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}""",
     """                item(key = "restart") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        GlassSectionHeader(
                            title = "Apply Changes",
                            subtitle = "Proxy / device changes apply on the next slot launch"
                        )
                        Text(
                            text = "Tap below to save the proxy settings above and " +
                                "restart this slot immediately. The live booking " +
                                "session is NOT reloaded unless you tap this.",
                            color = Glass.TextSecondary,
                            fontSize = 12.sp
                        )
                        GlassPillButton(
                            text = "Apply & Restart Slot",
                            primary = true,
                            onClick = {
                                if (proxyError != null) {
                                    proxySaveMessage = proxyError
                                } else {
                                    scope.launch {
                                        store.save(cfg.copy(proxy = builtProxy))
                                        onRestartSlot()
                                    }
                                }
                            }
                        )
                    }
                }

                item(key = "spacer") { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }
    }
}""", "restart-card"),
])

# Overview: pass onRestartSlot that (re)opens the slot activity
p = pathlib.Path("app/src/main/java/com/quickbooking/app/ui/slots/SlotSettingsScreen.kt"); s = p.read_text()
old = """        SlotSettingsScreen(
            store = store,
            slot = settingsSlot,
            onBack = { selectedSlot = null }
        )"""
assert s.count(old) == 1, s.count(old)
new = """        val overviewContext = LocalContext.current
        SlotSettingsScreen(
            store = store,
            slot = settingsSlot,
            onBack = { selectedSlot = null },
            onRestartSlot = {
                val restartCfg = store.cached(settingsSlot)
                overviewContext.startActivity(
                    SlotLaunch.intent(
                        overviewContext,
                        settingsSlot,
                        restartCfg.formId,
                        restartCfg.formName
                    )
                )
            }
        )"""
s = s.replace(old, new, 1)
p.write_text(s); print("OK overview-restart")

# --- BookingWebViewScreen overlay: restart semantics ---
edit("app/src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt", [
    ("""                SlotSettingsScreen(
                    store = container.slotConfigs,
                    slot = settingsSlot,
                    onBack = { showSettingsFor = null }
                )""",
     """                SlotSettingsScreen(
                    store = container.slotConfigs,
                    slot = settingsSlot,
                    onBack = { showSettingsFor = null },
                    onRestartSlot = {
                        val restartCfg = container.slotConfigs.cached(settingsSlot)
                        val restartIntent = SlotLaunch.intent(
                            context,
                            settingsSlot,
                            restartCfg.formId,
                            restartCfg.formName
                        )
                        val hostActivity = context as? android.app.Activity
                        if (settingsSlot == slotIndex && hostActivity != null) {
                            // Same slot: finish first, then relaunch, so singleTask
                            // delivers a fresh onCreate (new proxy/device applied)
                            // instead of reusing this instance via onNewIntent.
                            hostActivity.finish()
                            hostActivity.startActivity(restartIntent)
                        } else {
                            context.startActivity(restartIntent)
                        }
                    }
                )""", "screen-restart"),
])
# import SlotLaunch if missing
p = pathlib.Path("app/src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"); s = p.read_text()
if "import com.quickbooking.app.ui.slots.SlotLaunch" not in s:
    anchor = "import com.quickbooking.app.ui.slots."
    idx = s.find(anchor)
    assert idx > 0, "no slots import anchor"
    line_end = s.find("\n", idx)
    s = s[:line_end+1] + "import com.quickbooking.app.ui.slots.SlotLaunch\n" + s[line_end+1:]
    p.write_text(s); print("OK import SlotLaunch")
else:
    print("OK import exists")
print("ALL OK")
