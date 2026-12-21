package app.financialgps.data

import app.financialgps.domain.*
import java.nio.file.Files
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock

class RecurringRepositoryTest {
    private val zone = TimeZone.of("Asia/Jakarta")
    private fun date(value: String) = LocalDate.parse(value)

    @Test
    fun autoCatchUpPostsOnlyOneTransferAndUndoReversesBothWallets() = fixture { store, clock, wallet, destination, _ ->
        val id = store.recurring.save(RecurringSeries(
            "", "Rent savings", null, TransactionType.TRANSFER, 200_000, wallet, null,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 31), date("2026-01-31"),
            destinationId = destination, mode = RecurringMode.AUTO_RECORD,
        ), zone)
        clock.date = date("2026-04-30")
        val posted = store.recurring.refresh(zone, scan = false).posted.single()
        assertEquals(listOf(800_000L, 200_000L), store.listAccounts().map { it.balance })
        val snapshot = store.snapshot()
        assertEquals(date("2026-05-31"), snapshot.recurringSeries.single().nextDue)
        val paid = snapshot.recurringOccurrences.single { it.id == posted.occurrenceId }
        assertEquals(date("2026-04-30"), paid.date)
        assertNotNull(paid.transactionId)
        assertEquals(3, snapshot.recurringOccurrences.count { it.status == OccurrenceStatus.MISSED })
        assertEquals(emptyList(), store.recurring.refresh(zone, scan = false).posted)
        store.recurring.undo(paid.id, zone)
        val after = store.snapshot().recurringOccurrences.single { it.id == paid.id }
        assertEquals(OccurrenceStatus.SKIPPED, after.status)
        assertNull(after.transactionId)
        assertEquals(listOf(1_000_000L, 0L), store.listAccounts().map { it.balance })
        assertEquals(emptyList(), store.recurring.refresh(zone, scan = false).posted)
        assertEquals(id, store.snapshot().recurringSeries.single().id)
    }

    @Test
    fun disablingRecurringSuspendsPostingAndDoesNotCancelTheSchedule() = fixture { store, clock, wallet, _, category ->
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.RECURRING, true) }
        val id = store.recurring.save(RecurringSeries(
            "", "Rent", null, TransactionType.EXPENSE, 200_000, wallet, category,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 31), date("2026-01-31"),
            mode = RecurringMode.AUTO_RECORD,
        ), zone)
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.RECURRING, false) }
        clock.date = date("2026-02-28")
        assertEquals(emptyList(), store.recurring.refresh(zone).posted)
        assertEquals(1_000_000L, store.listAccounts().first().balance)
        assertEquals(RecurringStatus.ACTIVE, store.snapshot().recurringSeries.single().status)
        runBlocking { store.featureFlags.setEnabled(FeatureFlag.RECURRING, true) }
        clock.date = date("2026-03-01")
        assertEquals(emptyList(), store.recurring.refresh(zone).posted)
        assertEquals(id, store.snapshot().recurringSeries.single().id)
    }

    @Test
    fun manualMatchingLinksTheRecordedExpenseAndAmountEditsStayScoped() =
        fixture { store, clock, wallet, _, category ->
            val id = store.recurring.save(RecurringSeries(
                "", "PLN", "Listrik PLN", TransactionType.EXPENSE, 150_000, wallet, category,
                RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 15), date("2026-01-15"), variable = true,
            ), zone)
            fun items() = store.snapshot().recurringOccurrences.filter { it.seriesId == id }
            val first = items().first()
            store.recurring.resolve(first.id, zone, 160_000, RecurringAmountScope.ONLY_THIS)
            assertEquals(150_000L, store.snapshot().recurringSeries.single().amount)
            assertEquals(1_000_000L, store.listAccounts().first().balance)
            clock.date = date("2026-01-13")
            val ledgerId = store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 160_000, wallet,
                categoryId = category, note = "Listrik PLN inv-19025", transactionAt = clock.now()), zone).single()
            val paid = items().first()
            assertEquals(OccurrenceStatus.PAID, paid.status)
            assertEquals(ledgerId, paid.transactionId)
            assertEquals(840_000L, store.listAccounts().first().balance)
            clock.date = date("2026-02-15")
            store.recurring.refresh(zone, scan = false)
            val current = items().first { it.status == OccurrenceStatus.DUE_TODAY }
            store.recurring.resolve(current.id, zone, 170_000, RecurringAmountScope.FROM_THIS,
                TransactionDetails(TransactionType.EXPENSE, 170_000, wallet, categoryId = category, transactionAt = clock.now()))
            assertEquals(paid, items().first())
            assertEquals(170_000L, items().last().expected)
            val series = store.snapshot().recurringSeries.single()
            assertEquals(170_000L, series.amount)
            assertEquals(160_000L, series.minimum)
            assertEquals(170_000L, series.maximum)
            assertEquals(670_000L, store.listAccounts().first().balance)
            assertFailsWith<IllegalArgumentException> {
                store.recurring.resolve(paid.id, zone, 1, RecurringAmountScope.FROM_THIS)
            }
        }

    @Test
    fun versionSevenUpgradeAndBackupKeepWalletsTransactionsAndRecurringKeys() = fixture { store, clock, wallet, _, category ->
        val spent = store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 25_000, wallet,
            categoryId = category, note = "Spotify", transactionAt = clock.now()), zone).single()
        FinanceSchema.open(store.path.toString()).use { db ->
            db.removeAccountDetailsSchema()
            db.execSQL("DROP TABLE recurring_occurrences")
            db.execSQL("DROP TABLE recurring_series")
            db.execSQL("ALTER TABLE transactions DROP COLUMN title")
            db.removeIntelligenceSchema()
            db.execSQL("DROP TABLE financial_preferences")
            db.execSQL("PRAGMA user_version = 7")
        }
        val upgraded = FinanceStore(store.path.toString(), clock)
        val series = upgraded.recurring.save(RecurringSeries(
            "", "Spotify", "Spotify", TransactionType.EXPENSE, 25_000, wallet, category,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 15), date("2026-01-15"),
        ), zone, origin = spent)
        assertFailsWith<IllegalArgumentException> {
            upgraded.recurring.save(upgraded.snapshot().recurringSeries.single().copy(id = ""), zone, origin = spent)
        }
        val backup = (store.path.parent ?: error("missing parent")).resolve("snapshot.db").toString()
        SQLitePortabilityService(upgraded).exportDatabaseFile(backup)
        SQLitePortabilityService(upgraded).validateAndRestoreDatabaseFile(backup)
        assertEquals(series, upgraded.snapshot().recurringSeries.single().id)
        assertEquals(975_000L, upgraded.listAccounts().first().balance)
        assertEquals(25_000L, upgraded.listTransactions().single { it.id == spent }.details.amount)
    }

    @Test
    fun deletingASeriesRemovesItsScheduleAndKeepsThePaidLedgerEntry() = fixture { store, clock, wallet, _, category ->
        val seriesId = store.recurring.save(RecurringSeries(
            "", "Utilities", null, TransactionType.EXPENSE, 20_000, wallet, category,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 12), clock.date,
        ), zone)
        val open = store.snapshot().recurringOccurrences.first { it.status == OccurrenceStatus.DUE_TODAY }
        store.recurring.resolve(open.id, zone, open.expected, RecurringAmountScope.ONLY_THIS,
            TransactionDetails(TransactionType.EXPENSE, open.expected, wallet, categoryId = category, transactionAt = clock.now()))
        val transactionId = assertNotNull(store.snapshot().recurringOccurrences.single { it.id == open.id }.transactionId)

        store.recurring.delete(seriesId)

        assertEquals(emptyList(), store.snapshot().recurringSeries)
        assertEquals(emptyList(), store.snapshot().recurringOccurrences)
        assertEquals(20_000L, store.listTransactions().single { it.id == transactionId }.details.amount)
        assertEquals(980_000L, store.listAccounts().first().balance)
    }

    private fun fixture(run: (FinanceStore, MutableClock, Long, Long, Long) -> Unit) {
        val folder = Files.createTempDirectory("budgetbuddy-recurring").toFile()
        try {
            val clock = MutableClock(date("2026-01-12"))
            val store = FinanceStore(folder.resolve("finance.db").absolutePath, clock)
            store.completeOnboarding(AppSettings(), listOf(
                OpeningWallet(AccountDetails("BCA", AccountGroup.BANK), 1_000_000),
                OpeningWallet(AccountDetails("Cash", AccountGroup.CASH)),
            ))
            runBlocking { store.featureFlags.setEnabled(FeatureFlag.RECURRING, true) }
            val wallets = store.listAccounts()
            val category = store.listCategories(CategoryType.EXPENSE).first { !it.isSystem }.id
            run(store, clock, wallets[0].id, wallets[1].id, category)
        } finally {
            folder.deleteRecursively()
        }
    }

    private inner class MutableClock(var date: LocalDate) : Clock {
        override fun now() = date.atStartOfDayIn(zone)
    }
}
