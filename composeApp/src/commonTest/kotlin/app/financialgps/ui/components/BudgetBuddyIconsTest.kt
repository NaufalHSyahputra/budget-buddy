package app.financialgps.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BudgetBuddyIconsTest {
    @Test
    fun all54VectorsBuildAndLegacyKeysStillResolve() {
        val icons = BudgetBuddyIcons.all
        assertEquals(54, icons.map { it.key }.toSet().size)
        assertEquals(listOf(18, 20, 16), IconCollection.entries.map { BudgetBuddyIcons.search(it, "").size })
        assertTrue(icons.all { it.vector.name == it.key })
        for (key in listOf("money", "credit-card", "buildings", "phone", "ph-piggy-bank", "ph-trend-up",
            "ph-compass", "ph-shield-check", "ph-coins")) {
            assertNotNull(BudgetBuddyIcons.resolve(key), key)
        }
        assertEquals("home_house", BudgetBuddyIcons.search(IconCollection.SAVINGS, "rumah").single().key)
        assertEquals("gold_bars", BudgetBuddyIcons.search(null, "emas").single().key)
    }
}
