package com.quickbooking.app.ui.webview

import com.google.gson.Gson
import com.quickbooking.app.data.model.BackupClassOrder
import com.quickbooking.app.data.model.BookingOptions
import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.Passenger
import com.quickbooking.app.data.model.isValidTrainNumber
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.model.quotaDisplayName
import com.quickbooking.app.domain.Validation
import java.util.Locale

private fun safeStr(value: String?): String = value ?: ""

data class PayloadPassenger(
    val name: String,
    val age: Int,
    val genderCode: String,
    val genderLabel: String,
    val berthCode: String,
    val berthLabel: String,
    val mealCode: String,
    val mealLabel: String,
    val nationality: String,
    val dobOnly: Boolean,
    val dob: String,
    val idType: String,
    val idNumber: String,
    val concession: String,
    val cardNo: String,
    val cardValidity: String,
    val optBerth: Boolean,
    val bedRoll: Boolean,
    val bookIfBerth: Boolean = false
)

data class WebBookingPayload(
    val profileId: String,
    val formName: String,
    val fromCode: String,
    val fromDisplay: String,
    val toCode: String,
    val toDisplay: String,
    val dateDdMmYyyy: String,
    val dateSlash: String,
    val travelClass: String,
    val quotaCode: String,
    val quotaLabel: String,
    val quotaShortLabel: String,
    val trainNumber: String,
    val trainName: String,
    val boardingPoint: String,
    val username: String,
    val password: String,
    val loginManually: Boolean,
    val mobile: String,
    val fareLimit: Int,
    val noFood: Boolean,
    val autoUpgradation: Boolean,
    val bookOnlyIfConfirmed: Boolean,
    val autoRetryOnError: Boolean,
    val travelInsurance: Boolean,
    val autofillCaptchas: Boolean,
    val bookingOptionIndex: Int,
    val coachPreferred: Boolean,
    val coachId: String,
    val availabilityTiming: String,
    val autoSubmitCaptcha: Boolean = true,
    val clickOption: Int,
    val autoRefreshTime: String,
    val refreshSecIndex: Int,
    val gstin: String,
    val invoiceName: String,
    val invoiceFlat: String,
    val invoiceStreet: String,
    val invoicePin: String,
    val invoiceArea: String,
    val invoiceCity: String,
    val paymentModeCode: Int,
    val paymentModeLabel: String,
    val paymentMethod: String,
    val paymentMethodKey: String,
    val paymentMethodLabel: String,
    val pymtChoiceKey: String,
    val pymtAutofill: Boolean,
    val autofillOtp: Boolean,
    val bankChoice: String,
    val cardSegment: String,
    val cardGateway: String,
    val cardNumber: String,
    val cardHolder: String,
    val expMon: String,
    val expYr: String,
    val cvv: String,
    val cardPin: String,
    val upiMode: String,
    val upiMethod: String,
    val upiApp: String,
    val preferredUpiPackage: String,
    val vpa: String,
    val upiPin: String,
    val autofillUpi: Boolean,
    val qrPayment: Boolean,
    val bankingType: String,
    val corporateId: String,
    val netBankingUser: String,
    val netBankingPass: String,
    val eWallet: String,
    val walletUser: String,
    val walletPass: String,
    val walletAutoConfirm: Boolean = false,
    val staticPassword: String,
    val autofillCaptchaPassword: Boolean,
    val delaySec: String,
    val serverOffsetMs: Long = 0L,
    val passengers: List<PayloadPassenger>,
    val children: List<PayloadPassenger>,
    // Tatkal speed suite (appended at END with defaults so existing positional
    // constructions in callers/tests keep compiling unchanged).
    val dryRun: Boolean = false,
    val preWarmLogin: Boolean = false,
    val backupTrainNumber: String = "",
    val backupTrainName: String = "",
    val backupClasses: List<String> = emptyList(),
    val fallbackAutoSwitch: Boolean = false
)

object BookingPayloadBuilder {
    private val gson = Gson()

