package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpendingPaceCalculatorTest {
    private val spending = category(1, "Food & Drinks")
    private val income = category(2, "Salary", CategoryType.INCOME)
    private val period = dates("2024-03-01", "2024-03-05")
    private val ledger = listOf(
        entry(1, income, 500_000, "2024-03-01", TransactionType.INCOME),
        entry(2, spending, 40_000, "2024-03-01"),
        entry(3, spending, 60_000, "2024-03-02"),
        entry(4, spending, 100_000, "2024-03-05"),
        entry(5, spending, 25_000, "2024-03-02", wallet = 2),
        entry(6, null, 5_000, "2024-03-02", TransactionType.TRANSFER, to = 2),
    )

    @Test
    fun usesIncomeWhenNoCategoryBudgetsAndProjectsFromElapsedDaysOnly() {
        val pace = calculate(wallet = 1)
        assertEquals(500_000L, pace.baseline)
        assertEquals(listOf(0L, 125_000L, 250_000L, 375_000L, 500_000L), pace.points.map { it.target })
        assertEquals(listOf(40_000L, 100_000L, null, null, null), pace.points.map { it.actual })
        assertEquals(250_000L, pace.projected)
        assertEquals(250_000L, pace.projectedRemaining)
    }

    @Test
    fun budgetCeilingTakesPrecedenceAndShowsProjectedOverspend() {
        val active = Budget(spending.id, BudgetSchedule.OneTime(period), BudgetTerms(200_000))
        val expired = Budget(income.id, BudgetSchedule.OneTime(dates("2024-02-01", "2024-02-15")), BudgetTerms(2_000_000))
        val pace = calculate(listOf(active, expired))
        assertEquals(200_000L, pace.baseline)
        assertEquals(312_500L, pace.projected)
        assertEquals(-112_500L, pace.projectedRemaining)
        assertEquals(225_000L, calculate(listOf(active), today = LocalDate(2024, 3, 10)).projected)
        assertNull(calculate(listOf(active), today = LocalDate(2024, 2, 29)).projected)
    }

    @Test
    fun countsRepeatedBudgetPeriodsOnceAndOnlyCarriesInOpeningRollover() {
        val daily = Budget(spending.id,
            BudgetSchedule.Repeated(LocalDate(2024, 2, 28), CycleFrequency.DAILY),
            BudgetTerms(100_000, rolloverEnabled = true))
        assertEquals(700_000L, calculate(listOf(daily)).baseline)
    }

    @Test
    fun integerProjectionKeepsLongPrecision() {
        val exact = 9_007_199_254_740_993L
        assertEquals(exact, scaleReportAmount(exact, 30, 30))
        assertEquals(Long.MAX_VALUE / 2, scaleReportAmount(Long.MAX_VALUE, 1, 2))
        assertEquals(100L, reportPercent(Long.MAX_VALUE.toULong(), Long.MAX_VALUE.toULong()))
        assertEquals(0, compareReportProducts(Long.MAX_VALUE, 1000, Long.MAX_VALUE, 1000))
        assertEquals(1, compareReportProducts(Long.MAX_VALUE, 1000, Long.MAX_VALUE - 1, 1000))
    }

    private fun calculate(budgets: List<Budget> = emptyList(), wallet: Long? = null, today: LocalDate = LocalDate(2024, 3, 2)) =
        SpendingPaceCalculator.calculate(period, today, TimeZone.UTC, ledger, listOf(spending, income), budgets, wallet)
}
