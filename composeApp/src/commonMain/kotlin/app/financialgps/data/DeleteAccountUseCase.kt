package app.financialgps.data

import app.financialgps.data.sql.FinanceQueries
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.CategoryType
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.TransactionType
import kotlin.time.Instant

internal enum class AccountRemoval { EMPTY, ARCHIVE, MOVE, CASCADE }

internal class DeleteAccountUseCase(private val store: FinanceStore) {
    fun hasLinks(id: Long): Boolean = store.read { accountLinkedCount(id).executeAsOne() > 0L }

    fun execute(
        queries: FinanceQueries, account: Account, resolution: AccountRemoval, destination: Long?, now: Instant,
    ) = with(queries) {
        val id = account.id
        val at = now.toEpochMilliseconds()
        if (resolution == AccountRemoval.ARCHIVE) {
            setAccountArchived(1, id)
            return@with
        }

        val target = if (resolution == AccountRemoval.MOVE) {
            require(destination != null && destination != id) { "Choose a different account" }
            val replacement = with(store) { requireActiveAccount(destination) }
            if (recurringSeries().executeAsList().any { it.wallet_id == id.toString() && it.schedule_type == "INSTALLMENT" }) {
                require(replacement.details.group == AccountGroup.CREDIT_CARD) { "Installments must stay on a credit account" }
            }
            replacement.id
        } else null
        if (resolution == AccountRemoval.EMPTY) {
            require(accountLinkedCount(id).executeAsOne() == 0L) { "Account has linked records" }
        } else {
            val history = historyFor(account, target)
            with(store) { applyLedgerChanges(history.previous, history.replacements) }
            persistHistory(history, now)
        }

        if (target != null) {
            tombstoneCollapsedSchedules(at, id.toString(), target.toString())
            moveAccountSchedules(id.toString(), target.toString(), at)
            moveAccountAssets(target, at, id)
            removeCollapsedTemplates(id, target)
            moveAccountTemplates(id, target)
            moveAccountDebts(target.toString(), at, id.toString())
            moveAccountRepayments(target.toString(), id.toString())
            moveAccountRules(target.toString(), at, id.toString())
        } else {
            tombstoneAccountSchedules(at, id.toString())
            tombstoneAccountAssets(at, id)
            removeAccountTemplates(id)
        }
        tombstoneAccount(at, id)
    }

    fun repairSyncedHistory(queries: FinanceQueries, now: Instant) = with(queries) {
        for (account in deletedAccountsWithLiveEntries().executeAsList()) {
            // Preserve the live transfer leg when another device used a wallet while offline.
            // The sync write gate reconciles all balances after these ledger changes.
            persistHistory(historyFor(account.toDomain(), target = null), now)
        }
    }

    private fun FinanceQueries.historyFor(account: Account, target: Long?) =
        planAccountHistory(filteredTransactions(TransactionFilter()), account, target) { type ->
            with(store) { defaultCategory(
                if (type == TransactionType.INCOME) "Other Income" else "Others", "mauve", "package",
                type = CategoryType.valueOf(type.name),
            ) }
        }

    private fun FinanceQueries.persistHistory(history: AccountHistoryPlan, now: Instant) {
        history.detachedFees.forEach(::detachTransferFee)
        history.replacements.forEach { with(store) { updateLedger(it.id, it.details, now) } }
        history.tombstones.forEach { tombstoneTransaction(now.toEpochMilliseconds(), it) }
    }
}


internal data class AccountHistoryPlan(
    val previous: List<LedgerEntry>,
    val replacements: List<LedgerEntry>,
    val tombstones: Set<Long>,
    val detachedFees: Set<Long>,
)

internal fun planAccountHistory(
    ledger: List<LedgerEntry>, account: Account, target: Long?, fallback: (TransactionType) -> Long,
): AccountHistoryPlan {
    val id = account.id
    val affected = ledger.filter { it.details.accountId == id || it.details.toAccountId == id }
    val parents = affected.filter { it.details.type == TransactionType.TRANSFER }.associateBy(LedgerEntry::id)
    val rows = (affected + ledger.filter { it.parentTransactionId in parents.keys }).distinctBy(LedgerEntry::id)
    val tombstones = mutableSetOf<Long>()
    val detachedFees = mutableSetOf<Long>()
    val replacements = rows.mapNotNull { entry ->
        val details = entry.details
        val next = if (target != null) {
            val source = if (details.accountId == id) target else details.accountId
            val recipient = if (details.toAccountId == id) target else details.toAccountId
            val parent = entry.parentTransactionId?.let(parents::get)?.details
            if (parent != null && (parent.accountId == target || parent.toAccountId == target)) detachedFees += entry.id
            if (source == recipient) null else details.copy(accountId = source, toAccountId = recipient)
        } else if (details.type == TransactionType.TRANSFER) {
            val peer = checkNotNull(if (details.accountId == id) details.toAccountId else details.accountId)
            val type = if (details.toAccountId == peer) TransactionType.INCOME else TransactionType.EXPENSE
            val note = listOfNotNull(details.note?.takeIf(String::isNotBlank), "(from deleted account ${account.details.name})")
            details.copy(type = type, accountId = peer, toAccountId = null, categoryId = fallback(type),
                adminFee = 0L, note = note.joinToString(" "))
        } else {
            if (entry.parentTransactionId != null) detachedFees += entry.id
            details.takeIf { details.accountId != id }
        }
        if (next == null) {
            tombstones += entry.id
            null
        } else entry.copy(details = next, parentTransactionId = entry.parentTransactionId.takeUnless { entry.id in detachedFees })
    }
    return AccountHistoryPlan(rows, replacements, tombstones, detachedFees)
}
