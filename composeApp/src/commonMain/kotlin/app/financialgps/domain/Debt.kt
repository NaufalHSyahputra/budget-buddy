package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlin.time.Instant

enum class DebtDirection { LEND, BORROW }
enum class DebtStatus { OPEN, PARTIAL, SETTLED, WRITTEN_OFF }
enum class DebtEntryRole { INITIAL_LEND, INITIAL_BORROW, COLLECT_LEND, REPAY_BORROW, WRITE_OFF_EXPENSE }

data class DebtRecord(
    val id: String,
    val direction: DebtDirection,
    val counterparty: String,
    val normalized: String,
    val principal: Long,
    val repaid: Long,
    val status: DebtStatus,
    val walletId: Long,
    val sourceTransactionId: Long?,
    val linkedCategoryId: Long?,
    val dueDate: LocalDate?,
    val note: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val isOpen: Boolean get() = status == DebtStatus.OPEN || status == DebtStatus.PARTIAL
    val remaining: Long get() = if (isOpen) principal - repaid else 0L
}

data class DebtRepayment(
    val id: String,
    val debtId: String,
    val amount: Long,
    val walletId: Long,
    val transactionId: Long?,
    val note: String?,
    val paidAt: Instant,
)

object DebtAccounting {
    fun personalExpense(total: Long, lent: Long): Long {
        require(lent in 1..total)
        return total - lent
    }

    fun repayment(record: DebtRecord, requested: Long): Long {
        require(record.isOpen && requested > 0)
        return minOf(requested, record.remaining)
    }

    fun writeOffCategory(record: DebtRecord, othersCategoryId: Long): Long {
        require(record.direction == DebtDirection.LEND && record.isOpen)
        return record.linkedCategoryId ?: othersCategoryId
    }

    fun movement(direction: DebtDirection, initial: Boolean): Pair<TransactionType, DebtEntryRole> = when {
        initial && direction == DebtDirection.LEND -> TransactionType.EXPENSE to DebtEntryRole.INITIAL_LEND
        initial -> TransactionType.INCOME to DebtEntryRole.INITIAL_BORROW
        direction == DebtDirection.LEND -> TransactionType.INCOME to DebtEntryRole.COLLECT_LEND
        else -> TransactionType.EXPENSE to DebtEntryRole.REPAY_BORROW
    }
}
