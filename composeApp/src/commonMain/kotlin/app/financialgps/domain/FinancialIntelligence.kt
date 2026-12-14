package app.financialgps.domain

import app.financialgps.data.FinanceSnapshot
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.jvm.JvmInline

@JvmInline
internal value class Money(val idr: Long)

internal data class IntelligencePeriod(val dates: DateRange, val asOf: LocalDate, val zone: TimeZone) {
    init { require(dates.endInclusive <= asOf && dates.dayCount in 1..366) }
}

internal data class Insight<T>(val value: T, val evidence: List<Long>)

internal data class BudgetUtilization(
    val name: String,
    val spent: Money,
    val limit: Money,
    val usedPercent: Long?,
)

internal data class Spending(
    val income: Money,
    val expenses: Money,
    val debtPrincipalPaid: Money,
    val installmentFees: Money,
    val savingsAllocated: Money,
)

internal data class IntelligenceSummary(
    val period: IntelligencePeriod,
    val spending: Insight<Spending>?,
    val budgets: List<Insight<BudgetUtilization>>,
    val position: NetPosition?,
    val cashflow: Insight<Money>?,
)

internal fun intelligenceSummary(snapshot: FinanceSnapshot, period: IntelligencePeriod): IntelligenceSummary {
    val range = period.dates.inTimeZone(period.zone)
    val categories = snapshot.categories.associateBy(Category::id)
    val ledger = snapshot.ledger
    val selected = ledger.filter { it.details.transactionAt in range }
    val included = selected.filter { ReportsAnalyticsEngine.includes(it, categories[it.details.categoryId]) }
    val repayments = selected.filter { it.debtRole == DebtEntryRole.REPAY_BORROW }
    val debtPlans = snapshot.recurringSeries.filter { it.installment != null }.mapTo(mutableSetOf(), RecurringSeries::id)
    val plans = selected.filter { it.details.recurringId in debtPlans }
    val principal = plans.filter { it.details.type == TransactionType.TRANSFER }
    val principalIds = principal.mapTo(mutableSetOf(), LedgerEntry::id)
    val planFees = plans.filter { it.details.type == TransactionType.EXPENSE &&
        (it.parentTransactionId in principalIds || categories[it.details.categoryId]?.isSystem == true) }
    val financedFees = addIdr(principal.fold(0L) { sum, entry -> addIdr(sum, entry.details.adminFee) },
        planFees.filter { it.parentTransactionId == null }.total())
    val savingWalletEvents = snapshot.assetBook.events.filter {
        it.group == AssetGroup.SAVINGS && it.walletDelta < 0 && it.at in range
    }
    val income = included.filter { it.details.type == TransactionType.INCOME }.total()
    val expenses = included.filter { it.details.type == TransactionType.EXPENSE }.total()
    val evidence = (included + repayments + principal + planFees).map(LedgerEntry::id) +
        savingWalletEvents.mapNotNull(AssetEvent::walletTx)
    val spending = evidence.distinct().takeIf { it.isNotEmpty() }?.let {
        Insight(Spending(Money(income), Money(expenses), Money(addIdr(repayments.total(), principal.total())),
            Money(financedFees), Money(savingWalletEvents.fold(0L) { total, event -> subtractIdr(total, event.walletDelta) })), it)
    }
    val asOfLedger = ledger.filter { it.details.transactionAt.toLocalDateTime(period.zone).date <= period.asOf }
    val budgets = snapshot.budgets.mapNotNull { stored ->
        val budget = stored.budget
        val progress = BudgetEngine.calculate(budget, period.asOf, period.zone, asOfLedger)
        if (progress.lifecycle != BudgetLifecycle.ACTIVE) return@mapNotNull null
        val budgetRange = progress.period.inTimeZone(period.zone)
        val budgetRows = asOfLedger.filter {
            it.details.categoryId == budget.categoryId && it.details.type == TransactionType.EXPENSE &&
                !it.countsAsDebtMovement && !it.excludedFromCategoryBudgets && !it.details.excludeFromBudget &&
                it.details.transactionAt in budgetRange
        }
        val name = categories[budget.categoryId]?.name ?: return@mapNotNull null
        Insight(BudgetUtilization(name, Money(progress.spentAmount), Money(progress.effectiveLimit),
            progress.effectiveLimit.takeIf { it > 0 }?.let { reportPercent(progress.spentAmount.toULong(), it.toULong()) }),
            budgetRows.map(LedgerEntry::id))
    } + snapshot.addedBudgets.filter { it.includes(period.asOf) }.map { budget ->
        val rows = budget.entries(asOfLedger, period.zone)
        val total = rows.total()
        Insight(BudgetUtilization(budget.draft.title, Money(total), Money(budget.draft.limit),
            reportPercent(total.toULong(), budget.draft.limit.toULong())), rows.map(LedgerEntry::id))
    }
    return IntelligenceSummary(period, spending, budgets,
        NetBalanceCalculator.calculate(snapshot.accounts.filterNot(Account::isArchived), snapshot.debts, snapshot.assetBook)
            .takeIf { snapshot.accounts.isNotEmpty() || snapshot.debts.isNotEmpty() || snapshot.assetBook.holdings.any { it.active } },
        Insight(Money(subtractIdr(income, expenses)), included.map(LedgerEntry::id)).takeIf { included.isNotEmpty() })
}

internal fun List<LedgerEntry>.total(): Long = fold(0L) { sum, entry -> addIdr(sum, entry.details.amount) }
