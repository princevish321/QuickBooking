package com.quickbooking.app.data.model

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

@Immutable
data class MasterPassenger(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "",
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
    val bookIfBerth: Boolean = false
) {
    fun displayLabel(): String = label.trim().ifBlank { name.trim() }

    fun toPassenger(): Passenger = Passenger(
        name = name,
        age = age,
        gender = gender,
        berth = berth,
        meal = meal,
        nationality = nationality,
        dobOnly = dobOnly,
        dob = dob,
        idType = idType,
        idNumber = idNumber,
        concession = concession,
        optBerth = optBerth,
        bedRoll = bedRoll,
        bookIfBerth = bookIfBerth
    )

    companion object {
        fun fromPassenger(p: Passenger, label: String = ""): MasterPassenger = MasterPassenger(
            label = label.trim().ifBlank { p.name.trim() },
            name = p.name,
            age = p.age,
            gender = p.gender,
            berth = p.berth,
            meal = p.meal,
            nationality = p.nationality,
            dobOnly = p.dobOnly,
            dob = p.dob,
            idType = p.idType,
            idNumber = p.idNumber,
            concession = p.concession,
            optBerth = p.optBerth,
            bedRoll = p.bedRoll,
            bookIfBerth = p.bookIfBerth
        )
    }
}

@Immutable
data class PassengerGroup(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val passengers: List<Passenger> = emptyList(),
    val children: List<Passenger> = emptyList()
)

