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
    ): DailySpendingAllowance? {
        val active = budgets.filter { it.lifecycle == BudgetLifecycle.ACTIVE }
        if (active.isEmpty()) return null
        val remaining = active.fold(0L) { sum, budget -> addIdr(sum, budget.remainingAmount) }.coerceAtLeast(0)
        val commitments = recurring.filter {
            it.status == RecurringStatus.ACTIVE && it.type == TransactionType.EXPENSE &&
                it.nextDue >= today && it.nextDue < nextPayday && (it.endDate == null || it.nextDue <= it.endDate)
        }.fold(0L) { sum, series ->
            val payment = series.installment?.nextPayment(series.amount, early = false)?.total ?: series.amount
            addIdr(sum, payment)
        }
        val days = today.daysUntil(nextPayday).coerceAtLeast(1)
        return DailySpendingAllowance((remaining - commitments).coerceAtLeast(0) / days, remaining, commitments, days)
    }
}
