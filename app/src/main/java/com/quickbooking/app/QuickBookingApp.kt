package com.quickbooking.app

import android.app.Application
import android.os.Build
import android.webkit.WebView
import com.quickbooking.app.data.model.SlotProcess
import com.quickbooking.app.ui.theme.LayoutPrefs
import com.quickbooking.app.ui.theme.ThemePrefs
import java.io.File

class QuickBookingApp : Application() {
    lateinit var container: AppContainer
        private set

    companion object {
        /** True when this (:slotN) process could not apply its WebView data
         *  directory suffix. Slot activities fail closed (blocked screen)
         *  instead of booking into the shared default Chromium profile,
         *  where concurrent processes would corrupt each other's cookies. */
        @Volatile
        var slotIsolationFailed: Boolean = false
            private set
    }

    override fun onCreate() {
        super.onCreate()
        // Multi-process isolation: slot processes (:slot1..:slot4) must call
        // setDataDirectorySuffix before ANY WebView is created in that process,
        // so it runs before AppContainer init (whose warmup can touch WebView
        // indirectly via stores) and before any Activity. Main process gets a
        // null suffix and is untouched.
        applySlotWebViewSuffix()
        // Slot processes: raise foreground priority IMMEDIATELY at process
        // birth. With per-slot task affinities, a slot activity launched
        // behind the grid can otherwise be frozen by ColorOS before its
        // onCreate (and its own service start) ever runs.
        if (SlotProcess.slotForProcessName(currentProcessName()) != null) {
            com.quickbooking.app.ui.slots.MultiSlotServiceManager.start(this)
        }
        ThemePrefs.initFromPrefs(this)
        LayoutPrefs.initFromPrefs(this)
        container = AppContainer(this)
    }

    private fun applySlotWebViewSuffix() {
        val procName = currentProcessName()
        val suffix = SlotProcess.suffixForProcessName(procName)
        if (suffix == null) {
            // Unparseable process name inside a slot process: fail closed
            // (previously silent fall-through into the shared profile).
            if (SlotProcess.slotForProcessName(procName) != null) {
                slotIsolationFailed = true
                android.util.Log.e("QBApp", "QBNetDiag event=suffix_unresolved slotProc=1 cat=C")
            }
            return
        }
        runCatching { WebView.setDataDirectorySuffix(suffix) }
            .onFailure {
                slotIsolationFailed = true
                android.util.Log.e(
                    "QBApp", "FAILED to apply WebView data suffix $suffix — " +
                        "slot isolation at risk (failing closed)", it
                )
            }
    }

    private fun currentProcessName(): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching { Application.getProcessName() }.getOrNull()
        }
        return runCatching {
            val raw = File("/proc/self/cmdline").readBytes()
            String(raw, Charsets.UTF_8).substringBefore('\u0000').trim().ifBlank { null }
        }.getOrNull()
    }
}
