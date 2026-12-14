package app.financialgps.domain

import app.financialgps.data.FinanceSnapshot
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

internal enum class TimelineStatus(val label: String) { PLANNED("Planned"), OVERDUE("Overdue"), POSTED("Posted") }
internal enum class TimelineKind { BILL, INCOME, SAVINGS, RECURRING, TRANSACTION }

internal data class TimelineEvent(
    val id: String,
    val date: LocalDate,
    val title: String,
    val amount: Money,
    val status: TimelineStatus,
    val kind: TimelineKind,
    val transactionId: Long? = null,
)

internal data class SavingsCommitment(val id: String, val name: String, val remaining: Money)
internal data class FinancialBriefing(
    val events: List<TimelineEvent>, val pendingDrafts: Int, val savingsGoals: List<SavingsCommitment>,
)

internal fun financialTimeline(snapshot: FinanceSnapshot, period: IntelligencePeriod): FinancialBriefing {
    val today = period.asOf
    val horizon = today.plusDays(30)
    val history = period.dates.inTimeZone(period.zone)
    val walletIds = snapshot.accounts.filterNot(Account::isArchived).mapTo(mutableSetOf(), Account::id)
    val categories = snapshot.categories.associateBy(Category::id)
    val seriesById = snapshot.recurringSeries.associateBy(RecurringSeries::id)
    val events = buildList {
        for (occurrence in snapshot.recurringOccurrences) {
            val series = seriesById[occurrence.seriesId] ?: continue
            val kind = when (series.type) {
                TransactionType.INCOME -> TimelineKind.INCOME
                TransactionType.EXPENSE -> TimelineKind.BILL
                TransactionType.TRANSFER -> TimelineKind.RECURRING
            }
            if (occurrence.status == OccurrenceStatus.PAID) {
                val paid = occurrence.resolvedAt?.toLocalDateTime(period.zone)?.date ?: occurrence.date
                if (paid in period.dates) add(TimelineEvent("recurring:${occurrence.id}", paid, series.title,
                    Money(occurrence.actual ?: occurrence.expected), TimelineStatus.POSTED, kind, occurrence.transactionId))
            } else if (series.status == RecurringStatus.ACTIVE && series.walletId in walletIds &&
                (series.destinationId == null || series.destinationId in walletIds) && occurrence.status.isOpen &&
                occurrence.date <= horizon
            ) {
                add(TimelineEvent("recurring:${occurrence.id}", occurrence.date, series.title, Money(occurrence.expected),
                    plannedStatus(occurrence.date, today), kind))
            }
        }
        for (series in snapshot.recurringSeries) {
            if (series.status != RecurringStatus.ACTIVE || series.walletId !in walletIds) continue
            val installment = series.projectedInstallment(today) ?: continue
            if (installment.date <= horizon) add(TimelineEvent("recurring:${installment.id}", installment.date,
                series.title, Money(installment.expected), plannedStatus(installment.date, today), TimelineKind.BILL))
        }
        for (bill in ReminderEngine.bills(snapshot.accounts.map { it.regularCreditBalance(snapshot.recurringSeries) },
            snapshot.ledger.regularCreditLedger(snapshot.recurringSeries), today, period.zone)) {
            if (bill.due <= horizon) add(TimelineEvent("credit:${bill.account.id}:${bill.due}", bill.due,
                bill.account.details.name, Money(bill.amount), TimelineStatus.PLANNED, TimelineKind.BILL))
        }
        for (debt in snapshot.debts) {
            val due = debt.dueDate ?: continue
            if (debt.isOpen && due <= horizon) add(TimelineEvent("debt:${debt.id}", due, debt.counterparty,
                Money(debt.remaining), plannedStatus(due, today),
                if (debt.direction == DebtDirection.BORROW) TimelineKind.BILL else TimelineKind.INCOME))
        }
        for (asset in snapshot.assetBook.holdings) {
            if (!asset.active) continue
            val maturity = asset.details.maturity ?: continue
            if (maturity <= horizon) add(TimelineEvent("maturity:${asset.id}", maturity, asset.details.name,
                Money(asset.principal), plannedStatus(maturity, today), TimelineKind.SAVINGS))
        }
        val alreadyShown = mapNotNullTo(mutableSetOf(), TimelineEvent::transactionId)
        for (entry in snapshot.ledger) {
            val details = entry.details
            if (details.transactionAt !in history || entry.id in alreadyShown ||
                !(entry.isAssetTransfer || ReportsAnalyticsEngine.includes(entry, categories[details.categoryId]))) continue
            val date = details.transactionAt.toLocalDateTime(period.zone).date
            val saved = snapshot.transactionIdentities[entry.id] ?: entry.id
            add(TimelineEvent("transaction:$saved", date, details.title ?: categories[details.categoryId]?.name ?: "Transaction",
                Money(details.amount), TimelineStatus.POSTED,
                if (entry.isAssetTransfer) TimelineKind.SAVINGS else TimelineKind.TRANSACTION, entry.id))
        }
    }
    val savingsGoals = snapshot.assetBook.visible.mapNotNull { asset ->
        val target = asset.details.target ?: return@mapNotNull null
        val remaining = maxOf(0L, target - asset.principal)
        SavingsCommitment(asset.id, asset.details.name, Money(remaining)).takeIf { remaining > 0 }
    }.sortedBy(SavingsCommitment::id)
    return FinancialBriefing(events.distinctBy(TimelineEvent::id).sortedWith(
        compareBy<TimelineEvent> { it.status == TimelineStatus.POSTED }.thenBy {
            if (it.status == TimelineStatus.POSTED) -it.date.toEpochDays() else it.date.toEpochDays()
        }.thenBy(TimelineEvent::id),
    ), snapshot.pendingStagingCount, savingsGoals)
}

private fun plannedStatus(date: LocalDate, today: LocalDate) =
    if (date < today) TimelineStatus.OVERDUE else TimelineStatus.PLANNED
