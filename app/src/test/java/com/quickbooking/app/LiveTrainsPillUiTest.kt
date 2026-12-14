package com.quickbooking.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source anchors for the Live Trains pill polish: Quota pill label, train
 * name/timing pill badges, and the larger Select pill. Behavior (availability
 * fetching, tap-to-refresh, select-to-pick) is covered by
 * AvailabilityTapRefreshTest/LiveAvailabilityFetchTest; these only pin the
 * visual structure so it cannot silently regress to plain text.
 */
class LiveTrainsPillUiTest {

    private fun loadAvailScreen(): String {
        val rel = "src/main/java/com/quickbooking/app/ui/availability/AvailabilityScreen.kt"
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$rel")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate AvailabilityScreen.kt for test")
    }

    @Test
    fun quotaDropdownUsesRoundedPillLabel() {
        val source = loadAvailScreen()
        // Master audit compact controls: single-line "Quota: $shown" pill
        // (no floating GlassFieldTitle overlapping the border). The shared
        // Form Editor title pill assertion below is unchanged.
        assertTrue(
            "Compact quota pill not found",
            source.contains("CompactQuotaDropdown") && source.contains("\"Quota: \$shown\"")
        )
        // The shared Form Editor title pill itself stays capsule-shaped.
        val glass = File(
            "/data/user/0/ai.antigem/files/home/projects/QuickBooking/" +
                "app/src/main/java/com/quickbooking/app/ui/theme/GlassComponents.kt"
        ).let { f ->
            if (f.exists()) f.readText(Charsets.UTF_8) else {
                listOf(
                    File("src/main/java/com/quickbooking/app/ui/theme/GlassComponents.kt"),
                    File("app/src/main/java/com/quickbooking/app/ui/theme/GlassComponents.kt")
                ).firstOrNull { it.exists() }?.readText(Charsets.UTF_8).orEmpty()
            }
        }
        assertTrue(glass.contains("val ChipShape = ShapeTokens.pill") || glass.contains("val ChipShape = RoundedCornerShape(50)"))
        assertTrue(glass.contains("fun GlassFieldTitle"))
    }

    @Test
    fun trainNameAndTimingUseCachedPillBadges() {
        val source = loadAvailScreen()
        assertTrue(source.contains("private val PillShape = ShapeTokens.pill") || source.contains("private val PillShape = RoundedCornerShape(50)"))
        assertTrue(source.contains("trainNamePillBrush"))
        assertTrue(source.contains("Brush.horizontalGradient"))
        assertTrue(source.contains("buildAnnotatedString"))
        // Timing pill sits below the name/days row at full card width
        // (wrapContentWidth) so the whole route+duration fits untruncated.
        assertTrue(source.contains("wrapContentWidth(Alignment.Start)"))
        val daysIdx = source.indexOf("RunningDayChip(day)")
        val timingIdx = source.indexOf("text = timingText")
        assertTrue("timing pill must come after the running-days row", daysIdx >= 0 && timingIdx > daysIdx)
        // Timing segments stay high-contrast: codes cyan, times bold primary.
        assertTrue(source.contains("train.fromCode"))
        assertTrue(source.contains("Glass.Emerald"))
        // Brushes are palette-keyed remember{} composables (master audit UI
        // D1): top-level vals froze the dark palette and broke Day mode.
        val brushIdx = source.indexOf("private fun trainNamePillBrush")
        assertTrue("brush must be a palette-keyed composable", brushIdx >= 0)
    }

    @Test
    fun selectIsLargePillTouchTarget() {
        val source = loadAvailScreen()
        assertTrue(source.contains("selectPillBrush"))
        assertTrue(source.contains("heightIn(min = 34.dp)"))
        assertTrue(source.contains("text = \"Select\""))
        val selectIdx = source.indexOf("text = \"Select\"")
        val before = source.substring(maxOf(0, selectIdx - 700), selectIdx)
        assertTrue(before.contains("PillShape"))
        val after = source.substring(selectIdx, minOf(source.length, selectIdx + 300))
        assertTrue(after.contains("FontWeight.Bold"))
    }
}
