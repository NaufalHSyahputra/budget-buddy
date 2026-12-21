package app.financialgps.data

import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AccentTheme
import app.financialgps.domain.CreditAccountType
import app.financialgps.domain.SpendingTag
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.domain.WalletCardStyle
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class PastelPreferencesStoreTest {
    @Test
    fun creditTypeMigrationKeepsExistingBalanceAndWalletEditsPersistTheStyleHex() {
        val folder = Files.createTempDirectory("budgetbuddy-wallet-style").toFile()
        try {
            val path = folder.resolve("financial-gps.db").absolutePath
            val original = FinanceStore(path)
            val id = original.createAccount(OpeningWallet(AccountDetails("SPayLater", AccountGroup.CREDIT_CARD), -150_000L))
            FinanceSchema.open(path).use { db ->
                db.removeAccountDetailsSchema()
                db.execSQL("DROP TABLE recurring_occurrences")
                db.execSQL("DROP TABLE recurring_series")
                db.execSQL("ALTER TABLE accounts DROP COLUMN credit_type")
                db.execSQL("ALTER TABLE transactions DROP COLUMN title")
                db.removeIntelligenceSchema()
                db.execSQL("DROP TABLE financial_preferences")
                db.execSQL("PRAGMA user_version = 6")
            }

            val store = FinanceStore(path)
            val legacy = store.listAccounts().single()
            assertNull(legacy.details.creditType)
            assertEquals("indigo", legacy.details.colorKey)
            val style = WalletCardStyle.SAKURA_BLUSH
            store.editAccount(id, legacy.details.copy(cardStyle = style, creditType = CreditAccountType.PAY_LATER))
            val saved = FinanceStore(path).listAccounts().single()
            assertEquals(-150_000L, saved.balance)
            assertEquals(style.representativeHex, saved.details.colorKey)
            assertEquals(style, saved.details.cardStyle)
            assertEquals(CreditAccountType.PAY_LATER, saved.details.creditType)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun versionFiveRowsUpgradeAndAccentStylesAndTagsSurviveRestartAndBackup() {
        val folder = Files.createTempDirectory("budgetbuddy-pastel").toFile()
        try {
            val path = folder.resolve("financial-gps.db").absolutePath
            val legacy = FinanceStore(path)
            val wallet = legacy.createAccount(OpeningWallet(AccountDetails("BCA", AccountGroup.BANK), 100_000))
            val category = legacy.listCategories().first { it.name == "Others" }
            val expense = TransactionDetails(TransactionType.EXPENSE, 15_000, wallet, categoryId = category.id,
                transactionAt = Instant.parse("2026-12-06T08:00:00Z"))
            val first = legacy.recordTransaction(expense).single()
            FinanceSchema.open(path).use { db ->
                db.removeAccountDetailsSchema()
                db.execSQL("ALTER TABLE app_settings DROP COLUMN selected_accent_theme")
                db.execSQL("DROP TABLE recurring_occurrences")
                db.execSQL("DROP TABLE recurring_series")
                db.execSQL("ALTER TABLE accounts DROP COLUMN credit_type")
                db.execSQL("ALTER TABLE accounts DROP COLUMN wallet_card_style")
                db.execSQL("ALTER TABLE transactions DROP COLUMN spending_tag")
                db.execSQL("ALTER TABLE transactions DROP COLUMN title")
                db.removeIntelligenceSchema()
                db.execSQL("DROP TABLE financial_preferences")
                db.execSQL("PRAGMA user_version = 5")
            }

            val store = FinanceStore(path)
            assertEquals(AccentTheme.CLASSIC_PERIWINKLE, store.settings.value.accentTheme)
            assertNull(store.listTransactions().first { it.id == first }.details.spendingTag)
            val account = store.listAccounts().single()
            store.editAccount(wallet, account.details.copy(cardStyle = WalletCardStyle.BLU_TOSCA))
            store.editTransaction(first, expense.copy(spendingTag = SpendingTag.SELF_REWARD))
            val second = store.recordTransaction(expense.copy(spendingTag = SpendingTag.NEEDS)).single()
            for (accent in AccentTheme.entries) {
                store.updateSettings { it.copy(accentTheme = accent) }
                assertEquals(accent, store.settings.value.accentTheme)
                assertEquals(accent, FinanceStore(path).settings.value.accentTheme)
            }

            val backup = folder.resolve("pastel.db").absolutePath
            val portability = SQLitePortabilityService(store)
            portability.exportDatabaseFile(backup)
            portability.validateAndRestoreDatabaseFile(backup)
            val reopened = FinanceStore(path)
            assertEquals(70_000L, reopened.listAccounts().single().balance)
            assertEquals(WalletCardStyle.BLU_TOSCA, reopened.listAccounts().single().details.cardStyle)
            assertEquals(WalletCardStyle.BLU_TOSCA.representativeHex, reopened.listAccounts().single().details.colorKey)
            assertEquals(listOf(first), reopened.listTransactions(TransactionFilter(spendingTag = SpendingTag.SELF_REWARD)).map { it.id })
            assertEquals(listOf(second), reopened.listTransactions(TransactionFilter(spendingTag = SpendingTag.NEEDS)).map { it.id })
            reopened.editTransaction(first, expense, preserveLegacyMetadata = true)
            assertEquals(SpendingTag.SELF_REWARD, reopened.listTransactions().first { it.id == first }.details.spendingTag)
            reopened.editTransaction(first, expense)
            assertEquals(emptyList(), reopened.listTransactions(TransactionFilter(spendingTag = SpendingTag.SELF_REWARD)))
        } finally {
            folder.deleteRecursively()
        }
    }
}
