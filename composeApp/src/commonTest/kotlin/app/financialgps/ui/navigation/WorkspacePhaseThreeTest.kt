package app.financialgps.ui.navigation

import androidx.compose.ui.input.key.Key
import app.financialgps.data.FinanceSnapshot
import app.financialgps.data.LedgerSelectionEdit
import app.financialgps.data.RuleApplyScope
import app.financialgps.data.historicalRuleMatches
import app.financialgps.data.planLedgerSelection
import app.financialgps.domain.*
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.transactions.LedgerFilterSummary
import app.financialgps.ui.transactions.ledgerCashflow
import app.financialgps.ui.transactions.ledgerFilterSummary
import app.financialgps.ui.transactions.workspaceEntries
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.*

class WorkspacePhaseThreeTest {
    private val zone = TimeZone.UTC
    private val today = LocalDate(2026, 12, 7)
    private val at = today.atStartOfDayIn(zone)
    private val food = Category(11, "Food", CategoryType.EXPENSE, "peach", "fork-knife", false, 0)
    private val others = food.copy(id = 12, name = "Others")
    private val income = food.copy(id = 13, name = "Salary", type = CategoryType.INCOME)
    private val system = food.copy(id = 1, name = "Initial Balance", type = CategoryType.SYSTEM, isSystem = true)

    @Test
    fun liveFiltersReportExactCountsAndCashFlow() {
        val entries = listOf(expense(1, 42_000, food.id, title = "Corner Cafe"),
            LedgerEntry(2, TransactionDetails(TransactionType.INCOME, 150_000, 1, categoryId = income.id, transactionAt = at)),
            LedgerEntry(3, TransactionDetails(TransactionType.TRANSFER, 30_000, 1, 2, transactionAt = at)),
            LedgerEntry(4, TransactionDetails(TransactionType.INCOME, 100_000, 2, categoryId = system.id, transactionAt = at)))
        val data = FinanceScreenData(FinanceSnapshot(emptyList(), listOf(food, others, income, system), entries,
            emptyList(), emptyList()), AppSettings(), today, zone)
        fun summary(filters: HistoryFilters): LedgerFilterSummary {
            val booked = data.workspaceEntries(filters)
            return ledgerFilterSummary(booked, emptyList(), filters.wallet, data.ledgerCashflow(booked, filters.wallet))
        }
        assertEquals(LedgerFilterSummary(4, 150_000, 42_000), summary(HistoryFilters()))
        assertEquals(108_000L, summary(HistoryFilters()).net)
        assertEquals(LedgerFilterSummary(3, 150_000, 72_000), summary(HistoryFilters(wallet = 1)))
        assertEquals(LedgerFilterSummary(1, 0, 42_000), summary(HistoryFilters(keyword = "cafe", category = food.id)))
    }

    @Test
    fun bulkPlansPreserveLinkedFeesAndExactBalances() {
        val purchase = expense(1, 30_000, food.id)
        val transfer = LedgerEntry(2, TransactionDetails(TransactionType.TRANSFER, 50_000, 1, 2, transactionAt = at, adminFee = 2_500))
        val fee = expense(3, 2_500, food.id).copy(parentTransactionId = 2)
        val category = planLedgerSelection(listOf(purchase), emptyList(), LedgerSelectionEdit.Category(others.id))
        assertEquals(others.id, category.replacement.single().details.categoryId)
        assertEquals(30_000L, category.replacement.single().details.amount)
        val move = planLedgerSelection(listOf(purchase, transfer), listOf(fee), LedgerSelectionEdit.Wallet(3))
        assertEquals(listOf(3L, 3L, 3L), move.replacement.map { it.details.accountId })
        assertEquals(2L, move.replacement.last().parentTransactionId)
        assertEquals(200_000L, balanceAfterLedgerChanges(117_500, 1, move.removed, move.replacement))
        assertEquals(17_500L, balanceAfterLedgerChanges(100_000, 3, move.removed, move.replacement))
        val delete = planLedgerSelection(listOf(purchase, transfer), listOf(fee), LedgerSelectionEdit.Delete)
        assertEquals(0L, balanceAfterLedgerChanges(50_000, 2, delete.removed, delete.replacement))
        assertFailsWith<IllegalArgumentException> {
            planLedgerSelection(listOf(transfer), listOf(fee), LedgerSelectionEdit.Wallet(2))
        }
    }

    @Test
    fun previewUsesNormalizedMerchantAndScopesExcludeUnchangedRows() {
        val rows = listOf(expense(1, 20_000, others.id, merchant = "PT Indomaret QRIS 1234"),
            expense(2, 50_000, food.id, title = "Indomaret South"),
            expense(3, 70_000, 15L, title = "Indomaret North"),
            expense(4, 60_000, others.id, title = "Snack at Indomaret"))
        val draft = CategoryRuleDraft("indomaret", food.id, RuleMatchType.STARTS_WITH)
        val categories = listOf(food, others).associateBy { it.id }
        val preview = historicalRuleMatches(draft, rows, categories, TimeZone.UTC) { it == others.id }
        assertEquals(listOf(1L, 2L, 3L), preview.map { it.transaction.id })
        assertEquals(listOf(1L), preview.filter { it.eligible(RuleApplyScope.UNCATEGORIZED) }.map { it.transaction.id })
        assertEquals(listOf(1L, 3L), preview.filter { it.eligible(RuleApplyScope.ALL) }.map { it.transaction.id })
        assertEquals(listOf(1L), historicalRuleMatches(draft.copy(matchType = RuleMatchType.EXACT), rows, categories, TimeZone.UTC) { false }
            .map { it.transaction.id })
    }

    @Test
    fun workspaceKeysRespectEditableFocusAndPreserveBrowserKeys() {
        val dispatcher = KeyboardShortcutDispatcher()
        assertEquals(KeyboardAction.MOVE_DOWN, dispatcher.resolve(Key.DirectionDown, alt = true))
        assertEquals(KeyboardAction.DELETE_ROW, dispatcher.resolve(Key.Backspace))
        assertEquals(KeyboardAction.TOGGLE_ROW, dispatcher.resolve(Key.Spacebar))
        assertNull(dispatcher.resolve(Key.One, alt = true))
        dispatcher.isTextInputFocused = true
        assertNull(dispatcher.resolve(Key.Backspace))
        assertNull(dispatcher.resolve(Key.DirectionDown, alt = true))
        assertNull(dispatcher.resolve(Key.Spacebar))
        assertEquals(KeyboardAction.ESCAPE, dispatcher.resolve(Key.Escape))
    }

    private fun expense(id: Long, amount: Long, category: Long, title: String? = null, merchant: String? = null) =
        LedgerEntry(id, TransactionDetails(TransactionType.EXPENSE, amount, 1, categoryId = category,
            transactionAt = at, title = title, rawMerchant = merchant))
}
