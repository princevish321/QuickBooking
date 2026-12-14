package com.quickbooking.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quickbooking.app.data.model.MasterPassenger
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
import java.util.Locale
import java.util.UUID

/**
 * Encrypted master-passenger library. Mirrors [ProfileStore]: DataStore blob primary,
 * AES-GCM [TextCipher] encryption, in-memory cache + [StateFlow], backup blob key,
 * all disk/crypto work on the injected IO dispatcher.
 */
class PassengerLibraryStore(
    private val blob: BlobStore,
    private val crypto: TextCipher,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context, crypto: CryptoBox) : this(
        blob = DataStoreBlobStore(context.passengerPrefs),
        crypto = crypto
    )

    private val gson = Gson()
    private val listType: Type = object : TypeToken<List<MasterPassenger>>() {}.type
    private val mutex = Mutex()
    private val io: CoroutineDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _passengers = MutableStateFlow<List<MasterPassenger>>(emptyList())
    val passengers: StateFlow<List<MasterPassenger>> = _passengers.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _storageError = MutableStateFlow<String?>(null)
    val storageError: StateFlow<String?> = _storageError.asStateFlow()

    @Volatile
    private var cache: List<MasterPassenger> = emptyList()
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
        val raw = runCatching { blob.read(LIBRARY_KEY) }.getOrNull()
        val parsed = decode(raw)
        if (parsed != null) {
            cache = sortLibrary(parsed)
            _passengers.value = cache
            _storageError.value = null
            return
        }
        val backupRaw = runCatching { blob.read(BACKUP_KEY) }.getOrNull()
        val backupParsed = decode(backupRaw)
        if (backupParsed != null) {
            cache = sortLibrary(backupParsed)
            _passengers.value = cache
            _storageError.value = null
        } else if (!raw.isNullOrBlank()) {
            _storageError.value = "Passenger library could not be decrypted cleanly"
        }
    }

    private fun decode(encoded: String?): List<MasterPassenger>? {
        if (encoded.isNullOrBlank()) return emptyList()
        return runCatching {
            val decrypted = crypto.decrypt(encoded)
            val parsed: List<MasterPassenger>? = gson.fromJson(decrypted, listType)
            parsed ?: emptyList()
        }.getOrNull()
    }

    /** Synchronous in-memory lookup by id. Returns null when not loaded or not found. */
    fun cached(id: String): MasterPassenger? {
        if (id.isBlank()) return null
        return cache.firstOrNull { it.id == id }
    }

    /** Synchronous lookup by a (possibly unsaved) master's id. */
    fun cached(master: MasterPassenger?): MasterPassenger? {
        if (master == null || master.id.isBlank()) return null
        return cache.firstOrNull { it.id == master.id }
    }

    suspend fun all(): List<MasterPassenger> {
        awaitLoad()
        return withContext(io) { mutex.withLock { cache } }
    }

    suspend fun get(id: String): MasterPassenger? {
        if (id.isBlank()) return null
        awaitLoad()
        return withContext(io) {
            mutex.withLock { cache.firstOrNull { it.id == id } }
        }
    }

    suspend fun upsert(master: MasterPassenger): MasterPassenger? {
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val normalizedId = master.id.trim().ifBlank { UUID.randomUUID().toString() }
                val normalized = master.copy(
                    id = normalizedId,
                    label = master.label.trim().ifBlank { master.name.trim() },
                    name = master.name.trim()
                )
                val next = sortLibrary(listOf(normalized) + cache.filterNot { it.id == normalizedId })
                if (persistLocked(next)) normalized else null
            }
        }
    }

    suspend fun delete(id: String): Boolean {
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

    private suspend fun persistLocked(next: List<MasterPassenger>): Boolean {
        return runCatching {
            val previousRaw = blob.read(LIBRARY_KEY)
            if (!previousRaw.isNullOrBlank()) {
                runCatching { blob.write(BACKUP_KEY, previousRaw) }
            }
            val json = gson.toJson(next)
            val cipherText = crypto.encrypt(json)
            blob.write(LIBRARY_KEY, cipherText)
            cache = next
            _passengers.value = next
            _storageError.value = null
            true
        }.getOrElse { ex ->
            _storageError.value = "Failed to save passenger: ${ex.message ?: "storage error"}"
            false
        }
    }

    companion object {
        private const val LIBRARY_KEY = "passenger_library_v1"
        private const val BACKUP_KEY = "passenger_library_v1_backup"

        fun sortLibrary(list: List<MasterPassenger>): List<MasterPassenger> =
            list.sortedWith(
                compareBy<MasterPassenger> { it.displayLabel().lowercase(Locale.ROOT) }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
                    .thenBy { it.id }
            )
    }
}
