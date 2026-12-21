package app.financialgps.domain

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal data class CashflowBucket(val range: DateRange, val totals: Cashflow)
internal data class RecordedCashflow(val summary: Cashflow, val buckets: List<CashflowBucket>, val lastDaySpending: Long)
internal data class ReportCategory(val category: Category?, val ids: Set<Long>, val total: Long, val share: Long)
internal data class CategoryComparison(val category: Category, val previous: Long, val current: Long) {
    val delta: Long get() = subtractIdr(current, previous)
    val percent: Long? get() = when {
        previous > 0L -> reportPercent(delta.reportMagnitude(), previous.toULong())
        current > 0L -> null
        else -> 0L
    }
}

internal enum class InsightKind { SMALL_PURCHASES, TRANSFER_FEES, WEEKEND_PACE, CATEGORY_JUMP }
internal data class ReportInsight(val kind: InsightKind, val text: String)
internal data class ReportCashflow(
    val summary: Cashflow,
    val buckets: List<CashflowBucket>,
    val spendingCategories: List<ReportCategory>,
    val incomeCategories: List<ReportCategory>,
    val comparisons: List<CategoryComparison>,
    val insights: List<ReportInsight>,
    val transactionCount: Int,
)

internal object ReportsAnalyticsEngine {
    fun includes(entry: LedgerEntry, category: Category?): Boolean =
        entry.details.type != TransactionType.TRANSFER && !entry.countsAsDebtMovement && entry.details.recurringId == null && !entry.isAssetTransfer &&
            category?.isHidden == false && (!category.isSystem || entry.details.type == TransactionType.EXPENSE)

    fun includesBudgetExpense(entry: LedgerEntry, category: Category?): Boolean =
        entry.details.type == TransactionType.EXPENSE && !entry.details.excludeFromBudget && !entry.excludedFromCategoryBudgets && includes(entry, category)

    fun recordedCashflow(
        period: ReportPeriod,
        zone: TimeZone,
        ledger: List<LedgerEntry>,
        categories: Map<Long, Category>,
        wallet: Long? = null,
    ): RecordedCashflow = summarize(period, eligibleEntries(ledger, categories, zone, wallet).filter { it.date in period.range }.toList())

    fun analyze(
        period: ReportPeriod,
        zone: TimeZone,
        ledger: List<LedgerEntry>,
        categories: List<Category>,
        wallet: Long? = null,
    ): ReportCashflow {
        val byId = categories.associateBy(Category::id)
        val eligible = eligibleEntries(ledger, byId, zone, wallet).toList()
        val selected = eligible.filter { it.date in period.range }
        val previous = eligible.filter { it.date in period.previous }
        val recorded = summarize(period, selected)
        val spending = categoryTotals(selected, TransactionType.EXPENSE)
        val income = categoryTotals(selected, TransactionType.INCOME)
        val past = categoryTotals(previous, TransactionType.EXPENSE)
        val comparisons = compare(byId.values, spending, past)
        return ReportCashflow(
            recorded.summary,
            recorded.buckets,
            rank(spending, byId, recorded.summary.expense),
            rank(income, byId, recorded.summary.income),
            comparisons,
            insights(selected, period.range, byId, comparisons).take(3),
            selected.size,
        )
    }

    fun compareSpending(
        period: ReportPeriod, zone: TimeZone, ledger: List<LedgerEntry>, categories: List<Category>, wallet: Long?,
    ): List<CategoryComparison> {
        val eligible = eligibleEntries(ledger, categories.associateBy(Category::id), zone, wallet).toList()
        val current = categoryTotals(eligible.filter { it.date in period.range }, TransactionType.EXPENSE)
        val previous = categoryTotals(eligible.filter { it.date in period.previous }, TransactionType.EXPENSE)
        return compare(categories, current, previous)
    }

    private fun eligibleEntries(ledger: List<LedgerEntry>, categories: Map<Long, Category>, zone: TimeZone, wallet: Long?) =
        ledger.asSequence().filter {
            (wallet == null || it.details.accountId == wallet) && includes(it, categories[it.details.categoryId])
        }.map { DatedEntry(it, it.details.transactionAt.toLocalDateTime(zone).date) }

    private fun summarize(period: ReportPeriod, selected: List<DatedEntry>): RecordedCashflow =
        RecordedCashflow(
            totals(selected),
            period.buckets.map { bucket -> CashflowBucket(bucket, totals(selected.filter { it.date in bucket })) },
            totals(selected.filter { it.date == period.range.endInclusive }).expense,
        )

    private fun compare(categories: Collection<Category>, current: Map<Long, Long>, previous: Map<Long, Long>) =
        categories.filter { it.type == CategoryType.EXPENSE && (!it.isSystem || it.id in current || it.id in previous) }
            .map { CategoryComparison(it, previous[it.id] ?: 0L, current[it.id] ?: 0L) }
            .sortedWith(compareByDescending<CategoryComparison> { it.current }.thenByDescending { it.previous }.thenBy { it.category.id })