    /**
     * [qrPayOverride]: 1-tap QR Pay toggle. null = saved form as-is;
     * true = force the QR gate (SCAN_AND_PAY key, passenger-page BHIM/UPI
     * radio code 1) with the "BHIM/ UPI/ USSD" payment label and
     * "PhonePe UPI" as the UPI method when the saved one is blank;
     * false = force non-QR (a saved SCAN_AND_PAY form falls back to
     * IRCTC iPay without QR mode).
     */
    fun fromProfile(
        profile: BookingProfile,
        serverOffsetMs: Long = 0L,
        qrPayOverride: Boolean? = null
    ): WebBookingPayload {
        val j = profile.journey
        val inv = profile.invoice
        val pay = profile.payment
        val fromCode = Validation.extractStationCode(safeStr(j.fromCode))
            .ifBlank { Validation.extractStationCode(safeStr(j.fromName)) }
        val toCode = Validation.extractStationCode(safeStr(j.toCode))
            .ifBlank { Validation.extractStationCode(safeStr(j.toName)) }
        val fromName = safeStr(j.fromName).trim().substringBeforeLast(" - ").trim()
        val toName = safeStr(j.toName).trim().substringBeforeLast(" - ").trim()
        val apiDate = Validation.normalizeDateForApi(safeStr(j.date))
        val slashDate = Validation.formatDateForIrctc(apiDate)
        val qCode = quotaCode(safeStr(j.quota))
        val rawTrain = safeStr(j.trainNumber).trim()
        val safeTrain = if (isValidTrainNumber(rawTrain)) rawTrain else ""

        val clickOpt = when (safeStr(j.availabilityTiming)) {
            "AT_8AM" -> 0
            "ON_LOAD" -> 2
            else -> 1
        }
        val profileMethod = BookingOptions.normalizePaymentMethod(
            safeStr(pay.method).ifBlank { safeStr(j.paymentMethod) }
        )
        val normMethod = when (qrPayOverride) {
            true -> "SCAN_AND_PAY"
            false -> if (profileMethod == "SCAN_AND_PAY") "IRCTC_IPAY" else profileMethod
            null -> profileMethod
        }
        val pymtChoice = BookingOptions.pymtChoiceKey(normMethod)
        val pymtLabel = BookingOptions.paymentMethodLabel(normMethod)
        // 1-tap QR Pay (override=true) keeps the SCAN_AND_PAY key but
        // carries the BHIM/ UPI/ USSD label the passenger-page radio and
        // the Payment Methods gate actually use, not the saved-form
        // "Bharat QR / Scan & Pay" label.
        val effectivePaymentLabel =
            if (qrPayOverride == true) "BHIM/ UPI/ USSD" else pymtLabel
        val rawCardGateway = safeStr(pay.cardGateway).trim().ifBlank { safeStr(pay.cardSegment).trim() }
        // Mirror the form editor: its gateway dropdown DISPLAYS the first
        // gateway when nothing is saved, so a blank payload must apply that
        // first gateway for the methods that show the dropdown (DEBIT /
        // CREDIT / MULTIPLE) instead of silently skipping the tile. Generic
        // segment texts (e.g. "Credit Card") pass through for the JS
        // generic-category handling.
        val cardGateway = when {
            rawCardGateway in BookingOptions.CARD_GATEWAYS -> rawCardGateway
            rawCardGateway.isNotBlank() -> rawCardGateway
            normMethod in setOf("DEBIT_CARD", "CREDIT_CARD", "MULTIPLE_GATEWAY") ->
                BookingOptions.CARD_GATEWAYS.first()
            else -> rawCardGateway
        }
        // Reference QR chain (base.apk): QR payment selects the
        // passenger-page BHIM/UPI radio (code 1, ₹10+GST) — NOT the
        // ₹15 Credit/Cards radio, which routes to Multiple→PayU
        // checkout with no UPI QR. BHIM/UPI lands on IRCTC's Pay & Book
        // provider list (PhonePe/Paytm/PayU) where the configured UPI
        // provider's QR gateway opens.
        val qrPayment = when (qrPayOverride) {
            true -> true
            false -> false
            null -> BookingOptions.isQrPayment(normMethod, safeStr(pay.upiMode))
        }
        val normalizedMode = BookingOptions.normalizePassengerPaymentMode(safeStr(j.paymentMode))
        val pymtModeCode = when {
            qrPayment -> 1
            normalizedMode.contains("BHIM/UPI", ignoreCase = true) -> 1
            else -> 0
        }
        val primaryClass = safeStr(j.travelClass).trim().uppercase(Locale.ROOT).ifBlank { "SL" }
        val bankMethods = setOf("NETBANKING", "CREDIT_CARD", "MULTIPLE_GATEWAY")
        val bankChoice = when {
            normMethod == "UPI_VPA" -> safeStr(pay.upiMethod).trim()
            BookingOptions.requiresUpiFields(normMethod) ->
                safeStr(pay.bank).trim().ifBlank { safeStr(pay.upiMethod).trim() }
                    .ifBlank {
                        if (normMethod in bankMethods) BookingOptions.BANKS.first() else ""
                    }
            normMethod in bankMethods ->
                safeStr(pay.bank).trim().ifBlank { BookingOptions.BANKS.first() }
            else -> safeStr(pay.bank).trim()
        }

        return WebBookingPayload(
            profileId = profile.id,
            formName = profile.name,
            fromCode = fromCode,
            fromDisplay = if (fromName.isNotBlank() && fromName != fromCode) "$fromName - $fromCode" else fromCode,
            toCode = toCode,
            toDisplay = if (toName.isNotBlank() && toName != toCode) "$toName - $toCode" else toCode,
            dateDdMmYyyy = apiDate,
            dateSlash = slashDate,
            travelClass = primaryClass,
            quotaCode = qCode,
            quotaLabel = irctcQuotaName(qCode),
            quotaShortLabel = quotaDisplayName(qCode),
            trainNumber = safeTrain,
            trainName = safeStr(j.trainName).trim(),
            boardingPoint = Validation.extractStationCode(safeStr(j.boardingPoint)),
            username = safeStr(j.username).trim(),
            password = safeStr(j.password),
            loginManually = j.loginManually,
            mobile = safeStr(j.mobile).trim(),
            fareLimit = j.fareLimit,
            noFood = j.noFood,
            autoUpgradation = j.autoUpgradation,
            bookOnlyIfConfirmed = j.bookOnlyIfConfirmed,
            autoRetryOnError = j.autoRetryOnError,
            travelInsurance = j.travelInsurance,
            autofillCaptchas = j.autofillCaptchas,
            bookingOptionIndex = bookingChoiceToIndex(safeStr(j.bookingOption)),
            coachPreferred = j.coachPreferred,
            coachId = safeStr(j.coachId).trim(),
            availabilityTiming = safeStr(j.availabilityTiming),
            autoSubmitCaptcha = j.autoSubmitCaptcha,
            clickOption = clickOpt,
            autoRefreshTime = BookingOptions.normalizeRefreshTime(j.autoRefreshTime),
            refreshSecIndex = BookingOptions.refreshSecondsIndex(j.autoRefreshTime),
            gstin = safeStr(inv.gstin).trim(),
            invoiceName = safeStr(inv.name).trim(),
            invoiceFlat = safeStr(inv.flatOrBlock).ifBlank { safeStr(inv.doorOrDoorBlock) }.trim(),
            invoiceStreet = safeStr(inv.streetOrLane).trim(),
            invoicePin = safeStr(inv.pin).trim(),
            invoiceArea = safeStr(inv.areaOrLocality).trim(),
            invoiceCity = safeStr(inv.city).trim(),
            paymentModeCode = pymtModeCode,
            paymentModeLabel = normalizedMode,
            paymentMethod = effectivePaymentLabel,
            paymentMethodKey = pymtChoice,
            paymentMethodLabel = effectivePaymentLabel,
            pymtChoiceKey = pymtChoice,
            pymtAutofill = !pay.fillManually,
            autofillOtp = pay.autofillOtp,
            bankChoice = bankChoice,
            cardSegment = cardGateway,
            cardGateway = cardGateway,
            cardNumber = safeStr(pay.cardNumber).trim(),
            cardHolder = safeStr(pay.nameOnCard).trim(),
            expMon = safeStr(pay.expiryMonth).trim(),
            expYr = safeStr(pay.expiryYear).trim(),
            cvv = safeStr(pay.cvv).trim(),
            cardPin = safeStr(pay.cardPin).trim(),
            upiMode = when (qrPayOverride) {
                true -> "Pay using QR"
                false -> safeStr(pay.upiMode).trim()
                    .takeUnless { it.equals("Pay using QR", ignoreCase = true) }
                    ?: "Pay using UPI app"
                null -> safeStr(pay.upiMode).trim()
            },
            upiMethod = if (qrPayOverride == true && safeStr(pay.upiMethod).isBlank()) {
                "PhonePe UPI"
            } else {
                safeStr(pay.upiMethod).trim()
            },
            upiApp = safeStr(pay.upiApp).trim(),
            preferredUpiPackage = safeStr(pay.preferredUpiPackage).trim(),
            vpa = safeStr(pay.vpa).trim(),
            upiPin = safeStr(pay.upiPin),
            autofillUpi = pay.autofillUpi,
            qrPayment = qrPayment,
            bankingType = safeStr(pay.bankingType).trim(),
            corporateId = safeStr(pay.corporateId).trim(),
            netBankingUser = safeStr(pay.netBankingUsername).trim(),
            netBankingPass = safeStr(pay.netBankingPassword),
            eWallet = safeStr(pay.eWallet).trim(),
            walletUser = safeStr(pay.walletUsername).trim(),
            walletPass = safeStr(pay.walletPassword),
            walletAutoConfirm = pay.walletAutoConfirm,
            staticPassword = safeStr(pay.staticPassword),
            autofillCaptchaPassword = pay.autofillCaptchaPassword,
            delaySec = safeStr(pay.delaySec).ifBlank { "No delay" },
            serverOffsetMs = serverOffsetMs,
            passengers = profile.passengers.map { mapPassenger(it, isChild = false) },
            children = profile.children.map { mapPassenger(it, isChild = true) },
            dryRun = j.dryRun,
            preWarmLogin = j.preWarmLogin,
            backupTrainNumber = safeStr(j.backupTrainNumber).trim(),
            backupTrainName = safeStr(j.backupTrainName).trim(),
            // Ordered fallback classes EXCLUDING the primary class.
            backupClasses = BackupClassOrder.orderedClasses(primaryClass, safeStr(j.backupClasses)).drop(1),
            fallbackAutoSwitch = j.fallbackAutoSwitch
        )
    }

