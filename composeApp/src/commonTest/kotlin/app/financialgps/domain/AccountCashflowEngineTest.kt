package app.financialgps.domain

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class AccountCashflowEngineTest {
    @Test
    fun liquidTotalCountsSignedBalancesAndForcesCardExclusion() {
        val accounts = listOf(
            account(1, AccountGroup.CASH, 1_000),
            account(2, AccountGroup.BANK, -200),
            account(3, AccountGroup.SAVINGS, 5_000, excluded = true),
            account(4, AccountGroup.CREDIT_CARD, -300),
        )
        assertEquals(800L, AccountCashflowEngine.totalLiquidBalance(accounts))
        assertEquals(0L, AccountCashflowEngine.totalLiquidBalance(emptyList()))
    }

    @Test
    fun cashflowFiltersLocalBoundsTransfersAndEverySystemEntry() {
        val categories = listOf(
            Category(1, "Initial Balance", CategoryType.SYSTEM, "indigo", "wallet", true, 0),
            Category(2, "Balance Correction", CategoryType.SYSTEM, "indigo", "wallet", true, 1),
            Category(3, "Admin Fee", CategoryType.EXPENSE, "sapphire", "receipt", true, 2),
            Category(4, "Lunch", CategoryType.EXPENSE, "peach", "fork-knife", false, 3),
            Category(5, "Salary", CategoryType.INCOME, "emerald", "money", false, 4),
        )
        val ledger = listOf(
            entry(TransactionType.INCOME, 900, "2024-04-30T17:00:00Z", category = 5),
            entry(TransactionType.EXPENSE, 200, "2024-05-01T16:59:59.999Z", account = 2, category = 4),
            entry(TransactionType.INCOME, 100, "2024-05-01T17:00:00Z", category = 5),
            entry(TransactionType.TRANSFER, 900, "2024-05-01T01:00:00Z", to = 2),
            entry(TransactionType.INCOME, 900, "2024-05-01T01:00:00Z", category = 1),
            entry(TransactionType.EXPENSE, 900, "2024-05-01T01:00:00Z", category = 2),
            entry(TransactionType.EXPENSE, 900, "2024-05-01T01:00:00Z", category = 3),
        )
        val period = range("2024-05-01", "2024-05-01")
        val zone = TimeZone.of("Asia/Jakarta")
        val summary = AccountCashflowEngine.cycleCashflow(period, zone, ledger, categories)
        assertEquals(Cashflow(900, 200), summary)
        assertEquals(700L, summary.net)
        assertEquals(Cashflow(0, 200), AccountCashflowEngine.cycleCashflow(period, zone, ledger, categories, accountId = 2))
    }

    @Test
    fun creditUtilizationSeparatesDebtLimitAndAvailableCredit() {
        val card = account(2, AccountGroup.CREDIT_CARD, -750, limit = 1_000)
        val utilization = AccountCashflowEngine.creditUtilization(card)
        assertEquals(750L, utilization.debt)
        assertEquals(250L, utilization.availableCredit)
        assertEquals(0.75, utilization.fraction)
        assertEquals(0L, AccountCashflowEngine.creditUtilization(card.copy(balance = -1_001)).availableCredit)
        assertEquals(0L, AccountCashflowEngine.creditUtilization(card.copy(balance = 50)).debt)
        assertNull(AccountCashflowEngine.creditUtilization(card.copy(details = card.details.copy(creditLimit = null))).fraction)
    }

    @Test
    fun cardAlertUsesUnpaidStatementRatherThanCurrentDebt() {
        val card = account(2, AccountGroup.CREDIT_CARD, -750, limit = 1_000, statement = 25, due = 5)
        val ledger = listOf(
            entry(TransactionType.EXPENSE, 600, "2024-04-25T16:59:59.999Z", account = 2, category = 4),
            entry(TransactionType.EXPENSE, 300, "2024-04-25T17:00:00Z", account = 2, category = 4),
            entry(TransactionType.TRANSFER, 150, "2024-04-28T03:00:00Z", to = 2),
        )
        val zone = TimeZone.of("Asia/Jakarta")
        fun alerts(date: String, movements: List<LedgerEntry> = ledger) =
            AccountCashflowEngine.dueAlerts(listOf(card), movements, day(date), zone)

        assertTrue(alerts("2024-04-27").isEmpty())
        val alert = alerts("2024-04-28").single()
        assertEquals(day("2024-04-25"), alert.statementDate)
        assertEquals(day("2024-05-05"), alert.dueDate)
        assertEquals(450L, alert.amountDue)
        assertEquals(7, alert.daysUntilDue)
        assertFalse(alert.isOverdue)
        assertEquals(0, alerts("2024-05-05").single().daysUntilDue)
        assertTrue(alerts("2024-05-06").single().isOverdue)
        val paid = ledger + entry(TransactionType.TRANSFER, 450, "2024-05-05T03:00:00Z", to = 2)
        assertTrue(alerts("2024-05-06", paid).isEmpty())
    }

    @Test
    fun overdueStatementsSurviveNewCutoffsAndPaymentsApplyOldestFirst() {
        val card = account(2, AccountGroup.CREDIT_CARD, -300, statement = 31, due = 5)
        val ledger = listOf(
            entry(TransactionType.EXPENSE, 300, "2024-02-29T04:00:00Z", account = 2, category = 4),
            entry(TransactionType.EXPENSE, 200, "2024-03-15T04:00:00Z", account = 2, category = 4),
            entry(TransactionType.INCOME, 200, "2024-04-01T04:00:00Z", account = 2, category = 5),
        )
        val alert = AccountCashflowEngine.dueAlerts(listOf(card), ledger, day("2024-04-01"), TimeZone.UTC).single()
        assertEquals(day("2024-02-29"), alert.statementDate)
        assertEquals(day("2024-03-05"), alert.dueDate)
        assertEquals(100L, alert.amountDue)
        assertTrue(alert.isOverdue)
    }

    @Test
    fun cardDueDatesClampIntoShortMonthsAndMissingMetadataDoesNotAlert() {
        val card = account(2, AccountGroup.CREDIT_CARD, -100, statement = 31, due = 30)
        val noDueDay = account(3, AccountGroup.CREDIT_CARD, -100, statement = 20)
        val ledger = listOf(
            entry(TransactionType.EXPENSE, 100, "2025-01-31T04:00:00Z", account = 2, category = 4),
            entry(TransactionType.EXPENSE, 100, "2025-01-31T04:00:00Z", account = 3, category = 4),
        )
        val alert = AccountCashflowEngine.dueAlerts(listOf(noDueDay, card), ledger, day("2025-02-22"), TimeZone.UTC).single()
        assertEquals(day("2025-02-28"), alert.dueDate)
    }

    private fun account(
        id: Long,
        group: AccountGroup,
        balance: Long,
        excluded: Boolean = false,
        limit: Long? = null,
        statement: Int? = null,
        due: Int? = null,
    ) = Account(
        id, AccountDetails("Wallet $id", group, isExcluded = excluded, creditLimit = limit, statementDay = statement, dueDay = due),
        balance, id, Instant.parse("2024-01-01T00:00:00Z"),
    )
}
