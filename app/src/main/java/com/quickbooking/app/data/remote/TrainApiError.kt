package com.quickbooking.app.data.remote

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.net.ssl.SSLException

/**
 * Typed train-API failure taxonomy (master audit: live train search).
 *
 * A failed request must NEVER be presented as a successful empty result:
 * every failure path carries one of these kinds to the UI state machine.
 * VALIDATION is local form validation (not a network failure).
 */
enum class TrainApiErrorKind {
    DNS_FAILURE,
    NETWORK_FAILURE,
    TIMEOUT,
    UNAUTHORIZED,
    FORBIDDEN,
    RATE_LIMITED,
    SERVER_ERROR,
    INVALID_RESPONSE,
    VALIDATION,
    UNKNOWN
}

class TrainApiException(
    val kind: TrainApiErrorKind,
    val httpCode: Int = 0,
    val retryAfterMs: Long? = null,
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

object TrainApiErrorClassifier {

    fun userMessage(kind: TrainApiErrorKind): String = when (kind) {
        TrainApiErrorKind.DNS_FAILURE,
        TrainApiErrorKind.NETWORK_FAILURE ->
            "Unable to connect to the train information service. Please check your connection or try again."
        TrainApiErrorKind.TIMEOUT ->
            "Train information request timed out."
        TrainApiErrorKind.UNAUTHORIZED ->
            "Train information service requires updated access (HTTP 401)."
        TrainApiErrorKind.FORBIDDEN ->
            "Train information service denied access (HTTP 403)."
        TrainApiErrorKind.RATE_LIMITED ->
            "Too many requests to the train information service. Please wait a moment and try again."
        TrainApiErrorKind.SERVER_ERROR ->
            "Train information service is temporarily unavailable."
        TrainApiErrorKind.INVALID_RESPONSE ->
            "Train information service returned an unexpected response."
        TrainApiErrorKind.VALIDATION,
        TrainApiErrorKind.UNKNOWN ->
            "Train search failed. Please try again."
    }

    /** HTTP status -> typed exception. Never retries are decided by policy. */
    fun fromHttpCode(
        code: Int,
        retryAfterHeader: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): TrainApiException {
        val kind = when (code) {
            401 -> TrainApiErrorKind.UNAUTHORIZED
            403 -> TrainApiErrorKind.FORBIDDEN
            408 -> TrainApiErrorKind.TIMEOUT
            429 -> TrainApiErrorKind.RATE_LIMITED
            in 500..599 -> TrainApiErrorKind.SERVER_ERROR
            // 400/404/410 etc: the request/route is wrong — retrying the
            // identical request cannot help, and it is not a server outage.
            in 400..499 -> TrainApiErrorKind.INVALID_RESPONSE
            else -> TrainApiErrorKind.SERVER_ERROR
        }
        val retryAfter = if (kind == TrainApiErrorKind.RATE_LIMITED) {
            parseRetryAfterMs(retryAfterHeader, nowMs)
        } else {
            null
        }
        return TrainApiException(
            kind = kind,
            httpCode = code,
            retryAfterMs = retryAfter,
            message = userMessage(kind)
        )
    }

    /**
     * Classify a transport throwable by walking the cause chain.
     * OkHttp wraps DNS/connect failures, so exact-type checks on the outer
     * exception alone would misclassify them.
     */
    fun fromThrowable(t: Throwable): TrainApiException {
        if (t is TrainApiException) return t
        var cur: Throwable? = t
        var sawTimeout = false
        while (cur != null) {
            when (cur) {
                is UnknownHostException ->
                    return TrainApiException(
                        TrainApiErrorKind.DNS_FAILURE,
                        message = userMessage(TrainApiErrorKind.DNS_FAILURE),
                        cause = t
                    )
                is SocketTimeoutException -> sawTimeout = true
                is InterruptedIOException -> sawTimeout = true
                is ConnectException, is SocketException ->
                    return TrainApiException(
                        TrainApiErrorKind.NETWORK_FAILURE,
                        message = userMessage(TrainApiErrorKind.NETWORK_FAILURE),
                        cause = t
                    )
                is SSLException ->
                    return TrainApiException(
                        TrainApiErrorKind.NETWORK_FAILURE,
                        message = userMessage(TrainApiErrorKind.NETWORK_FAILURE),
                        cause = t
                    )
            }
            cur = cur.cause
        }
        val kind = if (sawTimeout) TrainApiErrorKind.TIMEOUT else TrainApiErrorKind.NETWORK_FAILURE
        return TrainApiException(
            kind = kind,
            message = userMessage(kind),
            cause = t
        )
    }

    /** Retry-After: delta-seconds or HTTP-date. Clamped to [0, 120s]. */
    fun parseRetryAfterMs(header: String?, nowMs: Long): Long? {
        val v = header?.trim().orEmpty()
        if (v.isBlank()) return null
        v.toLongOrNull()?.let { secs ->
            return (secs * 1000L).coerceIn(0L, 120_000L)
        }
        return runCatching {
            val at = ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME)
            (at.toInstant().toEpochMilli() - nowMs).coerceIn(0L, 120_000L)
        }.getOrNull()
    }
}

/**
 * Bounded retry policy for transient train-search failures.
 * - Max [MAX_ATTEMPTS] total attempts (1 initial + up to 2 retries).
 * - Exponential backoff 600ms -> 1200ms for DNS/network/timeout/5xx.
 * - 429: only when the server-directed wait is short (<=5s), honoured as-is.
 * - 401/403/invalid-response: never retried.
 * Returns the delay before the next attempt, or null to stop.
 */
object TrainSearchRetryPolicy {
    const val MAX_ATTEMPTS = 3
    const val BASE_BACKOFF_MS = 600L
    const val MAX_RATE_LIMIT_WAIT_MS = 5_000L

    fun nextDelayMs(
        kind: TrainApiErrorKind,
        failedAttempt: Int,
        retryAfterMs: Long? = null
    ): Long? {
        if (failedAttempt >= MAX_ATTEMPTS) return null
        return when (kind) {
            TrainApiErrorKind.UNAUTHORIZED,
            TrainApiErrorKind.FORBIDDEN,
            TrainApiErrorKind.INVALID_RESPONSE,
            TrainApiErrorKind.VALIDATION -> null
            TrainApiErrorKind.RATE_LIMITED -> {
                val wait = retryAfterMs ?: return null
                if (wait in 0..MAX_RATE_LIMIT_WAIT_MS) wait.coerceAtLeast(250L) else null
            }
            else -> BASE_BACKOFF_MS shl (failedAttempt - 1).coerceIn(0, 4)
        }
    }
}
