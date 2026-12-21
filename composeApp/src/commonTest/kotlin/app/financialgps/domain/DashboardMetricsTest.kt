package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DashboardMetricsTest {
    private val today = LocalDate(2026, 12, 6)
    private val zone = TimeZone.of("Asia/Jakarta")
    private val now = today.atStartOfDayIn(zone)

    @Test
    fun creditMathUsesOnlyUnpaidBalancesAndKeepsDeficitsSigned() {
        val accounts = listOf(
            wallet(1, AccountGroup.BANK, 100_001),
            wallet(2, AccountGroup.CASH, 20_000),
            wallet(3, AccountGroup.E_WALLET, 9_000, excluded = true),
            wallet(4, AccountGroup.SAVINGS, 7_000_000),
            wallet(5, AccountGroup.CREDIT_CARD, -135_000),
            wallet(6, AccountGroup.CREDIT_CARD, 45_000),
            wallet(7, AccountGroup.CREDIT_CARD, -12_500),
        )
        val cash = AccountCashflowEngine.totalLiquidBalance(DashboardMetrics.liquidWallets(accounts))
        assertEquals(120_001L, cash)
        val credit = DashboardMetrics.credit(accounts, cash)
        assertEquals(listOf(5L, 6L, 7L), credit.accounts.map { it.id })
        assertEquals(147_500L, credit.totalOwed)
        assertEquals(-27_499L, credit.cashAfterBills)
        assertEquals(1L, DashboardMetrics.credit(accounts, 147_501).cashAfterBills)
    }

    @Test
    fun upcomingMergesOverdueAndNextThirtyDaysEvenWhenInvestmentManagementIsHidden() {
        val credit = wallet(1, AccountGroup.CREDIT_CARD, -25_000, due = 30)
        val bill = LedgerEntry(8, TransactionDetails(TransactionType.EXPENSE, 25_000, credit.id, categoryId = 4,
            transactionAt = LocalDate(2026, 11, 2).atStartOfDayIn(zone)))
        val loans = listOf(
            debt("overdue", today.plusDays(-14)),
            debt("today", today, DebtDirection.LEND),
            debt("last-day", today.plusDays(30)),
            debt("too-late", today.plusDays(31)),
            debt("paid", today.plusDays(4)).copy(status = DebtStatus.SETTLED),
            debt("no-date", null),
        )
        val deposit = SavingsAsset("deposit", AssetDetails("Blu Deposit", AssetType.TIME_DEPOSIT,
            today.plusDays(-20), annualRate = 5.0, maturity = today.plusDays(5)), 300_000, null, true)
        val book = AssetBook(holdings = listOf(deposit, deposit.copy(id = "closed", active = false)), flags = mapOf(FeatureFlag.INVESTMENTS to true))

        val shown = DashboardMetrics.upcoming(listOf(credit), listOf(bill), loans, book, today, zone)
        assertEquals(listOf("overdue", "1:2026-11-05", "today", "deposit", "last-day"), shown.map { it.id })
        assertEquals(listOf(UpcomingKind.BORROW, UpcomingKind.CREDIT, UpcomingKind.LEND, UpcomingKind.DEPOSIT, UpcomingKind.BORROW),
            shown.map { it.kind })
        assertEquals(25_000L, shown[1].amount)
        assertEquals(8_000L, shown.last().amount)
        assertEquals(shown,
            DashboardMetrics.upcoming(listOf(credit), listOf(bill), loans, book.copy(flags = emptyMap()), today, zone))
    }

    @Test
    fun reviewUsesCurrentCycleAndIgnoresReviewedOrNonEditableEntries() {
        val others = Category(4, " OTHERS ", CategoryType.EXPENSE, "indigo", "tag", false, 0)
        val uncategorized = others.copy(id = 5, name = "Uncategorized")
        val cats = listOf(others, uncategorized, others.copy(id = 6, isSystem = true)).associateBy { it.id }
        fun expense(id: Long, category: Long = 4, day: LocalDate = today) = LedgerEntry(id,
            TransactionDetails(TransactionType.EXPENSE, 30_000L + id, 1, categoryId = category, transactionAt = day.atStartOfDayIn(zone)))
        val ledger = listOf(
            expense(1), expense(2, 5), expense(3, 6), expense(4, day = today.plusDays(-2)),
            expense(5), expense(6).copy(parentTransactionId = 25), expense(7).copy(debtRole = DebtEntryRole.WRITE_OFF_EXPENSE),
        )
        val range = DateRange(today.plusDays(-1), today.plusDays(3)).inTimeZone(zone)
        assertEquals(DashboardReview(2, 60_003, false), DashboardMetrics.review(ledger, cats, setOf(5), range))
        assertEquals(DashboardReview(1, 30_001, true), DashboardMetrics.review(ledger, cats, setOf(2, 5), range))
        assertEquals(0, DashboardMetrics.review(ledger, cats, setOf(1, 2, 5), range).count)
    }

    @Test
    fun conditionalVisibilityRespectsDataAndPreferenceIndependently() {
        val alwaysShown = setOf(DashboardWidget.MY_WALLETS, DashboardWidget.CATEGORY_BUDGETS, DashboardWidget.RECORDED_SPENDING)
        for (widget in DashboardWidget.entries) {
            val enabled = DashboardWidgetConfig(widget, true)
            assertEquals(widget in alwaysShown, DashboardMetrics.visible(enabled, 0, 0, 0, 0, false), widget.name)
            assertTrue(DashboardMetrics.visible(enabled, 1, 1, 1, 1, true, pendingStagingCount = 1), widget.name)
            assertFalse(DashboardMetrics.visible(enabled.copy(isEnabled = false), 1, 1, 1, 1, true, pendingStagingCount = 1), widget.name)
        }
    }

    @Test
    fun savingsRateUsesExactIntegerMathAndDebtPeopleAreGrouped() {
        assertNull(DashboardMetrics.savingsRate(Cashflow(0, 1)))
        assertEquals(0L, DashboardMetrics.savingsRate(Cashflow(2, 3)))
        assertEquals(28L, DashboardMetrics.savingsRate(Cashflow(100_000L, 72_000L)))
        assertEquals(99L, DashboardMetrics.savingsRate(Cashflow(Long.MAX_VALUE, 1)))
        val first = debt("a", today)
        val rows = listOf(first, debt("b", today).copy(normalized = first.normalized), debt("c", null, DebtDirection.LEND))
        assertEquals(DashboardDebtPosition(16_000, 1), DashboardMetrics.debtPosition(rows, DebtDirection.BORROW))
    }

    private fun wallet(id: Long, group: AccountGroup, balance: Long, due: Int? = null, excluded: Boolean = false) = Account(
        id, AccountDetails("Wallet $id", group, isExcluded = excluded,
            statementDay = due?.let { 5 }, dueDay = due, reminderEnabled = false), balance, id, now,
    )

    private fun debt(id: String, date: LocalDate?, direction: DebtDirection = DebtDirection.BORROW) =
        DebtRecord(id, direction, id, id, 10_000, 2_000, DebtStatus.PARTIAL, 1, null, null, date, null, now, now)
}
