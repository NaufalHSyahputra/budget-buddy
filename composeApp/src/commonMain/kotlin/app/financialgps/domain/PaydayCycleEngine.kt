package app.financialgps.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Instant

enum class WeekendAdjustment { EXACT_DATE, PREVIOUS_FRIDAY, NEXT_MONDAY }

data class DateRange(val start: LocalDate, val endInclusive: LocalDate) {
    init { require(start <= endInclusive) }

    operator fun contains(date: LocalDate): Boolean = start <= date && date <= endInclusive

    fun inTimeZone(zone: TimeZone): InstantRange =
        InstantRange(start.atStartOfDayIn(zone), endInclusive.plusDays(1).atStartOfDayIn(zone))
}

data class InstantRange(val start: Instant, val endExclusive: Instant) {
    operator fun contains(instant: Instant): Boolean = instant >= start && instant < endExclusive
}

data class PaydayRule(val day: Int, val weekendAdjustment: WeekendAdjustment = WeekendAdjustment.EXACT_DATE) {
    init { require(day in 1..31) }
}

object PaydayCycleEngine {
    fun effectivePayday(month: LocalDate, rule: PaydayRule): LocalDate {
        val nominal = month.clampDay(rule.day)
        val shift = when (nominal.dayOfWeek) {
            DayOfWeek.SATURDAY -> when (rule.weekendAdjustment) {
                WeekendAdjustment.EXACT_DATE -> 0
                WeekendAdjustment.PREVIOUS_FRIDAY -> -1
                WeekendAdjustment.NEXT_MONDAY -> 2
            }
            DayOfWeek.SUNDAY -> when (rule.weekendAdjustment) {
                WeekendAdjustment.EXACT_DATE -> 0
                WeekendAdjustment.PREVIOUS_FRIDAY -> -2
                WeekendAdjustment.NEXT_MONDAY -> 1
            }
            else -> 0
        }
        return nominal.plusDays(shift)
    }

    fun cycleFor(date: LocalDate, rule: PaydayRule): DateRange {
        // The following month's nominal date can shift into this month, and the preceding
        // month's nominal date can shift into it too. Include one outer month on each side.
        val month = date.firstOfMonth()
        val paydays = (-2..2).map { effectivePayday(month.plus(it, DateTimeUnit.MONTH), rule) }
        return DateRange(paydays.last { it <= date }, paydays.first { it > date }.plusDays(-1))
    }
}

internal fun LocalDate.firstOfMonth(): LocalDate = LocalDate(year, month, 1)

internal fun LocalDate.clampDay(day: Int): LocalDate {
    val last = firstOfMonth().plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
    return LocalDate(year, month, minOf(day, last.day))
}

internal fun LocalDate.plusDays(days: Int): LocalDate = plus(days, DateTimeUnit.DAY)
