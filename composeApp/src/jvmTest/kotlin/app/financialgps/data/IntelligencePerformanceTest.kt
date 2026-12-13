package app.financialgps.data

import app.financialgps.automation.AutomationSource
import app.financialgps.automation.ProgrammableTransactionPayload
import app.financialgps.domain.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.Assume.assumeTrue
import java.lang.management.ManagementFactory
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Clock
import kotlin.time.measureTime

class IntelligencePerformanceTest {
    private val today = LocalDate(2026, 12, 11)
    private val zone = TimeZone.UTC
    private val now = today.atStartOfDayIn(zone)
    private val clock = object : Clock { override fun now() = now }
    private val period = IntelligencePeriod(DateRange(today.plusDays(-6), today), today, zone)

    @Test
    fun measureLedgerSizes() {
        assumeTrue("Set BUDGETBUDDY_LEDGER_BENCHMARK=1 to measure synthetic ledgers",
            System.getenv("BUDGETBUDDY_LEDGER_BENCHMARK") == "1")
        for (size in listOf(1_000, 10_000, 50_000, 100_000)) {
            val folder = Files.createTempDirectory("budgetbuddy-ledger-bench").toFile()
            try {
                val database = folder.resolve("ledger.db").path
                val store = FinanceStore(database, clock)
                seed(store, size)
                val first = FinanceStore(database, clock)
                val expected = first.intelligence.overview(period)
                val snapshot = first.intelligenceSnapshot(period)
                val recurring = snapshot.recurringSeries.activeMerchantKeys()
                val cold = medianMillis { FinanceStore(database, clock).intelligence.overview(period) }
                val warm = medianMillis { assertEquals(expected.summary, first.intelligence.overview(period).summary) }
                val summary = medianMillis { assertEquals(expected.summary, first.intelligence.analyze(period)) }
                val query = medianMillis { first.intelligenceSnapshot(period) }
                val timeline = medianMillis { financialTimeline(snapshot, period) }
                val subscriptions = medianMillis {
                    subscriptions(snapshot.ledger, snapshot.categories, expected.local.merchants, today, zone, recurring,
                        snapshot.activeIntelligenceWallets())
                }
                val anomalies = medianMillis {
                    spendingAnomalies(snapshot.ledger, snapshot.categories, expected.local.merchants,
                        today, zone, expected.local.preferences, recurring)
                }
                val merchants = medianMillis { repeat(1_000) { expected.local.merchants.resolve("Market ${it % 16}") } }
                val expense = snapshot.ledger.first { it.details.type == TransactionType.EXPENSE && it.details.rawMerchant != null }
                var delta = 0L
                val invalidate = medianMillis {
                    first.editTransaction(expense.id, expense.details.copy(amount = expense.details.amount + ++delta), zone = zone)
                    first.intelligence.overview(period)
                }
                var draftAmount = 30_000L
                val ingest = medianMillis {
                    assertNotNull(first.automation.ingest(AutomationSource.URI_TX,
                        ProgrammableTransactionPayload(type = "expense", amount = ++draftAmount,
                            fromWallet = "Cash", category = "Food & Drinks"), zone = zone))
                }
                val heap = ManagementFactory.getMemoryMXBean().heapMemoryUsage.used / (1024 * 1024)
                println("LedgerBenchmark rows=$size snapshotRows=${snapshot.ledger.size} coldMs=$cold warmMs=$warm " +
                    "summaryMs=$summary queryMs=$query timelineMs=$timeline subscriptionsMs=$subscriptions anomaliesMs=$anomalies " +
                    "merchant1kMs=$merchants editAndRefreshMs=$invalidate ingestMs=$ingest heapUsedMiB=$heap " +
                    "weeklyExpenses=${expected.summary.spending?.value?.expenses?.idr}")
            } finally {
                folder.deleteRecursively()
            }
        }
    }

    private fun seed(store: FinanceStore, count: Int) {
        store.completeOnboarding(AppSettings(), listOf(
            OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 3_000_000_000),
            OpeningWallet(AccountDetails("Checking", AccountGroup.BANK), 3_000_000_000),
        ))
        val (cash, checking) = store.listAccounts().map(Account::id)
        val food = store.listCategories().single { it.name == "Food & Drinks" }.id
        val groceries = store.listCategories().single { it.name == "Groceries" }.id
        store.createBudget(Budget(food, BudgetSchedule.Repeated(today.plusDays(-30), CycleFrequency.MONTHLY),
            BudgetTerms(1_000_000)))
        store.recordLoan(DebtDirection.BORROW, "Synthetic advance", 1_000_000, checking, now)
        store.assetRepository.create(AssetDetails("Emergency fund", AssetType.SAVINGS_POCKET, today.plusDays(-1)),
            250_000, null, cash)
        store.recurring.save(RecurringSeries("", "Rent", "Rent", TransactionType.EXPENSE, 200_000,
            checking, groceries, RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 1),
            LocalDate(2027, 1, 1)), zone)
        repeat(16) { store.intelligenceLocal.split("Market $it", "Market $it") }
        store.intelligenceLocal.save(IntelligencePreferences(anomaliesEnabled = true))
        store.automation.ingest(AutomationSource.URI_TX,
            ProgrammableTransactionPayload(type = "expense", amount = 25_000, fromWallet = "Cash", category = "Food & Drinks"),
            zone = zone)
        val at = now.toEpochMilliseconds()
        FinanceSchema.open(store.path.toString()).use { db ->
            db.execSQL("BEGIN")
            db.execSQL("UPDATE sync_local_state SET capture = 0")
            db.execSQL("""
                WITH RECURSIVE rows(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM rows WHERE i < $count)
                INSERT INTO transactions (type, amount, account_id, category_id, transaction_at, created_at, updated_at, raw_merchant)
                SELECT 'EXPENSE', 10000 + i % 8000, CASE WHEN i % 2 = 0 THEN $cash ELSE $checking END,
                    CASE WHEN i % 4 = 0 THEN $food ELSE $groceries END,
                    $at - ((i * 17) % 1460) * 86400000, $at, $at, 'Market ' || (i % 16)
                FROM rows
            """.trimIndent())
            db.execSQL("""
                UPDATE accounts SET balance = balance - (
                    SELECT COALESCE(SUM(amount), 0) FROM transactions
                    WHERE account_id = accounts.id AND raw_merchant IS NOT NULL)
            """.trimIndent())
            db.execSQL("UPDATE sync_local_state SET capture = 1")
            db.execSQL("COMMIT")
        }
    }

    private fun medianMillis(action: () -> Unit): Double =
        List(5) { measureTime(action).inWholeMicroseconds / 1_000.0 }.sorted()[2]
}
