package com.quickbooking.app.data.model

import androidx.compose.runtime.Immutable
import com.google.gson.annotations.SerializedName
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class Station(
    val code: String = "",
    val name: String = ""
) {
    fun display(): String = if (name.isBlank()) code else "$name - $code"
}

data class TrainInfo(
    val number: String = "",
    val name: String = ""
) {
    fun display(): String = if (name.isBlank()) number else "$number - $name"
}

@Immutable
data class SelectedTrain(
    val number: String = "",
    val name: String = "",
    val travelClass: String = "",
    val fare: String = "",
    val status: String = "",
    val departureTime: String = "",
    val arrivalTime: String = "",
    val duration: String = "",
    // The picked train's own segment (may differ from the searched stations for
    // nearby-station results). Blank = keep the journey's current stations.
    val fromCode: String = "",
    val fromName: String = "",
    val toCode: String = "",
    val toName: String = ""
)

data class ClassAvailability(
    val travelClass: String = "",
    val status: String = "",
    val fare: String = "",
    val prediction: String = "",
    val availableCount: Int? = null,
    // The train-list response only carries cached availability. A class with no
    // cache entry is unknown, NOT "Not Available"; the repository resolves it via
    // the live per-class availability endpoint.
    val needsLiveCheck: Boolean = false,
    // Cached "Not Available" can itself be stale (e.g. 11302 3E TQ showed
    // NOT AVAILABLE while IRCTC had AVL 1). Re-check it live, but keep the cached
    // value if the live verification fails.
    val revalidate: Boolean = false
)

data class Availability(
    val trainNumber: String = "",
    val trainName: String = "",
    val fromCode: String = "",
    val fromName: String = "",
    val toCode: String = "",
    val toName: String = "",
    val departureTime: String = "",
    val arrivalTime: String = "",
    val duration: String = "",
    val runningDays: String = "",
    val classes: List<ClassAvailability> = emptyList(),
    val allowedQuotas: List<String> = emptyList()
)

data class TrainSearchForm(
    val from: String = "",
    val to: String = "",
    val date: String = defaultDateString(),
    val travelClass: String = "SL",
    val quota: String = "GENERAL (GN)"
)

@Immutable
data class Journey(
    val fromCode: String = "",
    val fromName: String = "",
    val toCode: String = "",
    val toName: String = "",
    val date: String = defaultDateString(),
    val travelClass: String = "SL",
    val quota: String = "GENERAL (GN)",
    val trainNumber: String = "",
    val trainName: String = "",
    val boardingPoint: String = "",
    val username: String = "",
    val password: String = "",
    val loginManually: Boolean = false,
    val availabilityTiming: String = "MANUAL",
    val autoRefreshTime: String = "59:57 (Recommended)",
    val fareLimit: Int = 0,
    val noFood: Boolean = false,
    val autoUpgradation: Boolean = true,
    val bookOnlyIfConfirmed: Boolean = false,
    val autoRetryOnError: Boolean = true,
    val travelInsurance: Boolean = true,
    val autofillCaptchas: Boolean = false,
    /** Auto-submit CAPTCHA once typed + idle (default ON for new forms;
     *  old saved forms deserialize missing -> false = manual submit). */
    val autoSubmitCaptcha: Boolean = true,
    val bookingOption: String = "None",
    val coachPreferred: Boolean = false,
    val coachId: String = "",
    val paymentMethod: String = "UPI_VPA",
    val paymentMode: String = "Pay through BHIM/UPI",
    val mobile: String = "",
    val selectedTrain: SelectedTrain? = null,
    // Advanced Tatkal suite (all default-off/backward-compatible for old saved forms).
    val preWarmLogin: Boolean = false,
    val dryRun: Boolean = false,
    val backupTrainNumber: String = "",
    val backupTrainName: String = "",
    val backupClasses: String = "",
    val fallbackAutoSwitch: Boolean = false
)

