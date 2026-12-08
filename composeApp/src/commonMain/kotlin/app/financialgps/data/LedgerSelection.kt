package app.financialgps.data

import app.financialgps.domain.Category
import app.financialgps.domain.LedgerEntry

internal sealed interface LedgerSelectionEdit {
    data class Category(val categoryId: Long) : LedgerSelectionEdit
    data class Wallet(val walletId: Long) : LedgerSelectionEdit
    data object Delete : LedgerSelectionEdit
}

internal fun isOrdinaryLedgerEntry(entry: LedgerEntry, category: Category?): Boolean =
    entry.parentTransactionId == null && entry.debtRole == null && entry.assetId == null && category?.isSystem != true

internal data class LedgerSelectionChanges(val removed: List<LedgerEntry>, val replacement: List<LedgerEntry>)

internal fun planLedgerSelection(
    rows: List<LedgerEntry>, fees: List<LedgerEntry>, edit: LedgerSelectionEdit,
): LedgerSelectionChanges = when (edit) {
    is LedgerSelectionEdit.Category -> LedgerSelectionChanges(emptyList(),
        rows.filter { it.details.categoryId != edit.categoryId }.map {
            it.copy(details = it.details.copy(categoryId = edit.categoryId))
        })
    is LedgerSelectionEdit.Wallet -> {
        val affected = rows + fees
        LedgerSelectionChanges(affected, affected.map { it.copy(details = it.details.copy(accountId = edit.walletId)) })
    }
    LedgerSelectionEdit.Delete -> LedgerSelectionChanges(rows + fees, emptyList())
}
