package app.financialgps.data

import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.DateRange
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.NetBalanceCalculator
import app.financialgps.domain.PaydayRule
import app.financialgps.domain.ReportWindow
import app.financialgps.domain.ReportsAnalyticsEngine
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class ReportsStoreTest {
    @Test
    fun sqliteLedgerFeedsCashflowHistoryAndScopedDrillDown() {
        val directory = Files.createTempDirectory("budgetbuddy-reports").toFile()
        val today = LocalDate(2026, 12, 6)
        val zone = TimeZone.of("Asia/Jakarta")
        val now = Instant.parse("2026-11-25T02:00:00Z")
        val clock = object : Clock { override fun now() = now }
        try {
            val store = FinanceStore(directory.resolve("financial-gps.db").absolutePath, clock)
            val cash = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 1_000_000))
            val bank = store.createAccount(OpeningWallet(AccountDetails("BCA", AccountGroup.BANK)))
            val food = store.listCategories().single { it.name == "Food & Drinks" }.id
            val bill = Instant.parse("2026-11-26T04:00:00Z")
            val repay = Instant.parse("2026-11-27T04:00:00Z")
            val loanId = store.splitExpense(TransactionDetails(TransactionType.EXPENSE, 130_000, cash, categoryId = food,
                note = "Group lunch", transactionAt = bill), "Sari", 80_000)
            store.repayDebt(loanId, 35_000, bank, repay)
            val (_, feeId) = store.recordTransaction(TransactionDetails(
                TransactionType.TRANSFER, 50_000, cash, toAccountId = bank, adminFee = 2500, transactionAt = repay,
            ))
            val snapshot = store.snapshot()
            val window = ReportWindow().resolve(today, PaydayRule(25))
            val report = ReportsAnalyticsEngine.analyze(window, zone, snapshot.ledger, snapshot.categories)
            assertEquals(52_500L, report.summary.expense)
            assertEquals(0L, report.summary.income)
            val feeFilter = TransactionFilter(period = window.range.inTimeZone(zone), type = TransactionType.EXPENSE,
                accountId = cash, categoryIds = report.spendingCategories.last().ids, reportCashflowOnly = true)
            assertEquals(feeId, store.listTransactions(feeFilter).single().id)
            assertEquals(feeId, store.listTransactions(feeFilter.copy(keyword = "Bank Fees")).single().id)
            val debtEntries = store.listTransactions(TransactionFilter(window.range.inTimeZone(zone), debtId = loanId))
            assertEquals(3, debtEntries.size)
            assertEquals(setOf(cash, bank), debtEntries.map { it.details.accountId }.toSet())
            assertTrue(debtEntries.any { it.details.note == "Group lunch" && it.details.amount == 50_000L })

            val balance = NetBalanceCalculator.reconstruct(DateRange(LocalDate(2026, 11, 26), today), today, zone,
                snapshot.accounts, snapshot.ledger, snapshot.debts, snapshot.repayments)
            assertEquals(1_000_000L, balance.opening)
            assertEquals(947_500L, balance.current.netBalance)
            assertEquals(950_000L, balance.points.first().amount)
            assertEquals(947_500L, balance.points.last().amount)
        } finally {
            directory.deleteRecursively()
        }
    }
}
