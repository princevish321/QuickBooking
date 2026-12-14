package com.quickbooking.app.ui.webview

import android.util.Log
import android.webkit.CookieManager
import android.webkit.ValueCallback
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Serialized cookie wipe (master audit P0/B): `removeAllCookies(null)` is
 * asynchronous with no completion signal, so callers that immediately
 * flush()+load race the removal — fresh `Set-Cookie` values can be deleted
 * by the late removal (manufactured logout), or stale cookies survive the
 * first retry (apparent still-blocked). Every remaining user-directed wipe
 * goes through here: removal completes -> flush -> proceed.
 *
 * Wipes are only ever user-directed (recovery overlay button, slot command,
 * identity/device switch). There is no automatic wipe anywhere.
 */
object CookieWipe {

    /** Coroutine form: suspends until removal completed + flushed. */
    suspend fun wipeAwait() {
        suspendCancellableCoroutine<Unit> { cont ->
            wipeThen { if (cont.isActive) cont.resume(Unit) }
        }
    }

    fun wipeThen(onDone: () -> Unit = {}) {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull()
        if (cm == null) {
            onDone()
            return
        }
        val proceed = Runnable {
            runCatching { cm.flush() }
            // A cookie reset must also drop DOM/local/session storage +
            // IndexedDB (master audit D13): IRCTC session state held there
            // would otherwise resurrect after the "reset". Per-process
            // storage only — slot isolation makes this safe.
            runCatching { android.webkit.WebStorage.getInstance().deleteAllData() }
            runCatching { onDone() }
        }
        val posted = runCatching {
            cm.removeAllCookies(ValueCallback<Boolean> { proceed.run() })
            true
        }.getOrDefault(false)
        if (!posted) {
            Log.w("QBCookie", "removeAllCookies post failed; flushing and proceeding")
            proceed.run()
        }
    }
}
