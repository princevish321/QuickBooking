package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.ui.profile.FormEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

private class ReversibleTestCipher : TextCipher {
    override fun encrypt(plainText: String): String =
        Base64.getEncoder().encodeToString(plainText.toByteArray(Charsets.UTF_8))

    override fun decrypt(cipherText: String): String =
        String(Base64.getDecoder().decode(cipherText), Charsets.UTF_8)
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SavedFormPersistenceTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun saveReopenAndEditPersistsExactFieldsAcrossStoreRecreation() = runTest(testDispatcher) {
        val blob = InMemoryBlobStore()
        val cipher = ReversibleTestCipher()
        val store1 = ProfileStore(blob, cipher, testDispatcher)
        val ids1 = IrctcIdStore(blob, cipher, testDispatcher)
        val editor1 = FormEditorViewModel("new", "TEST_FORM", store1, ids1)

        editor1.setName("TEST_FORM")
        editor1.setFrom("NDLS", "NEW DELHI")
        editor1.setTo("CNB", "KANPUR CENTRAL")
        editor1.setDate("15-12-2026")
        editor1.setClass("3A")
        editor1.setQuota("TATKAL (TQ)")
        editor1.setTrain("12302", "HOWRAH RAJDHANI")
        editor1.setMobile("9876543210")
        editor1.setUsername("irctc_user1")
        editor1.setPassword("secret123")
        editor1.updatePassenger(0, Passenger(name = "Aarav Sharma", age = 29, gender = "Male", berth = "Lower"))
        editor1.addPassenger()
        editor1.updatePassenger(1, Passenger(name = "Meera Sharma", age = 26, gender = "Female", berth = "Side Lower"))
        editor1.addChild()
        editor1.updateChild(0, Passenger(name = "Vivaan", age = 3, gender = "Male"))
        editor1.setGstin("27AAAAA0000A1Z5")

        val saveJob = editor1.save()
        advanceUntilIdle()
        saveJob.join()

        val savedId = editor1.state.value.profile.id
        assertTrue(savedId.isNotBlank())

        // Simulate app restart with fresh ProfileStore & ViewModel over same persisted blob
        val store2 = ProfileStore(blob, cipher, testDispatcher)
        val ids2 = IrctcIdStore(blob, cipher, testDispatcher)
        store2.awaitLoad()
        val reloadedList = store2.all()
        assertEquals(1, reloadedList.size)

        val editor2 = FormEditorViewModel(savedId, null, store2, ids2)
        advanceUntilIdle()

        val loadedState = editor2.state.value
        assertFalse(loadedState.isLoading)
        assertTrue(loadedState.isEditMode)
        val loaded = loadedState.profile
        assertEquals("TEST_FORM", loaded.name)
        assertEquals("NDLS", loaded.journey.fromCode)
        assertEquals("CNB", loaded.journey.toCode)
        assertEquals("15-12-2026", loaded.journey.date)
        assertEquals("3A", loaded.journey.travelClass)
        assertEquals("TATKAL (TQ)", loaded.journey.quota)
        assertEquals("12302", loaded.journey.trainNumber)
        assertEquals("HOWRAH RAJDHANI", loaded.journey.trainName)
        assertEquals(2, loaded.passengers.size)
        assertEquals("Aarav Sharma", loaded.passengers[0].name)
        assertEquals("Meera Sharma", loaded.passengers[1].name)
        assertEquals(1, loaded.children.size)
        assertEquals("27AAAAA0000A1Z5", loaded.invoice.gstin)

        // Edit and verify re-persisted update
        editor2.setClass("2A")
        editor2.save().join()
        advanceUntilIdle()

        val store3 = ProfileStore(blob, cipher, testDispatcher)
        val afterEdit = store3.get(savedId)
        assertNotNull(afterEdit)
        assertEquals("2A", afterEdit!!.journey.travelClass)
    }

    @Test
    fun switchingBetweenTwoSavedFormsDoesNotLeakFields() = runTest(testDispatcher) {
        val blob = InMemoryBlobStore()
        val cipher = ReversibleTestCipher()
        val store = ProfileStore(blob, cipher, testDispatcher)
        val ids = IrctcIdStore(blob, cipher, testDispatcher)

        val vm = FormEditorViewModel("new", "FormA", store, ids)
        vm.setFrom("CSMT", "MUMBAI CSMT")
        vm.setTo("PUNE", "PUNE JN")
        vm.setDate("20-12-2026")
        vm.setUsername("userA")
        vm.updatePassenger(0, Passenger(name = "Rohan", age = 31, gender = "Male"))
        vm.save().join()
        val idA = vm.state.value.profile.id

        vm.bind("new", "FormB")
        vm.setFrom("MAS", "MGR CHENNAI CTRL")
        vm.setTo("SBC", "KSR BENGALURU")
        vm.setDate("21-12-2026")
        vm.setUsername("userB")
        vm.updatePassenger(0, Passenger(name = "Divya", age = 28, gender = "Female"))
        vm.save().join()
        val idB = vm.state.value.profile.id
        advanceUntilIdle()

        vm.bind(idA, forceReload = true)
        advanceUntilIdle()
        assertEquals("FormA", vm.state.value.profile.name)
        assertEquals("CSMT", vm.state.value.profile.journey.fromCode)
        assertEquals("PUNE", vm.state.value.profile.journey.toCode)
        assertEquals("Rohan", vm.state.value.profile.passengers[0].name)

        vm.bind(idB, forceReload = true)
        advanceUntilIdle()
        assertEquals("FormB", vm.state.value.profile.name)
        assertEquals("MAS", vm.state.value.profile.journey.fromCode)
        assertEquals("SBC", vm.state.value.profile.journey.toCode)
        assertEquals("Divya", vm.state.value.profile.passengers[0].name)
    }
}
