package com.quickbooking.app.ui.webview

import android.util.Log
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class WebLogEntry(
    val time: String,
    val source: String,
    val message: String
)

object WebLog {
    private const val MAX_ENTRIES = 250
    private val fmt = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)

    private val _entries = MutableStateFlow<List<WebLogEntry>>(emptyList())
    val entries: StateFlow<List<WebLogEntry>> = _entries.asStateFlow()

    @Synchronized
    fun log(source: String, message: String) {
        val clean = sanitize(message)
        val entry = WebLogEntry(LocalTime.now().format(fmt), source, clean)
        runCatching { Log.d("QuickBooking/$source", clean) }
        val next = (_entries.value + entry).takeLast(MAX_ENTRIES)
        _entries.value = next
    }

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
    }

    private fun sanitize(raw: String): String =
        raw.replace(Regex("(\"password\"\\s*:\\s*\")[^\"]*\""), "$1***\"")
            .replace(Regex("(\"cvv\"\\s*:\\s*\")[^\"]*\""), "$1***\"")
            .replace(Regex("(\"upiPin\"\\s*:\\s*\")[^\"]*\""), "$1***\"")
            .replace(Regex("(\"staticPassword\"\\s*:\\s*\")[^\"]*\""), "$1***\"")
            .replace(Regex("(\"cardNumber\"\\s*:\\s*\")[^\"]*\""), "$1***\"")
}

enum class PortalStage(val label: String) {
    IDLE("Ready"),
    LOADING("Loading IRCTC"),
    DISMISSING_POPUPS("Dismissing dialogs"),
    LOGIN("IRCTC Login"),
    JOURNEY_SEARCH("Journey Search"),
    TRAIN_SELECTION("Train & Class Selection"),
    PASSENGER_DETAILS("Passenger Details"),
    REVIEW_JOURNEY("Review Journey"),
    PAYMENT_SELECTION("Payment Selection"),
    MANUAL_HANDOFF("Manual Verification / Payment"),
    COMPLETED("Manual Payment Ready"),
    ERROR("Needs Attention")
}

enum class BookingStage {
    IDLE,
    RUNNING,
    WAITING_CAPTCHA,
    WAITING_OTP,
    SENSITIVE_HALT,
    COMPLETED,
    FAILED
}

sealed class AutoFillUiEvent {
    data class Log(val message: String) : AutoFillUiEvent()
    data class StageChanged(val portal: PortalStage, val booking: BookingStage, val message: String) : AutoFillUiEvent()
}

data class BookingUiState(
    val profileId: String = "",
    val profileName: String = "",
    /** Bound IRCTC User ID of the loaded form (label-only: the expanded top
     *  subtitle prefixes it in ID Label mode). */
    val irctcUserId: String = "",
    val routeSummary: String = "",
    val availabilityStatus: String = "",
    val elapsedSeconds: Int = 0,
    val showInitialOverlay: Boolean = true,
    val portalStage: PortalStage = PortalStage.IDLE,
    val bookingStage: BookingStage = BookingStage.IDLE,
    val stageMessage: String = "Waiting for IRCTC portal",
    val progress: Int = 0,
    val currentUrl: String = "https://www.irctc.co.in/nget/train-search",
    val isPageLoading: Boolean = true,
    val isAutomationPaused: Boolean = false,
    val isStalled: Boolean = false,
    val attentionTick: Int = 0,
    val countdownLabel: String = "",
    val countdownTargetEpochMs: Long = 0L,
    val debugLogs: List<String> = emptyList(),
    val validationErrors: List<String> = emptyList(),
    val missingFields: List<String> = emptyList(),
    // UPI return + post-payment IRCTC outcome (banner is shown while set).
    val upiStatus: UpiPaymentStatus? = null,
    val paymentOutcomeKind: PaymentOutcomeKind? = null,
    val paymentPnr: String = "",
    val paymentBannerMessage: String = "",
    val paymentBannerTick: Int = 0,
    /** Monotonic counter bumped per granted high-load auto-retry (screen effect key). */
    val highLoadTick: Int = 0,
    /** Bounded auto-retry budget consumed this page/session (max 1). */
    val highLoadAutoRetriesUsed: Int = 0
)

fun mapScriptPayloadSummary(from: String, to: String, date: String, quota: String): String =
    "${Validation.extractStationCode(from)} -> ${Validation.extractStationCode(to)} ($date, ${quotaCode(quota)})"
