package com.quickbooking.app.ui.slots

import java.io.File

/**
 * Full WebView storage wipe for a slot's isolated WebView data directory.
 *
 * The data-directory suffix (applied in Application.onCreate) makes each slot
 * process use its own WebView root (e.g. `app_webview_slot_1`). On a pending
 * device reset we delete the Chromium storage subdirectories (Local Storage,
 * IndexedDB, Session Storage, Cache) wherever they live under that root —
 * modern WebView nests them under a `Default/` profile directory — while
 * leaving everything else (and every other slot's root) untouched.
 *
 * Pure java.io.File logic so the wipe is JVM-unit-testable; cookie/WebStorage
 * clearing lives in the slot activity (Android glue), called alongside this.
 */
object SlotWebDataWipe {

    val TARGET_DIRS: Set<String> = setOf(
        "Local Storage",
        "IndexedDB",
        "Session Storage",
        "Cache"
    )

    /** Candidate WebView roots for [slot] under the app data dir. */
    fun webViewRoots(dataDir: File, slot: Int): List<File> {
        val suffix = "slot_$slot"
        val candidates = mutableListOf(
            File(dataDir, "app_webview_$suffix"),
            File(dataDir, "app_webview/$suffix"),
            File(dataDir, suffix)
        )
        dataDir.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name.contains(suffix)) {
                candidates += child
            }
        }
        return candidates.distinctBy { it.absolutePath }
    }

    /** Deletes every target-named directory under [root]. Returns how many were removed. */
    fun wipeRoot(root: File): Int {
        if (!root.exists()) return 0
        // Collect first: deleting while walking can skip siblings.
        val targets = mutableListOf<File>()
        root.walkTopDown().forEach { node ->
            if (node.isDirectory && node.name in TARGET_DIRS) {
                targets += node
            }
        }
        var removed = 0
        // Deepest first so nested matches (rare) don't break parent deletes less cleanly.
        targets.sortedByDescending { it.absolutePath.length }.forEach { dir ->
            if (dir.exists() && deleteRecursively(dir)) removed++
        }
        return removed
    }

    /** Wipes all storage targets for [slot] under [dataDir]. Returns total dirs removed. */
    fun wipeSlotData(dataDir: File, slot: Int): Int =
        webViewRoots(dataDir, slot).sumOf { wipeRoot(it) }

    private fun deleteRecursively(file: File): Boolean {
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursively(it) }
        }
        return runCatching { file.delete() }.getOrDefault(false) || !file.exists()
    }
}
