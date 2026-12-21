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
        assertEquals("2.1.5", AppInfo.VERSION_NAME)
        assertEquals(24, AppInfo.VERSION_CODE)
        val result = assertIs<SpendingEstimate.Daily>(SafeToSpendCalculator.estimate(
            today, period, SafeToSpendMethod.BUDGET_BASED, listOf(200_000L), SpendingCommitments(120_003L), 200_000L))
        assertEquals(15_999L, result.amountPerDay)
        assertEquals(79_997L, result.availableCash)
    }

    @Test
    fun overspendingIsFlooredAndNoCategoryBudgetReturnsNoAllowance() {
        fun estimate(budget: Long?) = SafeToSpendCalculator.estimate(today, period, SafeToSpendMethod.BUDGET_BASED,
            listOf(100L), SpendingCommitments(0L), budget)
        assertIs<SpendingEstimate.Unavailable>(estimate(null))
        assertEquals(0L, assertIs<SpendingEstimate.Daily>(estimate(-100L)).amountPerDay)
    }

    @Test
    fun anEmptySpendingWindowCannotProduceAnAllowance() {
        assertIs<SpendingEstimate.Unavailable>(SafeToSpendCalculator.estimate(today.plusDays(-1), period,
            SafeToSpendMethod.AVAILABLE_CASH, listOf(100), SpendingCommitments(0), null))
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

}
