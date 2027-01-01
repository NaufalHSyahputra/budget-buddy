package app.financialgps.sync

import app.financialgps.data.cardBalanceObservation
import app.financialgps.data.FinanceSchema
import app.financialgps.data.FinanceStore
import app.financialgps.data.FileDatabasePortabilityService
import app.financialgps.data.IntelligenceAction
import app.financialgps.data.OpeningWallet
import app.financialgps.data.SQLiteConnection
import app.financialgps.data.longValue
import app.financialgps.data.removePostV20Schema
import app.financialgps.data.removeSyncSchema
import app.financialgps.data.setWalletFavorite
import app.financialgps.data.setWalletSpendingEligibility
import app.financialgps.data.setDefaultTransactionWallet
import app.financialgps.data.MINIMAL_FEATURE_DEFAULTS
import app.financialgps.data.putFinancialPreference
import app.financialgps.data.writeSettings
import app.financialgps.domain.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant

class SQLiteSyncTest {
    private class TestClock(var value: Long) : Clock {
        override fun now() = Instant.fromEpochMilliseconds(value)
    }

    @Test
    fun pausingSyncPreservesConnectionAndQueuesNewLocalWrites() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-sync-pause").toFile()
        try {
            val clock = TestClock(1_800_000_000_000)
            val store = FinanceStore(folder.resolve("finance.db").path, clock)
            val remote = MockHrana()
            val sync = engine(store, remote, clock)
            assertTrue(sync.connect(SyncSettingsInput("libsql://example.turso.io", "demo-token", false, "")))
            store.featureFlags.setEnabled(FeatureFlag.SYNC, false)
            store.createAccount(OpeningWallet(AccountDetails("Queued wallet", AccountGroup.CASH), 100_000))
            assertFalse(sync.syncOnce())
            assertTrue(remote.all("wallets").isEmpty())
            assertEquals("example.turso.io", sync.state.value.host)
            store.featureFlags.setEnabled(FeatureFlag.SYNC, true)
            assertFalse(sync.syncOnce())
            assertEquals(1, remote.all("wallets").size)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun linkedDeviceRestoresPaydayAndWeekendWithoutChangingItsTheme() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-payday-sync").toFile()
        try {
            val clock = TestClock(1_800_000_000_000)
            val owner = FinanceStore(folder.resolve("owner.db").path, clock)
            val linked = FinanceStore(folder.resolve("linked.db").path, clock)
            owner.updateSettings { it.copy(paydayDay = 28, weekendAdjustment = WeekendAdjustment.PREVIOUS_FRIDAY) }
            linked.saveTheme(ThemePreference.DARK)
            val remote = MockHrana()
            val a = engine(owner, remote, clock)
            val b = engine(linked, remote, clock)
            val input = SyncSettingsInput("libsql://example.turso.io", "demo-token", true, "fixture passphrase")
            assertTrue(a.connect(input))
            assertFalse(a.syncOnce())
            assertTrue(b.connect(input))
            assertFalse(b.syncOnce())
            assertEquals(PaydayRule(28, WeekendAdjustment.PREVIOUS_FRIDAY), linked.settings.value.paydayRule)
            assertEquals(ThemePreference.DARK, linked.settings.value.themeMode)
            assertEquals(PaydayRule(28, WeekendAdjustment.PREVIOUS_FRIDAY),
                FinanceStore(linked.path.toString(), clock).settings.value.paydayRule)
            assertTrue(remote.all("financial_preferences").single().text("preference_value")!!
                .startsWith(SyncFieldCipher.prefix))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun encryptedLedgerSyncAndReplayPreserveLocalCardObservations() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-card-sync").toFile()
        try {
            val clock = TestClock(1_800_000_000_000)
            val left = FinanceStore(folder.resolve("left.db").path, clock)
            val right = FinanceStore(folder.resolve("right.db").path, clock)
            val remote = MockHrana()
            val a = engine(left, remote, clock)
            val b = engine(right, remote, clock)
            val wallet = left.createAccount(OpeningWallet(AccountDetails("Synthetic card", AccountGroup.E_WALLET), 100_000))
            left.featureFlags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, true)
            assertTrue(left.recordCardBalanceObservation(wallet, 125_000L, clock.now(), TimeZone.UTC))

            val input = SyncSettingsInput("libsql://example.turso.io", "demo-token", true, "fixture passphrase")
            assertTrue(a.connect(input))
            assertSynced(a)
            assertTrue(b.connect(input))
            assertSynced(b)
            val linkedWallet = right.listAccounts().single()
            assertEquals(100_000L, linkedWallet.balance)
            assertFalse(right.featureFlags.isEnabled(FeatureFlag.SMART_CARD_REVIEW))
            assertFalse(right.featureFlags.isEnabled(FeatureFlag.SMART_CARD_SCAN))
            assertFalse(right.featureFlags.isEnabled(FeatureFlag.INBOX))

            right.featureFlags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, true)
            assertNull(right.cardBalanceObservation(linkedWallet.id))
            assertTrue(right.recordCardBalanceObservation(linkedWallet.id, 70_000L, clock.now(), TimeZone.UTC))
            for (sync in listOf(b, a, a, b)) assertSynced(sync)
            assertEquals(125_000L, left.cardBalanceObservation(wallet)?.balance)
            assertEquals(70_000L, right.cardBalanceObservation(linkedWallet.id)?.balance)
            assertEquals(100_000L, left.listAccounts().single().balance)
            assertEquals(100_000L, right.listAccounts().single().balance)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun independentWalletPreferenceKeysMergeAcrossDifferentLocalIds() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-wallet-preferences").toFile()
        try {
            val clock = TestClock(1_800_000_000_000)
            val left = FinanceStore(folder.resolve("left.db").path, clock)
            val right = FinanceStore(folder.resolve("right.db").path, clock)
            val remote = MockHrana()
            val a = engine(left, remote, clock)
            val b = engine(right, remote, clock)
            val wallet = left.createAccount(OpeningWallet(AccountDetails("Available", AccountGroup.CASH, isExcluded = true), 80_000))
            right.createAccount(OpeningWallet(AccountDetails("Other", AccountGroup.BANK), 100_000))
            val input = SyncSettingsInput("libsql://example.turso.io", "demo-token", true, "fixture passphrase")
            assertTrue(a.connect(input))
            assertSynced(a)
            assertTrue(b.connect(input))
            assertSynced(b)
            val linked = right.listAccounts().single { it.details.name == "Available" }.id
            assertNotEquals(wallet, linked)
            left.setWalletFavorite(wallet, true)
            right.setWalletSpendingEligibility(linked, false)
            right.setDefaultTransactionWallet(linked)
            right.updateSettings { it.copy(spendingMethod = SafeToSpendMethod.BUDGET_BASED) }
            left.featureFlags.setEnabled(FeatureFlag.MERCHANTS, true)
            assertSynced(a)
            assertSynced(b)
            assertSynced(a)
            assertEquals(setOf(wallet), left.snapshot().walletPreferences.favorites)
            assertEquals(false, left.snapshot().walletPreferences.eligibility[wallet])
            assertEquals(wallet, left.snapshot().walletPreferences.defaultWallet)
            assertEquals(SafeToSpendMethod.BUDGET_BASED, left.settings.value.spendingMethod)
            assertEquals(setOf(linked), right.snapshot().walletPreferences.favorites)
            assertEquals(80_000L, right.listAccounts().single { it.id == linked }.balance)
            assertFalse(right.featureFlags.isEnabled(FeatureFlag.MERCHANTS))
            assertTrue(remote.all("financial_preferences").all {
                it.text("preference_value")?.startsWith(SyncFieldCipher.prefix) == true
            })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun divergentLegacyCycleWaitsForExplicitChoiceAndRetainsAnUnknownKey() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-legacy-cycle").toFile()
        try {
            val clock = TestClock(1_800_000_000_000)
            val remote = MockHrana()
            val owner = FinanceStore(folder.resolve("owner.db").path, clock)
            val legacy = FinanceStore(folder.resolve("legacy.db").path, clock)
            owner.updateSettings { it.copy(paydayDay = 15) }
            owner.write { putFinancialPreference("future/preference", "future-value") }
            legacy.write {
                putFeatureFlag(MINIMAL_FEATURE_DEFAULTS, 0)
                writeSettings(AppSettings(paydayDay = 28, weekendAdjustment = WeekendAdjustment.PREVIOUS_FRIDAY))
            }
            val a = engine(owner, remote, clock)
            val b = engine(legacy, remote, clock)
            val input = SyncSettingsInput("libsql://example.turso.io", "demo-token", true, "fixture passphrase")
            assertTrue(a.connect(input))
            assertSynced(a)
            assertTrue(b.connect(input))
            assertSynced(b)
            assertEquals(PaydayRule(28, WeekendAdjustment.PREVIOUS_FRIDAY) to PaydayRule(15), legacy.snapshot().legacyCycleConflict)
            assertEquals(PaydayRule(15), owner.settings.value.paydayRule)
            val unknown = remote.all("financial_preferences").single { it.text("id") == "future/preference" }
            legacy.resolveLegacyCycle(useLocal = true)
            assertSynced(b)
            assertSynced(a)
            assertEquals(PaydayRule(28, WeekendAdjustment.PREVIOUS_FRIDAY), owner.settings.value.paydayRule)
            assertNull(legacy.snapshot().legacyCycleConflict)
            assertEquals(unknown, remote.all("financial_preferences").single { it.text("id") == "future/preference" })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun failedInitialPreferenceReadDoesNotInitializeLegacySettingsUntilReconnect() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-preference-reconnect").toFile()
        try {
            val clock = TestClock(1_800_000_000_000)
            val path = folder.resolve("legacy.db").path
            FinanceStore(path, clock).write {
                putFeatureFlag(MINIMAL_FEATURE_DEFAULTS, 0)
                writeSettings(AppSettings(paydayDay = 28, weekendAdjustment = WeekendAdjustment.PREVIOUS_FRIDAY))
            }
            val legacy = FinanceStore(path, clock)
            assertEquals(PaydayRule(28, WeekendAdjustment.PREVIOUS_FRIDAY), legacy.settings.value.paydayRule)
            val remote = MockHrana()
            val sync = engine(legacy, remote, clock)
            assertTrue(sync.connect(SyncSettingsInput("libsql://example.turso.io", "demo-token", false, "")))
            remote.failPreferenceReads = true
            assertTrue(sync.syncOnce())
            assertEquals(SyncStatus.OFFLINE, sync.state.value.status)
            assertTrue(remote.all("financial_preferences").isEmpty())
            assertEquals(PaydayRule(28, WeekendAdjustment.PREVIOUS_FRIDAY), legacy.settings.value.paydayRule)

            remote.failPreferenceReads = false
            assertSynced(sync)
            val initialized = remote.all("financial_preferences").single()
            assertEquals("28:PREVIOUS_FRIDAY", initialized.text("preference_value"))
            assertSynced(sync)
            assertEquals(initialized, remote.all("financial_preferences").single())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun javaCryptoAndStorageCipherConform() = runBlocking {
        verifySyncCrypto(JvmSyncCrypto)
    }

    @Test
    fun twoDevicesConvergeWithDifferentLocalIdsAndConcurrentWrites() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-sync").toFile()
        try {
            val leftClock = TestClock(1_800_000_000_000)
            val rightClock = TestClock(1_799_900_000_000)
            val left = FinanceStore(folder.resolve("left.db").path, leftClock)
            val right = FinanceStore(folder.resolve("right.db").path, rightClock)
            val remote = MockHrana()
            val a = engine(left, remote, leftClock)
            val b = engine(right, remote, rightClock)
            val cash = left.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 100_000))
            val bank = left.createAccount(OpeningWallet(AccountDetails("Main bank", AccountGroup.BANK,
                accountNumber = "0812-3456-7890", accountHolderName = "Sari"), 20_000))
            val other = right.createAccount(OpeningWallet(AccountDetails("Travel", AccountGroup.BANK), 3000))
            val expenseCategory = left.listCategories(CategoryType.EXPENSE).first { !it.isSystem }.id
            val incomeCategory = left.listCategories(CategoryType.INCOME).first().id
            val expense = left.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 4000, cash,
                categoryId = expenseCategory, note = "Lunch", transactionAt = leftClock.now())).single()
            left.recordTransaction(TransactionDetails(TransactionType.TRANSFER, 6000, cash, bank, note = "Transfer",
                transactionAt = leftClock.now(), adminFee = 250)).also { assertEquals(2, it.size) }
            val ruleCategory = left.createCategory("Office groceries", CategoryType.EXPENSE, "sapphire", "basket")
            right.createCategory("Local groceries", CategoryType.EXPENSE, "peach", "basket")
            val ruleId = left.categorization.saveRule(CategoryRuleDraft("", ruleCategory, ruleName = "Office groceries",
                conditions = RuleConditionGroup(MatchMode.ALL, listOf(RuleCondition.WalletCondition(setOf(cash)),
                    RuleCondition.TextCondition(TextTarget.BOTH, TextOperator.CONTAINS, "unused merchant"))),
                actions = listOf(RuleAction.SetCategory(ruleCategory), RuleAction.SetOrAppendNote("Private", NoteActionMode.APPEND)),
                stopProcessing = false))
            val inputs = SyncSettingsInput("libsql://example.turso.io", "demo-token", true, "a sync passphrase")
            assertTrue(a.connect(inputs))
            assertFalse(a.syncOnce())
            assertTrue(b.connect(inputs))
            assertFalse(b.syncOnce())
            assertFalse(a.syncOnce())
            val rightCash = right.listAccounts().single { it.details.name == "Cash" }
            assertNotEquals(cash, rightCash.id)
            assertEquals(other, right.listAccounts().single { it.details.name == "Travel" }.id)
            assertEquals("Sari", right.listAccounts().single { it.details.name == "Main bank" }.details.accountHolderName)
            assertTrue(remote.all("wallets").any {
                it.text("account_number")?.startsWith(SyncFieldCipher.prefix) == true
            })
            assertTrue(remote.all("transactions").none { it.text("note") == "Lunch" })

            val encryptedRule = remote.all("auto_categorize_rules").single { it.text("id") == ruleId }
            for (field in listOf("rule_name", "conditions_json", "actions_json")) {
                assertTrue(encryptedRule.text(field)?.startsWith(SyncFieldCipher.prefix) == true)
            }
            val copiedRule = right.snapshot().categorization.userRules.single().draft
            assertEquals("Office groceries", copiedRule.ruleName)
            assertFalse(copiedRule.stopProcessing)
            assertEquals(setOf(rightCash.id), copiedRule.conditions!!.conditions.filterIsInstance<RuleCondition.WalletCondition>().single().walletIds)
            val rightCategory = right.listCategories().single { it.name == "Office groceries" }.id
            assertNotEquals(ruleCategory, rightCategory)
            assertEquals(rightCategory, copiedRule.actions!!.filterIsInstance<RuleAction.SetCategory>().single().categoryId)

            val rightExpense = right.listTransactions().first { it.details.note == "Lunch" }
            leftClock.value += 100
            right.editTransaction(rightExpense.id, rightExpense.details.copy(amount = 5200))
            left.editTransaction(expense, left.listTransactions().single { it.id == expense }.details.copy(amount = 8000))
            right.recordTransaction(TransactionDetails(TransactionType.INCOME, 12_000, rightCash.id,
                categoryId = right.listCategories(CategoryType.INCOME).single { it.id == incomeCategory }.id,
                note = "Late offline income", transactionAt = rightClock.now()))
            assertFalse(a.syncOnce())
            assertFalse(b.syncOnce())
            assertFalse(a.syncOnce())
            assertEquals(8000L, right.listTransactions().single { it.id == rightExpense.id }.details.amount)
            assertEquals(mapOf("Cash" to 97_750L, "Main bank" to 26_000L, "Travel" to 3000L), balances(left))
            assertEquals(balances(left), balances(right))

            left.deleteTransaction(expense)
            right.editTransaction(rightExpense.id, right.listTransactions().single { it.id == rightExpense.id }.details.copy(amount = 9000))
            assertFalse(a.syncOnce())
            assertFalse(b.syncOnce())
            assertFalse(a.syncOnce())
            assertFalse(right.listTransactions().any { it.id == rightExpense.id })
            assertEquals(105_750L, balances(right)["Cash"])
            assertEquals(balances(left), balances(right))
            FinanceSchema.open(right.path.toString()).use(FinanceSchema::validateBackup)

            val closing = left.createAccount(OpeningWallet(AccountDetails("Closing wallet", AccountGroup.BANK), 0))
            assertSynced(a)
            assertSynced(b)
            val closingOnRight = right.listAccounts().single { it.details.name == "Closing wallet" }.id
            left.deleteAccount(closing)
            right.recordTransaction(TransactionDetails(TransactionType.TRANSFER, 1000L, rightCash.id, closingOnRight,
                note = "Sent offline", transactionAt = rightClock.now(), adminFee = 100L))
            assertSynced(a)
            assertSynced(b)
            assertSynced(a)
            assertSynced(b)
            for (store in listOf(left, right)) {
                assertFalse(store.listAccounts().any { it.details.name == "Closing wallet" })
                assertEquals(104_650L, balances(store)["Cash"])
                assertEquals(TransactionType.EXPENSE, store.listTransactions().single {
                    it.details.note?.startsWith("Sent offline") == true
                }.details.type)
            }

            assertFalse(b.connect(inputs.copy(passphrase = "wrong")))
            assertEquals(SyncStatus.ATTENTION, b.state.value.status)
            assertEquals("Incorrect passphrase or encryption setting", b.state.value.problem)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun migrationBackfillsAndKeepsIntegerBalances() {
        val folder = Files.createTempDirectory("budgetbuddy-sync-migration").toFile()
        try {
            val path = folder.resolve("finance.db").path
            val original = FinanceStore(path)
            val account = original.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 55_000L))
            FinanceSchema.open(path).use { db ->
                db.removeSyncSchema()
                db.removePostV20Schema()
                db.execute("PRAGMA user_version = 10")
            }
            val upgraded = FinanceStore(path)
            assertEquals(55_000L, upgraded.listAccounts().single { it.id == account }.balance)
            assertNotNull(upgraded.syncChanges("").singleOrNull { it.table.local == "accounts" })
            assertEquals(1, upgraded.syncChanges("").count { it.table.local == "transactions" })
            FinanceSchema.open(path).use { db ->
                assertEquals(19L, db.longValue("PRAGMA user_version"))
                FinanceSchema.validateBackup(db)
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun restoringAnotherDevicesBackupKeepsTheInstallIdentityAndResetsDatabaseLineage() {
        val folder = Files.createTempDirectory("budgetbuddy-sync-restore").toFile()
        try {
            val clock = TestClock(1_800_000_000_000)
            val source = FinanceStore(folder.resolve("source.db").path, clock)
            val local = FinanceStore(folder.resolve("local.db").path, clock)
            source.createAccount(OpeningWallet(AccountDetails("Travel", AccountGroup.BANK), 53_000L))
            clock.value += 10_000L
            local.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 20_000L))
            val beforeRestore = local.syncIdentity()
            val previousWatermark = local.syncChanges("").maxOf(SyncRecord::hlc)
            val backup = folder.resolve("backup.db").path
            FileDatabasePortabilityService(source).exportDatabaseFile(backup)
            val service = FileDatabasePortabilityService(local)
            service.validateAndRestoreDatabaseFile(backup)
            val restored = local.syncIdentity()
            assertEquals(beforeRestore.device, restored.device)
            assertNotEquals(beforeRestore.database, restored.database)
            val wallet = local.listAccounts().single()
            assertEquals(53_000L, wallet.balance)
            clock.value -= 20_000L
            local.adjustBalance(wallet.id, 50_000L)
            assertEquals(restored.device, local.syncChanges(previousWatermark).single().device)
            service.resetAllData()
            assertEquals(restored.device, local.syncIdentity().device)
            assertNotEquals(restored.database, local.syncIdentity().database)
            assertTrue(local.listAccounts().isEmpty())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun twoOfflineDevicesAutoPostTheSameOccurrenceOnlyOnce() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-sync-auto-post").toFile()
        try {
            val clock = TestClock(Instant.parse("2026-10-01T12:00:00Z").toEpochMilliseconds())
            val left = FinanceStore(folder.resolve("left.db").path, clock)
            val right = FinanceStore(folder.resolve("right.db").path, clock)
            left.featureFlags.setEnabled(FeatureFlag.RECURRING, true)
            right.featureFlags.setEnabled(FeatureFlag.RECURRING, true)
            val remote = MockHrana()
            val a = engine(left, remote, clock)
            val b = engine(right, remote, clock)
            val wallet = left.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 10_000))
            left.completeLinkedOnboarding()
            val category = left.listCategories(CategoryType.EXPENSE).first { !it.isSystem }.id
            left.recurring.save(RecurringSeries("", "Monthly bill", null, TransactionType.EXPENSE, 1500,
                wallet, category, RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 2),
                LocalDate(2026, 10, 2), mode = RecurringMode.AUTO_RECORD), TimeZone.UTC)

