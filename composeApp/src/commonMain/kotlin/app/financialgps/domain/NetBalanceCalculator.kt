package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.time.Instant

internal data class NetPosition(
    val walletsTotal: Long,
    val owedToYouTotal: Long,
    val creditPayLaterTotal: Long,
    val youOweTotal: Long,
    val savingsTotal: Long = 0L,
    val investmentsTotal: Long = 0L,
) {
    val have: Long get() = addIdr(addIdr(walletsTotal, owedToYouTotal), addIdr(savingsTotal, investmentsTotal))
    val owe: Long get() = addIdr(creditPayLaterTotal, youOweTotal)
    val netBalance: Long get() = subtractIdr(have, owe)
}

internal data class BalancePoint(val date: LocalDate, val amount: Long)
internal data class NetBalanceReport(val current: NetPosition, val opening: Long, val points: List<BalancePoint>) {
    val change: Long get() = subtractIdr(current.netBalance, opening)
    val changePercent: Long? get() = if (opening == 0L) null else reportPercent(change.reportMagnitude(), opening.reportMagnitude())
}

internal object NetBalanceCalculator {
    fun calculate(accounts: List<Account>, debts: List<DebtRecord>, book: AssetBook = AssetBook()): NetPosition = position(
        accounts, accounts.associate { it.id to it.balance }, debts, debts.associate { it.id to it.remaining },
        book.total(AssetGroup.SAVINGS), book.total(AssetGroup.INVESTMENT),
    )

    fun reconstruct(
        range: DateRange,
        today: LocalDate,
        zone: TimeZone,
        accounts: List<Account>,
        ledger: List<LedgerEntry>,
        debts: List<DebtRecord>,
        repayments: List<DebtRepayment>,
        book: AssetBook = AssetBook(),
    ): NetBalanceReport {
        val balances = accounts.associate { it.id to it.balance }.toMutableMap()
        val remaining = debts.associate { it.id to it.remaining }.toMutableMap()
        var savings = book.total(AssetGroup.SAVINGS)
        var investments = book.total(AssetGroup.INVESTMENT)
        val current = position(accounts, balances, debts, remaining, savings, investments)
        val events = events(ledger, debts, repayments, book)
        var nextEvent = 0
        fun reverseFrom(boundary: Instant): Long {
            while (nextEvent < events.size && events[nextEvent].at >= boundary) {
                val event = events[nextEvent++]
                event.wallets.forEach { (id, amount) ->
                    balances[id]?.let { balances[id] = subtractIdr(it, amount) }
                }
                event.debt?.let { (id, amount) ->
                    remaining[id]?.let { remaining[id] = subtractIdr(it, amount) }
                }
                event.asset?.let { (group, amount) ->
                    if (group == AssetGroup.SAVINGS) savings = subtractIdr(savings, amount)
                    else investments = subtractIdr(investments, amount)
                }
            }
            return position(accounts, balances, debts, remaining, savings, investments).netBalance
        }

        val end = minOf(range.endInclusive, today)
        val points = buildList {
            var date = end
            while (date >= range.start) {
                add(BalancePoint(date, reverseFrom(date.plusDays(1).atStartOfDayIn(zone))))
                date = date.plusDays(-1)
            }
        }.asReversed()
        return NetBalanceReport(current, reverseFrom(range.start.atStartOfDayIn(zone)), points)
    }

    fun creditOwed(balance: Long): Long = if (balance < 0) subtractIdr(0L, balance) else 0L

    private fun position(
        accounts: List<Account>, balances: Map<Long, Long>, debts: List<DebtRecord>, remaining: Map<String, Long>,
        savings: Long, investments: Long,
    ): NetPosition {
        var wallets = 0L
        var credit = 0L
        for (account in accounts) {
            val balance = balances.getValue(account.id)
            if (account.details.group == AccountGroup.CREDIT_CARD) credit = addIdr(credit, creditOwed(balance))
            else wallets = addIdr(wallets, balance)
        }
        var lent = 0L
        var borrowed = 0L
        for (debt in debts) {
            val amount = remaining.getValue(debt.id)
            if (debt.direction == DebtDirection.LEND) lent = addIdr(lent, amount)
            else borrowed = addIdr(borrowed, amount)
        }
        return NetPosition(wallets, lent, credit, borrowed, savings, investments)
    }

    private data class Event(
        val at: Instant,
        val order: Long,
        val wallets: List<Pair<Long, Long>> = emptyList(),
        val debt: Pair<String, Long>? = null,
        val asset: Pair<AssetGroup, Long>? = null,
    )

    private fun events(
        ledger: List<LedgerEntry>, debts: List<DebtRecord>, repayments: List<DebtRepayment>, book: AssetBook,
    ): List<Event> {
        val entriesById = ledger.associateBy(LedgerEntry::id)
        val debtsWithOpening = mutableSetOf<String>()
        val debtsWithWriteOff = mutableSetOf<String>()
        val paymentsByEntry = repayments.mapNotNull { payment -> payment.transactionId?.let { it to payment } }.toMap()
        val debtById = debts.associateBy(DebtRecord::id)
        return buildList {
            ledger.forEach { entry ->
                val details = entry.details
                val role = entry.debtRole
                val debt = entry.debtRecordId?.let(debtById::get)
                val change = if (debt == null) null else when (role) {
                    DebtEntryRole.INITIAL_LEND, DebtEntryRole.INITIAL_BORROW -> {
                        debtsWithOpening.add(debt.id)
                        debt.id to debt.principal
                    }
                    DebtEntryRole.COLLECT_LEND, DebtEntryRole.REPAY_BORROW ->
                        debt.id to -(paymentsByEntry[entry.id]?.amount ?: details.amount)
                    DebtEntryRole.WRITE_OFF_EXPENSE -> {
                        debtsWithWriteOff.add(debt.id)
                        debt.id to -details.amount
                    }
                    null -> null
                }
                add(Event(details.transactionAt, entry.id, buildList {
                    add(details.accountId to entry.effectOn(details.accountId))
                    details.toAccountId?.let { add(it to entry.effectOn(it)) }
                }, change))
            }

            // Older entries may only link to a debt or payment through the supporting table.
            debts.filterNot { it.id in debtsWithOpening }.forEach { debt ->
                val source = debt.sourceTransactionId?.let(entriesById::get)
                add(Event(source?.details?.transactionAt ?: debt.createdAt, source?.id ?: 0L, debt = debt.id to debt.principal))
            }
            repayments.forEach { payment ->
                val entry = payment.transactionId?.let(entriesById::get)
                if (entry?.debtRole == DebtEntryRole.COLLECT_LEND || entry?.debtRole == DebtEntryRole.REPAY_BORROW) return@forEach
                val debt = debtById[payment.debtId] ?: return@forEach
                val effects = if (entry != null) emptyList() else listOf(
                    payment.walletId to if (debt.direction == DebtDirection.LEND) payment.amount else -payment.amount,
                )
                add(Event(payment.paidAt, entry?.id ?: 0L, effects, debt.id to -payment.amount))
            }
            debts.filter { it.status == DebtStatus.WRITTEN_OFF && it.id !in debtsWithWriteOff }.forEach { debt ->
                add(Event(debt.updatedAt, Long.MAX_VALUE, debt = debt.id to -(debt.principal - debt.repaid)))
            }
            book.events.forEach { event ->
                if (event.group == AssetGroup.SAVINGS || book.investmentsEnabled) {
                    add(Event(event.at, event.id, asset = event.group to event.valueDelta))
                }
            }
        }.sortedWith(compareByDescending<Event> { it.at }.thenByDescending { it.order })
    }
}
