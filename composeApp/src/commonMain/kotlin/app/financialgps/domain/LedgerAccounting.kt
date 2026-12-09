package app.financialgps.domain

internal fun transferFeeExpense(details: TransactionDetails, categoryId: Long): TransactionDetails? {
    if (details.adminFee == 0L) return null
    val note = details.note?.trim()?.takeIf(String::isNotEmpty)
    return TransactionDetails(
        TransactionType.EXPENSE, details.adminFee, details.accountId, categoryId = categoryId,
        note = if (note == null) "Transfer Fee" else "Transfer Fee: $note", transactionAt = details.transactionAt,
        excludeFromBudget = details.recurringId != null, recurringId = details.recurringId,
    )
}

internal fun balanceAfterLedgerChanges(
    balance: Long,
    walletId: Long,
    removed: List<LedgerEntry>,
    added: List<LedgerEntry>,
): Long {
    val increases = ArrayDeque<Long>()
    val decreases = ArrayDeque<Long>()
    for (delta in removed.map { -it.effectOn(walletId) } + added.map { it.effectOn(walletId) }) {
        if (delta > 0L) increases.addLast(delta)
        if (delta < 0L) decreases.addLast(-delta)
    }
    while (increases.isNotEmpty() && decreases.isNotEmpty()) {
        val positive = increases.removeFirst()
        val negative = decreases.removeFirst()
        if (positive > negative) increases.addFirst(positive - negative)
        if (negative > positive) decreases.addFirst(negative - positive)
    }
    return decreases.fold(increases.fold(balance, ::addIdr), ::subtractIdr)
}