            val settings = SyncSettingsInput("libsql://example.turso.io", "demo-token", false, "")
            assertTrue(a.connect(settings))
            assertSynced(a)
            assertTrue(b.connect(settings))
            assertSynced(b)
            right.completeLinkedOnboarding()
            clock.value = Instant.parse("2026-10-02T12:00:00Z").toEpochMilliseconds()
            left.recurring.refresh(TimeZone.UTC, scan = false)
            right.recurring.refresh(TimeZone.UTC, scan = false)
            assertSynced(a)
            assertSynced(b)
            assertSynced(a)
            for (store in listOf(left, right)) {
                assertEquals(1, store.listTransactions().count { it.details.note == "Monthly bill" })
                assertEquals(8500L, store.listAccounts().single().balance)
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun v190BudgetAndInstallmentRoundTripWithAndWithoutEncryption() = runBlocking {
        for (encrypted in listOf(false, true)) {
            val folder = Files.createTempDirectory("budgetbuddy-v190-sync").toFile()
            try {
                val clock = TestClock(1_800_000_000_000)
                val left = FinanceStore(folder.resolve("left.db").path, clock)
                left.featureFlags.setEnabled(FeatureFlag.AUTO_CATEGORIZE, true)
                val right = FinanceStore(folder.resolve("right.db").path, clock)
                right.saveAddedBudget(AddedBudgetDraft("Right device only", 100_000L))
                val remote = MockHrana()
                val a = engine(left, remote, clock)
                val b = engine(right, remote, clock)
                val cfg = SyncSettingsInput("libsql://example.turso.io", "demo-token", encrypted, "sync test passphrase")
                val cash = left.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 20_000_000))
                val card = left.createAccount(OpeningWallet(AccountDetails("Card", AccountGroup.CREDIT_CARD, creditLimit = 20_000_000)))
                val category = left.listCategories(CategoryType.EXPENSE).first { !it.isSystem }.id
                val due = LocalDate(2027, 3, 1)
                val event = left.saveAddedBudget(AddedBudgetDraft("Local trip", 15_000_000, end = due))
                val ruleId = left.categorization.saveRule(CategoryRuleDraft("laptop", category,
                    conditions = RuleConditionGroup(MatchMode.ALL, listOf(RuleCondition.TextCondition(TextTarget.NOTE, TextOperator.CONTAINS, "laptop"))),
                    actions = listOf(RuleAction.AssignToBudget(event))))
                val id = left.installments.create(
                    TransactionDetails(TransactionType.EXPENSE, 12_000_000, card, categoryId = category,
                        note = "Laptop purchase", transactionAt = clock.now()),
                    InstallmentDraft(12, 1_025_000, due), TimeZone.UTC,
                )
                assertTrue(a.connect(cfg))
                assertSynced(a)
                assertTrue(b.connect(cfg))
                assertSynced(b)
                assertSynced(a)

                val wireBudget = remote.all("budgets").single { it.text("budget_mode") == "ADDED_ONLY" &&
                    it.text("id") == left.syncChanges("").single { record ->
                        record.table.local == "budgets" && record.fields["title"] == SqlValue.Text("Local trip")
                    }.id }
                assertEquals(encrypted, wireBudget.text("title")?.startsWith(SyncFieldCipher.prefix))
                if (!encrypted) assertEquals("Local trip", wireBudget.text("title"))

                val copiedEvent = right.snapshot().addedBudgets.single { it.draft.title == "Local trip" }
                assertNotEquals(event, copiedEvent.id)
                assertEquals(due, copiedEvent.draft.end)
                val copiedRule = right.snapshot().categorization.userRules.single { it.id == ruleId }
                assertEquals(listOf(RuleAction.AssignToBudget(copiedEvent.id)), copiedRule.draft.actions)
                val copiedPlan = right.snapshot().recurringSeries.single()
                val origin = right.listTransactions().single { it.id == copiedPlan.installment?.originTransactionId }
                assertEquals(copiedEvent.id, origin.details.addedBudgetId)
                assertEquals(-12_000_000L, checkNotNull(balances(right)["Card"]))

                // Both offline devices record the same first payment. Its stable identity merges the two rows.
                left.installments.pay(id, cash, early = false, zone = TimeZone.UTC)
                val rightCash = right.listAccounts().single { it.details.name == "Cash" }.id
                clock.value += 100
                right.installments.pay(id, rightCash, early = false, zone = TimeZone.UTC)
                assertSynced(a)
                assertSynced(b)
                assertSynced(a)
                assertEquals(mapOf("Cash" to 18_975_000L, "Card" to -11_000_000L), balances(right))
                assertEquals(balances(right), balances(left))
                assertEquals(1, right.snapshot().recurringSeries.single().installment?.paid)
                assertEquals(1, remote.all("transactions").count { it.text("recurring_id") == id && it.text("type") == "TRANSFER" })

                // One device reaches payment three while the other pays the rest from payment two.
                left.installments.pay(id, cash, early = false, zone = TimeZone.UTC)
                left.installments.pay(id, cash, early = false, zone = TimeZone.UTC)
                clock.value += 100
                right.installments.pay(id, rightCash, early = true, zone = TimeZone.UTC)
                repeat(3) { assertSynced(a); assertSynced(b) }
                assertEquals(mapOf("Cash" to 7_975_000L, "Card" to 0L), balances(right))
                assertEquals(balances(right), balances(left))
                assertEquals(RecurringStatus.COMPLETED, left.snapshot().recurringSeries.single().status)
                assertEquals(12, right.snapshot().recurringSeries.single().installment?.paid)
                FinanceSchema.open(right.path.toString()).use(FinanceSchema::validateBackup)
            } finally {
                folder.deleteRecursively()
            }
        }
    }

    @Test
    fun intelligenceStaysLocalAndConfirmedSchedulesSyncWithLedgerEvidence() = runBlocking {
        val folder = Files.createTempDirectory("budgetbuddy-intelligence-sync").toFile()
        try {
            val today = LocalDate(2026, 12, 11)
            val zone = TimeZone.UTC
            val clock = TestClock(today.atStartOfDayIn(zone).toEpochMilliseconds())
            val left = FinanceStore(folder.resolve("left.db").path, clock)
            val right = FinanceStore(folder.resolve("right.db").path, clock)
            val remote = MockHrana()
            val a = engine(left, remote, clock)
            val b = engine(right, remote, clock)
            val cash = left.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 5_000_000))
            val category = left.listCategories().single { it.name == "Food & Drinks" }.id
            fun post(amount: Long, at: LocalDate, name: String) = left.recordTransaction(
                TransactionDetails(TransactionType.EXPENSE, amount, cash, categoryId = category,
                    transactionAt = at.atStartOfDayIn(zone), rawMerchant = name), zone, allowRuleCategory = false).single()

            for (week in 1..3) post(50_000, today.plusDays(-7 * week), "Grocer")
            val outlier = post(200_000, today, "Grocer")
            for (month in 10..12) post(100_000, LocalDate(2026, month, 8), "Streaming")
            left.intelligenceLocal.split("Media plan", "Streaming")
            val identity = left.intelligenceLocal.state(0).merchants.merchants.single()
            left.intelligenceLocal.addAlias(identity.id, "Local alias only")
            left.intelligenceLocal.save(IntelligencePreferences(personalization = true))
            left.intelligenceLocal.recordAction(IntelligenceAction.BUDGETS)
            val period = IntelligencePeriod(DateRange(today.plusDays(-6), today), today, zone)
            left.intelligenceLocal.confirmSubscription(left.intelligence.overview(period).subscriptions.single(), today, zone)

            val inputs = SyncSettingsInput("libsql://example.turso.io", "demo-token", true, "test passphrase")
            assertTrue(a.connect(inputs))
            assertSynced(a)
            assertTrue(b.connect(inputs))
            assertSynced(b)
            assertEquals(IntelligencePreferences(), right.intelligenceLocal.preferences())
            assertTrue(right.intelligenceLocal.state(0).merchants.merchants.isEmpty())
            assertEquals(IntelligenceAction.NEW_TRANSACTION, right.intelligenceLocal.state(0).actions.first())
            assertEquals("Media plan", right.snapshot().recurringSeries.single().title)
            assertTrue(remote.all("recurring_transactions").single().text("title")!!.startsWith(SyncFieldCipher.prefix))
            assertTrue(right.intelligence.overview(period).subscriptions.isEmpty())

            right.intelligenceLocal.save(IntelligencePreferences(anomaliesEnabled = true, historyWeeks = 3))
            val reported = right.intelligence.overview(period).anomalies.single()
            assertEquals(200_000L, reported.current.idr)
            left.deleteTransaction(outlier)
            assertSynced(a)
            assertSynced(b)
            val updated = right.intelligence.overview(period)
            assertTrue(updated.anomalies.isEmpty())
            assertTrue(reported.evidence.none { it in updated.evidence })
            assertEquals(balances(left), balances(right))
            FinanceSchema.open(right.path.toString()).use(FinanceSchema::validateBackup)
        } finally {
            folder.deleteRecursively()
        }
    }

    private suspend fun assertSynced(engine: SyncEngine) {
        assertFalse(engine.syncOnce())
        assertEquals(SyncStatus.SYNCED, engine.state.value.status)
    }

    private fun balances(store: FinanceStore) = store.listAccounts().associate { it.details.name to it.balance }

    private fun engine(store: FinanceStore, remote: MockHrana, clock: Clock): SyncEngine {
        val secret = object : SyncSecretStorage {
            var content: String? = null
            override suspend fun load() = content
            override suspend fun save(value: String?) { content = value }
        }
        return SyncEngine(store, SyncConfigStore(secret), JvmSyncCrypto, { _, _ -> remote }, clock)
    }
}

