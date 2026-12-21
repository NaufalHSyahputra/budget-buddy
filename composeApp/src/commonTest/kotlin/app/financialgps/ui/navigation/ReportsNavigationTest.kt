package app.financialgps.ui.navigation

import app.financialgps.AppInfo
import app.financialgps.domain.DateRange
import app.financialgps.domain.TransactionType
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.transactions.ReportLedgerFilter
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReportsNavigationTest {
    @Test
    fun positionsAddBetweenTheFourEqualDestinations() {
        assertEquals("2.1.5", AppInfo.VERSION_NAME)
        assertEquals(24, AppInfo.VERSION_CODE)
        assertEquals(listOf("Home", "Transaction", null, "Reports", "More"), compactNavigationSlots.map { it?.label })
        assertEquals(listOf(MainTab.HOME, MainTab.TRANSACTIONS, null, MainTab.WALLETS, MainTab.MORE), simpleFinanceNavigationSlots)
    }

    @Test
    fun drillDownPassesLocalCalendarBoundariesAndTheSelectedScope() {
        val window = DateRange(LocalDate(2024, 3, 25), LocalDate(2024, 4, 24))
        val link = HistoryFilters(type = TransactionType.EXPENSE, wallet = 5, category = 10, dates = window,
            report = ReportLedgerFilter("Groceries", cashflowOnly = true))
        val filter = link.toQuery(TimeZone.of("Asia/Jakarta"))
        assertEquals(5L, filter.accountId)
        assertEquals(10L, filter.categoryId)
        assertEquals(TransactionType.EXPENSE, filter.type)
        assertEquals(Instant.parse("2024-03-24T17:00:00Z"), filter.period?.start)
        assertEquals(Instant.parse("2024-04-24T17:00:00Z"), filter.period?.endExclusive)
        assertTrue(filter.reportCashflowOnly)
        assertEquals("loan", HistoryFilters(dates = window, report = ReportLedgerFilter("Rani", debtId = "loan"))
            .toQuery(TimeZone.UTC).debtId)
    }
}
