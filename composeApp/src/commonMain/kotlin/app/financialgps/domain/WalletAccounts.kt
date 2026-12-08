package app.financialgps.domain

import kotlin.time.Instant

internal val AccountGroup.isCashAccount: Boolean
    get() = this == AccountGroup.CASH || this == AccountGroup.BANK || this == AccountGroup.E_WALLET

internal fun totalCashBalance(accounts: Iterable<Account>): Long =
    AccountCashflowEngine.totalLiquidBalance(accounts.filter { it.details.group.isCashAccount })

internal fun billPayment(source: Account, destination: Account, amount: Long, at: Instant): TransactionDetails {
    require(source.details.group.isCashAccount) { "Choose a cash, bank, or e-wallet account" }
    require(destination.details.group == AccountGroup.CREDIT_CARD) { "Choose a credit account" }
    require(amount in 1..AccountCashflowEngine.creditUtilization(destination).debt) { "Enter an amount up to the unpaid balance" }
    return TransactionDetails(TransactionType.TRANSFER, amount, source.id, destination.id, transactionAt = at)
}
