package app.financialgps.data

import app.financialgps.domain.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals

class SubscriptionEvaluationTest {
    private data class Scenario(
        val name: String,
        val dates: String,
        val expected: RecurringCadence?,
        val amounts: List<Long> = listOf(100_000, 100_000, 100_000),
        val wallets: List<Long> = listOf(1, 1, 1),
        val recurring: Boolean = false,
        val stale: Boolean = false,
    )

    @Test
    fun measureDetectionAgainstLabeledPayments() {
        val cases = listOf(
            Scenario("weekly", "2024-03-01 2024-03-08 2024-03-15", RecurringCadence.WEEKLY),
            Scenario("biweekly", "2024-02-16 2024-03-01 2024-03-15", RecurringCadence.BIWEEKLY),
            Scenario("month end, leap year", "2024-01-31 2024-02-29 2024-03-31", RecurringCadence.MONTHLY),
            Scenario("month end, short February", "2025-01-31 2025-02-28 2025-03-31", RecurringCadence.MONTHLY),
            Scenario("quarterly", "2023-09-15 2023-12-15 2024-03-15", RecurringCadence.QUARTERLY),
            Scenario("holiday and weekend shift", "2024-02-03 2024-03-01 2024-04-04", RecurringCadence.MONTHLY),
            Scenario("small discount", "2024-01-10 2024-02-10 2024-03-10", RecurringCadence.MONTHLY,
                listOf(100_000, 94_000, 100_000)),
            Scenario("irregular shopping", "2024-01-01 2024-02-07 2024-03-02", null),
            Scenario("missing billing month", "2024-01-10 2024-02-10 2024-04-10", null),
            Scenario("same-day duplicate", "2024-02-10 2024-03-10 2024-03-10", null),
            Scenario("mixed wallets", "2024-01-10 2024-02-10 2024-03-10", null, wallets = listOf(1, 2, 1)),
            Scenario("material price jump", "2024-01-10 2024-02-10 2024-03-10", null,
                listOf(100_000, 100_000, 160_000)),
            Scenario("existing schedule", "2024-01-10 2024-02-10 2024-03-10", null, recurring = true),
            Scenario("inactive payment history", "2024-01-10 2024-02-10 2024-03-10", null, stale = true),
            Scenario("annual outside lookback", "2022-03-10 2023-03-10 2024-03-10", null),
        )
        val category = Category(1, "Online services", CategoryType.EXPENSE, "sapphire", "cart", false, 0)
        var tp = 0
        var tn = 0
        var fp = 0
        var fn = 0
        for (case in cases) {
            val dates = case.dates.split(' ').map(LocalDate::parse)
            val ledger = dates.mapIndexed { index, date ->
                LedgerEntry(index.toLong() + 1, TransactionDetails(TransactionType.EXPENSE,
                    case.amounts[index], case.wallets[index], categoryId = category.id,
                    transactionAt = date.atStartOfDayIn(TimeZone.UTC), rawMerchant = "Orbit Media"))
            }
            val today = dates.last().plusDays(if (case.stale) 100 else 2)
            val found = subscriptions(ledger, listOf(category), MerchantDirectory(emptyList()), today, TimeZone.UTC,
                if (case.recurring) setOf("orbit media") else emptySet(), setOf(1, 2)).singleOrNull()?.cadence
            when {
                found == null && case.expected == null -> tn++
                found != null && found == case.expected -> tp++
                found == null -> fn++
                else -> fp++
            }
            if (found != case.expected) println("${case.name}: expected ${case.expected}, got $found")
        }
        val precision = tp.toDouble() / (tp + fp)
        val recall = tp.toDouble() / (tp + fn)
        println("Subscriptions TP=$tp FP=$fp TN=$tn FN=$fn precision=$precision recall=$recall F1=${2 * precision * recall / (precision + recall)}")
        assertEquals(0, fp)
        assertEquals(0, fn)
    }
}
