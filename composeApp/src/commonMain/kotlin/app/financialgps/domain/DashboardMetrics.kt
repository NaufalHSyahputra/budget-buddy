package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil

internal data class DashboardCredit(
    val accounts: List<Account>,
    val totalOwed: Long,
    val cashAfterBills: Long,
)

internal enum class UpcomingKind { CREDIT, BORROW, LEND, DEPOSIT, RECURRING }

internal data class DashboardUpcoming(
    val id: String,
    val kind: UpcomingKind,
    val title: String,
    val date: LocalDate,
    val amount: Long,
    val walletId: Long? = null,
)

internal data class DashboardDebtPosition(val amount: Long, val people: Int)

internal data class DashboardReview(val count: Int, val amount: Long, val allInOthers: Boolean)

internal object DashboardMetrics {
    fun liquidWallets(accounts: List<Account>) = accounts.filter {
        !it.isArchived && !it.details.isExcluded && it.details.group in setOf(AccountGroup.CASH, AccountGroup.BANK, AccountGroup.E_WALLET)
    }

    fun credit(accounts: List<Account>, liquidBalance: Long): DashboardCredit {
        val cards = accounts.filter { !it.isArchived && it.details.group == AccountGroup.CREDIT_CARD }
        val owed = cards.fold(0L) { total, account -> addIdr(total, AccountCashflowEngine.creditUtilization(account).debt) }
        return DashboardCredit(cards, owed, subtractIdr(liquidBalance, owed))
    }

    fun upcoming(
        credit: List<Account>, ledger: List<LedgerEntry>, debts: List<DebtRecord>,
        book: AssetBook, today: LocalDate, zone: TimeZone, recurring: List<RecurringItem> = emptyList(),
        includeAllRecurring: Boolean = false,
    ): List<DashboardUpcoming> {
        val bills = credit.filter { it.balance < 0L }.flatMap { card ->
            val statements = AccountCashflowEngine.unpaidStatements(card, ledger, today, zone, Int.MAX_VALUE)
            if (statements.isNotEmpty()) statements.map { bill ->
                DashboardUpcoming("${card.id}:${bill.statementDate}", UpcomingKind.CREDIT, card.details.name,
                    bill.dueDate, bill.amountDue, walletId = card.id)
            } else {
                val date = card.details.dueDay?.let { ReminderEngine.nextDue(today, it) }
                listOfNotNull(date?.let {
                    DashboardUpcoming(card.id.toString(), UpcomingKind.CREDIT, card.details.name, it,
                        AccountCashflowEngine.creditUtilization(card).debt, walletId = card.id)
                })
            }
        }
        val loans = debts.filter { it.remaining > 0 }.mapNotNull { debt ->
            val date = debt.dueDate ?: return@mapNotNull null
            val type = if (debt.direction == DebtDirection.BORROW) UpcomingKind.BORROW else UpcomingKind.LEND
            DashboardUpcoming(debt.id, type, debt.counterparty, date, debt.remaining)
        }
        val maturities = if (book.investmentsEnabled) book.holdings.mapNotNull { asset ->
            val maturity = asset.details.maturity
            if (asset.active && asset.details.type == AssetType.TIME_DEPOSIT && maturity != null) {
                DashboardUpcoming(asset.id, UpcomingKind.DEPOSIT, asset.details.name, maturity, asset.principal)
            } else null
        } else emptyList()
        val recurringBills = recurring.filter { includeAllRecurring || it.series.type == TransactionType.EXPENSE }.map { (series, item) ->
            DashboardUpcoming(item.id, UpcomingKind.RECURRING, series.title, item.date, item.expected, series.walletId)
        }
        return (bills + loans + maturities + recurringBills).filter { today.daysUntil(it.date) <= 30 }
            .sortedWith(compareBy({ it.date }, { it.kind }, { it.id }))
    }

    fun savingsRate(flow: Cashflow): Long? = if (flow.income <= 0) null else
        assetMultiplyDivide((flow.income - flow.expense).coerceAtLeast(0), 100L, flow.income, round = false)

    fun review(
        ledger: List<LedgerEntry>, categories: Map<Long, Category>, reviewed: Set<Long>, range: InstantRange,
    ): DashboardReview {
        val entries = ledger.filter { it.id !in reviewed && it.details.transactionAt in range &&
            it.needsCategoryReview(categories[it.details.categoryId]) }
        return DashboardReview(
            entries.size,
            entries.fold(0L) { total, entry -> addIdr(total, entry.details.amount) },
            entries.all { categories[it.details.categoryId]?.name?.trim().equals("Others", ignoreCase = true) },
        )
    }

    fun debtPosition(debts: List<DebtRecord>, direction: DebtDirection): DashboardDebtPosition {
        val open = debts.filter { it.direction == direction && it.remaining > 0L }
        return DashboardDebtPosition(open.fold(0L) { total, debt -> addIdr(total, debt.remaining) },
            open.map { it.normalized }.distinct().size)
    }

    fun visible(
        config: DashboardWidgetConfig, creditCount: Int, upcomingCount: Int, pocketCount: Int, reviewCount: Int, openDebt: Boolean,
        pendingStagingCount: Int = 0,
    ): Boolean = config.isEnabled && when (config.widget) {
        DashboardWidget.STAGING_INBOX -> pendingStagingCount > 0
        DashboardWidget.CREDIT_PAYLATER -> creditCount > 0
        DashboardWidget.UPCOMING_BILLS_MATURITIES -> upcomingCount > 0
        DashboardWidget.SAVINGS_GOALS -> pocketCount > 0
        DashboardWidget.NEEDS_REVIEW -> reviewCount > 0
        DashboardWidget.BORROW_LEND -> openDebt
        DashboardWidget.MY_WALLETS, DashboardWidget.CATEGORY_BUDGETS -> true
    }
}

internal fun LedgerEntry.needsCategoryReview(category: Category?): Boolean =
    details.type != TransactionType.TRANSFER && debtRole == null && !isAssetTransfer && parentTransactionId == null &&
        (details.categoryId == null || (category != null && !category.isHidden && !category.isSystem &&
            (category.name.trim().equals("Others", ignoreCase = true) ||
                category.name.trim().equals("Uncategorized", ignoreCase = true))))
