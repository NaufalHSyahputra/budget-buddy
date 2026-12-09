package app.financialgps.domain

import app.financialgps.data.RuleApplyScope
import app.financialgps.ui.rules.ruleRequestFromTransaction
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.*
import kotlin.time.Instant

class TransactionRulesTest {
    private val office = Category(5L, "Jajan Kantor", CategoryType.EXPENSE, "peach", "coffee", false, 0)
    private val other = office.copy(id = 6L, name = "Other")
    private val categories = listOf(office, other).associateBy(Category::id)
    private val jakarta = TimeZone.of("Asia/Jakarta")
    private val start = LocalDate(2026, 12, 1)

    @Test
    fun scheduleChecksLocalWeekdayOvernightAndExpenseGuard() {
        val schedule = RuleCondition.ScheduleCondition(setOf(1, 2, 3, 4, 5), 480, 1020)
        val draft = advanced(schedule, RuleAction.SetCategory(office.id)).withScheduleSafeguard(categories)
        assertTrue(draft.conditions!!.conditions.contains(RuleCondition.TransactionTypeCondition(setOf(TransactionType.EXPENSE))))
        assertTrue(draft.matchesRule(input("2026-12-08T01:00:00Z"), jakarta, categories))
        assertFalse(draft.matchesRule(input("2026-12-12T03:00:00Z"), jakarta, categories))
        assertFalse(draft.matchesRule(input("2026-12-08T10:01:00Z"), jakarta, categories))
        assertFalse(draft.matchesRule(input("2026-12-08T03:00:00Z").copy(type = TransactionType.INCOME), jakarta, categories))

        val any = draft.copy(conditions = draft.conditions.copy(matchMode = MatchMode.ANY))
        assertFalse(any.matchesRule(input("2026-12-12T03:00:00Z"), jakarta, categories))
        val overnight = advanced(RuleCondition.ScheduleCondition(emptySet(), 1320, 180), RuleAction.SetCategory(office.id))
        assertTrue(overnight.matchesRule(input("2026-12-08T15:00:00Z"), jakarta, categories))
        assertTrue(overnight.matchesRule(input("2026-12-08T20:00:00Z"), jakarta, categories))
        assertFalse(overnight.matchesRule(input("2026-12-08T20:01:00Z"), jakarta, categories))
    }

    @Test
    fun allAnyRegexAndExactAmounts() {
        val text = RuleCondition.TextCondition(TextTarget.NOTE, TextOperator.REGEX, "^kOPi")
        val amount = RuleCondition.AmountCondition(AmountOperator.BETWEEN, 9_007_199_254_740_993, 9_007_199_254_740_995)
        val source = input().copy(note = "Kopi sore", amount = 9_007_199_254_740_992)
        assertFalse(RuleConditionGroup(MatchMode.ALL, listOf(text, amount)).matches(source, jakarta))
        assertTrue(RuleConditionGroup(MatchMode.ANY, listOf(text, amount)).matches(source, jakarta))
        assertTrue(RuleConditionGroup(MatchMode.ALL, listOf(text, amount)).matches(source.copy(amount = 9_007_199_254_740_993), jakarta))
        assertFalse(RuleConditionGroup(MatchMode.ALL, listOf(text.copy(value = "["))).matches(source, jakarta))
        val wallet = RuleCondition.WalletCondition(setOf(17))
        assertTrue(RuleConditionGroup(MatchMode.ALL, listOf(wallet)).matches(
            source.copy(type = TransactionType.TRANSFER, toWalletId = 17), jakarta))
    }

    @Test
    fun orderedActionsAndFallthroughPreserveCashAndSkipBudget() {
        val first = advanced(RuleCondition.TextCondition(TextTarget.NOTE, TextOperator.CONTAINS, "kopi"),
            RuleAction.RenameTitle("Coffee at work"), RuleAction.SetOrAppendNote("Snack", NoteActionMode.APPEND))
        val second = advanced(RuleCondition.TextCondition(TextTarget.TITLE, TextOperator.EXACT, "coffee at work"),
            RuleAction.SetCategory(office.id), RuleAction.SetOrAppendNote("SNACK", NoteActionMode.APPEND), RuleAction.ExcludeFromBudget())
        val input = input().copy(note = "Kopi near office")
        val previous = RuleOutcome(null, input.note, other.id, false)
        val rules = listOf(UserCategoryRule("second", second, "", priority = 1), UserCategoryRule("first", first, "", priority = 0))
        assertEquals(other.id, SmartCategorizationEngine.applyRules(input, previous, categories, rules, jakarta).categoryId)
        val complete = SmartCategorizationEngine.applyRules(input, previous, categories,
            rules.map { if (it.id == "first") it.copy(draft = first.copy(stopProcessing = false)) else it }, jakarta)
        assertEquals("Kopi near office · Snack", complete.note)
        assertEquals("Coffee at work", complete.title)
        assertEquals(office.id, complete.categoryId)
        assertTrue(complete.excludeFromBudget)
        val expense = complete.applyTo(TransactionDetails(TransactionType.EXPENSE, 28_000L, 1,
            categoryId = other.id, note = input.note, transactionAt = input.transactionAt!!))
        assertEquals(-28_000L, expense.effectOn(1))
        val budget = Budget(office.id, BudgetSchedule.OneTime(DateRange(start, LocalDate(2026, 12, 31))), BudgetTerms(125_000))
        assertEquals(0L, BudgetEngine.calculate(budget, LocalDate(2026, 12, 8), jakarta, listOf(LedgerEntry(1, expense))).spentAmount)
        assertFalse(ReportsAnalyticsEngine.includesBudgetExpense(LedgerEntry(1, expense), office))
        assertTrue(ReportsAnalyticsEngine.includes(LedgerEntry(1, expense), office))
    }

    @Test
    fun normalizationMergesPaymentChannelsAndDateSuffixes() {
        listOf("QRIS Kopi Kenangan 08/12", "QRIS - PT. Kopi Kenangan 09/12/2026 12:32",
            "Pembayaran CV Kopi Kenangan 2026-12-08 Ref 483904", "Transfer ke Kopi Kenangan 12:30:55",
            "TRF Kopi Kenangan RRN B122233", "Topup Kopi Kenangan 1011092", "Top Up Kopi Kenangan").forEach {
            assertEquals("kopi kenangan", SmartCategorizationEngine.normalizeKeyword(it), it)
        }
    }

    @Test
    fun similarTransactionPromptUsesTheNormalizedMerchantAcrossWallets() {
        val seed = TransactionDetails(TransactionType.EXPENSE, 28_000L, 1L, categoryId = office.id,
            transactionAt = input().transactionAt!!, rawMerchant = "QRIS Kopi Kenangan 08/12", title = "Coffee break")
        val candidate = input().copy(walletId = 2L, rawMerchant = "QRIS Kopi Kenangan 09/12")
        val similarDraft = checkNotNull(ruleRequestFromTransaction(seed, RuleApplyScope.ALL).draft)
        assertTrue(similarDraft.matchesRule(candidate, jakarta, categories))
        val ordinaryDraft = checkNotNull(ruleRequestFromTransaction(seed).draft)
        assertFalse(ordinaryDraft.matchesRule(candidate, jakarta, categories))
    }

    private fun input(at: String = "2026-12-08T03:00:00Z") =
        CategorizationInput(TransactionType.EXPENSE, null, null, 1, 28_000L, transactionAt = Instant.parse(at))

    private fun advanced(condition: RuleCondition, vararg actions: RuleAction) =
        CategoryRuleDraft("", 0, conditions = RuleConditionGroup(MatchMode.ALL, listOf(condition)), actions = actions.toList())
}
