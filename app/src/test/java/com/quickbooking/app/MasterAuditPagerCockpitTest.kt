package com.quickbooking.app

import com.quickbooking.app.navigation.routeForTopLevelPage
import com.quickbooking.app.navigation.topLevelPageForRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Master-audit guards for the concurrent pager/cockpit contracts:
 *  1. Pure helpers in AppNavHost.kt (package com.quickbooking.app.navigation,
 *     internal top-level):
 *     - [topLevelPageForRoute]: "home"/"forms" -> 0, "slots" -> 1,
 *       "availability" (and any route starting with it, e.g.
 *       "availability/{id}") -> 2, "vault"/"library" -> 3, "backup" -> 4,
 *       everything else (incl. "pager", editor, booking, null) -> -1.
 *     - [routeForTopLevelPage]: 0 -> "home", 1 -> "slots",
 *       2 -> trainsId?.let { "availability/$it" } (null when id is null),
 *       3 -> "vault", 4 -> "backup", anything else -> null.
 *  2. Source anchors: AppNavHost hosts a HorizontalPager with
 *     rememberPagerState and beyondViewportPageCount = 1; BookingWebViewScreen
 *     hosts BookingHudStrip capped at heightIn(max = 48.dp) with a 24h
 *     "HH:mm:ss" clock and no 12h "hh:mm:ss a" pattern; NavShell's bottom bar
 *     still uses QbIcons.Train for the Trains item (regression anchor).
 *
 * Unpinned on purpose (not in the lead contract, lead to reconcile if the
 * implementation chooses different semantics): blank/whitespace trainsId,
 * "availability" without a following slash (e.g. "availabilityXYZ"),
 * case-insensitive or whitespace-trimmed route matching, and Uri-encoding
 * of trainsId inside [routeForTopLevelPage].
 */
class MasterAuditPagerCockpitTest {

    // ---- 1a. topLevelPageForRoute ----

    @Test
    fun topLevelPageForRouteHomeAndFormsMapToPageZero() {
        assertEquals("home route must be page 0", 0, topLevelPageForRoute("home"))
        assertEquals("forms route must alias to page 0", 0, topLevelPageForRoute("forms"))
    }

    @Test
    fun topLevelPageForRouteSlotsMapsToPageOne() {
        assertEquals("slots route must be page 1", 1, topLevelPageForRoute("slots"))
    }

    @Test
    fun topLevelPageForRouteAvailabilityMapsToPageTwo() {
        assertEquals("bare availability route must be page 2", 2, topLevelPageForRoute("availability"))
        assertEquals(
            "availability/{id} pattern route must be page 2",
            2, topLevelPageForRoute("availability/{id}")
        )
        assertEquals(
            "availability/<id> route must be page 2",
            2, topLevelPageForRoute("availability/form-123")
        )
    }

    @Test
    fun topLevelPageForRouteVaultAndLibraryMapToPageThree() {
        assertEquals("vault route must be page 3", 3, topLevelPageForRoute("vault"))
        assertEquals("library route must alias to page 3", 3, topLevelPageForRoute("library"))
    }

    @Test
    fun topLevelPageForRouteBackupMapsToPageFour() {
        assertEquals("backup route must be page 4", 4, topLevelPageForRoute("backup"))
    }

    @Test
    fun topLevelPageForRouteNullMapsToMinusOne() {
        assertEquals("null route must be page -1", -1, topLevelPageForRoute(null))
    }

    @Test
    fun topLevelPageForRouteNonTopLevelRoutesMapToMinusOne() {
        // The pager host route itself is not a top-level page.
        assertEquals("\"pager\" route must be page -1", -1, topLevelPageForRoute("pager"))
        // Full-screen editor (pattern and concrete forms) never maps to a page.
        assertEquals("bare editor route must be page -1", -1, topLevelPageForRoute("editor"))
        assertEquals(
            "editor?id={id} pattern route must be page -1",
            -1, topLevelPageForRoute("editor?id={id}&name={name}")
        )
        assertEquals(
            "concrete editor route must be page -1",
            -1, topLevelPageForRoute("editor?id=form-123")
        )
        // Full-screen booking (pattern and concrete forms) never maps to a page.
        assertEquals("bare booking route must be page -1", -1, topLevelPageForRoute("booking"))
        assertEquals(
            "booking/{id} pattern route must be page -1",
            -1, topLevelPageForRoute("booking/{id}")
        )
        assertEquals(
            "concrete booking route must be page -1",
            -1, topLevelPageForRoute("booking/form-123")
        )
    }

