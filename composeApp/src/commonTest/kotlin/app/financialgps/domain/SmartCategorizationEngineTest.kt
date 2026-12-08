package app.financialgps.domain

import app.financialgps.data.confirmationCount
import app.financialgps.data.learningKeyword
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SmartCategorizationEngineTest {
    private val groceries = Category(1, "Groceries", CategoryType.EXPENSE, "emerald", "shopping-cart", false, 0)
    private val food = Category(2, "Meals out", CategoryType.EXPENSE, "peach", "fork-knife", false, 1)
    private val work = Category(3, "Work expenses", CategoryType.EXPENSE, "sapphire", "briefcase", false, 2)

    @Test
    fun userRulesWinAndRemovingAnOverrideRestoresTheLearnedCategory() {
        val input = scan("Indomaret")
        val saved = learned("indomaret", food.id, 20, 200)
        val manual = rule("my-rule", "indomaret", work.id)
        val categories = listOf(groceries, food, work)
        val ordered = SmartCategorizationEngine.evaluate(input, categories, listOf(manual), listOf(saved))
        assertEquals(CategorySuggestion(work.id, CategorySuggestionSource.USER_RULE), ordered.primarySuggestion)
        assertEquals(listOf(food.id, groceries.id), ordered.alternativeSuggestions.map { it.categoryId })
        assertEquals(food.id, SmartCategorizationEngine.evaluate(input, categories, learnedRules = listOf(saved)).primarySuggestion?.categoryId)
        assertEquals(groceries.id, SmartCategorizationEngine.evaluate(input, categories).primarySuggestion?.categoryId)
    }

    @Test
    fun exactAndSpecificRulesWinAndAmountBoundsIncludeBothEndpoints() {
        val categories = listOf(groceries, food, work)
        val generic = rule("generic", "indomaret", food.id)
        val exact = rule("exact", "indomaret", groceries.id, RuleMatchType.EXACT)
        val constrained = rule("constrained", "indomaret", work.id, RuleMatchType.EXACT, walletId = 8,
            min = 100_000, max = Long.MAX_VALUE)
        val rules = listOf(generic, exact, constrained)
        fun matched(wallet: Long?, amount: Long?) = SmartCategorizationEngine.evaluate(
            scan("Indomaret").copy(walletId = wallet, amount = amount), categories, rules,
        ).primarySuggestion?.categoryId
        assertEquals(work.id, matched(8, 100_000))
        assertEquals(work.id, matched(8, Long.MAX_VALUE))
        assertEquals(groceries.id, matched(8, 99_999))
        assertEquals(groceries.id, matched(8, null))
        assertEquals(groceries.id, matched(9, 100_000))
        assertEquals(groceries.id, matched(null, 100_000))
        assertEquals(food.id, SmartCategorizationEngine.evaluate(
            scan("Indomaret"), categories, listOf(generic, exact.copy(draft = exact.draft.copy(enabled = false))),
        ).primarySuggestion?.categoryId)
        val newerExact = rule("newer-exact", "indomaret", food.id, RuleMatchType.EXACT).copy(updatedAt = 1)
        assertEquals(food.id, SmartCategorizationEngine.evaluate(
            scan("Indomaret"), categories, listOf(exact, newerExact),
        ).primarySuggestion?.categoryId)
    }

    @Test
    fun learnedExactMatchesBeatPopularSubstringsAndRecencyBreaksTies() {
        val cats = listOf(groceries, food, work)
        val exact = learned("indomaret kemang", food.id, 1, 10)
        val substring = learned("indomaret", work.id, 20, 200)
        val recent = learned("kemang", groceries.id, 20, 300)
        val result = SmartCategorizationEngine.evaluate(scan("Indomaret Kemang"), cats,
            learnedRules = listOf(substring, exact, recent))
        assertEquals(food.id, result.primarySuggestion?.categoryId)
        assertEquals(listOf(groceries.id, work.id), result.alternativeSuggestions.map { it.categoryId })
    }

    @Test
    fun normalizesMerchantNoiseAndFiltersGenericOrShortManualNotes() {
        assertEquals("warung makan bu siti", SmartCategorizationEngine.normalizeKeyword(" PT.  WARUNG  MAKAN BU SITI ID10293 001 "))
        assertEquals("sumber alfaria trijaya", SmartCategorizationEngine.normalizeKeyword("PT SUMBER ALFARIA TRIJAYA TBK QRIS"))
        assertEquals("apotek k-24", SmartCategorizationEngine.normalizeKeyword("Apotek K-24"))
        for (generic in listOf("Bayar", "Makan!", "Bayar makan", "PAY", "   12345  ", "KAI", "beli")) {
            assertNull(SmartCategorizationEngine.keyword(scan(null).copy(note = generic)))
        }
        assertEquals("warung bu siti", SmartCategorizationEngine.keyword(scan("Warung Bu Siti 011").copy(note = "Beli minum")))
        assertEquals("makan siang", SmartCategorizationEngine.keyword(scan(null).copy(note = "  Makan  siang  ")))
        assertEquals(1L, confirmationCount(LearnedRuleSource.OCR, current = null) { error("OCR has no staging threshold") })
        assertEquals(1L, confirmationCount(LearnedRuleSource.MANUAL, current = null) { 0L })
        assertEquals(2L, confirmationCount(LearnedRuleSource.MANUAL, current = null) { 1L })
    }

    @Test
    fun aForgottenKeywordCannotBeRelearnedFromAReceiptOrManualNote() {
        val forgotten = setOf("indomaret")
        assertNull(learningKeyword(scan("PT INDOMARET ID10293"), forgotten::contains))
        assertNull(learningKeyword(scan(null).copy(note = " Indomaret "), forgotten::contains))
        assertEquals("indomaret kemang", learningKeyword(scan("Indomaret Kemang 004"), forgotten::contains))
    }

    @Test
    fun resolvesIndonesianArchetypesByIconOrAliasAndOffersOnlyHighConfidenceMissingCategories() {
        val renamedFuel = groceries.copy(id = 8, name = "Road trips", iconKey = "gas-pump")
        val healthAlias = food.copy(id = 9, name = "Kesehatan", iconKey = "hand-heart")
        val billsAlias = work.copy(id = 10, name = "Tagihan", iconKey = "house")
        val categories = listOf(groceries, renamedFuel, healthAlias, billsAlias)
        for ((merchant, id) in listOf("Pertamina" to 8L, "Apotek K-24" to 9L, "PLN" to 10L, "Indomaret" to 1L)) {
            assertEquals(id, SmartCategorizationEngine.evaluate(scan(merchant), categories).primarySuggestion?.categoryId)
        }

        assertEquals(MissingCategorySuggestion("Fuel", "gas-pump", "amber"),
            SmartCategorizationEngine.evaluate(scan("SPBU Pertamina"), listOf(groceries)).missingCategorySuggestion)
        assertEquals("Transport", SmartCategorizationEngine.evaluate(scan("KAI"), emptyList()).missingCategorySuggestion?.name)
        assertNull(SmartCategorizationEngine.evaluate(scan("Indomaret"), emptyList()).missingCategorySuggestion)
        assertNull(SmartCategorizationEngine.evaluate(scan("GRABFOOD"), emptyList()).missingCategorySuggestion)
        assertNull(SmartCategorizationEngine.evaluate(scan("TRIANGULAR"), emptyList()).missingCategorySuggestion)
    }

    @Test
    fun rulesCannotSuggestSystemOrWrongTypeCategories() {
        val salary = work.copy(id = 4, type = CategoryType.INCOME)
        val protected = food.copy(isSystem = true)
        val categories = listOf(groceries, protected, salary)
        val rules = listOf(rule("salary", "indomaret", salary.id), rule("protected", "indomaret", protected.id))
        assertEquals(groceries.id, SmartCategorizationEngine.evaluate(scan("Indomaret"), categories, rules).primarySuggestion?.categoryId)
        assertEquals(salary.id, SmartCategorizationEngine.evaluate(
            scan("Indomaret").copy(type = TransactionType.INCOME), categories, rules,
        ).primarySuggestion?.categoryId)
        assertEquals(CategorizationResult(), SmartCategorizationEngine.evaluate(
            scan("Indomaret").copy(type = TransactionType.TRANSFER), categories, rules,
        ))
    }

    private fun scan(merchant: String?) = CategorizationInput(TransactionType.EXPENSE, merchant, null, 1, 50_000)

    private fun learned(key: String, id: Long, count: Long, at: Long) =
        LearnedCategoryRule(key, key, key, id, LearnedRuleSource.OCR, count, at)

    private fun rule(
        id: String, key: String, category: Long, match: RuleMatchType = RuleMatchType.CONTAINS,
        walletId: Long? = null, min: Long? = null, max: Long? = null,
    ) = UserCategoryRule(id, CategoryRuleDraft(key, category, match, walletId, min, max), key)
}
