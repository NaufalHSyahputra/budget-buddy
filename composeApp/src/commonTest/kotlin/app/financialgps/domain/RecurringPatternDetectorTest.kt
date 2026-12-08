package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecurringPatternDetectorTest {
    private val today = LocalDate.parse("2026-04-15")
    private val category = Category(5, "Bills", CategoryType.EXPENSE, "teal", "receipt", false, 0)
    private fun sample(id: Long, date: String, name: String, amount: Long,
        type: TransactionType = TransactionType.EXPENSE, destination: Long? = null) = LedgerEntry(
        id, TransactionDetails(type, amount, 1, destination, category.id.takeUnless { type == TransactionType.TRANSFER },
            note = "Imported receipt", transactionAt = LocalDate.parse(date).atStartOfDayIn(TimeZone.UTC), rawMerchant = name),
    )
    private fun detect(history: List<LedgerEntry>, covered: List<RecurringSeries> = emptyList(), savings: Set<Long> = emptySet()) =
        RecurringPatternDetector.detect(history, mapOf(5L to category), savings, covered, emptySet(), today, TimeZone.UTC)

    @Test
    fun circularBoundaryGroupsThreeRecentVariableBillsAndTracksSixMonthAmounts() {
        val history = listOf(
            sample(1, "2026-01-30", "Listrik PLN INV-95410", 125_000),
            sample(2, "2026-03-01", " listrik PLN #83170 ", 150_000),
            sample(3, "2026-03-31", "Listrik PLN 18802", 175_000),
            sample(4, "2025-11-30", "Listrik PLN 79551", 120_000),
        )
        assertEquals("listrik pln", RecurringPatternDetector.normalize(history.first().details.rawMerchant.orEmpty()))
        assertEquals(1, RecurringPatternDetector.circularDistance(30, 1))
        assertTrue(RecurringPatternDetector.circularDistance(31, 1) <= 1)
        val result = detect(history).single()
        assertEquals(RecurringStatus.SUGGESTED, result.status)
        assertEquals(RecurringMode.MANUAL_CONFIRM, result.mode)
        assertTrue(result.variable)
        assertEquals(120_000L, result.minimum)
        assertEquals(175_000L, result.maximum)
        assertTrue(detect(history, covered = listOf(result)).isEmpty())
        assertTrue(detect(history.map { it.copy(isAssetTransfer = true) }).isEmpty())
        assertTrue(detect(history.map { it.copy(nonCashAssetProfit = true) }).isEmpty())
        assertTrue(detect(history, savings = setOf(1)).isEmpty())
    }

    @Test
    fun rejectsFrequentOneOffsWrongDatesWeakAmountsAndInactiveHistory() {
        val samples = listOf(
            sample(1, "2026-02-03", "Streaming", 50_000),
            sample(2, "2026-03-03", "Streaming", 50_000),
            sample(3, "2026-04-03", "Streaming", 50_000),
        )
        assertTrue(!detect(samples).single().variable)
        assertTrue(detect(samples.take(2)).isEmpty())
        assertTrue(detect(samples.mapIndexed { i, entry ->
            if (i == 1) sample(2, "2026-03-16", "Streaming", 50_000) else entry
        }).isEmpty())
        assertTrue(detect(samples.mapIndexed { i, entry ->
            if (i == 1) sample(2, "2026-03-03", "Streaming", 150_000) else entry
        }).isEmpty())
        assertTrue(detect(listOf(
            sample(1, "2026-01-19", "Streaming", 50_000),
            sample(2, "2026-02-19", "Streaming", 50_000),
            sample(3, "2026-02-21", "Streaming", 50_000),
        )).isEmpty())
    }

    @Test
    fun transferPatternUsesTheWalletPair() {
        val transfer = TransactionType.TRANSFER
        val rows = listOf(
            sample(1, "2026-02-05", "Top up wallet", 100_000, transfer, 2),
            sample(2, "2026-03-05", "Top up wallet", 100_000, transfer, 2),
            sample(3, "2026-04-05", "Top up wallet", 100_000, transfer, 2),
            sample(4, "2026-03-05", "Top up wallet", 100_000, transfer, 3),
        )
        val result = detect(rows).single()
        assertEquals(transfer, result.type)
        assertEquals(2L, result.destinationId)
        assertEquals(null, result.categoryId)
    }
}