/** Exercises the same parameterized SQL as the HTTP client through a transaction-scoped SQLite mock. */
private class MockHrana : HranaTransport {
    private val database = FinanceSchema.open(":memory:")

    var failPreferenceReads = false

    override suspend fun <T> transaction(write: Boolean, run: suspend HranaSession.() -> T): T {
        database.execute("BEGIN")
        return try {
            val result = session.run()
            database.execute("COMMIT")
            result
        } catch (failure: Throwable) {
            database.execute("ROLLBACK")
            throw failure
        }
    }

    private val session = object : HranaSession {
        override suspend fun execute(statements: List<SyncStatement>, ignoreDuplicateColumns: Boolean): List<HranaResult> =
            statements.map { stmt ->
                if (failPreferenceReads && stmt.wantRows && "FROM financial_preferences" in stmt.sql) {
                    throw java.io.IOException("Synthetic preference transport failure")
                }
                if (!stmt.wantRows) {
                    database.execute(stmt.sql, *stmt.args.toTypedArray())
                    HranaResult(emptyList())
                } else HranaResult(when {
                    stmt.sql.startsWith("PRAGMA table_info") -> database.select(stmt.sql) { mapOf("name" to SqlValue.Text(it.getText(1))) }
                    stmt.sql.startsWith("SELECT 1") -> listOf(mapOf("1" to SqlValue.Integer(1L)))
                    stmt.sql.startsWith("SELECT coalesce") -> database.select(stmt.sql) { mapOf("seq" to SqlValue.Integer(it.getLong(0))) }
                    stmt.sql.startsWith("SELECT e2ee") -> database.select(stmt.sql) {
                        mapOf("e2ee" to SqlValue.Integer(it.getLong(0)), "salt" to it.readText(1), "verifier" to it.readText(2))
                    }
                    else -> selectWire(stmt.sql, stmt.args)
                })
            }
    }

