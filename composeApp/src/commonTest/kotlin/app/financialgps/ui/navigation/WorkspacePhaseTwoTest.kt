package app.financialgps.ui.navigation

import app.financialgps.data.FinanceSnapshot
import app.financialgps.data.estimateSpending
import app.financialgps.data.StoredBudget
import app.financialgps.domain.*
import app.financialgps.ui.recurring.RecurringWorkspaceFilter
import app.financialgps.ui.recurring.recurringInspector
import app.financialgps.ui.wallets.orderedWallets
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.*

class WorkspacePhaseTwoTest {
    private val today = LocalDate(2026, 12, 7)
    private val zone = TimeZone.of("Asia/Jakarta")
    private val instant = today.atStartOfDayIn(zone)

    @Test
    fun executiveStripUsesCycleCashflowAndSeparatesAvailableAndExcludedWallets() {
        val accounts = listOf(wallet(1, AccountGroup.CASH, 800_000),
            wallet(2, AccountGroup.E_WALLET, 100_000, excluded = true),
            wallet(3, AccountGroup.SAVINGS, 50_000),
            wallet(4, AccountGroup.CREDIT_CARD, -120_000))
        val expense = Category(11, "Groceries", CategoryType.EXPENSE, "indigo", "tag", false, 0)
        val income = expense.copy(id = 12, type = CategoryType.INCOME, name = "Pay")
        val system = expense.copy(id = 13, type = CategoryType.SYSTEM, name = "Initial Balance", isSystem = true)
        val entries = listOf(
            entry(1, TransactionType.EXPENSE, 25_000L, expense.id),
            entry(2, TransactionType.INCOME, 100_000L, income.id),
            entry(3, TransactionType.INCOME, 15_000L, system.id),
            entry(4, TransactionType.EXPENSE, 99_000L, expense.id, date = today.plusDays(-10)),
        )
        val budget = Budget(expense.id, BudgetSchedule.Repeated(today.plusDays(-6), CycleFrequency.MONTHLY), BudgetTerms(100_000))
        val bill = series()
        val snapshot = FinanceSnapshot(accounts, listOf(expense, income, system), entries,
            listOf(StoredBudget(1, budget, instant, instant)), emptyList(), recurringSeries = listOf(bill),
            recurringOccurrences = listOf(occurrence("due", bill.id, today.plusDays(1), OccurrenceStatus.UPCOMING)))
        val dashboard = FinanceScreenData(snapshot, AppSettings(), today, zone).dashboard
        val kpis = dashboard.executive
        assertEquals(850_000L, kpis.includedBalance)
        assertEquals(100_000L, kpis.excludedBalance)
        assertEquals(1, kpis.excludedCount)
        assertEquals(Cashflow(100_000L, 25_000L), kpis.flow)
        assertEquals(0.2f, kpis.spendingShare)
        val estimate = assertIs<SpendingEstimate.Daily>(snapshot.estimateSpending(
            AppSettings(spendingMethod = SafeToSpendMethod.BUDGET_BASED), today, zone))
        assertEquals(75_000L, estimate.netBudget)
        assertEquals(3_000L, estimate.amountPerDay)
        assertEquals(25, kpis.daysLeft)
        assertEquals(6f / 31, kpis.cycleProgress)
        assertEquals(10_000L, kpis.committedBills)
        assertEquals(listOf("due"), dashboard.workspaceUpcoming.filter { it.kind == UpcomingKind.RECURRING }.map { it.id })
    }

    @Test
    fun emptyCashflowAndNoBudgetProduceAnEmptyComparison() {
        val snapshot = FinanceSnapshot(listOf(wallet(1, AccountGroup.CASH, 50_000)), emptyList(), emptyList(),
            emptyList(), emptyList())
        val kpis = FinanceScreenData(snapshot, AppSettings(), today, zone).dashboard.executive
        assertNull(kpis.spendingShare)
        val available = assertIs<SpendingEstimate.Daily>(snapshot.estimateSpending(AppSettings(), today, zone))
        assertNull(available.netBudget)
        assertEquals(2_000L, available.amountPerDay)
        assertIs<SpendingEstimate.Unavailable>(snapshot.estimateSpending(
            AppSettings(spendingMethod = SafeToSpendMethod.BUDGET_BASED), today, zone))
    }

