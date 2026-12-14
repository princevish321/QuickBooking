package com.quickbooking.app

import com.google.gson.Gson
import com.quickbooking.app.data.local.InMemoryBlobStore
import com.quickbooking.app.data.local.UpiAppResolver
import com.quickbooking.app.data.local.IrctcIdStore
import com.quickbooking.app.data.local.ProfileStore
import com.quickbooking.app.data.local.TextCipher
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.PaymentDetails
import com.quickbooking.app.ui.profile.FormEditorViewModel
import com.quickbooking.app.ui.webview.BookingPayloadBuilder
import com.quickbooking.app.ui.webview.BookingWebViewManager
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Base64

private class ReversibleCipher : TextCipher {
    override fun encrypt(plainText: String): String =
        Base64.getEncoder().encodeToString(plainText.toByteArray(Charsets.UTF_8))

    override fun decrypt(cipherText: String): String =
        String(Base64.getDecoder().decode(cipherText), Charsets.UTF_8)
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class UpiDirectLaunchTest {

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
    fun paymentDetails_defaultPreferredUpiPackageIsEmpty_andGsonRoundTripPreserves() {
        val def = PaymentDetails()
        assertEquals("", def.preferredUpiPackage)

        val gson = Gson()
        val json = gson.toJson(def)
        val decoded = gson.fromJson(json, PaymentDetails::class.java)
        assertEquals("", decoded.preferredUpiPackage)

        // Backward compat: missing field in old JSON defaults to empty string.
        val oldJson = """{"method":"UPI_VPA","upiApp":"PhonePe","vpa":"a@upi"}"""
        val oldDecoded = gson.fromJson(oldJson, PaymentDetails::class.java)
        assertEquals("", oldDecoded.preferredUpiPackage)
        assertEquals("PhonePe", oldDecoded.upiApp)

        val withPkg = def.copy(preferredUpiPackage = "com.phonepe.app")
        val decoded2 = gson.fromJson(gson.toJson(withPkg), PaymentDetails::class.java)
        assertEquals("com.phonepe.app", decoded2.preferredUpiPackage)
    }

    @Test
    fun payloadBuilder_mapsPreferredUpiPackage() {
        val profile = BookingProfile(
            name = "t",
            payment = PaymentDetails(preferredUpiPackage = "com.google.android.apps.nbu.paisa.user")
        )
        val payload = BookingPayloadBuilder.fromProfile(profile)
        assertEquals("com.google.android.apps.nbu.paisa.user", payload.preferredUpiPackage)

        val json = BookingPayloadBuilder.toJson(payload)
        assertTrue(json.contains("\"preferredUpiPackage\":\"com.google.android.apps.nbu.paisa.user\""))
    }

    @Test
    fun isExternalPaymentSchemeUrl_coversUpiAndCommonSchemes() {
        val positives = listOf(
            "upi://pay?pa=x@y&pn=X&am=1",
            "intent://pay#Intent;scheme=upi;end",
            "tez://upi/pay?pa=x@y",
            "phonepe://pay",
            "paytmmp://pay",
            "gpay://upi/pay",
            "bhim://pay",
            "credpay://upi/pay",
            "tezupi://pay",
            "paytm://pay"
        )
        for (url in positives) {
            assertTrue("expected external scheme: $url", BookingWebViewManager.isExternalPaymentSchemeUrl(url))
        }

        val negatives = listOf(
            "https://www.irctc.co.in/nget/train-search",
            "http://example.com",
            "about:blank",
            "",
            "mailto:test@example.com"
        )
        for (url in negatives) {
            assertFalse("expected non-external: $url", BookingWebViewManager.isExternalPaymentSchemeUrl(url))
        }
    }

    @Test
    fun resolveDirectLaunchPackage_forcesOnlyWhenInstalledAndPaymentScheme() {
        val pkg = "com.phonepe.app"
        val isInstalled: (String) -> Boolean = { it == pkg }

        // upi:// + installed package -> force
        assertEquals(
            pkg,
            BookingWebViewManager.resolveDirectLaunchPackage(
                url = "upi://pay?pa=merchant@upi&pn=M&am=10",
                preferredPackage = pkg,
                isInstalled = isInstalled
            )
        )

        // intent:// (upi scheme) + installed package -> force
        assertEquals(
            pkg,
            BookingWebViewManager.resolveDirectLaunchPackage(
                url = "intent://pay?pa=merchant@upi#Intent;scheme=upi;package=com.other;end",
                preferredPackage = pkg,
                isInstalled = isInstalled
            )
        )

        // blank package -> no forcing
        assertNull(
            BookingWebViewManager.resolveDirectLaunchPackage(
                url = "upi://pay?pa=merchant@upi",
                preferredPackage = "",
                isInstalled = isInstalled
            )
        )

        // not installed -> no forcing
        assertNull(
            BookingWebViewManager.resolveDirectLaunchPackage(
                url = "upi://pay?pa=merchant@upi",
                preferredPackage = "com.missing.app",
                isInstalled = isInstalled
            )
        )

        // non-payment scheme -> no forcing
        assertNull(
            BookingWebViewManager.resolveDirectLaunchPackage(
                url = "https://www.irctc.co.in/nget/train-search",
                preferredPackage = pkg,
                isInstalled = isInstalled
            )
        )
    }

    @Test
    fun formEditorViewModel_setPreferredUpiPackagePersists() = runTest(testDispatcher) {
        val blob = InMemoryBlobStore()
        val cipher = ReversibleCipher()
        val store = ProfileStore(blob, cipher, testDispatcher)
        val ids = IrctcIdStore(blob, cipher, testDispatcher)
        val vm = FormEditorViewModel("new", "TEST", store, ids)

        vm.setPreferredUpiPackage("com.google.android.apps.nbu.paisa.user")
        assertEquals(
            "com.google.android.apps.nbu.paisa.user",
            vm.state.value.profile.payment.preferredUpiPackage
        )

        // Persists through save + reload
        val saveJob = vm.save()
        advanceUntilIdle()
        saveJob.join()

        val savedId = vm.state.value.profile.id
        val store2 = ProfileStore(blob, cipher, testDispatcher)
        store2.awaitLoad()
        val reloaded = store2.get(savedId)
        assertEquals("com.google.android.apps.nbu.paisa.user", reloaded?.payment?.preferredUpiPackage)

        // Clearing works
        val vm2 = FormEditorViewModel(savedId, null, store2, ids)
        advanceUntilIdle()
        vm2.setPreferredUpiPackage("")
        assertEquals("", vm2.state.value.profile.payment.preferredUpiPackage)
    }

    private fun loadManifest(): String {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/app/src/main/AndroidManifest.xml")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate AndroidManifest.xml for test")
    }

