package com.quickbooking.app

import androidx.compose.foundation.shape.CircleShape
import com.quickbooking.app.ui.profile.visibleItemKeys
import com.quickbooking.app.ui.theme.ShapeTokens
import com.quickbooking.app.ui.theme.ThemeMode
import com.quickbooking.app.ui.theme.resolveDarkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JUnit coverage for the UI-redesign tab/theme contracts (no Android runtime):
 *
 * 1. [resolveDarkMode] matrix over [ThemeMode] x system-dark.
 * 2. [ShapeTokens] dp constants and pill shape.
 * 3. Form-editor tab isolation via `visibleItemKeys(tab, hasErrors)`:
 *    tab 0 = Login, 1 = Journey, 2 = Passengers, 3 = Payment.
 *
 * Expected tab -> item-key mapping (from the redesign contract; the editor's
 * current LazyColumn item keys in FormEditorScreen are `form_name`, `account`,
 * `route_train`, `automation`, `passengers`, `children`, `gst`,
 * `miscellaneous`, `payment`, plus the conditional `errors` banner):
 *   Login      = {form_name, account}
 *   Journey    = {route_train}
 *   Passengers = {passengers, children, gst, miscellaneous}
 *   Payment    = {payment, automation}
 *
 * NOTE (race at write time): `ShapeTokens`, `ThemeMode`, `resolveDarkMode` and
 * `visibleItemKeys` had not landed in ui/theme/Theme.kt or
 * ui/profile/FormEditorScreen.kt yet, so these tests are written against the
 * contracted symbols/signatures above and are expected to compile once the
 * redesign lands. Extra non-section keys (e.g. a spacer) are deliberately not
 * asserted either way.
 */
class UiThemeAndTabsTest {

    // ------------------------------------------------------------------
    // 1. resolveDarkMode matrix
    // ------------------------------------------------------------------

    @Test
    fun resolveDarkMode_contractMatrix() {
        // SYSTEM follows the platform setting.
        assertTrue(resolveDarkMode(ThemeMode.SYSTEM, systemDark = true))
        assertFalse(resolveDarkMode(ThemeMode.SYSTEM, systemDark = false))
        // Explicit LIGHT / DARK override the platform setting.
        assertFalse(resolveDarkMode(ThemeMode.LIGHT, systemDark = true))
        assertTrue(resolveDarkMode(ThemeMode.DARK, systemDark = false))
    }

    @Test
    fun resolveDarkMode_forcedModesIgnoreSystem() {
        assertFalse(resolveDarkMode(ThemeMode.LIGHT, systemDark = false))
        assertTrue(resolveDarkMode(ThemeMode.DARK, systemDark = true))
    }

    // ------------------------------------------------------------------
    // 2. ShapeTokens constants + pill shape
    // ------------------------------------------------------------------

    @Test
    fun shapeTokens_dpConstants() {
        assertEquals(26, ShapeTokens.InputPillDp)
        assertEquals(24, ShapeTokens.CardDp)
        assertEquals(28, ShapeTokens.DialogDp)
    }

    @Test
    fun shapeTokens_pillIsCircleShape() {
        assertSame(CircleShape, ShapeTokens.pill)
    }

    @Test
    fun shapeTokens_otherShapesArePresent() {
        assertNotNull(ShapeTokens.pill)
        assertNotNull(ShapeTokens.inputPill)
        assertNotNull(ShapeTokens.card)
        assertNotNull(ShapeTokens.dialog)
    }

    // ------------------------------------------------------------------
    // 3. Form-editor tab isolation (visibleItemKeys)
    // ------------------------------------------------------------------

    private val expectedByTab: Map<Int, Set<String>> = mapOf(
        0 to setOf("form_name", "account"), // Login
        1 to setOf("route_train"), // Journey
        2 to setOf("passengers", "children", "gst", "miscellaneous"), // Passengers
        3 to setOf("payment", "automation") // Payment
    )

    @Test
    fun visibleItemKeys_tabsArePairwiseDisjointWithoutErrors() {
        val byTab = (0..3).associateWith { visibleItemKeys(it, hasErrors = false) }
        for (a in 0..3) {
            for (b in a + 1..3) {
                val overlap = byTab.getValue(a) intersect byTab.getValue(b)
                assertTrue(
                    "tabs $a and $b must be disjoint without errors, overlap=$overlap",
                    overlap.isEmpty()
                )
            }
        }
    }

    @Test
    fun visibleItemKeys_eachTabContainsItsExpectedSectionKeys() {
        for ((tab, expectedKeys) in expectedByTab) {
            val actual = visibleItemKeys(tab, hasErrors = false)
            assertTrue(
                "tab $tab must contain $expectedKeys, was $actual",
                actual.containsAll(expectedKeys)
            )
        }
        // Spot-check the key named in the contract for the Login tab.
        assertTrue(visibleItemKeys(0, hasErrors = false).contains("account"))
    }

    @Test
    fun visibleItemKeys_unionContainsAllEditorSectionKeys() {
        val union = (0..3).fold(emptySet<String>()) { acc, tab ->
            acc + visibleItemKeys(tab, hasErrors = false)
        }
        val expectedUnion = expectedByTab.values.flatten().toSet()
        assertTrue(
            "union of tabs must contain every editor section key $expectedUnion, was $union",
            union.containsAll(expectedUnion)
        )
    }

    @Test
    fun visibleItemKeys_everyTabIncludesErrorsWhenHasErrors() {
        for (tab in 0..3) {
            assertTrue(
                "tab $tab must include \"errors\" when hasErrors=true",
                visibleItemKeys(tab, hasErrors = true).contains("errors")
            )
        }
        // Apart from the shared "errors" banner, tabs stay isolated.
        for (a in 0..3) {
            for (b in a + 1..3) {
                val overlap = (visibleItemKeys(a, hasErrors = true) - "errors") intersect
                    (visibleItemKeys(b, hasErrors = true) - "errors")
                assertTrue(
                    "tabs $a and $b must be disjoint apart from \"errors\", overlap=$overlap",
                    overlap.isEmpty()
                )
            }
        }
    }

    @Test
    fun visibleItemKeys_noErrorsKeyWithoutErrors() {
        for (tab in 0..3) {
            assertFalse(
                "tab $tab must not include \"errors\" when hasErrors=false",
                visibleItemKeys(tab, hasErrors = false).contains("errors")
            )
        }
    }
}
