package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class NetBalanceCalculatorTest {
    private val hidden = category(90, "Initial Balance", CategoryType.SYSTEM, system = true)
    private val food = category(91, "Food & Drinks")
    private val income = category(92, "Salary", CategoryType.INCOME)
    private val fees = category(93, "Transfer & Bank Fees")

    @Test
    fun subtractsOnlyUnpaidCreditAndOpenDebtWithoutLosingIntegerPrecision() {
        val accounts = listOf(
            account(1, 9_007_199_254_740_993L),
            account(2, 40, AccountGroup.SAVINGS),
            account(3, -200, AccountGroup.CREDIT_CARD),
            account(4, 99, AccountGroup.CREDIT_CARD),
        )
        val debts = listOf(
            debt("loan", DebtDirection.LEND, 200, 40, DebtStatus.PARTIAL),
            debt("loan2", DebtDirection.LEND, 900, 0, DebtStatus.WRITTEN_OFF),
            debt("borrowed", DebtDirection.BORROW, 100, 55, DebtStatus.PARTIAL),
            debt("borrowed2", DebtDirection.BORROW, 80, 80, DebtStatus.SETTLED),
        )
        val report = NetBalanceCalculator.calculate(accounts, debts)
        assertEquals(9_007_199_254_741_033L, report.walletsTotal)
        assertEquals(160L, report.owedToYouTotal)
        assertEquals(200L, report.creditPayLaterTotal)
        assertEquals(45L, report.youOweTotal)
        assertEquals(9_007_199_254_740_948L, report.netBalance)
    }

    @Test
    fun reconstructsExpensesIncomeFeesCreditPaymentsAndBothKindsOfDebt() {
        val entries = listOf(
            entry(1, hidden, 1_000_000, "2024-03-01", TransactionType.INCOME),
            entry(2, hidden, 200_000, "2024-03-01", TransactionType.INCOME, wallet = 2),
            entry(3, hidden, 100_000, "2024-03-01", wallet = 3),
            entry(4, food, 80_000, "2024-03-02"),
            entry(5, income, 100_000, "2024-03-03", TransactionType.INCOME),
            entry(6, null, 120_000, "2024-03-04", TransactionType.TRANSFER, to = 2, adminFee = 2500),
            entry(7, fees, 2500, "2024-03-04", parent = 6),
            entry(8, null, 100_000, "2024-03-05", TransactionType.TRANSFER, to = 3),
            entry(9, hidden, 200_000, "2024-03-06", debt = "lend", role = DebtEntryRole.INITIAL_LEND),
            entry(10, hidden, 80_000, "2024-03-07", TransactionType.INCOME, wallet = 2, debt = "lend", role = DebtEntryRole.COLLECT_LEND),
            entry(11, hidden, 50_000, "2024-03-08", TransactionType.INCOME, debt = "borrow", role = DebtEntryRole.INITIAL_BORROW),
            entry(12, hidden, 25_000, "2024-03-09", wallet = 2, debt = "borrow", role = DebtEntryRole.REPAY_BORROW),
            entry(13, food, 120_000, "2024-03-10", debt = "lend", role = DebtEntryRole.WRITE_OFF_EXPENSE),
            entry(14, food, 5000, "2024-03-11"),
        )
        val accounts = listOf(account(1, 642_500), account(2, 375_000), account(3, 0, AccountGroup.CREDIT_CARD))
        val debts = listOf(
            debt("lend", DebtDirection.LEND, 200_000, 80_000, DebtStatus.WRITTEN_OFF, 9),
            debt("borrow", DebtDirection.BORROW, 50_000, 25_000, DebtStatus.PARTIAL, 11),
        )
        val repayments = listOf(
            DebtRepayment("repayment1", "lend", 80_000, 2, 10, null, instant("2024-03-07")),
            DebtRepayment("repayment2", "borrow", 25_000, 2, 12, null, instant("2024-03-09")),
        )
        val report = NetBalanceCalculator.reconstruct(dates("2024-03-02", "2024-03-31"),
            LocalDate(2024, 3, 10), TimeZone.UTC, accounts, entries.reversed(), debts, repayments)
        assertEquals(1_100_000L, report.opening)
        assertEquals(listOf(1_020_000L, 1_120_000L, 1_117_500L, 1_117_500L, 1_117_500L, 1_117_500L,
            1_117_500L, 1_117_500L, 997_500L), report.points.map { it.amount })
        assertEquals(LocalDate(2024, 3, 10), report.points.last().date)
        assertEquals(992_500L, report.current.netBalance)
        assertEquals(-107_500L, report.change)
        assertEquals(9L, report.changePercent)
    }

    @Test
    fun crossingZeroCreditOnlyChangesNetByTheOverpayment() {
        val entries = listOf(
            entry(1, hidden, 100, "2024-03-01", TransactionType.INCOME),
            entry(2, hidden, 30, "2024-03-01", wallet = 2),
            entry(3, null, 50, "2024-03-02", TransactionType.TRANSFER, to = 2),
        )
        val report = NetBalanceCalculator.reconstruct(dates("2024-03-01", "2024-03-02"), LocalDate(2024, 3, 2), TimeZone.UTC,
            listOf(account(1, 50), account(2, 20, AccountGroup.CREDIT_CARD)), entries, emptyList(), emptyList())
        assertEquals(listOf(70L, 50L), report.points.map { it.amount })
        assertNull(report.changePercent)
    }

    private fun account(id: Long, balance: Long, group: AccountGroup = AccountGroup.BANK) =
        Account(id, AccountDetails("Wallet $id", group), balance, id, instant("2024-03-01"))

    private fun debt(id: String, direction: DebtDirection, principal: Long, repaid: Long, status: DebtStatus, source: Long? = null) =
        DebtRecord(id, direction, id, id, principal, repaid, status, 1, source, null, null, null,
            instant("2024-03-01"), instant("2024-03-10"))

    private fun instant(date: String) = Instant.parse("${date}T12:00:00Z")
}
