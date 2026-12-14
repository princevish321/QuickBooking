package com.quickbooking.app.ui.webview

import java.net.URLDecoder
import java.util.Locale

/** Status reported by a UPI app in its Activity result `response` extra. */
enum class UpiPaymentStatus {
    SUCCESS,
    FAILURE,
    SUBMITTED,
    CANCELLED,
    UNKNOWN
}

data class UpiActivityResultInfo(
    val status: UpiPaymentStatus = UpiPaymentStatus.UNKNOWN,
    val response: String = "",
    val txnRef: String = "",
    val txnId: String = "",
    val approvalRef: String = "",
    val reason: String = "",
    val message: String = ""
)

/**
 * Parses the `response` extra UPI apps (PhonePe/GPay/Navi/CRED/Groww/bank apps)
 * return to the launching Activity, e.g.
 * `Status=SUCCESS&txnRef=T123456&ApprovalRefNo=...&txnId=...`.
 * Pure string logic so JVM unit tests can cover every shape without Android.
 */
object UpiPaymentResultParser {

    // android.app.Activity.RESULT_OK / RESULT_CANCELED, mirrored as ints so this
    // stays runnable on the JVM where android stubs throw.
    const val RESULT_OK = -1
    const val RESULT_CANCELED = 0

    fun parse(resultCode: Int, response: String?): UpiActivityResultInfo {
        val raw = response?.trim().orEmpty()
        if (raw.isEmpty()) {
            val emptyStatus = if (resultCode == RESULT_CANCELED) {
                UpiPaymentStatus.CANCELLED
            } else {
                // Returned without a response payload (common for UPI apps):
                // the gateway server-to-server callback + IRCTC page decide.
                UpiPaymentStatus.UNKNOWN
            }
            return UpiActivityResultInfo(
                status = emptyStatus,
                message = when (emptyStatus) {
                    UpiPaymentStatus.CANCELLED -> "Payment failed/cancelled"
                    else -> "Returned from UPI app — checking IRCTC ticket confirmation..."
                }
            )
        }
        val fields = parseKeyValues(raw)
        val statusText = field(fields, "Status", "status", "txnStatus", "StatusCode")
            .uppercase(Locale.ROOT)
        val status = when {
            statusText == "SUCCESS" || statusText == "SUCCESSFUL" || statusText == "OK" ||
                statusText == "COMPLETED" || statusText == "DONE" -> UpiPaymentStatus.SUCCESS
            statusText == "FAILURE" || statusText == "FAILED" || statusText == "FAIL" ||
                statusText == "DECLINED" || statusText == "ERROR" -> UpiPaymentStatus.FAILURE
            statusText == "SUBMITTED" || statusText == "PENDING" ||
                statusText == "PROCESSING" || statusText == "INPROGRESS" -> UpiPaymentStatus.SUBMITTED
            // Apps/Gateways vary: a cancelled result code with no usable status.
            resultCode == RESULT_CANCELED -> UpiPaymentStatus.CANCELLED
            else -> UpiPaymentStatus.UNKNOWN
        }
        val txnRef = field(fields, "txnRef", "TxnRef", "transactionRef", "refNo", "referenceNo")
        val txnId = field(fields, "txnId", "TxnId", "transactionId")
        val approvalRef = field(fields, "ApprovalRefNo", "approvalRefNo", "approvalRef")
        val reason = field(fields, "responseMessage", "txnNote", "Reason", "reason", "message", "Message")
            .ifBlank { field(fields, "errorMessage", "errMsg") }
        val message = when (status) {
            UpiPaymentStatus.SUCCESS ->
                "Payment completed — checking IRCTC ticket confirmation..."
            UpiPaymentStatus.SUBMITTED ->
                "Payment submitted — checking IRCTC ticket confirmation..."
            UpiPaymentStatus.FAILURE ->
                "Payment failed/cancelled" + reasonSuffix(reason)
            UpiPaymentStatus.CANCELLED ->
                "Payment failed/cancelled" + reasonSuffix(reason)
            UpiPaymentStatus.UNKNOWN ->
                "Returned from UPI app — checking IRCTC ticket confirmation..."
        }
        return UpiActivityResultInfo(
            status = status,
            response = raw,
            txnRef = txnRef,
            txnId = txnId,
            approvalRef = approvalRef,
            reason = reason,
            message = message
        )
    }

