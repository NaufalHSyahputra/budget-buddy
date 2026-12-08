package app.financialgps.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class ReceiptCategorizationTest {
    private val groceries = Category(1, "Groceries", CategoryType.EXPENSE, "teal", "shopping-cart", false, 0)
    private val petCare = groceries.copy(id = 2, name = "Pet Care", iconKey = "paw-print")
    private val transport = groceries.copy(id = 3, name = "Transport", iconKey = "moped")
    private val food = groceries.copy(id = 4, name = "Food & Drinks", iconKey = "fork-knife")
    private val categories = listOf(groceries, petCare, transport, food)
    private val rules = listOf(rule("whiskas", 2), rule("pertamina", 3), rule("qris", 4),
        rule("indomaret", 1), rule("patungan", 4))

    @Test
    fun titleBeatsChannelAndExplicitNoteIsUsedWhenTitleHasNoMatch() {
        assertEquals(3L, selected("Pertamina", "Pembayaran QRIS"))
        assertEquals(4L, selected("Unknown shop", "Patungan makan siang"))
        assertEquals(4L, selected("Unknown shop", "Pembayaran QRIS"))
    }

    @Test
    fun retailItemsBeatMerchantThenFallsBackToMerchant() {
        assertEquals(2L, selected("Indomaret", "Whiskas, Aqua 600ml", true))
        assertEquals(1L, selected("Indomaret", "Aqua 600ml", true))
        assertEquals(1L, selected("Indomaret", "Whiskas"))
    }

    private fun selected(title: String, note: String, retail: Boolean = false) =
        SmartCategorizationEngine.evaluate(CategorizationInput(TransactionType.EXPENSE, title, note, 1, 5000,
            title = title, reviewedReceipt = true, retailItems = retail), categories, rules).primarySuggestion?.categoryId

    private fun rule(word: String, category: Long) = UserCategoryRule(word, CategoryRuleDraft(word, category), word)
}