@Immutable
data class Passenger(
    val name: String = "",
    val age: Int? = null,
    val gender: String = "Male",
    val berth: String = "No Preference",
    val meal: String = "No Food",
    val nationality: String = "India",
    val dobOnly: Boolean = false,
    val dob: String = "",
    val idType: String = "",
    val idNumber: String = "",
    val concession: String = "",
    val optBerth: Boolean = true,
    val bedRoll: Boolean = false,
    val bookIfBerth: Boolean = false,
    val cardNo: String = "",
    val cardValidity: String = ""
)

@Immutable
data class InvoiceDetails(
    val gstin: String = "",
    val name: String = "",
    @SerializedName("flatOrBlock")
    val flatOrBlock: String = "",
    val doorOrDoorBlock: String = "",
    val streetOrLane: String = "",
    val pin: String = "",
    val areaOrLocality: String = "",
    val city: String = ""
)

@Immutable
data class InstalledUpiApp(
    val packageName: String,
    val label: String
)

@Immutable
data class PaymentDetails(
    val method: String = "UPI_VPA",
    val fillManually: Boolean = false,
    val autofillOtp: Boolean = false,
    val bank: String = "",
    val cardSegment: String = "",
    val cardGateway: String = "",
    val cardNumber: String = "",
    val nameOnCard: String = "",
    val expiryMonth: String = "",
    val expiryYear: String = "",
    val cvv: String = "",
    val cardPin: String = "",
    val upiMode: String = "Pay using UPI app",
    val upiMethod: String = "PhonePe UPI",
    val upiApp: String = "PhonePe",
    val vpa: String = "",
    val autofillUpi: Boolean = false,
    val upiPin: String = "",
    val qrPayment: Boolean = false,
    val autoPay: Boolean = false,
    val bankingType: String = "Personal",
    val corporateId: String = "",
    val netBankingUsername: String = "",
    val netBankingPassword: String = "",
    val eWallet: String = "Mobikwik Wallet",
    val walletUsername: String = "",
    val walletPassword: String = "",
    val autofillCaptchaPassword: Boolean = false,
    val staticPassword: String = "",
    val delaySec: String = "No delay",
    val preferredUpiPackage: String = "",
    // Wallet payment: when on, automation also clicks the wallet
    // Confirm/Pay button (IRCTC eWallet confirm / downstream wallet pay).
    val walletAutoConfirm: Boolean = false
)

