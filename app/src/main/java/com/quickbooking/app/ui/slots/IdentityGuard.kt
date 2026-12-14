package com.quickbooking.app.ui.slots

/**
 * Decides whether a slot must wipe its previous IRCTC session because the
 * bound form's IRCTC username changed since the slot's last session.
 * First-ever run (no stored username) never wipes. Pure and testable.
 */
object IdentityGuard {
    fun shouldResetCookies(storedUsername: String?, currentUsername: String): Boolean {
        val current = currentUsername.trim()
        val stored = storedUsername?.trim().orEmpty()
        if (stored.isBlank() || current.isBlank()) return false
        // IRCTC usernames are case-insensitive identifiers: a mere case
        // change is the same account and must not wipe the session.
        return !stored.equals(current, ignoreCase = true)
    }
}
