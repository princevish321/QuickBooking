package com.quickbooking.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App-lock preference (DataStore boolean, NOT encrypted — it only gates entry;
 * unlocking is delegated to the platform biometric/device-credential prompt, so
 * no app PIN/hash is stored here).
 */
class AppLockStore(
    private val dataStore: DataStore<Preferences>,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context) : this(dataStore = context.appLockPrefs)

    private val io: CoroutineDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    @Volatile
    private var loaded: Boolean = false

    init {
        // Long-lived collector: [enabled] tracks the persisted value eagerly so
        // MainActivity can read it synchronously via [cachedEnabled] after load.
        scope.launch {
            dataStore.data
                // Absent key (fresh install) defaults ON; a stored pref is
                // always honoured untouched.
                .map { prefs -> prefs[KEY_ENABLED] ?: true }
                .catch { _enabled.value = false }
                .collect { value ->
                    _enabled.value = value
                    loaded = true
                    _isLoaded.value = true
                }
        }
    }

    /** Synchronous cached value (false until the first DataStore emission arrives). */
    fun cachedEnabled(): Boolean = _enabled.value

    suspend fun awaitLoad() {
        // The collector is long-lived, so poll the loaded flag instead of joining it.
        var attempts = 0
        while (!loaded && attempts < 200) {
            delay(10)
            attempts++
        }
    }

    suspend fun setEnabled(value: Boolean) {
        withContext(io) {
            dataStore.edit { prefs ->
                prefs[KEY_ENABLED] = value
            }
            _enabled.value = value
            loaded = true
            _isLoaded.value = true
        }
    }

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("app_lock_enabled")
    }
}
