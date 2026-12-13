package app.financialgps.domain

import app.financialgps.automation.merchantKey
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import okio.ByteString.Companion.encodeUtf8

internal data class IntelligencePreferences(
    val anomaliesEnabled: Boolean = false,
    val historyWeeks: Int = 4,
    val minimumIncrease: Long = 50_000,
    val minimumPercent: Int = 50,
    val personalization: Boolean = false,
    val briefingEnabled: Boolean = false,
) {
    init {
        require(historyWeeks in 3..12 && minimumIncrease > 0 && minimumPercent in 1..1000)
    }
}

internal data class MerchantIdentity(val id: String, val name: String, val categoryId: Long?, val aliases: Set<String>)
internal sealed interface MerchantMatch {
    data class Confirmed(val merchant: MerchantIdentity) : MerchantMatch
    data class Ambiguous(val candidates: List<MerchantIdentity>) : MerchantMatch
    data object Unknown : MerchantMatch
}

internal class MerchantDirectory(val merchants: List<MerchantIdentity>) {
    private val aliases = merchants.flatMap { merchant -> merchant.aliases.map { it to merchant } }.groupBy({ it.first }, { it.second })

    fun resolve(name: String?): MerchantMatch = resolveKey(merchantKey(name))

    internal fun resolveKey(key: String?): MerchantMatch {
        val matches = aliases[key].orEmpty()
        return when (matches.size) {
            0 -> MerchantMatch.Unknown
            1 -> MerchantMatch.Confirmed(matches.single())
            else -> MerchantMatch.Ambiguous(matches)
        }
    }

    fun matchesRecurring(key: String?, recurringKeys: Set<String>, recurringMerchants: Set<String>): Boolean =
        key in recurringKeys ||
            (recurringMerchants.isNotEmpty() && (resolveKey(key) as? MerchantMatch.Confirmed)?.merchant?.id in recurringMerchants)

    fun recurringMerchants(recurringKeys: Set<String>): Set<String> = recurringKeys.mapNotNullTo(mutableSetOf()) {
        (resolveKey(it) as? MerchantMatch.Confirmed)?.merchant?.id
    }

    // Shared words can surface a suggestion, but never change an exact match.
    fun suggest(name: String): List<MerchantIdentity> {
        if (resolve(name) != MerchantMatch.Unknown) return emptyList()
        val words = merchantWords(name)
        if (words.isEmpty()) return emptyList()
        return merchants.filter { merchant ->
            val other = merchantWords(merchant.name)
            other.isNotEmpty() && (words.containsAll(other) || other.containsAll(words))
        }.take(5)
    }

    private fun merchantWords(name: String) =
        SmartCategorizationEngine.merchantWords(name).split(' ').filter { it.length >= 3 }.toSet()
}

internal data class SpendingAnomaly(
    val fingerprint: String, val label: String, val current: Money, val typical: Money,
    val period: DateRange, val comparisons: Int, val evidence: List<Long>,
)

internal data class SubscriptionCandidate(
    val fingerprint: String, val merchant: String, val cadence: RecurringCadence, val amount: Money,
    val lastDate: LocalDate, val wallet: Long, val category: Long, val evidence: List<Long>,
    val billingDay: Int,
)

private data class MerchantExpense(val entry: LedgerEntry, val date: LocalDate, val key: String, val label: String)

private fun merchantExpenses(
    ledger: List<LedgerEntry>, merchants: MerchantDirectory, zone: TimeZone,
    normalizedKeys: MutableMap<String, String>,
) =
    ledger.mapNotNull { entry ->
        val name = entry.details.rawMerchant?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        val key = normalizedKeys.getOrPut(name) { SmartCategorizationEngine.normalizeKeyword(name) }
            .takeIf(String::isNotBlank) ?: return@mapNotNull null
        val date = entry.details.transactionAt.toLocalDateTime(zone).date
        when (val match = merchants.resolveKey(key)) {
            is MerchantMatch.Confirmed -> MerchantExpense(entry, date, "confirmed:${match.merchant.id}", match.merchant.name)
            is MerchantMatch.Ambiguous -> null
            MerchantMatch.Unknown -> MerchantExpense(entry, date, "raw:$key", name)
        }
    }

private fun eligibleSpending(ledger: List<LedgerEntry>, categories: List<Category>): List<LedgerEntry> {
    val byId = categories.associateBy(Category::id)
    return ledger.filter {
        val category = byId[it.details.categoryId]
        it.details.type == TransactionType.EXPENSE && it.debtRole == null && it.parentTransactionId == null &&
            category?.isSystem == false && ReportsAnalyticsEngine.includes(it, category)
    }
}

private fun LedgerEntry.recurringKey(normalizedKeys: MutableMap<String, String>): String? =
    (details.rawMerchant ?: details.title)?.trim()?.let { name ->
        normalizedKeys.getOrPut(name) { SmartCategorizationEngine.normalizeKeyword(name) }
    }

