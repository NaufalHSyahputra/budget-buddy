package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

internal data class DailySpendingAllowance(
    val amountPerDay: Long,
    val remainingBudget: Long,
    val commitments: Long,
    val days: Int,
)

internal object SafeToSpendCalculator {
    fun calculate(
        today: LocalDate,
        nextPayday: LocalDate,
        budgets: List<BudgetProgress>,
        recurring: List<RecurringSeries>,
        occurrences: List<RecurringOccurrence> = emptyList(),
    ): DailySpendingAllowance? {
        val active = budgets.filter { it.lifecycle == BudgetLifecycle.ACTIVE }
        if (active.isEmpty()) return null
        val remaining = active.fold(0L) { sum, budget -> addIdr(sum, budget.remainingAmount) }.coerceAtLeast(0)
        val booked = occurrences.groupBy(RecurringOccurrence::seriesId)
        val commitments = recurring.filter {
            it.status == RecurringStatus.ACTIVE && it.type == TransactionType.EXPENSE
        }.fold(0L) { sum, series ->
            addIdr(sum, commitmentsFor(series, booked[series.id].orEmpty(), today, nextPayday))
        }
        val days = today.daysUntil(nextPayday).coerceAtLeast(1)
        return DailySpendingAllowance((remaining - commitments).coerceAtLeast(0) / days, remaining, commitments, days)
    }

    private fun commitmentsFor(
        series: RecurringSeries, booked: List<RecurringOccurrence>, today: LocalDate, nextPayday: LocalDate,
    ): Long {
        fun inWindow(date: LocalDate) =
            date >= today && date < nextPayday && (series.endDate == null || date <= series.endDate)

        val byDate = booked.associateBy(RecurringOccurrence::date)
        var total = byDate.values.filter { it.status.isOpen && inWindow(it.date) }
            .fold(0L) { sum, row -> addIdr(sum, row.expected) }
        var nominal = series.nextNominal
        var installment = series.installment
        while (true) {
            val date = series.schedule.due(nominal)
            if (date >= nextPayday || (series.endDate != null && date > series.endDate)) break
            if (installment != null && installment.paid >= installment.tenor) break
            if (inWindow(date) && date !in byDate) {
                total = addIdr(total, installment?.nextPayment(series.amount, early = false)?.total ?: series.amount)
            }
            installment = installment?.let { it.copy(paid = it.paid + 1) }
            nominal = series.schedule.next(nominal)
        }
        return total
    }
}
