package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.time.Instant

class RoadmapAccountingTest {
    private val now = Instant.parse("2026-12-06T05:00:00Z")
    private val day = LocalDate(2026, 12, 6)

    @Test
    fun transferFeeCreatesUpdatesAndRemovesOneLinkedExpense() {
        val bankAmount = 9_007_199_254_740_993L
        val transfer = TransactionDetails(TransactionType.TRANSFER, 200_000, 1, 2, note = "Top up", transactionAt = now, adminFee = 2_500)
        val initial = listOf(
            LedgerEntry(10, transfer),
            LedgerEntry(11, checkNotNull(transferFeeExpense(transfer, 3)), parentTransactionId = 10),
        )
        val created = initial.last()
        assertEquals(10L, created.parentTransactionId)
        assertEquals("Transfer Fee: Top up", created.details.note)
        assertEquals(3L, created.details.categoryId)
        assertEquals(now, created.details.transactionAt)
        assertEquals(2_500L, created.details.amount)
        val bankAfterCreation = balanceAfterLedgerChanges(bankAmount, 1, emptyList(), initial)
        assertEquals(bankAmount - 202_500, bankAfterCreation)
        assertEquals(200_000L, balanceAfterLedgerChanges(0, 2, emptyList(), initial))

        val edited = transfer.copy(amount = 300_000, accountId = 4, adminFee = 6_500, note = "Pay bill")
        val updated = listOf(initial.first().copy(details = edited), created.copy(details = checkNotNull(transferFeeExpense(edited, 3))))
        assertEquals(11L, updated.last().id)
        assertEquals(10L, updated.last().parentTransactionId)
        assertEquals("Transfer Fee: Pay bill", updated.last().details.note)
        assertEquals(bankAmount, balanceAfterLedgerChanges(bankAfterCreation, 1, initial, updated))
        assertEquals(193_500L, balanceAfterLedgerChanges(500_000, 4, initial, updated))
        assertEquals(300_000L, balanceAfterLedgerChanges(200_000, 2, initial, updated))

        val feeRemoved = updated.first().copy(details = edited.copy(adminFee = 0))
        assertNull(transferFeeExpense(feeRemoved.details, 3))
        assertEquals(200_000L, balanceAfterLedgerChanges(193_500, 4, updated, listOf(feeRemoved)))
        assertEquals(500_000L, balanceAfterLedgerChanges(193_500, 4, updated, emptyList()))
        assertEquals(0L, balanceAfterLedgerChanges(300_000, 2, updated, emptyList()))
    }

    @Test
    fun pureLoansAndSplitBillsMoveCashButOnlyPersonalShareCountsAsExpense() {
        val expenses = Category(9, "Food", CategoryType.EXPENSE, "peach", "fork-knife", false, 1)
        val lend = loanEntry(DebtDirection.LEND, principal = 175_000)
        val borrow = loanEntry(DebtDirection.BORROW, principal = 30_000)
        val personal = DebtAccounting.personalExpense(total = 250_000, lent = 175_000)
        val split = LedgerEntry(2, TransactionDetails(TransactionType.EXPENSE, personal, 1, categoryId = 9, transactionAt = now))
        val entries = listOf(lend, borrow, split)
        assertEquals(0L, DebtAccounting.personalExpense(250_000, 250_000))
        assertFails { DebtAccounting.personalExpense(250_000, 250_001) }
        assertEquals(280_000L, balanceAfterLedgerChanges(500_000, 1, emptyList(), entries))
        assertEquals(Cashflow(0, 75_000), AccountCashflowEngine.cycleCashflow(DateRange(day, day), TimeZone.UTC, entries, listOf(expenses)))
        val budget = Budget(9, BudgetSchedule.OneTime(DateRange(day, day)), BudgetTerms(300_000))
        assertEquals(75_000L, BudgetEngine.calculate(budget, day, TimeZone.UTC, entries).spentAmount)
    }

    @Test
    fun repaymentsClampAndWriteOffsAttributeExpenseWithoutMovingCashAgain() {
        val receivable = DebtRecord("r", DebtDirection.LEND, "Budi", "budi", 175_000, 50_000,
            DebtStatus.PARTIAL, 1, 2, 9, null, null, now, now)
        assertEquals(125_000L, receivable.remaining)
        assertEquals(10_000L, DebtAccounting.repayment(receivable, 10_000))
        assertEquals(125_000L, DebtAccounting.repayment(receivable, Long.MAX_VALUE))
        assertFails { DebtAccounting.repayment(receivable.copy(status = DebtStatus.SETTLED), 1) }
        assertEquals(9L, DebtAccounting.writeOffCategory(receivable, 10))
        assertEquals(10L, DebtAccounting.writeOffCategory(receivable.copy(linkedCategoryId = null), 10))
        assertFails { DebtAccounting.writeOffCategory(receivable.copy(direction = DebtDirection.BORROW), 10) }

        val writeOff = LedgerEntry(
            3, TransactionDetails(TransactionType.EXPENSE, receivable.remaining, 1, categoryId = 9, transactionAt = now),
            debtRecordId = receivable.id, debtRole = DebtEntryRole.WRITE_OFF_EXPENSE,
        )
        val repayment = loanEntry(DebtDirection.LEND, principal = 50_000, initial = false)
        assertEquals(325_000L, balanceAfterLedgerChanges(275_000, 1, emptyList(), listOf(writeOff, repayment)))
        assertEquals(Cashflow(0, 125_000), AccountCashflowEngine.cycleCashflow(DateRange(day, day), TimeZone.UTC, listOf(writeOff, repayment),
            listOf(Category(9, "Food", CategoryType.EXPENSE, "peach", "fork-knife", false, 1))))
    }

    private fun loanEntry(direction: DebtDirection, principal: Long, initial: Boolean = true): LedgerEntry {
        val (type, role) = DebtAccounting.movement(direction, initial)
        return LedgerEntry(1, TransactionDetails(type, principal, 1, categoryId = 1, transactionAt = now), debtRecordId = "r", debtRole = role)
    }
}
