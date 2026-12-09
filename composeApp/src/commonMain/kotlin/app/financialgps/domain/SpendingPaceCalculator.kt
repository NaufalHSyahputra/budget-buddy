package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime

internal data class SpendingPacePoint(val date: LocalDate, val actual: Long?, val target: Long)
internal data class SpendingPace(
    val points: List<SpendingPacePoint>,
    val baseline: Long,
    val projected: Long?,
) {
    val projectedRemaining: Long? get() = projected?.let { subtractIdr(baseline, it) }
}

internal object SpendingPaceCalculator {
    fun calculate(
        range: DateRange,
        today: LocalDate,
        zone: TimeZone,
        ledger: List<LedgerEntry>,
        categories: List<Category>,
        budgets: List<Budget>,
        wallet: Long? = null,
    ): SpendingPace {
        val budget = budgetCeiling(range, zone, ledger, budgets)
        val spendingByDate = mutableMapOf<LocalDate, Long>()
        val byCategory = categories.associateBy(Category::id)
        var income = 0L
        for (entry in ledger) {
            val details = entry.details
            if ((wallet != null && details.accountId != wallet) || !ReportsAnalyticsEngine.includes(entry, byCategory[details.categoryId])) continue
            val date = details.transactionAt.toLocalDateTime(zone).date
            if (date !in range) continue
            if (details.type == TransactionType.INCOME) income = addIdr(income, details.amount)
            else if (!details.excludeFromBudget && date <= today) spendingByDate[date] = addIdr(spendingByDate[date] ?: 0, details.amount)
        }
        val baseline = budget ?: income
        val days = range.dayCount
        val elapsed = (range.start.daysUntil(today) + 1).coerceIn(0, days)
        var spent = 0L
        val points = List(days) { index ->
            val date = range.start.plusDays(index)
            val actual = if (index >= elapsed) null else {
                spent = addIdr(spent, spendingByDate[date] ?: 0)
                spent
            }
            val target = if (days == 1) baseline else scaleReportAmount(baseline, index, days - 1)
            SpendingPacePoint(date, actual, target)
        }
        val projected = if (elapsed == 0) null else scaleReportAmount(spent, days, elapsed)
        return SpendingPace(points, baseline, projected)
    }

    /** Count each overlapping budget period once. Only the first period brings existing rollover. */
    private fun budgetCeiling(
        range: DateRange, zone: TimeZone, ledger: List<LedgerEntry>, budgets: List<Budget>,
    ): Long? {
        var total: Long? = null
        for (budget in budgets) {
            val schedule = budget.schedule
            val first = maxOf(range.start, schedule.start)
            if (first > range.endInclusive || (schedule is BudgetSchedule.OneTime && first > schedule.period.endInclusive)) continue
            val initial = BudgetEngine.calculate(budget, first, zone, ledger)
            total = addIdr(total ?: 0L, initial.effectiveLimit)
            if (schedule is BudgetSchedule.OneTime) continue
            var date = initial.period.endInclusive.plusDays(1)
            while (date <= range.endInclusive) {
                val period = BudgetEngine.periodFor(schedule, date)
                total = addIdr(total ?: 0L, budget.termsOn(period.start).baseLimit)
                date = period.endInclusive.plusDays(1)
            }
        }
        return total
    }
}