    @Test
    fun topLevelPageForRouteUnknownRoutesMapToMinusOne() {
        assertEquals("empty route must be page -1", -1, topLevelPageForRoute(""))
        assertEquals("unknown route must be page -1", -1, topLevelPageForRoute("settings"))
        assertEquals("unknown route must be page -1", -1, topLevelPageForRoute("unknown-destination"))
    }

    @Test
    fun topLevelPageForRouteAliasesUseCanonicalPages() {
        // Aliases are one-way: forms shares the home page, library the vault
        // page. Pin the canonical reverse routes so a future alias change is
        // a deliberate decision, not an accident.
        assertEquals(
            "forms alias page must be the canonical home page",
            topLevelPageForRoute("home"),
            topLevelPageForRoute("forms")
        )
        assertEquals(
            "library alias page must be the canonical vault page",
            topLevelPageForRoute("vault"),
            topLevelPageForRoute("library")
        )
        assertEquals("page 0 canonical route must be home", "home", routeForTopLevelPage(0, null))
        assertEquals("page 3 canonical route must be vault", "vault", routeForTopLevelPage(3, null))
    }

    // ---- 1b. routeForTopLevelPage ----

    @Test
    fun routeForTopLevelPageKnownNonTrainsPages() {
        assertEquals("page 0 must route to home", "home", routeForTopLevelPage(0, null))
        assertEquals("page 1 must route to slots", "slots", routeForTopLevelPage(1, null))
        assertEquals("page 3 must route to vault", "vault", routeForTopLevelPage(3, null))
        assertEquals("page 4 must route to backup", "backup", routeForTopLevelPage(4, null))
    }

    @Test
    fun routeForTopLevelPageNonTrainsPagesIgnoreTrainsId() {
        val trainsId = "form-123"
        assertEquals("page 0 must ignore trainsId", "home", routeForTopLevelPage(0, trainsId))
        assertEquals("page 1 must ignore trainsId", "slots", routeForTopLevelPage(1, trainsId))
        assertEquals("page 3 must ignore trainsId", "vault", routeForTopLevelPage(3, trainsId))
        assertEquals("page 4 must ignore trainsId", "backup", routeForTopLevelPage(4, trainsId))
    }

    @Test
    fun routeForTopLevelPageTrainsWithIdBuildsAvailabilityRoute() {
        assertEquals(
            "page 2 with a trains id must route to availability/<id>",
            "availability/form-123",
            routeForTopLevelPage(2, "form-123")
        )
        assertEquals(
            "page 2 route must round-trip back to page 2",
            2,
            topLevelPageForRoute(routeForTopLevelPage(2, "form-123"))
        )
    }

    @Test
    fun routeForTopLevelPageTrainsWithoutIdReturnsNull() {
        assertNull(
            "page 2 without a trains id must have no route",
            routeForTopLevelPage(2, null)
        )
        // And therefore cannot round-trip: null maps to page -1, not page 2.
        assertEquals(
            "a null trains route must map back to page -1",
            -1,
            topLevelPageForRoute(routeForTopLevelPage(2, null))
        )
    }

    @Test
    fun routeForTopLevelPageOutOfRangeReturnsNull() {
        assertNull("page -1 (just below range) must have no route", routeForTopLevelPage(-1, null))
        assertNull("page 5 (just above range) must have no route", routeForTopLevelPage(5, null))
        assertNull(
            "out-of-range pages must have no route even with a trains id",
            routeForTopLevelPage(-1, "form-123")
        )
        assertNull(
            "out-of-range pages must have no route even with a trains id",
            routeForTopLevelPage(5, "form-123")
        )
        assertNull("far out-of-range page must have no route", routeForTopLevelPage(99, null))
    }

    // ---- 1c. Round trips ----

