package com.quickbooking.app

import android.os.Bundle
import androidx.activity.compose.setContent
import com.quickbooking.app.ui.theme.ThemePrefs
import com.quickbooking.app.ui.theme.applyThemeSystemBars
import com.quickbooking.app.ui.theme.isDarkThemeResolved
import com.quickbooking.app.ui.theme.resolveDarkMode
import androidx.fragment.app.FragmentActivity
import com.quickbooking.app.navigation.AppNavHost
import com.quickbooking.app.ui.slots.DisplayRefresh
import com.quickbooking.app.ui.lock.AppLockGate
import com.quickbooking.app.ui.lock.AppLockSession
import com.quickbooking.app.ui.theme.QuickBookingTheme

// FragmentActivity (a ComponentActivity) so androidx.biometric.BiometricPrompt can attach;
// Compose setContent works unchanged via the ComponentActivity supertype.
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialDark = resolveDarkMode(
            ThemePrefs.load(this),
            (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        )
        applyThemeSystemBars(initialDark)
        requestHighestRefreshRate()
        val container = (applicationContext as QuickBookingApp).container
        setContent {
            QuickBookingTheme {
                AppLockGate(enabled = container.appLock.enabled) {
                    AppNavHost()
                }
            }
        }
    }

    // Registry-free SMS permission result (see PaymentPermissionRequest):
    // the Compose ActivityResult launcher overflowed its 16-bit requestCode
    // space in this app and crashed on "Grant SMS Permission".
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        com.quickbooking.app.ui.payment.PaymentPermissionRequest.onResult(
            requestCode, grantResults
        )
    }

    override fun onStop() {
        // Stamp the background time; AppLockGate re-locks after >120s backgrounded.
        AppLockSession.markBackgrounded()
        super.onStop()
    }

    /**
     * Unlock the device's highest supported refresh rate (60/90/120/144+ Hz)
     * at the current physical size via [DisplayRefresh]; never caps at 60/90
     * and falls back silently when the device rejects the request.
     */
    private fun requestHighestRefreshRate() {
        DisplayRefresh.applyMaxRefreshRate(window, this)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Display/resolution may have changed (fold, external display,
        // refresh-rate setting): re-apply the best mode for the new size.
        requestHighestRefreshRate()
    }

    override fun onResume() {
        super.onResume()
        // A pure refresh-rate settings toggle fires no configuration
        // change; re-applying is idempotent and cheap.
        requestHighestRefreshRate()
        // Re-enforce status/nav bar appearance on resume: returning from
        // other apps or system dialogs can leave stale window flags.
        applyThemeSystemBars(isDarkThemeResolved())
    }
}
