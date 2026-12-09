package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal data class AddedBudgetDraft(
    val title: String,
    val limit: Long,
    val start: LocalDate? = null,
    val end: LocalDate? = null,
    val excludeFromCategoryBudgets: Boolean = true,
) {
    init {
        require(title.isNotBlank() && limit > 0)
        require(start == null || end == null || start <= end) { "End date must follow the start date" }
    }
}

internal data class AddedBudget(val id: String, val draft: AddedBudgetDraft) {
    val categoryId: Long? get() = null

    fun entries(ledger: List<LedgerEntry>, zone: TimeZone): List<LedgerEntry> = ledger.filter {
        val details = it.details
        details.type == TransactionType.EXPENSE && details.addedBudgetId == id &&
            includes(details.transactionAt.toLocalDateTime(zone).date)
    }

    fun includes(date: LocalDate): Boolean =
        (draft.start == null || date >= draft.start) && (draft.end == null || date <= draft.end)
}

internal data class AddedBudgetProgress(val budget: AddedBudget, val entries: List<LedgerEntry>) {
    val spent: Long = entries.fold(0L) { sum, entry -> addIdr(sum, entry.details.amount) }
}
