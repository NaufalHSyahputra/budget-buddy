package app.financialgps.data

import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AppSettings
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.FeaturePlatform
import app.financialgps.domain.CategoryType
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

class CardBalanceObservationTest {
    @Test
    fun olderObservationCannotReplaceKnownZeroOrMutateTheLedger() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Synthetic card", AccountGroup.E_WALLET), 100_000))
        val ledgerBefore = store.snapshot().ledger
        val yesterday = clock.now()
        clock.instant = Instant.parse("2026-12-21T10:00:00Z")
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, true) }
        val syncRevision = store.syncRevision.value
        assertEquals(true, store.recordCardBalanceObservation(wallet, 0, clock.now()))
        assertEquals(false, store.recordCardBalanceObservation(wallet, 25_000, yesterday))
        val reopened = FinanceStore(store.path.toString(), InMemoryAutomationKeys(), clock, FeaturePlatform.ANDROID)
        assertEquals(0L, assertNotNull(reopened.cardBalanceObservation(wallet)).balance)
        assertEquals(100_000L, reopened.listAccounts().single().balance)
        assertEquals(ledgerBefore, reopened.snapshot().ledger)
        assertEquals(syncRevision, store.syncRevision.value)
    }

    @Test
    fun reviewSwitchControlsVisibilityAndWritesWithoutChangingTheLedger() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Synthetic card", AccountGroup.E_WALLET), 100_000))
        val flags = store.featureFlags
        assertFalse(flags.isEnabled(FeatureFlag.SMART_CARD_REVIEW))
        assertEquals(false, store.recordCardBalanceObservation(wallet, 70_000, clock.now()))
        runBlocking { flags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, true) }
        assertEquals(true, store.recordCardBalanceObservation(wallet, 70_000, clock.now()))
        runBlocking { flags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, false) }
        assertNull(store.cardBalanceObservation(wallet))
        runBlocking { flags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, true) }
        assertEquals(70_000L, assertNotNull(store.cardBalanceObservation(wallet)).balance)
        assertEquals(100_000L, store.listAccounts().single().balance)
    }

    @Test
    fun oldObservationComparesAtItsCutoffAfterLaterSpending() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Synthetic card", AccountGroup.E_WALLET), 100_000))
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, true) }
        clock.instant = Instant.parse("2026-12-19T11:00:00Z")
        assertEquals(true, store.recordCardBalanceObservation(wallet, 100_000, clock.now(), TimeZone.UTC))
        clock.instant = Instant.parse("2026-12-21T10:00:00Z")
        val category = store.listCategories(CategoryType.EXPENSE).first().id
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 25_000, wallet,
            categoryId = category, transactionAt = clock.now()), allowRuleCategory = false)

        val review = assertNotNull(store.compareCardBalance(wallet))
        assertEquals(100_000L, review.ledgerAtObservation)
        assertEquals(0L, review.difference)
        assertEquals(75_000L, review.currentLedgerBalance)
    }

    @Test
    fun dateOnlyOrderingKeepsTheDifferenceUnresolved() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Synthetic card", AccountGroup.E_WALLET), 100_000))
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, true) }
        clock.instant = Instant.parse("2026-12-20T12:34:00Z")
        val category = store.listCategories(CategoryType.EXPENSE).first().id
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 20_000, wallet,
            categoryId = category, transactionAt = Instant.parse("2026-12-20T00:00:00Z")), allowRuleCategory = false)
        assertEquals(true, store.recordCardBalanceObservation(wallet, 80_000, clock.now(), TimeZone.UTC))

        val review = assertNotNull(store.compareCardBalance(wallet))
        assertEquals(80_000L, review.currentLedgerBalance)
        assertNull(review.ledgerAtObservation)
        assertNull(review.difference)
    }

    @Test
    fun unresolvedNegativeDifferenceDoesNotWriteAFalseExpense() = withStore { store, clock ->
        val wallet = store.createAccount(OpeningWallet(AccountDetails("Synthetic card", AccountGroup.E_WALLET), 100_000))
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.SMART_CARD_REVIEW, true) }
        clock.instant = Instant.parse("2026-12-20T10:00:00Z")
        assertEquals(true, store.recordCardBalanceObservation(wallet, 80_000, clock.now(), TimeZone.UTC))
        val ledger = store.listTransactions()
        val review = assertNotNull(store.compareCardBalance(wallet))
        assertEquals(-20_000L, review.difference)
        assertEquals(100_000L, store.listAccounts().single().balance)
        assertEquals(ledger, store.listTransactions())
    }

    @Test
    fun schema18UpgradePreservesExactWalletSettingsAndLedgerRelationships() = withStore { store, clock ->
        store.completeOnboarding(AppSettings(), listOf(
            OpeningWallet(AccountDetails("Synthetic bank", AccountGroup.BANK), 9_007_199_254_740_993L),
            OpeningWallet(AccountDetails("Synthetic card", AccountGroup.E_WALLET), 50_000L),
        ))
        val (bank, card) = store.listAccounts()
        store.setWalletSpendingEligibility(card.id, false)
        store.recordTransaction(TransactionDetails(TransactionType.TRANSFER, 100_000L, bank.id,
            toAccountId = card.id, adminFee = 2_500L, transactionAt = clock.now()))
        val before = store.snapshot()
        val recordsBefore = store.syncChanges("")
        FinanceSchema.open(store.path.toString()).use { db ->
            // Synthetic predecessor shape: 18.sqm adds only this table.
            db.execSQL("DROP TABLE card_balance_observations")
            db.execSQL("PRAGMA user_version = 18")
        }

        val upgraded = FinanceStore(store.path.toString(), InMemoryAutomationKeys(), clock, FeaturePlatform.ANDROID)
        FinanceSchema.open(store.path.toString()).use { db ->
            assertEquals(19L, db.longValue("PRAGMA user_version"))
            FinanceSchema.validateBackup(db)
        }
        val after = upgraded.snapshot()
        assertEquals(before.accounts, after.accounts)
        assertEquals(listOf(9_007_199_254_638_493L, 150_000L), after.accounts.map { it.balance })
        assertEquals(before.ledger, after.ledger)
        assertEquals(before.categories, after.categories)
        assertEquals(before.walletPreferences, after.walletPreferences)
        assertEquals(before.transactionIdentities, after.transactionIdentities)
        assertEquals(recordsBefore, upgraded.syncChanges(""))
        assertFalse(upgraded.featureFlags.isEnabled(FeatureFlag.SMART_CARD_SCAN))
        assertFalse(upgraded.featureFlags.isEnabled(FeatureFlag.SMART_CARD_REVIEW))
    }

    private fun withStore(test: (FinanceStore, TestClock) -> Unit) {
        val directory = Files.createTempDirectory("budgetbuddy-card-observation").toFile()
        try {
            val clock = TestClock(Instant.parse("2026-12-19T10:00:00Z"))
            val store = FinanceStore(directory.resolve("ledger.db").path, InMemoryAutomationKeys(), clock, FeaturePlatform.ANDROID)
            test(store, clock)
        } finally {
            directory.deleteRecursively()
        }
    }

    private class TestClock(var instant: Instant) : Clock {
        override fun now() = instant
    }
}
