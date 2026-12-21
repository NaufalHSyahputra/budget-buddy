package app.financialgps.ui.home

import app.financialgps.data.FinanceSnapshot
import app.financialgps.domain.AppSettings
import app.financialgps.domain.CategoryType
import app.financialgps.domain.ReportsAnalyticsEngine
import app.financialgps.domain.TransactionType
import app.financialgps.domain.WeekendAdjustment
import app.financialgps.domain.category
import app.financialgps.domain.dates
import app.financialgps.domain.entry
import app.financialgps.ui.navigation.FinanceScreenData
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class HomeRecordedSpendingTest {
    @Test
    fun cycleToDateMatchesReportAcrossLocalMidnightAndExcludesFutureEntries() {
        val zone = TimeZone.of("Asia/Jakarta")
        val today = LocalDate(2024, 3, 5)
        val food = category(1, "Food")
        val fees = category(2, "Transfer & Bank Fees")
        val income = category(3, "Refund recorded as income", CategoryType.INCOME)
        val ledger = listOf(
            entry(1, food, 30_000, "2024-03-02", wallet = 2),
            entry(2, null, 100_000, "2024-03-05", TransactionType.TRANSFER, to = 2, adminFee = 2_500),
            entry(3, fees, 2_500, "2024-03-05", parent = 2),
            entry(4, food, 40_000, "2024-03-04").let {
                it.copy(details = it.details.copy(transactionAt = Instant.parse("2024-03-04T17:00:00Z")))
            },
            entry(5, food, 900_000, "2024-03-06").let {
                it.copy(details = it.details.copy(transactionAt = Instant.parse("2024-03-05T17:00:00Z")))
            },
            entry(6, income, 5_000, "2024-03-05", TransactionType.INCOME),
        )
        val categories = listOf(food, fees, income)
        val snapshot = FinanceSnapshot(emptyList(), categories, ledger, emptyList(), emptyList())
        val data = FinanceScreenData(snapshot, AppSettings(), today, zone)
        val window = data.recordedSpendingWindow()
        val home = data.recordedSpending(window)
        val report = ReportsAnalyticsEngine.analyze(window.resolve(today, data.paydayRule), zone, ledger, categories)

        assertEquals(dates("2024-03-01", "2024-03-05"), window.custom)
        assertEquals(72_500L, home.summary.expense)
        assertEquals(42_500L, home.lastDaySpending)
        assertEquals(report.summary, home.summary)
        assertEquals(report.buckets, home.buckets)
        assertEquals(today, home.buckets.last().range.endInclusive)
    }

    @Test
    fun shortMonthWeekendAdjustmentUsesTheSameBoundaryForTheHeroAndReportWindow() {
        val date = LocalDate(2024, 4, 29)
        val data = FinanceScreenData(FinanceSnapshot(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
            AppSettings(paydayDay = 30, weekendAdjustment = WeekendAdjustment.NEXT_MONDAY), date, TimeZone.UTC)

        assertEquals(dates("2024-04-01", "2024-04-29"), data.recordedSpendingWindow().custom)
        assertEquals(LocalDate(2024, 4, 30), data.nextCycle)
        assertEquals(1, data.dashboard.executive.daysLeft)
        assertEquals(0L, data.recordedSpending(data.recordedSpendingWindow()).summary.expense)
    }
}
