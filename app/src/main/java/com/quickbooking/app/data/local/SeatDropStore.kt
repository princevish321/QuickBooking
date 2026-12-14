package com.quickbooking.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quickbooking.app.data.model.PinnedSeatDrop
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
 * Encrypted store for [PinnedSeatDrop] watch pins (seat-drop alerts), mirroring
 * [ProfileStore]: DataStore blob + [TextCipher], a [Mutex]-guarded in-memory
 * cache mirrored into a [StateFlow], and a backup blob so a failed write never
 * loses the previous good payload. Pins are keyed by [PinnedSeatDrop.key]
 * (train + own from/to + class + quota code + date).
 */
class SeatDropStore(
    private val blob: BlobStore,
    private val crypto: TextCipher,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context, crypto: CryptoBox) : this(
        blob = DataStoreBlobStore(context.seatDropPrefs),
        crypto = crypto
    )

    private val gson = Gson()
    private val listType: Type = object : TypeToken<List<PinnedSeatDrop>>() {}.type
    private val mutex = Mutex()
    private val io: CoroutineDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _pins = MutableStateFlow<List<PinnedSeatDrop>>(emptyList())
    val pins: StateFlow<List<PinnedSeatDrop>> = _pins.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _storageError = MutableStateFlow<String?>(null)
    val storageError: StateFlow<String?> = _storageError.asStateFlow()

    @Volatile
    private var cache: List<PinnedSeatDrop> = emptyList()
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
        val raw = runCatching { blob.read(PINS_KEY) }.getOrNull()
        val parsed = decodePins(raw)
        if (parsed != null) {
            cache = parsed.sortedByDescending { it.createdAt }
            _pins.value = cache
            _storageError.value = null
            return
        }
        val backupRaw = runCatching { blob.read(BACKUP_KEY) }.getOrNull()
        val backupParsed = decodePins(backupRaw)
        if (backupParsed != null) {
            cache = backupParsed.sortedByDescending { it.createdAt }
            _pins.value = cache
            _storageError.value = null
        } else if (!raw.isNullOrBlank()) {
            _storageError.value = "Watched seats could not be decrypted cleanly"
        }
    }

    private fun decodePins(encoded: String?): List<PinnedSeatDrop>? {
        if (encoded.isNullOrBlank()) return emptyList()
        return runCatching {
            val decrypted = crypto.decrypt(encoded)
            val parsed: List<PinnedSeatDrop>? = gson.fromJson(decrypted, listType)
            parsed ?: emptyList()
        }.getOrNull()
    }

    /** Synchronous in-memory snapshot (empty until loaded; pair with [awaitLoad]). */
    fun cachedAll(): List<PinnedSeatDrop> = cache.toList()

    suspend fun all(): List<PinnedSeatDrop> {
        awaitLoad()
        return withContext(io) { mutex.withLock { cache } }
    }

    /** True when a pin with this [PinnedSeatDrop.key] is currently watched. */
    fun contains(key: String): Boolean {
        if (key.isBlank()) return false
        return cache.any { it.key() == key }
    }

    fun findByKey(key: String): PinnedSeatDrop? {
        if (key.isBlank()) return null
        return cache.firstOrNull { it.key() == key }
    }

    /**
     * Adds [pin] when its key is absent, otherwise removes the existing pin with
     * that key. Returns the now-pinned drop, or null when it was removed (or the
     * write failed).
     */
    suspend fun toggle(pin: PinnedSeatDrop): PinnedSeatDrop? {
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val key = pin.key()
                val existing = cache.firstOrNull { it.key() == key }
                if (existing != null) {
                    val next = cache.filterNot { it.key() == key }
                    persistLocked(next)
                    null
                } else {
                    val normalized = pin.copy(
                        id = pin.id.ifBlank { UUID.randomUUID().toString() },
                        createdAt = if (pin.createdAt > 0L) pin.createdAt else System.currentTimeMillis()
                    )
                    val next = (listOf(normalized) + cache).sortedByDescending { it.createdAt }
                    if (persistLocked(next)) normalized else null
                }
            }
        }
    }

    suspend fun remove(id: String): Boolean {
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

    /** Records the latest checked status/time for a pin (used by the worker). */
    suspend fun updateCheck(
        id: String,
        status: String,
        checkedAt: Long = System.currentTimeMillis()
    ): Boolean {
        if (id.isBlank()) return false
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val index = cache.indexOfFirst { it.id == id }
                if (index < 0) return@withLock false
                val next = cache.mapIndexed { i, existing ->
                    if (i == index) {
                        existing.copy(lastStatus = status, lastCheckedAt = checkedAt)
                    } else {
                        existing
                    }
                }
                persistLocked(next)
            }
        }
    }

    private suspend fun persistLocked(next: List<PinnedSeatDrop>): Boolean {
        return runCatching {
            val previousRaw = blob.read(PINS_KEY)
            if (!previousRaw.isNullOrBlank()) {
                runCatching { blob.write(BACKUP_KEY, previousRaw) }
            }
            val json = gson.toJson(next)
            val cipherText = crypto.encrypt(json)
            blob.write(PINS_KEY, cipherText)
            cache = next
            _pins.value = next
            _storageError.value = null
            true
        }.getOrElse { ex ->
            _storageError.value = "Failed to save watched seat: ${ex.message ?: "storage error"}"
            false
        }
    }

    fun acknowledgeStorageError() {
        _storageError.value = null
    }

    companion object {
        private const val PINS_KEY = "seat_drops_v1"
        private const val BACKUP_KEY = "seat_drops_v1_backup"
    }
}
