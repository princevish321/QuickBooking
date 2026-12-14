package com.quickbooking.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quickbooking.app.data.model.BookingProfile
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

class ProfileStore(
    private val blob: BlobStore,
    private val crypto: TextCipher,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context, crypto: CryptoBox) : this(
        blob = DataStoreBlobStore(context.profilePrefs),
        crypto = crypto
    )

    private val gson = Gson()
    private val listType: Type = object : TypeToken<List<BookingProfile>>() {}.type
    private val mutex = Mutex()
    private val io: CoroutineDispatcher = ioDispatcher
    private val scope = CoroutineScope(SupervisorJob() + io)

    private val _profiles = MutableStateFlow<List<BookingProfile>>(emptyList())
    val profiles: StateFlow<List<BookingProfile>> = _profiles.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _storageError = MutableStateFlow<String?>(null)
    val storageError: StateFlow<String?> = _storageError.asStateFlow()

    private val _loadFailed = MutableStateFlow(false)
    /** True when saved data existed but neither primary nor backup could be
     *  read/decoded. While true, mutating writes are REFUSED (see [upsert])
     *  so a transient startup failure cannot clobber every saved form. */
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    @Volatile
    private var cache: List<BookingProfile> = emptyList()
    @Volatile
    private var loaded: Boolean = false
    @Volatile
    private var loadFailedFlag: Boolean = false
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
        var primaryReadThrew = false
        val raw = runCatching { blob.read(PROFILES_KEY) }
            .onFailure { primaryReadThrew = true }
            .getOrNull()
        val parsed = decodeProfiles(raw)
        if (parsed != null) {
            // Stable creation order: NEVER re-sort by updatedAt on load —
            // editing/saving a form must not make Home cards jump around.
            cache = parsed
            _profiles.value = cache
            _storageError.value = null
            loadFailedFlag = false
            _loadFailed.value = false
            return
        }
        var backupReadThrew = false
        val backupRaw = runCatching { blob.read(BACKUP_KEY) }
            .onFailure { backupReadThrew = true }
            .getOrNull()
        val backupParsed = decodeProfiles(backupRaw)
        if (backupParsed != null) {
            cache = backupParsed
            _profiles.value = cache
            _storageError.value = null
            loadFailedFlag = false
            _loadFailed.value = false
        } else if (primaryReadThrew || backupReadThrew ||
            !raw.isNullOrBlank() || !backupRaw.isNullOrBlank()
        ) {
            // Data existed (or reads threw) but nothing decoded: load failure
            // is NOT "no forms". Mutations are refused until a successful
            // reload, so the next save cannot overwrite primary with an
            // (almost) empty list and destroy every saved form.
            loadFailedFlag = true
            _loadFailed.value = true
            _storageError.value = "Saved forms could not be decrypted cleanly"
        } else {
            // Genuinely absent (fresh install): empty is correct.
            loadFailedFlag = false
            _loadFailed.value = false
        }
    }

    private fun decodeProfiles(encoded: String?): List<BookingProfile>? {
        if (encoded.isNullOrBlank()) return emptyList()
        return runCatching {
            val decrypted = crypto.decrypt(encoded)
            val parsed: List<BookingProfile>? = gson.fromJson(decrypted, listType)
            (parsed ?: emptyList()).map { sanitizeProfile(it) }
        }.getOrNull()
    }

    /** Legacy/imported JSON may miss newer fields; Gson then leaves Kotlin
     *  non-null fields null at runtime. Fill nulls with defaults so reopening
     *  an older saved form cannot crash/blank editor sections. */
    private fun sanitizeProfile(p: BookingProfile): BookingProfile {
        val j = p.journey ?: com.quickbooking.app.data.model.Journey()
        val journey = j.copy(
            fromCode = j.fromCode.orEmpty(),
            fromName = j.fromName.orEmpty(),
            toCode = j.toCode.orEmpty(),
            toName = j.toName.orEmpty(),
            date = j.date.orEmpty().ifBlank { com.quickbooking.app.data.model.defaultDateString() },
            travelClass = j.travelClass.orEmpty().ifBlank { "SL" },
            quota = j.quota.orEmpty().ifBlank { "GENERAL (GN)" },
            trainNumber = j.trainNumber.orEmpty(),
            trainName = j.trainName.orEmpty(),
            // Backup-train fields postdate old saves: Gson leaves them null
            // when absent — fill before the editor binds them to text fields.
            backupTrainNumber = j.backupTrainNumber.orEmpty(),
            backupTrainName = j.backupTrainName.orEmpty(),
            backupClasses = j.backupClasses.orEmpty(),
            boardingPoint = j.boardingPoint.orEmpty(),
            username = j.username.orEmpty(),
            password = j.password.orEmpty()
        )
        return p.copy(
            id = p.id.orEmpty(),
            name = p.name.orEmpty().ifBlank { "Untitled Form" },
            journey = journey,
            passengers = (p.passengers ?: emptyList()).filterNotNull()
                .ifEmpty { emptyList() },
            children = (p.children ?: emptyList()).filterNotNull(),
            invoice = p.invoice ?: com.quickbooking.app.data.model.InvoiceDetails(),
            payment = p.payment ?: com.quickbooking.app.data.model.PaymentDetails()
        )
    }

    /** Synchronous in-memory lookup. Returns null when not loaded or not found. */
    fun cached(id: String): BookingProfile? {
        if (id.isBlank()) return null
        return cache.firstOrNull { it.id == id }
    }

    suspend fun all(): List<BookingProfile> {
        awaitLoad()
        return withContext(io) { mutex.withLock { cache } }
    }

    suspend fun get(id: String): BookingProfile? {
        if (id.isBlank()) return null
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                cache.firstOrNull { it.id == id }
            }
        }
    }

    suspend fun upsert(profile: BookingProfile): BookingProfile? {
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                if (loadFailedFlag) {
                    _storageError.value =
                        "Saved forms could not be loaded — edit refused to protect existing forms"
                    return@withLock null
                }
                val normalizedId = profile.id.ifBlank { UUID.randomUUID().toString() }
                val normalizedName = profile.name.trim().ifBlank { "Untitled Form" }
                val updated = profile.copy(
                    id = normalizedId,
                    name = normalizedName,
                    updatedAt = System.currentTimeMillis()
                )
                // Stable order: replace in place on edit, append on create.
                // (Previously sorted by updatedAt desc, so every save
                // reshuffled the Home list.)
                val existingIndex = cache.indexOfFirst { it.id == normalizedId }
                val next = if (existingIndex >= 0) {
                    cache.toMutableList().also { it[existingIndex] = updated }
                } else {
                    cache + updated
                }
                if (persistLocked(next)) updated else null
            }
        }
    }

    suspend fun duplicate(id: String): BookingProfile? {
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                if (loadFailedFlag) return@withLock null
                val source = cache.firstOrNull { it.id == id } ?: return@withLock null
                val copy = source.copy(
                    id = UUID.randomUUID().toString(),
                    name = "${source.name.trim()} Copy",
                    updatedAt = System.currentTimeMillis()
                )
                val next = cache + copy
                if (persistLocked(next)) copy else null
            }
        }
    }

    suspend fun delete(id: String): Boolean {
        awaitLoad()
        return withContext(io) {
            mutex.withLock {
                if (loadFailedFlag) return@withLock false
                val next = cache.filterNot { it.id == id }
                if (next.size == cache.size) return@withLock false
                persistLocked(next)
            }
        }
    }

    private suspend fun persistLocked(next: List<BookingProfile>): Boolean {
        return runCatching {
            val previousRaw = blob.read(PROFILES_KEY)
            if (!previousRaw.isNullOrBlank()) {
                runCatching { blob.write(BACKUP_KEY, previousRaw) }
            }
            val json = gson.toJson(next)
            val cipherText = crypto.encrypt(json)
            blob.write(PROFILES_KEY, cipherText)
            cache = next
            _profiles.value = next
            _storageError.value = null
            loadFailedFlag = false
            _loadFailed.value = false
            true
        }.getOrElse { ex ->
            _storageError.value = "Failed to save form: ${ex.message ?: "storage error"}"
            false
        }
    }

    fun acknowledgeStorageError() {
        _storageError.value = null
    }

    companion object {
        private const val PROFILES_KEY = "profiles_v1"
        private const val BACKUP_KEY = "profiles_v1_backup"
    }
}
