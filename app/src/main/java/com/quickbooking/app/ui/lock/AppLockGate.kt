package com.quickbooking.app.ui.lock

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.quickbooking.app.ui.theme.Glass
import com.quickbooking.app.ui.theme.GlassAmbientBackground
import com.quickbooking.app.ui.theme.GlassAppEmblem
import com.quickbooking.app.ui.theme.GlassBanner
import com.quickbooking.app.ui.theme.GlassPillButton
import kotlinx.coroutines.flow.StateFlow

/**
 * In-memory lock session. [MainActivity.onStop] stamps [backgroundedAtMs]; the gate
 * re-locks when the app was backgrounded for longer than [RELOCK_AFTER_MS].
 */
object AppLockSession {
    @Volatile
    var unlocked: Boolean = false

    @Volatile
    var backgroundedAtMs: Long = 0L

    const val RELOCK_AFTER_MS: Long = 120_000L

    fun markUnlocked() {
        unlocked = true
        backgroundedAtMs = 0L
    }

    fun markBackgrounded(nowMs: Long = System.currentTimeMillis()) {
        backgroundedAtMs = nowMs
    }

    fun shouldRelock(nowMs: Long = System.currentTimeMillis()): Boolean =
        unlocked && backgroundedAtMs > 0L && (nowMs - backgroundedAtMs) > RELOCK_AFTER_MS

    fun reset() {
        unlocked = false
        backgroundedAtMs = 0L
    }
}

/**
 * Gates [content] behind the platform biometric / device-credential prompt while
 * [enabled] is true and the session is locked. Enabling the lock while already in
 * the app grants a grace unlock until the app is backgrounded >2 minutes (so turning
 * it on in Backup & Security does not instantly lock you out mid-screen).
 */
@Composable
fun AppLockGate(
    enabled: StateFlow<Boolean>,
    content: @Composable () -> Unit
) {
    val enabledNow by enabled.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var unlocked by remember { mutableStateOf(AppLockSession.unlocked) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var wasEnabled by remember { mutableStateOf(enabledNow) }
    var autoPromptTried by remember { mutableStateOf(false) }

    fun unlock() {
        val activity = context as? FragmentActivity
        if (activity == null) {
            errorText = "Biometric unlock is unavailable on this device."
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    errorText = errString.toString()
                }

                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    super.onAuthenticationSucceeded(result)
                    errorText = null
                    AppLockSession.markUnlocked()
                    unlocked = true
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    errorText = "Biometric not recognized — try again"
                }
            }
        )
        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock QuickBooking")
            .setSubtitle("Use fingerprint, face, or your device PIN / pattern / password")
        val info = if (Build.VERSION.SDK_INT >= 30) {
            infoBuilder
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
        } else {
            @Suppress("DEPRECATION")
            infoBuilder
                .setDeviceCredentialAllowed(true)
                .setNegativeButtonText("Cancel")
                .build()
        }
        try {
            prompt.authenticate(info)
        } catch (ex: Exception) {
            errorText = ex.message ?: "Unlock prompt could not be shown"
        }
    }

    val enabledNowUpdated by rememberUpdatedState(enabledNow)

    // Re-lock check when returning to the foreground after a long background stay.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                if (enabledNowUpdated && AppLockSession.shouldRelock()) {
                    AppLockSession.unlocked = false
                    unlocked = false
                    autoPromptTried = false
                }
                AppLockSession.backgroundedAtMs = 0L
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Enable-transition grace: turning the lock on grants the current session.
    LaunchedEffect(enabledNow) {
        if (enabledNow && !wasEnabled) {
            AppLockSession.markUnlocked()
            unlocked = true
            autoPromptTried = false
        }
        if (!enabledNow) {
            AppLockSession.markUnlocked()
            unlocked = true
        }
        wasEnabled = enabledNow
    }

    val locked = enabledNow && !unlocked

    // Auto-prompt once when the lock screen first appears.
    LaunchedEffect(locked) {
        if (locked && !autoPromptTried) {
            autoPromptTried = true
            unlock()
        }
    }

    if (!locked) {
        content()
        return
    }

    GlassAmbientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlassAppEmblem(size = 84.dp, corner = 22.dp)
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "QuickBooking Locked",
                color = Glass.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Unlock to access your forms, passenger library and PNR vault.",
                color = Glass.TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            errorText?.let { err ->
                Spacer(modifier = Modifier.height(14.dp))
                GlassBanner(text = err, tone = Glass.Error, title = "Unlock")
            }
            Spacer(modifier = Modifier.height(20.dp))
            GlassPillButton(
                text = "Unlock",
                primary = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                },
                onClick = { unlock() },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "If unlock keeps failing, set a device PIN, pattern or password in Android Settings, then reopen QuickBooking.",
                color = Glass.TextMuted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlassPillButton(
                text = "Open Security Settings",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_SECURITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.onFailure {
                        errorText = "Could not open Security Settings"
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
