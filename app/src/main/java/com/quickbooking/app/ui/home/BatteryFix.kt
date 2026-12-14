package com.quickbooking.app.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * "Fix Battery" launch chain for the Tatkal Check dialog. ColorOS and
 * some OEM builds silently drop the single
 * `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` intent (ripple, no
 * action), so we walk a 3-tier fallback chain instead:
 * 1) direct ignore-optimizations request for this package,
 * 2) the system ignore-optimizations list settings screen,
 * 3) this app's details settings (battery section reachable from there).
 */
object BatteryFix {

    /** Ordered (action, uriString?) specs — pure data, unit-tested. */
    fun intentSpecs(packageName: String): List<Pair<String, String?>> = listOf(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS to "package:$packageName",
        Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS to null,
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS to "package:$packageName"
    )

    /** Tries each tier in order; returns true when one launched. */
    fun launch(context: Context): Boolean {
        for ((action, uri) in intentSpecs(context.packageName)) {
            try {
                context.startActivity(
                    Intent(action).apply {
                        if (uri != null) data = Uri.parse(uri)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
                return true
            } catch (_: Exception) {
                // OEM ROM swallowed/blocked this tier — try the next.
            }
        }
        return false
    }

    fun isIgnoring(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.isIgnoringBatteryOptimizations(context.packageName) ?: false
}
