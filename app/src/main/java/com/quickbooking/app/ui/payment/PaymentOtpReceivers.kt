package com.quickbooking.app.ui.payment

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Incoming-SMS OTP source (user-consented `RECEIVE_SMS` grant). Extracts
 * the code with [OtpParser] and publishes to [PaymentOtpBus]; the booking
 * ViewModel only consumes it while the form's Autofill OTP toggle is on.
 */
class SmsOtpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            val body = messages.joinToString("") { it.messageBody.orEmpty() }
            if (body.isNotBlank()) PaymentOtpBus.emitFromText(body)
        }
    }
}

/**
 * Notification-based OTP source (user-granted Notification Access):
 * bank/wallet apps that post OTP notifications (instead of SMS) are read
 * the same way. Only OTP-shaped texts are published.
 */
class PaymentNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        runCatching {
            val extras = sbn?.notification?.extras ?: return
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
            val joined = listOf(title, text, big).filter { it.isNotBlank() }.joinToString(" ")
            if (joined.isNotBlank()) PaymentOtpBus.emitFromText(joined)
        }
    }
}
