package com.quickbooking.app.data.remote

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.quickbooking.app.data.model.Availability
import com.quickbooking.app.data.model.ClassAvailability
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.domain.Validation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

open class TrainSearchApi(
    // Kept for source compatibility with existing callers/tests; the OkHttp
    // clients in TrainApiHttp carry the operational timeouts (search
    // 10s/15s/25s call, live 5s/6s/8s call — same order as the old values).
    private val connectTimeoutMs: Int = 10000,
    private val readTimeoutMs: Int = 12000,
    private val liveConnectTimeoutMs: Int = 5000,
    private val liveReadTimeoutMs: Int = 6000
) {
    open suspend fun searchAvailability(
        sourceStationCode: String,
        destinationStationCode: String,
        dateOfJourney: String,
        quota: String = "GN"
    ): List<Availability> {
        val from = Validation.extractStationCode(sourceStationCode)
        val to = Validation.extractStationCode(destinationStationCode)
        val normalizedDate = Validation.normalizeDateForApi(dateOfJourney)
        val normalizedQuota = quotaCode(quota)

        if (from.isBlank() || to.isBlank()) {
            throw TrainApiException(
                TrainApiErrorKind.VALIDATION,
                message = "Source and destination station codes are required"
            )
        }
        if (normalizedDate.isBlank()) {
            throw TrainApiException(
                TrainApiErrorKind.VALIDATION,
                message = "Invalid travel date: $dateOfJourney (expected dd-MM-yyyy)"
            )
        }

        // Bounded retry for transient failures only (TrainSearchRetryPolicy):
        // DNS/network/timeout/5xx get exponential backoff; 401/403/invalid
        // never retry; 429 honours a short server-directed Retry-After.
        var attempt = 0
        val startedNs = System.nanoTime()
        while (true) {
            currentCoroutineContext().ensureActive()
            attempt++
            try {
                return executeSearch(from, to, normalizedDate, normalizedQuota)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: TrainApiException) {
                val waitMs = TrainSearchRetryPolicy.nextDelayMs(
                    kind = ex.kind,
                    failedAttempt = attempt,
                    retryAfterMs = ex.retryAfterMs
                ) ?: throw ex
                // Overall deadline: bounded attempts x bounded call timeout
                // must stay user-sane even when every attempt times out.
                val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
                if (elapsedMs + waitMs > MAX_SEARCH_RETRY_TOTAL_MS) throw ex
                delay(waitMs)
            } catch (ex: Exception) {
                val typed = TrainApiErrorClassifier.fromThrowable(ex)
                val waitMs = TrainSearchRetryPolicy.nextDelayMs(
                    kind = typed.kind,
                    failedAttempt = attempt,
                    retryAfterMs = typed.retryAfterMs
                ) ?: throw typed
                val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
                if (elapsedMs + waitMs > MAX_SEARCH_RETRY_TOTAL_MS) throw typed
                delay(waitMs)
            }
        }
    }

    private suspend fun executeSearch(
        from: String,
        to: String,
        normalizedDate: String,
        normalizedQuota: String
    ): List<Availability> {
        val request = Request.Builder()
            .url(buildSearchUrl(from, to, normalizedDate, normalizedQuota))
            .header("Accept", "application/json")
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("X-Requested-With", "com.android.chrome")
            .get()
            .build()
        return TrainApiHttp.execute(TrainApiHttp.searchClient(), request) { response ->
            val code = response.code
            val body = response.body?.string().orEmpty()
            if (code !in 200..299) {
                throw TrainApiErrorClassifier.fromHttpCode(
                    code = code,
                    retryAfterHeader = response.header("Retry-After")
                )
            }

            // Some failures come back as HTTP 200 with an error payload and no trainList.
            // A present-but-empty trainList is a genuine "no trains" success; a missing
            // trainList on a non-blank body is an error, never silently zero trains.
            if (!body.contains("trainList")) {
                val apiMsg = extractErrorMessage(body)
                if (apiMsg.isNotBlank()) {
                    throw TrainApiException(
                        TrainApiErrorKind.INVALID_RESPONSE,
                        httpCode = code,
                        message = "Live train API error: $apiMsg"
                    )
                }
                if (body.isNotBlank() && body.trim() != "{}" && body.trim() != "[]") {
                    throw TrainApiException(
                        TrainApiErrorKind.INVALID_RESPONSE,
                        httpCode = code,
                        message = "Live train API returned an unexpected response (missing trainList)"
                    )
                }
            }

            parseConfirmtkt(body, normalizedQuota)
        }
    }

    fun parseConfirmtkt(body: String, quota: String = "GN"): List<Availability> {
        if (body.isBlank()) return emptyList()
        val root = runCatching { JsonParser.parseString(body) }.getOrNull() ?: return emptyList()
        if (!root.isJsonObject) return emptyList()
        val rootObj = root.asJsonObject
        val dataObj = rootObj.getAsJsonObjectOrNull("data") ?: rootObj
        val trainList = dataObj.getAsJsonArrayOrNull("trainList") ?: return emptyList()
        val qCode = quotaCode(quota)

        return trainList.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            // One malformed entry must never lose the whole train list (D9).
            runCatching { parseTrainEntry(element.asJsonObject, qCode) }.getOrNull()
        }.distinctBy { Triple(it.trainNumber, it.fromCode, it.toCode) }
    }

    private fun parseTrainEntry(obj: JsonObject, qCode: String): Availability? {
        val number = obj.stringOrEmpty("trainNumber").ifBlank { obj.stringOrEmpty("trainNo") }
        val name = obj.stringOrEmpty("trainName")
        if (number.isBlank() && name.isBlank()) return null

        val classes = parseClassAvailabilities(obj, qCode)
        val allowedQuotas = obj.stringList("allowedQuotas")

        return Availability(
            trainNumber = number,
            trainName = name,
            fromCode = obj.stringOrEmpty("fromStnCode"),
            fromName = obj.stringOrEmpty("fromStnName"),
            toCode = obj.stringOrEmpty("toStnCode"),
            toName = obj.stringOrEmpty("toStnName"),
            departureTime = obj.stringOrEmpty("departureTime"),
            arrivalTime = obj.stringOrEmpty("arrivalTime"),
            duration = formatDuration(obj.get("duration")),
            runningDays = obj.stringOrEmpty("runningDays"),
            classes = classes,
            allowedQuotas = allowedQuotas
        )
    }

    private fun parseClassAvailabilities(obj: JsonObject, qCode: String): List<ClassAvailability> {
        val cacheForQuota = obj.getAsJsonObjectOrNull("availabilityCacheForQuota")
        val tatkalCache = obj.getAsJsonObjectOrNull("availabilityCacheTatkal")
        val defaultCache = obj.getAsJsonObjectOrNull("availabilityCache")

        // Cache semantics (ConfirmTkt search response):
        //  - availabilityCache           = general (GN) cache
        //  - availabilityCacheTatkal     = tatkal (TQ) cache
        //  - availabilityCacheForQuota   = cache for the quota sent in &quota=
        // For a non-GN quota we must read ONLY that quota's cache. Falling back to the
        // GN cache (availabilityCache) would show GN seats (e.g. "AVL 54") under TQ/PT
        // even when IRCTC says NOT AVAILABLE. A missing entry is unknown ("Check") and
        // is resolved by the live per-class endpoint, never from another quota's cache.
        val chosenCache: JsonObject? = when {
            // Empty GN cache must not shadow a populated quota cache (D8).
            qCode == "GN" -> defaultCache?.takeIf { it.size() > 0 } ?: cacheForQuota
            qCode == "TQ" -> tatkalCache?.takeIf { it.size() > 0 }
                ?: cacheForQuota?.takeIf { it.size() > 0 }
            else -> cacheForQuota?.takeIf { it.size() > 0 }
        }

        val orderedCodes = LinkedHashSet<String>()
        obj.stringList("avlClassesSorted").forEach { if (it.isNotBlank()) orderedCodes += it }
        obj.stringList("avlClasses").forEach { if (it.isNotBlank()) orderedCodes += it }
        chosenCache?.keySet()?.forEach { if (it.isNotBlank()) orderedCodes += it }

        return orderedCodes.mapNotNull { clsCode ->
            // Never substitute another quota's entry for a class missing from the
            // chosen (requested-quota) cache — that is how GN "AVL 54" leaked into TQ.
            // Defence in depth: also reject entries whose own quota field names a
            // different quota than the requested one.
            val rawClsObj = chosenCache?.getAsJsonObjectOrNull(clsCode)
            val clsObj = rawClsObj?.takeIf { entry ->
                val entryQuota = entry.stringOrEmpty("quota").uppercase(Locale.ROOT)
                entryQuota.isEmpty() || entryQuota == qCode
            }
            if (clsObj == null) {
                // No cached value for this train+class+quota. That is an unknown
                // state, not "Not Available": let the repository call the live
                // per-class endpoint. Showing Not Available here hid real seats
                // (e.g. 22731 3A TQ AVL 27, 22943 SL/2A TQ AVL 84#/16#).
                ClassAvailability(
                    travelClass = clsCode,
                    status = "Check",
                    fare = "",
                    prediction = "",
                    availableCount = null,
                    needsLiveCheck = true
                )
            } else {
                val rawAvl = clsObj.stringOrEmpty("availability")
                val displayAvl = clsObj.stringOrEmpty("availabilityDisplayName")
                val rawFare = clsObj.stringOrEmpty("fare").toIntOrNull()
                val fareFormatted = if (rawFare != null && rawFare > 0) "₹$rawFare" else ""
                val pred = clsObj.stringOrEmpty("predictionDisplayName")
                    .ifBlank { clsObj.stringOrEmpty("prediction") }
                if (isUncachedAvailability(rawAvl, displayAvl)) {
                    ClassAvailability(
                        travelClass = clsCode,
                        status = "Check",
                        fare = fareFormatted,
                        prediction = pred,
                        availableCount = null,
                        needsLiveCheck = true
                    )
                } else {
                    val parsed = AvailabilityParser.parse(rawAvl, displayAvl)
                    ClassAvailability(
                        travelClass = clsCode,
                        status = if (parsed.category == AvailabilityCategory.UNKNOWN) "Check" else parsed.display,
                        fare = fareFormatted,
                        prediction = pred,
                        availableCount = parsed.availableCount,
                        needsLiveCheck = parsed.category == AvailabilityCategory.UNKNOWN,
                        // A cached NOT AVAILABLE entry can be stale (ConfirmTkt
                        // returned NOT AVAILABLE for 11302 3E TQ while IRCTC had
                        // AVL 1). Re-verify it live; the card tap always rechecks too.
                        revalidate = parsed.category == AvailabilityCategory.NOT_AVAILABLE &&
                            isCachedNotAvailable(rawAvl, displayAvl)
                    )
                }
            }
        }
    }

    /**
     * Live per-train/per-class availability (same endpoint as the reference app:
     * /api/v1/availability/fetchAvailability). The train-list response only carries
     * cached seats, and nearby-station results are keyed to each train's OWN
     * from/to (e.g. LNL->CSMT, LNL->KYN), never the user's searched pair (LNL->TNA).
     *
     * Returns null when the check itself fails so the caller can keep "Check";
     * an explicit NOT AVAILABLE/REGRET/TRAIN DEPARTED is returned as such.
     */
    open suspend fun fetchClassAvailability(
        trainNumber: String,
        fromStationCode: String,
        toStationCode: String,
        dateOfJourney: String,
        travelClass: String,
        quota: String = "GN"
    ): ClassAvailability? {
        val trainNo = trainNumber.trim()
        val from = Validation.extractStationCode(fromStationCode)
        val to = Validation.extractStationCode(toStationCode)
        val date = Validation.normalizeDateForApi(dateOfJourney)
        val cls = travelClass.trim().uppercase(Locale.ROOT)
        val qCode = quotaCode(quota)
        if (trainNo.isBlank() || from.isBlank() || to.isBlank() || date.isBlank() || cls.isBlank()) {
            return null
        }

        // Cached live responses are the bug: force a fresh call on every explicit
        // refresh/tap with no-cache headers and a cache-busting query parameter.
        // The endpoint is POST-only with an explicitly EMPTY body
        // (Content-Length: 0 — omitting it draws HTTP 411 from the origin);
        // parameters stay in the query string. Single attempt: callers run
        // many of these under a bounded deadline, so no retry loop here.
        val request = Request.Builder()
            .url(
                buildLiveAvailabilityUrl(
                    trainNo, from, to, date, cls, qCode,
                    cacheBusterMs = System.currentTimeMillis()
                )
            )
            .header("Accept", "application/json, text/plain, */*")
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
            .header("Origin", "https://www.confirmtkt.com")
            .header("Referer", "https://www.confirmtkt.com/")
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("X-Requested-With", "com.android.chrome")
            .post(ByteArray(0).toRequestBody("application/json".toMediaTypeOrNull()))
            .build()
        return try {
            TrainApiHttp.execute(TrainApiHttp.liveClient, request) { response ->
                if (response.code != 200) {
                    null
                } else {
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) null else parseLiveAvailability(body, date, cls)
                }
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // Keep prior cached/"Check" value (existing contract).
            null
        }
    }

    /**
     * Parses fetchAvailability's data.avlDayList entry for the requested date.
     * The endpoint returns full status strings such as AVAILABLE-27,
     * AVAILABLE-84# and NOT AVAILABLE, plus fareInfo.totalFare.
     */
    fun parseLiveAvailability(
        body: String,
        requestedDate: String,
        travelClass: String
    ): ClassAvailability? {
        if (body.isBlank()) return null
        val root = runCatching { JsonParser.parseString(body) }.getOrNull() ?: return null
        if (!root.isJsonObject) return null
        val rootObj = root.asJsonObject
        val dataObj = rootObj.getAsJsonObjectOrNull("data") ?: rootObj

        val errorCode = dataObj.stringOrEmpty("errorCode")
        if (errorCode.isNotBlank() && errorCode != "0") return null
        if (dataObj.stringOrEmpty("errorMessage").isNotBlank()) return null

        val days = dataObj.getAsJsonArrayOrNull("avlDayList") ?: return null
        val wantedDate = Validation.normalizeDateForApi(requestedDate)
            .ifBlank { requestedDate.trim() }
        val day = days.asSequence()
            .filter { it.isJsonObject }
            .map { it.asJsonObject }
            .firstOrNull { entry ->
                val rawDate = entry.stringOrEmpty("availablityDate")
                    .ifBlank { entry.stringOrEmpty("availabilityDate") }
                val normalized = Validation.normalizeDateForApi(rawDate)
                normalized.isNotBlank() && normalized == wantedDate
            } ?: return null

        val rawStatus = day.stringOrEmpty("availablityStatus")
            .ifBlank { day.stringOrEmpty("availabilityStatus") }
        val displayName = day.stringOrEmpty("availabilityDisplayName")
        if (rawStatus.isBlank() && displayName.isBlank()) return null

        val parsed = AvailabilityParser.parse(rawStatus, displayName)
        // An unrecognized live status is a failed check, not a "Check" result:
        // return null so callers keep their current cached value (enrich/refresh)
        // or record an alt-quota failure, instead of downgrading a known status.
        if (parsed.category == AvailabilityCategory.UNKNOWN) return null
        val prediction = day.stringOrEmpty("predictionDisplayName")
            .ifBlank { day.stringOrEmpty("prediction") }
        val fare = formatLiveFare(dataObj.getAsJsonObjectOrNull("fareInfo"))
        val normalizedClass = travelClass.trim().uppercase(Locale.ROOT)
            .ifBlank { dataObj.stringOrEmpty("enqClass").uppercase(Locale.ROOT) }
        return ClassAvailability(
            travelClass = normalizedClass,
            status = parsed.display,
            fare = fare,
            prediction = prediction,
            availableCount = parsed.availableCount,
            needsLiveCheck = false,
            revalidate = false
        )
    }

    private fun formatLiveFare(fareInfo: JsonObject?): String {
        val total = fareInfo?.doubleOrNull("totalFare") ?: return ""
        val rounded = total.roundToInt()
        return if (rounded > 0) "₹$rounded" else ""
    }

    private fun isCachedNotAvailable(raw: String, display: String): Boolean {
        val rawUpper = raw.trim().uppercase(Locale.ROOT)
        val displayUpper = display.trim().uppercase(Locale.ROOT)
        return rawUpper.contains("NOT AVAILABLE") || displayUpper.contains("NOT AVAILABLE")
    }

    private fun isUncachedAvailability(raw: String, display: String): Boolean {
        fun unknown(value: String): Boolean {
            val v = value.trim().uppercase(Locale.ROOT)
            return v.isEmpty() || v == "NULL" || v == "N/A" || v == "NA" ||
                v == "-" || v.contains("ERROR")
        }
        // Only both-sides-empty/marker means "no data". A one-sided
        // NOT AVAILABLE/REGRET is explicit and must stay Not Available.
        return unknown(raw) && unknown(display)
    }

    private fun formatDuration(el: JsonElement?): String {
        if (el == null || el.isJsonNull) return ""
        val raw = runCatching { el.asString }.getOrNull()?.trim().orEmpty()
        if (raw.isBlank()) return ""
        val mins = raw.toIntOrNull()
        if (mins != null && mins >= 0) {
            val h = mins / 60
            val m = mins % 60
            return "${h}h ${m.toString().padStart(2, '0')}m"
        }
        return raw
    }

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return ""
        return runCatching {
            val obj = JsonParser.parseString(body).asJsonObject
            val data = obj.getAsJsonObjectOrNull("data")
            obj.getAsJsonObjectOrNull("error")?.stringOrEmpty("message")
                ?.ifBlank { obj.stringOrEmpty("message") }
                ?.ifBlank { data?.stringOrEmpty("errorMessage").orEmpty() }
                ?.ifBlank { data?.stringOrEmpty("message").orEmpty() }
                ?.ifBlank {
                    val ec = data?.get("errorCode")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                    if (ec.isNotBlank() && ec != "0") "ConfirmTkt error $ec" else ""
                }
                .orEmpty()
        }.getOrDefault("")
    }

    companion object {
        /** Hard wall-clock cap for the whole bounded-retry search. */
        const val MAX_SEARCH_RETRY_TOTAL_MS = 60_000L

        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val LIVE_AVAILABILITY_BASE_URL =
            "https://cttrainsapi.confirmtkt.com/api/v1/availability/fetchAvailability"

        /**
         * Exact live endpoint/parameters used by /sdcard/base.apk
         * (TrainAvlSearch -> fetchAvailability). The train's own station codes
         * must be supplied; the endpoint is POST-only.
         */
        fun buildLiveAvailabilityUrl(
            trainNumber: String,
            fromStationCode: String,
            toStationCode: String,
            dateDdMmYyyy: String,
            travelClass: String,
            quota: String,
            cacheBusterMs: Long? = null
        ): String {
            fun enc(value: String) = URLEncoder.encode(value.trim(), "UTF-8")
            val cacheBuster = cacheBusterMs?.let { "&_qb=$it" }.orEmpty()
            return "$LIVE_AVAILABILITY_BASE_URL?trainNo=${enc(trainNumber)}" +
                "&sourceStationCode=${enc(fromStationCode)}" +
                "&destinationStationCode=${enc(toStationCode)}" +
                "&dateOfJourney=${enc(dateDdMmYyyy)}" +
                "&travelClass=${enc(travelClass.uppercase(Locale.ROOT))}" +
                "&quota=${enc(quotaCode(quota))}" +
                cacheBuster
        }

        fun buildSearchUrl(
            from: String,
            to: String,
            dateDdMmYyyy: String,
            quota: String = "GN"
        ): String {
            val encFrom = URLEncoder.encode(from, "UTF-8")
            val encTo = URLEncoder.encode(to, "UTF-8")
            val encDate = URLEncoder.encode(dateDdMmYyyy, "UTF-8")
            // Normalize so display labels like "TATKAL (TQ)" still send quota=TQ; GN keeps
            // the legacy no-quota-param shape (server default is GN).
            val qCode = quotaCode(quota)
            val encQuota = URLEncoder.encode(qCode, "UTF-8")
            val quotaParam = if (qCode != "GN") "&quota=$encQuota" else ""
            return "https://ixigotrainsapi.confirmtkt.com/api/v1/trains/search" +
                "?sourceStationCode=$encFrom" +
                "&destinationStationCode=$encTo" +
                "&addAvailabilityCache=true" +
                "&excludeMultiTicketAlternates=false" +
                "&excludeBoostAlternates=true" +
                "&sortBy=DEFAULT" +
                "&dateOfJourney=$encDate" +
                quotaParam +
                "&enableNearby=true" +
                "&enableTG=true" +
                "&tGPlan=ITG-A50" +
                "&showTGPrediction=false" +
                "&showPredictionGlobal=true" +
                "&showNewAlternates=true" +
                "&showNewAltText=true"
        }
    }
}

private fun JsonObject.getAsJsonObjectOrNull(key: String): JsonObject? {
    val el = get(key) ?: return null
    return if (el.isJsonObject) el.asJsonObject else null
}

private fun JsonObject.getAsJsonArrayOrNull(key: String) =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

private fun JsonObject.stringOrEmpty(key: String): String {
    val el = get(key) ?: return ""
    return if (el.isJsonNull) "" else runCatching { el.asString.trim() }.getOrDefault("")
}

private fun JsonObject.doubleOrNull(key: String): Double? {
    val el = get(key) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asDouble }.getOrNull()
}

private fun JsonObject.stringList(key: String): List<String> {
    val arr = getAsJsonArrayOrNull(key) ?: return emptyList()
    return arr.mapNotNull { el ->
        if (el.isJsonNull) null else runCatching { el.asString.trim() }.getOrNull()
    }
}
