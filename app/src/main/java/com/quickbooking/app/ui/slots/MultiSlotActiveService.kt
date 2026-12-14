package com.quickbooking.app.ui.slots

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.quickbooking.app.MainActivity
import java.io.File

/**
 * Lightweight foreground service keeping multi-slot sessions unthrottled.
 *
 * The service has no `android:process` in the manifest, so every slot
 * process (and the main process) starts ONE shared instance in the main
 * process — it is not per-slot-process. [MultiSlotServiceManager] therefore
 * tags each start/stop with the caller's slot key and this service tracks
 * the set of active slot keys: startForeground is (re-)applied on every
 * start, and the service stops itself only when the LAST active slot stops
 * (closing slot 1 must not unthrottle slots 2-4 still running). A null-intent
 * system restart (START_STICKY) re-applies foreground exactly as before.
 */
class MultiSlotActiveService : Service() {

    private val activeSlots = ActiveSlotSet()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        return when (intent?.action) {
            ACTION_STOP -> {
                val nowEmpty = activeSlots.remove(
                    intent?.getStringExtra(EXTRA_SLOT).orEmpty()
                )
                // A startForegroundService-delivered stop must still call
                // startForeground promptly (API 31+ ANR rule) before stopping.
                startForegroundCompat(notification)
                if (nowEmpty) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    START_NOT_STICKY
                } else {
                    // Other slots still active: stay foreground for them.
                    START_STICKY
                }
            }

            ACTION_START -> {
                activeSlots.add(intent?.getStringExtra(EXTRA_SLOT).orEmpty())
                startForegroundCompat(notification)
                START_STICKY
            }

            else -> {
                // Legacy/plain start or null-intent sticky restart: keep
                // foreground unconditionally (previous behaviour).
                intent?.getStringExtra(EXTRA_SLOT)?.let { activeSlots.add(it) }
                startForegroundCompat(notification)
                START_STICKY
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            // Type-restriction edge (OEM): fall back to plain foreground.
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Multi-Slot Sessions",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Keeps slot booking sessions running in the background" }
            manager?.createNotificationChannel(channel)
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("QuickBooking Multi-Slot")
            .setContentText("Slot sessions running")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "multi_slot_active"
        const val NOTIFICATION_ID = 4101

        internal const val ACTION_START = "com.quickbooking.app.action.MULTI_SLOT_START"
        internal const val ACTION_STOP = "com.quickbooking.app.action.MULTI_SLOT_STOP"
        internal const val EXTRA_SLOT = "multi_slot_key"
    }
}

/**
 * Set of slot keys with a live session (pure; unit-tested). Blank keys map
 * to "main" so the main-process caller is one stable session. [remove]
 * returns true when the set became (or already was) empty — i.e. the last
 * slot stopped and the shared service may stop.
 */
internal class ActiveSlotSet {
    private val slots = mutableSetOf<String>()

    @get:Synchronized
    val isEmpty: Boolean
        get() = slots.isEmpty()

    @Synchronized
    fun add(slot: String) {
        slots.add(normalize(slot))
    }

    @Synchronized
    fun remove(slot: String): Boolean {
        slots.remove(normalize(slot))
        return slots.isEmpty()
    }

    @Synchronized
    fun contains(slot: String): Boolean = normalize(slot) in slots

    private fun normalize(slot: String): String =
        slot.trim().ifBlank { "main" }
}

/**
 * Slot key for a process name: ":slot1" suffix wins ("slot1"), processes
 * without a colon suffix (the main process) are "main" (pure; unit-tested).
 */
internal fun activeSlotKeyFromProcessName(processName: String?): String {
    val trimmed = processName?.trim().orEmpty()
    if (!trimmed.contains(':')) return "main"
    val suffix = trimmed.substringAfterLast(':').trim()
    return suffix.ifBlank { "main" }
}

object MultiSlotServiceManager {

    /**
     * Starts (or keeps) the shared foreground service for this caller's
     * slot session. The same slot may call this twice (slot-process birth
     * in QuickBookingApp, then slot-activity onCreate) — the service-side
     * slot set makes that idempotent.
     */
    fun start(context: Context) {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, MultiSlotActiveService::class.java).apply {
                    action = MultiSlotActiveService.ACTION_START
                    putExtra(MultiSlotActiveService.EXTRA_SLOT, currentSlotKey())
                }
            )
        }
    }

    /**
     * Ends this caller's slot session. Delivered as a stop intent (not
     * stopService) so the shared service stops only when its last active
     * slot key is removed; other running slots stay unthrottled.
     */
    fun stop(context: Context) {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, MultiSlotActiveService::class.java).apply {
                    action = MultiSlotActiveService.ACTION_STOP
                    putExtra(MultiSlotActiveService.EXTRA_SLOT, currentSlotKey())
                }
            )
        }
    }

    private fun currentSlotKey(): String =
        activeSlotKeyFromProcessName(currentProcessName())

    private fun currentProcessName(): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()?.let { return it }
        }
        return runCatching {
            val raw = File("/proc/self/cmdline").readBytes()
            String(raw, Charsets.UTF_8).substringBefore('\u0000').trim().ifBlank { null }
        }.getOrNull()
    }
}
