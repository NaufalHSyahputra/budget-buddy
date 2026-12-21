package app.financialgps.data

import app.financialgps.domain.*
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant

class TransactionRuleStoreTest {
    private val now = Instant.parse("2026-12-08T03:00:00Z")

    @Test
    fun atomicRuleActionsApplyToNewAndHistoricalEntriesAndKeepExactBalances() = withStore { store ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("BCA", AccountGroup.BANK), 125_000))
        val food = store.listCategories().first { it.name == "Food & Drinks" }.id
        val others = store.listCategories().first { it.name == "Others" }.id
        val old = store.recordTransaction(expense(wallet, others, "Kopi Grand Indonesia")).single()
        val oldHlc = store.syncChanges("").single { it.table.local == "transactions" && it.textValue("note") == "Kopi Grand Indonesia" }.hlc
        val draft = CategoryRuleDraft("", food, ruleName = "Office coffee",
            conditions = RuleConditionGroup(MatchMode.ALL, listOf(RuleCondition.TextCondition(TextTarget.NOTE, TextOperator.CONTAINS, "kopi"))),
            actions = listOf(RuleAction.RenameTitle("Coffee"), RuleAction.SetCategory(food),
                RuleAction.SetOrAppendNote("Office", NoteActionMode.APPEND), RuleAction.ExcludeFromBudget()))
        val preview = store.categorization.preview(draft).single()
        assertEquals(old, preview.transaction.id)
        assertEquals("Coffee", preview.result.title)
        assertEquals(1, store.categorization.saveAndApply(draft, null, RuleApplyScope.ALL))
        val rule = store.snapshot().categorization.userRules.single()
        assertEquals(0, store.categorization.applyRuleRetroactively(rule.id, RuleApplyScope.ALL))
        assertTrue(store.syncChanges(oldHlc).any { it.table.local == "transactions" && it.textValue("title") == "Coffee" })

        val fresh = store.recordTransaction(expense(wallet, others, "Kopi Sabang"), TimeZone.UTC).single()
        val optedOut = store.recordTransaction(expense(wallet, others, "Kopi for a friend"), allowRuleCategory = false).single()
        val details = store.listTransactions().associate { it.id to it.details }
        for (id in listOf(old, fresh, optedOut)) {
            assertTrue(details.getValue(id).excludeFromBudget)
            assertEquals("Coffee", details.getValue(id).title)
            assertTrue(details.getValue(id).note!!.endsWith(" · Office"))
        }
        assertEquals(food, details.getValue(fresh).categoryId)
        assertEquals(others, details.getValue(optedOut).categoryId)
        assertEquals(50_000L, store.listAccounts().single().balance)
    }

    @Test
    fun scanLearnsFromHistoryAndManualCorrectionPromotesImmediately() = withStore { store ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 200_000))
        val food = store.listCategories().first { it.name == "Food & Drinks" }.id
        val groceries = store.listCategories().first { it.name == "Groceries" }.id
        store.write {
            with(store) {
                insertLedger(expense(wallet, food, "QRIS Kopi Kenangan 08/12"), now)
                insertLedger(expense(wallet, food, "QRIS Kopi Kenangan 09/12"), now)
                insertLedger(expense(wallet, groceries, "Receipt").copy(rawMerchant = "PT. Indomaret"), now)
                insertLedger(expense(wallet, food, "Ignore this shop").copy(rawMerchant = "Warung Rahasia"), now)
            }
            suppressKeyword("QRIS Warung Rahasia 08/12", now.toEpochMilliseconds())
        }
        assertEquals(2, store.categorization.backfillLearnedRulesFromHistory())
        assertEquals(0, store.categorization.backfillLearnedRulesFromHistory())
        assertEquals(setOf("kopi kenangan", "indomaret"), store.snapshot().categorization.learnedRules.map { it.normalizedKeyword }.toSet())
        val draft = expense(wallet, food, "Sandwich near station")
        val id = store.recordTransaction(draft).single()
        assertTrue(store.snapshot().categorization.learnedRules.none { it.normalizedKeyword == "sandwich near station" })
        store.editTransaction(id, draft.copy(categoryId = groceries))
        assertEquals(groceries, store.snapshot().categorization.learnedRules.single {
            it.normalizedKeyword == "sandwich near station"
        }.categoryId)
    }

    @Test
    fun migrationFromElevenPreservesLegacyRulesAndLedgerSyncMetadata() = withStore { store ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 150_000))
        val food = store.listCategories().first { it.name == "Food & Drinks" }.id
        val transaction = store.recordTransaction(expense(wallet, food, "Coffee at work")).single()
        val rule = store.categorization.saveRule(CategoryRuleDraft("Coffee", food, walletId = wallet))
        val previous = store.syncChanges("").map { it.id to it.hlc }
        FinanceSchema.open(store.path.toString()).use { connection ->
            connection.removeSmartRulesSchema()
            connection.removeIntelligenceSchema()
            connection.execSQL("DROP TABLE financial_preferences")
            connection.execSQL("PRAGMA user_version = 11")
        }
        val upgraded = FinanceStore(store.path.toString(), clock)
        FinanceSchema.open(upgraded.path.toString()).use { connection ->
            assertEquals(18L, connection.longValue("PRAGMA user_version"))
            FinanceSchema.validateBackup(connection)
        }
        assertEquals(rule, upgraded.snapshot().categorization.userRules.single().id)
        assertTrue(upgraded.snapshot().categorization.userRules.single().draft.stopProcessing)
        assertNull(upgraded.snapshot().categorization.userRules.single().draft.conditions)
        assertFalse(upgraded.listTransactions().single { it.id == transaction }.details.excludeFromBudget)
        assertEquals(125_000L, upgraded.listAccounts().single().balance)
        assertEquals(previous, upgraded.syncChanges("").map { it.id to it.hlc })
    }

    private fun app.financialgps.sync.SyncRecord.textValue(name: String) =
        (fields[name] as? app.financialgps.sync.SqlValue.Text)?.value

    private fun expense(wallet: Long, category: Long, note: String) =
        TransactionDetails(TransactionType.EXPENSE, 25_000, wallet, categoryId = category, note = note, transactionAt = now)

    private val clock = object : Clock { override fun now() = this@TransactionRuleStoreTest.now }

    private fun withStore(test: (FinanceStore) -> Unit) {
        val folder = Files.createTempDirectory("budgetbuddy-smart-rules").toFile()
        try {
            val store = FinanceStore(folder.resolve("rules.db").path, clock)
            kotlinx.coroutines.runBlocking { store.featureFlags.setEnabled(app.financialgps.domain.FeatureFlag.AUTO_CATEGORIZE, true) }
            test(store)
        } finally {
            folder.deleteRecursively()
        }
    }
}
