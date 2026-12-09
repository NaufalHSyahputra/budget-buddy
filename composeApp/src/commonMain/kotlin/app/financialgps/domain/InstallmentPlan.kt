package app.financialgps.domain

import kotlinx.datetime.LocalDate

internal data class InstallmentDraft(
    val tenor: Int,
    val monthlyAmount: Long,
    val firstDue: LocalDate,
    val nominalDay: Int = firstDue.day,
) {
    init {
        require(tenor in 2..60 && monthlyAmount > 0 && nominalDay in 1..31)
    }
}

internal data class InstallmentProgress(
    val principal: Long,
    val tenor: Int,
    val paid: Int = 0,
    val originTransactionId: Long? = null,
) {
    init {
        require(principal > 0 && tenor in 2..60 && paid in 0..tenor)
    }

    val principalPerMonth: Long get() = installmentPrincipalPerMonth(principal, tenor)
    val remaining: Long get() = principal - paidPrincipal(paid)

    fun nextPayment(monthly: Long, early: Boolean): InstallmentPayment {
        require(paid < tenor && monthly >= principalPerMonth) { "Monthly amount must cover the principal" }
        val principalPayment = if (early) remaining else paidPrincipal(paid + 1) - paidPrincipal(paid)
        return InstallmentPayment(principalPayment, if (early) 0 else monthly - principalPerMonth)
    }

    private fun paidPrincipal(months: Int): Long {
        if (months == tenor) return principal
        // Avoid multiplying past Long.MAX_VALUE or charging more than the purchase principal.
        return if (months.toLong() > principal / principalPerMonth) principal else months * principalPerMonth
    }
}

internal data class InstallmentPayment(val principal: Long, val fee: Long) {
    val total: Long get() = addIdr(principal, fee)
}

internal fun installmentPrincipalPerMonth(principal: Long, tenor: Int): Long =
    principal / tenor + if (principal % tenor == 0L) 0 else 1

internal fun RecurringSeries.projectedInstallment(today: LocalDate): RecurringOccurrence? {
    val plan = installment ?: return null
    if (status != RecurringStatus.ACTIVE) return null
    val date = nextDue
    val statusOnDate = when {
        date < today -> OccurrenceStatus.OVERDUE
        date == today -> OccurrenceStatus.DUE_TODAY
        else -> OccurrenceStatus.UPCOMING
    }
    return RecurringOccurrence("installment:$id", id, date, plan.nextPayment(amount, early = false).total, statusOnDate)
}

internal fun Iterable<RecurringSeries>.installmentHold(walletId: Long): Long = fold(0L) { total, series ->
    val remaining = series.installment?.remaining
    if (series.walletId == walletId && (series.status == RecurringStatus.ACTIVE || series.status == RecurringStatus.PAUSED) &&
        remaining != null) addIdr(total, remaining) else total
}

internal fun Account.regularCreditBalance(installments: Iterable<RecurringSeries>): Account =
    if (details.group != AccountGroup.CREDIT_CARD || balance >= 0L) this
    else copy(balance = addIdr(balance, minOf(AccountCashflowEngine.creditUtilization(this).debt, installments.installmentHold(id))))

internal fun List<LedgerEntry>.regularCreditLedger(installments: List<RecurringSeries>): List<LedgerEntry> {
    val tracked = installments.filter { it.installment != null }.associateBy { it.id }
    if (tracked.isEmpty()) return this
    val purchases = tracked.values.mapNotNullTo(mutableSetOf()) { it.installment?.originTransactionId }
    return filter { it.id !in purchases && it.details.recurringId !in tracked }
}
