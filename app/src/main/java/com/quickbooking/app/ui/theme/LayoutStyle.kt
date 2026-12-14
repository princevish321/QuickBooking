package com.quickbooking.app.ui.theme

/**
 * The four selectable app layouts. [AURORA_GLASS] is the default (and the
 * fallback for any unrecognised stored value) so existing installs render
 * byte-identically until the user picks another layout in Settings.
 *
 * [key] is the stable persisted form (see [LayoutPrefs]); [label] and
 * [subtitle] are the user-facing selector copy in Backup & Security.
 */
enum class LayoutStyle(val key: String, val label: String, val subtitle: String) {
    AURORA_GLASS("aurora_glass", "Aurora Glass", "Elevated Super Liquid Glass with soft depth"),
    BENTO_EXPRESS("bento_express", "Bento Express", "2-column hero + 2x2 quick tools grid"),
    COCKPIT_PRO("cockpit_pro", "Cockpit Pro", "High-contrast telemetry strip for T1–T4 slots"),
    RAIL_PASS("rail_pass", "RailPass", "Boarding-pass ticket cards with perforated stubs");

    companion object {
        /** Persisted-key lookup; null/unknown keys fall back to [AURORA_GLASS]. */
        fun fromKey(key: String?): LayoutStyle =
            entries.firstOrNull { it.key == key } ?: AURORA_GLASS

        /** Enum-name lookup (case-insensitive); null/unknown falls back to [AURORA_GLASS]. */
        fun fromName(name: String?): LayoutStyle =
            entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: AURORA_GLASS
    }
}
