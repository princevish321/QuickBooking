package com.quickbooking.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quickbooking.app.data.model.PassengerGroup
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
import java.util.UUID

/**
 * Encrypted passenger-group store. Mirrors [PassengerLibraryStore]: DataStore blob
 * primary, AES-GCM [TextCipher] encryption, in-memory cache + [StateFlow], backup
 * blob key, all disk/crypto work on the injected IO dispatcher. Unlike the
 * passenger library, groups keep stable insertion order (replace in place on
 * edit, append on create) and are never re-sorted on load.
 */
class PassengerGroupStore(
    private val blob: BlobStore,
    private val crypto: TextCipher,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context, crypto: CryptoBox) : this(
        blob = DataStoreBlobStore(context.passengerPrefs),
        crypto = crypto
    )

    private val gson = Gson()
    private val listType: Type = object : TypeToken<List<PassengerGroup>>() {}.type
    private val mutex = Mutex()
    private val io: CoroutineDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _groups = MutableStateFlow<List<PassengerGroup>>(emptyList())
    val groups: StateFlow<List<PassengerGroup>> = _groups.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _storageError = MutableStateFlow<String?>(null)
    val storageError: StateFlow<String?> = _storageError.asStateFlow()

    @Volatile
    private var cache: List<PassengerGroup> = emptyList()
    @Volatile
    private var loaded: Boolean = false
    private val loadJob: Job = scope.launch { load() }

    suspend fun awaitLoad() {
        loadJob.join()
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
        val raw = runCatching { blob.read(GROUPS_KEY) }.getOrNull()
        // A blank primary must not short-circuit the backup: decode(blank)
        // is emptyList(), which would otherwise shadow a valid backup blob.
        val parsed = if (!raw.isNullOrBlank()) decode(raw) else null
        if (parsed != null) {
            // Insertion order: never re-sort on load, so groups stay where
            // the user created/edited them.
            cache = parsed
            _groups.value = cache
            _storageError.value = null
            return
        }
        val backupRaw = runCatching { blob.read(BACKUP_KEY) }.getOrNull()
        val backupParsed = if (!backupRaw.isNullOrBlank()) decode(backupRaw) else null
        if (backupParsed != null) {
            cache = backupParsed
            _groups.value = cache
            _storageError.value = null
        } else if (!raw.isNullOrBlank() || !backupRaw.isNullOrBlank()) {
            _storageError.value = "Passenger groups could not be decrypted cleanly"
        } else {
            cache = emptyList()
            _groups.value = cache
            _storageError.value = null
        }
    }

    private fun decode(encoded: String?): List<PassengerGroup>? {
        if (encoded.isNullOrBlank()) return emptyList()
        return runCatching {
            val decrypted = crypto.decrypt(encoded)
            val parsed: List<PassengerGroup>? = gson.fromJson(decrypted, listType)
            parsed ?: emptyList()
        }.getOrNull()
    }

    /** Synchronous in-memory lookup by id. Returns null when not loaded or not found. */
    fun cached(id: String): PassengerGroup? {
        if (id.isBlank()) return null
        return cache.firstOrNull { it.id == id }
    }

    suspend fun all(): List<PassengerGroup> {
        awaitLoad()
        return withContext(io) { mutex.withLock { cache } }
    }

    /**
     * Upserts [group] by id (assigning a UUID when blank), preserving insertion
     * order. Returns the normalized group on success, null on failure.
     */
    suspend fun save(group: PassengerGroup): PassengerGroup? {
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val normalizedId = group.id.trim().ifBlank { UUID.randomUUID().toString() }
                val normalized = group.copy(
                    id = normalizedId,
                    name = group.name.trim()
                )
                val existingIndex = cache.indexOfFirst { it.id == normalizedId }
                val next = if (existingIndex >= 0) {
                    cache.toMutableList().also { it[existingIndex] = normalized }
                } else {
                    cache + normalized
                }
                if (persistLocked(next)) normalized else null
            }
        }
    }

    suspend fun delete(id: String): Boolean {
        if (id.isBlank()) return false
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val next = cache.filterNot { it.id == id }
                if (next.size == cache.size) return@withLock false
                persistLocked(next)
            }
        }
    }

    fun acknowledgeStorageError() {
        _storageError.value = null
    }

    private suspend fun persistLocked(next: List<PassengerGroup>): Boolean {
        return runCatching {
            val previousRaw = blob.read(GROUPS_KEY)
            if (!previousRaw.isNullOrBlank()) {
                runCatching { blob.write(BACKUP_KEY, previousRaw) }
            }
            val json = gson.toJson(next)
            val cipherText = crypto.encrypt(json)
            blob.write(GROUPS_KEY, cipherText)
            cache = next
            _groups.value = next
            _storageError.value = null
            true
        }.getOrElse { ex ->
            _storageError.value = "Failed to save passenger group: ${ex.message ?: "storage error"}"
            false
        }
    }

    companion object {
        private const val GROUPS_KEY = "passenger_groups_v1"
        private const val BACKUP_KEY = "passenger_groups_v1_backup"
    }
}
