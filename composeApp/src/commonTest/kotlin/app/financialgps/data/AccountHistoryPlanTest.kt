package app.financialgps.data

import app.financialgps.domain.Account
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.domain.balanceAfterLedgerChanges
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class AccountHistoryPlanTest {
    private val now = Instant.fromEpochMilliseconds(9)
    private val account = Account(2, AccountDetails("Old bank", AccountGroup.BANK), 172, 0, now)

    @Test
    fun cascadePreservesBothDirectionsAndTheSurvivingFee() {
        val outgoing = LedgerEntry(1, TransactionDetails(TransactionType.TRANSFER, 100, 1, 2,
            note = "Lunch", transactionAt = now, adminFee = 3))
        val fee = LedgerEntry(2, TransactionDetails(TransactionType.EXPENSE, 3, 1, categoryId = 4, transactionAt = now),
            parentTransactionId = 1)
        val incoming = LedgerEntry(3, TransactionDetails(TransactionType.TRANSFER, 25, 2, 3, transactionAt = now, adminFee = 2))
        val removedFee = LedgerEntry(4, TransactionDetails(TransactionType.EXPENSE, 2, 2, categoryId = 4, transactionAt = now),
            parentTransactionId = 3)
        val plan = planAccountHistory(listOf(outgoing, fee, incoming, removedFee), account, null) {
            if (it == TransactionType.INCOME) 7 else 8
        }
        assertEquals(setOf(4L), plan.tombstones)
        assertEquals(setOf(2L, 4L), plan.detachedFees)
        val expense = plan.replacements.single { it.id == 1L }.details
        val income = plan.replacements.single { it.id == 3L }.details
        assertEquals(TransactionType.EXPENSE, expense.type)
        assertEquals("Lunch (from deleted account Old bank)", expense.note)
        assertEquals(now, expense.transactionAt)
        assertEquals(TransactionType.INCOME, income.type)
        assertEquals(25L, income.amount)
        assertEquals(7L, income.categoryId)
        assertEquals(700L, balanceAfterLedgerChanges(700, 1, plan.previous, plan.replacements))
        assertEquals(232L, balanceAfterLedgerChanges(232, 3, plan.previous, plan.replacements))
    }

    @Test
    fun movingCollateralTransferOntoItsPeerRetainsTheFeeWithoutASelfTransfer() {
        val transfer = LedgerEntry(1, TransactionDetails(TransactionType.TRANSFER, 50, 2, 3,
            transactionAt = now, adminFee = 2))
        val fee = LedgerEntry(2, TransactionDetails(TransactionType.EXPENSE, 2, 2, categoryId = 4, transactionAt = now),
            parentTransactionId = 1)
        val plan = planAccountHistory(listOf(transfer, fee), account, 3L) { error("Move must preserve categories") }
        assertEquals(setOf(1L), plan.tombstones)
        val remainder = plan.replacements.single()
        assertEquals(3L, remainder.details.accountId)
        assertNull(remainder.parentTransactionId)
        assertEquals(148L, balanceAfterLedgerChanges(200, 3, plan.previous, plan.replacements))
    }
}
