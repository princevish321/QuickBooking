package com.quickbooking.app.ui.payment

import android.app.Activity
import android.content.pm.PackageManager

/**
 * Crash-proof SMS permission request.
 *
 * The Compose ActivityResult launcher path crashed in production with
 * `IllegalArgumentException: Can only use lower 16 bits for requestCode`
 * (ActivityResultRegistry overflow with this app's large launcher count).
 * This helper deliberately bypasses the registry: it uses the Activity's
 * classic `requestPermissions` with a small fixed code and routes the
 * result from `MainActivity.onRequestPermissionsResult`. Every failure
 * mode (no Activity, SecurityException, denial, restricted settings)
 * resolves to `granted=false` — never an exception into the UI.
 */
object PaymentPermissionRequest {
    const val REQUEST_CODE = 0x51

    private val SMS_PERMISSIONS = arrayOf(
        android.Manifest.permission.RECEIVE_SMS,
        android.Manifest.permission.READ_SMS
    )

    @Volatile
    private var handler: ((granted: Boolean) -> Unit)? = null

    fun requestSms(activity: Activity?, callback: (granted: Boolean) -> Unit) {
        if (activity == null) {
            callback(false)
            return
        }
        handler = callback
        try {
            activity.requestPermissions(SMS_PERMISSIONS, REQUEST_CODE)
        } catch (e: Exception) {
            val pending = handler
            handler = null
            pending?.invoke(false)
        }
    }

    /** Called from MainActivity.onRequestPermissionsResult. */
    fun onResult(requestCode: Int, grantResults: IntArray) {
        if (requestCode != REQUEST_CODE) return
        val granted = grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        val pending = handler
        handler = null
        pending?.invoke(granted)
    }
}
