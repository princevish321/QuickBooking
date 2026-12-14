package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.SelectedTrain
import com.quickbooking.app.domain.Validation
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.slots.IdentityGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

private class CredentialPlainCipher : TextCipher {
    override fun encrypt(plainText: String): String = plainText
    override fun decrypt(cipherText: String): String = cipherText
}

/**
 * IRCTC credential editing at the FORM EDITOR layer (the reported bug):
 * manual Username/Password edits and Saved-ID dropdown picks must become
 * the form's authoritative credentials on Save and across reload — never
 * reverted by the async saved-ID password autofill.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FormCredentialTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun profile(username: String, password: String) = BookingProfile(
        name = "Creds",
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

    private class Fixture(
        val store: ProfileStore,
        val ids: IrctcIdStore,
        val vm: FormEditorViewModel,
        val profileId: String
    )

    private suspend fun TestScope.newFixture(): Fixture {
        val store = ProfileStore(InMemoryBlobStore(), CredentialPlainCipher(), dispatcher)
        val ids = IrctcIdStore(InMemoryBlobStore(), CredentialPlainCipher(), dispatcher)
        ids.save("raahulvis", "pass-raahul")
        ids.save("Mahavir095", "pass-mahavir")
        val saved = store.upsert(profile("raahulvis", "pass-raahul"))!!
        advanceUntilIdle()
        val vm = FormEditorViewModel(saved.id, null, store, ids)
        advanceUntilIdle()
        return Fixture(store, ids, vm, saved.id)
    }

    @Test
    fun manualUsernameAndPasswordEditsPersistOnSave() = runTest(dispatcher) {
        val f = newFixture()
        f.vm.setUsername("brandnewuser")
        f.vm.setPassword("manualpass42")
        advanceUntilIdle()
        f.vm.save()
        advanceUntilIdle()

        val reloaded = f.store.get(f.profileId)!!
        assertEquals("brandnewuser", reloaded.journey.username)
        assertEquals("manualpass42", reloaded.journey.password)
        // The previously saved identity must NOT be overwritten by the rename.
        assertEquals("pass-raahul", f.ids.find("raahulvis")?.password)
    }

    @Test
    fun dropdownSelectionPersistsNewIdAndItsPassword() = runTest(dispatcher) {
        val f = newFixture()
        // Simulate Saved IRCTC IDs dropdown pick (onSelected -> setUsername).
        f.vm.setUsername("Mahavir095")
        advanceUntilIdle()
        assertEquals("Mahavir095", f.vm.state.value.profile.journey.username)
        assertEquals("pass-mahavir", f.vm.state.value.profile.journey.password)

        f.vm.save()
        advanceUntilIdle()
        val reloaded = f.store.get(f.profileId)!!
        assertEquals("Mahavir095", reloaded.journey.username)
        assertEquals("pass-mahavir", reloaded.journey.password)
    }

    @Test
    fun manualPasswordEditIsNeverOverwrittenByPendingAutofill() = runTest(dispatcher) {
        val f = newFixture()
        // Pick dropdown ID, then immediately type a different password
        // BEFORE the async saved-ID lookup completes (the race).
        f.vm.setUsername("Mahavir095")
        f.vm.setPassword("mine-typed")
        advanceUntilIdle()
        assertEquals("Mahavir095", f.vm.state.value.profile.journey.username)
        assertEquals("mine-typed", f.vm.state.value.profile.journey.password)

        f.vm.save()
        advanceUntilIdle()
        val reloaded = f.store.get(f.profileId)!!
        assertEquals("mine-typed", reloaded.journey.password)
        assertEquals("Mahavir095", reloaded.journey.username)
    }

    @Test
    fun manualRenameClearsPreviousAccountsPassword() = runTest(dispatcher) {
        val f = newFixture()
        assertEquals("pass-raahul", f.vm.state.value.profile.journey.password)
        // Rename to a username with no saved identity, untouched password:
        // the old account's password must be cleared, not carried over.
        f.vm.setUsername("someoneelse")
        advanceUntilIdle()
        assertEquals("someoneelse", f.vm.state.value.profile.journey.username)
        assertEquals("", f.vm.state.value.profile.journey.password)
    }

    @Test
    fun trainSelectionPreservesUnsavedCredentialEdits() = runTest(dispatcher) {
        val f = newFixture()
        // Unsaved credential edits in the editor...
        f.vm.setUsername("brandnewuser")
        f.vm.setPassword("manualpass42")
        advanceUntilIdle()
        // ...must survive returning from Availability with a train pick
        // (previously disk-wins applyTrainSelection reverted them).
        f.vm.applyTrainSelection(
            f.profileId,
            SelectedTrain(number = "12126", name = "PRAGATI EXPRESS", travelClass = "2S")
        )
        advanceUntilIdle()
        val inState = f.vm.state.value.profile
        assertEquals("brandnewuser", inState.journey.username)
        assertEquals("manualpass42", inState.journey.password)
        assertEquals("12126", inState.journey.trainNumber)
        val stored = f.store.get(f.profileId)!!
        assertEquals("brandnewuser", stored.journey.username)
        assertEquals("manualpass42", stored.journey.password)
        assertEquals("12126", stored.journey.trainNumber)
    }

    @Test
    fun identityGuardIsCaseInsensitive() {
        assertFalse(IdentityGuard.shouldResetCookies("Mahavir095", "mahavir095"))
        assertFalse(IdentityGuard.shouldResetCookies("mahavir095", "MAHAVIR095"))
        assertEquals(true, IdentityGuard.shouldResetCookies("raahulvis", "Mahavir095"))
    }
}
