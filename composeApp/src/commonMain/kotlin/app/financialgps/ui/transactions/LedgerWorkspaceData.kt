package app.financialgps.ui.transactions

import app.financialgps.data.matchesKeyword
import app.financialgps.data.matchesReportScope
import app.financialgps.domain.Cashflow
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.RecurringItem
import app.financialgps.domain.TransactionType
import app.financialgps.domain.addIdr
import app.financialgps.ui.navigation.FinanceScreenData
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus

internal enum class LedgerTypeFilter(val label: String, val type: TransactionType? = null) {
    ALL("All"), EXPENSES("Expenses", TransactionType.EXPENSE), INCOME("Income", TransactionType.INCOME),
    TRANSFERS("Transfers", TransactionType.TRANSFER), PROJECTED("Projected"),
}

internal data class LedgerFilterSummary(val count: Int, val inflow: Long, val outflow: Long) {
    val net: Long get() = inflow - outflow
}

internal fun ledgerFilterSummary(
    entries: List<LedgerEntry>, recurring: List<RecurringItem>, wallet: Long?, booked: Cashflow,
): LedgerFilterSummary {
    if (recurring.isEmpty()) return LedgerFilterSummary(entries.size, booked.income, booked.expense)
    var inflow = booked.income
    var outflow = booked.expense
    for ((series, occurrence) in recurring) {
        when {
            wallet != null && series.destinationId == wallet -> inflow = addIdr(inflow, occurrence.expected)
            wallet != null && series.walletId != wallet -> Unit
            series.type == TransactionType.INCOME -> inflow = addIdr(inflow, occurrence.expected)
            series.type == TransactionType.EXPENSE || wallet != null -> outflow = addIdr(outflow, occurrence.expected)
        }
    }
    return LedgerFilterSummary(entries.size + recurring.size, inflow, outflow)
}

internal fun FinanceScreenData.workspaceEntries(filters: HistoryFilters): List<LedgerEntry> {
    val query = filters.toQuery(zone)
    val debtSource = filters.report?.debtId?.let { id -> snapshot.debts.firstOrNull { it.id == id }?.sourceTransactionId }
    return snapshot.ledger.filter { row ->
        val details = row.details
        (filters.type == null || row.ledgerType == filters.type) &&
            (filters.wallet == null || filters.wallet == details.accountId || filters.wallet == details.toAccountId) &&
            (filters.category == null || details.categoryId == filters.category) &&
            (query.period == null || details.transactionAt in query.period) &&
            row.matchesReportScope(query, categories[details.categoryId], debtSource, snapshot.reviewedTransactions) &&
            (row.matchesKeyword(query.keyword, { accounts[it]?.details?.name }, { categories[it]?.name }) ||
                details.rawMerchant?.contains(query.keyword ?: "", ignoreCase = true) == true)
    }
}

internal fun FinanceScreenData.workspaceProjections(filters: HistoryFilters): List<RecurringItem> {
    if (filters.report != null) return emptyList()
    val end = today.plus(DatePeriod(days = 14))
    val query = filters.keyword.trim()
    return openRecurring.filter { (series, occurrence) ->
        occurrence.date <= end && (filters.dates == null || occurrence.date in filters.dates) &&
            (filters.wallet == null || filters.wallet == series.walletId || filters.wallet == series.destinationId) &&
            (filters.category == null || filters.category == series.categoryId) &&
            (query.isBlank() || sequenceOf(series.title, series.notes, series.matchedRawName,
                categories[series.categoryId]?.name, accounts[series.walletId]?.details?.name,
                accounts[series.destinationId]?.details?.name).any { it?.contains(query, ignoreCase = true) == true })
    }.sortedWith(compareBy({ it.occurrence.date }, { it.series.title }, { it.occurrence.id }))
}