    fun parseKeyValues(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (pair in raw.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val key = urlDecode(pair.substring(0, eq).trim())
            val value = urlDecode(pair.substring(eq + 1).trim())
            if (key.isNotEmpty()) out[key] = value
        }
        return out
    }

    private fun field(fields: Map<String, String>, vararg names: String): String {
        for (name in names) {
            fields[name]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        // Case-insensitive fallback: gateways are inconsistent about key casing.
        for (name in names) {
            for ((k, v) in fields) {
                if (k.equals(name, ignoreCase = true) && v.isNotBlank()) return v
            }
        }
        return ""
    }

    private fun reasonSuffix(reason: String): String =
        if (reason.isBlank()) "" else ": $reason"

    private fun urlDecode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: Exception) {
        value
    }
}

enum class PaymentOutcomeKind {
    BOOKED,
    FAILED,
    PENDING,
    UNKNOWN
}

data class PaymentOutcome(
    val kind: PaymentOutcomeKind = PaymentOutcomeKind.UNKNOWN,
    val pnr: String = "",
    val message: String = ""
)

/**
 * Detects the final booking outcome from post-payment page text (IRCTC
 * confirmation / failure pages and gateway result pages). The same rules are
 * mirrored in the injected JS (AutoFillScript + the manager's scan script);
 * this Kotlin copy is the JVM-testable reference.
 */
object PaymentOutcomeDetector {

    private val pnrRegex = Regex("""PNR[^0-9]{0,24}?([0-9]{10})\b""", RegexOption.IGNORE_CASE)
    private val whitespaceRegex = Regex("\\s+")

    private val bookedPhrases = listOf(
        "BOOKING CONFIRMATION",
        "TICKET BOOKED",
        "SUCCESSFULLY BOOKED",
        "YOUR TICKET HAS BEEN BOOKED",
        "BOOKING SUCCESSFUL",
        "TICKET CONFIRMED"
    )

    private val failedPhrases = listOf(
        "TRANSACTION FAILED",
        "PAYMENT FAILED",
        "BOOKING FAILED",
        "PAYMENT DECLINED",
        "TRANSACTION DECLINED",
        "PAYMENT UNSUCCESSFUL",
        "TXN FAILED",
        "BOOKING CANNOT BE COMPLETED"
        // Bare "REGRET" intentionally excluded: it is a train-availability
        // status on the train-list page, not a payment failure.
    )

    private val paidPhrases = listOf(
        "PAYMENT SUCCESSFUL",
        "PAYMENT COMPLETED",
        "TRANSACTION SUCCESSFUL",
        "PAYMENT PENDING",
        "TRANSACTION PENDING",
        "PAYMENT IS BEING PROCESSED",
        "CHECKING PAYMENT STATUS"
    )

    fun detect(rawText: String?): PaymentOutcome {
        val text = whitespaceRegex.replace(rawText?.trim().orEmpty(), " ")
        if (text.isEmpty()) return PaymentOutcome()
        val upper = text.uppercase(Locale.ROOT)

        val pnr = pnrRegex.find(text)?.groupValues?.getOrNull(1).orEmpty()
        val bookedPhrase = bookedPhrases.firstOrNull { upper.contains(it) }
        if (pnr.isNotEmpty() || bookedPhrase != null) {
            val message = if (pnr.isNotEmpty()) {
                "Ticket Booked! PNR: $pnr"
            } else {
                "Ticket Booked — booking confirmation reached"
            }
            return PaymentOutcome(PaymentOutcomeKind.BOOKED, pnr, message)
        }

        val failedPhrase = failedPhrases.firstOrNull { upper.contains(it) }
        if (failedPhrase != null) {
            val idx = upper.indexOf(failedPhrase)
            val start = (idx - 40).coerceAtLeast(0)
            val end = (idx + failedPhrase.length + 180).coerceAtMost(text.length)
            val snippet = text.substring(start, end).trim()
            val reason = snippet.ifBlank { failedPhrase }
            return PaymentOutcome(
                PaymentOutcomeKind.FAILED,
                "",
                "Payment/Booking Failed: $reason"
            )
        }

        val paidPhrase = paidPhrases.firstOrNull { upper.contains(it) }
        if (paidPhrase != null) {
            return PaymentOutcome(
                PaymentOutcomeKind.PENDING,
                "",
                "Payment completed — checking IRCTC ticket confirmation..."
            )
        }
        return PaymentOutcome()
    }
}
