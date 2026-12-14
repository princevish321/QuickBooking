package com.quickbooking.app.ui.payment

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User-consented payment-assist preferences ("qb_payment_assist"):
 *  - UPI App Auto-Assist master toggle (opt-in, default OFF) plus the
 *    saved UPI PIN mirror the accessibility service enters in external
 *    UPI apps (PhonePe/GPay/Paytm). The form's own [com.quickbooking.app.data.model.PaymentDetails.upiPin]
 *    stays the source of truth; the editor mirrors it here while assist
 *    is on so the service never reads profile storage.
 *  - OTP autofill copy shown on the Settings surface (the per-form
 *    toggle lives in PaymentDetails.autofillOtp).
 *
 * Nothing here enables anything by itself: SMS/notification access still
 * needs the system permission grants, and the accessibility service only
 * acts while [assistEnabled] is true.
 */
object PaymentAssistPrefs {
    private const val PREFS_NAME = "qb_payment_assist"
    private const val KEY_ASSIST = "assist_enabled"
    private const val KEY_PIN = "upi_pin"
    private const val KEY_OTP = "otp_enabled"

    private val _assistFlow = MutableStateFlow(false)
    val assistFlow: StateFlow<Boolean> = _assistFlow.asStateFlow()
    private val _otpFlow = MutableStateFlow(false)
    val otpFlow: StateFlow<Boolean> = _otpFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun initFromPrefs(context: Context) {
        synchronized(this) {
            if (initialized) return
            initialized = true
            _assistFlow.value = loadAssist(context)
            _otpFlow.value = loadOtp(context)
        }
    }

    fun refreshFromPrefs(context: Context) {
        synchronized(this) {
            initialized = true
            _assistFlow.value = loadAssist(context)
            _otpFlow.value = loadOtp(context)
        }
    }

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAssist(context: Context): Boolean = prefs(context).getBoolean(KEY_ASSIST, false)
    fun loadOtp(context: Context): Boolean = prefs(context).getBoolean(KEY_OTP, false)
    fun savedPin(context: Context): String = prefs(context).getString(KEY_PIN, "").orEmpty()

    fun setAssistEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ASSIST, on).commit()
        _assistFlow.value = on
    }

    fun setOtpEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_OTP, on).commit()
        _otpFlow.value = on
    }

    fun setUpiPin(context: Context, pin: String) {
        prefs(context).edit().putString(KEY_PIN, pin.filter { it.isDigit() }).commit()
    }
}
