package app.financialgps.ui.navigation

import app.financialgps.data.FinanceSnapshot
import app.financialgps.data.estimateSpending
import app.financialgps.data.StoredBudget
import app.financialgps.domain.Account
import app.financialgps.domain.AccountCashflowEngine
import app.financialgps.domain.AppSettings
import app.financialgps.domain.BudgetEngine
import app.financialgps.domain.BudgetProgress
import app.financialgps.domain.Cashflow
import app.financialgps.domain.ReminderEngine
import app.financialgps.domain.CreditCardDueAlert
import app.financialgps.domain.Category
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.PaydayCycleEngine
import app.financialgps.domain.RecurringItem
import app.financialgps.domain.RecurringStatus
import app.financialgps.domain.addIdr
import app.financialgps.domain.AddedBudgetProgress
import app.financialgps.domain.projectedInstallment
import app.financialgps.domain.regularCreditLedger
import app.financialgps.domain.regularCreditBalance
import app.financialgps.domain.plusDays
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

internal class FinanceScreenData(
    val snapshot: FinanceSnapshot,
    settings: AppSettings,
    val today: LocalDate,
    val zone: TimeZone,
) {
    val activeAccounts = snapshot.accounts.filterNot(Account::isArchived)
    val favoriteWallets = activeAccounts.filter { it.id in snapshot.walletPreferences.favorites }
    val entryWallets = activeAccounts.sortedBy { it.id !in snapshot.walletPreferences.favorites }
    val defaultTransactionWallet = snapshot.walletPreferences.defaultWallet?.takeIf { id -> activeAccounts.any { it.id == id } }
    fun enabled(flag: app.financialgps.domain.FeatureFlag): Boolean = snapshot.assetBook.flags[flag] != false
    private val activeAccountIds = activeAccounts.mapTo(mutableSetOf(), Account::id)
    val accounts = snapshot.accounts.associateBy(Account::id)
    val categories = snapshot.categories.associateBy(Category::id)
    val paydayRule = settings.paydayRule
    val cycle = PaydayCycleEngine.cycleFor(today, paydayRule)
    val nextCycle = cycle.endInclusive.plusDays(1)
    val liquidBalance = AccountCashflowEngine.totalLiquidBalance(snapshot.accounts)
    val cashflow = AccountCashflowEngine.cycleCashflow(cycle, zone, snapshot.ledger, snapshot.categories)
    val regularCreditLedger = snapshot.ledger.regularCreditLedger(snapshot.recurringSeries)
    val regularCreditAccounts = snapshot.accounts.associate { it.id to it.regularCreditBalance(snapshot.recurringSeries) }
    val bills = ReminderEngine.bills(regularCreditAccounts.values.toList(), regularCreditLedger, today, zone)
    val due = bills.filter { it.inReminderWindow }.map { bill ->
        CreditCardDueAlert(bill.account.id, bill.account.details.name, today, bill.due, bill.amount, bill.days)
    }
    val loggedToday = ReminderEngine.loggedToday(snapshot.ledger, snapshot.categories, today, zone)
    val budgets = snapshot.budgets.mapNotNull { stored ->
        categories[stored.budget.categoryId]?.let { category ->
            BudgetSummary(stored, category, BudgetEngine.calculate(stored.budget, today, zone, snapshot.ledger))
        }
    }.sortedWith { a, b -> compareUsage(b.progress, a.progress) }

    val addedBudgets by lazy { snapshot.addedBudgets.map { AddedBudgetProgress(it, it.entries(snapshot.ledger, zone)) } }

    val spendingMethod = settings.spendingMethod
    val safeToSpend = if (enabled(app.financialgps.domain.FeatureFlag.SAFE_TO_SPEND)) snapshot.estimateSpending(settings, today, zone)
        else app.financialgps.domain.SpendingEstimate.Unavailable("Enable Daily Safe-to-Spend in Manage Features")

    val openRecurring by lazy {
        val active = snapshot.recurringSeries.filter { it.status == RecurringStatus.ACTIVE && it.walletId in activeAccountIds &&
            (it.destinationId == null || it.destinationId in activeAccountIds) &&
            (it.installment != null || enabled(app.financialgps.domain.FeatureFlag.RECURRING)) }.associateBy { it.id }
        snapshot.recurringOccurrences.filter { it.status.isOpen }.mapNotNull { occurrence ->
            active[occurrence.seriesId]?.let { RecurringItem(it, occurrence) }
        } + active.values.mapNotNull { series -> series.projectedInstallment(today)?.let { RecurringItem(series, it) } }
    }

    val dashboard by lazy { app.financialgps.ui.home.HomeDashboardData(this) }

    fun walletLedger(accountId: Long) =
        snapshot.ledger.filter { it.details.accountId == accountId || it.details.toAccountId == accountId }

    fun walletCashflow(accountId: Long): Cashflow {
        val range = cycle.inTimeZone(zone)
        var income = 0L
        var expense = 0L
        for (entry in walletLedger(accountId)) {
            if (entry.details.transactionAt !in range || !countsInCashflow(entry)) continue
            val effect = entry.effectOn(accountId)
            if (effect > 0) income = addIdr(income, effect)
            else expense = addIdr(expense, -effect)
        }
        return Cashflow(income, expense)
    }

    fun countsInCashflow(entry: LedgerEntry) = !entry.countsAsDebtMovement && categories[entry.details.categoryId]?.isSystem != true
}

internal data class BudgetSummary(val stored: StoredBudget, val category: Category, val progress: BudgetProgress)

private fun compareUsage(a: BudgetProgress, b: BudgetProgress): Int =
    compareRatios(a.spentAmount, a.effectiveLimit, b.spentAmount, b.effectiveLimit)

/** Compare nonnegative fractions using integer division so ranking also works near Long.MAX_VALUE. */
internal fun compareRatios(first: Long, firstLimit: Long, second: Long, secondLimit: Long): Int {
    var a = first
    var b = firstLimit
    var c = second
    var d = secondLimit
    var order = 1
    while (true) {
        val whole = (a / b).compareTo(c / d)
        if (whole != 0) return whole * order
        val remainderA = a % b
        val remainderB = c % d
        if (remainderA == 0L || remainderB == 0L) return remainderA.compareTo(remainderB) * order
        a = b
        b = remainderA
        c = d
        d = remainderB
        order = -order
    }
}
