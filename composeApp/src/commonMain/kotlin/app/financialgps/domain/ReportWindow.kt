package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

internal enum class ReportPreset(val label: String, val cycles: Int = 1) {
    THIS_CYCLE("This Cycle"),
    LAST_CYCLE("Last Cycle"),
    THREE_CYCLES("3 Cycles", 3),
    SIX_CYCLES("6 Cycles", 6),
    CUSTOM("Custom"),
}

internal data class ReportWindow(
    val preset: ReportPreset = ReportPreset.THIS_CYCLE,
    val cyclesBack: Int = if (preset == ReportPreset.LAST_CYCLE) 1 else 0,
    val custom: DateRange? = null,
) {
    fun resolve(today: LocalDate, rule: PaydayRule): ReportPeriod {
        if (custom != null && preset == ReportPreset.CUSTOM) {
            val days = custom.dayCount
            val previous = DateRange(custom.start.plusDays(-days), custom.start.plusDays(-1))
            val current = PaydayCycleEngine.cycleFor(today, rule)
            return ReportPeriod(custom, previous, calendarBuckets(custom), custom.endInclusive.plusDays(days) <= current.endInclusive)
        }
        val current = PaydayCycleEngine.cycleFor(today, rule)
        val endCycle = generateSequence(current) { PaydayCycleEngine.cycleFor(it.start.plusDays(-1), rule) }
            .drop(cyclesBack).first()
        val cycles = generateSequence(endCycle) { PaydayCycleEngine.cycleFor(it.start.plusDays(-1), rule) }
            .take(preset.cycles * 2).toList()
        val range = DateRange(cycles[preset.cycles - 1].start, endCycle.endInclusive)
        val previous = DateRange(cycles.last().start, cycles[preset.cycles].endInclusive)
        val buckets = if (preset.cycles > 1) cycles.take(preset.cycles).asReversed() else calendarBuckets(range)
        return ReportPeriod(range, previous, buckets, cyclesBack > 0)
    }

    fun step(direction: Int, today: LocalDate, rule: PaydayRule): ReportWindow {
        require(direction == -1 || direction == 1)
        if (direction == 1 && !resolve(today, rule).canStepForward) return this
        if (custom != null && preset == ReportPreset.CUSTOM) {
            val shift = direction * custom.dayCount
            return copy(custom = DateRange(custom.start.plusDays(shift), custom.endInclusive.plusDays(shift)))
        }
        val offset = cyclesBack - direction
        val selection = if (preset == ReportPreset.THIS_CYCLE || preset == ReportPreset.LAST_CYCLE) {
            if (offset == 0) ReportPreset.THIS_CYCLE else ReportPreset.LAST_CYCLE
        } else preset
        return copy(preset = selection, cyclesBack = offset)
    }
}

internal data class ReportPeriod(
    val range: DateRange,
    val previous: DateRange,
    val buckets: List<DateRange>,
    val canStepForward: Boolean,
)

internal val DateRange.dayCount: Int get() = start.daysUntil(endInclusive) + 1

private fun calendarBuckets(range: DateRange): List<DateRange> {
    val days = range.dayCount
    val step = when {
        days <= 14 -> 1
        days <= 31 -> 7
        else -> maxOf(7, (days + 11) / 12)
    }
    return buildList {
        var start = range.start
        while (start <= range.endInclusive) {
            val end = if (days in 15..31 && size == 3) range.endInclusive
            else minOf(range.endInclusive, start.plusDays(step - 1))
            add(DateRange(start, end))
            start = end.plusDays(1)
        }
    }
}
