package app.financialgps.data

import app.financialgps.domain.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

internal fun FinanceSnapshot.estimateSpending(
    settings: AppSettings,
    today: LocalDate,
    zone: TimeZone,
): SpendingEstimate {
    if (settings.paydayInvalid) return SpendingEstimate.Unavailable("Review the synced payday rule")
    val method = settings.spendingMethod ?: return SpendingEstimate.Unavailable("Choose a supported spending method")
    val period = PaydayCycleEngine.cycleFor(today, settings.paydayRule)
    val eligible = accounts.filter { it.spendingEligible(walletPreferences) }
    if (eligible.isEmpty()) return SpendingEstimate.Unavailable("Choose an eligible spending wallet")
    return try {
        val budgets = if (method == SafeToSpendMethod.BUDGET_BASED) netCategoryBudget(today, period, zone) else null
        val future = ledger.filter { it.details.transactionAt.toLocalDateTime(zone).date > today }
        val balances = eligible.map { wallet ->
            future.fold(wallet.balance) { running, entry -> subtractIdr(running, entry.effectOn(wallet.id)) }
        }
        SafeToSpendCalculator.estimate(
            today, period, method, balances,
            estimateCommitments(today, period.endInclusive, zone, eligible.mapTo(mutableSetOf(), Account::id)), budgets,
        )
    } catch (_: IllegalStateException) {
        SpendingEstimate.Unavailable("Amounts exceed the supported IDR range")
    }
}

private fun FinanceSnapshot.netCategoryBudget(today: LocalDate, period: DateRange, zone: TimeZone): Long? {
    // The schema only defines category-auto and added-only budgets. Added-only and one-time
    // limits can overlap the same transactions. Only repeated category scope is comparable.
    val active = budgets.map(StoredBudget::budget).filter { it.schedule is BudgetSchedule.Repeated }
        .map { it.categoryId to BudgetEngine.calculate(it, today, zone, ledger) }
        .filter { it.second.lifecycle == BudgetLifecycle.ACTIVE }
    if (active.isEmpty() || active.map { it.first }.toSet().size != active.size ||
        active.any { it.second.period != period }) return null
    return active.fold(0L) { sum, (_, progress) -> addIdr(sum, progress.remainingAmount) }
}

private fun FinanceSnapshot.estimateCommitments(
    today: LocalDate,
    through: LocalDate,
    zone: TimeZone,
    eligibleWallets: Set<Long>,
): SpendingCommitments {
    var amount = 0L
    val warnings = linkedSetOf<String>()
    val occurrences = recurringOccurrences.groupBy(RecurringOccurrence::seriesId)
    val balances = accounts.associateBy(Account::id)
    val installmentCards = recurringSeries.filter { it.installment != null }.map(RecurringSeries::walletId).toSet()

    for (series in recurringSeries.filter { it.type == TransactionType.EXPENSE }) {
        val wallet = balances[series.walletId]
        val installment = series.installment
        if (installment == null && series.walletId !in eligibleWallets) {
            if (wallet?.details?.group == AccountGroup.CREDIT_CARD && series.status == RecurringStatus.ACTIVE &&
                series.nextDue <= through) warnings += "Scheduled card charges may become future bills"
            continue
        }
        val booked = occurrences[series.id].orEmpty().associateBy(RecurringOccurrence::date)
        for (row in booked.values) {
            if (!row.status.isOpen || row.date > through || row.transactionId != null) continue
            if (row.date > today && series.status != RecurringStatus.ACTIVE) continue
            if (series.endDate != null && row.date > series.endDate) continue
            if (series.variable) {
                warnings += "Some recurring bills have variable amounts"
            } else {
                amount = addIdr(amount, row.expected)
            }
        }
        if (series.status != RecurringStatus.ACTIVE) continue
        if (series.variable) {
            if (series.nextDue <= through) warnings += "Some recurring bills have variable amounts"
            continue
        }
        if (installment != null) {
            val projected = series.projectedInstallment(today) ?: continue
            if (projected.date <= through && projected.date !in booked) amount = addIdr(amount, projected.expected)
            if (projected.date <= through) warnings += "Installment funding wallet is unknown"
            continue
        }
        var nominal = series.nextNominal
        // Skip elapsed slots without an occurrence. Those have no recorded unpaid status.
        while (series.schedule.due(nominal) < today) nominal = series.schedule.next(nominal)
        while (true) {
            val due = series.schedule.due(nominal)
            if (due > through || (series.endDate != null && due > series.endDate)) break
            if (due !in booked) amount = addIdr(amount, series.amount)
            nominal = series.schedule.next(nominal)
        }
    }
    val creditLedger = ledger.regularCreditLedger(recurringSeries)
    val cards = accounts.filter { it.details.group == AccountGroup.CREDIT_CARD && !it.isArchived }
    for (card in cards) {
        val balance = card.regularCreditBalance(recurringSeries)
        if (balance.balance >= 0L) continue
        val statementDay = card.details.statementDay
        val dueDay = card.details.dueDay
        if (statementDay == null || dueDay == null || statementDay == dueDay) {
            warnings += "Some card bills have no reliable statement and due dates"
            continue
        }
        if (card.id in installmentCards) {
            warnings += "Verify card statements that include installments"
        }
        val lastDue = through.clampDay(dueDay).let { candidate ->
            if (candidate <= through) candidate else through.minus(1, DateTimeUnit.MONTH).clampDay(dueDay)
        }
        var statement = lastDue.clampDay(statementDay).let { candidate ->
            if (candidate < lastDue) candidate else lastDue.minus(1, DateTimeUnit.MONTH).clampDay(statementDay)
        }
        if (statement > today) statement = statement.minus(1, DateTimeUnit.MONTH).clampDay(statementDay)
        val sinceStatement = creditLedger.asSequence().filter {
            val date = it.details.transactionAt.toLocalDateTime(zone).date
            date > statement && date <= today
        }.map { it.effectOn(card.id) }.filter { it < 0 }.fold(0L, ::addIdr)
        // Subtract post-statement charges. Posted payments already reduce the live balance.
        val asOfBalance = creditLedger.asSequence().filter {
            it.details.transactionAt.toLocalDateTime(zone).date > today
        }.fold(balance.balance) { running, entry -> subtractIdr(running, entry.effectOn(card.id)) }
        val outstanding = subtractIdr(0, subtractIdr(asOfBalance, sinceStatement)).coerceAtLeast(0L)
        amount = addIdr(amount, outstanding)
        if (outstanding > 0) warnings += "Card bill estimate uses recorded statement activity"
    }
    for (debt in debts) {
        if (debt.direction != DebtDirection.BORROW || debt.remaining <= 0 || debt.status == DebtStatus.WRITTEN_OFF) continue
        val due = debt.dueDate
        if (due == null) {
            warnings += "Some borrowed balances have no due date"
        } else if (due <= through) {
            amount = addIdr(amount, debt.remaining)
            warnings += "Debt payment funding wallet is unknown"
        }
    }
    return SpendingCommitments(amount, warnings)
}
