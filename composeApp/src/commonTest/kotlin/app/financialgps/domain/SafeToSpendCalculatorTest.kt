package app.financialgps.domain

import app.financialgps.AppInfo
import kotlinx.datetime.LocalDate
import kotlin.test.*

class SafeToSpendCalculatorTest {
    private val today = LocalDate(2026, 12, 11)
    private val payday = LocalDate(2026, 12, 16)
    private val period = DateRange(today, payday.plusDays(-1))

    @Test
    fun releaseMetadataAndDailyAllowanceUseExactIntegerDivision() {
        assertEquals("2.0.0", AppInfo.VERSION_NAME)
        assertEquals(18, AppInfo.VERSION_CODE)
        val budget = budget(300_000, 100_000)
        val regular = series(20_003, today)
        val installment = series(100_000, payday.plusDays(-1)).copy(installment = InstallmentProgress(1_200_000, 12))
        val result = SafeToSpendCalculator.calculate(today, payday, listOf(budget), listOf(
            regular, installment, series(300_000, payday), series(200_000, today.plusDays(-1)),
            regular.copy(status = RecurringStatus.PAUSED),
        ))
        assertEquals(DailySpendingAllowance(15_999, 200_000, 120_003, 5), result)
    }

    @Test
    fun overspendingIsFlooredAndNoCategoryBudgetReturnsNoAllowance() {
        assertNull(SafeToSpendCalculator.calculate(today, payday, emptyList(), listOf(series(5_000, today))))
        assertEquals(0L, SafeToSpendCalculator.calculate(today, payday, listOf(budget(100, 200)), emptyList())?.amountPerDay)
        assertEquals(0L, SafeToSpendCalculator.calculate(today, payday, listOf(budget(100, 90)), listOf(series(50, today)))?.amountPerDay)
        assertEquals(10L, SafeToSpendCalculator.calculate(today, today.plusDays(1), listOf(budget(100, 90)), emptyList())?.amountPerDay)
    }

    @Test
    fun installmentsReleaseOnlyPrincipalAndKeepRoundingExact() {
        val progress = InstallmentProgress(10_000_001, 3)
        assertEquals(3_333_334L, progress.principalPerMonth)
        assertEquals(3_333_333L, progress.copy(paid = 2).remaining)
        assertEquals(InstallmentPayment(3_333_333, 500), progress.copy(paid = 2).nextPayment(3_333_834, false))
        assertEquals(InstallmentPayment(6_666_667, 0), progress.copy(paid = 1).nextPayment(3_333_834, true))
        assertEquals(4_611_686_018_427_387_904L, installmentPrincipalPerMonth(Long.MAX_VALUE, 2))
    }

    @Test
    fun weeklyBillsReserveEveryDueAndHonorEditsAndResolvedDates() {
        val start = LocalDate(2026, 12, 12)
        val next = LocalDate(2027, 1, 2)
        val weekly = series(100_000, start).copy(schedule = RecurringSchedule(RecurringCadence.WEEKLY, dayOfWeek = 6))
        val budget = budget(600_000, 0)
        assertEquals(300_000L, SafeToSpendCalculator.calculate(start, next, listOf(budget), listOf(weekly))?.commitments)
        val rows = listOf(
            RecurringOccurrence("one", weekly.id, start, 100_000, OccurrenceStatus.PAID),
            RecurringOccurrence("two", weekly.id, start.plusDays(7), 100_000, OccurrenceStatus.SKIPPED),
            RecurringOccurrence("three", weekly.id, start.plusDays(14), 45_000, OccurrenceStatus.UPCOMING),
        )
        assertEquals(DailySpendingAllowance(26_428, 600_000, 45_000, 21),
            SafeToSpendCalculator.calculate(start, next, listOf(budget), listOf(weekly), rows))
    }

    private fun budget(limit: Long, spent: Long) =
        BudgetProgress(period, BudgetLifecycle.ACTIVE, limit, 0, limit, spent, limit - spent, BudgetStatus.SAFE)

    private fun series(amount: Long, date: LocalDate) = RecurringSeries(
        "plan-$date", "Bill", null, TransactionType.EXPENSE, amount, 1, 2,
        RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = date.day), date,
    )
}
