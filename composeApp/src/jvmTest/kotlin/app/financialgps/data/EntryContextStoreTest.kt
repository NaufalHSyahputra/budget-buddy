package app.financialgps.data

import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.MerchantMatch
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.ui.transactions.EntryRequest
import app.financialgps.ui.transactions.MerchantEntryContext
import app.financialgps.ui.transactions.TransactionEntrySubmission
import app.financialgps.ui.transactions.saveTransactionEntry
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Instant

class EntryContextStoreTest {
    @Test
    fun removingTheOriginAliasBeforeConfirmationPreventsAnInvalidMerchantEntry() {
        val folder = Files.createTempDirectory("budgetbuddy-entry-context").toFile()
        try {
            val store = FinanceStore(folder.resolve("entry.db").path)
            runBlocking { store.featureFlags.setEnabled(FeatureFlag.MERCHANTS, true) }
            val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 100_000))
            val category = store.listCategories().first { !it.isSystem && it.type.name == TransactionType.EXPENSE.name }
            store.intelligenceLocal.split("Kopi", "kopi satu")
            val merchant = assertIs<MerchantMatch.Confirmed>(store.intelligenceLocal.state(0).merchants.resolve("kopi satu")).merchant
            val request = EntryRequest(source = wallet, category = category.id,
                merchant = MerchantEntryContext(merchant.id, merchant.aliases.single()))
            val details = TransactionDetails(TransactionType.EXPENSE, 10_000, wallet, categoryId = category.id,
                note = "Coffee", transactionAt = Instant.parse("2026-12-22T09:00:00Z"), rawMerchant = merchant.aliases.single())
            store.intelligenceLocal.forget(merchant.id)
            assertFailsWith<IllegalArgumentException> {
                store.saveTransactionEntry(request, TransactionEntrySubmission(details, false, null), TimeZone.UTC)
            }
            assertEquals(100_000L, store.listAccounts().single().balance)
            assertEquals(0, store.listTransactions().count { it.details.type == TransactionType.EXPENSE })
        } finally {
            folder.deleteRecursively()
        }
    }
}