    fun all(table: String) = selectWire("SELECT t.* FROM $table t", emptyList())

    private fun selectWire(sql: String, args: List<SqlValue>): List<Map<String, SqlValue>> {
        val tableName = sql.substringAfter("FROM ").substringBefore(' ')
        val table = syncTables.single { it.remote == tableName }
        val cols = listOf(Fields("id", Kind.TEXT), Fields("updated_hlc", Kind.TEXT),
            Fields("deleted_at_epoch", Kind.INTEGER), Fields("origin_device_id", Kind.TEXT)) +
            table.fields.map { it.copy(kind = it.remoteKind) }
        return database.select(sql.replace("t.*", cols.joinToString { "t.${it.name}" }), *args.toTypedArray()) { row ->
            cols.mapIndexed { index, field ->
                val value = if (row.isNull(index)) SqlValue.Null else when (field.kind) {
                    Kind.INTEGER -> SqlValue.Integer(row.getLong(index))
                    Kind.REAL -> SqlValue.Real(row.getDouble(index))
                    Kind.BLOB -> SqlValue.Blob(row.getBlob(index))
                    Kind.TEXT -> SqlValue.Text(row.getText(index))
                }
                field.name to value
            }.toMap()
        }
    }

    private fun app.financialgps.data.SQLiteStatement.readText(index: Int): SqlValue =
        if (isNull(index)) SqlValue.Null else SqlValue.Text(getText(index))
}
