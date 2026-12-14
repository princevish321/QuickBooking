package com.quickbooking.app.ui.slots

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists the slot-label mode ("qb_slot_label", key "mode"). Defaults to
 * [SlotLabelMode.ID_LABEL] (bound IRCTC User ID shown instead of T1/T2)
 * when nothing was saved yet or the stored value is unrecognised.
 *
 * Same load-once + shared-StateFlow pattern as [com.quickbooking.app.ui.theme.ThemePrefs]:
 * every surface collects [modeFlow] (after [initFromPrefs]) and [save]
 * updates it, so the toggle recomposes all readers in this process.
 * Secondary processes (slot activities) re-read via [refreshFromPrefs] on
 * resume so a toggle made in the main process shows up on expand.
 */
object SlotLabelPrefs {
    private const val PREFS_NAME = "qb_slot_label"
    private const val KEY_MODE = "mode"

    private val _modeFlow = MutableStateFlow(SlotLabelMode.ID_LABEL)

    val modeFlow: StateFlow<SlotLabelMode> = _modeFlow.asStateFlow()

    @Volatile
    private var initialized = false

    /** Load-once: seed [modeFlow] from prefs on first call; no-op afterwards. */
    fun initFromPrefs(context: Context) {
        synchronized(this) {
            if (initialized) return
            initialized = true
            _modeFlow.value = load(context)
        }
    }

    /**
     * Unconditional re-read — used by slot processes on resume so a toggle
     * saved by the main process (grid header) is picked up on expand.
     */
    fun refreshFromPrefs(context: Context) {
        synchronized(this) {
            initialized = true
            _modeFlow.value = load(context)
        }
    }

    fun load(context: Context): SlotLabelMode {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODE, null)
        return SlotLabelMode.entries.firstOrNull { it.name == raw }
            ?: SlotLabelMode.ID_LABEL
    }

    fun save(context: Context, mode: SlotLabelMode) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .commit()
        _modeFlow.value = mode
    }
}