    @Test
    fun roundTripPagesZeroOneThreeFourWithNullTrainsId() {
        for (page in listOf(0, 1, 3, 4)) {
            assertEquals(
                "page $page must round-trip routeFor -> pageFor with null trainsId",
                page,
                topLevelPageForRoute(routeForTopLevelPage(page, null))
            )
        }
    }

    @Test
    fun roundTripPagesZeroOneThreeFourWithTrainsId() {
        for (page in listOf(0, 1, 3, 4)) {
            assertEquals(
                "page $page must round-trip routeFor -> pageFor with a trainsId",
                page,
                topLevelPageForRoute(routeForTopLevelPage(page, "form-123"))
            )
        }
    }

    @Test
    fun roundTripCanonicalRoutesMapBackToTheirPages() {
        // Every concrete route a page can produce (trains covered above,
        // with and without an id) must be recognised as that page.
        assertEquals(0, topLevelPageForRoute("home"))
        assertEquals(1, topLevelPageForRoute("slots"))
        assertEquals(2, topLevelPageForRoute("availability/form-123"))
        assertEquals(3, topLevelPageForRoute("vault"))
        assertEquals(4, topLevelPageForRoute("backup"))
    }

    // ---- 2. Source anchors ----
    // File-read pattern copied from LiveTrainsPillUiTest.loadAvailScreen,
    // generalised over the relative path (same candidates as
    // MasterAuditMotionGeometryTest.loadSource).

    private fun loadSource(rel: String): String {
        val candidates = listOf(
            File(rel),
            File("app/$rel"),
            File("/data/user/0/ai.antigem/files/home/projects/QuickBooking/$rel")
        )
        return candidates.firstOrNull { it.exists() }?.readText(Charsets.UTF_8)
            ?: error("Could not locate $rel for test")
    }

    @Test
    fun appNavHostHostsHorizontalPagerWithPagerState() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/navigation/AppNavHost.kt"
        )
        assertTrue(
            "AppNavHost must host the top-level HorizontalPager",
            source.contains("HorizontalPager")
        )
        assertTrue(
            "AppNavHost pager must be driven by rememberPagerState",
            source.contains("rememberPagerState")
        )
    }

    @Test
    fun appNavHostPagerKeepsOnePageBeyondViewport() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/navigation/AppNavHost.kt"
        )
        assertTrue(
            "AppNavHost pager must keep beyondViewportPageCount = 1",
            source.contains("beyondViewportPageCount = 1")
        )
    }

    @Test
    fun bookingWebViewHasTwoRowBookingHudStrip() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        )
        assertTrue(
            "BookingWebViewScreen must define/render BookingHudStrip",
            source.contains("BookingHudStrip")
        )
        assertTrue(
            "BookingHudStrip Row 1 must show the full stepped stage label",
            source.contains("stepPrefix = bookingStepPrefix(state.portalStage)")
        )
        assertTrue(
            "BookingHudStrip Row 1 must use the compact AVL badge text",
            source.contains("hudAvailBadgeText")
        )
        assertTrue(
            "BookingHudStrip Row 2 must offer the 4-Grid handoff for slot activities",
            source.contains("onOpenGrid") && source.contains("\"4-Grid\"")
        )
    }

    @Test
    fun bookingWebViewClockUses24HourHhMmSsPattern() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        )
        assertTrue(
            "BookingWebViewScreen clock must use the 24h \"HH:mm:ss\" pattern",
            source.contains("\"HH:mm:ss\"")
        )
    }

    @Test
    fun bookingWebViewClockHasNo12HourPattern() {
        val source = loadSource(
            "src/main/java/com/quickbooking/app/ui/webview/BookingWebViewScreen.kt"
        )
        assertFalse(
            "BookingWebViewScreen must not use the 12h \"hh:mm:ss a\" pattern",
            source.contains("\"hh:mm:ss a\"")
        )
    }

    @Test
    fun navShellBottomBarStillUsesTrainIconForTrains() {
        // Regression anchor: the bottom bar's Trains item keeps the
        // hand-built QbIcons.Train vector (material-icons-core ships no
        // Train/DirectionsRailway).
        val source = loadSource(
            "src/main/java/com/quickbooking/app/navigation/NavShell.kt"
        )
        assertTrue(
            "NavShell bottom bar must still define the trains icon via QbIcons.Train",
            source.contains("QbIcons.Train")
        )
    }
}