internal fun spendingAnomalies(
    ledger: List<LedgerEntry>, categories: List<Category>, merchants: MerchantDirectory,
    today: LocalDate, zone: TimeZone, preferences: IntelligencePreferences,
    knownRecurring: Set<String>,
): List<SpendingAnomaly> {
    if (!preferences.anomaliesEnabled) return emptyList()
    val start = today.plusDays(-today.dayOfWeek.ordinal)
    val range = DateRange(start, today)
    val history = DateRange(start.plusDays(-7 * preferences.historyWeeks), today).inTimeZone(zone)
    val recurringMerchants = merchants.recurringMerchants(knownRecurring)
    val normalizedKeys = mutableMapOf<String, String>()
    val expenses = eligibleSpending(ledger, categories).filter {
        it.details.transactionAt in history &&
            !merchants.matchesRecurring(it.recurringKey(normalizedKeys), knownRecurring, recurringMerchants)
    }
    val groups = buildList {
        for ((key, rows) in merchantExpenses(expenses, merchants, zone, normalizedKeys).groupBy { it.key }) {
            add(Triple("merchant:$key", rows.first().label, rows.map { it.entry }))
        }
        val names = categories.associate { it.id to it.name }
        for ((id, rows) in expenses.groupBy { it.details.categoryId }) {
            names[id]?.let { add(Triple("category:$id", it, rows)) }
        }
    }
    val previous = (1..preferences.historyWeeks).map { lag ->
        DateRange(start.plusDays(-7 * lag), today.plusDays(-7 * lag)).inTimeZone(zone)
    }
    val current = range.inTimeZone(zone)
    return groups.mapNotNull { (key, label, rows) ->
        val selected = rows.filter { it.details.transactionAt in current }
        if (selected.isEmpty()) return@mapNotNull null
        val earlier = previous.map { window -> rows.filter { it.details.transactionAt in window }.total() }
        // Require observations in every comparable window for this merchant or category.
        if (earlier.any { it == 0L }) return@mapNotNull null
        val typical = median(earlier)
        val actual = selected.total()
        if (actual <= typical) return@mapNotNull null
        val increase = actual - typical
        val mad = median(earlier.map { if (it >= typical) it - typical else typical - it })
        if (increase < preferences.minimumIncrease ||
            compareReportProducts(increase, 100, typical, preferences.minimumPercent) < 0 ||
            (mad > 0 && compareReportProducts(increase, 1, mad, 3) < 0)) return@mapNotNull null
        SpendingAnomaly(fingerprint("anomaly:$key:$start"), label, Money(actual), Money(typical), range,
            earlier.size, selected.map(LedgerEntry::id))
    }.distinctBy { it.evidence.sorted() }.sortedWith(compareByDescending<SpendingAnomaly> { it.current.idr - it.typical.idr }
        .thenBy(SpendingAnomaly::fingerprint)).take(20)
}

internal fun subscriptions(
    ledger: List<LedgerEntry>, categories: List<Category>, merchants: MerchantDirectory,
    today: LocalDate, zone: TimeZone, knownRecurring: Set<String>,
    activeWallets: Set<Long>,
): List<SubscriptionCandidate> {
    val range = DateRange(today.plusDays(-365), today).inTimeZone(zone)
    val recurringMerchants = merchants.recurringMerchants(knownRecurring)
    val normalizedKeys = mutableMapOf<String, String>()
    val expenses = eligibleSpending(ledger, categories).filter {
        it.details.accountId in activeWallets && it.details.transactionAt in range &&
            !merchants.matchesRecurring(it.recurringKey(normalizedKeys), knownRecurring, recurringMerchants)
    }
    return merchantExpenses(expenses, merchants, zone, normalizedKeys).groupBy { it.key }.values.mapNotNull { group ->
        val recent = group.sortedWith(compareBy<MerchantExpense> { it.date }.thenBy { it.entry.id }).takeLast(3)
        if (recent.size != 3) return@mapNotNull null
        val latest = recent.last()
        val intervals = recent.zipWithNext { a, b -> a.date.daysUntil(b.date) }
        val dates = recent.map(MerchantExpense::date)
        val monthInterval = dates.zipWithNext { a, b -> (b.year - a.year) * 12 + b.month.ordinal - a.month.ordinal }
        val shiftedMonthly = monthInterval.all { it == 1 } && dates.maxOf(LocalDate::day) - dates.minOf(LocalDate::day) <= 4
        val cadence = when {
            intervals.all { it in 6..8 } -> RecurringCadence.WEEKLY
            intervals.all { it in 12..16 } -> RecurringCadence.BIWEEKLY
            intervals.all { it in 26..33 } || shiftedMonthly -> RecurringCadence.MONTHLY
            intervals.all { it in 84..98 } -> RecurringCadence.QUARTERLY
            else -> return@mapNotNull null
        }
        val details = latest.entry.details
        val category = details.categoryId ?: return@mapNotNull null
        if (recent.any { it.entry.details.accountId != details.accountId || it.entry.details.categoryId != category }) return@mapNotNull null
        if (latest.date.daysUntil(today) > intervals.max() * 2) return@mapNotNull null
        val amounts = recent.map { it.entry.details.amount }
        val typical = median(amounts)
        if (compareReportProducts(amounts.max() - amounts.min(), 100, typical, 10) > 0) return@mapNotNull null
        val day = if (cadence.weeks == 0 && dates.all { it.plusDays(1).day == 1 }) 31 else latest.date.day
        SubscriptionCandidate(fingerprint("subscription:${latest.key}:$cadence:${details.accountId}:$category"),
            latest.label, cadence, Money(typical), latest.date, details.accountId, category, recent.map { it.entry.id }, day)
    }.sortedWith(compareByDescending<SubscriptionCandidate> { it.lastDate }.thenBy { it.fingerprint }).take(20)
}

internal fun SubscriptionCandidate.isSuppressedBy(previous: Long?): Boolean =
    previous != null && compareReportProducts(
        maxOf(amount.idr, previous) - minOf(amount.idr, previous), 100, previous, 10,
    ) <= 0

private fun median(values: List<Long>): Long {
    val sorted = values.sorted()
    val low = sorted[(sorted.size - 1) / 2]
    return low + (sorted[sorted.size / 2] - low) / 2
}

private fun fingerprint(value: String): String = value.encodeUtf8().sha256().hex()