@Immutable
data class BookingProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "New Form",
    val journey: Journey = Journey(),
    val passengers: List<Passenger> = listOf(Passenger()),
    val children: List<Passenger> = emptyList(),
    val invoice: InvoiceDetails = InvoiceDetails(),
    val payment: PaymentDetails = PaymentDetails(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class RunningDayState {
    RUNS,
    DOES_NOT_RUN,
    UNKNOWN
}

data class RunningDayInfo(
    val letter: Char,
    val state: RunningDayState,
    val selected: Boolean = false
)

object BookingOptions {
    val TRAVEL_CLASSES = listOf("EA", "1A", "2A", "3A", "CC", "3E", "EC", "SL", "FC", "2S", "VS", "VC", "EV")
    val QUOTAS = listOf(
        "GENERAL (GN)",
        "TATKAL (TQ)",
        "PREMIUM TATKAL (PT)",
        "PERSON WITH DISABILITY (HP)",
        "DUTY PASS (DP)",
        "LADIES (LD)",
        "LOWER BERTH/SR.CITIZEN (SS)"
    )
    val AVAILABILITY_TIMINGS = listOf("AT_8AM", "MANUAL", "ON_LOAD")
    val AUTO_REFRESH_TIMES = listOf("59:56", "59:57 (Recommended)", "59:58", "59:59", "00:00")
    val GENDERS = listOf("Male", "Female", "Transgender")
    val BERTHS = listOf(
        "No Preference",
        "Lower",
        "Middle",
        "Upper",
        "Side Lower",
        "Side Upper",
        "Window Side",
        "Cabin",
        "Coupe"
    )
    val MEALS = listOf("No Food", "Veg", "Non Veg", "Jain", "Veg (Diabetic)", "Non Veg (Diabetic)")
    val BOOKING_CHOICES = listOf(
        "None",
        "Book, only if all berths are allotted in same coach.",
        "Book, only if at least 1 lower berth is allotted.",
        "Book, only if 2 lower berths are allotted."
    )
    val PASSENGER_PAYMENT_MODES = listOf(
        "Pay through Credit & Debit Cards / Net Banking / Wallets / Bharat QR / Pay on Delivery and Others",
        "Pay through BHIM/UPI"
    )
    val PAYMENT_METHODS = listOf(
        "IRCTC_IPAY",
        "UPI_VPA",
        "DEBIT_CARD",
        "NETBANKING",
        "CASH_CARD",
        "E_WALLET",
        "CREDIT_CARD",
        "MULTIPLE_GATEWAY",
        "SCAN_AND_PAY",
        "COD"
    )
    private val CARD_METHODS = setOf("IRCTC_IPAY", "DEBIT_CARD", "CREDIT_CARD", "MULTIPLE_GATEWAY")
    private val UPI_METHODS_SET = setOf("IRCTC_IPAY", "UPI_VPA", "MULTIPLE_GATEWAY", "SCAN_AND_PAY")
    private val BANK_METHODS = setOf("NETBANKING", "CREDIT_CARD", "MULTIPLE_GATEWAY")
    private val WALLET_METHODS = setOf("CASH_CARD", "E_WALLET")
    val CARD_GATEWAYS = listOf(
        "International cards (Powered by ATOM)",
        "Credit & Debit cards / Net Banking / Wallet (Powered by Paytm)",
        "Credit & Debit cards / Wallet / UPI (Powered by PhonePe)",
        "International/Domestic Credit/Debit Cards (Powered by Plural)",
        "Credit & Debit cards /Net Banking/Wallets/UPI/ International Cards (Powered by PayU)",
        "Razorpay",
        "Amazon Pay Wallet",
        "HDFC Bank Debit Card",
        "Kotak Mahindra Bank Debit Card",
        "ICICI Bank Debit Card",
        "Multiple Payment Service (PhonePe)",
        "Multiple Payment Service (PAYTM)",
        "IRCTC iPay",
        "SBI"
    )
    val POD_PROVIDERS = listOf(
        "ePayLater",
        "Paytm Postpaid",
        "HDFC",
        "SBI",
        "ICICI",
        "Pay Later"
    )
    val BANKS = listOf(
        "State Bank of India",
        "HDFC Bank",
        "ICICI Bank",
        "Axis Bank",
        "Kotak Mahindra Bank",
        "Punjab National Bank",
        "Bank of Baroda",
        "Canara Bank",
        "Union Bank of India",
        "IDBI Bank",
        "Yes Bank",
        "IndusInd Bank",
        "IDFC First Bank",
        "Federal Bank",
        "RBL Bank",
        "Bank of India",
        "Central Bank of India",
        "Indian Bank",
        "Bank of Maharashtra",
        "South Indian Bank",
        "Karur Vysya Bank",
        "City Union Bank",
        "Punjab & Sind Bank",
        "UCO Bank",
        "Indian Overseas Bank",
        "Jammu & Kashmir Bank",
        "Other bank"
    )
    val SBI_SUB_BANKS = listOf(
        "State Bank of Bikaner and Jaipur",
        "State Bank of Patiala",
        "State Bank of Hyderabad",
        "State Bank of Travancore",
        "State Bank of Mysore"
    )
    val CARD_SEGMENTS = listOf("Credit Card", "Debit Card")
    val BANKING_TYPES = listOf("Personal", "Corporate")
    val UPI_MODES = listOf("Pay using UPI ID", "Pay using QR", "Pay using UPI app")
    val UPI_METHODS = listOf("PhonePe UPI", "PAYTM UPI", "IRCTC iPay UPI", "Razorpay UPI", "PayU UPI")
    val UPI_APPS = listOf("PhonePe", "Google Pay", "PayTM", "CRED", "BHIM", "super.money", "Other UPI apps", "Manual")
    val E_WALLETS = listOf(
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
    )
    val DELAY_SECONDS = listOf("No delay", "00:40", "00:41", "00:42", "00:43", "00:44", "00:45", "00:46", "00:47", "00:48", "00:49", "00:50", "00:51", "00:52")
    val SENIOR_CONCESSIONS = listOf("Avail Concession", "Forgo 50% Concession", "Forgo Full Concession")
    val HP_CONCESSIONS = listOf("Handicapped", "Escort")
    val ID_TYPES = listOf(
        "ID Type",
        "Driving Licence",
        "Passport/Travel document",
        "PAN Card",
        "Voter ID-card",
        "Govt Issued ID-Card",
        "Student ID-Card",
        "Bank Passbook",
        "Credit card with Photo",
        "Aadhaar ID"
    )
    val NATIONALITIES = listOf(
        "India", "Afghanistan", "Australia", "Bangladesh", "Bhutan", "Canada",
        "France", "Germany", "Japan", "Malaysia", "Nepal", "Netherlands",
        "New Zealand", "Singapore", "Sri Lanka", "Switzerland",
        "United Arab Emirates", "United Kingdom", "United States"
    )

    fun normalizePaymentMethod(method: String?): String {
        val raw = method?.trim().orEmpty()
        if (raw.isEmpty()) return "UPI_VPA"
        val upper = raw.uppercase(Locale.ROOT)
        if (upper in PAYMENT_METHODS) return upper
        return when {
            upper.startsWith("IRCTC IPAY") -> "IRCTC_IPAY"
            upper == "IRCTC_IPAY" -> "IRCTC_IPAY"
            upper.startsWith("DEBIT CARD") -> "DEBIT_CARD"
            upper == "UPI" || upper == "BHIM_UPI" ||
                raw == "BHIM/ UPI/ USSD" || raw == "BHIM/UPI/USSD" ||
                upper == "BHIM / UPI / USSD" -> "UPI_VPA"
            upper == "NET BANKING" || upper == "NETBANKING" ||
                upper == "NET_BANKING" || upper == "INTERNET BANKING" -> "NETBANKING"
            upper == "WALLETS / CASH CARD" || upper == "WALLETS" ||
                upper == "CASH CARD" || upper == "WALLET" -> "CASH_CARD"
            upper == "IRCTC EWALLET" || upper == "IRCTC E-WALLET" ||
                upper == "E-WALLET" || upper == "EWALLET" -> "E_WALLET"
            upper == "MULTIPLE PAYMENT SERVICE" ||
                upper.startsWith("MULTIPLE PAYMENT SERVICE") -> "MULTIPLE_GATEWAY"
            upper == "BHARAT QR / SCAN & PAY" ||
                upper.startsWith("BHARAT QR") ||
                upper.startsWith("SCAN & PAY") -> "SCAN_AND_PAY"
            upper.startsWith("PAY-ON-DELIVERY") ||
                upper == "PAY ON DELIVERY" ||
                upper == "PAY LATER" -> "COD"
            upper == "CARD" || upper == "CREDIT CARD" ||
                upper == "PAYMENT_GATEWAY" ||
                upper.startsWith("PAYMENT GATEWAY") -> "CREDIT_CARD"
            else -> "UPI_VPA"
        }
    }

    fun paymentMethodLabel(method: String?): String = when (normalizePaymentMethod(method)) {
        "IRCTC_IPAY" -> "IRCTC iPay (Credit Card/Debit Card/UPI)"
        "UPI_VPA" -> "BHIM/ UPI/ USSD"
        "DEBIT_CARD" -> "Debit Card with PIN"
        "NETBANKING" -> "Netbanking"
        "CASH_CARD" -> "Wallets / Cash Card"
        "E_WALLET" -> "IRCTC eWallet"
        "CREDIT_CARD" -> "Payment Gateway / Credit Card / Debit Card"
        "MULTIPLE_GATEWAY" -> "Multiple Payment Service"
        "SCAN_AND_PAY" -> "Bharat QR / Scan & Pay"
        "COD" -> "Pay-On-Delivery/Pay later"
        else -> "BHIM/ UPI/ USSD"
    }

    fun pymtChoiceKey(method: String?): String = normalizePaymentMethod(method)

    fun isUpiPaymentMethod(method: String?): Boolean = normalizePaymentMethod(method) == "UPI_VPA"

    fun requiresCardFields(method: String?): Boolean =
        normalizePaymentMethod(method) in CARD_METHODS

    fun requiresUpiFields(method: String?): Boolean =
        normalizePaymentMethod(method) in UPI_METHODS_SET

    fun requiresBankFields(method: String?): Boolean =
        normalizePaymentMethod(method) in BANK_METHODS

    fun requiresWalletFields(method: String?): Boolean =
        normalizePaymentMethod(method) == "CASH_CARD"

    fun isWalletPaymentMethod(method: String?): Boolean =
        normalizePaymentMethod(method) in WALLET_METHODS

    /** Home-card badge text for wallet forms; blank for non-wallet methods. */
    fun walletBadgeLabel(method: String?, eWallet: String?): String =
        when (normalizePaymentMethod(method)) {
            "CASH_CARD" -> eWallet?.trim().orEmpty().ifBlank { "Wallet" }
            "E_WALLET" -> "IRCTC eWallet"
            else -> ""
        }

    fun isQrPayment(method: String?, upiMode: String?): Boolean =
        normalizePaymentMethod(method) == "SCAN_AND_PAY" || upiMode?.trim() == "Pay using QR"

    fun normalizePassengerPaymentMode(mode: String?): String {
        val m = mode?.trim().orEmpty()
        return when {
            m.equals("UPI", ignoreCase = true) || m.contains("BHIM/UPI", ignoreCase = true) ->
                PASSENGER_PAYMENT_MODES[1]
            m in PASSENGER_PAYMENT_MODES -> m
            else -> PASSENGER_PAYMENT_MODES[0]
        }
    }

    fun availabilityTimingLabel(timing: String, travelClass: String, quota: String): String {
        val qCode = quotaCode(quota)
        val openTime = when {
            qCode == "TQ" || qCode == "PT" -> {
                val cls = travelClass.trim().uppercase(Locale.ROOT)
                if (cls in setOf("SL", "FC", "2S")) "11:00 AM" else "10:00 AM"
            }
            else -> "8:00 AM"
        }
        return when (timing) {
            "AT_8AM" -> "Automatically click AVAILABILITY button at $openTime"
            "MANUAL" -> "I will click AVAILABILITY button manually"
            "ON_LOAD" -> "Click AVAILABILITY button as soon as the page loads"
            else -> timing
        }
    }

    fun availabilityTimingHint(travelClass: String, quota: String): String {
        val qCode = quotaCode(quota)
        return when {
            qCode == "TQ" || qCode == "PT" -> {
                val cls = travelClass.trim().uppercase(Locale.ROOT)
                if (cls in setOf("SL", "FC", "2S")) {
                    "Tatkal Non-AC ($cls) opens at 11:00 AM"
                } else {
                    "Tatkal AC ($cls) opens at 10:00 AM"
                }
            }
            else -> "General / non-Tatkal booking opens at 8:00 AM"
        }
    }

    fun startBookingTimingWarning(travelClass: String, quota: String): String {
        val qCode = quotaCode(quota)
        val window = when {
            qCode == "TQ" || qCode == "PT" -> {
                val cls = travelClass.trim().uppercase(Locale.ROOT)
                if (cls in setOf("SL", "FC", "2S")) "10:58:30 - 10:59:00 AM" else "09:58:30 - 09:59:00 AM"
            }
            else -> "07:58:30 - 07:59:00 AM"
        }
        return "* Start booking (Click \"Book Now\" button) between $window"
    }

    fun tatkalLogoutWarningIfNeeded(
        travelClass: String,
        quota: String,
        now: LocalTime? = null
    ): String? {
        // Uncorrected device time must never drive the 09:58/10:58 cutoff:
        // default to NTP-corrected IST time when caller passes no instant.
        val now = now ?: java.time.Instant.ofEpochMilli(
            com.quickbooking.app.ui.webview.NtpClockSync.correctedNowMs()
        ).atZone(java.time.ZoneId.of("Asia/Kolkata")).toLocalTime()
        val qCode = quotaCode(quota)
        if (qCode != "TQ" && qCode != "PT") return null
        val cls = travelClass.trim().uppercase(Locale.ROOT)
        val isNonAc = cls in setOf("SL", "FC", "2S")
        val cutoff = if (isNonAc) LocalTime.of(10, 58) else LocalTime.of(9, 58)
        if (!now.isBefore(cutoff)) return null
        val cutoffLabel = if (isNonAc) "10:58 AM" else "09:58 AM"
        return "It is recommended to start booking after $cutoffLabel to avoid logout. Do you still want to continue?"
    }

    fun normalizeRefreshTime(raw: String?): String {
        val r = raw?.trim().orEmpty()
        if (r in AUTO_REFRESH_TIMES) return r
        return when {
            r.startsWith("59:56") -> "59:56"
            r.startsWith("59:58") -> "59:58"
            r.startsWith("59:59") -> "59:59"
            r.startsWith("00:00") -> "00:00"
            else -> "59:57 (Recommended)"
        }
    }

    fun refreshSecondsIndex(raw: String?): Int {
        val n = normalizeRefreshTime(raw)
        return AUTO_REFRESH_TIMES.indexOf(n).coerceAtLeast(0)
    }
}

fun defaultDateString(): String = LocalDate.now().plusDays(1)
    .format(DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH))

