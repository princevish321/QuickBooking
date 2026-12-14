package com.quickbooking.app.data.local

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.MasterPassenger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Counts of records actually merged by [BackupManager.importBackupJson]. */
data class ImportResult(
    val profileCount: Int = 0,
    val idCount: Int = 0,
    val passengerCount: Int = 0
)

/**
 * Builds / merges the plain-JSON backup payload (encryption is [BackupCodec]'s job).
 * Payload: {"v":1,"exportedAt":<ms>,"profiles":[...BookingProfile...],
 * "irctcIds":[...IrctcIdentity...],"masterPassengers":[...MasterPassenger...]}.
 * Import merges by upsert (profile id, IRCTC username case-insensitive, master id),
 * so re-importing the same file is idempotent. All work runs on [ioDispatcher].
 */
class BackupManager(
    private val profiles: ProfileStore,
    private val irctcIds: IrctcIdStore,
    private val library: PassengerLibraryStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val gson = Gson()

    suspend fun exportBackupJson(): String = withContext(ioDispatcher) {
        // Await each store so a just-launched Backup screen never exports empties.
        runCatching { profiles.awaitLoad() }
        runCatching { irctcIds.awaitLoad() }
        runCatching { library.awaitLoad() }

        val profileList = runCatching { profiles.all() }.getOrDefault(emptyList())
        val idList = irctcIds.identities.value
        val masterList = runCatching { library.all() }.getOrDefault(emptyList())

        val root = JsonObject().apply {
            addProperty("v", 1)
            addProperty("exportedAt", System.currentTimeMillis())
            add("profiles", gson.toJsonTree(profileList))
            add("irctcIds", gson.toJsonTree(idList))
            add("masterPassengers", gson.toJsonTree(masterList))
        }
        root.toString()
    }

    suspend fun importBackupJson(json: String): Result<ImportResult> = withContext(ioDispatcher) {
        runCatching {
            val rootEl = JsonParser.parseString(json.trim())
            require(rootEl.isJsonObject) { "Backup file is not a QuickBooking backup" }
            val root = rootEl.asJsonObject

            var profileCount = 0
            root.getAsJsonArrayOrNull("profiles")?.forEach { el ->
                val profile = runCatching { gson.fromJson(el, BookingProfile::class.java) }.getOrNull()
                    ?: return@forEach
                if (profiles.upsert(profile) != null) profileCount++
            }

            var idCount = 0
            root.getAsJsonArrayOrNull("irctcIds")?.forEach { el ->
                val identity = runCatching { gson.fromJson(el, IrctcIdentity::class.java) }.getOrNull()
                    ?: return@forEach
                if (identity.username.isNotBlank() && identity.password.isNotBlank() &&
                    irctcIds.save(identity.username, identity.password)
                ) {
                    idCount++
                }
            }

            var passengerCount = 0
            root.getAsJsonArrayOrNull("masterPassengers")?.forEach { el ->
                val master = runCatching { gson.fromJson(el, MasterPassenger::class.java) }.getOrNull()
                    ?: return@forEach
                if (library.upsert(master) != null) passengerCount++
            }

            ImportResult(
                profileCount = profileCount,
                idCount = idCount,
                passengerCount = passengerCount
            )
        }
    }

    private fun JsonObject.getAsJsonArrayOrNull(name: String) =
        runCatching {
            val el = get(name)
            if (el != null && el.isJsonArray) el.asJsonArray else null
        }.getOrNull()
}
