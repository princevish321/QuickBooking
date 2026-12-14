package com.quickbooking.app

import com.google.gson.Gson
import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Journey
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.webview.AutoFillEngine
import com.quickbooking.app.ui.webview.AutoFillScript
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

private class WalletTestCipher : TextCipher {
    override fun encrypt(plainText: String): String =
        Base64.getEncoder().encodeToString(plainText.toByteArray(Charsets.UTF_8))

    override fun decrypt(cipherText: String): String =
        String(Base64.getDecoder().decode(cipherText), Charsets.UTF_8)
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WalletPaymentTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun eWalletsListCoversAllRequiredProviders() {
        assertEquals(
            listOf(
                "Mobikwik Wallet",
                "Amazon Pay Wallet",
                "Paytm Wallet",
                "Freecharge Wallet",
                "Airtel Money",
                "PayZapp Wallet",
                "JioMoney Wallet",
                "Ola Money",
                "Other wallet",
                "PhonePe Wallet",
                "IRCTC eWallet"
            ),
            BookingOptions.E_WALLETS
        )
        // Default provider stays the first entry (existing saved forms rely on it).
        assertEquals("Mobikwik Wallet", PaymentDetails().eWallet)
        assertEquals(BookingOptions.E_WALLETS.first(), PaymentDetails().eWallet)
    }

    @Test
    fun paymentDetailsWalletDefaultsAndOldJsonCompat() {
        val def = PaymentDetails()
        assertEquals("", def.walletUsername)
        assertEquals("", def.walletPassword)
        assertFalse(def.walletAutoConfirm)

        val gson = Gson()
        val withWallet = def.copy(
            method = "CASH_CARD",
            eWallet = "Airtel Money",
            walletUsername = "9812345678",
            walletPassword = "walletsecret",
            walletAutoConfirm = true
        )
        val restored = gson.fromJson(gson.toJson(withWallet), PaymentDetails::class.java)
        assertEquals(withWallet, restored)

        // Old saved JSON without the new wallet fields decodes with defaults.
        val oldJson = """{"method":"CASH_CARD","eWallet":"Amazon Pay Wallet","walletUsername":"a@b.com"}"""
        val oldDecoded = gson.fromJson(oldJson, PaymentDetails::class.java)
        assertEquals("Amazon Pay Wallet", oldDecoded.eWallet)
        assertEquals("a@b.com", oldDecoded.walletUsername)
        assertEquals("", oldDecoded.walletPassword)
        assertFalse(oldDecoded.walletAutoConfirm)
    }

    @Test
    fun walletPredicatesAndBadgeLabel() {
        assertTrue(BookingOptions.requiresWalletFields("CASH_CARD"))
        assertFalse(BookingOptions.requiresWalletFields("E_WALLET"))
        assertTrue(BookingOptions.isWalletPaymentMethod("CASH_CARD"))
        assertTrue(BookingOptions.isWalletPaymentMethod("Wallets / Cash Card"))
        assertTrue(BookingOptions.isWalletPaymentMethod("E_WALLET"))
        assertTrue(BookingOptions.isWalletPaymentMethod("IRCTC E-WALLET"))
        assertFalse(BookingOptions.isWalletPaymentMethod("UPI_VPA"))

        assertEquals("Freecharge Wallet", BookingOptions.walletBadgeLabel("CASH_CARD", "Freecharge Wallet"))
        assertEquals("Wallet", BookingOptions.walletBadgeLabel("CASH_CARD", " "))
        assertEquals("IRCTC eWallet", BookingOptions.walletBadgeLabel("E_WALLET", "Mobikwik Wallet"))
        assertEquals("", BookingOptions.walletBadgeLabel("UPI_VPA", "Mobikwik Wallet"))
    }

    @Test
    fun payloadMapsCashCardWalletFields() {
        val profile = BookingProfile(
            journey = Journey(
                paymentMethod = "CASH_CARD",
                paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[0]
            ),
            payment = PaymentDetails(
                method = "CASH_CARD",
                eWallet = "Amazon Pay Wallet",
                walletUsername = "  user@example.com ",
                walletPassword = "walletsecret",
                walletAutoConfirm = true
            )
        )
        val payload = BookingPayloadBuilder.fromProfile(profile)
        assertEquals("CASH_CARD", payload.paymentMethodKey)
        assertEquals("Wallets / Cash Card", payload.paymentMethodLabel)
        // Wallet methods must use the non-BHIM passenger radio (code 0).
        assertEquals(0, payload.paymentModeCode)
        assertEquals("Amazon Pay Wallet", payload.eWallet)
        assertEquals("user@example.com", payload.walletUser)
        assertEquals("walletsecret", payload.walletPass)
        assertTrue(payload.walletAutoConfirm)

        val json = BookingPayloadBuilder.toJson(payload)
        assertTrue(json.contains("\"eWallet\":\"Amazon Pay Wallet\""))
        assertTrue(json.contains("\"walletUser\":\"user@example.com\""))
        assertTrue(json.contains("\"walletAutoConfirm\":true"))
    }

    @Test
    fun payloadMapsIrctcEwalletTransactionPassword() {
        val profile = BookingProfile(
            journey = Journey(
                paymentMethod = "E_WALLET",
                paymentMode = BookingOptions.PASSENGER_PAYMENT_MODES[0]
            ),
            payment = PaymentDetails(
                method = "E_WALLET",
                staticPassword = "txnsecret1",
                walletAutoConfirm = true
            )
        )
        val payload = BookingPayloadBuilder.fromProfile(profile)
        assertEquals("E_WALLET", payload.paymentMethodKey)
        assertEquals("IRCTC eWallet", payload.paymentMethodLabel)
        assertEquals(0, payload.paymentModeCode)
        assertEquals("txnsecret1", payload.staticPassword)
        assertTrue(payload.walletAutoConfirm)
    }

