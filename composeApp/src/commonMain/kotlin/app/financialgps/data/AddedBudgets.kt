package app.financialgps.data

import app.financialgps.data.sql.Budgets
import app.financialgps.data.sql.FinanceQueries
import app.financialgps.domain.AddedBudget
import app.financialgps.domain.AddedBudgetDraft
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal fun Budgets.asAddedBudget() = AddedBudget(id.toString(), AddedBudgetDraft(
    requireNotNull(title), limit_amount, start_epoch?.asBudgetDate(), end_epoch?.asBudgetDate(),
    exclude_from_category_budgets != 0L,
))

internal fun FinanceQueries.activeAddedBudgets(): List<AddedBudget> = addedBudgets().executeAsList().map(Budgets::asAddedBudget)

internal fun FinanceQueries.saveAddedBudget(draft: AddedBudgetDraft, id: String?, now: Instant): String {
    val at = now.toEpochMilliseconds()
    val start = draft.start?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds()
    val end = draft.end?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds()
    val excluded = draft.excludeFromCategoryBudgets.toSqlFlag()
    if (id != null) {
        require(activeAddedBudgets().any { it.id == id }) { "This budget is no longer active" }
        updateAddedBudget(draft.limit, draft.title.trim(), start, end, excluded, at, id.toLong())
        return id
    }
    insertAddedBudget(draft.limit, at, at, draft.title.trim(), start, end, excluded)
    return lastId().executeAsOne().toString()
}

internal fun FinanceQueries.checkedAddedBudget(details: TransactionDetails, zone: TimeZone) {
    val id = details.addedBudgetId ?: return
    require(details.type == TransactionType.EXPENSE) { "Only expenses can be added to a budget" }
    require(activeAddedBudgets().any { it.id == id && it.includes(details.transactionAt.toLocalDateTime(zone).date) }) {
        "Choose a budget that includes the transaction date"
    }
}

private fun Long.asBudgetDate() = Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date
