package com.quickbooking.app.data.remote

import java.util.Locale

enum class AvailabilityCategory {
    AVAILABLE,
    RAC,
    WAITLIST,
    NOT_AVAILABLE,
    UNKNOWN
}

data class ParsedAvailability(
    val display: String,
    val category: AvailabilityCategory,
    val availableCount: Int? = null
)

object AvailabilityParser {
    private val digitsRegex = Regex("(\\d+)")
    private val trailingHashRegex = Regex("#+\\s*$")
    private val whitespaceRegex = Regex("\\s+")
    private val paddedAvlRegex = Regex("\\b(AVL|AVAILABLE|CURR_AVBL|GNWL|TQWL|RLWL|PQWL|WL|RAC)[\\s-]+0+(\\d+)\\b", RegexOption.IGNORE_CASE)

    /**
     * IRCTC/ConfirmTkt availability strings come in several shapes:
     *  - AVAILABLE-0027 / AVAILABLE-84#  -> 27 / 84 seats
     *  - AVL 27 / AVL 84#
     *  - CURR_AVBL-0054
     *  - NOT AVAILABLE / REGRET / TRAIN DEPARTED / NO MORE BOOKING
     *  - GNWL 40/WL 5, RAC 3, TQWL15/WL13
     * A trailing '#' is a footnote marker, never part of the seat count.
     */
    fun parse(rawStatus: String?, displayName: String? = null): ParsedAvailability {
        val raw = rawStatus?.trim().orEmpty()
        val display = displayName?.trim().orEmpty()
        val combined = display.ifEmpty { raw }
        if (combined.isEmpty()) {
            return ParsedAvailability("Check", AvailabilityCategory.UNKNOWN, null)
        }
        val upper = raw.ifEmpty { combined }.uppercase(Locale.ROOT)
        val dispUpper = combined.uppercase(Locale.ROOT)

        if (dispUpper.contains("NOT AVAILABLE") || upper.contains("NOT AVAILABLE") ||
            upper.contains("NO MORE BOOKING") || upper.contains("CLASS NOT EXIST") ||
            upper.contains("CANCEL")
        ) {
            return ParsedAvailability(
                display = label(display, "Not Available"),
                category = AvailabilityCategory.NOT_AVAILABLE,
                availableCount = null
            )
        }
        if (upper.contains("TRAIN DEPARTED") || dispUpper.contains("TRAIN DEPARTED")) {
            return ParsedAvailability(
                display = label(display, "Train Departed"),
                category = AvailabilityCategory.NOT_AVAILABLE,
                availableCount = null
            )
        }
        if (upper.contains("REGRET") || dispUpper.contains("REGRET")) {
            return ParsedAvailability(
                display = label(display, "REGRET"),
                category = AvailabilityCategory.NOT_AVAILABLE,
                availableCount = null
            )
        }
        if (upper.contains("RAC")) {
            // RAC/waitlist numbers are queue positions, not available seats: keep the
            // display text but never expose them as an available-seat count.
            // Checked before CURR_AVBL composites like "CURR_AVBL/WL 12".
            return ParsedAvailability(label(display, raw), AvailabilityCategory.RAC, null)
        }
        if (upper.contains("WL")) {
            return ParsedAvailability(label(display, raw), AvailabilityCategory.WAITLIST, null)
        }
        if (upper.startsWith("AVAILABLE") || upper.startsWith("AVL") || upper.startsWith("CURR")) {
            val count = digitsRegex.findAll(upper).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
            if (count == 0) {
                // AVL 0000 / AVAILABLE-0000 means zero seats available, never AVAILABLE.
                return ParsedAvailability(
                    display = label(display, "Not Available"),
                    category = AvailabilityCategory.NOT_AVAILABLE,
                    availableCount = 0
                )
            }
            val cleaned = clean(display)
            val label = when {
                cleaned.isNotEmpty() -> cleaned
                count != null -> "AVL $count"
                else -> "Available"
            }
            return ParsedAvailability(label, AvailabilityCategory.AVAILABLE, count)
        }
        return ParsedAvailability(clean(combined), AvailabilityCategory.UNKNOWN, null)
    }

    private fun label(display: String, fallback: String): String {
        val cleaned = clean(display)
        return if (cleaned.isNotEmpty()) cleaned else clean(fallback)
    }

    private fun clean(text: String): String {
        val stripped = text.replace(trailingHashRegex, "")
            .replace(whitespaceRegex, " ")
            .trim()
        // IRCTC pads live seat counts (AVL 0001 / AVL 0008 / AVL 0011).
        // Normalize the display to AVL 1 / AVL 8 / AVL 11.
        return paddedAvlRegex.replace(stripped) { match ->
            "${match.groupValues[1].uppercase(Locale.ROOT)} ${match.groupValues[2]}"
        }
    }
}
