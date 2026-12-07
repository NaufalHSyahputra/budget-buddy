package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal data class WorkspaceCategoryTotal(
    val category: Category, val count: Int, val amount: Long, val share: Long, val previous: Long,
) {
    val delta get() = subtractIdr(amount, previous)
}

internal data class WorkspaceWalletSpend(val walletId: Long, val amount: Long)
internal data class WorkspaceReport(
    val categories: List<WorkspaceCategoryTotal>, val cycles: List<CashflowBucket>, val wallets: List<WorkspaceWalletSpend>,
)

internal fun workspaceReport(
    period: ReportPeriod, payday: PaydayRule, zone: TimeZone, entries: List<LedgerEntry>,
    categories: Map<Long, Category>, wallet: Long?, kind: TransactionType,
): WorkspaceReport {
    val eligible = entries.filter { entry ->
        (wallet == null || entry.details.accountId == wallet) &&
            ReportsAnalyticsEngine.includes(entry, categories[entry.details.categoryId])
    }.map { it to it.details.transactionAt.toLocalDateTime(zone).date }
    val current = eligible.filter { it.second in period.range }.map { it.first }
    fun grouped(list: List<LedgerEntry>) = list.filter { it.details.type == kind }.groupBy { it.details.categoryId }
    fun amount(list: List<LedgerEntry>?) = list.orEmpty().fold(0L) { sum, entry -> addIdr(sum, entry.details.amount) }
    val categoriesNow = grouped(current)
    val categoriesBefore = grouped(eligible.filter { it.second in period.previous }.map { it.first })
    val total = categoriesNow.values.fold(0L) { sum, list -> addIdr(sum, amount(list)) }
    val breakdown = (categoriesNow.keys + categoriesBefore.keys).mapNotNull { id ->
        val category = categories[id] ?: return@mapNotNull null
        val rows = categoriesNow[id]
        val value = amount(rows)
        WorkspaceCategoryTotal(category, rows.orEmpty().size, value,
            if (total == 0L) 0 else reportPercent(value.toULong(), total.toULong()), amount(categoriesBefore[id]))
    }.sortedWith(compareByDescending<WorkspaceCategoryTotal> { it.amount }
        .thenByDescending { it.previous }.thenBy { it.category.id })

    val recentCycles = generateSequence(PaydayCycleEngine.cycleFor(period.range.endInclusive, payday)) {
        PaydayCycleEngine.cycleFor(it.start.plusDays(-1), payday)
    }.take(6).toList().asReversed()
    val byCycle = eligible.groupBy { PaydayCycleEngine.cycleFor(it.second, payday).start }
    fun cycleAmount(date: LocalDate, type: TransactionType) =
        amount(byCycle[date].orEmpty().map { it.first }.filter { it.details.type == type })
    val trend = recentCycles.map {
        CashflowBucket(it, Cashflow(cycleAmount(it.start, TransactionType.INCOME), cycleAmount(it.start, TransactionType.EXPENSE)))
    }
    val wallets = current.filter { it.details.type == TransactionType.EXPENSE }.groupBy { it.details.accountId }.map {
        WorkspaceWalletSpend(it.key, amount(it.value))
    }.sortedWith(compareByDescending<WorkspaceWalletSpend> { it.amount }.thenBy { it.walletId })
    return WorkspaceReport(breakdown, trend, wallets)
}