    @Test
    fun gatewayHostsIncludeWalletCheckoutHostsAndRejectSpoofs() {
        assertTrue(AutoFillEngine.isPaymentGatewayRoute("https://www.amazon.in/ap/signin"))
        assertTrue(AutoFillEngine.isPaymentGatewayRoute("https://amazonpay.amazon.in/pay"))
        assertTrue(AutoFillEngine.isPaymentGatewayRoute("https://walletapi.mobikwik.com/login"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://www.amazon.in.evil.com/ap/signin"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://evilamazon.in/ap/signin"))
        assertFalse(AutoFillEngine.isPaymentGatewayRoute("https://www.irctc.co.in/nget/payment/bkgpaymentoptions"))
    }

    @Test
    fun formPersistsWalletProviderCredentialsAndDuplicate() = runTest(dispatcher) {
        val blob = InMemoryBlobStore()
        val cipher = WalletTestCipher()
        val store = ProfileStore(blob, cipher, dispatcher)
        val ids = IrctcIdStore(blob, cipher, dispatcher)
        val editor = FormEditorViewModel("new", "WALLET_FORM", store, ids)

        editor.setName("WALLET_FORM")
        editor.setFrom("LNL", "LONAVALA")
        editor.setTo("TNA", "THANE")
        editor.setDate("15-12-2026")
        editor.setClass("3A")
        editor.setQuota("TATKAL (TQ)")
        editor.setTrain("11302", "UDYAN EXP")
        editor.setPaymentMethod("CASH_CARD")
        editor.setEWallet("Freecharge Wallet")
        editor.setWalletUsername("9812345678")
        editor.setWalletPassword("walletsecret")
        editor.setWalletAutoConfirm(true)

        val saveJob = editor.save()
        advanceUntilIdle()
        saveJob.join()
        val savedId = editor.state.value.profile.id
        assertTrue(savedId.isNotBlank())

        // Simulated restart: fresh store over the same encrypted blob.
        val store2 = ProfileStore(blob, cipher, dispatcher)
        store2.awaitLoad()
        val reloaded = store2.get(savedId)
        assertEquals("CASH_CARD", reloaded?.payment?.method)
        assertEquals("Freecharge Wallet", reloaded?.payment?.eWallet)
        assertEquals("9812345678", reloaded?.payment?.walletUsername)
        assertEquals("walletsecret", reloaded?.payment?.walletPassword)
        assertTrue(reloaded?.payment?.walletAutoConfirm == true)
        // Non-UPI method flips the passenger payment mode to the cards/wallets radio.
        assertEquals(BookingOptions.PASSENGER_PAYMENT_MODES[0], reloaded?.journey?.paymentMode)

        // Duplicate carries the wallet fields untouched.
        val copy = store2.duplicate(savedId)
        assertEquals(reloaded?.payment, copy?.payment)

        // IRCTC eWallet variant persists transaction password + auto-confirm.
        val editor2 = FormEditorViewModel(savedId, null, store2, ids)
        advanceUntilIdle()
        editor2.setPaymentMethod("E_WALLET")
        editor2.setStaticPassword("txnsecret1")
        editor2.setWalletAutoConfirm(false)
        val saveJob2 = editor2.save()
        advanceUntilIdle()
        saveJob2.join()

        val store3 = ProfileStore(blob, cipher, dispatcher)
        store3.awaitLoad()
        val ewallet = store3.get(savedId)
        assertEquals("E_WALLET", ewallet?.payment?.method)
        assertEquals("txnsecret1", ewallet?.payment?.staticPassword)
        assertFalse(ewallet?.payment?.walletAutoConfirm == true)
        assertEquals("IRCTC eWallet", BookingOptions.walletBadgeLabel(ewallet?.payment?.method, ewallet?.payment?.eWallet))
    }

    @Test
    fun autoFillScriptCarriesWalletGatewayAnchors() {
        val profile = BookingProfile(
            payment = PaymentDetails(method = "CASH_CARD", eWallet = "Amazon Pay Wallet")
        )
        val script = AutoFillScript.build(BookingPayloadBuilder.fromProfile(profile))
        // Passenger page: non-BHIM (cards/netbanking/wallets) radio needles.
        assertTrue(script.contains("CARDS, NET BANKING"))
        // Downstream Mobikwik (reference mobikwik_wallet.js selectors).
        assertTrue(script.contains("handleMobikwikWalletGateway"))
        assertTrue(script.contains("#logininput"))
        assertTrue(script.contains("#signinFrm"))
        // Downstream Amazon Pay (reference amazonpay_wallet.js selectors).
        assertTrue(script.contains("handleAmazonPayWalletGateway"))
        assertTrue(script.contains("#ap_email_login"))
        assertTrue(script.contains("#ap_password"))
        assertTrue(script.contains("#signInSubmit"))
        assertTrue(script.contains("pmts-button-input"))
        assertTrue(script.contains("#apay-page-content"))
        assertTrue(script.contains("www.amazon.in"))
        // IRCTC eWallet auto-confirm (reference autofillEwallet).
        assertTrue(script.contains("ewallet-action-button--primary"))
        assertTrue(script.contains("walletAutoConfirm"))
        assertTrue(script.contains("Wallets / Cash Card"))
        assertTrue(script.contains("IRCTC eWallet"))
        // ES2018-only guardrail shared with the parity tests.
        assertFalse(script.contains("?."))
        assertFalse(script.contains("??"))
    }
}
