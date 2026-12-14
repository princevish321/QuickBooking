package com.quickbooking.app.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists the user's [ThemeMode] choice in SharedPreferences ("qb_theme",
 * key "mode"). Defaults to [ThemeMode.SYSTEM] when nothing was saved yet or
 * the stored value is unrecognised.
 *
 * [modeFlow] is the process-wide shared state: every header/theme consumer
 * collects it (after [initFromPrefs]) and [save] updates it, so a toggle
 * anywhere recomposes all readers with the new mode.
 */
object ThemePrefs {
    private const val PREFS_NAME = "qb_theme"
    private const val KEY_MODE = "mode"

    private val _modeFlow = MutableStateFlow(ThemeMode.SYSTEM)

    val modeFlow: StateFlow<ThemeMode> = _modeFlow.asStateFlow()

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

    fun load(context: Context): ThemeMode {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODE, null)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun save(context: Context, mode: ThemeMode) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .commit()
        _modeFlow.value = mode
    }
}
