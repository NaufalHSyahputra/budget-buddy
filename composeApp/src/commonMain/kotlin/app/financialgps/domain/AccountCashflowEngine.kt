package app.financialgps.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

data class Cashflow(val income: Long, val expense: Long) {
    val net: Long get() = subtractIdr(income, expense)
}

data class CreditUtilization(val debt: Long, val creditLimit: Long?) {
    init {
        require(debt >= 0 && (creditLimit == null || creditLimit > 0))
    }

    val fraction: Double? get() = creditLimit?.let { debt.toDouble() / it }
    val availableCredit: Long? get() = creditLimit?.let { (it - debt).coerceAtLeast(0) }
}

data class CreditCardDueAlert(
    val accountId: Long,
    val accountName: String,
    val statementDate: LocalDate,
    val dueDate: LocalDate,
    val amountDue: Long,
    val daysUntilDue: Int,
) {
    val isOverdue: Boolean get() = daysUntilDue < 0
}

object AccountCashflowEngine {
    fun totalLiquidBalance(accounts: Iterable<Account>): Long = accounts
        .filter { !it.isArchived && !it.details.isExcluded && it.details.group != AccountGroup.CREDIT_CARD }
        .fold(0L) { total, account -> addIdr(total, account.balance) }

    fun cycleCashflow(
        cycle: DateRange,
        zone: TimeZone,
        ledger: Iterable<LedgerEntry>,
        categories: Iterable<Category>,
        accountId: Long? = null,
    ): Cashflow {
        val visibleCategoryIds = categories.filter { !it.isSystem && !it.isHidden }.mapTo(mutableSetOf()) { it.id }
        val range = cycle.inTimeZone(zone)
        var income = 0L
        var expense = 0L
        for (entry in ledger) {
            val row = entry.details
            if (entry.countsAsDebtMovement || row.transactionAt !in range || row.categoryId !in visibleCategoryIds ||
                (accountId != null && row.accountId != accountId)
            ) continue
            when (row.type) {
                TransactionType.INCOME -> income = addIdr(income, row.amount)
                TransactionType.EXPENSE -> expense = addIdr(expense, row.amount)
                TransactionType.TRANSFER -> Unit
            }
        }
        return Cashflow(income, expense)
    }

    fun creditUtilization(account: Account): CreditUtilization {
        require(account.details.group == AccountGroup.CREDIT_CARD)
        return CreditUtilization(debtOf(account.balance), account.details.creditLimit)
    }

    fun dueAlerts(
        accounts: Iterable<Account>,
        ledger: Iterable<LedgerEntry>,
        today: LocalDate,
        zone: TimeZone,
        alertWindowDays: Int = 7,
    ): List<CreditCardDueAlert> {
        require(alertWindowDays >= 0)
        return accounts.mapNotNull { unpaidStatements(it, ledger, today, zone, alertWindowDays).firstOrNull() }
            .sortedWith(compareBy(CreditCardDueAlert::dueDate, CreditCardDueAlert::accountId))
    }

    internal fun unpaidStatements(
        account: Account,
        ledger: Iterable<LedgerEntry>,
        today: LocalDate,
        zone: TimeZone,
        alertWindowDays: Int,
    ): List<CreditCardDueAlert> {
        if (account.details.group != AccountGroup.CREDIT_CARD) return emptyList()
        val statementDay = account.details.statementDay ?: return emptyList()
        val dueDay = account.details.dueDay ?: return emptyList()
        val movements = ledger.asSequence()
            .filter { it.effectOn(account.id) != 0L }
            .sortedWith(compareBy({ it.details.transactionAt }, { it.createdAt }, { it.id }))
            .map { it.details.transactionAt.toLocalDateTime(zone).date to it.effectOn(account.id) }
            .takeWhile { (date, _) -> date <= today }
            .toList()
        val firstDate = movements.firstOrNull()?.first ?: return emptyList()

        val statements = ArrayDeque<UnpaidStatement>()
        var unpaid = 0L
        var balance = 0L
        var movementIndex = 0

        fun applyMovementsThrough(date: LocalDate) {
            while (movementIndex < movements.size && movements[movementIndex].first <= date) {
                val delta = movements[movementIndex++].second
                balance = addIdr(balance, delta)
                var payment = minOf(delta.coerceAtLeast(0L), unpaid)
                unpaid -= payment
                while (payment > 0L) {
                    val statement = statements.first()
                    val paid = minOf(payment, statement.remaining)
                    payment -= paid
                    statement.remaining -= paid
                    if (statement.remaining == 0L) statements.removeFirst()
                }
            }
        }

        var month = firstDate.firstOfMonth()
        while (month <= today.firstOfMonth()) {
            val closing = month.clampDay(statementDay)
            if (closing > today) break
            applyMovementsThrough(closing)
            val billed = debtOf(balance) - unpaid
            if (billed > 0) {
                val sameMonthDue = month.clampDay(dueDay)
                val due = if (sameMonthDue > closing) sameMonthDue else month.plus(1, DateTimeUnit.MONTH).clampDay(dueDay)
                statements.addLast(UnpaidStatement(closing, due, billed))
                unpaid = addIdr(unpaid, billed)
            }
            month = month.plus(1, DateTimeUnit.MONTH)
        }
        applyMovementsThrough(today)

        return statements.mapNotNull { statement ->
            val days = today.daysUntil(statement.due)
            if (days > alertWindowDays) null else CreditCardDueAlert(
                account.id, account.details.name, statement.closed, statement.due, statement.remaining, days,
            )
        }
    }

    private fun debtOf(balance: Long): Long = if (balance < 0) subtractIdr(0L, balance) else 0L

    private data class UnpaidStatement(val closed: LocalDate, val due: LocalDate, var remaining: Long)
}