fun formatCompactJourneyDate(rawDate: String): String {
    val clean = rawDate.trim()
    if (clean.isEmpty()) return ""
    return runCatching {
        val parsed = LocalDate.parse(clean, DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH))
        parsed.format(DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH))
    }.getOrElse { clean }
}

fun quotaCode(quota: String): String {
    val q = quota.trim().uppercase(Locale.ROOT)
    // Explicit parenthesised code wins: "(TQ)", "PREMIUM TATKAL (PT)", ...
    val paren = Regex("\\(([A-Z]{2,3})\\)").find(q)?.groupValues?.getOrNull(1)
    if (paren != null && paren in setOf("GN", "TQ", "PT", "LD", "SS", "HP", "DP")) return paren
    return when {
        q == "CURR_AVBL" || q.contains("CURRENT AVAILABLE") || q.contains("CURR_AVBL") -> "CURR_AVBL"
        q == "PT" || q.contains("PREMIUM TATKAL") -> "PT"
        q == "TQ" || q.contains("TATKAL") -> "TQ"
        q == "LD" || q.contains("LADIES") -> "LD"
        q == "SS" || q.contains("LOWER") || q.contains("SR.CITIZEN") -> "SS"
        q == "HP" || q.contains("DISABILITY") || q.contains("DIVYAANG") -> "HP"
        q == "DP" || q.contains("DUTY") -> "DP"
        else -> "GN"
    }
}