    @Test
    fun walletSelectionUsesTheRouteIdAndMovesInVisibleGroupOrder() {
        val accounts = listOf(wallet(4, AccountGroup.CREDIT_CARD, -1), wallet(2, AccountGroup.E_WALLET, 1),
            wallet(1, AccountGroup.CASH, 2), wallet(3, AccountGroup.SAVINGS, 3), wallet(5, AccountGroup.BANK, 5))
        val ids = orderedWallets(accounts, creditOnly = false).map(Account::id)
        assertEquals(listOf(1L, 5L, 2L, 3L, 4L), ids)
        assertEquals(2L, workspaceSelectionId(ids, 2L))
        assertEquals(3L, workspaceSelectionId(ids, 2L, 1))
        assertEquals(5L, workspaceSelectionId(ids, 2L, -1))
        assertEquals(1L, workspaceSelectionId(ids, 99L))
        assertEquals(4L, workspaceSelectionId(ids, 4L, 1))
        assertEquals(1L, workspaceSelectionId(ids, 1L, -1))
        val credit = orderedWallets(accounts, creditOnly = true).map(Account::id)
        assertEquals(4L, workspaceSelectionId(credit, 2L))
        assertNull(workspaceSelectionId(emptyList(), 1L))
    }

    @Test
    fun recurringInspectorAdvancesAfterResolutionAndHidesActionsWhenPaused() {
        val plan = series()
        val overdue = occurrence("overdue", plan.id, today.plusDays(-1), OccurrenceStatus.OVERDUE)
        val projected = occurrence("projected", plan.id, today.plusDays(1), OccurrenceStatus.UPCOMING)
        val missed = occurrence("missed", plan.id, today.plusDays(-10), OccurrenceStatus.MISSED)
        val skipped = occurrence("skipped", plan.id, today.plusDays(-8), OccurrenceStatus.SKIPPED)
        val unrelated = occurrence("other", "other-series", today.plusDays(-2), OccurrenceStatus.DUE_TODAY)
        val occurrences = listOf(projected, skipped, unrelated, overdue, missed)
        val active = recurringInspector(plan, occurrences)
        assertEquals(RecurringWorkspaceFilter.BILLS, RecurringWorkspaceFilter.forSeries(plan))
        assertEquals(listOf(overdue, projected), active.schedule)
        assertEquals(listOf(missed, skipped), active.history)
        assertEquals(overdue, active.next?.occurrence)

        val paid = overdue.copy(status = OccurrenceStatus.PAID, actual = overdue.expected, transactionId = 88L)
        val resolved = occurrences.map { if (it.id == overdue.id) paid else it }
        assertEquals(projected, recurringInspector(plan, resolved).next?.occurrence)

        val paused = plan.copy(status = RecurringStatus.PAUSED)
        val pausedInspector = recurringInspector(paused, resolved)
        assertEquals(RecurringWorkspaceFilter.INACTIVE, RecurringWorkspaceFilter.forSeries(paused))
        assertNull(pausedInspector.next)
        assertTrue(pausedInspector.schedule.isEmpty())
        assertEquals(listOf(missed, skipped, paid), pausedInspector.history)
        assertEquals(RecurringWorkspaceFilter.SUGGESTIONS, RecurringWorkspaceFilter.forSeries(plan.copy(status = RecurringStatus.SUGGESTED)))
        assertEquals(projected, recurringInspector(paused.copy(status = RecurringStatus.ACTIVE), resolved).next?.occurrence)
    }

    private fun wallet(id: Long, group: AccountGroup, balance: Long, excluded: Boolean = false): Account =
        Account(id, AccountDetails("Wallet $id", group, isExcluded = excluded), balance, id, instant)

    private fun entry(id: Long, type: TransactionType, amount: Long, category: Long, date: LocalDate = today) =
        LedgerEntry(id, TransactionDetails(type, amount, 1, categoryId = category, transactionAt = date.atStartOfDayIn(zone)))

    private fun series() = RecurringSeries("bill", "Streaming", null, TransactionType.EXPENSE, 10_000, 1, 11,
        RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 8), today.plusDays(1))

    private fun occurrence(id: String, series: String, date: LocalDate, status: OccurrenceStatus) =
        RecurringOccurrence(id, series, date, 10_000, status)
}
