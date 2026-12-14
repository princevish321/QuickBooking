package com.quickbooking.app.ui.webview

import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.isValidTrainNumber
import com.quickbooking.app.domain.Validation

class AutoFillEngine {
    companion object {
        const val IRCTC_LOGIN_URL = "https://www.irctc.co.in/nget/train-search"
        /** Portal entry: loaded first so Akamai issues its _abck cookie on a
         *  clean root hit before the train-search deep link. */
        const val IRCTC_PORTAL_URL = IrctcBrowserStealthConfig.ENTRY_URL

        fun isSensitiveRoute(url: String?): Boolean {
            val u = url?.lowercase().orEmpty()
            return u.contains("/payment") ||
                u.contains("payment") ||
                u.contains("tpsl") ||
                u.contains("paytm") ||
                u.contains("phonepe") ||
                u.contains("billdesk") ||
                u.contains("razorpay") ||
                u.contains("payu") ||
                u.contains("netbanking") ||
                u.contains("/otp") ||
                u.contains("mpin")
        }

        fun isPaymentSelectionRoute(url: String?): Boolean =
            url?.lowercase()?.contains("bkgpaymentoptions") == true

        // External payment-gateway hosts (IRCTC iPay/Paytm/Razorpay/PhonePe/PayU/
        // HDFC/Kotak/ICICI/Mobikwik/Amazon Pay/SBI/BillDesk/CC Avenue, per the
        // reference web-extension manifest). Host-based, NOT substring-based:
        // the IRCTC host itself (www.irctc.co.in/.../bkgpaymentoptions) is NOT
        // a gateway here — it is handled by the payment-selection path, while
        // irctcipay.com / irctcpayments.com ARE external gateway hosts.
        private val PAYMENT_GATEWAY_HOSTS = listOf(
            "secure.paytmpayments.com",
            "paytmpayments.com",
            "securegw.paytm.in",
            "paytm.in",
            "paytm.com",
            "pg.irctcpayments.com",
            "irctcpayments.com",
            "www.irctcipay.com",
            "irctcipay.com",
            "checkout-hosted.razorpay.com",
            "api.razorpay.com",
            "razorpay.com",
            "api.payu.in",
            "payu.in",
            "mercury-t2.phonepe.com",
            "phonepe.com",
            "walletapi.mobikwik.com",
            "mobikwik.com",
            "merchant.sbi.bank.in",
            "sbi.bank.in",
            "smartgateway.hdfc.bank.in",
            "hdfcbankpayments.hdfc.bank.in",
            "hdfcbankpayments.hdfcbank.com",
            "hdfcbank.com",
            "allpaypg.kotak.com",
            "allpaypg.kotak.bank.in",
            "kotak.com",
            "amazonpay.amazon.in",
            "www.amazon.in",
            "www4.ipg-online.com",
            "ipg-online.com",
            "billdesk.com",
            "ccavenue.com"
        )

        fun isPaymentGatewayRoute(url: String?): Boolean {
            val host = extractHost(url)
            if (host.isEmpty()) return false
            return PAYMENT_GATEWAY_HOSTS.any { entry ->
                host == entry || host.endsWith("." + entry)
            }
        }

        // Manual host extraction (no android.net.Uri) so this also works in
        // JVM unit tests where Uri is stubbed: strip scheme, userinfo, port,
        // path/query/fragment; lowercase.
        internal fun extractHost(url: String?): String {
            var u = url?.trim()?.lowercase().orEmpty()
            if (u.isEmpty()) return ""
            val schemeIdx = u.indexOf("://")
            if (schemeIdx >= 0) {
                u = u.substring(schemeIdx + 3)
            } else if (u.startsWith("//")) {
                u = u.substring(2)
            }
            var end = u.length
            for (sep in listOf('/', '?', '#')) {
                val idx = u.indexOf(sep)
                if (idx >= 0 && idx < end) end = idx
            }
            var hostPort = u.substring(0, end)
            val atIdx = hostPort.lastIndexOf('@')
            if (atIdx >= 0) hostPort = hostPort.substring(atIdx + 1)
            val colonIdx = hostPort.indexOf(':')
            if (colonIdx >= 0) hostPort = hostPort.substring(0, colonIdx)
            return hostPort.trim().trimEnd('.')
        }

        fun isIrctcHost(url: String?): Boolean {
            val u = url?.lowercase().orEmpty()
            return u.startsWith("https://www.irctc.co.in/") ||
                u.startsWith("https://irctc.co.in/") ||
                u.startsWith("https://www.contents.irctc.co.in/")
        }
    }

    fun buildScript(
        profile: BookingProfile,
        serverOffsetMs: Long = 0L,
        qrPayOverride: Boolean? = null
    ): String {
        val payload = BookingPayloadBuilder.fromProfile(profile, serverOffsetMs, qrPayOverride)
        return AutoFillScript.build(payload)
    }

    fun missingFields(profile: BookingProfile): List<String> =
        Validation.validate(profile).toMutableList().apply {
            if (!isValidTrainNumber(profile.journey.trainNumber)) {
                add("Select a valid train before automated booking")
            }
        }
}