    @Test
    fun manifest_makesAllInstalledUpiHandlersVisible() {
        val manifest = loadManifest()
        assertTrue(
            "QUERY_ALL_PACKAGES is required for sideloaded UPI app discovery",
            manifest.contains("android.permission.QUERY_ALL_PACKAGES")
        )

        val explicitPackages = listOf(
            "com.google.android.apps.nbu.paisa.user",
            "com.phonepe.app",
            "net.one97.paytm",
            "com.naviapp",
            "com.nextbillion.groww",
            "com.dreamplug.androidapp",
            "com.snapwork.hdfc",
            "com.enstage.wibmo.hdfc",
            "in.org.npci.upiapp",
            "in.amazon.mShop.android.shopping",
            "com.whatsapp",
            "com.csam.icici.bank.imobile",
            "com.sbi.lotusintouch"
        )
        for (pkg in explicitPackages) {
            assertTrue(
                "Explicit <package> entry missing for $pkg",
                manifest.contains("android:name=\"$pkg\"")
            )
        }

        // A scheme-only upi intent with DEFAULT+BROWSABLE and no host/path so every
        // UPI handler matches, not just host-specific/browser ones.
        val intentBlocks = manifest.split("<intent>").drop(1).map { it.substringBefore("</intent>") }
        val genericUpi = intentBlocks.firstOrNull { block ->
            block.contains("android:scheme=\"upi\"") &&
                !block.contains("android:host=") &&
                !block.contains("android:path") &&
                block.contains("android.intent.action.VIEW") &&
                block.contains("android.intent.category.DEFAULT") &&
                block.contains("android.intent.category.BROWSABLE")
        }
        assertNotNull("Scheme-only upi query intent missing", genericUpi)

        // Pre-existing gateway scheme queries must remain intact.
        for (scheme in listOf("tez", "phonepe", "paytmmp", "credpay", "gpay", "bhim")) {
            assertTrue(
                "Existing <queries> scheme $scheme was removed",
                intentBlocks.any { it.contains("android:scheme=\"$scheme\"") }
            )
        }
    }

