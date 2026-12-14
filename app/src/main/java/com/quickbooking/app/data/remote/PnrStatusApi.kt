package com.quickbooking.app.data.remote

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import okhttp3.Request
import java.io.IOException
import java.util.Locale

/** Parsed PNR status. [status] is a short normalized label (e.g. "WL 12", "CNF", "RAC 5", "CAN"). */
data class PnrStatusInfo(
    val pnr: String = "",
    val status: String = "",
    val chartStatus: String = "",
    val trainInfo: String = "",
    val rawSnippet: String = ""
)

/**
 * Best-effort live PNR status lookup. Live endpoints are not a stable public contract,
 * so this tries ConfirmTkt JSON endpoints first, then the public HTML page, and NEVER
 * fabricates a result: when nothing parsable comes back it returns [Result.failure].
 *
 * The pure parsers ([parsePnrJson] / [parsePnrHtml]) are regex/Gson based and JVM-testable.
 */
class PnrStatusApi(
    private val connectTimeoutMs: Int = TIMEOUT_MS,
    private val readTimeoutMs: Int = TIMEOUT_MS
) {

    suspend fun fetchPnrStatus(pnr: String): Result<PnrStatusInfo> {
        val clean = pnr.filter { it.isDigit() }
        if (clean.length != 10) {
            return Result.failure(
                IllegalArgumentException("Enter a valid 10-digit PNR number")
            )
        }
        return try {
            // (a) JSON endpoints, in order. Sequential fallback, no per-URL
            // retry (at most three requests total, as before).
            val jsonUrls = listOf(
                "https://cttrainsapi.confirmtkt.com/api/v1/pnrStatus/status?pnr=$clean",
                "https://www.confirmtkt.com/api/pnrStatus?pnr=$clean"
            )
            for (url in jsonUrls) {
                val body = tryGet(url, accept = "application/json")
                if (!body.isNullOrBlank()) {
                    parsePnrJson(body, clean)?.let { return Result.success(it) }
                }
            }
            // (b) Public HTML page.
            val html = tryGet(
                "https://www.confirmtkt.com/pnr-status/$clean",
                accept = "text/html"
            )
            if (!html.isNullOrBlank()) {
                parsePnrHtml(html, clean)?.let { return Result.success(it) }
            }
            Result.failure<PnrStatusInfo>(
                IOException("Could not read live PNR status right now. Try again later.")
            )
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            Result.failure<PnrStatusInfo>(ex)
        }
    }

    private suspend fun tryGet(urlStr: String, accept: String): String? = try {
        httpGet(urlStr, accept)
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        null
    }

    // OkHttp via TrainApiHttp (FallbackDns): same sequential-fallback
    // contract, now resilient to the confirmtkt.com resolver failure.
    private suspend fun httpGet(urlStr: String, accept: String): String {
        val request = Request.Builder()
            .url(urlStr)
            .header("Accept", accept)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept-Language", "en-IN,en;q=0.9")
            .get()
            .build()
        return TrainApiHttp.execute(TrainApiHttp.pnrClient, request) { response ->
            val body = response.body?.string().orEmpty()
            if (response.code !in 200..299) {
                throw IOException("PNR status service returned HTTP ${response.code}")
            }
            body
        }
    }

    companion object {
        const val TIMEOUT_MS = 8_000
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        /**
         * Parses a PNR-status JSON body. Structured key search first (status/chart/train
         * keys at any nesting depth), then the same phrase regexes as HTML as a fallback.
         * Returns null when no status phrase is present — never guesses.
         */
        fun parsePnrJson(body: String, pnr: String): PnrStatusInfo? {
            if (body.isBlank()) return null
            val cleanPnr = pnr.filter { it.isDigit() }.ifBlank { pnr.trim() }

            val root = runCatching { JsonParser.parseString(body) }.getOrNull()
            if (root != null && root.isJsonObject) {
                val fields = collectStringFields(root.asJsonObject)
                val status = firstField(
                    fields,
                    "pnrStatus", "pnr_status", "currentStatus", "bookingStatus",
                    "status", "passengerStatus", "confirmationStatus"
                )
                val chart = firstField(
                    fields, "chartStatus", "chart_status", "chart", "chartPrepared"
                )
                val train = trainInfoFromFields(fields)
                val normalized = normalizeStatus(status)
                if (normalized != null) {
                    return PnrStatusInfo(
                        pnr = cleanPnr,
                        status = normalized,
                        chartStatus = normalizeChart(chart).orEmpty(),
                        trainInfo = train,
                        rawSnippet = snippetAround(body, normalized)
                    )
                }
            }
            // Fallback: phrase regexes over the raw body text.
            return parseStatusText(body, cleanPnr)
        }

        /**
         * Parses the ConfirmTkt-style HTML page: strips tags/scripts, then extracts a
         * status phrase (CNF/Confirmed, WL n, RAC n, CAN/Cancelled), an optional chart
         * phrase and train info (5-digit train number + name if present).
         * Returns null when no status phrase is present — never guesses.
         */
        fun parsePnrHtml(html: String, pnr: String): PnrStatusInfo? {
            if (html.isBlank()) return null
            val cleanPnr = pnr.filter { it.isDigit() }.ifBlank { pnr.trim() }
            val text = htmlToText(html)
            return parseStatusText(text, cleanPnr)
        }

        private fun parseStatusText(rawText: String, pnr: String): PnrStatusInfo? {
            val text = Regex("\\s+").replace(rawText.trim(), " ")
            if (text.isEmpty()) return null
            val statusMatch = STATUS_PATTERNS.firstNotNullOfOrNull { it.find(text) } ?: return null
            val status = normalizeStatus(statusMatch.value) ?: return null
            val chart = CHART_PATTERN.find(text)?.value?.let { normalizeChart(it) }.orEmpty()
            val train = TRAIN_PATTERN.find(text)?.let { match ->
                val number = match.groupValues.getOrNull(1).orEmpty()
                val name = match.groupValues.getOrNull(2).orEmpty().trim().trim('-', '/', '–', '—')
                listOf(number, name).filter { it.isNotBlank() }.joinToString(" - ")
            }.orEmpty()
            return PnrStatusInfo(
                pnr = pnr,
                status = status,
                chartStatus = chart,
                trainInfo = train,
                rawSnippet = snippetAround(text, statusMatch.value)
            )
        }

        // WL/RAC/CNF/CAN are matched case-SENSITIVELY (uppercase status-table tokens) so the
        // ordinary English word "can" can never false-positive; full words are case-insensitive.
        private val STATUS_PATTERNS: List<Regex> = listOf(
            Regex("""\bWL\s*\d+\b"""),
            Regex("""\bRAC\s*\d+\b"""),
            Regex("""\bCANCELLED\b|\bCANCELED\b""", RegexOption.IGNORE_CASE),
            Regex("""\bCAN\b"""),
            Regex("""\bCONFIRMED\b""", RegexOption.IGNORE_CASE),
            Regex("""\bCNF\b""")
        )

        private val CHART_PATTERN = Regex(
            """chart\s+(?:is\s+)?(?:not\s+prepared|prepared)""",
            RegexOption.IGNORE_CASE
        )

        private val TRAIN_PATTERN = Regex(
            """(?i)\btrain\b[^0-9]{0,24}?(\d{5})\b(?:\s*[-–/]\s*([A-Za-z][A-Za-z ]{2,40}))?"""
        )

        /** Normalizes a raw status string to WL n / RAC n / CNF / CAN, or null if unrecognized. */
        fun normalizeStatus(raw: String?): String? {
            val upper = Regex("\\s+").replace(raw.orEmpty().trim(), " ").uppercase(Locale.ROOT)
            if (upper.isBlank()) return null
            val wl = Regex("""\bWL\s*(\d+)\b""").find(upper)
            if (wl != null) return "WL ${wl.groupValues[1]}"
            val rac = Regex("""\bRAC\s*(\d+)\b""").find(upper)
            if (rac != null) return "RAC ${rac.groupValues[1]}"
            if (upper == "CAN" || upper.startsWith("CAN ") || upper.startsWith("CANCEL")) return "CAN"
            if (upper == "CNF" || upper.startsWith("CNF ") || upper.startsWith("CONFIRM")) return "CNF"
            // Longer free-form values (e.g. "WL 12 (RLWL)") keep the leading token only.
            val leading = upper.split(' ', '(').firstOrNull().orEmpty()
            return when (leading) {
                "WL" -> "WL"
                "RAC" -> "RAC"
                "CAN", "CANCELLED", "CANCELED" -> "CAN"
                "CNF", "CONFIRMED" -> "CNF"
                else -> null
            }
        }

        fun normalizeChart(raw: String?): String? {
            val upper = raw.orEmpty().uppercase(Locale.ROOT)
            if (upper.isBlank()) return null
            return when {
                upper.contains("NOT PREPARED") || upper.contains("NOT YET") -> "Chart Not Prepared"
                upper.contains("PREPARED") || upper == "Y" || upper == "YES" || upper == "TRUE" ->
                    "Chart Prepared"
                else -> raw.orEmpty().trim().takeIf { it.isNotBlank() }
            }
        }

        private fun htmlToText(html: String): String {
            var text = html
            text = Regex("""(?is)<script.*?</script>""").replace(text, " ")
            text = Regex("""(?is)<style.*?</style>""").replace(text, " ")
            text = Regex("""(?s)<[^>]+>""").replace(text, " ")
            text = text
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
            return Regex("\\s+").replace(text, " ").trim()
        }

        private fun snippetAround(text: String, needle: String): String {
            val idx = text.indexOf(needle, ignoreCase = true)
            if (idx < 0) return text.take(300).trim()
            val start = (idx - 80).coerceAtLeast(0)
            val end = (idx + needle.length + 120).coerceAtMost(text.length)
            return text.substring(start, end).trim()
        }

        private fun collectStringFields(obj: JsonObject): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            fun visit(element: JsonElement) {
                when {
                    element.isJsonObject -> element.asJsonObject.entrySet().forEach { (k, v) ->
                        if (v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                            out.putIfAbsent(k.lowercase(Locale.ROOT), v.asString.trim())
                        } else {
                            visit(v)
                        }
                    }
                    element.isJsonArray -> element.asJsonArray.forEach { visit(it) }
                }
            }
            visit(obj)
            return out
        }

        private fun firstField(fields: Map<String, String>, vararg names: String): String {
            for (name in names) {
                fields[name.lowercase(Locale.ROOT)]?.takeIf { it.isNotBlank() }?.let { return it }
            }
            return ""
        }

        private fun trainInfoFromFields(fields: Map<String, String>): String {
            val direct = firstField(fields, "trainInfo", "train")
            if (direct.isNotBlank()) return direct
            val number = firstField(fields, "trainNumber", "trainNo", "train_number")
            val name = firstField(fields, "trainName", "train_name")
            return listOf(number, name).filter { it.isNotBlank() }.joinToString(" - ")
        }
    }
}

/** Top-level pure parsers (same logic as [PnrStatusApi.Companion]) for convenient/unit-test use. */
fun parsePnrJson(body: String, pnr: String): PnrStatusInfo? = PnrStatusApi.parsePnrJson(body, pnr)

fun parsePnrHtml(html: String, pnr: String): PnrStatusInfo? = PnrStatusApi.parsePnrHtml(html, pnr)
