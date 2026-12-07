package app.financialgps.domain

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class BudgetEngineTest {
    @Test
    fun oneTimeDurationPresetsClampCalendarMonths() {
        val start = day("2024-01-31")
        assertEquals(range("2024-01-31", "2024-01-31"), BudgetSchedule.OneTime.from(start, OneTimeDuration.DAY).period)
        assertEquals(range("2024-01-31", "2024-02-06"), BudgetSchedule.OneTime.from(start, OneTimeDuration.WEEK).period)
        assertEquals(range("2024-01-31", "2024-02-28"), BudgetSchedule.OneTime.from(start, OneTimeDuration.MONTH).period)
        assertEquals(range("2024-01-31", "2024-02-09"), BudgetSchedule.OneTime.from(start, OneTimeDuration.CUSTOM, 10).period)
        assertFailsWith<IllegalArgumentException> { BudgetSchedule.OneTime.from(start, OneTimeDuration.CUSTOM, 0) }
    }

    @Test
    fun repeatedSchedulesUseTheConfiguredAnchors() {
        val start = day("2024-01-03")
        fun period(frequency: CycleFrequency, asOf: String, custom: Int? = null, rule: PaydayRule? = null) =
            BudgetEngine.periodFor(BudgetSchedule.Repeated(start, frequency, custom, rule), day(asOf))
        assertEquals(range("2024-02-04", "2024-02-04"), period(CycleFrequency.DAILY, "2024-02-04"))
        assertEquals(range("2024-01-10", "2024-01-16"), period(CycleFrequency.WEEKLY, "2024-01-13"))
        assertEquals(range("2024-01-17", "2024-01-30"), period(CycleFrequency.CUSTOM, "2024-01-17", 14))
        assertEquals(range("2024-01-03", "2024-01-31"), period(CycleFrequency.MONTHLY, "2024-01-20"))
        assertEquals(range("2024-02-01", "2024-02-29"), period(CycleFrequency.MONTHLY, "2024-02-29"))
        assertEquals(
            range("2024-06-30", "2024-07-30"),
            period(CycleFrequency.PAYDAY, "2024-06-30", rule = PaydayRule(31)),
        )
        assertEquals(
            range("2024-05-31", "2024-06-30"),
            period(CycleFrequency.PAYDAY, "2024-05-31", rule = PaydayRule(1, WeekendAdjustment.PREVIOUS_FRIDAY)),
        )
    }

    @Test
    fun rolloverCarriesImmediatePreviousSurplusAndResetsAfterOverspending() {
        val budget = daily(rollover = true)
        val ledger = listOf(expense(60, "2024-04-01"), expense(150, "2024-04-02"), expense(60, "2024-04-04"))
        assertEquals(40, calculate(budget, "2024-04-02", ledger).rolloverAmount)
        assertEquals(140, calculate(budget, "2024-04-02", ledger).effectiveLimit)
        assertEquals(-10, calculate(budget, "2024-04-02", ledger).remainingAmount)
        assertEquals(0, calculate(budget, "2024-04-03", ledger).rolloverAmount)
        assertEquals(100, calculate(budget, "2024-04-04", ledger).rolloverAmount)
        assertEquals(140, calculate(budget, "2024-04-05", ledger).rolloverAmount)
        assertEquals(0, calculate(daily(rollover = false), "2024-04-05", ledger).rolloverAmount)
    }

    @Test
    fun nextCycleEditsPreserveAppliedTermsAndDoNotRestoreOldSurplus() {
        val base = daily(rollover = true)
        val queued = BudgetEngine.applyEdit(base, BudgetTerms(200, false), day("2024-04-02"))
        val replaced = BudgetEngine.applyEdit(queued, BudgetTerms(150, false), day("2024-04-02"))
        val enabledAgain = BudgetEngine.applyEdit(replaced, BudgetTerms(300, true), day("2024-04-03"))
        assertEquals(100, calculate(enabledAgain, "2024-04-02").baseLimit)
        assertEquals(200, calculate(enabledAgain, "2024-04-02").effectiveLimit)
        assertEquals(150, calculate(enabledAgain, "2024-04-03").effectiveLimit)
        assertEquals(150, calculate(enabledAgain, "2024-04-04").rolloverAmount)
        assertEquals(450, calculate(enabledAgain, "2024-04-04").effectiveLimit)
    }

    @Test
    fun oneTimeEditAppliesImmediatelyAndExpiredBudgetKeepsItsHistory() {
        val budget = Budget(4, BudgetSchedule.OneTime(range("2024-04-01", "2024-04-03")), BudgetTerms(90))
        val edited = BudgetEngine.applyEdit(budget, BudgetTerms(200), day("2024-04-02"))
        val ledger = listOf(expense(50, "2024-04-03"), expense(500, "2024-04-04"))
        assertEquals(BudgetLifecycle.UPCOMING, calculate(edited, "2024-03-31", ledger).lifecycle)
        assertEquals(200, calculate(edited, "2024-04-02", ledger).effectiveLimit)
        val expired = calculate(edited, "2024-04-05", ledger)
        assertEquals(BudgetLifecycle.EXPIRED, expired.lifecycle)
        assertEquals(50, expired.spentAmount)
        assertFailsWith<IllegalArgumentException> { BudgetEngine.applyEdit(edited, BudgetTerms(200, true), day("2024-04-02")) }
    }

    @Test
    fun countsMatchingExpensesAcrossLocalMidnightIncludingCardPurchases() {
        val ledger = listOf(
            entry(TransactionType.EXPENSE, 30, "2024-03-31T17:00:00Z", account = 2, category = 4),
            entry(TransactionType.EXPENSE, 10, "2024-04-01T16:59:59.999Z", account = 1, category = 4),
            entry(TransactionType.EXPENSE, 90, "2024-03-31T16:59:59.999Z", category = 4),
            entry(TransactionType.EXPENSE, 90, "2024-04-01T17:00:00Z", category = 4),
            entry(TransactionType.EXPENSE, 80, "2024-04-01T12:00:00Z", category = 5),
            entry(TransactionType.INCOME, 100, "2024-04-01T12:00:00Z", category = 4),
            entry(TransactionType.TRANSFER, 40, "2024-04-01T12:00:00Z", to = 2),
        )
        val result = BudgetEngine.calculate(daily(false), day("2024-04-01"), TimeZone.of("Asia/Jakarta"), ledger)
        assertEquals(40, result.spentAmount)
        assertEquals(60, result.remainingAmount)
    }

    @Test
    fun thresholdUsesExactIntegerComparisonAndTreatsFullUseAsWarning() {
        fun status(spent: Long) = calculate(daily(false), "2024-04-01", listOf(expense(spent, "2024-04-01"))).status
        assertEquals(BudgetStatus.SAFE, status(79))
        assertEquals(BudgetStatus.WARNING, status(80))
        assertEquals(BudgetStatus.WARNING, status(100))
        assertEquals(BudgetStatus.OVERSPENT, status(101))
        val large = daily(false).copy(initialTerms = BudgetTerms(Long.MAX_VALUE))
        val boundary = Long.MAX_VALUE - Long.MAX_VALUE / 5
        assertEquals(BudgetStatus.SAFE, calculate(large, "2024-04-01", listOf(expense(boundary - 1, "2024-04-01"))).status)
        assertEquals(BudgetStatus.WARNING, calculate(large, "2024-04-01", listOf(expense(boundary, "2024-04-01"))).status)
    }

    private fun daily(rollover: Boolean) =
        Budget(4, BudgetSchedule.Repeated(day("2024-04-01"), CycleFrequency.DAILY), BudgetTerms(100, rollover))

    @Test
    fun changingGlobalPaydayRealignsHistoryAndKeepsQueuedTermsForTheNextCycle() {
        val original = Budget(
            4, BudgetSchedule.Repeated(day("2024-01-01"), CycleFrequency.PAYDAY, paydayRule = PaydayRule(1)),
            BudgetTerms(100),
            listOf(BudgetRevision(day("2024-02-01"), BudgetTerms(150)), BudgetRevision(day("2024-04-01"), BudgetTerms(200))),
        )
        val today = day("2024-03-25")
        val result = BudgetEngine.updatePaydayRule(original, PaydayRule(31, WeekendAdjustment.NEXT_MONDAY), today)
        assertEquals(range("2024-02-29", "2024-03-31"), calculate(result, "2024-03-25").period)
        assertEquals(150L, calculate(result, "2024-03-25").baseLimit)
        assertEquals(day("2024-04-01"), result.revisions.last().effectiveOn)
        assertEquals(200L, calculate(result, "2024-04-01").baseLimit)
        val changedAgain = BudgetEngine.updatePaydayRule(result, PaydayRule(28), today)
        assertEquals(day("2024-03-28"), changedAgain.revisions.last().effectiveOn)
        assertEquals(150L, calculate(changedAgain, "2024-03-27").baseLimit)
        assertEquals(200L, calculate(changedAgain, "2024-03-28").baseLimit)
    }

    private fun calculate(budget: Budget, asOf: String, ledger: List<LedgerEntry> = emptyList()) =
        BudgetEngine.calculate(budget, day(asOf), TimeZone.UTC, ledger)

    private fun expense(amount: Long, date: String) =
        entry(TransactionType.EXPENSE, amount, "${date}T12:00:00Z", category = 4)
}

internal fun entry(
    type: TransactionType,
    amount: Long,
    instant: String,
    account: Long = 1,
    to: Long? = null,
    category: Long? = null,
    id: Long = 1L,
) = LedgerEntry(id, TransactionDetails(type, amount, account, to, category, transactionAt = Instant.parse(instant)))
