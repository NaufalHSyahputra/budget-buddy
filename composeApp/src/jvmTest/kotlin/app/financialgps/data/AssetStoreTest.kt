package app.financialgps.data

import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AssetAccounting
import app.financialgps.domain.AssetDetails
import app.financialgps.domain.AssetEventKind
import app.financialgps.domain.AssetGroup
import app.financialgps.domain.AssetType
import app.financialgps.domain.DateRange
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.GoldSource
import app.financialgps.domain.NetBalanceCalculator
import app.financialgps.domain.PaydayRule
import app.financialgps.domain.ReportWindow
import app.financialgps.domain.ReportsAnalyticsEngine
import app.financialgps.domain.TransactionType
import app.financialgps.domain.UnitLabel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class AssetStoreTest {
    @Test
    fun flagIsReactivePersistentAndNonDestructive() = withStore { store, clock ->
        val flag = FeatureFlag.INVESTMENTS
        val amount = 5_000_000L
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Blu", AccountGroup.BANK), 10_000_000))
        val manager = store.featureFlags
        assertFalse(manager.observe(flag).value)
        assertNull(manager.disableWarning(flag))
        assertFails { store.assetRepository.create(deposit(clock), amount, null, wallet) }
        runBlocking { manager.setEnabled(flag, true) }
        assertTrue(manager.observe(flag).value)
        val id = store.assetRepository.create(deposit(clock), amount, null, wallet)
        assertNotNull(manager.disableWarning(flag))
        assertEquals(10_000_000L, net(store))
        runBlocking { manager.setEnabled(flag, false) }
        assertFalse(runBlocking { manager.observe(flag).first() })
        assertEquals(10_000_000L, net(store))
        val reopened = FinanceStore(store.path.toString(), clock)
        assertFalse(reopened.featureFlags.isEnabled(flag))
        assertEquals(id, reopened.snapshot().assetBook.holdings.single().id)
        runBlocking { reopened.featureFlags.setEnabled(flag, true) }
        assertEquals(10_000_000L, net(reopened))
    }

    @Test
    fun newAllocationsAndExistingAssetsDoNotInflateCashflowAndAreAtomic() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 10_000_000))
        val asset = store.assetRepository
        val pocket = AssetDetails("Emergency fund", AssetType.SAVINGS_POCKET, clock.today(), target = 8_000_000)
        val id = asset.create(pocket, 2_000_000, null, wallet)
        val existing = asset.create(pocket.copy(name = "Existing"), 1_000_000, null, null)
        asset.moveSavings(id, wallet, 500_000, false)
        asset.moveSavings(id, wallet, 250_000, true)
        val before = store.snapshot()
        assertFails { asset.moveSavings(id, wallet, 3_000_000, true) }
        assertFails { asset.create(pocket.copy(name = "Too much"), 25_000_000, null, wallet) }
        assertEquals(before, store.snapshot())
        assertEquals(7_750_000L, store.listAccounts().single().balance)
        assertEquals(3_250_000L, before.assetBook.total(AssetGroup.SAVINGS))
        assertEquals(11_000_000L, net(store))
        assertEquals(0L, cashflow(store, clock).summary.expense)
        assertEquals(0L, cashflow(store, clock).summary.income)
        assertEquals(3, store.listTransactions(TransactionFilter(type = TransactionType.TRANSFER)).size)
        assertTrue(before.assetBook.events.single { it.assetId == existing }.walletTx == null)
        val linked = before.ledger.first { it.assetId == id }
        assertFails { store.deleteTransaction(linked.id) }
        assertFails { store.editTransaction(linked.id, linked.details.copy(amount = 1)) }
        assertEquals(before, store.snapshot())
    }

    @Test
    fun disbursementPaysPrincipalOnceAndRolloverLogsOnlyEarnedInterest() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Blu", AccountGroup.BANK), 20_000_000))
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true) }
        val repo = store.assetRepository
        val principal = 10_000_000L
        val disburse = repo.create(deposit(clock), principal, null, wallet)
        val rollover = repo.create(deposit(clock).copy(name = "Rollover"), principal, null, wallet)
        val payout = 108_490L
        repo.settleDeposit(disburse, wallet, payout, rollover = false)
        repo.settleDeposit(rollover, null, payout, rollover = true, compound = true)
        val book = store.snapshot().assetBook
        assertFalse(book.holdings.single { it.id == disburse }.active)
        val extended = book.holdings.single { it.id == rollover }
        assertEquals(principal + payout, extended.principal)
        assertEquals(LocalDate(2027, 3, 6), extended.details.start)
        assertEquals(LocalDate(2027, 6, 6), extended.details.maturity)
        assertEquals(principal + payout, store.listAccounts().single().balance)
        assertEquals(20_000_000L + payout * 2L, net(store))
        assertEquals(216_980L, cashflow(store, clock).summary.income)
        assertTrue(store.listTransactions().single { it.assetId == rollover && !it.isAssetTransfer }.nonCashAssetProfit)
        assertFails { repo.settleDeposit(disburse, wallet, payout, rollover = false) }
    }

    @Test
    fun unitSaleUsesProportionalCostAndRealizedGainWithoutDoubleCredit() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Bank", AccountGroup.BANK), 8_000_000))
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true) }
        val repo = store.assetRepository
        val gold = AssetDetails("Emas", AssetType.UNIT_ASSET, clock.today(), unit = UnitLabel.GRAM, source = GoldSource.MANUAL,
            manualPrice = 2_000_000)
        val id = repo.create(gold, 5_000_000L, 2_500_000L, wallet)
        assertEquals(8_000_000L, net(store))
        repo.buyMore(id, 1_000_000, 2_000_000, wallet)
        repo.sell(id, 1_000_000, 2_300_000, wallet)
        assertEquals(3_300_000L, store.listAccounts().single().balance)
        assertEquals(8_300_000L, net(store))
        assertEquals(300_000L, cashflow(store, clock).summary.income)
        repo.sell(id, 500_000, 900_000, wallet)
        assertEquals(4_200_000L, store.listAccounts().single().balance)
        assertEquals(100_000L, cashflow(store, clock).summary.expense)
        assertEquals(8_200_000L, net(store))
    }

    @Test
    fun priceSyncIsOptInAndThrottledAndKeepsLastQuoteOnFailure() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Bank", AccountGroup.BANK), 8_000_000))
        var requests = 0
        var online = true
        val sync = GoldPriceSyncService(store, clock) { url ->
            assertTrue(url.endsWith("/api/prices/pegadaian"))
            requests++
            check(online)
            """{"data":[{"weight":1,"weightUnit":"gr","sellPrice":2600000,"buybackPrice":2200000}]}"""
        }
        val repo = store.assetRepository
        runBlocking {
            assertEquals(GoldRefreshResult.SKIPPED, sync.refresh(GoldSource.PEGADAIAN))
            store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true)
            repo.create(AssetDetails("Pegadaian", AssetType.UNIT_ASSET, clock.today(),
                unit = UnitLabel.GRAM, source = GoldSource.PEGADAIAN), 4_000_000, 2_000_000, wallet)
            assertEquals(GoldRefreshResult.SKIPPED, sync.refresh(GoldSource.PEGADAIAN, manual = false))
            assertEquals(0, requests)
            assertEquals(8_000_000L, net(store))
            repo.updatePreferences { it.copy(autoSync = true) }
            assertEquals(GoldRefreshResult.UPDATED, sync.refresh(GoldSource.PEGADAIAN, manual = false))
            assertEquals(8_400_000L, net(store))
            assertEquals(1, requests)
            assertEquals(GoldRefreshResult.TRY_AGAIN_SOON, sync.refresh(GoldSource.PEGADAIAN))
            clock.at += 23.hours
            assertEquals(GoldRefreshResult.SKIPPED, sync.refresh(GoldSource.PEGADAIAN, manual = false))
            clock.at += 1.hours
            online = false
            assertEquals(GoldRefreshResult.FROM_CACHE, sync.refresh(GoldSource.PEGADAIAN, manual = false))
            assertEquals(2, requests)
            assertEquals(GoldRefreshResult.TRY_AGAIN_SOON, sync.refresh(GoldSource.PEGADAIAN, manual = false))
            assertEquals(8_400_000L, net(store))
            store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, false)
            assertEquals(GoldRefreshResult.SKIPPED, sync.refresh(GoldSource.PEGADAIAN))
            clock.at += 24.hours
            online = true
            assertEquals(GoldRefreshResult.SKIPPED, sync.refresh(GoldSource.PEGADAIAN, manual = false))
            assertEquals(2, requests)
            assertTrue(store.snapshot().assetBook.preferences.autoSync)
            store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true)
            assertEquals(GoldRefreshResult.UPDATED, sync.refresh(GoldSource.PEGADAIAN, manual = false))
            assertEquals(3, requests)
        }
        assertTrue(store.snapshot().assetBook.events.any { it.kind == AssetEventKind.REVALUE })
        val reopened = FinanceStore(store.path.toString(), clock)
        assertEquals(2_200_000L, reopened.snapshot().assetBook.quotes[GoldSource.PEGADAIAN]?.buyback)
    }


    @Test
    fun legacyHiddenInvestmentsKeepSavedPricePreferenceWithoutStartingNetworkWork() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Wallet", AccountGroup.CASH), 8_000_000))
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true) }
        store.assetRepository.create(AssetDetails("Gold", AssetType.UNIT_ASSET, clock.today(),
            unit = UnitLabel.GRAM, source = GoldSource.PEGADAIAN), 4_000_000, 2_000_000, wallet)
        store.assetRepository.updatePreferences { it.copy(autoSync = true) }
        FinanceSchema.open(store.path.toString()).use { db ->
            db.execSQL("DELETE FROM feature_flags")
        }
        val upgraded = FinanceStore(store.path.toString(), clock)
        assertTrue(upgraded.snapshot().assetBook.preferences.autoSync)
        var requests = 0
        val refresh = GoldPriceSyncService(upgraded, clock) {
            requests++
            """{"data":[{"weight":1,"weightUnit":"gr","sellPrice":2600000,"buybackPrice":2200000}]}"""
        }
        runBlocking {
            assertEquals(GoldRefreshResult.SKIPPED, refresh.refresh(GoldSource.PEGADAIAN, manual = false))
            upgraded.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true)
            assertEquals(GoldRefreshResult.SKIPPED, refresh.refresh(GoldSource.PEGADAIAN, manual = false))
        }
        assertEquals(0, requests)
        val reopened = FinanceStore(store.path.toString(), clock)
        assertFalse(reopened.snapshot().assetBook.preferences.automaticRefreshEnabled)
        reopened.assetRepository.updatePreferences(confirmAutoSync = true) { it.copy(autoSync = true) }
        assertTrue(reopened.snapshot().assetBook.preferences.automaticRefreshEnabled)
    }

    @Test
    fun manualRefreshUsesDatedProviderHistoryAndPreservesNewerCachedQuotes() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Bank", AccountGroup.BANK), 8_000_000))
        val repo = store.assetRepository
        val requests = mutableListOf<String>()
        val series = """{"success":true,"data":[
          {"source":"pluang","weight":1,"weightUnit":"gram","sellPrice":2352473,"buybackPrice":2255701,"recordedDate":"2026-11-01"},
          {"source":"pluang","weight":1,"weightUnit":"gram","sellPrice":2300000,"buybackPrice":2180000,"recordedDate":"2026-10-31"}
        ]}"""
        var liveError = true
        val sync = GoldPriceSyncService(store, clock) { url ->
            requests.add(url.substringAfter("/api/prices/"))
            when {
                "/history?" in url -> series
                liveError -> error("Latest endpoint unavailable")
                else -> """{"success":true,"data":[{"source":"pluang","weight":1,"weightUnit":"gram","sellPrice":2400000,"buybackPrice":2300000,"recordedDate":"2026-12-06"}]}"""
            }
        }
        runBlocking {
            store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true)
            repo.create(AssetDetails("Pluang", AssetType.UNIT_ASSET, clock.today(),
                unit = UnitLabel.GRAM, source = GoldSource.PLUANG), 4_000_000, 2_000_000, wallet)
            assertEquals(GoldRefreshResult.FROM_HISTORY, sync.refresh(GoldSource.PLUANG))
            assertEquals(listOf("pluang", "pluang/history?length=50&material=gold"), requests)
            assertEquals(LocalDate(2026, 11, 1), store.snapshot().assetBook.quotes[GoldSource.PLUANG]?.date)
            assertEquals(2_255_701L, store.snapshot().assetBook.quotes[GoldSource.PLUANG]?.buyback)
            assertEquals(GoldRefreshResult.TRY_AGAIN_SOON, sync.refresh(GoldSource.PLUANG))
            assertEquals(2, requests.size)

            clock.at += 1.hours
            liveError = false
            assertEquals(GoldRefreshResult.UPDATED, sync.refresh(GoldSource.PLUANG))
            assertEquals(3, requests.size)
            clock.at += 1.hours
            liveError = true
            assertEquals(GoldRefreshResult.FROM_CACHE, sync.refresh(GoldSource.PLUANG))
            val cached = store.snapshot().assetBook.quotes.getValue(GoldSource.PLUANG)
            assertEquals(2_300_000L, cached.buyback)
            assertEquals(LocalDate(2026, 12, 6), cached.date)
            assertEquals(2, store.snapshot().assetBook.events.count { it.kind == AssetEventKind.REVALUE })
        }
    }

    @Test
    fun newlyListedSourceUsesItsPublishedKeyForRefreshAndStorage() = withStore { store, clock ->
        val source = GoldSource.HARGA_EMAS_NET
        val sync = GoldPriceSyncService(store, clock) { url ->
            assertEquals("https://logam-mulia-api.iamutaki.workers.dev/api/prices/hargaemas-net", url)
            """{"success":true,"data":[{"source":"hargaemas-net","material":"gold","currency":"IDR","weight":1,
                "weightUnit":"gr","sellPrice":2350000,"buybackPrice":2200000,"recordedDate":"2026-12-06"}]}"""
        }
        runBlocking {
            store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true)
            store.assetRepository.create(AssetDetails("Gold", AssetType.UNIT_ASSET, clock.today(),
                unit = UnitLabel.GRAM, source = source), 2_350_000, 1_000_000, sourceWallet = null)
            assertEquals(GoldRefreshResult.UPDATED, sync.refresh(source))
        }

        val reopened = FinanceStore(store.path.toString(), clock).snapshot().assetBook
        assertEquals(source, reopened.holdings.single().details.source)
        assertEquals(2_200_000L, reopened.quotes.getValue(source).buyback)
    }

    @Test
    fun versionThreeBackupsUpgradeAndNewBackupsCarryAssetRecords() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 5_000_000))
        val portability = SQLitePortabilityService(store)
        val legacy = store.path.parent!!.resolve("legacy.db").toString()
        portability.exportDatabaseFile(legacy)
        FinanceSchema.open(legacy).use { db ->
            db.removeAccountDetailsSchema()
            listOf("asset_ledger_entries", "savings_investment_accounts", "feature_flags", "asset_preferences",
                "gold_price_cache", "gold_sync_attempts", "dashboard_widget_prefs", "dashboard_settings", "reviewed_transactions").forEach { db.execSQL("DROP TABLE $it") }
            db.execSQL("ALTER TABLE app_settings DROP COLUMN selected_accent_theme")
            db.execSQL("DROP TABLE recurring_occurrences")
            db.execSQL("DROP TABLE recurring_series")
            db.execSQL("ALTER TABLE accounts DROP COLUMN credit_type")
            db.execSQL("ALTER TABLE accounts DROP COLUMN wallet_card_style")
            db.execSQL("ALTER TABLE transactions DROP COLUMN spending_tag")
            db.execSQL("ALTER TABLE transactions DROP COLUMN title")
            db.removeIntelligenceSchema()
            db.execSQL("DROP TABLE financial_preferences")
            db.execSQL("PRAGMA user_version = 3")
        }
        portability.validateAndRestoreDatabaseFile(legacy)
        assertEquals(5_000_000L, store.listAccounts().single().balance)
        assertFalse(store.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true) }
        store.assetRepository.create(deposit(clock), 1_000_000, null, wallet)
        val current = store.path.parent!!.resolve("current.db").toString()
        portability.exportDatabaseFile(current)
        portability.resetAllData()
        assertFalse(store.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        portability.validateAndRestoreDatabaseFile(current)
        assertTrue(store.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        assertEquals(5_000_000L, net(store))
    }

    private fun deposit(clock: MutableClock) = AssetDetails("Blu Deposito", AssetType.TIME_DEPOSIT,
        clock.today(), annualRate = 5.5, tax = true, maturity = AssetAccounting.maturity(clock.today(), 3))

    private fun cashflow(store: FinanceStore, clock: MutableClock): app.financialgps.domain.ReportCashflow {
        val snapshot = store.snapshot()
        return ReportsAnalyticsEngine.analyze(ReportWindow().resolve(clock.today(), PaydayRule(1)),
            TimeZone.UTC, snapshot.ledger, snapshot.categories)
    }

    private fun net(store: FinanceStore): Long {
        val snapshot = store.snapshot()
        return NetBalanceCalculator.calculate(snapshot.accounts, snapshot.debts, snapshot.assetBook).netBalance
    }

    private fun withStore(test: (FinanceStore, MutableClock) -> Unit) {
        val folder = Files.createTempDirectory("budgetbuddy-assets").toFile()
        try {
            val clock = MutableClock()
            test(FinanceStore(folder.resolve("financial-gps.db").absolutePath, clock), clock)
        } finally {
            folder.deleteRecursively()
        }
    }

    private class MutableClock(var at: Instant = Instant.parse("2026-12-06T10:00:00Z")) : Clock {
        override fun now() = at
        fun today() = at.toLocalDateTime(TimeZone.currentSystemDefault()).date
    }
}
