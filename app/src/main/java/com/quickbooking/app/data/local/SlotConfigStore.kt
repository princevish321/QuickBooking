package com.quickbooking.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quickbooking.app.data.model.SlotConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.lang.reflect.Type

/**
 * Encrypted per-slot configuration (bound form, proxy, device seed/reset flag).
 * Mirrors [ProfileStore]: DataStore blob primary, AES-GCM [TextCipher], in-memory
 * cache + [StateFlow] sorted by slot ascending, backup blob key, [Mutex] + IO.
 */
class SlotConfigStore(
    private val blob: BlobStore,
    private val crypto: TextCipher,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context, crypto: CryptoBox) : this(
        blob = DataStoreBlobStore(context.slotPrefs),
        crypto = crypto
    )

    private val gson = Gson()
    private val listType: Type = object : TypeToken<List<SlotConfig>>() {}.type
    private val mutex = Mutex()
    private val io: CoroutineDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _configs = MutableStateFlow<List<SlotConfig>>(emptyList())
    val configs: StateFlow<List<SlotConfig>> = _configs.asStateFlow()

    /** Alias of [configs] (same flow instance) for callers that think in slots. */
    val slots: StateFlow<List<SlotConfig>> = configs

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _storageError = MutableStateFlow<String?>(null)
    val storageError: StateFlow<String?> = _storageError.asStateFlow()

    private val _proxyPool = MutableStateFlow("")
    /** Saved Proxy Pool raw text (one proxy per line), encrypted at rest. */
    val proxyPool: StateFlow<String> = _proxyPool.asStateFlow()

    @Volatile
    private var cache: List<SlotConfig> = emptyList()
    @Volatile
    private var loaded: Boolean = false
    private val loadJob: Job = scope.launch { load() }

    suspend fun awaitLoad() {
        loadJob.join()
    }

    /** Synchronous in-memory access to the saved Proxy Pool text. */
    fun cachedProxyPool(): String = _proxyPool.value

    /** Persists the Proxy Pool text (encrypted, same blob as slot configs). */
    suspend fun saveProxyPool(text: String): Boolean {
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                runCatching {
                    blob.write(POOL_KEY, crypto.encrypt(text))
                    _proxyPool.value = text
                    true
                }.getOrElse { ex ->
                    _storageError.value = "Failed to save proxy pool: ${ex.message ?: "storage error"}"
                    false
                }
            }
        }
    }

    suspend fun reload() {
        withContext(io) {
            mutex.withLock {
                readFromDiskLocked()
                loaded = true
                _isLoaded.value = true
            }
        }
    }

    private suspend fun load() {
        withContext(io) {
            mutex.withLock {
                if (!loaded) {
                    readFromDiskLocked()
                    loaded = true
                    _isLoaded.value = true
                }
            }
        }
    }

    private suspend fun readFromDiskLocked() {
        // Pool FIRST, unconditionally: the configs early-return below used
        // to skip the pool read entirely, so after a process restart the
        // pool looked empty ("0 proxies assigned" on Randomize) until an
        // in-process save repopulated the in-memory value.
        val poolRaw = runCatching { blob.read(POOL_KEY) }.getOrNull()
        if (!poolRaw.isNullOrBlank()) {
            _proxyPool.value = runCatching { crypto.decrypt(poolRaw) }.getOrDefault("")
        }
        val raw = runCatching { blob.read(SLOTS_KEY) }.getOrNull()
        val parsed = decodeConfigs(raw)
        if (parsed != null) {
            cache = sortConfigs(parsed)
            _configs.value = cache
            _storageError.value = null
            return
        }
        val backupRaw = runCatching { blob.read(BACKUP_KEY) }.getOrNull()
        val backupParsed = decodeConfigs(backupRaw)
        if (backupParsed != null) {
            cache = sortConfigs(backupParsed)
            _configs.value = cache
            _storageError.value = null
        } else if (!raw.isNullOrBlank()) {
            _storageError.value = "Slot configs could not be decrypted cleanly"
        }
    }

    private fun decodeConfigs(encoded: String?): List<SlotConfig>? {
        if (encoded.isNullOrBlank()) return emptyList()
        return runCatching {
            val decrypted = crypto.decrypt(encoded)
            val parsed: List<SlotConfig>? = gson.fromJson(decrypted, listType)
            parsed ?: emptyList()
        }.getOrNull()
    }

    /**
     * Synchronous in-memory lookup for [slot]. Returns the stored config, or a
     * default `SlotConfig(slot = slot)` when absent / not yet loaded.
     */
    fun cached(slot: Int): SlotConfig =
        cache.firstOrNull { it.slot == slot } ?: SlotConfig(slot = slot)

    suspend fun all(): List<SlotConfig> {
        awaitLoad()
        return withContext(io) { mutex.withLock { cache } }
    }

    /**
     * Upserts [config] by slot. Slots outside 1..4 are rejected with null;
     * otherwise the normalized config is returned on success, null on failure.
     */
    suspend fun save(config: SlotConfig): SlotConfig? {
        if (config.slot !in 1..4) return null
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val normalized = config.copy(slot = config.slot)
                val next = sortConfigs(listOf(normalized) + cache.filterNot { it.slot == normalized.slot })
                if (persistLocked(next)) normalized else null
            }
        }
    }

    /** Binds/upserts the form (and tag) for [slot]; creates a default entry if absent. */
    suspend fun bindForm(slot: Int, formId: String, formName: String, tag: String = ""): SlotConfig? {
        if (slot !in 1..4) return null
        awaitLoad()
        val updated = cached(slot).copy(
            slot = slot,
            formId = formId.trim(),
            formName = formName.trim(),
            tag = tag.trim()
        )
        return save(updated)
    }

    /** Arms a device reset for [slot]: new seed + pending flag consumed by the slot process. */
    suspend fun requestDeviceReset(slot: Int, newSeed: Long): SlotConfig? {
        if (slot !in 1..4) return null
        awaitLoad()
        val updated = cached(slot).copy(
            slot = slot,
            deviceSeed = newSeed,
            pendingDeviceReset = true
        )
        return save(updated)
    }

    /** Clears the pending device-reset flag for [slot]; no-op (null) if not stored. */
    suspend fun clearDeviceReset(slot: Int): SlotConfig? {
        if (slot !in 1..4) return null
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val existing = cache.firstOrNull { it.slot == slot } ?: return@withLock null
                val updated = existing.copy(pendingDeviceReset = false)
                val next = sortConfigs(listOf(updated) + cache.filterNot { it.slot == slot })
                if (persistLocked(next)) updated else null
            }
        }
    }

    private suspend fun persistLocked(next: List<SlotConfig>): Boolean {
        return runCatching {
            val previousRaw = blob.read(SLOTS_KEY)
            if (!previousRaw.isNullOrBlank()) {
                runCatching { blob.write(BACKUP_KEY, previousRaw) }
            }
            val json = gson.toJson(next)
            val cipherText = crypto.encrypt(json)
            blob.write(SLOTS_KEY, cipherText)
            cache = next
            _configs.value = next
            _storageError.value = null
            true
        }.getOrElse { ex ->
            _storageError.value = "Failed to save slot config: ${ex.message ?: "storage error"}"
            false
        }
    }

    fun acknowledgeStorageError() {
        _storageError.value = null
    }

    companion object {
        private const val SLOTS_KEY = "slot_configs_v1"
        private const val BACKUP_KEY = "slot_configs_v1_backup"
        private const val POOL_KEY = "slot_proxy_pool_v1"

        /** Keeps only valid slots 1..4, first entry per slot, sorted ascending. */
        fun sortConfigs(list: List<SlotConfig>): List<SlotConfig> =
            list.filter { it.slot in 1..4 }
                .distinctBy { it.slot }
                .sortedBy { it.slot }
    }
}
