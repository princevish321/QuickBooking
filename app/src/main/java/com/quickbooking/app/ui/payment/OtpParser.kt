package com.quickbooking.app.ui.payment

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Extracts 4–8 digit payment OTPs from SMS/notification text (pure,
 * JVM-testable). Conservative by design: a code is only accepted when a
 * keyword (OTP/code/PIN/password/verification) anchors it, or the message
 * itself carries such a keyword — amount/balance messages never match.
 */
object OtpParser {

    private val KEYWORD_BEFORE = Regex(
        """(?i)(otp|verification code|code|pin|password|verify)[^0-9]{0,24}?(\d{4,8})(?!\d)"""
    )
    private val KEYWORD_AFTER = Regex(
        """(?<!\d)(\d{4,8})(?!\d)[^0-9]{0,20}?(?i)(otp|code|pin|verification)"""
    )
    private val STANDALONE = Regex("""(?<!\d)(\d{4,8})(?!\d)""")
    private val KEYWORD_ANY = Regex("""(?i)otp|code|pin|password|verif""")

    private fun isYearLike(code: String): Boolean {
        if (code.length != 4) return false
        val year = code.toIntOrNull() ?: return false
        return year in 1900..2099
    }

    fun extractOtp(text: String?): String? {
        val raw = text?.trim().orEmpty()
        if (raw.isBlank()) return null
        for (m in KEYWORD_BEFORE.findAll(raw)) {
            val code = m.groupValues[2]
            if (!isYearLike(code)) return code
        }
        for (m in KEYWORD_AFTER.findAll(raw)) {
            val code = m.groupValues[1]
            if (!isYearLike(code)) return code
        }
        if (!KEYWORD_ANY.containsMatchIn(raw)) return null
        for (m in STANDALONE.findAll(raw)) {
            val code = m.groupValues[1]
            // A bare 4-digit year is a date, not an OTP.
            if (isYearLike(code)) continue
            // Currency amounts ("Rs.1200", "₹1200") are not OTPs.
            val before = raw.substring(0, m.range.first).takeLast(4)
            if (before.contains('₹') || before.contains('$') ||
                before.contains("Rs", ignoreCase = true)
            ) {
                continue
            }
            return code
        }
        return null
    }
}

/**
 * Latest user-consented OTP extracted from SMS/notifications. The booking
 * ViewModel collects this only while the loaded form's "Autofill OTP"
 * toggle is on, then injects the fill into the WebView.
 */
object PaymentOtpBus {
    private val _latest = MutableStateFlow<String?>(null)
    val latest: StateFlow<String?> = _latest.asStateFlow()

    fun emit(code: String?) {
        val clean = code?.filter { it.isDigit() }?.take(8).orEmpty()
        if (clean.length in 4..8) _latest.value = clean
    }

    fun emitFromText(text: String?) {
        emit(OtpParser.extractOtp(text))
    }

    fun clear() {
        _latest.value = null
    }
}
