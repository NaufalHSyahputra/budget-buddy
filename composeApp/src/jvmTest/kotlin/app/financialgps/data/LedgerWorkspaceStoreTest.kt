package app.financialgps.data

import app.financialgps.domain.*
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.Instant

class LedgerWorkspaceStoreTest {
    private val date = Instant.parse("2026-12-07T12:00:00Z")

    @Test
    fun selectsCanonicalUuidKeysAndCommitsBulkTransfersWithTheirFees() = withStore { store ->
        val source = wallet(store, "Source", 200_000)
        val destination = wallet(store, "Destination", 0)
        val alternate = wallet(store, "Alternate", 150_000)
        val food = category(store, "Food & Drinks")
        val groceries = category(store, "Groceries")
        val first = store.recordTransaction(expense(source, food, 30_000, "Store")).first()
        val second = store.recordTransaction(expense(source, food, 10_000, "Bakery")).first()
        val transfer = store.recordTransaction(TransactionDetails(TransactionType.TRANSFER, 50_000, source,
            destination, transactionAt = date, adminFee = 2_500))
        val identities = store.snapshot().transactionIdentities
        val keys = setOf(identities.getValue(first), identities.getValue(second))
        assertTrue(identities.values.all { it.matches(Regex("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")) })

        fun balance(id: Long) = store.listAccounts().first { it.id == id }.balance
        store.editLedgerSelection(keys, LedgerSelectionEdit.Category(groceries))
        assertEquals(listOf(groceries, groceries), store.listTransactions().filter { it.id == first || it.id == second }
            .map { it.details.categoryId })
        assertEquals(107_500L, balance(source))
        val selection = keys + identities.getValue(transfer.first())
        assertFailsWith<IllegalArgumentException> {
            store.editLedgerSelection(selection, LedgerSelectionEdit.Wallet(destination))
        }
        assertEquals(107_500L, balance(source))
        assertEquals(50_000L, balance(destination))
        store.editLedgerSelection(selection, LedgerSelectionEdit.Wallet(alternate))
        assertEquals(200_000L, balance(source))
        assertEquals(57_500L, balance(alternate))
        assertEquals(alternate, store.listTransactions().first { it.id == transfer.last() }.details.accountId)
        store.editLedgerSelection(selection, LedgerSelectionEdit.Delete)
        assertEquals(150_000L, balance(alternate))
        assertEquals(0L, balance(destination))
        assertFalse(transfer.any { it in store.snapshot().transactionIdentities })
        assertTrue(store.listTransactions().none { it.id == first || it.id == second || it.id in transfer })
    }

    @Test
    fun queriesPreviewAndAppliesOnlyTheChosenScopeThenKeepsPriorityOnDisk() = withStore { store ->
        val cash = wallet(store, "Cash", 150_000)
        val bank = wallet(store, "Bank", 150_000)
        val food = category(store, "Food & Drinks")
        val others = category(store, "Others")
        val groceries = category(store, "Groceries")
        val uncategorized = store.recordTransaction(expense(cash, others, 30_000, "Indomaret center")).first()
        val assigned = store.recordTransaction(expense(cash, groceries, 35_000, "Indomaret east")).first()
        val excluded = store.recordTransaction(expense(bank, others, 40_000, "Indomaret west")).first()
        val draft = CategoryRuleDraft("indomaret", food, RuleMatchType.STARTS_WITH, walletId = cash)
        assertEquals(setOf(uncategorized, assigned), store.categorization.preview(draft).map { it.transaction.id }.toSet())
        assertEquals(1, store.categorization.saveAndApply(draft, null, RuleApplyScope.UNCATEGORIZED))
        val rule = store.snapshot().categorization.userRules.single()
        assertEquals(1, store.categorization.saveAndApply(draft, rule.id, RuleApplyScope.ALL))
        val rows = store.listTransactions().associateBy { it.id }
        assertEquals(food, rows.getValue(uncategorized).details.categoryId)
        assertEquals(food, rows.getValue(assigned).details.categoryId)
        assertEquals(others, rows.getValue(excluded).details.categoryId)
        assertEquals(85_000L, store.listAccounts().first { it.id == cash }.balance)
        val fallback = store.categorization.saveRule(draft.copy(categoryId = groceries, matchType = RuleMatchType.CONTAINS))
        store.categorization.moveRule(fallback, -1)
        val current = store.snapshot()
        val result = SmartCategorizationEngine.evaluate(CategorizationInput(TransactionType.EXPENSE, null, "Indomaret shop", cash, 20_000),
            current.categories, current.categorization.userRules)
        assertEquals(groceries, result.primarySuggestion?.categoryId)
    }

    private fun wallet(store: FinanceStore, name: String, opening: Long) =
        store.createAccount(OpeningWallet(AccountDetails(name, AccountGroup.BANK), opening))

    private fun category(store: FinanceStore, name: String) = store.listCategories().first { it.name == name }.id

    private fun expense(wallet: Long, category: Long, amount: Long, merchant: String) =
        TransactionDetails(TransactionType.EXPENSE, amount, wallet, categoryId = category, transactionAt = date, title = merchant)

    private fun withStore(test: (FinanceStore) -> Unit) {
        val path = Files.createTempDirectory("budgetbuddy-workspace").toFile()
        try {
            test(FinanceStore(path.resolve("ledger.db").absolutePath))
        } finally {
            path.deleteRecursively()
        }
    }
}
