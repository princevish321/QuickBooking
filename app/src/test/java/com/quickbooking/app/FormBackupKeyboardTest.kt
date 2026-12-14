package com.quickbooking.app

import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.ui.profile.FormEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

private class BackupKeyboardCipher : TextCipher {
    override fun encrypt(plainText: String): String =
        Base64.getEncoder().encodeToString(plainText.toByteArray(Charsets.UTF_8))

    override fun decrypt(cipherText: String): String =
        String(Base64.getDecoder().decode(cipherText), Charsets.UTF_8)
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FormBackupKeyboardTest {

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
    fun backupFieldsSurviveViewModelSaveAndStoreRecreation() = runTest(testDispatcher) {
        val blob = InMemoryBlobStore()
        val cipher = BackupKeyboardCipher()
        val store1 = ProfileStore(blob, cipher, testDispatcher)
        val ids1 = IrctcIdStore(blob, cipher, testDispatcher)
        val editor1 = FormEditorViewModel("new", "BACKUP_FORM", store1, ids1)

        editor1.setBackupTrain("16554", "HAMPI EXP")
        editor1.setBackupClasses("3E, SL")
        editor1.setFallbackAutoSwitch(true)

        // Editing only the number must NOT erase the previously set name.
        editor1.setBackupTrain("22655")
        val beforeSave = editor1.state.value.profile.journey
        assertEquals("22655", beforeSave.backupTrainNumber)
        assertEquals("HAMPI EXP", beforeSave.backupTrainName)
        assertEquals("3E, SL", beforeSave.backupClasses)
        assertEquals(true, beforeSave.fallbackAutoSwitch)

        val saveJob = editor1.save()
        advanceUntilIdle()
        saveJob.join()
        val savedId = editor1.state.value.profile.id
        assertTrue(savedId.isNotBlank())

        // App restart: fresh store + editor over the same persisted blob.
        val store2 = ProfileStore(blob, cipher, testDispatcher)
        val ids2 = IrctcIdStore(blob, cipher, testDispatcher)
        store2.awaitLoad()
        val reloaded = store2.get(savedId)
        assertNotNull(reloaded)
        assertEquals("22655", reloaded!!.journey.backupTrainNumber)
        assertEquals("HAMPI EXP", reloaded.journey.backupTrainName)
        assertEquals("3E, SL", reloaded.journey.backupClasses)
        assertEquals(true, reloaded.journey.fallbackAutoSwitch)

        val editor2 = FormEditorViewModel(savedId, null, store2, ids2)
        advanceUntilIdle()
        val loadedJourney = editor2.state.value.profile.journey
        assertEquals("22655", loadedJourney.backupTrainNumber)
        assertEquals("HAMPI EXP", loadedJourney.backupTrainName)
        assertEquals("3E, SL", loadedJourney.backupClasses)
        assertEquals(true, loadedJourney.fallbackAutoSwitch)
    }

    @Test
    fun backupFieldsSurviveDirectStoreRoundTrip() = runTest(testDispatcher) {
        val blob = InMemoryBlobStore()
        val cipher = BackupKeyboardCipher()
        val store1 = ProfileStore(blob, cipher, testDispatcher)

        val profile = BookingProfile(
            name = "DIRECT_BACKUP",
            journey = Journey(
                backupTrainNumber = "16554",
                backupTrainName = "HAMPI EXP",
                backupClasses = "3E, SL",
                fallbackAutoSwitch = true
            )
        )
        val saved = store1.upsert(profile)
        assertNotNull(saved)

        val store2 = ProfileStore(blob, cipher, testDispatcher)
        val reloaded = store2.get(profile.id)
        assertNotNull(reloaded)
        assertEquals("16554", reloaded!!.journey.backupTrainNumber)
        assertEquals("HAMPI EXP", reloaded.journey.backupTrainName)
        assertEquals("3E, SL", reloaded.journey.backupClasses)
        assertEquals(true, reloaded.journey.fallbackAutoSwitch)
    }

    @Test
    fun editorScrollsFieldsAboveKeyboard() {
        val editor = java.io.File(
            "src/main/java/com/quickbooking/app/ui/profile/FormEditorScreen.kt"
        ).readText()
        assertTrue("pager page lifts above IME", editor.contains(".imePadding()"))
        assertTrue("bring-into-view requester wired", editor.contains("BringIntoViewRequester"))
        assertTrue("bring-into-view modifier wired", editor.contains("bringIntoViewRequester"))
        assertTrue("focus scroll waits for IME settle", editor.contains("delay(120"))
        assertTrue("form fields route through keyboard-aware wrapper", editor.contains("FormGlassTextField("))
        assertTrue("value fields route through keyboard-aware wrapper", editor.contains("FormGlassTextFieldValue("))
    }

    @Test
    fun oneTapPillMapsToBhimQrPhonePe() {
        val editor = java.io.File(
            "src/main/java/com/quickbooking/app/ui/profile/FormEditorScreen.kt"
        ).readText()
        assertTrue(
            "pill selects BHIM/UPI/USSD key",
            editor.contains("viewModel.setPaymentMethod(\"UPI_VPA\")")
        )
        assertTrue(
            "pill selects QR upi mode",
            editor.contains("viewModel.setUpiMode(\"Pay using QR\")")
        )
        assertTrue(
            "pill defaults gateway to PhonePe UPI",
            editor.contains("viewModel.setUpiMethod(\"PhonePe UPI\")")
        )
        assertTrue(
            "pill highlighted for BHIM + QR mode",
            editor.contains("activeMethod == \"UPI_VPA\" && payment.upiMode.trim() == \"Pay using QR\"")
        )
        assertTrue(
            "legacy SCAN_AND_PAY forms still highlight pill",
            editor.contains("activeMethod == \"SCAN_AND_PAY\"")
        )
        assertTrue(
            "SCAN_AND_PAY still offered in method groups",
            editor.contains("\"Other\" to listOf(\"NETBANKING\", \"CASH_CARD\", \"E_WALLET\", \"SCAN_AND_PAY\", \"COD\")")
        )
    }
}
