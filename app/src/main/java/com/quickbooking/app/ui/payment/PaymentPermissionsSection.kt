package com.quickbooking.app.ui.payment

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassCard
import com.quickbooking.app.ui.theme.GlassPillButton
import com.quickbooking.app.ui.theme.GlassSectionTitle
import com.quickbooking.app.ui.theme.GlassToggleChip

/**
 * User-consented permission cards: SMS/Notification OTP auto-fill and the
 * optional external UPI App Auto-Assist. [otpChecked] is the per-form
 * "Autofill OTP" toggle in the editor, or the Settings-level copy on the
 * Settings surface. Nothing is granted by the toggle itself — system
 * permissions are always requested via explicit buttons/settings intents.
 */
@Composable
fun PaymentPermissionsSection(
    otpChecked: Boolean,
    onOtpCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    PaymentAssistPrefs.initFromPrefs(context)
    val assistOn by PaymentAssistPrefs.assistFlow.collectAsState()

    var refreshTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val smsGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECEIVE_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }
    val notifAccess = remember(refreshTick) { isNotificationAccessGranted(context) }
    val assistActive = remember(refreshTick, assistOn) {
        assistOn && isAssistServiceEnabled(context)
    }

    // Registry-free grant path (the ActivityResult launcher crashed with a
    // 16-bit requestCode overflow). Denial/restriction shows the App Info
    // helper instead of ever crashing.
    var showRestrictedDialog by remember { mutableStateOf(false) }
    fun grantSms() {
        val activity = findActivity(context)
        PaymentPermissionRequest.requestSms(activity) { granted ->
            refreshTick++
            if (!granted) showRestrictedDialog = true
        }
    }

    if (showRestrictedDialog) {
        AlertDialog(
            onDismissRequest = { showRestrictedDialog = false },
            containerColor = Glass.CanvasElevated,
            title = {
                Text(
                    text = "SMS permission not granted",
                    color = Glass.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Android may block SMS/Notification/Accessibility " +
                        "permissions for sideloaded apps (Restricted Settings). " +
                        "Open App Info, tap ⋮ → Allow restricted settings, then " +
                        "return here and tap Grant SMS Permission again. OTP " +
                        "autofill simply stays off until then — nothing breaks.",
                    color = Glass.TextSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRestrictedDialog = false
                    openAppInfo(context)
                }) {
                    Text(
                        text = "Open App Info (Allow Restricted Settings)",
                        color = Glass.Cyan,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestrictedDialog = false }) {
                    Text("Not now", color = Glass.TextSecondary)
                }
            }
        )
    }

    GlassCard(modifier = modifier.fillMaxWidth()) {
        GlassSectionTitle("Payment Permissions & Assist")
        Text(
            text = "Optional helpers, always under your control. QuickBooking " +
                "only reads OTP codes for the current booking and only enters " +
                "your saved UPI PIN in PhonePe/GPay/Paytm when you explicitly " +
                "enable the assist below. Revoke anytime in Android Settings.",
            color = Glass.TextSecondary,
            fontSize = 12.sp
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            GlassToggleChip(
                label = "SMS / Notification OTP Auto-Fill",
                checked = otpChecked,
                onCheckedChange = onOtpCheckedChange,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "When ON, bank/wallet OTPs from SMS or notifications " +
                    "are filled into the payment OTP box automatically.",
                color = Glass.TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            Text(
                text = "SMS: ${if (smsGranted) "GRANTED" else "NOT GRANTED"} • " +
                    "NOTIFICATION ACCESS: ${if (notifAccess) "GRANTED" else "NOT GRANTED"} • " +
                    "UPI ASSIST: ${if (assistActive) "ACTIVE" else "OFF"}",
                color = if (smsGranted || notifAccess || assistActive) Glass.Emerald else Glass.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
            )
            GlassPillButton(
                text = "Grant SMS Permission",
                onClick = { grantSms() },
                modifier = Modifier.fillMaxWidth()
            )
            GlassPillButton(
                text = "Open Notification Access",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            GlassToggleChip(
                label = "UPI App Auto-Assist (PhonePe / GPay / Paytm)",
                checked = assistOn,
                onCheckedChange = { on ->
                    PaymentAssistPrefs.setAssistEnabled(context, on)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Opt-in Accessibility help: enters your saved UPI PIN " +
                    "and taps OK/Submit when a UPI app asks for the PIN. " +
                    "Works only when Accessibility access is also granted; " +
                    "the app degrades gracefully when it stays off.",
                color = Glass.TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            GlassPillButton(
                text = "Open Accessibility Settings",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun isNotificationAccessGranted(context: Context): Boolean {
    val viaCompat = runCatching {
        NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
    }.getOrDefault(false)
    if (viaCompat) return true
    val enabled = runCatching {
        Settings.Secure.getString(
            context.contentResolver, "enabled_notification_listeners"
        )
    }.getOrNull().orEmpty()
    return enabled.contains(context.packageName)
}

private fun isAssistServiceEnabled(context: Context): Boolean {
    val enabled = runCatching {
        Settings.Secure.getString(
            context.contentResolver, "enabled_accessibility_services"
        )
    }.getOrNull().orEmpty()
    val component = "${context.packageName}/" +
        "com.quickbooking.app.ui.payment.QuickBookingPaymentAssistService"
    return enabled.contains(component)
}

private fun findActivity(context: Context): Activity? {
    var ctx: Context? = context
    while (ctx is android.content.ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? Activity
}

private fun openAppInfo(context: Context) {
    runCatching {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
