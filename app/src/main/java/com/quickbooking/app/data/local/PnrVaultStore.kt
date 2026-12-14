package com.quickbooking.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quickbooking.app.data.model.PnrRecord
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
 * Encrypted PNR vault. Mirrors [ProfileStore]: DataStore blob primary, AES-GCM
 * [TextCipher], cache + [StateFlow] sorted by createdAt descending, backup blob key.
 * Records are deduped by normalized PNR (digits only).
 */
class PnrVaultStore(
    private val blob: BlobStore,
    private val crypto: TextCipher,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context, crypto: CryptoBox) : this(
        blob = DataStoreBlobStore(context.pnrPrefs),
        crypto = crypto
    )

    private val gson = Gson()
    private val listType: Type = object : TypeToken<List<PnrRecord>>() {}.type
    private val mutex = Mutex()
    private val io: CoroutineDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _records = MutableStateFlow<List<PnrRecord>>(emptyList())
    val records: StateFlow<List<PnrRecord>> = _records.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _storageError = MutableStateFlow<String?>(null)
    val storageError: StateFlow<String?> = _storageError.asStateFlow()

    @Volatile
    private var cache: List<PnrRecord> = emptyList()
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
        val raw = runCatching { blob.read(VAULT_KEY) }.getOrNull()
        val parsed = decode(raw)
        if (parsed != null) {
            cache = sortVault(parsed)
            _records.value = cache
            _storageError.value = null
            return
        }
        val backupRaw = runCatching { blob.read(BACKUP_KEY) }.getOrNull()
        val backupParsed = decode(backupRaw)
        if (backupParsed != null) {
            cache = sortVault(backupParsed)
            _records.value = cache
            _storageError.value = null
        } else if (!raw.isNullOrBlank()) {
            _storageError.value = "PNR vault could not be decrypted cleanly"
        }
    }

    private fun decode(encoded: String?): List<PnrRecord>? {
        if (encoded.isNullOrBlank()) return emptyList()
        return runCatching {
            val decrypted = crypto.decrypt(encoded)
            val parsed: List<PnrRecord>? = gson.fromJson(decrypted, listType)
            parsed ?: emptyList()
        }.getOrNull()
    }

    /** Synchronous in-memory lookup. Returns null when not loaded or not found. */
    fun cached(pnr: String): PnrRecord? {
        val key = normalizePnr(pnr)
        if (key.isBlank()) return null
        return cache.firstOrNull { normalizePnr(it.pnr) == key }
    }

    suspend fun all(): List<PnrRecord> {
        awaitLoad()
        return withContext(io) { mutex.withLock { cache } }
    }

    suspend fun get(pnr: String): PnrRecord? {
        val key = normalizePnr(pnr)
        if (key.isBlank()) return null
        awaitLoad()
        return withContext(io) {
            mutex.withLock { cache.firstOrNull { normalizePnr(it.pnr) == key } }
        }
    }

    /**
     * Inserts or replaces the record for its PNR. An existing record keeps its
     * original createdAt (stable ordering) unless the incoming record is newer-stamped
     * by being a fresh insert; a blank PNR is rejected with null.
     */
    suspend fun upsert(record: PnrRecord): PnrRecord? {
        val key = normalizePnr(record.pnr)
        if (key.isBlank()) return null
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val existing = cache.firstOrNull { normalizePnr(it.pnr) == key }
                val normalized = record.copy(
                    pnr = key,
                    createdAt = existing?.createdAt?.takeIf { it > 0L }
                        ?: record.createdAt.takeIf { it > 0L }
                        ?: System.currentTimeMillis()
                )
                val next = sortVault(listOf(normalized) + cache.filterNot { normalizePnr(it.pnr) == key })
                if (persistLocked(next)) normalized else null
            }
        }
    }

    suspend fun delete(pnr: String): Boolean {
        val key = normalizePnr(pnr)
        if (key.isBlank()) return false
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val next = cache.filterNot { normalizePnr(it.pnr) == key }
                if (next.size == cache.size) return@withLock false
                persistLocked(next)
            }
        }
    }

    /**
     * Updates status/chart/lastCheckedAt for a stored PNR. Blank status/chart values
     * keep the stored ones; checkedAt <= 0 means "now". Returns the updated record.
     */
    suspend fun updateStatus(
        pnr: String,
        status: String,
        chartStatus: String = "",
        checkedAt: Long = System.currentTimeMillis()
    ): PnrRecord? {
        val key = normalizePnr(pnr)
        if (key.isBlank()) return null
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val existing = cache.firstOrNull { normalizePnr(it.pnr) == key }
                    ?: return@withLock null
                val updated = existing.copy(
                    status = status.trim().ifBlank { existing.status },
                    chartStatus = chartStatus.trim().ifBlank { existing.chartStatus },
                    lastCheckedAt = if (checkedAt > 0L) checkedAt else System.currentTimeMillis()
                )
                val next = sortVault(listOf(updated) + cache.filterNot { normalizePnr(it.pnr) == key })
                if (persistLocked(next)) updated else null
            }
        }
    }

    fun acknowledgeStorageError() {
        _storageError.value = null
    }

    private suspend fun persistLocked(next: List<PnrRecord>): Boolean {
        return runCatching {
            val previousRaw = blob.read(VAULT_KEY)
            if (!previousRaw.isNullOrBlank()) {
                runCatching { blob.write(BACKUP_KEY, previousRaw) }
            }
            val json = gson.toJson(next)
            val cipherText = crypto.encrypt(json)
            blob.write(VAULT_KEY, cipherText)
            cache = next
            _records.value = next
            _storageError.value = null
            true
        }.getOrElse { ex ->
            _storageError.value = "Failed to save PNR: ${ex.message ?: "storage error"}"
            false
        }
    }

    companion object {
        private const val VAULT_KEY = "pnr_vault_v1"
        private const val BACKUP_KEY = "pnr_vault_v1_backup"

        fun sortVault(list: List<PnrRecord>): List<PnrRecord> =
            list.sortedByDescending { it.createdAt }

        /** PNRs are 10 digits; spaces/dashes from copy-paste are stripped. */
        fun normalizePnr(pnr: String?): String =
            pnr.orEmpty().filter { it.isDigit() }
    }
}
