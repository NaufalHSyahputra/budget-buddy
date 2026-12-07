package app.financialgps.domain

import app.financialgps.data.TransactionFilter
import app.financialgps.data.matchesReportScope
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReportsAnalyticsEngineTest {
    private val zone = TimeZone.of("Asia/Jakarta")
    private val today = LocalDate(2024, 3, 5)
    private val march = ReportWindow().resolve(today, PaydayRule(1))
    private val food = category(1, "Food & Drinks")
    private val fees = category(2, "Transfer & Bank Fees")
    private val salary = category(3, "Salary", CategoryType.INCOME)
    private val opening = category(4, "Initial Balance", CategoryType.SYSTEM, system = true)
    private val manualFee = category(5, "Admin Fee", system = true)

    @Test
    fun paydayPresetsStepAcrossShortMonthsAndWeekendShifts() {
        assertEquals(dates("2024-02-25", "2024-03-24"), ReportWindow().resolve(today, PaydayRule(25)).range)
        assertEquals(dates("2024-03-01", "2024-03-31"), march.range)
        assertEquals(dates("2024-02-29", "2024-03-30"), ReportWindow().resolve(today, PaydayRule(31)).range)
        assertEquals(dates("2023-02-28", "2023-03-30"), ReportWindow().resolve(LocalDate(2023, 3, 1), PaydayRule(31)).range)
        assertEquals(dates("2024-04-01", "2024-04-29"),
            ReportWindow().resolve(LocalDate(2024, 4, 1), PaydayRule(31, WeekendAdjustment.NEXT_MONDAY)).range)

        val previous = ReportWindow(ReportPreset.LAST_CYCLE)
        assertEquals(dates("2024-01-31", "2024-02-28"), previous.resolve(today, PaydayRule(31)).range)
        assertTrue(previous.resolve(today, PaydayRule(31)).canStepForward)
        assertEquals(march.range, previous.step(1, today, PaydayRule(1)).resolve(today, PaydayRule(1)).range)
        assertEquals(ReportWindow(), ReportWindow().step(1, today, PaydayRule(1)))

        val three = ReportWindow(ReportPreset.THREE_CYCLES)
        assertEquals(3, three.resolve(today, PaydayRule(25)).buckets.size)
        assertEquals(dates("2023-12-25", "2024-03-24"), three.resolve(today, PaydayRule(25)).range)
        val six = ReportWindow(ReportPreset.SIX_CYCLES).step(-1, today, PaydayRule(25)).resolve(today, PaydayRule(25))
        assertEquals(6, six.buckets.size)
        assertEquals(dates("2023-08-25", "2024-02-24"), six.range)
    }

    @Test
    fun customWindowsStepByInclusiveSpanAndUseDailyBucketsForShortPeriods() {
        val selection = ReportWindow(ReportPreset.CUSTOM, custom = dates("2024-02-27", "2024-03-02"))
        assertEquals(5, selection.resolve(today, PaydayRule(1)).buckets.size)
        assertEquals(dates("2024-02-22", "2024-02-26"), selection.step(-1, today, PaydayRule(1)).custom)
        assertEquals(dates("2024-03-03", "2024-03-07"), selection.step(1, today, PaydayRule(1)).custom)
        assertFalse(ReportWindow(ReportPreset.CUSTOM, custom = dates("2024-03-24", "2024-03-30"))
            .resolve(today, PaydayRule(1)).canStepForward)
        assertEquals(march.range.endInclusive, march.buckets.last().endInclusive)
        assertEquals(march.range.dayCount, march.buckets.sumOf { it.dayCount })
    }

    @Test
    fun cashflowUsesLocalDatesAndExcludesPrincipalAndHiddenEntries() {
        val ledger = listOf(
            entry(1, salary, 1_000_000, "2024-03-01", TransactionType.INCOME),
            entry(2, food, 35_000, "2024-03-02"),
            entry(3, null, 200_000, "2024-03-03", TransactionType.TRANSFER, to = 2, adminFee = 2_500),
            entry(4, fees, 2_500, "2024-03-03", parent = 3),
            entry(5, opening, 50_000, "2024-03-01", TransactionType.INCOME),
            entry(6, opening, 60_000, "2024-03-01", role = DebtEntryRole.INITIAL_LEND),
            entry(7, food, 71_000, "2024-03-02", wallet = 2),
            entry(8, food, 1, "2024-02-29").let {
                it.copy(details = it.details.copy(transactionAt = Instant.parse("2024-02-29T17:00:00Z")))
            },
            entry(9, food, 10, "2024-03-04", role = DebtEntryRole.WRITE_OFF_EXPENSE),
            entry(10, manualFee, 2_000, "2024-03-04"),
        )
        val result = ReportsAnalyticsEngine.analyze(march, zone, ledger, listOf(food, fees, salary, opening, manualFee))
        assertEquals(Cashflow(1_000_000L, 110_511L), result.summary)
        assertEquals(result.summary.expense, result.buckets.sumOf { it.totals.expense })
        assertEquals(Cashflow(1_000_000L, 39_511L),
            ReportsAnalyticsEngine.analyze(march, zone, ledger, listOf(food, fees, salary, opening, manualFee), 1).summary)
        assertEquals(Cashflow(0L, 71_000L),
            ReportsAnalyticsEngine.analyze(march, zone, ledger, listOf(food, fees, salary, opening, manualFee), 2).summary)
        assertEquals("Transfer & bank fees cost Rp 4.500 across 2 transfers.",
            result.insights.single { it.kind == InsightKind.TRANSFER_FEES }.text)
    }

    @Test
    fun topFiveAndOtherCategoryIdsAreStableAndDrillDownMatchesGroupedTotal() {
        val categories = (1L..8L).map { category(it, "Category $it") }
        val entries = categories.map { entry(it.id, it, (9L - it.id) * 100_000, "2024-03-02") }
        val ordered = ReportsAnalyticsEngine.analyze(march, zone, entries.reversed(), categories).spendingCategories
        assertEquals((1L..5L).toList(), ordered.take(5).map { it.category?.id })
        val others = ordered.last()
        assertNull(others.category)
        assertEquals(600_000L, others.total)
        assertEquals(setOf(6L, 7L, 8L), others.ids)
        assertEquals(16L, others.share)
        val filter = TransactionFilter(categoryIds = others.ids, reportCashflowOnly = true)
        assertEquals(others.total, entries.filter {
            it.matchesReportScope(filter, categories.first { item -> item.id == it.details.categoryId }, null)
        }.sumOf { it.details.amount })
    }

    @Test
    fun smallPurchasesRequireFiveExpensesBelowFiftyThousand() {
        val entries = (1L..5L).map { entry(it, food, 49_999, "2024-03-04") }
        val result = ReportsAnalyticsEngine.analyze(march, zone, entries, listOf(food))
        assertEquals("5 small purchases under Rp 50.000 added up to Rp 249.995.", result.insights.single().text)
        val threshold = entries.dropLast(1) + entry(6, food, 50_000, "2024-03-04")
        assertTrue(ReportsAnalyticsEngine.analyze(march, zone, threshold, listOf(food)).insights.isEmpty())
    }

    @Test
    fun weekendPaceUsesCalendarDayDenominatorsAndExactBoundary() {
        val week = dates("2024-03-04", "2024-03-10")
        val period = ReportPeriod(week, dates("2024-02-26", "2024-03-03"), listOf(week), false)
        val weekday = entry(1, food, 100_000, "2024-03-04")
        val weekend = entry(2, food, 56_000, "2024-03-09")
        val result = ReportsAnalyticsEngine.analyze(period, zone, listOf(weekday, weekend), listOf(food))
        assertEquals("Weekend spending averages Rp 28.000 per day, 1.4× the weekday pace.", result.insights.single().text)
        assertTrue(ReportsAnalyticsEngine.analyze(period, zone, listOf(weekday, entry(2, food, 55_999, "2024-03-09")),
            listOf(food)).insights.isEmpty())
    }

    @Test
    fun categoryJumpNeedsTwentyFivePercentAndFiftyThousandAndReportsNewCategories() {
        val previous = entry(1, food, 200_000, "2024-02-15")
        val jump = entry(2, food, 250_000, "2024-03-06")
        val new = entry(3, fees, 500, "2024-03-05")
        val result = ReportsAnalyticsEngine.analyze(march, zone, listOf(previous, jump, new), listOf(food, fees))
        assertEquals(25L, result.comparisons.first().percent)
        assertNull(result.comparisons.last().percent)
        val unused = category(20, "Health")
        assertEquals(0L, ReportsAnalyticsEngine.compareSpending(march, zone, listOf(previous, jump, new),
            listOf(food, fees, unused), null).last().percent)
        assertTrue(result.insights.any { it.kind == InsightKind.CATEGORY_JUMP && "25%" in it.text })
        assertTrue(ReportsAnalyticsEngine.analyze(march, zone, listOf(previous, entry(2, food, 249_999, "2024-03-06")),
            listOf(food)).insights.isEmpty())
        assertTrue(ReportsAnalyticsEngine.analyze(march, zone, listOf(entry(1, food, 50_000, "2024-02-15"),
            entry(2, food, 75_000, "2024-03-06")), listOf(food)).insights.isEmpty())
    }

    @Test
    fun limitsTakeawaysToThreeInRuleOrder() {
        val entries = (1L..5L).map { entry(it, food, 10_000, "2024-03-04") } + listOf(
            entry(6, fees, 3_000, "2024-03-05", parent = 100),
            entry(7, food, 220_000, "2024-03-09"),
            entry(8, food, 200_000, "2024-02-15"),
        )
        assertEquals(listOf(InsightKind.SMALL_PURCHASES, InsightKind.TRANSFER_FEES, InsightKind.WEEKEND_PACE),
            ReportsAnalyticsEngine.analyze(march, zone, entries, listOf(food, fees)).insights.map { it.kind })
    }
}

internal fun dates(start: String, end: String) = DateRange(LocalDate.parse(start), LocalDate.parse(end))

internal fun category(id: Long, name: String, type: CategoryType = CategoryType.EXPENSE, system: Boolean = false) =
    Category(id, name, type, "indigo", "receipt", system, id)

internal fun entry(
    id: Long, category: Category?, amount: Long, date: String, type: TransactionType = TransactionType.EXPENSE,
    wallet: Long = 1L, to: Long? = null, parent: Long? = null, debt: String? = null,
    role: DebtEntryRole? = null, adminFee: Long = 0L,
) = LedgerEntry(
    id, TransactionDetails(type, amount, wallet, to, category?.id, transactionAt = Instant.parse("${date}T12:00:00Z"), adminFee = adminFee),
    parentTransactionId = parent, debtRecordId = debt, debtRole = role,
)
