package app.financialgps.data

import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.CategoryRuleDraft
import app.financialgps.domain.CategoryType
import app.financialgps.domain.LearnedRuleSource
import app.financialgps.domain.MissingCategorySuggestion
import app.financialgps.domain.RuleMatchType
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class SmartCategorizationStoreTest {
    private val now = Instant.parse("2026-12-06T12:00:00Z")

    @Test
    fun receiptLearningIsAtomicAndKeepsTheOriginalMerchantAcrossNoteEdits() = withStore { store ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("BCA", AccountGroup.BANK), 250_000))
        val category = store.listCategories().first { it.name == "Groceries" }.id
        val original = expense(wallet, category, "Beli minum", "PT INDOMARET ID10293")
        val id = store.recordTransaction(original).single()
        val rule = store.snapshot().categorization.learnedRules.single()
        assertEquals("indomaret", rule.normalizedKeyword)
        assertEquals(LearnedRuleSource.OCR, rule.source)
        assertEquals(1L, rule.matchCount)

        store.editTransaction(id, original.copy(note = "Monthly groceries", rawMerchant = null))
        assertEquals("PT INDOMARET ID10293", store.listTransactions().first { it.id == id }.details.rawMerchant)
        assertEquals(rule, store.snapshot().categorization.learnedRules.single())

        FinanceSchema.open(store.path.toString()).use {
            it.execSQL("""CREATE TRIGGER fail_learning BEFORE INSERT ON learned_category_rules
                BEGIN SELECT RAISE(ABORT, 'learning failed'); END""")
        }
        val before = store.listAccounts().single().balance
        assertFails { store.recordTransaction(original.copy(rawMerchant = "Indomaret Kemang")) }
        assertEquals(before, store.listAccounts().single().balance)
        assertTrue(store.listTransactions().none { it.details.rawMerchant == "Indomaret Kemang" })
    }

    @Test
    fun manualNotesNeedTwoAgreementsAndForgettingBlocksRelearningUntilUndo() = withStore { store ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH)))
        val food = store.listCategories().first { it.name == "Food & Drinks" }.id
        val groceries = store.listCategories().first { it.name == "Groceries" }.id
        for (generic in listOf("Bayar", "Makan", "KAI")) {
            repeat(2) { store.recordTransaction(expense(wallet, food, generic)) }
        }
        val note = "Lunch near office"
        store.recordTransaction(expense(wallet, food, note))
        store.recordTransaction(expense(wallet, groceries, note))
        assertTrue(store.snapshot().categorization.learnedRules.isEmpty())
        store.recordTransaction(expense(wallet, food, "  LUNCH   near office "))
        val rule = store.snapshot().categorization.learnedRules.single()
        assertEquals(food, rule.categoryId)
        assertEquals(LearnedRuleSource.MANUAL, rule.source)
        assertEquals(2L, rule.matchCount)
        val forgotten = assertNotNull(store.categorization.forget(rule.normalizedKeyword))
        repeat(2) { store.recordTransaction(expense(wallet, groceries, note)) }
        store.recordTransaction(expense(wallet, groceries, "Different note", rawMerchant = note))
        assertTrue(store.snapshot().categorization.learnedRules.isEmpty())
        assertEquals(setOf("lunch near office"), store.snapshot().categorization.suppressed)
        store.categorization.undoForget(forgotten)
        assertEquals(rule, store.snapshot().categorization.learnedRules.single())
        assertTrue(store.snapshot().categorization.suppressed.isEmpty())
    }

    @Test
    fun overridingAndDeletingMyRuleLeaveLearnedMemoryIntact() = withStore { store ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH)))
        val food = store.listCategories().first { it.name == "Food & Drinks" }.id
        val groceries = store.listCategories().first { it.name == "Groceries" }.id
        val scan = expense(wallet, groceries, "Original receipt", "Indomaret")
        store.recordTransaction(scan)
        val learned = store.snapshot().categorization.learnedRules.single()
        val id = store.categorization.saveRule(CategoryRuleDraft(learned.keyword, learned.categoryId))
        assertEquals(learned, store.snapshot().categorization.learnedRules.single())
        store.categorization.saveRule(CategoryRuleDraft("Indomaret", food, RuleMatchType.EXACT), id)

        fun chosen(): Long? {
            val snapshot = store.snapshot()
            return SmartCategorizationEngine.evaluate(scan.categorizationInput(), snapshot.categories,
                snapshot.categorization.userRules, snapshot.categorization.learnedRules).primarySuggestion?.categoryId
        }
        assertEquals(food, chosen())
        store.recordTransaction(scan.copy(categoryId = food))
        assertEquals(learned, store.snapshot().categorization.learnedRules.single())
        store.categorization.setEnabled(id, false)
        assertEquals(groceries, chosen())
        store.categorization.setEnabled(id, true)
        store.categorization.deleteRule(id)
        assertEquals(groceries, chosen())
    }

    @Test
    fun restoresAVersionTwoBackupAndKeepsRuleDataInVersionThreeBackups() = withStore { store ->
        val backup = store.path.parent!!.resolve("backup.db").toString()
        val portability = SQLitePortabilityService(store)
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH)))
        val food = store.listCategories().first { it.name == "Food & Drinks" }.id
        store.recordTransaction(expense(wallet, food, "Legacy note"))
        store.deleteCategory(store.listCategories().first { it.name == "Others" }.id)
        portability.exportDatabaseFile(backup)
        FinanceSchema.open(backup).use { db ->
            db.removeAccountDetailsSchema()
            listOf("asset_ledger_entries", "savings_investment_accounts", "feature_flags", "asset_preferences",
                "gold_price_cache", "gold_sync_attempts", "dashboard_widget_prefs", "dashboard_settings", "reviewed_transactions").forEach { db.execSQL("DROP TABLE $it") }
            db.execSQL("DROP TABLE suppressed_learned_keywords")
            db.execSQL("DROP TABLE learned_rule_candidates")
            db.execSQL("DROP TABLE learned_category_rules")
            db.execSQL("DROP TABLE user_category_rules")
            db.execSQL("ALTER TABLE transactions DROP COLUMN raw_merchant")
            db.execSQL("ALTER TABLE app_settings DROP COLUMN selected_accent_theme")
            db.execSQL("DROP TABLE recurring_occurrences")
            db.execSQL("DROP TABLE recurring_series")
            db.execSQL("ALTER TABLE accounts DROP COLUMN credit_type")
            db.execSQL("ALTER TABLE accounts DROP COLUMN wallet_card_style")
            db.execSQL("ALTER TABLE transactions DROP COLUMN spending_tag")
            db.execSQL("ALTER TABLE transactions DROP COLUMN title")
            db.removeIntelligenceSchema()
            db.execSQL("DROP TABLE financial_preferences")
            db.execSQL("PRAGMA user_version = 2")
        }

        portability.validateAndRestoreDatabaseFile(backup)
        assertEquals("Legacy note", store.listTransactions().single().details.note)
        assertNull(store.listTransactions().single().details.rawMerchant)
        assertTrue(store.listCategories().none { it.name == "Others" })
        FinanceSchema.open(store.path.toString()).use { assertEquals(18L, it.longValue("PRAGMA user_version")) }

        val fuel = store.createSuggestedCategory(MissingCategorySuggestion("Fuel", "gas-pump", "amber"))
        assertEquals(fuel, store.createSuggestedCategory(MissingCategorySuggestion("Fuel", "gas-pump", "amber")))
        val id = store.categorization.saveRule(CategoryRuleDraft("Pertamina", fuel, walletId = wallet, maxAmount = Long.MAX_VALUE))
        portability.exportDatabaseFile(backup)
        portability.resetAllData()
        assertTrue(store.snapshot().categorization.userRules.isEmpty())
        portability.validateAndRestoreDatabaseFile(backup)
        assertEquals(id, store.snapshot().categorization.userRules.single().id)
        assertEquals(Long.MAX_VALUE, store.snapshot().categorization.userRules.single().draft.maxAmount)
        store.deleteCategory(fuel)
        assertTrue(store.snapshot().categorization.userRules.isEmpty())
    }

    private fun expense(wallet: Long, category: Long, note: String, rawMerchant: String? = null) =
        TransactionDetails(TransactionType.EXPENSE, 25_000, wallet, categoryId = category, note = note, transactionAt = now, rawMerchant = rawMerchant)

    private fun withStore(test: (FinanceStore) -> Unit) {
        val directory = Files.createTempDirectory("budgetbuddy-rules-test").toFile()
        try {
            val clock = object : Clock { override fun now(): Instant = this@SmartCategorizationStoreTest.now }
            val store = FinanceStore(directory.resolve("financial-gps.db").absolutePath, clock)
            kotlinx.coroutines.runBlocking { store.featureFlags.setEnabled(app.financialgps.domain.FeatureFlag.AUTO_CATEGORIZE, true) }
            test(store)
        } finally {
            directory.deleteRecursively()
        }
    }
}
