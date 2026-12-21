package app.financialgps.data

import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AssetDetails
import app.financialgps.domain.AssetType
import app.financialgps.domain.DashboardPreferences
import app.financialgps.domain.DashboardWidget
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class DashboardStoreTest {
    @Test
    fun legacyLayoutKeepsItsSavedOrderAndSpendingStartsOptedOut() {
        val folder = Files.createTempDirectory("budgetbuddy-legacy-layout").toFile()
        try {
            val path = folder.resolve("financial-gps.db").absolutePath
            FinanceStore(path).write {
                putDashboardWidgetPref(DashboardWidget.MY_WALLETS.key, 1L, 0L)
                putDashboardWidgetPref(DashboardWidget.STAGING_INBOX.key, 0L, 1L)
                setHeroSavingsRate(1L)
            }
            val manager = FinanceStore(path).dashboardWidgets
            val saved = manager.preferences.value
            assertTrue(saved.hasSavedLayout)
            assertEquals(listOf(DashboardWidget.MY_WALLETS, DashboardWidget.STAGING_INBOX), saved.widgets.take(2).map { it.widget })
            assertTrue(saved.widgets.first().isEnabled)
            assertFalse(saved.widgets[1].isEnabled)
            assertTrue(saved.showHeroSavingsRate)
            assertFalse(saved.widgets.single { it.widget == DashboardWidget.RECORDED_SPENDING }.isEnabled)

            manager.toggleWidget(DashboardWidget.RECORDED_SPENDING, true)
            val reopened = FinanceStore(path).dashboardWidgets.preferences.value
            assertEquals(manager.preferences.value, reopened)
            assertTrue(reopened.widgets.single { it.widget == DashboardWidget.RECORDED_SPENDING }.isEnabled)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun versionFourBackupUpgradesAndNewBackupsCarryOrderAndReviewMarkers() {
        val folder = Files.createTempDirectory("budgetbuddy-dashboard").toFile()
        try {
            val at = Instant.parse("2026-12-06T10:00:00Z")
            val clock = object : Clock { override fun now() = at }
            val path = folder.resolve("financial-gps.db").absolutePath
            val store = FinanceStore(path, clock)
            val wallet = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 50_000))
            val others = store.listCategories().single { it.name == "Others" }.id
            val groceries = store.listCategories().single { it.name == "Groceries" }.id
            val entry = TransactionDetails(TransactionType.EXPENSE, 5_000, wallet, categoryId = others, transactionAt = at)
            val transaction = store.recordTransaction(entry).single()
            store.assetRepository.create(AssetDetails("Pocket", AssetType.SAVINGS_POCKET, LocalDate(2026, 12, 6)), 10_000, null, wallet)
            runBlocking { store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true) }

            val portability = SQLitePortabilityService(store)
            val legacy = folder.resolve("version-four.db").absolutePath
            portability.exportDatabaseFile(legacy)
            FinanceSchema.open(legacy).use { db ->
                db.removeAccountDetailsSchema()
                listOf("dashboard_widget_prefs", "dashboard_settings", "reviewed_transactions").forEach {
                    db.execSQL("DROP TABLE $it")
                }
                db.execSQL("ALTER TABLE app_settings DROP COLUMN selected_accent_theme")
                db.execSQL("DROP TABLE recurring_occurrences")
                db.execSQL("DROP TABLE recurring_series")
                db.execSQL("ALTER TABLE accounts DROP COLUMN credit_type")
                db.execSQL("ALTER TABLE accounts DROP COLUMN wallet_card_style")
                db.execSQL("ALTER TABLE transactions DROP COLUMN spending_tag")
                db.execSQL("ALTER TABLE transactions DROP COLUMN title")
                db.removeIntelligenceSchema()
                db.execSQL("DROP TABLE financial_preferences")
                db.execSQL("PRAGMA user_version = 4")
            }
            portability.validateAndRestoreDatabaseFile(legacy)
            FinanceSchema.open(path).use { assertEquals(18L, it.longValue("PRAGMA user_version")) }
            assertEquals(DashboardPreferences().widgets, store.dashboardWidgets.preferences.value.widgets)
            assertEquals(35_000L, store.listAccounts().single().balance)
            assertEquals("Pocket", store.snapshot().assetBook.holdings.single().details.name)
            assertTrue(store.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))

            val review = TransactionFilter(categoryReviewOnly = true)
            assertEquals(listOf(transaction), store.listTransactions(review).map { it.id })
            store.markCategoryReviewed(transaction)
            assertTrue(store.listTransactions(review).isEmpty())
            store.editTransaction(transaction, entry.copy(categoryId = groceries))
            store.editTransaction(transaction, entry)
            assertEquals(listOf(transaction), store.listTransactions(review).map { it.id })
            store.markCategoryReviewed(transaction)

            store.dashboardWidgets.toggleWidget(DashboardWidget.MY_WALLETS, false)
            store.dashboardWidgets.moveWidgetUp(DashboardWidget.CREDIT_PAYLATER)
            store.dashboardWidgets.toggleHeroSavingsRate(false)
            val reopened = FinanceStore(path, clock)
            assertEquals(store.dashboardWidgets.preferences.value.widgets, reopened.dashboardWidgets.preferences.value.widgets)
            assertFalse(reopened.dashboardWidgets.preferences.value.showHeroSavingsRate)
            assertEquals(setOf(transaction), reopened.snapshot().reviewedTransactions)

            val current = folder.resolve("current.db").absolutePath
            portability.exportDatabaseFile(current)
            store.dashboardWidgets.resetToDefaults()
            assertEquals(DashboardPreferences().widgets, store.dashboardWidgets.preferences.value.widgets)
            assertEquals(35_000L, store.listAccounts().single().balance)
            assertEquals(setOf(transaction), store.snapshot().reviewedTransactions)
            portability.resetAllData()
            assertFalse(store.dashboardWidgets.preferences.value.showHeroSavingsRate)
            assertTrue(store.snapshot().reviewedTransactions.isEmpty())
            portability.validateAndRestoreDatabaseFile(current)
            assertEquals(listOf(DashboardWidget.CREDIT_PAYLATER, DashboardWidget.MY_WALLETS),
                store.dashboardWidgets.preferences.value.widgets.drop(3).take(2).map { it.widget })
            assertFalse(store.dashboardWidgets.preferences.value.widgets.first { it.widget == DashboardWidget.MY_WALLETS }.isEnabled)
            assertFalse(store.dashboardWidgets.preferences.value.showHeroSavingsRate)
            assertTrue(store.listTransactions(review).isEmpty())
            assertEquals(35_000L, store.listAccounts().single().balance)

            store.deleteTransaction(transaction)
            assertTrue(store.snapshot().reviewedTransactions.isEmpty())
        } finally {
            folder.deleteRecursively()
        }
    }
}
