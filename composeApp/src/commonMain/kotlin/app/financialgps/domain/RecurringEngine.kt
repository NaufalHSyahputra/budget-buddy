package app.financialgps.domain

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.time.Instant

internal enum class RecurringMode(val label: String) { MANUAL_CONFIRM("1-Tap Confirm"), AUTO_RECORD("Auto-Record") }
internal enum class RecurringCadence(val label: String, val weeks: Int = 0, val months: Int = 0) {
    WEEKLY("Weekly", weeks = 1), BIWEEKLY("Biweekly", weeks = 2),
    MONTHLY("Monthly", months = 1), QUARTERLY("Quarterly", months = 3), YEARLY("Yearly", months = 12),
}
internal enum class RecurringWeekend(val label: String) {
    NONE("None"), PREVIOUS_FRIDAY("Friday before"), NEXT_MONDAY("Monday after"),
}
internal enum class RecurringStatus { SUGGESTED, ACTIVE, PAUSED, INACTIVE, COMPLETED }
internal enum class RecurringSource { AUTO_DETECTED, MANUAL }
internal enum class OccurrenceStatus(val label: String) {
    UPCOMING("Projected"), DUE_TODAY("Due today"), OVERDUE("Overdue"),
    PAID("Paid"), SKIPPED("Skipped"), MISSED("Missed");
    val isOpen get() = this == UPCOMING || this == DUE_TODAY || this == OVERDUE
}
internal enum class RecurringAmountScope(val label: String) {
    ONLY_THIS("This occurrence only"), FROM_THIS("This & future occurrences"),
}

internal data class RecurringSchedule(
    val cadence: RecurringCadence,
    val dayOfMonth: Int? = null,
    val dayOfWeek: Int? = null,
    val weekend: RecurringWeekend = RecurringWeekend.NONE,
) {
    init {
        require(if (cadence.weeks == 0) (dayOfMonth ?: 0) in 1..31 && dayOfWeek == null
            else (dayOfWeek ?: 0) in 1..7 && dayOfMonth == null)
    }

    fun firstOnOrAfter(date: LocalDate): LocalDate {
        if (cadence.weeks > 0) {
            return date.plus(DatePeriod(days = (checkNotNull(dayOfWeek) - date.dayOfWeek.ordinal - 1 + 7) % 7))
        }
        val current = monthDay(date)
        return if (current >= date) current else next(current)
    }

    fun next(nominal: LocalDate): LocalDate =
        if (cadence.weeks > 0) nominal.plus(DatePeriod(days = 7 * cadence.weeks))
        else monthDay(LocalDate(nominal.year, nominal.month, 1).plus(DatePeriod(months = cadence.months)))

    fun due(nominal: LocalDate): LocalDate {
        val weekday = nominal.dayOfWeek.ordinal
        if (weekday < 5 || weekend == RecurringWeekend.NONE) return nominal
        val delta = if (weekend == RecurringWeekend.PREVIOUS_FRIDAY) 4 - weekday else 7 - weekday
        return nominal.plus(DatePeriod(days = delta))
    }

    private fun monthDay(month: LocalDate): LocalDate {
        val first = LocalDate(month.year, month.month, 1)
        val length = first.daysUntil(first.plus(DatePeriod(months = 1)))
        return LocalDate(month.year, month.month, minOf(checkNotNull(dayOfMonth), length))
    }
}

internal data class RecurringSeries(
    val id: String,
    val title: String,
    val matchedRawName: String?,
    val type: TransactionType,
    val amount: Long,
    val walletId: Long,
    val categoryId: Long?,
    val schedule: RecurringSchedule,
    val nextNominal: LocalDate,
    val mode: RecurringMode = RecurringMode.MANUAL_CONFIRM,
    val variable: Boolean = false,
    val minimum: Long? = null,
    val maximum: Long? = null,
    val destinationId: Long? = null,
    val lastPaid: LocalDate? = null,
    val endDate: LocalDate? = null,
    val status: RecurringStatus = RecurringStatus.ACTIVE,
    val source: RecurringSource = RecurringSource.MANUAL,
    val reminderDays: Int = 1,
    val notes: String? = null,
    val installment: InstallmentProgress? = null,
) {
    val nextDue: LocalDate get() = schedule.due(nextNominal)
    val nameKey: String get() = RecurringPatternDetector.normalize(matchedRawName ?: title)

    init {
        require(title.isNotBlank() && amount > 0L && reminderDays in -1..30)
        require(minimum == null || minimum > 0L)
        require(maximum == null || maximum >= (minimum ?: 1L))
        requireTransactionRoute(type, walletId, destinationId, categoryId)
    }
}

