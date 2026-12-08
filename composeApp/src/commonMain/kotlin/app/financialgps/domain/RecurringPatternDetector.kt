package app.financialgps.domain

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs

internal object RecurringPatternDetector {
    private val suffix = Regex(
        """(?:[\s#:/-]+(?:invoice|inv|ref(?:erence)?|branch|cabang)[\s#:/-]*[a-z]*\d[a-z0-9/-]*|[\s#:/-]+(?:\d{1,4}[-/]\d{1,2}[-/]\d{1,4}|[a-z]{0,4}\d{3,}))$""",
        RegexOption.IGNORE_CASE,
    )

    fun normalize(name: String): String {
        var clean = name.trim().lowercase()
        while (true) {
            val stripped = clean.replace(suffix, "").trimEnd()
            if (clean == stripped) break
            clean = stripped
        }
        return buildString {
            var gap = false
            for (char in clean) {
                if (char.isLetterOrDigit()) {
                    if (gap && isNotEmpty()) append(' ')
                    append(char)
                    gap = false
                } else gap = true
            }
        }
    }

    fun circularDistance(a: Int, b: Int): Int {
        val distance = abs(a - b) % 30
        return minOf(distance, 30 - distance)
    }

    fun eligible(entry: LedgerEntry, categories: Map<Long, Category>, savingsWallets: Set<Long>): Boolean =
        entry.assetId == null && !entry.isAssetTransfer && !entry.nonCashAssetProfit && entry.debtRole == null &&
            entry.parentTransactionId == null && entry.details.accountId !in savingsWallets &&
            entry.details.toAccountId !in savingsWallets &&
            (entry.details.type == TransactionType.TRANSFER ||
                categories[entry.details.categoryId]?.let { !it.isSystem && !it.isHidden } == true)

    fun name(entry: LedgerEntry): String? =
        entry.details.title?.takeIf(String::isNotBlank) ?: entry.details.rawMerchant?.takeIf(String::isNotBlank) ?:
            entry.details.note?.takeIf(String::isNotBlank)

    fun matchesRoute(series: RecurringSeries, details: TransactionDetails): Boolean =
        series.type == details.type && series.walletId == details.accountId && series.destinationId == details.toAccountId

    fun detect(
        history: List<LedgerEntry>, categories: Map<Long, Category>, savingsWallets: Set<Long>,
        covered: List<RecurringSeries>, linked: Set<Long>, today: LocalDate, zone: TimeZone,
    ): List<RecurringSeries> {
        val candidates = history.asSequence().filter { it.id !in linked && eligible(it, categories, savingsWallets) }
            .mapNotNull { entry ->
                val original = name(entry) ?: return@mapNotNull null
                val key = normalize(original)
                val date = entry.details.transactionAt.toLocalDateTime(zone).date
                val age = date.daysUntil(today)
                if (key.isBlank() || date < today.plus(DatePeriod(months = -6)) || age < 0) null else Sample(entry, original, key, date, age)
            }.groupBy { sample ->
                val details = sample.entry.details
                PatternKey(sample.key, details.type, details.accountId, details.toAccountId)
            }
        return candidates.values.mapNotNull { group ->
            val recent = group.filter { it.age <= 90 }
            if (recent.size < 3 || recent.none { it.age <= 45 }) return@mapNotNull null
            val cluster = recent.map { it.date.day }.distinct().map { day ->
                val cycleSamples = recent.filter { circularDistance(it.date.day, day) <= 5 }
                    .groupBy { sample -> sample.cycle(day) }.values.map { cycle ->
                        cycle.minWith(compareBy({ circularDistance(it.date.day, day) }, { it.age }, { it.entry.id }))
                    }
                day to cycleSamples
            }.filter { (_, samples) -> samples.size >= 3 && samples.any { it.age <= 45 } }
                .minWithOrNull(compareBy({ -it.second.size }, { pair -> pair.second.sumOf { circularDistance(it.date.day, pair.first) } }, { -it.first }))
                ?: return@mapNotNull null
            val (day, samples) = cluster
            val newest = samples.minWith(compareBy({ it.age }, { -it.entry.id }))
            val details = newest.entry.details
            if (covered.any { matchesRoute(it, details) && it.nameKey == newest.key &&
                    (it.schedule.dayOfMonth?.let { scheduled -> circularDistance(scheduled, day) <= 5 } ?: true) }) return@mapNotNull null
            val trailing = group.filter { circularDistance(it.date.day, day) <= 5 }
                .groupBy { it.cycle(day) }.values.map { cycle ->
                    cycle.minWith(compareBy({ circularDistance(it.date.day, day) }, { it.age }, { it.entry.id })).entry.details.amount
                }.sorted()
            val midpoint = trailing[trailing.size / 2]
            val tolerance = percentOf(midpoint, 35)
            if (midpoint - trailing.first() > tolerance || trailing.last() - midpoint > tolerance) return@mapNotNull null
            val fixed = maxOf(midpoint - trailing.first(), trailing.last() - midpoint) <= percentOf(midpoint, 5)
            val schedule = RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = day)
            val next = schedule.next(newest.cycle(day))
            val start = maxOf(next, schedule.firstOnOrAfter(today))
            RecurringSeries(
                id = "", title = display(newest.original), matchedRawName = newest.original, details.type,
                midpoint, details.accountId, details.categoryId, schedule, start,
                variable = !fixed, minimum = trailing.first().takeUnless { fixed }, maximum = trailing.last().takeUnless { fixed },
                destinationId = details.toAccountId, status = RecurringStatus.SUGGESTED, source = RecurringSource.AUTO_DETECTED,
            )
        }.sortedWith(compareBy({ it.nextDue }, { it.title }))
    }

    private fun display(name: String): String {
        var title = name.trim()
        while (true) {
            val stripped = title.replace(suffix, "").trimEnd()
            if (title == stripped) return title
            title = stripped
        }
    }

    private data class PatternKey(val name: String, val type: TransactionType, val wallet: Long, val destination: Long?)

    private data class Sample(val entry: LedgerEntry, val original: String, val key: String, val date: LocalDate, val age: Int) {
        fun cycle(day: Int): LocalDate {
            val month = LocalDate(date.year, date.month, 1)
            val nominalMonth = when {
                date.day - day > 15 -> month.plus(DatePeriod(months = 1))
                day - date.day > 15 -> month.plus(DatePeriod(months = -1))
                else -> month
            }
            return RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = day).firstOnOrAfter(nominalMonth)
        }
    }

    private fun percentOf(amount: Long, percent: Int): Long =
        amount / 100 * percent + amount % 100 * percent / 100
}
