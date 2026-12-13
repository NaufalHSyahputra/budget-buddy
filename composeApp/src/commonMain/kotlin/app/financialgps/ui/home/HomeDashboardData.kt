package app.financialgps.ui.home

import app.financialgps.domain.AccountCashflowEngine
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AssetType
import app.financialgps.domain.BudgetLifecycle
import app.financialgps.domain.Cashflow
import app.financialgps.domain.BudgetSchedule
import app.financialgps.domain.CycleFrequency
import app.financialgps.domain.DashboardMetrics
import app.financialgps.domain.DashboardWidgetConfig
import app.financialgps.domain.DateRange
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.ReportsAnalyticsEngine
import app.financialgps.domain.TransactionType
import app.financialgps.domain.UpcomingKind
import app.financialgps.domain.addIdr
import app.financialgps.domain.MascotMoodResolver
import kotlinx.datetime.toLocalDateTime
import app.financialgps.domain.dayCount
import kotlinx.datetime.daysUntil
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.navigation.compareRatios

internal class HomeDashboardData(data: FinanceScreenData) {
    private val snapshot = data.snapshot
    val wallets = DashboardMetrics.liquidWallets(snapshot.accounts)
    val balance = AccountCashflowEngine.totalLiquidBalance(wallets)
    val credit = DashboardMetrics.credit(snapshot.accounts, balance)
    val upcoming = DashboardMetrics.upcoming(credit.accounts.map { data.regularCreditAccounts.getValue(it.id) }, data.regularCreditLedger, snapshot.debts, snapshot.assetBook, data.today, data.zone, data.openRecurring)
    val committedBills = data.openRecurring.asSequence().filter { (series, item) ->
        series.type == TransactionType.EXPENSE && item.date >= data.cycle.start && item.date <= data.cycle.endInclusive
    }.fold(0L) { total, item -> total + item.occurrence.expected.coerceAtMost(Long.MAX_VALUE - total) }
    val workspaceUpcoming by lazy {
        DashboardMetrics.upcoming(credit.accounts.map { data.regularCreditAccounts.getValue(it.id) }, data.regularCreditLedger, snapshot.debts, snapshot.assetBook,
            data.today, data.zone, data.openRecurring, includeAllRecurring = true)
    }
    val creditDue = upcoming.filter { it.kind == UpcomingKind.CREDIT }.groupBy { it.walletId }
    private val activePockets = snapshot.assetBook.holdings.filter { it.active && it.details.type == AssetType.SAVINGS_POCKET }
    val totalSaved = activePockets.fold(0L) { total, pocket -> addIdr(total, pocket.principal) }
    val pockets = activePockets.sortedWith { a, b ->
        val first = a.details.target
        val second = b.details.target
        when {
            first != null && second != null -> compareRatios(b.principal, second, a.principal, first)
            first != null -> -1
            second != null -> 1
            else -> b.principal.compareTo(a.principal)
        }
    }
    val review = DashboardMetrics.review(snapshot.ledger, data.categories, snapshot.reviewedTransactions,
        data.cycle.inTimeZone(data.zone))
    val owedToYou = DashboardMetrics.debtPosition(snapshot.debts, DebtDirection.LEND)
    val youOwe = DashboardMetrics.debtPosition(snapshot.debts, DebtDirection.BORROW)
    private val openDebts = snapshot.debts.filter { it.remaining > 0L }
    val priorityDebt = openDebts.minWithOrNull(compareBy({ it.dueDate == null }, { it.dueDate }, { -it.remaining }, { it.id }))
    val activeBudgets = data.budgets.filter { it.progress.lifecycle == BudgetLifecycle.ACTIVE }
    val budgets = activeBudgets.filter {
        (it.stored.budget.schedule as? BudgetSchedule.Repeated)?.frequency in setOf(CycleFrequency.MONTHLY, CycleFrequency.PAYDAY)
    }
    val savingsRate = DashboardMetrics.savingsRate(data.cashflow)

    private val daysLeft = DateRange(data.today, data.cycle.endInclusive).dayCount
    private val elapsed = DateRange(data.cycle.start, data.today).inTimeZone(data.zone)
    private val expenses = snapshot.ledger.filter {
        it.details.transactionAt in elapsed &&
            ReportsAnalyticsEngine.includesBudgetExpense(it, data.categories[it.details.categoryId])
    }
    val safeToSpendToday = data.safeToSpend?.amountPerDay
    val executive by lazy {
        val excluded = snapshot.accounts.filter { !it.isArchived && it.details.isExcluded && it.details.group != AccountGroup.CREDIT_CARD }
        val remainingBudget = data.safeToSpend?.remainingBudget
        val flow = data.cashflow
        ExecutiveKpis(
            safeToSpend = safeToSpendToday,
            remainingBudget = remainingBudget,
            daysLeft = daysLeft,
            cycleProgress = data.cycle.start.daysUntil(data.today).toFloat() / data.cycle.dayCount,
            committedBills = committedBills,
            flow = flow,
            spendingShare = if (flow.income == 0L && flow.expense == 0L) null
                else (flow.expense.toDouble() / (flow.income.toDouble() + flow.expense.toDouble())).toFloat(),
            includedBalance = data.liquidBalance,
            excludedBalance = excluded.fold(0L) { sum, account -> addIdr(sum, account.balance) },
            excludedCount = excluded.size,
        )
    }
    val mascotMood by lazy {
        val today = expenses.filter { it.details.transactionAt.toLocalDateTime(data.zone).date == data.today }
        val todaySpending = today.fold(0L) { sum, entry -> addIdr(sum, entry.details.amount) }
        val current = safeToSpendToday ?: (balance.coerceAtLeast(0L) / daysLeft)
        val initial = current + (todaySpending / daysLeft).coerceAtMost(Long.MAX_VALUE - current)
        val onTrack = activeBudgets.none { it.progress.spentAmount > it.progress.effectiveLimit } &&
            (data.cashflow.income == 0L || data.cashflow.income >= data.cashflow.expense)
        MascotMoodResolver.resolve(todaySpending, current, initial, onTrack)
    }

    fun visible(config: DashboardWidgetConfig) = DashboardMetrics.visible(
        config, credit.accounts.size, upcoming.size, pockets.size, review.count, openDebts.isNotEmpty(), snapshot.pendingStagingCount,
    )
}


internal data class ExecutiveKpis(
    val safeToSpend: Long?,
    val remainingBudget: Long?,
    val daysLeft: Int,
    val cycleProgress: Float,
    val committedBills: Long,
    val flow: Cashflow,
    val spendingShare: Float?,
    val includedBalance: Long,
    val excludedBalance: Long,
    val excludedCount: Int,
)
