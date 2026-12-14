package com.quickbooking.app.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists the user's [LayoutStyle] choice in SharedPreferences ("qb_layout",
 * key "layout_style"). Defaults to [LayoutStyle.AURORA_GLASS] when nothing
 * was saved yet or the stored value is unrecognised.
 *
 * [layoutFlow] is the process-wide shared state: every layout consumer
 * collects it (after [initFromPrefs]) and [save] updates it, so a change
 * anywhere recomposes all readers with the new layout.
 */
object LayoutPrefs {
    private const val PREFS_NAME = "qb_layout"
    private const val KEY = "layout_style"

    private val _layoutFlow = MutableStateFlow(LayoutStyle.AURORA_GLASS)

    val layoutFlow: StateFlow<LayoutStyle> = _layoutFlow.asStateFlow()

    @Volatile
    private var initialized = false

    /** Load-once: seed [layoutFlow] from prefs on first call; no-op afterwards. */
    fun initFromPrefs(context: Context) {
        synchronized(this) {
            if (initialized) return
            initialized = true
            _layoutFlow.value = load(context)
        }
    }

    fun load(context: Context): LayoutStyle {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY, null)
        return LayoutStyle.fromKey(raw)
    }

    fun save(context: Context, style: LayoutStyle) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, style.key)
            .commit()
        _layoutFlow.value = style
    }
}