@Immutable
data class PnrRecord(
    val pnr: String = "",
    val trainNumber: String = "",
    val trainName: String = "",
    val fromCode: String = "",
    val fromName: String = "",
    val toCode: String = "",
    val toName: String = "",
    val date: String = "",
    val fare: String = "",
    val status: String = "Booked",
    val chartStatus: String = "",
    val passengerSummary: String = "",
    val travelClass: String? = null,
    val quota: String? = null,
    val coachBerth: String? = null,
    val lastCheckedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
data class PinnedSeatDrop(
    val id: String = UUID.randomUUID().toString(),
    val trainNumber: String = "",
    val trainName: String = "",
    val fromCode: String = "",
    val fromName: String = "",
    val toCode: String = "",
    val toName: String = "",
    val travelClass: String = "",
    val quota: String = "GN",
    val date: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val lastCheckedAt: Long = 0L,
    val lastStatus: String = ""
) {
    fun key(): String = listOf(
        trainNumber.trim(), fromCode.trim().uppercase(Locale.ROOT),
        toCode.trim().uppercase(Locale.ROOT), travelClass.trim().uppercase(Locale.ROOT),
        quotaCode(quota), date.trim()
    ).joinToString("|")
}

enum class PingLevel { GOOD, OK, SLOW, UNKNOWN }

object IrctcPing {
    fun levelFor(ms: Long?): PingLevel = when {
        ms == null || ms < 0L -> PingLevel.UNKNOWN
        ms < 120L -> PingLevel.GOOD
        ms <= 350L -> PingLevel.OK
        else -> PingLevel.SLOW
    }

    fun label(ms: Long?): String = when (levelFor(ms)) {
        PingLevel.UNKNOWN -> "— ms"
        else -> "${ms}ms"
    }
}

object TatkalPreWarm {
    const val LEAD_MINUTES = 3

    fun openMinutes(travelClass: String, quota: String): Int {
        val q = quotaCode(quota)
        if (q != "TQ" && q != "PT") return 8 * 60
        val cls = travelClass.trim().uppercase(Locale.ROOT)
        return if (cls in setOf("SL", "FC", "2S")) 11 * 60 else 10 * 60
    }

    fun isTatkalWindow(travelClass: String, quota: String): Boolean =
        quotaCode(quota) == "TQ" || quotaCode(quota) == "PT"

    fun windowStartEpochMs(
        serverNowMs: Long,
        travelClass: String,
        quota: String,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(serverNowMs), zone)
        val open = dt.toLocalDate().atTime(openMinutes(travelClass, quota) / 60, openMinutes(travelClass, quota) % 60)
        return open.minusMinutes(LEAD_MINUTES.toLong()).atZone(zone).toInstant().toEpochMilli()
    }

    fun nextWindowStartDeviceEpochMs(
        nowMs: Long,
        serverOffsetMs: Long,
        travelClass: String,
        quota: String,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val serverNow = nowMs + serverOffsetMs
        var start = windowStartEpochMs(serverNow, travelClass, quota, zone)
        if (serverNow >= start) {
            // Already at/past today's pre-warm start: next opening is tomorrow's
            // only when today's window is fully over (after open + 60 min);
            // callers use isWithinWindow for the immediate case.
            val openMs = start + LEAD_MINUTES * 60_000L
            if (serverNow >= openMs + 60 * 60_000L) {
                start = windowStartEpochMs(serverNow + 24 * 3600_000L, travelClass, quota, zone)
            } else {
                return nowMs
            }
        }
        return start - serverOffsetMs
    }

    /** Pre-Warm auto-start instant: 30s after the pre-warm window start
     *  (09:57:30 for the 10:00 AC opening, 10:57:30 for 11:00 SL/2S).
     *  When already inside the window this is now+30s (still before open
     *  during the lead-in; immediately useful after opening). */
    fun preWarmAutoGoEpochMs(
        nowMs: Long,
        serverOffsetMs: Long,
        travelClass: String,
        quota: String,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long = nextWindowStartDeviceEpochMs(nowMs, serverOffsetMs, travelClass, quota, zone) + 30_000L

    fun isWithinWindow(
        nowMs: Long,
        serverOffsetMs: Long,
        travelClass: String,
        quota: String,
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        val serverNow = nowMs + serverOffsetMs
        val start = windowStartEpochMs(serverNow, travelClass, quota, zone)
        val openMs = start + LEAD_MINUTES * 60_000L
        // Immediate once pre-warm start is reached today; stays "within" for the
        // first hour after opening (session keep-alive relevance window).
        return serverNow in start until (openMs + 60 * 60_000L)
    }

    /** Journey-specific pre-warm pending check: defer only while THIS
     *  journey's tatkal opening is still ahead (minus the lead-in). Once
     *  the opening instant has passed, tatkal booking stays open all day
     *  and injection must happen immediately — never defer to a later
     *  day's generic window (the old open+60min cap froze 1/6 Init for
     *  launches after the window hour). */
    fun isJourneyWindowPending(serverNowMs: Long, journeyOpenEpochMs: Long): Boolean =
        serverNowMs < journeyOpenEpochMs - LEAD_MINUTES * 60_000L
}

object BackupClassOrder {
    fun parseCsv(csv: String?): List<String> =
        csv.orEmpty().split(',', ';', ' ', '\n')
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .distinct()

    fun orderedClasses(primary: String, backupCsv: String?): List<String> {
        val valid = BookingOptions.TRAVEL_CLASSES.map { it.uppercase(Locale.ROOT) }.toSet()
        val head = primary.trim().uppercase(Locale.ROOT)
        val out = mutableListOf<String>()
        if (head.isNotBlank()) out += head
        parseCsv(backupCsv).forEach { c -> if (c in valid && c !in out) out += c }
        return out
    }

    fun nextAfter(current: String, ordered: List<String>): String? {
        val cur = current.trim().uppercase(Locale.ROOT)
        val idx = ordered.indexOfFirst { it.equals(cur, ignoreCase = true) }
        if (idx < 0) return ordered.firstOrNull()
        return ordered.getOrNull(idx + 1)
    }

    fun isUnavailableStatus(status: String?): Boolean {
        val s = status.orEmpty().trim().uppercase(Locale.ROOT)
        if (s.isEmpty()) return false
        return s.contains("NOT AVAILABLE") || s.contains("REGRET") ||
            s.contains("NO MORE BOOKING") || s.startsWith("WL") ||
            s.contains(" WL ") || s.endsWith("WL") || s.contains("WL ")
    }
}

object SeatDropPolicy {
    fun isPinnable(status: String?): Boolean {
        val s = status.orEmpty().trim().uppercase(Locale.ROOT)
        if (s.isEmpty() || s == "CHECK") return true
        if (isZeroSeatAvl(s)) return true
        return s.contains("NOT AVAILABLE") || s.contains("REGRET") ||
            s.contains("WL") || s.contains("RAC")
    }

    fun isConfirmedSeat(status: String?): Boolean {
        val s = status.orEmpty().trim().uppercase(Locale.ROOT)
        if (s.isEmpty()) return false
        if (s.contains("NOT AVAILABLE") || s.contains("REGRET") || s.contains("WL") ||
            s.contains("RAC") || s == "CHECK"
        ) return false
        // AVL 0 / AVAILABLE-0000 / CURR_AVBL-0000 are zero seats, never confirmed.
        if (isZeroSeatAvl(s)) return false
        return s.startsWith("AVAILABLE") || s.startsWith("AVL") || s.startsWith("CURR") ||
            s.contains("AVAILABLE") || s == "AVAILABLE"
    }

    private fun isZeroSeatAvl(s: String): Boolean {
        if (!s.startsWith("AVAILABLE") && !s.startsWith("AVL") && !s.startsWith("CURR")) return false
        val lastDigits = Regex("\\d+").findAll(s).lastOrNull()?.value ?: return false
        return lastDigits.toIntOrNull() == 0
    }

    fun shouldNotify(previousStatus: String?, currentStatus: String?): Boolean =
        isConfirmedSeat(currentStatus) && !isConfirmedSeat(previousStatus)
}

object AlternateQuota {
    fun suggestions(currentQuota: String): List<String> {
        val cur = quotaCode(currentQuota)
        return when (cur) {
            "PT" -> emptyList()
            "CURR_AVBL" -> listOf("PT")
            "TQ" -> listOf("PT", "CURR_AVBL")
            else -> listOf("PT", "CURR_AVBL")
        }
    }

    fun label(code: String): String = when (quotaCode(code)) {
        "PT" -> "Premium Tatkal"
        "CURR_AVBL" -> "Current Avbl"
        else -> code.trim().uppercase(Locale.ROOT)
    }
}