fun quotaDisplayName(quota: String): String = when (quotaCode(quota)) {
    "CURR_AVBL" -> "CURRENT AVAILABLE (CURR_AVBL)"
    "TQ" -> "TATKAL (TQ)"
    "PT" -> "PREMIUM TATKAL (PT)"
    "LD" -> "LADIES (LD)"
    "SS" -> "LOWER BERTH/SR.CITIZEN (SS)"
    "HP" -> "PERSON WITH DISABILITY (HP)"
    "DP" -> "DUTY PASS (DP)"
    else -> "GENERAL (GN)"
}

fun isValidTrainNumber(trainNumber: String?): Boolean {
    val trimmed = trainNumber?.trim().orEmpty()
    if (trimmed.isEmpty()) return false
    if (trimmed.equals("SEARCH", ignoreCase = true)) return false
    if (trimmed.equals("AUTO", ignoreCase = true)) return false
    return trimmed.any { it.isDigit() }
}

fun trainDisplay(journey: Journey): String {
    val number = journey.trainNumber.trim()
    val name = journey.trainName.trim()
    return when {
        number.isEmpty() -> name
        name.isEmpty() -> number
        else -> "$number - $name"
    }
}

object TrainSelection {
    fun apply(
        journey: Journey,
        selection: SelectedTrain,
        pickedDate: String? = null,
        pickedQuota: String? = null
    ): Journey {
        val number = selection.number.trim()
        val cleanDate = pickedDate?.trim().orEmpty()
        val cleanQuota = pickedQuota?.trim().orEmpty()
        // Pair-wise identity (master audit D2): station pairs and the
        // number+name pair adopt together or not at all — per-field fallback
        // fabricated pairings (new number + old name, old-from + new-to).
        val adoptIdentity = isValidTrainNumber(number)
        val selFromCode = selection.fromCode.trim()
        val selFromName = selection.fromName.trim()
        val adoptFrom = selFromCode.isNotBlank() && selFromName.isNotBlank()
        val selToCode = selection.toCode.trim()
        val selToName = selection.toName.trim()
        val adoptTo = selToCode.isNotBlank() && selToName.isNotBlank()
        val newFromCode = if (adoptFrom) selFromCode else journey.fromCode
        // Boarding follows a remapped from-station only when it pointed at
        // the OLD from (code or name); an independently chosen boarding
        // station is user intent and is preserved (master audit D4).
        val boardingPoint = when {
            !adoptFrom -> journey.boardingPoint
            journey.boardingPoint.isBlank() -> journey.boardingPoint
            journey.boardingPoint.equals(journey.fromCode, ignoreCase = true) ||
                journey.boardingPoint.equals(journey.fromName, ignoreCase = true) ->
                newFromCode
            else -> journey.boardingPoint
        }
        return journey.copy(
            fromCode = newFromCode,
            fromName = if (adoptFrom) selFromName else journey.fromName,
            toCode = if (adoptTo) selToCode else journey.toCode,
            toName = if (adoptTo) selToName else journey.toName,
            boardingPoint = boardingPoint,
            trainNumber = if (adoptIdentity) number else journey.trainNumber,
            trainName = if (adoptIdentity) selection.name.trim() else journey.trainName,
            travelClass = selection.travelClass.trim().ifBlank { journey.travelClass },
            date = cleanDate.ifBlank { journey.date },
            quota = if (cleanQuota.isNotBlank()) quotaDisplayName(cleanQuota) else journey.quota,
            selectedTrain = selection
        )
    }
}

