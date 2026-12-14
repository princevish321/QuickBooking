package com.quickbooking.app.data.local

import android.content.Context
import com.quickbooking.app.data.model.SlotStatus
import java.io.File

/** Cross-process snapshot of one slot's live status, mirrored via a tiny file. */
data class SlotStatusSnapshot(
    val slot: Int,
    val status: SlotStatus,
    val tag: String = "",
    val formId: String = "",
    val updatedAt: Long = 0L,
    val stage: String = "",
    val route: String = "",
    val train: String = "",
    val passengers: String = "",
    val payment: String = "",
    val qrDataUrl: String = "",
    val qrSrc: String = "",
    val stepLabel: String = "",
    val stepAction: String = "",
    val stepIndex: Int = 0,
    val loggedIn: Boolean = false,
    val trainSelected: Boolean = false,
    val passengerFilled: Boolean = false,
    val urlPath: String = "",
    val pingMs: Long = -1L,
    val alert: String = "",
    val ipIssue: String = "",
    val ipIssueSinceMs: Long = 0L,
    val stuckSpinner: Boolean = false,
    val availability: String = "",
    val warmPaused: Boolean = false,
    /** Live exit mode from the owning slot process: "Direct" / "Proxy • OK". */
    val proxyExit: String = "",
    /** Confirmed PNR after post-payment outcome ("" until BOOKED). */
    val pnr: String = "",
    /** Post-payment outcome kind (BOOKED/FAILED) for tile banners. */
    val outcomeKind: String = "",
    /** Post-payment banner message mirrored to the grid tile. */
    val outcomeMessage: String = ""
)

/**
 * File-based cross-process status bus (DataStore/SharedPreferences are not safe
 * across processes). Each slot process writes its own
 * `filesDir/slot_status_$slot.properties` (tmp + rename, atomic on same dir);
 * the main process reads all four. All IO is synchronous and tiny — callers
 * should invoke from IO / LaunchedEffect, never block the UI thread.
 * Malformed files are ignored; [publish] never throws.
 *
 * Rich snapshot lines (all optional in the file; missing keys parse as ""):
 * `stage= route= train= passengers= payment= qr= qrsrc=` — one key=value per
 * line, values newline-sanitized and length-limited (300 chars, except `qr=`
 * which allows up to 200_000 chars for a base64 data URL). Parsing splits on
 * the FIRST '=' so base64 padding ('=') inside a value survives intact.
 */
object SlotStatusBus {

