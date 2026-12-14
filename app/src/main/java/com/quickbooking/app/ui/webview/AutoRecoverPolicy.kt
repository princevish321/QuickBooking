package com.quickbooking.app.ui.webview

/**
 * Cold-load auto-recovery policy for slot WebViews.
 *
 * DELIBERATELY DISABLED (master audit P0, 2026-12-11): the previous policy
 * silently wiped ALL cookies and reloaded the portal on the first main-frame
 * failure of any kind (timeout, DNS, SSL cancel, any HTTP >= 400). When that
 * failure happened after IRCTC login, the wipe destroyed the authenticated
 * session and manufactured the reported "unexpected logout / Access Denied".
 * Automatic cookie destruction is therefore never permitted here: failures
 * surface the user-directed recovery overlay (keep-session retry, or an
 * explicit user-chosen cookie reset), and server rejections are explained
 * rather than retried against. Signature kept for call-site compatibility.
 */
object AutoRecoverPolicy {
    fun shouldSilentRecover(isSlotMode: Boolean, alreadyTried: Boolean): Boolean = false
}