    private data class DatedEntry(val entry: LedgerEntry, val date: LocalDate) {
        val details get() = entry.details
        val amount get() = details.amount
    }

    private fun totals(entries: List<DatedEntry>): Cashflow {
        var income = 0L
        var spending = 0L
        for (item in entries) {
            if (item.details.type == TransactionType.INCOME) income = addIdr(income, item.amount)
            else spending = addIdr(spending, item.amount)
        }
        return Cashflow(income, spending)
    }

    private fun categoryTotals(entries: List<DatedEntry>, type: TransactionType): Map<Long, Long> = buildMap {
        for (item in entries) {
            val id = item.details.categoryId ?: continue
            if (item.details.type == type) put(id, addIdr(get(id) ?: 0L, item.amount))
        }
    }

    private fun rank(totals: Map<Long, Long>, categories: Map<Long, Category>, overall: Long): List<ReportCategory> {
        val ordered = totals.entries.sortedWith(compareByDescending<Map.Entry<Long, Long>> { it.value }.thenBy { it.key })
        val leading = ordered.take(5).map { (id, amount) ->
            ReportCategory(categories.getValue(id), setOf(id), amount, reportPercent(amount.toULong(), overall.toULong()))
        }
        val others = ordered.drop(5)
        if (others.isEmpty()) return leading
        val amount = others.fold(0L) { sum, item -> addIdr(sum, item.value) }
        return leading + ReportCategory(null, others.mapTo(mutableSetOf()) { it.key }, amount,
            reportPercent(amount.toULong(), overall.toULong()))
    }

    private fun insights(
        selected: List<DatedEntry>,
        range: DateRange,
        categories: Map<Long, Category>,
        comparisons: List<CategoryComparison>,
    ): List<ReportInsight> = buildList {
        val expenses = selected.filter { it.details.type == TransactionType.EXPENSE }
        val fees = expenses.filter { item ->
            item.entry.parentTransactionId != null || categories[item.details.categoryId]?.name?.let {
                it.equals("Admin Fee", true) || it.equals("Transfer & Bank Fees", true) || it.equals("Admin & Bank Fees", true)
            } == true
        }
        val small = expenses.filter { it.amount < 50_000L }
        if (small.size >= 5) add(ReportInsight(InsightKind.SMALL_PURCHASES,
            "${small.size} small purchases under Rp 50.000 added up to ${small.amountTotal().formatIdr()}."))
        if (fees.isNotEmpty()) {
            val count = fees.map { it.entry.parentTransactionId ?: it.entry.id }.distinct().size
            val noun = if (count == 1) "transfer" else "transfers"
            add(ReportInsight(InsightKind.TRANSFER_FEES, "Transfer & bank fees cost ${fees.amountTotal().formatIdr()} across $count $noun."))
        }
        if (expenses.isNotEmpty()) {
            val weekendDays = range.weekendDays()
            val weekdays = range.dayCount - weekendDays
            val weekends = expenses.filter { it.date.isWeekend() }.amountTotal()
            val weekdayTotal = subtractIdr(expenses.amountTotal(), weekends)
            if (weekendDays >= 2 && weekdays > 0 && weekdayTotal > 0 &&
                compareReportProducts(weekends, weekdays * 5, weekdayTotal, weekendDays * 7) >= 0
            ) {
                val ratio = (weekends.toDouble() / weekendDays) / (weekdayTotal.toDouble() / weekdays)
                val tenths = (ratio * 10).toLong().coerceAtLeast(14)
                val average = (weekends / weekendDays).formatIdr()
                add(ReportInsight(InsightKind.WEEKEND_PACE,
                    "Weekend spending averages $average per day, ${tenths / 10}.${tenths % 10}× the weekday pace."))
            }
        }
        val jump = comparisons.filter { it.previous > 0 && it.delta >= 50_000L && (it.percent ?: 0L) >= 25L }
            .maxWithOrNull(compareBy<CategoryComparison> { it.delta }.thenBy { it.percent }.thenByDescending { it.category.id })
        if (jump != null) add(ReportInsight(InsightKind.CATEGORY_JUMP,
            "${jump.category.name.categoryDisplayName()} spending is up ${jump.percent}% compared to last cycle."))
    }

    private fun List<DatedEntry>.amountTotal() = fold(0L) { sum, item -> addIdr(sum, item.amount) }

    private fun LocalDate.isWeekend() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

    private fun DateRange.weekendDays() = (dayCount / 7) * 2 + (0 until dayCount % 7).count { start.plusDays(it).isWeekend() }
}