    fun publish(
        context: Context,
        slot: Int,
        status: SlotStatus,
        tag: String = "",
        formId: String = "",
        stage: String = "",
        route: String = "",
        train: String = "",
        passengers: String = "",
        payment: String = "",
        qrDataUrl: String = "",
        qrSrc: String = "",
        stepLabel: String = "",
        stepAction: String = "",
        stepIndex: Int = 0,
        loggedIn: Boolean = false,
        trainSelected: Boolean = false,
        passengerFilled: Boolean = false,
        urlPath: String = "",
        pingMs: Long = -1L,
        alert: String = "",
        proxyExit: String = "",
        ipIssue: String = "",
        ipIssueSinceMs: Long = 0L,
        stuckSpinner: Boolean = false,
        availability: String = "",
        warmPaused: Boolean = false,
        pnr: String = "",
        outcomeKind: String = "",
        outcomeMessage: String = ""
    ) {
        if (slot !in 1..4) return
        runCatching {
            val dir = context.filesDir
            val target = File(dir, fileName(slot))
            val tmp = File(dir, fileName(slot) + ".tmp")
            val body = buildString {
                append("slot=").append(slot).append('\n')
                append("status=").append(status.name).append('\n')
                append("tag=").append(sanitize(tag)).append('\n')
                append("formId=").append(sanitize(formId)).append('\n')
                append("updatedAt=").append(System.currentTimeMillis()).append('\n')
                append("stage=").append(sanitize(stage)).append('\n')
                append("route=").append(sanitize(route)).append('\n')
                append("train=").append(sanitize(train)).append('\n')
                append("passengers=").append(sanitize(passengers)).append('\n')
                append("payment=").append(sanitize(payment)).append('\n')
                append("qr=").append(sanitizeQr(qrDataUrl)).append('\n')
                append("qrsrc=").append(sanitize(qrSrc)).append('\n')
                append("step=").append(sanitize(stepLabel)).append('\n')
                append("stepaction=").append(sanitize(stepAction)).append('\n')
                append("stepidx=").append(stepIndex).append('\n')
                append("logged=").append(if (loggedIn) 1 else 0).append('\n')
                append("trainsel=").append(if (trainSelected) 1 else 0).append('\n')
                append("paxfilled=").append(if (passengerFilled) 1 else 0).append('\n')
                append("urlpath=").append(sanitize(urlPath)).append('\n')
                append("ping=").append(pingMs).append('\n')
                append("alert=").append(sanitize(alert)).append('\n')
                append("proxyexit=").append(sanitize(proxyExit)).append('\n')
                append("ipissue=").append(sanitize(ipIssue)).append('\n')
                append("ipissuesince=").append(ipIssueSinceMs).append('\n')
                append("stuckspin=").append(if (stuckSpinner) 1 else 0).append('\n')
                append("avl=").append(sanitize(availability)).append('\n')
                append("warm=").append(if (warmPaused) 1 else 0).append('\n')
                append("pnr=").append(sanitize(pnr)).append('\n')
                append("outcome=").append(sanitize(outcomeKind)).append('\n')
                append("outmsg=").append(sanitize(outcomeMessage)).append('\n')
            }
            tmp.writeText(body, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun readAll(context: Context): Map<Int, SlotStatusSnapshot> {
        val out = LinkedHashMap<Int, SlotStatusSnapshot>()
        for (slot in 1..4) {
            read(context, slot)?.let { out[it.slot] = it }
        }
        return out
    }

    fun read(context: Context, slot: Int): SlotStatusSnapshot? {
        if (slot !in 1..4) return null
        return runCatching {
            val file = File(context.filesDir, fileName(slot))
            if (!file.isFile) return@runCatching null
            val props = HashMap<String, String>()
            file.readLines(Charsets.UTF_8).forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0) {
                    props[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                }
            }
            val parsedSlot = props["slot"]?.toIntOrNull() ?: return@runCatching null
            if (parsedSlot != slot) return@runCatching null
            val status = props["status"]?.let {
                runCatching { SlotStatus.valueOf(it.trim().uppercase()) }.getOrNull()
            } ?: return@runCatching null
            val updatedAt = props["updatedAt"]?.toLongOrNull() ?: return@runCatching null
            SlotStatusSnapshot(
                slot = parsedSlot,
                status = status,
                tag = props["tag"].orEmpty(),
                formId = props["formId"].orEmpty(),
                updatedAt = updatedAt,
                stage = props["stage"].orEmpty(),
                route = props["route"].orEmpty(),
                train = props["train"].orEmpty(),
                passengers = props["passengers"].orEmpty(),
                payment = props["payment"].orEmpty(),
                qrDataUrl = props["qr"].orEmpty(),
                pnr = props["pnr"].orEmpty(),
                outcomeKind = props["outcome"].orEmpty(),
                outcomeMessage = props["outmsg"].orEmpty(),
                qrSrc = props["qrsrc"].orEmpty(),
                stepLabel = props["step"].orEmpty(),
                stepAction = props["stepaction"].orEmpty(),
                stepIndex = props["stepidx"]?.toIntOrNull() ?: 0,
                loggedIn = props["logged"] == "1",
                trainSelected = props["trainsel"] == "1",
                passengerFilled = props["paxfilled"] == "1",
                urlPath = props["urlpath"].orEmpty(),
                pingMs = props["ping"]?.toLongOrNull() ?: -1L,
                alert = props["alert"].orEmpty(),
                ipIssue = props["ipissue"].orEmpty(),
                ipIssueSinceMs = props["ipissuesince"]?.toLongOrNull() ?: 0L,
                stuckSpinner = props["stuckspin"] == "1",
                availability = props["avl"].orEmpty(),
                warmPaused = props["warm"] == "1",
                proxyExit = props["proxyexit"].orEmpty()
            )
        }.getOrNull()
    }

    /**
     * Reconciles a possibly-stale snapshot against [nowMs]: a null snapshot,
     * or one not updated within [staleAfterMs] (the publishing slot process
     * is dead/finished and will never publish again), reads as
     * [SlotStatus.IDLE]. Pure — JVM-testable without Android.
     */
    fun reconciledStatus(
        snapshot: SlotStatusSnapshot?,
        nowMs: Long,
        staleAfterMs: Long = 15_000L
    ): SlotStatus {
        if (snapshot == null) return SlotStatus.IDLE
        if (nowMs - snapshot.updatedAt > staleAfterMs) return SlotStatus.IDLE
        return snapshot.status
    }

    /** Deletes this slot's snapshot file (same name [publish]/[read] use). */
    fun clear(context: Context, slot: Int) {
        if (slot !in 1..4) return
        runCatching { File(context.filesDir, fileName(slot)).delete() }
    }

    private fun fileName(slot: Int): String = "slot_status_$slot.properties"

    private fun sanitize(value: String): String =
        value.replace('\n', ' ').replace('\r', ' ').trim().take(MAX_LINE_CHARS)

    /** QR data URLs are one long base64 line; only newline/CR removal + a generous cap. */
    private fun sanitizeQr(value: String): String =
        value.replace('\n', ' ').replace('\r', ' ').trim().take(MAX_QR_CHARS)

    private const val MAX_LINE_CHARS = 300
    private const val MAX_QR_CHARS = 200_000
}
