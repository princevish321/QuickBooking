package com.quickbooking.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.quickbooking.app.MainActivity
import com.quickbooking.app.QuickBookingApp
import com.quickbooking.app.data.model.SeatDropPolicy
import com.quickbooking.app.data.model.quotaCode
import com.quickbooking.app.data.remote.TrainSearchApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * Periodic seat-drop watcher: for every pin in `container.seatDrops`, re-checks
 * that exact train+class live (the pin's own from/to segment and quota — never
 * the searched pair, quota or date) and posts a high-priority notification only
 * on a transition into a confirmed seat ([SeatDropPolicy.shouldNotify]).
 * Sequential, rate-limited, and never throws: [Result.retry] only when every
 * pin failed to check.
 */
class SeatDropWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val app = applicationContext as? QuickBookingApp ?: return Result.failure()
            val store = runCatching { app.container.seatDrops }.getOrNull()
                ?: return Result.failure()
            store.awaitLoad()
            val pins = store.cachedAll()
            if (pins.isEmpty()) return Result.success()

            val api = TrainSearchApi()
            var successes = 0
            pins.forEachIndexed { index, pin ->
                var fetchedStatus: String? = null
                var fetchedFare = ""
                val ok = try {
                    val fetched = api.fetchClassAvailability(
                        trainNumber = pin.trainNumber,
                        fromStationCode = pin.fromCode,
                        toStationCode = pin.toCode,
                        dateOfJourney = pin.date,
                        travelClass = pin.travelClass,
                        quota = pin.quota
                    )
                    if (fetched != null) {
                        fetchedStatus = fetched.status
                        fetchedFare = fetched.fare
                    }
                    fetched != null
                } catch (ex: CancellationException) {
                    throw ex
                } catch (_: Exception) {
                    false
                }
                if (ok && fetchedStatus != null) {
                    val status = fetchedStatus.orEmpty()
                    val previousStatus = pin.lastStatus
                    runCatching { store.updateCheck(pin.id, status) }
                    successes++
                    if (SeatDropPolicy.shouldNotify(previousStatus, status)) {
                        notifySeatAvailable(pin.trainNumber, pin.travelClass, pin.quota, status, fetchedFare)
                    }
                }
                if (index < pins.lastIndex) delay(CHECK_DELAY_MS)
            }
            if (successes == 0) Result.retry() else Result.success()
        } catch (_: CancellationException) {
            // Never throw from the worker; a stopped run is simply retried later.
            Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun notifySeatAvailable(
        trainNumber: String,
        travelClass: String,
        quota: String,
        status: String,
        fare: String
    ) {
        runCatching {
            val context = applicationContext
            // API 33+: without the runtime grant the notification must not post
            // (and must not crash) — the watch itself stays recorded either way.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            ensureChannel(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val requestCode = "${trainNumber}|${travelClass}|${quotaCode(quota)}".hashCode()
            val pendingIntent = PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val details = listOf(status.trim(), fare.trim())
                .filter { it.isNotBlank() }
                .joinToString(" • ")
            val text = buildString {
                if (details.isNotBlank()) append(details)
                append(" • ")
                append(quotaCode(quota))
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Seat available: $trainNumber $travelClass")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(requestCode, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Seat drops",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts when a watched seat becomes available"
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "seat_drops"
        const val WORK_NAME = "seat_drop_check"
        private const val CHECK_DELAY_MS = 400L

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<SeatDropWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        }
    }
}

/** Convenience alias so call sites can use either name for the same scheduler. */
object SeatDropScheduler {
    fun enqueue(context: Context) = SeatDropWorker.enqueue(context)
    fun cancel(context: Context) = SeatDropWorker.cancel(context)
}
