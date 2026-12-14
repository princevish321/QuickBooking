package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.SlotConfigStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

private class UserIdPlainCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * IRCTC User-ID change persistence at the store layer: upserting the same
 * form id with a new username/password must round-trip exactly (no field
 * merge reverting to the old identity), matching what the slot gate reads
 * via profiles.reload() + cached().
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UserIdPersistenceTest {

    private fun profile(id: String, username: String, password: String) = BookingProfile(
        id = id,
        name = "ID Change",
        journey = Journey(
            fromCode = "LNL",
            toCode = "TNA",
            date = Validation.formatDate(LocalDate.now().plusDays(3)),
            travelClass = "2S",
            quota = "GENERAL (GN)",
            trainNumber = "11010",
            username = username,
            password = password
        )
    )

    private val dispatcher = StandardTestDispatcher()

    @Test
    fun changedIrctcIdPersistsAndReloads() = runTest(dispatcher) {
        val store = ProfileStore(
            InMemoryBlobStore(), UserIdPlainCipher(), dispatcher
        )
        val created = store.upsert(profile("form-1", "raahulvis", "oldPass1"))!!
        advanceUntilIdle()

        // Change ONLY the IRCTC credentials on the same form id (the exact
        // user report: edited ID must stick after Save + reopen).
        val edited = created.copy(
            journey = created.journey.copy(username = "Mahavir095", password = "newPass9")
        )
        store.upsert(edited)
        advanceUntilIdle()

        val reloaded = store.get("form-1")!!
        assertEquals("Mahavir095", reloaded.journey.username)
        assertEquals("newPass9", reloaded.journey.password)
        // Slot gate path: reload() then synchronous cache read.
        store.reload()
        advanceUntilIdle()
        assertEquals("Mahavir095", store.cached("form-1")?.journey?.username)
        assertEquals("newPass9", store.cached("form-1")?.journey?.password)
    }

    @Test
    fun stableOrderAcrossEditsSavesAndRestart() = runTest(dispatcher) {
        val blob = InMemoryBlobStore()
        val store = ProfileStore(blob, UserIdPlainCipher(), dispatcher)
        val a = store.upsert(profile("form-a", "raahulvis", "pass-a"))!!
        advanceUntilIdle()
        val b = store.upsert(profile("form-b", "Mahavir095", "pass-b"))!!
        advanceUntilIdle()
        assertEquals(listOf(a.id, b.id), store.all().map { it.id })

        // Editing + saving A (the reported card-jumping bug) must NOT
        // re-sort the list by updatedAt.
        store.upsert(a.copy(journey = a.journey.copy(username = "editedUser")))
        advanceUntilIdle()
        assertEquals(listOf(a.id, b.id), store.all().map { it.id })

        // Duplicate appends at the end (creation order), edit of B in place.
        val copy = store.duplicate(b.id)!!
        advanceUntilIdle()
        assertEquals(listOf(a.id, b.id, copy.id), store.all().map { it.id })
        store.upsert(b.copy(journey = b.journey.copy(username = "editedB")))
        advanceUntilIdle()
        assertEquals(listOf(a.id, b.id, copy.id), store.all().map { it.id })

        // Restart (fresh store over the same blob) preserves the order.
        val restarted = ProfileStore(blob, UserIdPlainCipher(), dispatcher)
        restarted.awaitLoad()
        advanceUntilIdle()
        assertEquals(listOf(a.id, b.id, copy.id), restarted.all().map { it.id })
    }

    @Test
    fun slotResolvesUpdatedCredentialsByStableFormId() = runTest(dispatcher) {
        val store = ProfileStore(InMemoryBlobStore(), UserIdPlainCipher(), dispatcher)
        val slotConfigs = SlotConfigStore(
            InMemoryBlobStore(), UserIdPlainCipher(), dispatcher
        )
        val created = store.upsert(profile("form-1", "raahulvis", "pass-old"))!!
        advanceUntilIdle()
        slotConfigs.bindForm(2, created.id, created.name)
        advanceUntilIdle()

        // Edit credentials on the SAME formId (what Save does).
        val edited = created.copy(
            journey = created.journey.copy(username = "Mahavir095", password = "pass-new")
        )
        store.upsert(edited)
        advanceUntilIdle()
        slotConfigs.reload()
        advanceUntilIdle()

        // Slot binding is by formId only: same binding, fresh credentials.
        assertEquals(created.id, slotConfigs.cached(2).formId)
        val resolved = store.cached(slotConfigs.cached(2).formId)!!
        assertEquals("Mahavir095", resolved.journey.username)
        assertEquals("pass-new", resolved.journey.password)
    }

    @Test
    fun manualRenameDoesNotShrinkOtherFields() = runTest(dispatcher) {
        val store = ProfileStore(
            InMemoryBlobStore(), UserIdPlainCipher(), dispatcher
        )
        val created = store.upsert(profile("form-2", "raahulvis", "oldPass1"))!!
        advanceUntilIdle()
        val edited = created.copy(
            journey = created.journey.copy(username = "brandnewuser", password = "")
        )
        store.upsert(edited)
        advanceUntilIdle()
        val reloaded = store.get("form-2")!!
        assertEquals("brandnewuser", reloaded.journey.username)
        assertEquals("", reloaded.journey.password)
        assertEquals("LNL", reloaded.journey.fromCode)
        assertEquals("11010", reloaded.journey.trainNumber)
    }
}
