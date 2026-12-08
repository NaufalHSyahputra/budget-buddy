package app.financialgps.data

import app.financialgps.domain.AppSettings
import app.financialgps.domain.CategoryType
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.WeekendAdjustment
import app.financialgps.ui.onboarding.initialSetupWallets
import app.financialgps.ui.onboarding.walletShortcuts
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OnboardingStoreTest {
    @Test
    fun finishingRollsBackOnErrorAndCommitsEverythingOnRetry() {
        val folder = Files.createTempDirectory("budgetbuddy-onboarding").toFile()
        val path = folder.resolve("financial-gps.db").absolutePath
        try {
            val store = FinanceStore(path)
            val transport = store.listCategories().single { it.name == "Transport" }
            store.editCategory(transport.id, "Transport & Parking", CategoryType.EXPENSE, transport.colorKey, "moped")
            val categories = store.ledgerCategories().map { it.name to it.iconKey }.toSet()
            store.deleteCategory(store.listCategories().single { it.name == "Groceries" }.id)
            FinanceSchema.open(path).use { connection ->
                connection.execSQL("""
                    CREATE TRIGGER fail_onboarding_wallet BEFORE INSERT ON accounts
                    WHEN NEW.name = 'BCA' BEGIN SELECT RAISE(ABORT, 'wallet failed'); END
                """.trimIndent())
            }
            val cash = initialSetupWallets(emptyList()).single().copy(balance = "9007199254740993")
            val bca = walletShortcuts.single { it.details.name == "BCA" }.copy(balance = "-100")
            val wallets = listOf(cash.openingWallet(), bca.openingWallet())
            val settings = AppSettings(ThemePreference.DARK, 31, WeekendAdjustment.EXACT_DATE)

            assertFails { store.completeOnboarding(settings, wallets) }
            val rolledBack = FinanceStore(path)
            assertFalse(rolledBack.settings.value.onboardingCompleted)
            assertEquals(AppSettings().paydayDay, rolledBack.settings.value.paydayDay)
            assertTrue(rolledBack.listAccounts().isEmpty())
            assertTrue(rolledBack.listTransactions().isEmpty())
            assertTrue(rolledBack.ledgerCategories().none { it.name == "Groceries" })

            FinanceSchema.open(path).use { it.execSQL("DROP TRIGGER fail_onboarding_wallet") }
            store.completeOnboarding(settings, wallets)
            val committed = FinanceStore(path)
            assertEquals(settings.copy(onboardingCompleted = true), committed.settings.value)
            assertEquals(2L, committed.walletCount.value)
            assertEquals(wallets.map { it.details.name to it.openingBalance },
                committed.listAccounts().map { it.details.name to it.balance })
            val openingCategory = committed.ledgerCategories().single { it.name == "Initial Balance" }
            assertTrue(openingCategory.isHidden)
            assertEquals(listOf(100L, 9_007_199_254_740_993L),
                committed.listTransactions().map { it.details.amount }.sorted())
            assertTrue(committed.listTransactions().all { it.details.categoryId == openingCategory.id })
            assertEquals(categories.size, committed.ledgerCategories().size)
            assertEquals(categories, committed.ledgerCategories().map { it.name to it.iconKey }.toSet())
            assertEquals(transport.id, committed.listCategories().single { it.name == "Transport & Parking" }.id)
            assertFails { committed.completeOnboarding(settings, wallets) }
        } finally {
            folder.deleteRecursively()
        }
    }
}