    @Test
    fun upiResolver_pureHelpersDeduplicateAndFilterStrictly() {
        assertTrue(UpiAppResolver.KNOWN_UPI_PACKAGES.containsAll(
            listOf(
                "com.google.android.apps.nbu.paisa.user",
                "com.phonepe.app",
                "net.one97.paytm",
                "com.naviapp",
                "com.nextbillion.groww",
                "com.dreamplug.androidapp",
                "com.snapwork.hdfc",
                "com.enstage.wibmo.hdfc",
                "in.org.npci.upiapp",
                "in.amazon.mShop.android.shopping",
                "com.whatsapp",
                "com.csam.icici.bank.imobile",
                "com.sbi.lotusintouch"
            )
        ))

        assertEquals(
            listOf("a", "b", "c", "d"),
            UpiAppResolver.mergeUpiPackages(
                primary = listOf("a", " ", "b", "a"),
                secondary = listOf("b", "com.quickbooking.app", "c"),
                explicit = listOf(" c ", "d", "d"),
                ownPackage = "com.quickbooking.app"
            )
        )

        assertTrue(
            UpiAppResolver.isExportedUpiHandler(
                packageName = "com.google.android.apps.nbu.paisa.user",
                exported = true,
                handlesUpiPay = true
            )
        )
        assertFalse(
            UpiAppResolver.isExportedUpiHandler("com.phonepe.app", false, true)
        )
        assertFalse(
            UpiAppResolver.isExportedUpiHandler("com.phonepe.app", true, false)
        )
        assertFalse(
            UpiAppResolver.isExportedUpiHandler("com.quickbooking.app", true, true, "com.quickbooking.app")
        )
        assertFalse(
            UpiAppResolver.isExportedUpiHandler(" ", true, true)
        )
    }

    @Test
    fun normalizeUpiIntentForPackage_rewritesGatewaySchemesForDifferentApp() {
        val gpay = "com.google.android.apps.nbu.paisa.user"
        assertEquals(
            "upi://pay?pa=merchant@upi&pn=M&am=10",
            BookingWebViewManager.normalizeUpiIntentForPackage(
                "paytmmp://pay?pa=merchant@upi&pn=M&am=10", gpay
            )
        )
        assertEquals(
            "upi://pay?pa=merchant@upi",
            BookingWebViewManager.normalizeUpiIntentForPackage(
                "tez://upi/pay?pa=merchant@upi", "com.naviapp"
            )
        )
        assertEquals(
            "upi://pay?pa=merchant@upi",
            BookingWebViewManager.normalizeUpiIntentForPackage(
                "credpay://upi/pay?pa=merchant@upi", "com.nextbillion.groww"
            )
        )
        assertEquals(
            "upi://pay",
            BookingWebViewManager.normalizeUpiIntentForPackage("bhim://pay", gpay)
        )
    }

    @Test
    fun normalizeUpiIntentForPackage_keepsNativeAndGenericUrls() {
        val phonepeUrl = "phonepe://pay?pa=merchant@upi&pn=M"
        assertEquals(
            phonepeUrl,
            BookingWebViewManager.normalizeUpiIntentForPackage(phonepeUrl, "com.phonepe.app")
        )
        assertEquals(
            phonepeUrl,
            BookingWebViewManager.normalizeUpiIntentForPackage(phonepeUrl, "")
        )
        val gpayUrl = "tez://upi/pay?pa=merchant@upi"
        assertEquals(
            gpayUrl,
            BookingWebViewManager.normalizeUpiIntentForPackage(
                gpayUrl, "com.google.android.apps.nbu.paisa.user"
            )
        )
        val generic = "upi://pay?pa=x@y&pn=X"
        assertEquals(
            generic,
            BookingWebViewManager.normalizeUpiIntentForPackage(generic, "com.naviapp")
        )
        assertEquals(
            generic,
            BookingWebViewManager.normalizeUpiIntentForPackage(generic, "com.phonepe.app")
        )
    }

    @Test
    fun normalizeUpiIntentForPackage_extractsEmbeddedUpiFromIntentExtras() {
        val encoded = "intent://pay#Intent;scheme=paytmmp;S.upi=upi%3A%2F%2Fpay%3Fpa%3Dmerchant%40upi%26pn%3DM;end"
        assertEquals(
            "upi://pay?pa=merchant@upi&pn=M",
            BookingWebViewManager.normalizeUpiIntentForPackage(
                encoded, "com.google.android.apps.nbu.paisa.user"
            )
        )
        val raw = "intent://pay#Intent;scheme=phonepe;S.url=upi://pay?pa=x@y;end"
        assertEquals(
            "upi://pay?pa=x@y",
            BookingWebViewManager.normalizeUpiIntentForPackage(raw, "com.naviapp")
        )
    }

    @Test
    fun normalizeUpiIntentForPackage_handlesIntentWrappedSchemes() {
        val phonepeIntent = "intent://pay?pa=merchant@upi&pn=M#Intent;scheme=phonepe;package=com.phonepe.app;end"
        assertEquals(
            "upi://pay?pa=merchant@upi&pn=M",
            BookingWebViewManager.normalizeUpiIntentForPackage(
                phonepeIntent, "com.google.android.apps.nbu.paisa.user"
            )
        )
        assertEquals(
            phonepeIntent,
            BookingWebViewManager.normalizeUpiIntentForPackage(phonepeIntent, "com.phonepe.app")
        )
        assertEquals(
            "upi://pay?pa=x@y",
            BookingWebViewManager.normalizeUpiIntentForPackage(
                "intent://pay?pa=x@y#Intent;scheme=upi;end",
                "com.google.android.apps.nbu.paisa.user"
            )
        )
    }
}
