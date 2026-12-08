package app.financialgps.data

import app.financialgps.domain.*
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.*

class BillPaymentStoreTest {
    @Test
    fun paymentPersistsOneTransferAndBothBalances() {
        val directory = Files.createTempDirectory("budgetbuddy-bill-payment").toFile()
        try {
            val database = directory.resolve("test.db").absolutePath
            val store = FinanceStore(database)
            val bank = store.createAccount(OpeningWallet(AccountDetails("Bank", AccountGroup.BANK), 1_000_000))
            val card = store.createAccount(OpeningWallet(AccountDetails("PayLater", AccountGroup.CREDIT_CARD,
                creditLimit = 4_000_000, statementDay = 31, dueDay = 28, creditType = CreditAccountType.PAY_LATER), -250_000))
            val startingLedgerSize = store.listTransactions().size
            assertFailsWith<IllegalArgumentException> { store.recordBillPayment(card, card, 50_000, TimeZone.UTC) }
            assertFailsWith<IllegalArgumentException> { store.recordBillPayment(bank, card, 250_001, TimeZone.UTC) }
            assertEquals(startingLedgerSize, store.listTransactions().size)
            val id = store.recordBillPayment(bank, card, 200_000, TimeZone.UTC)
            val reopened = FinanceStore(database)
            val balances = reopened.listAccounts().associate { it.id to it.balance }
            assertEquals(mapOf(bank to 800_000L, card to -50_000L), balances)
            val ledger = reopened.listTransactions()
            assertEquals(startingLedgerSize + 1, ledger.size)
            val details = ledger.single { it.id == id }.details
            assertEquals(TransactionType.TRANSFER, details.type)
            assertEquals(bank, details.accountId)
            assertEquals(card, details.toAccountId)
            assertEquals(200_000L, details.amount)
        } finally {
            directory.deleteRecursively()
        }
    }
}
