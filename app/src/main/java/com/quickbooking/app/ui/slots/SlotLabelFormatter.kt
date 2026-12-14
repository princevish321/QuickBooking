package com.quickbooking.app.ui.slots

/**
 * Which identity a slot label leads with: the bound IRCTC User ID
 * ([SlotLabelMode.ID_LABEL], default) or the slot number
 * ([SlotLabelMode.SLOT_NUMBER]).
 *
 * Pure UI display choice — it never touches slot data, binding, the
 * orchestrator or automation. [SlotLabelPrefs] persists it.
 */
enum class SlotLabelMode { ID_LABEL, SLOT_NUMBER }

/**
 * Pure label formatting for slot identity across the four surfaces (grid
 * tile header, Slots-tab 2×2 launcher card, Launch Multi-Slot / Open-in-Slot
 * checklist rows, expanded top subtitle). Every function is side-effect free
 * so the rules are unit-testable without Android.
 *
 * Rules (spec):
 *  - bound + non-blank IRCTC User ID + ID_LABEL -> the user ID replaces the
 *    "T1"/"T2" slot number (e.g. "Mahavir095 • test", "@Mahavir095 • test …");
 *  - unbound / empty / no-ID slots keep "T3"/"T4" in every mode;
 *  - SLOT_NUMBER mode reproduces the legacy wording exactly
 *    ("T1 • test", "T1 • Active", "T3").
 */
object SlotLabelFormatter {

    /** "T1".."T4" — the slot-number label. */
    fun slotNumberLabel(slot: Int): String = "T$slot"

    /**
     * Primary identity for a slot: the trimmed bound IRCTC User ID when the
     * slot is bound, the form carries a non-blank user ID and [mode] is
     * [SlotLabelMode.ID_LABEL]; otherwise the slot number (unbound, blank ID
     * or [SlotLabelMode.SLOT_NUMBER] all fall back to "Tn"). Never blank.
     */
    fun identityLabel(
        slot: Int,
        irctcUserId: String?,
        bound: Boolean,
        mode: SlotLabelMode
    ): String {
        val id = irctcUserId?.trim().orEmpty()
        return if (mode == SlotLabelMode.ID_LABEL && bound && id.isNotBlank()) {
            id
        } else {
            slotNumberLabel(slot)
        }
    }

    /**
     * Tile header line: identity plus the optional secondary label (form
     * name / tag), e.g. "Mahavir095 • test" (ID_LABEL) or "T1 • test"
     * (SLOT_NUMBER). Unbound slots stay "T3"; when the secondary equals the
     * identity (username == form name) it is rendered once; a bound slot
     * with no secondary keeps the legacy "T1 • Active" wording.
     */
    fun tileLine(
        slot: Int,
        irctcUserId: String?,
        secondary: String?,
        bound: Boolean,
        mode: SlotLabelMode
    ): String {
        val identity = identityLabel(slot, irctcUserId, bound, mode)
        val tail = secondary?.trim().orEmpty()
        return when {
            !bound -> identity
            tail.isNotBlank() && !tail.equals(identity, ignoreCase = true) ->
                "$identity • $tail"
            tail.isNotBlank() -> identity
            mode == SlotLabelMode.SLOT_NUMBER -> "$identity • Active"
            else -> identity
        }
    }

    /**
     * Expanded top-subtitle identity prefix: "@<user ID>" when the ID should
     * be shown, else "" so the caller keeps its existing form-name + route
     * line untouched. [formName] lets the caller drop a duplicate when the
     * user ID already equals the form name.
     */
    fun subtitlePrefix(
        irctcUserId: String?,
        bound: Boolean,
        mode: SlotLabelMode,
        formName: String? = null
    ): String {
        val id = irctcUserId?.trim().orEmpty()
        if (mode != SlotLabelMode.ID_LABEL || !bound || id.isBlank()) return ""
        val name = formName?.trim().orEmpty()
        if (name.isNotBlank() && name.equals(id, ignoreCase = true)) return ""
        return "@$id"
    }
}