internal data class RecurringOccurrence(
    val id: String,
    val seriesId: String,
    val date: LocalDate,
    val expected: Long,
    val status: OccurrenceStatus,
    val actual: Long? = null,
    val transactionId: Long? = null,
    val resolvedAt: Instant? = null,
    val autoRecorded: Boolean = false,
)

internal data class RecurringItem(val series: RecurringSeries, val occurrence: RecurringOccurrence)

internal data class RecurringProjection(
    val series: RecurringSeries,
    val occurrences: List<RecurringOccurrence>,
    val record: RecurringOccurrence?,
)

internal object RecurringEngine {
    fun project(
        series: RecurringSeries,
        previous: List<RecurringOccurrence>,
        today: LocalDate,
        horizon: LocalDate = today.plus(DatePeriod(days = 30)),
        autoRecordFrom: LocalDate? = null,
    ): RecurringProjection {
        if (series.status != RecurringStatus.ACTIVE) return RecurringProjection(series, emptyList(), null)
        val existing = previous.associateBy(RecurringOccurrence::date)
        val slots = generateSequence(series.nextNominal, series.schedule::next)
            .takeWhile {
                val due = series.schedule.due(it)
                due <= horizon && (series.endDate == null || due <= series.endDate)
            }
            .map { nominal ->
                val date = series.schedule.due(nominal)
                nominal to (existing[date] ?: RecurringOccurrence(
                    "${series.id}:$date", series.id, date, series.amount, OccurrenceStatus.UPCOMING,
                ))
            }.toList()
        val latest = slots.lastOrNull { it.second.date <= today }?.second
        val record = latest?.takeIf {
            it.status.isOpen && series.mode == RecurringMode.AUTO_RECORD &&
                (autoRecordFrom == null || it.date >= autoRecordFrom)
        }
        val updated = slots.map { (_, occurrence) ->
            if (!occurrence.status.isOpen) occurrence else occurrence.copy(status = when {
                occurrence.date > today -> OccurrenceStatus.UPCOMING
                series.mode == RecurringMode.AUTO_RECORD && occurrence.id != record?.id -> OccurrenceStatus.MISSED
                occurrence.date == today -> OccurrenceStatus.DUE_TODAY
                else -> OccurrenceStatus.OVERDUE
            })
        }
        val openIndex = updated.indexOfFirst { it.status.isOpen && it.id != record?.id }
        val next = if (openIndex >= 0) slots[openIndex].first
            else slots.lastOrNull()?.first?.let(series.schedule::next) ?: series.nextNominal
        val end = series.endDate
        val done = end != null && series.schedule.due(next) > end &&
            previous.none { it.date < series.nextDue && it.status.isOpen }
        return RecurringProjection(
            series.copy(nextNominal = next, status = if (done) RecurringStatus.INACTIVE else series.status),
            updated, record,
        )
    }

    fun changeAmount(
        series: RecurringSeries, occurrences: List<RecurringOccurrence>, current: RecurringOccurrence,
        amount: Long, scope: RecurringAmountScope,
    ): Pair<RecurringSeries, List<RecurringOccurrence>> {
        require(current.seriesId == series.id && current.status.isOpen && amount > 0)
        val future = scope == RecurringAmountScope.FROM_THIS
        val changed = occurrences.map { occurrence ->
            if (occurrence.id == current.id ||
                (future && occurrence.status == OccurrenceStatus.UPCOMING && occurrence.date > current.date)) {
                occurrence.copy(expected = amount)
            } else occurrence
        }
        return (if (future) series.copy(amount = amount) else series) to changed
    }

    fun isStale(series: RecurringSeries, occurrences: List<RecurringOccurrence>, today: LocalDate): Boolean {
        if (series.status != RecurringStatus.ACTIVE) return false
        val missed = occurrences.filter { it.date < today }.sortedByDescending { it.date }
            .takeWhile { it.status == OccurrenceStatus.OVERDUE || it.status == OccurrenceStatus.MISSED }
        val floor = if (series.source == RecurringSource.AUTO_DETECTED) 60 else 180
        return missed.size >= 2 && checkNotNull(missed.lastOrNull()).date.daysUntil(today) >= floor
    }
}
