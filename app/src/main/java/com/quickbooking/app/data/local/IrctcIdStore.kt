package com.quickbooking.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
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

data class IrctcIdentity(
    val username: String = "",
    val password: String = ""
)

class IrctcIdStore(
    private val blob: BlobStore,
    private val crypto: TextCipher,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context, crypto: CryptoBox) : this(
        blob = DataStoreBlobStore(context.irctcIdPrefs),
        crypto = crypto
    )

    private val gson = Gson()
    private val listType: Type = object : TypeToken<List<IrctcIdentity>>() {}.type
    private val mutex = Mutex()
    private val io: CoroutineDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _identities = MutableStateFlow<List<IrctcIdentity>>(emptyList())
    val identities: StateFlow<List<IrctcIdentity>> = _identities.asStateFlow()

    @Volatile
    private var cache: List<IrctcIdentity> = emptyList()
    private val loadJob: Job = scope.launch { load() }

    suspend fun awaitLoad() {
        loadJob.join()
    }

    suspend fun reload() {
        withContext(io) { mutex.withLock { loadLocked() } }
    }

    private suspend fun load() {
        withContext(io) { mutex.withLock { loadLocked() } }
    }

    private suspend fun loadLocked() {
        val raw = runCatching { blob.read(IDS_KEY) }.getOrNull()
        val parsed = decode(raw) ?: decode(runCatching { blob.read(BACKUP_KEY) }.getOrNull())
        if (parsed != null) {
            cache = parsed
            _identities.value = parsed
        }
    }

    private fun decode(encoded: String?): List<IrctcIdentity>? {
        if (encoded.isNullOrBlank()) return emptyList()
        return runCatching {
            val plain = crypto.decrypt(encoded)
            gson.fromJson<List<IrctcIdentity>>(plain, listType) ?: emptyList()
        }.getOrNull()
    }

    fun find(username: String): IrctcIdentity? {
        val target = username.trim()
        if (target.isEmpty()) return null
        return cache.firstOrNull { it.username.equals(target, ignoreCase = true) }
    }

    /** Waits for the encrypted cache to load, then looks the identity up. */
    suspend fun findLoaded(username: String): IrctcIdentity? {
        awaitLoad()
        return find(username)
    }

    suspend fun save(username: String, password: String): Boolean {
        val u = username.trim()
        if (u.isEmpty() || password.isBlank()) return false
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                val item = IrctcIdentity(username = u, password = password)
                val next = listOf(item) + cache.filterNot { it.username.equals(u, ignoreCase = true) }
                persistLocked(next)
            }
        }
    }

    suspend fun delete(username: String) {
        awaitLoad()
        withContext(io) {
            mutex.withLock {
                val next = cache.filterNot { it.username.equals(username.trim(), ignoreCase = true) }
                persistLocked(next)
            }
        }
    }

    private suspend fun persistLocked(next: List<IrctcIdentity>): Boolean {
        return runCatching {
            blob.read(IDS_KEY)?.takeIf { it.isNotBlank() }?.let { prev ->
                runCatching { blob.write(BACKUP_KEY, prev) }
            }
            blob.write(IDS_KEY, crypto.encrypt(gson.toJson(next)))
            cache = next
            _identities.value = next
            true
        }.getOrDefault(false)
    }

    companion object {
        private const val IDS_KEY = "irctc_ids_v1"
        private const val BACKUP_KEY = "irctc_ids_v1_backup"
    }
}
