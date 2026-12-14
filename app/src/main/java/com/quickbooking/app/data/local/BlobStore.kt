package com.quickbooking.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentHashMap

val Context.profilePrefs: DataStore<Preferences> by preferencesDataStore(
    name = "quickbooking_profiles_encrypted"
)

val Context.irctcIdPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "quickbooking_irctc_ids_encrypted"
)

val Context.seatDropPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "seat_drop_prefs"
)

val Context.passengerPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "passenger_library_prefs"
)

val Context.pnrPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "pnr_vault_prefs"
)

val Context.appLockPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "app_lock_prefs"
)

val Context.slotPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "slot_configs"
)

interface BlobStore {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
}

class DataStoreBlobStore(
    private val dataStore: DataStore<Preferences>
) : BlobStore {
    override suspend fun read(key: String): String? {
        val prefs = dataStore.data.first()
        return prefs[stringPreferencesKey(key)]
    }

    override suspend fun write(key: String, value: String) {
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey(key)] = value
        }
    }
}

class InMemoryBlobStore(
    initial: Map<String, String> = emptyMap()
) : BlobStore {
    private val map = ConcurrentHashMap<String, String>(initial)

    override suspend fun read(key: String): String? = map[key]

    override suspend fun write(key: String, value: String) {
        map[key] = value
    }
}
