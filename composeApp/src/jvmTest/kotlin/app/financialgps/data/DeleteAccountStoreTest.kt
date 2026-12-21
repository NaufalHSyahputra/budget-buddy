package app.financialgps.data

import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AssetDetails
import app.financialgps.domain.AssetType
import app.financialgps.domain.RecurringCadence
import app.financialgps.domain.RecurringSchedule
import app.financialgps.domain.RecurringSeries
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.domain.totalCashBalance
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class DeleteAccountStoreTest {
    private val now = Instant.parse("2026-12-08T01:00:00Z")
    private val zone = TimeZone.UTC
    private val date = LocalDate(2026, 12, 8)

    @Test
    fun emptyAccountsLeaveTombstonesAndArchiveKeepsLedgerAndRestoresCashBalance() = fixture { store ->
        val empty = store.bank("Empty", 0)
        val bank = store.bank("Main", 200_000)
        assertFalse(store.accountDeletion.hasLinks(empty))
        store.deleteAccount(empty)
        assertTrue(store.accountDeletion.hasLinks(bank))
        assertFailsWith<IllegalArgumentException> { store.deleteAccount(bank) }
        FinanceSchema.open(store.path.toString()).use { db ->
            assertEquals(now.toEpochMilliseconds(), db.longValue("SELECT deleted_at_epoch FROM accounts WHERE id = $empty"))
            assertEquals(1L, db.longValue("SELECT is_dirty FROM accounts WHERE id = $empty"))
        }
        val entries = store.listTransactions()
        store.removeAccount(bank, AccountRemoval.ARCHIVE)
        assertEquals(0L, store.walletCount.value)
        assertEquals(0L, totalCashBalance(store.listAccounts()))
        assertTrue(store.listAccounts().single().isArchived)
        assertEquals(entries, store.listTransactions())
        assertFailsWith<IllegalArgumentException> { store.adjustBalance(bank, 50L) }
        store.unarchiveAccount(bank)
        assertEquals(200_000L, totalCashBalance(store.listAccounts()))
        assertEquals(entries, store.listTransactions())
    }

    @Test
    fun moveAtomicallyReassignsTransactionsAssetsAndSchedulesWithoutSelfTransfers() = fixture { store ->
        val source = store.bank("First", 200_000)
        val target = store.bank("Retained", 100_000)
        val fee = store.transfer(source, target, 50_000, fee = 2_500).last()
        val category = store.listCategories().first { !it.isSystem && it.type.name == "EXPENSE" }.id
        val deposit = store.assetRepository.create(AssetDetails("Pocket", AssetType.SAVINGS_POCKET, date),
            20_000, null, source)
        val series = store.recurring.save(RecurringSeries(
            "", "Bill", null, TransactionType.EXPENSE, 30_000, source, category,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 8), date,
        ), zone)
        val before = totalCashBalance(store.listAccounts())
        store.removeAccount(source, AccountRemoval.MOVE, target)
        assertEquals(before, store.listAccounts().single().balance)
        assertEquals(target, store.snapshot().recurringSeries.single { it.id == series }.walletId)
        assertTrue(store.listTransactions().all { it.details.accountId == target && it.details.toAccountId == null })
        assertNull(store.listTransactions().single { it.id == fee }.parentTransactionId)
        FinanceSchema.open(store.path.toString()).use { db ->
            assertEquals(target, db.longValue("SELECT wallet_id FROM savings_investment_accounts WHERE id = '$deposit'"))
            FinanceSchema.validateBackup(db)
        }
    }

    @Test
    fun cascadeKeepsPeerBalancesAndTombstonesLinkedHistoryIncludingAssetsAndSchedules() = fixture { store ->
        val source = store.bank("Removing", 200_000)
        val peer = store.bank("Retained", 100_000)
        val posted = store.transfer(peer, source, 80_000, 2_500)
        val returned = store.transfer(source, peer, 30_000, 1_000)
        val expenseCategory = store.listCategories().first { !it.isSystem && it.type.name == "EXPENSE" }.id
        store.recurring.save(RecurringSeries("", "Bill", null, TransactionType.EXPENSE, 100, source,
            expenseCategory, RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 8), date), zone)
        store.assetRepository.create(AssetDetails("Pocket", AssetType.SAVINGS_POCKET, date), 10_000, null, source)
        val before = store.listAccounts().single { it.id == peer }.balance
        store.removeAccount(source, AccountRemoval.CASCADE)
        assertEquals(before, store.listAccounts().single().balance)
        val rows = store.listTransactions().associateBy { it.id }
        assertEquals(TransactionType.EXPENSE, rows.getValue(posted.first()).details.type)
        assertEquals(TransactionType.INCOME, rows.getValue(returned.first()).details.type)
        assertEquals("Move money (from deleted account Removing)", rows.getValue(posted.first()).details.note)
        assertNull(rows.getValue(posted.last()).parentTransactionId)
        assertNull(rows[returned.last()])
        assertTrue(store.snapshot().recurringSeries.isEmpty())
        assertTrue(store.snapshot().assetBook.holdings.isEmpty())
        FinanceSchema.open(store.path.toString()).use { db ->
            assertEquals(now.toEpochMilliseconds(), db.longValue("SELECT deleted_at_epoch FROM transactions WHERE id = ${returned.last()}"))
            FinanceSchema.validateBackup(db)
        }
    }

    @Test
    fun receiptRecipientMemoryAndFeeUseTheSameAtomicLedgerGate() = fixture { store ->
        val from = store.bank("From", 200_000)
        val to = store.bank("To", 0)
        val transfer = store.transfer(from, to, 100_000, 2_500)
        assertEquals(listOf(97_500L, 100_000L), store.listAccounts().map { it.balance })
        assertEquals(transfer.first(), store.listTransactions().single { it.id == transfer.last() }.parentTransactionId)
        val category = store.listCategories().first { !it.isSystem && it.type.name == "EXPENSE" }.id
        val entry = TransactionDetails(TransactionType.EXPENSE, 5_000, from, categoryId = category, transactionAt = now,
            title = "Repeat recipient", note = "First payment")
        assertFailsWith<IllegalArgumentException> { store.recordTransaction(entry.copy(accountId = 999L), zone, "1234567891") }
        assertNull(store.lookupReceiptRecipient("1234567891"))
        store.recordTransaction(entry, zone, "1234567890")
        assertEquals("Repeat recipient", store.lookupReceiptRecipient("1234567890")?.last_title)
        assertEquals(category, store.lookupReceiptRecipient("1234567890")?.last_category_id)
    }

    @Test
    fun upgradingFromVersionNinePreservesBalanceAndBackfillsHoldingLink() = fixture { store ->
        val wallet = store.bank("Before upgrade", 95_000)
        store.assetRepository.create(AssetDetails("Pocket", AssetType.SAVINGS_POCKET, date), 15_000, null, wallet)
        FinanceSchema.open(store.path.toString()).use { db ->
            db.removeAccountDetailsSchema()
            db.removeIntelligenceSchema()
            db.execSQL("DROP TABLE financial_preferences")
            db.execSQL("PRAGMA user_version = 9")
        }
        val upgraded = FinanceStore(store.path.toString(), clock)
        assertEquals(80_000L, upgraded.listAccounts().single().balance)
        assertNull(upgraded.listAccounts().single().details.accountNumber)
        assertTrue(upgraded.accountDeletion.hasLinks(wallet))
        FinanceSchema.open(store.path.toString()).use { db ->
            assertEquals(wallet, db.longValue("SELECT wallet_id FROM savings_investment_accounts"))
            FinanceSchema.validateBackup(db)
        }
    }

    private fun FinanceStore.bank(name: String, balance: Long) =
        createAccount(OpeningWallet(AccountDetails(name, AccountGroup.BANK), balance))

    private fun FinanceStore.transfer(from: Long, to: Long, amount: Long, fee: Long) =
        recordTransaction(TransactionDetails(TransactionType.TRANSFER, amount, from, to, note = "Move money",
            transactionAt = now, adminFee = fee), zone)

    private val clock = object : Clock { override fun now() = this@DeleteAccountStoreTest.now }

    private fun fixture(run: (FinanceStore) -> Unit) {
        val folder = Files.createTempDirectory("budgetbuddy-account-removal").toFile()
        try {
            run(FinanceStore(folder.resolve("finance.db").absolutePath, clock))
        } finally {
            folder.deleteRecursively()
        }
    }
}
