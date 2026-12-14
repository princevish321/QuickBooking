package com.quickbooking.app.ui.home

import com.quickbooking.app.data.model.BookingProfile
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/**
 * Pure readiness check for a saved form (no Android deps beyond java.time).
 *
 * [Health.ready] is true exactly when [Health.reasons] is empty. Reasons use
 * the fixed contract strings so callers can display or match them directly:
 * "Date is in the past", "No passengers added",
 * "Passenger details incomplete", "Missing IRCTC username/password".
 *
 * The train-weekday check is intentionally omitted: neither [BookingProfile],
 * its Journey nor its SelectedTrain carries running-days data (only the
 * transient Availability model does), so no weekday mismatch can be evaluated
 * from a saved profile.
 */
object FormHealth {

    data class Health(val ready: Boolean, val reasons: List<String>)

    private const val REASON_PAST_DATE = "Date is in the past"
    private const val REASON_NO_PASSENGERS = "No passengers added"
    private const val REASON_INCOMPLETE_PASSENGER = "Passenger details incomplete"
    private const val REASON_MISSING_CREDENTIALS = "Missing IRCTC username/password"

    // Same accepted forms as Validation.parseDate (dd-MM-yyyy, ISO, dd/MM/yyyy),
    // strict so impossible dates (31-02-...) fail instead of rolling over.
    private val displayFormat: DateTimeFormatter = DateTimeFormatter
        .ofPattern("dd-MM-uuuu", Locale.ENGLISH)
        .withResolverStyle(ResolverStyle.STRICT)
    private val slashFormat: DateTimeFormatter = DateTimeFormatter
        .ofPattern("dd/MM/uuuu", Locale.ENGLISH)
        .withResolverStyle(ResolverStyle.STRICT)

    fun evaluate(profile: BookingProfile, today: LocalDate): Health {
        val reasons = mutableListOf<String>()
        val journey = profile.journey

        // An unparseable date cannot be shown to be today/future, so it is
        // reported with the same reason (never ready on an unknown date).
        val journeyDate = parseDate(journey.date)
        if (journeyDate == null || journeyDate.isBefore(today)) {
            reasons += REASON_PAST_DATE
        }

        if (profile.passengers.isEmpty()) {
            reasons += REASON_NO_PASSENGERS
        } else if (profile.passengers.any { it.name.isBlank() || (it.age ?: 0) <= 0 }) {
            // Passenger.age is nullable; null counts as incomplete (<= 0).
            // Children are not checked here: age 0 is valid for them.
            reasons += REASON_INCOMPLETE_PASSENGER
        }

        // Manual login needs no stored credentials (mirrors Validation).
        if (!journey.loginManually &&
            (journey.username.isBlank() || journey.password.isBlank())
        ) {
            reasons += REASON_MISSING_CREDENTIALS
        }

        return Health(ready = reasons.isEmpty(), reasons = reasons)
    }

    private fun parseDate(value: String): LocalDate? {
        val text = value.trim()
        if (text.isEmpty()) return null
        for (fmt in listOf(displayFormat, DateTimeFormatter.ISO_LOCAL_DATE, slashFormat)) {
            runCatching { LocalDate.parse(text, fmt) }.getOrNull()?.let { return it }
        }
        return null
    }
}