    fun toJson(payload: WebBookingPayload): String = gson.toJson(payload)

    private fun mapPassenger(p: Passenger, isChild: Boolean): PayloadPassenger {
        val gCode = when (safeStr(p.gender).trim().uppercase(Locale.ROOT)) {
            "F", "FEMALE" -> "F"
            "T", "TRANSGENDER" -> "T"
            else -> "M"
        }
        val gLabel = when (gCode) {
            "F" -> "Female"
            "T" -> "Transgender"
            else -> "Male"
        }
        val berth = safeStr(p.berth).trim().uppercase(Locale.ROOT)
        val bCode = when {
            berth == "LB" || berth == "LOWER" -> "LB"
            berth == "MB" || berth == "MIDDLE" -> "MB"
            berth == "UB" || berth == "UPPER" -> "UB"
            berth == "SL" || berth == "SIDE LOWER" -> "SL"
            berth == "SU" || berth == "SIDE UPPER" -> "SU"
            berth == "WS" || berth == "WINDOW SIDE" -> "WS"
            berth == "CB" || berth == "CABIN" -> "CB"
            berth == "CP" || berth == "COUPE" -> "CP"
            else -> ""
        }
        val bLabel = when (bCode) {
            "LB" -> "LOWER"
            "MB" -> "MIDDLE"
            "UB" -> "UPPER"
            "SL" -> "SIDE LOWER"
            "SU" -> "SIDE UPPER"
            "WS" -> "WINDOW SIDE"
            "CB" -> "CABIN"
            "CP" -> "COUPE"
            else -> "NO PREFERENCE"
        }
        val meal = safeStr(p.meal).trim().uppercase(Locale.ROOT)
        val mCode = when {
            meal.contains("NON") && meal.contains("DIABETIC") -> "G"
            meal.contains("DIABETIC") -> "F"
            meal.contains("JAIN") -> "J"
            meal.contains("NON") -> "N"
            meal.contains("VEG") -> "V"
            else -> "D"
        }
        val safeAge = if (isChild) {
            (p.age ?: 2).coerceIn(0, 4)
        } else {
            (p.age ?: 25).coerceIn(1, 125)
        }
        return PayloadPassenger(
            name = safeStr(p.name).trim(),
            age = safeAge,
            genderCode = gCode,
            genderLabel = gLabel,
            berthCode = bCode,
            berthLabel = bLabel,
            mealCode = mCode,
            mealLabel = safeStr(p.meal).trim(),
            nationality = safeStr(p.nationality).trim().ifBlank { "India" },
            dobOnly = p.dobOnly,
            dob = safeStr(p.dob).trim(),
            idType = safeStr(p.idType).trim(),
            idNumber = safeStr(p.idNumber).trim(),
            concession = safeStr(p.concession).trim(),
            cardNo = safeStr(p.cardNo).trim(),
            cardValidity = safeStr(p.cardValidity).trim(),
            optBerth = p.optBerth,
            bedRoll = p.bedRoll,
            bookIfBerth = p.bookIfBerth
        )
    }

    private fun irctcQuotaName(code: String): String = when (code) {
        "TQ" -> "TATKAL"
        "PT" -> "PREMIUM TATKAL"
        "LD" -> "LADIES"
        "SS" -> "LOWER BERTH/SR.CITIZEN"
        "HP" -> "PERSON WITH DISABILITY"
        "DP" -> "DUTY PASS"
        else -> "GENERAL"
    }

    private fun bookingChoiceToIndex(option: String): Int {
        val o = option.lowercase(Locale.ROOT)
        return when {
            o.contains("same coach") -> 1
            o.contains("1 lower") -> 2
            o.contains("2 lower") -> 3
            else -> 0
        }
    }
}
