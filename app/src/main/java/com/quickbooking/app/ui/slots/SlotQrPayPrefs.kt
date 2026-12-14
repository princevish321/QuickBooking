package com.quickbooking.app.ui.slots

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Per-slot 1-tap "QR Pay" arming (slots 1..4), persisted in
 * SharedPreferences "qb_slot_qrpay" (keys "slot_1".."slot_4", default on).
 *
 * Same load-once + shared-StateFlow pattern as [SlotLabelPrefs]: every
 * surface collects [slotsFlow] (after [initFromPrefs]) and [set] updates it,
 * so grid tiles / the expanded HUD recompose in this process. Because
 * SharedPreferences caches are per-process, [set] ALSO writes the
 * authoritative cross-process file `slot_qrpay_<n>.txt` ("1"/"0") in the
 * shared files dir, which the slot process reads when seeding its
 * ViewModel and which the grid "slot_cmd_<n>.txt" poller refreshes live.
 */
object SlotQrPayPrefs {
    private const val PREFS_NAME = "qb_slot_qrpay"

    private val _slotsFlow = MutableStateFlow<Map<Int, Boolean>>(emptyMap())

    val slotsFlow: StateFlow<Map<Int, Boolean>> = _slotsFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun initFromPrefs(context: Context) {
        synchronized(this) {
            if (initialized) return
            initialized = true
            _slotsFlow.value = load(context)
        }
    }

    /** Unconditional re-read — slot processes call this on resume. */
    fun refreshFromPrefs(context: Context) {
        synchronized(this) {
            initialized = true
            _slotsFlow.value = load(context)
        }
    }

    fun load(context: Context): Map<Int, Boolean> {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return (1..4).associateWith { slot -> prefs.getBoolean(keyOf(slot), true) }
    }

    fun isOn(slot: Int): Boolean = _slotsFlow.value[slot] == true

    fun set(context: Context, slot: Int, on: Boolean) {
        if (slot !in 1..4) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(keyOf(slot), on)
            .commit()
        _slotsFlow.value = _slotsFlow.value + (slot to on)
        writeSlotFile(context, slot, on)
    }

    fun fileFor(context: Context, slot: Int): File =
        File(context.applicationContext.filesDir, "slot_qrpay_$slot.txt")

    fun writeSlotFile(context: Context, slot: Int, on: Boolean) {
        if (slot !in 1..4) return
        runCatching { fileFor(context, slot).writeText(if (on) "1" else "0") }
    }

    /** Fresh cross-process read (never the cached prefs): null = no file. */
    fun readSlotFile(context: Context, slot: Int): Boolean? {
        if (slot !in 1..4) return null
        val file = fileFor(context, slot)
        if (!file.exists()) return null
        return runCatching { file.readText().trim() == "1" }.getOrNull()
    }

    private fun keyOf(slot: Int): String = "slot_$slot"
}
