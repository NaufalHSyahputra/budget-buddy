package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.*

class FinanceWorkspaceTest {
    @Test
    fun inlineLimitChangesOnlyTheCurrentPeriodAndCopyUsesPreviousTerms() {
        val january = LocalDate(2026, 1, 1)
        val february = LocalDate(2026, 2, 1)
        val march = LocalDate(2026, 3, 1)
        val asOf = LocalDate(2026, 2, 10)
        val schedule = BudgetSchedule.Repeated(january, CycleFrequency.MONTHLY)
        val januaryTerms = BudgetTerms(300_000, rolloverEnabled = true)
        val budget = Budget(1, schedule, januaryTerms,
            listOf(BudgetRevision(february, BudgetTerms(450_000)), BudgetRevision(march, BudgetTerms(550_000))))
        val inline = BudgetEngine.setCurrentTerms(budget, BudgetTerms(500_000), asOf)
        assertEquals(januaryTerms, inline.termsOn(january))
        assertEquals(500_000L, inline.termsOn(asOf).baseLimit)
        assertEquals(550_000L, inline.termsOn(march).baseLimit)
        val cycle = DateRange(february, LocalDate(2026, 2, 28))
        val copied = BudgetEngine.copyPreviousCycleTerms(inline, cycle, asOf)
        assertEquals(januaryTerms, copied.termsOn(asOf))
        assertEquals(inline.termsOn(march), copied.termsOn(march))
        assertEquals(copied, BudgetEngine.copyPreviousCycleTerms(copied, cycle, asOf))
        val newBudget = budget.copy(schedule = schedule.copy(start = february, anchorDate = february), revisions = emptyList())
        assertEquals(newBudget, BudgetEngine.copyPreviousCycleTerms(newBudget, cycle, asOf))
        val oneTime = Budget(2, BudgetSchedule.OneTime(DateRange(january, LocalDate(2026, 1, 31))), BudgetTerms(90_000))
        assertEquals(oneTime, BudgetEngine.copyPreviousCycleTerms(oneTime, cycle, asOf))
    }

    @Test
    fun categoryBreakdownUsesScopedCountShareAndCycleDelta() {
        val rule = PaydayRule(1)
        val today = LocalDate(2026, 12, 7)
        val period = ReportWindow().resolve(today, rule)
        val groceries = Category(10L, "Groceries", CategoryType.EXPENSE, "emerald", "shopping-cart", false, 0L)
        val transport = groceries.copy(id = 11L, name = "Transport")
        val salary = groceries.copy(id = 12L, name = "Pay", type = CategoryType.INCOME)
        val zone = TimeZone.UTC
        fun entry(id: Long, category: Category, date: LocalDate, value: Long, wallet: Long = 1L) = LedgerEntry(
            id, TransactionDetails(TransactionType.valueOf(category.type.name), value, wallet,
                categoryId = category.id, transactionAt = date.atStartOfDayIn(zone)),
        )
        val entries = listOf(
            entry(1L, groceries, today, 30_000), entry(2L, groceries, today, 45_000),
            entry(3L, transport, today, 25_000), entry(4L, groceries, period.previous.start, 50_000),
            entry(5L, salary, today, 500_000), entry(6L, groceries, today, 100_000, 2L),
            entry(7L, salary, period.previous.start, 400_000),
        )
        val cats = listOf(groceries, transport, salary).associateBy { it.id }
        val report = workspaceReport(period, rule, zone, entries, cats, 1L, TransactionType.EXPENSE)
        assertEquals(WorkspaceCategoryTotal(groceries, 2, 75_000L, 75, 50_000L), report.categories.first())
        assertEquals(25_000L, report.categories.first().delta)
        assertEquals(25L, report.categories.last().share)
        assertEquals(6, report.cycles.size)
        assertEquals(Cashflow(500_000L, 100_000L), report.cycles.last().totals)
        assertEquals(listOf(WorkspaceWalletSpend(1L, 100_000L)), report.wallets)
        val income = workspaceReport(period, rule, zone, entries, cats, 1L, TransactionType.INCOME).categories.single()
        assertEquals(100L, income.share)
        assertEquals(100_000L, income.delta)
    }

    @Test
    fun debtWorkspaceSeparatesOpenReceivablesPayablesAndSettlementHistory() {
        val date = LocalDate(2026, 12, 7)
        val at = date.atStartOfDayIn(TimeZone.UTC)
        fun debt(id: String, direction: DebtDirection, state: DebtStatus, name: String) = DebtRecord(
            id, direction, name, name.lowercase(), 100L, if (state == DebtStatus.SETTLED) 100L else 20L,
            state, 1L, null, null, date, "Shared groceries", at, at,
        )
        val incoming = debt("in", DebtDirection.LEND, DebtStatus.PARTIAL, "Dina")
        val outgoing = debt("out", DebtDirection.BORROW, DebtStatus.OPEN, "Indra")
        val settled = debt("closed", DebtDirection.LEND, DebtStatus.SETTLED, "Dina")
        val input = listOf(incoming, outgoing, settled)
        assertEquals(DebtWorkspaceLedger(listOf(incoming), listOf(outgoing)), splitDebtLedger(input))
        assertEquals(listOf(settled), splitDebtLedger(input, settled = true).receivables)
        assertTrue(splitDebtLedger(input, keyword = "DINA").payables.isEmpty())
        assertEquals(listOf(outgoing), splitDebtLedger(input, keyword = "groceries").payables)
    }
}
