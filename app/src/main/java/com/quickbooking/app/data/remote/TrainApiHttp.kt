package com.quickbooking.app.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Shared OkHttp plumbing for the train/PNR APIs: FallbackDns resolution,
 * bounded timeouts, and a coroutine bridge that actually cancels the
 * in-flight call when the coroutine is cancelled (obsolete searches must
 * not keep sockets alive).
 */
object TrainApiHttp {

    private val fallbackDns = FallbackDns()

    // Enqueue-based execution + up to 8 concurrent per-class checks against
    // ONE host (enrichLiveClasses) would queue behind OkHttp's default
    // maxRequestsPerHost=5; raise it (agent B finding).
    private val dispatcher = okhttp3.Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 16
    }

    private val base = OkHttpClient.Builder()
        .dispatcher(dispatcher)
        .dns(fallbackDns)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        // Our own bounded retry policy decides retries; OkHttp's internal
        // connection-failure retry would double-attempt invisibly.
        .retryOnConnectionFailure(false)
        .build()

    /** Search-grade timeouts (existing HttpURLConnection values preserved). */
    fun searchClient(): OkHttpClient = base

    /** PNR status checks: 8s/8s like the previous HttpURLConnection site. */
    val pnrClient: OkHttpClient = base.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    /** Per-class live checks: short timeouts (existing values preserved). */
    val liveClient: OkHttpClient = base.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    /**
     * Runs [request] on [client] and hands the open [Response] to [handler]
     * on the OkHttp callback thread. Cancelling the coroutine cancels the
     * call. Transport failures resume with the original [IOException]
     * (classified by the caller).
     */
    suspend fun <T> execute(
        client: OkHttpClient,
        request: okhttp3.Request,
        handler: (Response) -> T
    ): T = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation {
            runCatching { call.cancel() }
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!cont.isActive) return@use
                    runCatching { handler(resp) }.fold(
                        onSuccess = { value -> if (cont.isActive) cont.resume(value) },
                        onFailure = { error ->
                            if (cont.isActive) {
                                if (error is CancellationException) {
                                    cont.resumeWithException(error)
                                } else {
                                    cont.resumeWithException(error)
                                }
                            }
                        }
                    )
                }
            }
        })
    }
}
