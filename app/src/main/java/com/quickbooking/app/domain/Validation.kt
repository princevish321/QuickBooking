package com.quickbooking.app.domain

import com.quickbooking.app.data.model.BookingProfile
import com.quickbooking.app.data.model.isValidTrainNumber
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

object Validation {
    const val MAX_PASSENGERS = 6
    const val MAX_CHILDREN = 2

    private val strictDisplayFormat: DateTimeFormatter = DateTimeFormatter
        .ofPattern("dd-MM-uuuu", Locale.ENGLISH)
        .withResolverStyle(ResolverStyle.STRICT)

    private val parenCodeRegex = Regex("\\(([A-Za-z0-9]{1,8})\\)")
    private val stationCodeRegex = Regex("[A-Za-z0-9]{1,8}")

    private val slashDisplayFormat: DateTimeFormatter = DateTimeFormatter
        .ofPattern("dd/MM/uuuu", Locale.ENGLISH)
        .withResolverStyle(ResolverStyle.STRICT)

    fun extractStationCode(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ""
        val afterDash = if (text.contains(" - ")) text.substringAfterLast(" - ").trim() else text
        val paren = parenCodeRegex.find(text)?.groupValues?.getOrNull(1)
        val candidate = when {
            afterDash.matches(stationCodeRegex) -> afterDash
            !paren.isNullOrBlank() -> paren
            else -> text
        }
        return candidate.trim().uppercase(Locale.ROOT)
    }

    fun parseDate(value: String): LocalDate? {
        val text = value.trim()
        if (text.isEmpty()) return null
        val formatters = listOf(strictDisplayFormat, DateTimeFormatter.ISO_LOCAL_DATE, slashDisplayFormat)
        for (fmt in formatters) {
            runCatching { LocalDate.parse(text, fmt) }.getOrNull()?.let { return it }
        }
        return null
    }

    fun formatDate(date: LocalDate): String = date.format(strictDisplayFormat)

    /**
     * Normalizes dates (including ISO yyyy-MM-dd or dd/MM/yyyy) to dd-MM-yyyy required by
     * confirmtkt and QuickBooking forms. Returns blank string if invalid.
     */
    fun normalizeDateForApi(raw: String): String {
        val parsed = parseDate(raw) ?: return ""
        return parsed.format(strictDisplayFormat)
    }

    fun formatDateForIrctc(raw: String): String {
        val parsed = parseDate(raw) ?: return raw.trim()
        return parsed.format(slashDisplayFormat)
    }

    fun isValidStationValue(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        val code = extractStationCode(trimmed)
        if (code.length !in 1..6 || !code.all { it.isLetterOrDigit() }) return false
        return trimmed.contains(" - ") || !trimmed.contains(' ')
    }

    fun dateToUtcMillis(dateStr: String): Long? {
        val parsed = parseDate(dateStr) ?: return null
        return parsed.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    fun utcMillisToDateString(utcMillis: Long): String {
        val localDate = java.time.Instant.ofEpochMilli(utcMillis)
            .atZone(java.time.ZoneOffset.UTC)
            .toLocalDate()
        return formatDate(localDate)
    }

    fun isValidDate(value: String, today: LocalDate = LocalDate.now()): Boolean {
        val parsed = parseDate(value) ?: return false
        return !parsed.isBefore(today)
    }

    fun weekdayIndex(dateStr: String): Int {
        val parsed = parseDate(dateStr) ?: return -1
        return parsed.dayOfWeek.value - 1
    }

    fun validate(profile: BookingProfile, today: LocalDate = LocalDate.now()): List<String> {
        val errors = mutableListOf<String>()
        if (profile.name.isBlank()) {
            errors += "Form name is required"
        }
        val j = profile.journey
        val fromRaw = j.fromCode.ifBlank { j.fromName }
        val toRaw = j.toCode.ifBlank { j.toName }
        val from = extractStationCode(fromRaw)
        val to = extractStationCode(toRaw)
        if (!isValidStationValue(fromRaw)) errors += "Select a valid From station"
        if (!isValidStationValue(toRaw)) errors += "Select a valid To station"
        if (from.isNotBlank() && from == to) {
            errors += "From and To stations must be different"
        }
        if (!isValidDate(j.date, today)) {
            errors += "Valid travel date (dd-MM-yyyy) is required"
        }
        if (j.travelClass.isBlank()) {
            errors += "Travel class is required"
        }
        if (!j.loginManually && j.username.isBlank()) {
            errors += "IRCTC username is required unless manual login is enabled"
        }
        if (!j.loginManually && j.password.isBlank()) {
            errors += "IRCTC password is required unless manual login is enabled"
        }
        if (profile.passengers.isEmpty()) {
            errors += "At least one passenger is required"
        } else if (profile.passengers.size > MAX_PASSENGERS) {
            errors += "Maximum $MAX_PASSENGERS passengers allowed"
        }
        if (profile.children.size > MAX_CHILDREN) {
            errors += "Maximum $MAX_CHILDREN children allowed"
        }
        profile.passengers.forEachIndexed { idx, p ->
            val label = "Passenger ${idx + 1}"
            if (p.name.isBlank()) errors += "$label name is required"
            val age = p.age ?: 0
            if (age !in 1..125) errors += "$label age must be between 1 and 125"
        }
        profile.children.forEachIndexed { idx, c ->
            val label = "Child ${idx + 1}"
            if (c.name.isBlank()) errors += "$label name is required"
            val age = c.age ?: -1
            if (age !in 0..4) errors += "$label age must be between 0 and 4"
        }
        val mobile = j.mobile.trim()
        if (mobile.isNotEmpty() && !mobile.matches(Regex("^[6-9]\\d{9}$"))) {
            errors += "Mobile number must be a valid 10-digit Indian mobile number"
        }
        val gstin = profile.invoice.gstin.trim()
        if (gstin.isNotEmpty()) {
            if (!profile.invoice.pin.trim().matches(Regex("^\\d{6}$"))) {
                errors += "GST invoice PIN must be a valid 6-digit pincode"
            }
        }
        return errors
    }

    fun validateForBooking(profile: BookingProfile, today: LocalDate = LocalDate.now()): List<String> {
        val errors = validate(profile, today).toMutableList()
        val trainNo = profile.journey.trainNumber.trim()
        if (trainNo.equals("SEARCH", ignoreCase = true) || !isValidTrainNumber(trainNo)) {
            errors += "Select a valid live train number before starting WebView booking"
        }
        return errors
    }
}
