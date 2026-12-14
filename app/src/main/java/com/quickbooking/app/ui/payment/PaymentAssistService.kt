package com.quickbooking.app.ui.payment

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Optional, explicitly opt-in UPI App Auto-Assist (user disclosed in
 * Form Editor → Payment → Payment Permissions & Assist).
 *
 * Only runs while the user has (a) enabled the toggle in
 * [PaymentAssistPrefs] and (b) granted Accessibility access in system
 * settings. When a known UPI app (PhonePe / GPay / Paytm / BHIM) shows a
 * PIN entry field, it types the saved UPI PIN and taps OK/Submit once.
 * With the toggle off (default) the service is a no-op, and every action
 * is fully user-consented/revocable in Android Settings.
 */
class QuickBookingPaymentAssistService : AccessibilityService() {

    private val lastActionMs = HashMap<String, Long>()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg !in UPI_PACKAGES) return
        if (!PaymentAssistPrefs.loadAssist(this)) return
        val pin = PaymentAssistPrefs.savedPin(this)
        if (pin.length !in 4..8) return
        val now = System.currentTimeMillis()
        if (now - (lastActionMs[pkg] ?: 0L) < 3_000L) return

        val root = rootInActiveWindow ?: return
        try {
            val pinField = findPinField(root) ?: return
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, pin) }
            if (!pinField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                pinField.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            }
            lastActionMs[pkg] = now
            // One confirm tap per entry burst, after the PIN lands.
            root.refresh()
            val confirm = findConfirmButton(root)
            if (confirm != null) {
                confirm.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        } catch (e: Exception) {
            // Degrade gracefully: never crash the host UPI app.
        } finally {
            root.recycle()
        }
    }

    override fun onInterrupt() {
        // No-op: nothing to interrupt.
    }

    private fun findPinField(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val cls = node.className?.toString().orEmpty()
            if (cls.contains("EditText")) {
                val hint = (node.hintText ?: node.text ?: "").toString()
                if (node.isPassword || hint.contains("PIN", ignoreCase = true) ||
                    hint.contains("UPI", ignoreCase = true)
                ) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun findConfirmButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestLen = Int.MAX_VALUE
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val text = (node.text ?: node.contentDescription ?: "").toString().trim()
            if (node.isClickable && text.length in 2..12) {
                val up = text.uppercase()
                if (up in CONFIRM_WORDS && text.length < bestLen) {
                    best = node
                    bestLen = text.length
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return best
    }

    private companion object {
        val UPI_PACKAGES = setOf(
            "com.phonepe.app",
            "com.google.android.apps.nbu.paisa.user",
            "net.one97.paytm",
            "in.org.npci.upiapp"
        )
        val CONFIRM_WORDS = setOf("OK", "SUBMIT", "PAY", "CONFIRM", "SEND", "VERIFY")
    }
}
