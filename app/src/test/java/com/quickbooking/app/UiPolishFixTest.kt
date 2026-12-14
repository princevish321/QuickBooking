package com.quickbooking.app

import com.quickbooking.app.ui.availability.isPremiumTatkalEligible
import com.quickbooking.app.ui.profile.pageForTab
import com.quickbooking.app.ui.profile.tabForPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JUnit coverage for the UI-polish contracts (no Android runtime):
 *
 * 1. `isPremiumTatkalEligible(trainType, classCode)` from AvailabilityScreen:
 *    eligible iff the normalized class is in {SL, 3A, 3E, 2A, CC} and the
 *    train type is not in the passenger set
 *    {PASSENGER, MEMU, DEMU, SUBURBAN, LOCAL, METRO, EMU}; a null/blank
 *    train type falls back to the class-only rule.
 * 2. `tabForPage(page)` / `pageForTab(tab)` from FormEditorScreen: mutual
 *    inverses on 0..3, both clamping out-of-range input into 0..3.
 *
 * NOTE (race at write time): neither contracted symbol had landed in
 * AvailabilityScreen.kt / FormEditorScreen.kt yet (checked, waited, and
 * retried once), so these tests are written against the contracted
 * names/signatures above. If a symbol is still missing at integration the
 * resulting compile failure is the intended signal.
 *
 * CURR_AVBL pill absence is deliberately not covered here: it is a UI-state
 * property, and AvailabilityScreen exposes no pure quota-pill list builder
 * seam to test PT-only filtering through (its only `internal` pure helper as
 * landed is `centeredDateIndex`); see the task report.
 */
class UiPolishFixTest {

    // ------------------------------------------------------------------
    // 1. isPremiumTatkalEligible: eligible cases
    // ------------------------------------------------------------------

    @Test
    fun premiumTatkal_eligibleExpressTypesWithEligibleClasses() {
        assertTrue("EXPRESS/SL", isPremiumTatkalEligible("EXPRESS", "SL"))
        assertTrue("MAIL/3A", isPremiumTatkalEligible("MAIL", "3A"))
        assertTrue("SUPERFAST/CC", isPremiumTatkalEligible("SUPERFAST", "CC"))
    }

    @Test
    fun premiumTatkal_nullOrBlankTrainTypeFallsBackToClassOnlyRule() {
        assertTrue("null/SL", isPremiumTatkalEligible(null, "SL"))
        assertTrue("blank/2A", isPremiumTatkalEligible("", "2A"))
    }

    @Test
    fun premiumTatkal_normalizesCaseAndWhitespace() {
        assertTrue("lowercase+whitespace", isPremiumTatkalEligible(" express ", "sl"))
    }

    // ------------------------------------------------------------------
    // 1. isPremiumTatkalEligible: passenger train types are ineligible
    // ------------------------------------------------------------------

    @Test
    fun premiumTatkal_passengerTrainTypesAreIneligible() {
        assertFalse("MEMU/SL", isPremiumTatkalEligible("MEMU", "SL"))
        assertFalse("PASSENGER/3A", isPremiumTatkalEligible("PASSENGER", "3A"))
        assertFalse("DEMU/CC", isPremiumTatkalEligible("DEMU", "CC"))
        assertFalse("SUBURBAN/3E", isPremiumTatkalEligible("SUBURBAN", "3E"))
    }

    // ------------------------------------------------------------------
    // 1. isPremiumTatkalEligible: ineligible classes are ineligible
    // ------------------------------------------------------------------

    @Test
    fun premiumTatkal_ineligibleClassesAreIneligible() {
        assertFalse("EXPRESS/2S", isPremiumTatkalEligible("EXPRESS", "2S"))
        assertFalse("EXPRESS/1A", isPremiumTatkalEligible("EXPRESS", "1A"))
    }

    // ------------------------------------------------------------------
    // 2. Pager sync: tabForPage / pageForTab are inverses on 0..3
    // ------------------------------------------------------------------

    @Test
    fun pager_tabPageRoundTripForEveryTab() {
        for (tab in 0..3) {
            assertEquals("tab $tab", tab, tabForPage(pageForTab(tab)))
        }
    }

    @Test
    fun pager_pageTabRoundTripForEveryPage() {
        for (page in 0..3) {
            assertEquals("page $page", page, pageForTab(tabForPage(page)))
        }
    }

    // ------------------------------------------------------------------
    // 2. Pager sync: out-of-range input clamps into 0..3
    // ------------------------------------------------------------------

    @Test
    fun pager_tabForPageClampsOutOfRange() {
        assertEquals(0, tabForPage(-1))
        assertEquals(3, tabForPage(99))
    }

    @Test
    fun pager_pageForTabClampsOutOfRange() {
        assertEquals(0, pageForTab(-5))
        assertEquals(3, pageForTab(42))
    }
}
