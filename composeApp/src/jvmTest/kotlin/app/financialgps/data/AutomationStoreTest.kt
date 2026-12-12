package app.financialgps.data

import app.financialgps.automation.*
import app.financialgps.domain.*
import app.financialgps.sync.JvmSyncCrypto
import app.financialgps.sync.SqlValue
import app.financialgps.sync.SyncFieldCipher
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class AutomationStoreTest {
    private val date = LocalDate(2026, 12, 12)
    private val begin = Instant.parse("2026-12-12T06:00:00Z")
    private class AdjustableClock(var at: Instant) : Clock { override fun now() = at }

    @Test
    fun replayAndPairingPreserveBalancesAndWriteTheFeeAsOneCommit() = withStore { store, clock ->
        val bca = store.listAccounts().first { it.details.name == "BCA" }
        val cash = store.listAccounts().first { it.details.name == "Cash" }
        val engine = store.automation
        engine.setMonitoredApp("id.dana", true, bca.id)
        engine.setMonitoredApp("ovo.id", true, cash.id)
        val outgoing = ProgrammableTransactionPayload(source = "id.dana", rawText = "Transfer keluar Rp 22.500\nRRN AB431955")
        val incoming = ProgrammableTransactionPayload(source = "ovo.id", rawText = "Dana masuk Rp 20.000\nRRN AB431955")
        val prior = assertNotNull(engine.ingest(AutomationSource.NOTIFICATION, outgoing, zone = TimeZone.UTC))
        assertEquals(22_500L, prior.amount)
        clock.at += 1.minutes
        assertNull(engine.ingest(AutomationSource.NOTIFICATION, outgoing, zone = TimeZone.UTC))
        val pair = assertNotNull(engine.ingest(AutomationSource.NOTIFICATION, incoming, zone = TimeZone.UTC))
        assertEquals(pair.id, engine.snapshot().drafts.single().id)
        assertEquals(20_000L, pair.amount)
        assertEquals(2_500L, pair.adminFee)
        assertEquals(listOf(200_000L, 100_000L), store.listAccounts().map { it.balance })
        assertFalse(store.syncChanges("").any { it.table.local == "staging_transactions" })
        assertTrue(engine.confirm(pair.id, TimeZone.UTC))
        assertEquals(listOf(177_500L, 120_000L), store.listAccounts().map { it.balance })
        assertFalse(engine.confirm(pair.id, TimeZone.UTC))
        val ledger = store.listTransactions()
        val transfer = ledger.single { it.details.type == TransactionType.TRANSFER }
        assertEquals(2_500L, ledger.single { it.parentTransactionId == transfer.id }.details.amount)
        assertTrue(store.syncChanges("").any { it.table.remote == "transactions" && it.hlc.isNotEmpty() })
    }

    @Test
    fun untrustedArchivedAndOverCapUriDraftsStayPending() = withStore { store, _ ->
        val engine = store.automation
        val category = store.listCategories().first { it.name == "Food & Drinks" }
        val wallet = store.listAccounts().first()
        val key = runBlocking { engine.key() }
        val base = ProgrammableTransactionPayload(amount = 25_000, category = category.name, fromWallet = wallet.details.name,
            autoPost = true, note = "Lunch")
        val rejected = assertNotNull(engine.ingest(AutomationSource.URI_TX, base))
        assertEquals(StagingStatus.PENDING, rejected.status)
        val overCap = assertNotNull(engine.ingest(AutomationSource.URI_TX, base.copy(amount = 250_001, token = key, note = "Too much")))
        assertEquals(StagingStatus.PENDING, overCap.status)
        val accepted = assertNotNull(engine.ingest(AutomationSource.URI_TX, base.copy(note = "Authorized", token = key)))
        assertEquals(StagingStatus.AUTO_POSTED, accepted.status)
        assertEquals(175_000L, store.listAccounts().first().balance)
        assertTrue(engine.snapshot().drafts.none { key in it.raw })
        store.removeAccount(wallet.id, AccountRemoval.ARCHIVE)
        val archived = assertNotNull(engine.ingest(AutomationSource.URI_TX, base.copy(note = "Archived", token = key)))
        assertNull(archived.from)
        assertEquals(StagingStatus.PENDING, archived.status)
    }

    @Test
    fun smartRulesAndLearningRunInsideConfirmation() = withStore { store, _ ->
        val food = store.listCategories().first { it.name == "Food & Drinks" }.id
        val condition = RuleCondition.TextCondition(TextTarget.NOTE, TextOperator.CONTAINS, "coffee")
        store.categorization.saveRule(CategoryRuleDraft("", food, ruleName = "Coffee",
            conditions = RuleConditionGroup(MatchMode.ALL, listOf(condition)),
            actions = listOf(RuleAction.RenameTitle("Coffee Shop"), RuleAction.SetCategory(food),
                RuleAction.SetOrAppendNote("Office", NoteActionMode.APPEND), RuleAction.ExcludeFromBudget())))
        val engine = store.automation
        val draft = assertNotNull(engine.ingest(AutomationSource.URI_TX,
            ProgrammableTransactionPayload(amount = 10_000, fromWallet = "Cash", note = "coffee")))
        assertEquals(ClassifierTier.V1_8_1_SMART_RULE, draft.tier)
        assertEquals(food, draft.category)
        assertTrue(engine.confirm(draft.id))
        val saved = store.listTransactions().single { it.details.title == "Coffee Shop" }.details
        assertEquals(food, saved.categoryId)
        assertEquals(1, saved.note.orEmpty().split("Office").size - 1)
        assertTrue(saved.excludeFromBudget)
        assertTrue(store.snapshot().categorization.learnedRules.any { it.normalizedKeyword == "coffee shop" })
        val synced = store.syncChanges("").single { it.table.remote == "merchant_category_memory" }
        assertTrue(synced.table.byName.getValue("normalized_merchant").sensitive)
        assertNotEquals("coffee shop", synced.id)
        val decoded = runBlocking {
            val cipher = SyncFieldCipher(JvmSyncCrypto, ByteArray(32))
            val wire = cipher.transform(synced, encrypt = true)
            val encrypted = wire.fields.getValue("normalized_merchant") as SqlValue.Text
            assertTrue(encrypted.value.startsWith(SyncFieldCipher.prefix))
            assertEquals(synced.fields.getValue("category_id"), wire.fields.getValue("category_id"))
            cipher.transform(wire, encrypt = false)
        }
        assertEquals(synced, decoded)
        val receiver = FinanceStore(store.path.parent!!.resolve("receiver.db").toString(), AdjustableClock(begin))
        receiver.mergeSyncChanges(store.syncChanges("").map { if (it.id == synced.id) decoded else it }, receiver.syncIdentity())
        assertEquals(false, receiver.automation.snapshot().trustedMerchants["coffee shop"])
        assertTrue(receiver.automation.snapshot().drafts.isEmpty())
    }

    @Test
    fun savingsTopUpAndLoanArePostedThroughTheSameLedgerGate() = withStore { store, _ ->
        val engine = store.automation
        val wallet = store.listAccounts().first()
        val pocket = store.assetRepository.create(AssetDetails("Vacation", AssetType.SAVINGS_POCKET, date), 5_000, null, null)
        val topUp = assertNotNull(engine.ingest(AutomationSource.URI_TX,
            ProgrammableTransactionPayload(type = "savings_topup", amount = 12_500, fromWallet = wallet.details.name,
                savingsPocketId = pocket)))
        assertTrue(engine.confirm(topUp.id, TimeZone.UTC))
        assertEquals(17_500L, store.snapshot().assetBook.holdings.single { it.id == pocket }.principal)
        assertEquals(187_500L, store.listAccounts().first().balance)
        val borrow = assertNotNull(engine.ingest(AutomationSource.URI_TX,
            ProgrammableTransactionPayload(type = "debt", amount = 50_000, toWallet = wallet.details.name,
                debtDirection = "borrow", counterparty = "Ani")))
        assertTrue(engine.confirm(borrow.id, TimeZone.UTC))
        assertEquals(237_500L, store.listAccounts().first().balance)
        assertEquals(50_000L, store.listDebts().single().principal)
    }

    @Test
    fun rollbackKeepsDraftPendingWhenAWriteFails() = withStore { store, _ ->
        val engine = store.automation
        val draft = assertNotNull(engine.ingest(AutomationSource.URI_TX,
            ProgrammableTransactionPayload(amount = 10_000, fromWallet = "BCA", category = "Food & Drinks", note = "Lunch")))
        FinanceSchema.open(store.path.toString()).use {
            it.execSQL("CREATE TRIGGER fail_draft_post BEFORE UPDATE OF status ON staging_transactions BEGIN SELECT RAISE(ABORT, 'test failure'); END")
        }
        assertFails { engine.confirm(draft.id) }
        assertEquals(200_000L, store.listAccounts().first().balance)
        assertEquals(draft.id, engine.snapshot().drafts.single().id)
        assertTrue(store.syncChanges("").none { it.table.remote == "merchant_category_memory" })
    }

    @Test
    fun syncRebuildsSavingsAndDebtWithoutReissuingParentClocks() = withStore { first, clock ->
        val secondClock = AdjustableClock(begin)
        val second = FinanceStore(first.path.parent!!.resolve("second.db").toString(), secondClock)
        val wallet = first.listAccounts().first().id
        val regular = first.assetRepository.create(AssetDetails("Vacation", AssetType.SAVINGS_POCKET, date), 10_000, null, null)
        val legacy = first.assetRepository.create(AssetDetails("Old savings", AssetType.SAVINGS_POCKET, date), 10_000, null, null)
        FinanceSchema.open(first.path.toString()).use { db ->
            db.execSQL("DELETE FROM asset_ledger_entries WHERE asset_id = '$legacy'")
        }
        val debt = first.recordLoan(DebtDirection.LEND, "Test", 100_000, wallet, begin)
        second.mergeSyncChanges(first.syncChanges(""), second.syncIdentity())
        val otherWallet = second.listAccounts().first { it.details.name == "BCA" }.id
        clock.at += 1.minutes
        secondClock.at += 2.minutes
        for (id in listOf(regular, legacy)) {
            first.assetRepository.moveSavings(id, wallet, 20_000, false)
            second.assetRepository.moveSavings(id, otherWallet, 30_000, false)
        }
        first.repayDebt(debt, 20_000, wallet, clock.at)
        second.repayDebt(debt, 30_000, otherWallet, secondClock.at)
        val firstChanges = first.syncChanges("")
        val secondChanges = second.syncChanges("")
        val winningHlc = secondChanges.filter { it.id in setOf(regular, legacy, debt) }.associate { it.id to it.hlc }
        first.mergeSyncChanges(secondChanges, first.syncIdentity())
        second.mergeSyncChanges(firstChanges, second.syncIdentity())
        for (store in listOf(first, second)) {
            assertEquals(listOf(60_000L, 60_000L), store.snapshot().assetBook.holdings.map { it.principal })
            assertEquals(50_000L, store.listDebts().single().remaining)
            assertEquals(DebtStatus.PARTIAL, store.listDebts().single().status)
            assertEquals(winningHlc, store.syncChanges("").filter { it.id in winningHlc }.associate { it.id to it.hlc })
        }
    }

    @Test
    fun manualAutoAndInboxPaymentsConvergeOnOneRecurringTransaction() = withStore { first, clock ->
        val secondClock = AdjustableClock(begin)
        val second = FinanceStore(first.path.parent!!.resolve("second.db").toString(), secondClock)
        val wallet = first.listAccounts().first().id
        val food = first.listCategories().first { it.name == "Food & Drinks" }.id
        val expense = RecurringSeries("", "Office food", "Office food", TransactionType.EXPENSE, 12_000, wallet, food,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = date.day), date)
        val manualId = first.recurring.save(expense, TimeZone.UTC)
        val autoId = first.recurring.save(expense.copy(title = "Auto coffee", amount = 7_000, mode = RecurringMode.AUTO_RECORD),
            TimeZone.UTC, separate = true)
        second.mergeSyncChanges(first.syncChanges(""), second.syncIdentity())
        second.completeLinkedOnboarding()
        clock.at += 1.minutes
        secondClock.at += 2.minutes
        val manual = first.snapshot().recurringOccurrences.single { it.seriesId == manualId && it.date == date }
        first.recurring.resolve(manual.id, TimeZone.UTC, 12_000, RecurringAmountScope.ONLY_THIS,
            TransactionDetails(TransactionType.EXPENSE, 12_000, wallet, categoryId = food, title = expense.title, transactionAt = begin))
        val captured = assertNotNull(second.automation.ingest(AutomationSource.URI_TX,
            ProgrammableTransactionPayload(amount = 12_000, fromWallet = "BCA", category = "Food & Drinks", note = "Office food"), zone = TimeZone.UTC))
        assertEquals(manualId, captured.recurring)
        assertTrue(second.automation.confirm(captured.id, TimeZone.UTC))
        first.recurring.refresh(TimeZone.UTC, scan = false)
        second.recurring.refresh(TimeZone.UTC, scan = false)
        val firstChanges = first.syncChanges("")
        val secondChanges = second.syncChanges("")
        first.mergeSyncChanges(secondChanges, first.syncIdentity())
        second.mergeSyncChanges(firstChanges, second.syncIdentity())
        for (store in listOf(first, second)) {
            val paid = store.snapshot().recurringOccurrences.filter { it.seriesId in setOf(manualId, autoId) && it.status == OccurrenceStatus.PAID }
            assertEquals(2, paid.size)
            assertEquals(listOf(7_000L, 12_000L), store.listTransactions().filter { it.details.type == TransactionType.EXPENSE }
                .map { it.details.amount }.sorted())
            assertEquals(181_000L, store.listAccounts().first { it.details.name == "BCA" }.balance)
        }
    }

    @Test
    fun mismatchedPaymentsStaySeparateAndInvalidUriRequiresReview() = withStore { store, _ ->
        val engine = store.automation
        val bca = store.listAccounts().first().id
        val cash = store.listAccounts().last().id
        engine.setMonitoredApp("id.dana", true, bca)
        engine.setMonitoredApp("ovo.id", true, cash)
        assertEquals(DraftType.EXPENSE, engine.ingest(AutomationSource.NOTIFICATION,
            ProgrammableTransactionPayload(source = "id.dana", rawText = "Pembayaran QRIS Rp 25.000 di Kopi"))?.type)
        assertEquals(DraftType.INCOME, engine.ingest(AutomationSource.NOTIFICATION,
            ProgrammableTransactionPayload(source = "ovo.id", rawText = "Dana masuk Rp 25.000 dari refund"))?.type)
        val key = runBlocking { engine.key() }
        val invalid = assertNotNull(engine.ingest(AutomationSource.URI_TX, ProgrammableTransactionPayload(
            type = "expnese", amount = 13_000, fromWallet = "BCA", category = "Food & Drinks", autoPost = true, token = key,
        )))
        assertEquals(StagingStatus.PENDING, invalid.status)
        assertEquals("Choose a valid transaction type", engine.snapshot().drafts.single { it.id == invalid.id }.reviewReason)
        assertTrue(store.listTransactions().none { it.details.amount == 13_000L })
    }

    @Test
    fun statementIdentityKeepsDifferentDatesAndIdenticalSameDayRows() = withStore { store, clock ->
        val engine = store.automation
        val wallet = store.listAccounts().first().id
        val rows = statementRows("bank.csv", """
            Tanggal;Keterangan;Jumlah
            10/12/2026;Kopi;-15000
            11/12/2026;Kopi;-15000
            11/12/2026;Kopi;-15000
            11/12/2026;Refund;+15000
            invalid;Unknown;15000
        """.trimIndent(), TimeZone.UTC)
        assertEquals(StatementImportSummary(4, 0, 1), engine.importStatement(wallet, rows, TimeZone.UTC))
        assertEquals(3, engine.snapshot().drafts.count { it.type == DraftType.EXPENSE })
        assertEquals(1, engine.snapshot().drafts.count { it.type == DraftType.INCOME })
        clock.at += 2.minutes
        assertEquals(StatementImportSummary(0, 4, 1), engine.importStatement(wallet, rows, TimeZone.UTC))
        assertEquals(StatementImportSummary(4, 0, 1), engine.importStatement(store.listAccounts().last().id, rows, TimeZone.UTC))
    }

    @Test
    fun backupOmitsLegacyKeysAndRestoreRotatesSecureKey() = withStore { store, _ ->
        val service = FileDatabasePortabilityService(store)
        val original = runBlocking { store.automation.key() }
        FinanceSchema.open(store.path.toString()).use { db ->
            db.execSQL("UPDATE app_settings SET automation_uri_token = '$original'")
        }
        val path = store.path.parent!!.resolve("backup.db").toString()
        service.exportDatabaseFile(path)
        FinanceSchema.open(path).use { db ->
            assertEquals(0L, db.longValue("SELECT count(automation_uri_token) FROM app_settings"))
        }
        assertFalse(java.io.File(path).readBytes().decodeToString().contains(original))
        service.validateAndRestoreDatabaseFile(path)
        assertNull(store.automation.snapshot().settings.localKey)
        val replacement = runBlocking { store.automation.key() }
        assertNotEquals(original, replacement)
        assertEquals(replacement, runBlocking { store.automation.key() })
    }

    @Test
    fun migrationFillsLegacyOpeningPrincipalAndClearsLegacyKey() = withStore { store, clock ->
        val wallet = store.listAccounts().first().id
        val id = store.assetRepository.create(AssetDetails("Older pocket", AssetType.SAVINGS_POCKET, date), 17_000, null, null)
        val legacyKey = "bb_2131241235678901"
        store.assetRepository.moveSavings(id, wallet, 3_000, false)
        FinanceSchema.open(store.path.toString()).use { database ->
            database.execSQL("DELETE FROM asset_ledger_entries WHERE asset_id = '$id' AND kind = 'OPEN'")
            database.execSQL("UPDATE app_settings SET automation_uri_token = '$legacyKey'")
            database.removeLedgerHardeningSchema()
            database.execSQL("PRAGMA user_version = 14")
        }
        val upgraded = FinanceStore(store.path.toString(), clock)
        FinanceSchema.open(upgraded.path.toString()).use { database ->
            assertEquals(16L, database.longValue("PRAGMA user_version"))
            assertEquals(17_000L, database.longValue("SELECT principal_base_idr FROM savings_investment_accounts WHERE id = '$id'"))
            assertEquals(0L, database.longValue("SELECT count(automation_uri_token) FROM app_settings"))
            FinanceSchema.validateBackup(database)
        }
        assertEquals(20_000L, upgraded.snapshot().assetBook.holdings.single().principal)
    }

    @Test
    fun concurrentRepaymentRetainsActiveWriteOffStatus() = withStore { first, clock ->
        val otherClock = AdjustableClock(begin)
        val second = FinanceStore(first.path.parent!!.resolve("second.db").toString(), otherClock)
        val wallet = first.listAccounts().first().id
        val debt = first.recordLoan(DebtDirection.LEND, "Test", 100_000, wallet, begin)
        second.mergeSyncChanges(first.syncChanges(""), second.syncIdentity())
        val otherWallet = second.listAccounts().first { it.details.name == "BCA" }.id
        clock.at += 1.minutes
        otherClock.at += 2.minutes
        first.writeOffDebt(debt, clock.at)
        second.repayDebt(debt, 30_000, otherWallet, otherClock.at)
        val firstChanges = first.syncChanges("")
        val secondChanges = second.syncChanges("")
        first.mergeSyncChanges(secondChanges, first.syncIdentity())
        second.mergeSyncChanges(firstChanges, second.syncIdentity())
        for (store in listOf(first, second)) {
            val record = store.listDebts().single()
            assertEquals(30_000L, record.repaid)
            assertEquals(DebtStatus.WRITTEN_OFF, record.status)
        }
    }

    @Test
    fun everydayVoiceExpenseResolvesCashAndFood() = withStore { store, _ ->
        val draft = runBlocking {
            store.automation.voice("jajan 10ribu beli es teh pakai cash", TimeZone.UTC, NoOpLocalSlmEngine).single()
        }
        assertEquals(10_000L, draft.amount)
        assertEquals(store.listAccounts().single { it.details.group == AccountGroup.CASH }.id, draft.from)
        assertEquals(store.listCategories().single { it.name == "Food & Drinks" }.id, draft.category)
        assertEquals(StagingStatus.PENDING, draft.status)
    }

    @Test
    fun customAppsSurviveMigrationAndStayDeviceLocal() = withStore { store, clock ->
        val wallet = store.listAccounts().first().id
        store.automation.setMonitoredApp("id.co.bri.brimo", true, wallet)
        FinanceSchema.open(store.path.toString()).use { database ->
            database.removeAssistantSchema()
            database.execSQL("PRAGMA user_version = 15")
        }
        val migrated = FinanceStore(store.path.toString(), clock)
        assertTrue(migrated.automation.isMonitoring("id.co.bri.brimo"))
        assertEquals(wallet, migrated.automation.snapshot().monitoredApps.getValue("id.co.bri.brimo").walletId)
        migrated.automation.setMonitoredApp("id.co.bni.wondr", true, wallet, "wondr")
        val reopened = FinanceStore(store.path.toString(), clock)
        assertEquals(MonitoredApp(wallet, "wondr"), reopened.automation.snapshot().monitoredApps.getValue("id.co.bni.wondr"))
        assertTrue(reopened.automation.isMonitoring("id.co.bni.wondr"))
        reopened.automation.updateSettings { it.copy(captureNotifications = false) }
        assertFalse(reopened.automation.isMonitoring("id.co.bni.wondr"))
        assertTrue(reopened.automation.snapshot().settings.enabled)
        assertFalse(reopened.syncChanges("").any { it.table.local == "automation_monitored_apps" })
    }

    private fun withStore(run: (FinanceStore, AdjustableClock) -> Unit) {
        val root = Files.createTempDirectory("bb-automation").toFile()
        try {
            val clock = AdjustableClock(begin)
            val store = FinanceStore(root.resolve("budgetbuddy.db").absolutePath, clock)
            store.completeOnboarding(AppSettings(), listOf(
                OpeningWallet(AccountDetails("BCA", AccountGroup.BANK), 200_000),
                OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 100_000),
            ))
            run(store, clock)
        } finally {
            root.deleteRecursively()
        }
    }
}