fun parseRunningDays(raw: String, selectedWeekdayIndex: Int = -1): List<RunningDayInfo> {
    val letters = charArrayOf('M', 'T', 'W', 'T', 'F', 'S', 'S')
    val clean = raw.trim().uppercase(Locale.ROOT)
    if (clean.length == 7 && clean.all { it == '0' || it == '1' || it == 'Y' || it == 'N' }) {
        return letters.mapIndexed { idx, ch ->
            val runs = clean[idx] == '1' || clean[idx] == 'Y'
            RunningDayInfo(
                letter = ch,
                state = if (runs) RunningDayState.RUNS else RunningDayState.DOES_NOT_RUN,
                selected = idx == selectedWeekdayIndex
            )
        }
    }
    if (clean.length == 7 && clean.all { it in "MTWFS-" }) {
        return letters.mapIndexed { idx, ch ->
            val runs = clean[idx] != '-'
            RunningDayInfo(
                letter = ch,
                state = if (runs) RunningDayState.RUNS else RunningDayState.DOES_NOT_RUN,
                selected = idx == selectedWeekdayIndex
            )
        }
    }
    val tokens = clean.split(Regex("[^A-Z]+")).filter { it.isNotBlank() }
    val fullNames = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY")
    val shortNames = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
    val matched = tokens.map { tok ->
        when {
            tok in fullNames -> fullNames.indexOf(tok)
            tok in shortNames -> shortNames.indexOf(tok)
            else -> -1
        }
    }
    if (matched.isNotEmpty() && matched.none { it < 0 }) {
        val set = matched.toSet()
        return letters.mapIndexed { idx, ch ->
            RunningDayInfo(
                letter = ch,
                state = if (idx in set) RunningDayState.RUNS else RunningDayState.DOES_NOT_RUN,
                selected = idx == selectedWeekdayIndex
            )
        }
    }
    return letters.mapIndexed { idx, ch ->
        RunningDayInfo(letter = ch, state = RunningDayState.UNKNOWN, selected = idx == selectedWeekdayIndex)
    }
}
