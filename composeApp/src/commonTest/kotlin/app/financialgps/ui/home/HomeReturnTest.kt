package app.financialgps.ui.home

import app.financialgps.data.FinanceSnapshot
import app.financialgps.domain.Account
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AppSettings
import app.financialgps.domain.Category
import app.financialgps.domain.CategoryType
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.ui.navigation.FinanceScreenData
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeReturnTest {
    @Test
    fun returnPromptUsesRecordedActivityAndStaysDismissedForThatActivity() {
        val zone = TimeZone.UTC
        val lastRecorded = LocalDate(2026, 12, 5)
        val recordedAt = lastRecorded.atStartOfDayIn(zone)
        val wallet = Account(1, AccountDetails("Cash", AccountGroup.CASH), 10_000, 0, recordedAt)
        val category = Category(1, "Food", CategoryType.EXPENSE, "peach", "fork-knife", false, 0)
        val payment = LedgerEntry(1, TransactionDetails(TransactionType.EXPENSE, 500, wallet.id,
            categoryId = category.id, transactionAt = recordedAt))
        val snapshot = FinanceSnapshot(listOf(wallet), listOf(category), listOf(payment), emptyList(), emptyList())
        fun data(date: LocalDate, ledger: FinanceSnapshot = snapshot) = FinanceScreenData(ledger, AppSettings(), date, zone)

        assertNull(data(LocalDate(2026, 12, 11)).returnPromptDate(null))
        val afterGap = data(LocalDate(2026, 12, 12))
        assertEquals(lastRecorded, afterGap.returnPromptDate(null))
        assertNull(afterGap.returnPromptDate(lastRecorded))
        assertNull(data(LocalDate(2026, 12, 12), snapshot.copy(pendingStagingCount = 1)).returnPromptDate(null))
        assertEquals(listOf(payment), afterGap.snapshot.ledger)
        assertNull(data(LocalDate(2026, 12, 12), snapshot.copy(ledger = emptyList(), pendingStagingCount = 1)).returnPromptDate(null))
        assertNull(data(LocalDate(2026, 12, 12), snapshot.copy(accounts = listOf(wallet.copy(isArchived = true)))).returnPromptDate(null))
    }
}
