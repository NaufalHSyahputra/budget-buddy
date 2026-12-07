package app.financialgps.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AppSettings
import app.financialgps.domain.Budget
import app.financialgps.domain.BudgetSchedule
import app.financialgps.domain.BudgetTerms
import app.financialgps.domain.CategoryType
import app.financialgps.domain.CycleFrequency
import app.financialgps.domain.DateRange
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.DebtEntryRole
import app.financialgps.domain.DebtStatus
import app.financialgps.domain.DailyReminderSettings
import app.financialgps.domain.InstantRange
import app.financialgps.domain.PaydayRule
import app.financialgps.domain.TemplateDetails
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.domain.WeekendAdjustment
import app.financialgps.ui.components.CategoryIcon
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class FinanceStoreTest {
    private val folder = File.createTempFile(
        "finance-store-test", null, InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
    ).also { check(it.delete() && it.mkdir()) }
    private val live = File(folder, "financial-gps.db")
    private val now = Instant.parse("2024-04-01T01:00:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }

    @AfterTest
    fun cleanup() {
        folder.deleteRecursively()
    }

    @Test
    fun migratesLegacyThemeAndSeedsOnce() {
        BundledSQLiteDriver().open(live.path).use { connection ->
            connection.execSQL("CREATE TABLE app_settings (id INTEGER PRIMARY KEY CHECK (id = 1), theme TEXT NOT NULL)")
            connection.execSQL("INSERT INTO app_settings VALUES (1, 'dark')")
        }
        val store = store()
        assertEquals(AppSettings(themeMode = ThemePreference.DARK), store.settings.value)
        assertEquals(setOf("Initial Balance", "Balance Correction"), store.ledgerCategories().filter { it.isHidden }.map { it.name }.toSet())
        assertEquals(listOf("Admin Fee"), store.listCategories().filter { it.isSystem }.map { it.name })
        assertEquals(store.ledgerCategories(), store().ledgerCategories())
        assertFails { store.deleteCategory(store.categoryId("Admin Fee")) }
        assertFails { store.deleteCategory(store.categoryId("Initial Balance")) }
    }

    @Test
    fun newAndResetDatabasesSeedOnlyCatalogIcons() {
        val store = store()
        val canonicalKeys = CategoryIcon.entries.mapTo(mutableSetOf(), CategoryIcon::key)
        val expected = mapOf(
            "Food & Drinks" to "fork-knife",
            "Transport" to "train",
            "Bills & Utilities" to "lightning",
            "Health" to "first-aid-kit",
            "Salary" to "briefcase",
            "Freelance & Bonus" to "coins",
            "Other Income" to "plus-circle",
        )
        fun verifySeeds() {
            val categories = store.ledgerCategories().associate { it.name to it.iconKey }
            assertTrue(categories.values.all { it in canonicalKeys })
            assertEquals(expected, categories.filterKeys { it in expected })
        }
        verifySeeds()
        store.editCategory(store.categoryId("Food & Drinks"), "Food & Drinks", CategoryType.EXPENSE, "peach", "coffee")
        assertEquals("coffee", store().ledgerCategories().single { it.name == "Food & Drinks" }.iconKey)
        SQLitePortabilityService(store).resetAllData()
        verifySeeds()
    }

    @Test
    fun onboardingWritesWalletsOpeningLedgerAndSettingsTogether() {
        val store = store()
        val profile = AppSettings(ThemePreference.DARK, 25, WeekendAdjustment.PREVIOUS_FRIDAY, defaultPrivacyMask = true)
        store.deleteCategory(store.categoryId("Shopping"))
        assertFails { store.completeOnboarding(profile, emptyList()) }
        assertFails { store.completeOnboarding(profile, listOf(wallet("GoPay", 100), wallet("gopay", 200))) }
        assertTrue(store.listAccounts().isEmpty())
        assertTrue(store.listTransactions().isEmpty())
        assertEquals(AppSettings(), store.settings.value)
        assertEquals(0L, store.walletCount.value)
        assertFalse(store.listCategories().any { it.name == "Shopping" })

        store.completeOnboarding(profile, listOf(wallet("GoPay", 100), wallet("BCA", -25)))
        assertEquals(profile.copy(onboardingCompleted = true), store().settings.value)
        assertEquals(2L, store.walletCount.value)
        assertTrue(store.listCategories().any { it.name == "Shopping" })
        assertEquals(listOf(100L, -25L), store.listAccounts().map { it.balance })
        assertEquals(
            setOf(TransactionType.INCOME, TransactionType.EXPENSE),
            store.listTransactions().map { it.details.type }.toSet(),
        )
        assertTrue(store.listTransactions().all { it.details.categoryId == store.categoryId("Initial Balance") })
    }

    @Test
    fun onboardingCanRecoverACompletedDatabaseWithoutWallets() {
        val store = store()
        store.completeOnboarding(AppSettings(), listOf(wallet("Cash", 0)))
        store.deleteAccount(store.listAccounts().single().id)
        assertEquals(0L, store.walletCount.value)
        assertTrue(store.settings.value.onboardingCompleted)

        store.completeOnboarding(AppSettings(themeMode = ThemePreference.DARK), listOf(wallet("New Cash", 50)))
        assertEquals(1L, store.walletCount.value)
        assertEquals("New Cash", store.listAccounts().single().details.name)
        assertEquals(50L, store.listTransactions().single().details.amount)
        assertFails { store.completeOnboarding(AppSettings(), listOf(wallet("Duplicate Setup", 0))) }
    }

    @Test
    fun transferFeeEditsAndDeletesAtomicallyWithTheParent() {
        val store = store()
        val cash = store.createAccount(wallet("Cash", 1_000))
        val gopay = store.createAccount(wallet("GoPay", 0))
        val card = store.createAccount(OpeningWallet(AccountDetails("Visa", AccountGroup.CREDIT_CARD)))
        assertTrue(store.listAccounts().last().details.isExcluded)
        val transfer = TransactionDetails(TransactionType.TRANSFER, 200, cash, toAccountId = gopay,
            note = "Top up", transactionAt = now, adminFee = 10)
        val (principal, fee) = store.recordTransaction(transfer)
        assertEquals(listOf(790L, 200L, 0L), store.listAccounts().map { it.balance })
        val child = store.listTransactions().first { it.id == fee }
        assertEquals(principal, child.parentTransactionId)
        assertEquals(store.categoryId("Transfer & Bank Fees"), child.details.categoryId)
        assertEquals("Transfer Fee: Top up", child.details.note)
        assertFails { store.deleteTransaction(fee) }
        assertFails { store.editTransaction(fee, child.details.copy(amount = 5)) }
        assertEquals(listOf(790L, 200L, 0L), store.listAccounts().map { it.balance })

        val edited = transfer.copy(amount = 300, toAccountId = card, adminFee = 20, note = "Pay Bill")
        store.editTransaction(principal, edited)
        assertEquals(listOf(680L, 0L, 300L), store.listAccounts().map { it.balance })
        assertEquals(20L, store.listTransactions().first { it.id == fee }.details.amount)
        assertEquals("Transfer Fee: Pay Bill", store.listTransactions().first { it.id == fee }.details.note)
        store.editTransaction(principal, edited.copy(adminFee = 0))
        assertEquals(listOf(700L, 0L, 300L), store.listAccounts().map { it.balance })
        assertTrue(store.listTransactions().none { it.parentTransactionId == principal })
        store.editTransaction(principal, edited)
        store.deleteTransaction(principal)
        assertEquals(listOf(1_000L, 0L, 0L), store.listAccounts().map { it.balance })
        assertEquals(1, store.listTransactions().size)

        val template = TemplateDetails("Pay Bill", TransactionType.TRANSFER, 300, cash, card, note = "Bill", adminFee = 20)
        store.saveTemplate(template)
        assertEquals(template, store().listTemplates().single().details)
    }

    @Test
    fun loansSplitRepaymentsAndWriteOffsPersistTogether() {
        val store = store()
        val cash = store.createAccount(wallet("Cash", 1_000))
        val bank = store.createAccount(wallet("Bank", 0))
        val food = store.categoryId("Food & Drinks")
        val loan = store.recordLoan(DebtDirection.BORROW, "  BUDI  ", 100, cash, now, LocalDate(2024, 4, 8))
        val expense = TransactionDetails(TransactionType.EXPENSE, 300, cash, categoryId = food, transactionAt = now)
        val split = store.splitExpense(expense, "Budi", 200)
        assertEquals(listOf(800L, 0L), store.listAccounts().map { it.balance })
        assertEquals(listOf("budi", "budi"), store.listDebts().map { it.normalized })
        val personal = store.listTransactions().single { it.details.categoryId == food }
        assertEquals(100L, personal.details.amount)
        assertEquals(personal.id, store.listDebts().single { it.id == split }.sourceTransactionId)
        assertEquals(80L, store.repayDebt(split, 80, bank, now))
        assertEquals(DebtStatus.PARTIAL, store.listDebts().single { it.id == split }.status)
        assertEquals(100L, store.repayDebt(loan, 120, cash, now))
        assertEquals(DebtStatus.SETTLED, store.listDebts().single { it.id == loan }.status)
        assertEquals(listOf(700L, 80L), store.listAccounts().map { it.balance })
        store.writeOffDebt(split)
        val writtenOff = store.listTransactions().single { it.debtRole == DebtEntryRole.WRITE_OFF_EXPENSE }
        assertEquals(food, writtenOff.details.categoryId)
        assertEquals(120L, writtenOff.details.amount)
        assertEquals(listOf(700L, 80L), store.listAccounts().map { it.balance })
        assertEquals(DebtStatus.WRITTEN_OFF, store().listDebts().single { it.id == split }.status)
        assertEquals(2, store.snapshot().repayments.size)
        store.deleteTransaction(personal.id, true)
        assertEquals(listOf(1_000L, 0L), store.listAccounts().map { it.balance })
        assertEquals(listOf(loan), store.listDebts().map { it.id })
        assertEquals(1, store.snapshot().repayments.size)

        val full = store.splitExpense(expense, "Sari", 300)
        assertTrue(store.listTransactions().none { it.details.categoryId == food })
        assertEquals(700L, store.listAccounts().first().balance)
        assertEquals(300L, store.listDebts().single { it.id == full }.principal)
    }

    @Test
    fun migratesAndRestoresVersionOneWithoutLosingBalances() {
        val store = store()
        val account = store.createAccount(wallet("Cash", 9_007_199_254_740_993L))
        store.updateSettings { it.copy(dailyReminder = DailyReminderSettings(false, 21, 15, false)) }
        val old = File(folder, "version-one.db")
        val service = SQLitePortabilityService(store)
        service.exportDatabaseFile(old.path)
        BundledSQLiteDriver().open(old.path).use { db ->
            listOf("asset_ledger_entries", "savings_investment_accounts", "feature_flags", "asset_preferences",
                "gold_price_cache", "gold_sync_attempts", "dashboard_widget_prefs", "dashboard_settings", "reviewed_transactions").forEach { db.execSQL("DROP TABLE $it") }
            listOf("user_category_rules", "learned_category_rules", "learned_rule_candidates", "suppressed_learned_keywords")
                .forEach { db.execSQL("DROP TABLE $it") }
            listOf("transactions_parent", "transactions_debt", "debt_source", "debt_counterparty", "repayments_debt")
                .forEach { db.execSQL("DROP INDEX $it") }
            val added = mapOf(
                "app_settings" to listOf("daily_reminder_enabled", "daily_reminder_hour", "daily_reminder_minute", "daily_reminder_skip_if_logged"),
                "accounts" to listOf("reminder_enabled", "reminder_days_before"),
                "transactions" to listOf("admin_fee", "parent_transaction_id", "debt_record_id", "debt_entry_role", "raw_merchant"),
                "transaction_templates" to listOf("admin_fee"),
            )
            added.forEach { (table, columns) -> columns.forEach { db.execSQL("ALTER TABLE $table DROP COLUMN $it") } }
            db.execSQL("DROP TABLE debt_repayments")
            db.execSQL("DROP TABLE debt_records")
            db.execSQL("DELETE FROM categories WHERE name IN ('Admin & Bank Fees', 'Transfer & Bank Fees', 'Others')")
            db.execSQL("ALTER TABLE app_settings DROP COLUMN selected_accent_theme")
            db.execSQL("DROP TABLE recurring_occurrences")
            db.execSQL("DROP TABLE recurring_series")
            db.execSQL("ALTER TABLE accounts DROP COLUMN credit_type")
            db.execSQL("ALTER TABLE accounts DROP COLUMN wallet_card_style")
            db.execSQL("ALTER TABLE transactions DROP COLUMN spending_tag")
            db.execSQL("PRAGMA user_version = 1")
        }
        service.resetAllData()
        service.validateAndRestoreDatabaseFile(old.path)
        assertEquals(account, store.listAccounts().single().id)
        assertEquals(9_007_199_254_740_993L, store.listAccounts().single().balance)
        assertEquals(DailyReminderSettings(), store.settings.value.dailyReminder)
        assertEquals(1, store.listCategories().count { it.name == "Admin & Bank Fees" })
        assertEquals(1, store.listCategories().count { it.name == "Others" })
    }

    @Test
    fun overflowRollsBackBothTransferLegsAndUtcFiltersRespectSubMillisecondBounds() {
        val store = store()
        val source = store.createAccount(wallet("Cash", 5))
        val destination = store.createAccount(wallet("Savings", Long.MAX_VALUE))
        val transfer = TransactionDetails(TransactionType.TRANSFER, 1, source, toAccountId = destination, transactionAt = now)
        assertFails { store.recordTransaction(transfer) }
        assertEquals(listOf(5L, Long.MAX_VALUE), store.listAccounts().map { it.balance })
        assertEquals(2, store.listTransactions().size)

        val at = Instant.parse("2024-04-01T01:00:00.000000001Z")
        assertTrue(store.listTransactions(TransactionFilter(InstantRange(at, Instant.DISTANT_FUTURE))).isEmpty())
        assertEquals(2, store.listTransactions(TransactionFilter(InstantRange(Instant.DISTANT_PAST, at))).size)
    }

    @Test
    fun categoryReassignmentMovesLedgerTemplatesAndBudgetOrRequiresExplicitDiscard() {
        val store = store()
        val from = store.categoryId("Food & Drinks")
        val target = store.categoryId("Groceries")
        val wallet = store.createAccount(wallet("Cash", 0))
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 50, wallet, categoryId = from, transactionAt = now))
        store.saveTemplate(TemplateDetails("Lunch", TransactionType.EXPENSE, null, wallet, categoryId = from, note = "Lunch"))
        store.createBudget(budget(from, "2024-04-01", "2024-04-30"))
        store.createBudget(budget(target, "2024-04-01", "2024-04-30"))

        assertFails { store.deleteCategory(from) }
        assertFails { store.deleteCategory(from, store.categoryId("Salary")) }
        assertFails { store.deleteCategory(from, target) }
        assertEquals(from, store.listTransactions().single().details.categoryId)
        assertEquals(2, store.listBudgets().size)

        store.deleteCategory(from, target, discardConflictingBudgets = true)
        assertEquals(target, store.listTransactions().single().details.categoryId)
        assertEquals(target, store.listTemplates().single().details.categoryId)
        assertEquals(-50L, store.listAccounts().single().balance)
        assertEquals(1, store.listBudgets().size)

        val tea = store.createCategory("Tea", CategoryType.EXPENSE, "teal", "coffee")
        store.deleteCategory(target, tea)
        assertEquals(tea, store.listBudgets().single().budget.categoryId)
    }

    @Test
    fun rejectsOverlappingBudgetsAllowsExpiredHistoryAndPersistsNextCycleEdits() {
        val store = store()
        val category = store.categoryId("Admin Fee")
        val other = store.categoryId("Salary")
        store.createBudget(budget(category, "2024-04-01", "2024-04-07"))
        assertFails { store.createBudget(budget(category, "2024-04-07", "2024-04-15")) }
        assertFails { store.createBudget(budget(other, "2024-04-08", "2024-04-15")) }
        val repeated = store.createBudget(
            Budget(category, BudgetSchedule.Repeated(LocalDate.parse("2024-04-08"), CycleFrequency.WEEKLY), BudgetTerms(100)),
        )
        store.editBudgetTerms(repeated, BudgetTerms(150, rolloverEnabled = true), LocalDate.parse("2024-04-09"))
        val persisted = store().listBudgets().last().budget
        assertEquals(BudgetTerms(100), persisted.termsOn(LocalDate.parse("2024-04-14")))
        assertEquals(BudgetTerms(150, true), persisted.termsOn(LocalDate.parse("2024-04-15")))
    }

    @Test
    fun snapshotIncludesCommittedWalAndRestoresThemeAndRecords() {
        val store = store()
        val backup = File(folder, "backup.db")
        store.completeOnboarding(AppSettings(themeMode = ThemePreference.DARK), listOf(wallet("Cash", 100)))
        val portability = SQLitePortabilityService(store)

        BundledSQLiteDriver().open(live.path).use { connection ->
            connection.execSQL("PRAGMA journal_mode = WAL")
            connection.execSQL("PRAGMA wal_autocheckpoint = 0")
            connection.execSQL("UPDATE app_settings SET payday_day = 28 WHERE id = 1")
            assertTrue(File(live.path + "-wal").length() > 0)
            portability.exportDatabaseFile(backup.path)
        }
        assertFalse(File(backup.path + "-wal").exists())

        store.saveTheme(ThemePreference.LIGHT)
        store.adjustBalance(store.listAccounts().single().id, 500)
        val restored = portability.validateAndRestoreDatabaseFile(backup.path)
        assertEquals(28, restored.paydayDay)
        assertEquals(ThemePreference.DARK, store.settings.value.themeMode)
        assertEquals(100L, store.listAccounts().single().balance)
        assertEquals(1, store.listTransactions().size)
    }

    @Test
    fun invalidRestoreLeavesLiveDataAndResetReCreatesFirstLaunchState() {
        val store = store()
        val portability = SQLitePortabilityService(store)
        store.completeOnboarding(AppSettings(themeMode = ThemePreference.DARK), listOf(wallet("Cash", 100)))
        store.createCategory("Custom", CategoryType.INCOME, "indigo", "money")
        val invalid = File(folder, "invalid.db").apply { writeText("Not an SQLite file") }
        val incompatible = File(folder, "future.db")
        portability.exportDatabaseFile(incompatible.path)
        BundledSQLiteDriver().open(incompatible.path).use { it.execSQL("PRAGMA user_version = 99") }
        val wrongSchema = File(folder, "different.db")
        portability.exportDatabaseFile(wrongSchema.path)
        BundledSQLiteDriver().open(wrongSchema.path).use { it.execSQL("DROP INDEX transactions_date") }
        assertFails { portability.validateAndRestoreDatabaseFile(invalid.path) }
        assertFails { portability.validateAndRestoreDatabaseFile(incompatible.path) }
        assertFails { portability.validateAndRestoreDatabaseFile(wrongSchema.path) }
        assertFails { portability.exportDatabaseFile(live.path) }
        assertEquals(ThemePreference.DARK, store.settings.value.themeMode)
        assertEquals(100L, store.listAccounts().single().balance)
        assertFalse(folder.listFiles().orEmpty().any { it.name.startsWith(".budgetbuddy-") })

        portability.resetAllData()
        assertEquals(AppSettings(), store.settings.value)
        assertTrue(store.listAccounts().isEmpty())
        assertTrue(store.listTransactions().isEmpty())
        assertTrue(store.listBudgets().isEmpty())
        assertTrue(store.listTemplates().isEmpty())
        assertFalse(store.listCategories().any { it.name == "Custom" })
        assertTrue(store.listCategories().any { it.name == "Admin Fee" })
    }

    @Test
    fun onboardingRestoreCompletesOnlyAfterAValidBackupWithWallets() {
        val destination = store()
        val portability = SQLitePortabilityService(destination)
        val origin = FinanceStore(File(folder, "origin.db").path, clock)
        origin.saveTheme(ThemePreference.LIGHT)
        val backup = File(folder, "backup.db")
        val source = SQLitePortabilityService(origin)
        source.exportDatabaseFile(backup.path)
        assertFails { portability.validateAndRestoreDatabaseFile(backup.path, markOnboardingCompleted = true) }
        assertEquals(AppSettings(), destination.settings.value)
        assertTrue(destination.listAccounts().isEmpty())

        origin.createAccount(wallet("Cash", 100))
        source.exportDatabaseFile(backup.path)
        val restored = portability.validateAndRestoreDatabaseFile(backup.path, markOnboardingCompleted = true)
        assertTrue(restored.onboardingCompleted)
        assertEquals(ThemePreference.LIGHT, destination.settings.value.themeMode)
        assertEquals(1L, destination.walletCount.value)
        assertEquals(100L, destination.listAccounts().single().balance)
        assertFalse(FinanceStore(backup.path, clock).settings.value.onboardingCompleted)
    }

    @Test
    fun csvUsesLocalDateWalletNamesExactAmountsAndQuotedDescriptions() {
        val store = store()
        val account = store.createAccount(wallet("Cash, main", 0))
        val category = store.categoryId("Food & Drinks")
        store.recordTransaction(
            TransactionDetails(
                TransactionType.EXPENSE, 9_007_199_254_740_993L, account, categoryId = category,
                note = "Lunch, \"special\"\npaid", transactionAt = Instant.parse("2024-03-31T17:15:00Z"),
            ),
        )
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 42, account, categoryId = category, note = "Other", transactionAt = now))
        val output = File(folder, "transactions.csv")
        SQLitePortabilityService(store).exportTransactionsCsv(
            output.path, TimeZone.of("Asia/Jakarta"), TransactionFilter(keyword = "lunch"),
        )
        assertEquals(
            "transaction_at,type,amount,account,to_account,category,description\r\n" +
                "2024-04-01T00:15,EXPENSE,9007199254740993,\"Cash, main\",,Food & Drinks,\"Lunch, \"\"special\"\"\npaid\"\r\n",
            output.readText(),
        )
    }

    @Test
    fun updatingGlobalPaydayPersistsNewRulesAndRealignsPendingEdits() {
        val store = store()
        val category = store.categoryId("Food & Drinks")
        val monthlyCategory = store.categoryId("Shopping")
        val start = LocalDate.parse("2024-01-01")
        val asOf = LocalDate.parse("2024-04-01")
        val id = store.createBudget(Budget(
            category, BudgetSchedule.Repeated(start, CycleFrequency.PAYDAY, paydayRule = PaydayRule(1)), BudgetTerms(100),
        ))
        val monthly = store.createBudget(Budget(
            monthlyCategory, BudgetSchedule.Repeated(start, CycleFrequency.MONTHLY), BudgetTerms(100),
        ))
        store.editBudgetTerms(id, BudgetTerms(200, true), asOf)
        store.updateSettings(TimeZone.UTC) { it.copy(paydayDay = 7, weekendAdjustment = WeekendAdjustment.NEXT_MONDAY) }

        val reopened = store()
        val settings = reopened.settings.value
        assertEquals(PaydayRule(7, WeekendAdjustment.NEXT_MONDAY), settings.paydayRule)
        val budgets = reopened.listBudgets().associateBy { it.id }
        val updated = budgets.getValue(id).budget
        assertEquals(settings.paydayRule, (updated.schedule as BudgetSchedule.Repeated).paydayRule)
        assertEquals(BudgetTerms(100), updated.termsOn(asOf))
        assertEquals(LocalDate.parse("2024-04-08"), updated.revisions.single().effectiveOn)
        assertEquals(BudgetTerms(200, true), updated.revisions.single().terms)
        assertNull((budgets.getValue(monthly).budget.schedule as BudgetSchedule.Repeated).paydayRule)
    }

    @Test
    fun csvKeywordMatchesCategoryAndTransferDestinationLikeHistory() {
        val store = store()
        val cash = store.createAccount(wallet("Cash", 100))
        val destination = store.createAccount(wallet("Épargne", 0))
        val category = store.categoryId("Food & Drinks")
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 25, cash, categoryId = category, transactionAt = now))
        store.recordTransaction(TransactionDetails(TransactionType.TRANSFER, 10, cash, toAccountId = destination, transactionAt = now))
        val service = SQLitePortabilityService(store)
        val output = File(folder, "transactions.csv")
        service.exportTransactionsCsv(output.path, TimeZone.UTC, TransactionFilter(keyword = "éPARGNE"))
        assertTrue(output.readText().contains("TRANSFER,10,Cash,Épargne"))
        assertFalse(output.readText().contains("EXPENSE"))
        service.exportTransactionsCsv(output.path, TimeZone.UTC, TransactionFilter(keyword = "food"))
        assertTrue(output.readText().contains("EXPENSE,25,Cash,,Food & Drinks"))
        assertFalse(output.readText().contains("TRANSFER"))
    }

    @Test
    fun concurrentBudgetCreationCannotDuplicateAnActiveCategory() {
        val store = store()
        val budget = budget(store.categoryId("Groceries"), "2024-04-01", "2024-04-30")
        val signal = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val attempts = List(2) {
                pool.submit<Boolean> {
                    signal.await()
                    runCatching { store.createBudget(budget) }.isSuccess
                }
            }
            signal.countDown()
            assertEquals(1, attempts.count { it.get() })
            assertEquals(1, store.listBudgets().size)
        } finally {
            pool.shutdownNow()
        }
    }

    private fun store() = FinanceStore(live.path, clock)

    private fun wallet(name: String, balance: Long) = OpeningWallet(AccountDetails(name, AccountGroup.CASH), balance)

    private fun FinanceStore.categoryId(name: String): Long = ledgerCategories().single { it.name == name }.id

    private fun budget(category: Long, start: String, end: String) = Budget(
        category, BudgetSchedule.OneTime(DateRange(LocalDate.parse(start), LocalDate.parse(end))), BudgetTerms(100),
    )
}
