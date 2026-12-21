package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

internal object SafeToSpendCalculator {
    fun estimate(
        today: LocalDate,
        period: DateRange,
        method: SafeToSpendMethod,
        eligibleBalances: List<Long>,
        commitments: SpendingCommitments,
        netBudget: Long?,
    ): SpendingEstimate {
        if (today !in period) return SpendingEstimate.Unavailable("The spending period is invalid")
        if (eligibleBalances.isEmpty()) return SpendingEstimate.Unavailable("Choose an eligible spending wallet")
        if (method == SafeToSpendMethod.BUDGET_BASED && netBudget == null) {
            return SpendingEstimate.Unavailable("Set matching, non-overlapping category budgets for this cycle")
        }
        return try {
            val days = today.daysUntil(period.endInclusive.plusDays(1))
            if (days <= 0) return SpendingEstimate.Unavailable("The spending period is invalid")
            val balance = eligibleBalances.fold(0L, ::addIdr)
            val cash = subtractIdr(balance, commitments.amount)
            val cap = if (method == SafeToSpendMethod.BUDGET_BASED) minOf(checkNotNull(netBudget), cash) else cash
            SpendingEstimate.Daily(method, period, days, balance, commitments, cash, netBudget,
                cap.coerceAtLeast(0L) / days)
        } catch (_: IllegalStateException) {
            SpendingEstimate.Unavailable("Amounts exceed the supported IDR range")
        }
    }

}

internal data class SpendingCommitments(val amount: Long, val warnings: Set<String> = emptySet())

internal sealed interface SpendingEstimate {
    data class Unavailable(val reason: String) : SpendingEstimate

    data class Daily(
        val method: SafeToSpendMethod,
        val period: DateRange,
        val days: Int,
        val eligibleBalance: Long,
        val commitments: SpendingCommitments,
        val availableCash: Long,
        val netBudget: Long?,
        val amountPerDay: Long,
    ) : SpendingEstimate
}
