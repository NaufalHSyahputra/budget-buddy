package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class PaydayCycleEngineTest {
    @Test
    fun clampsToLeapFebruaryNonLeapFebruaryAndApril() {
        val rule = PaydayRule(31)
        assertEquals(day("2024-02-29"), PaydayCycleEngine.effectivePayday(day("2024-02-03"), rule))
        assertEquals(day("2025-02-28"), PaydayCycleEngine.effectivePayday(day("2025-02-03"), rule))
        assertEquals(day("2025-04-30"), PaydayCycleEngine.effectivePayday(day("2025-04-03"), rule))
        assertEquals(range("2024-02-29", "2024-03-30"), PaydayCycleEngine.cycleFor(day("2024-03-01"), rule))
    }

    @Test
    fun shiftsBothWeekendDaysAfterClamping() {
        val saturday = day("2021-07-01")
        val sunday = day("2021-02-01")
        val previous = PaydayRule(31, WeekendAdjustment.PREVIOUS_FRIDAY)
        val next = PaydayRule(31, WeekendAdjustment.NEXT_MONDAY)
        assertEquals(day("2021-07-30"), PaydayCycleEngine.effectivePayday(saturday, previous))
        assertEquals(day("2021-02-26"), PaydayCycleEngine.effectivePayday(sunday, previous))
        assertEquals(day("2021-08-02"), PaydayCycleEngine.effectivePayday(saturday, next))
        assertEquals(day("2021-03-01"), PaydayCycleEngine.effectivePayday(sunday, next))
    }

    @Test
    fun recognizesNextNominalMonthThatAlreadyStartedAfterBackwardShift() {
        val previous = PaydayRule(1, WeekendAdjustment.PREVIOUS_FRIDAY)
        assertEquals(range("2024-05-01", "2024-05-30"), PaydayCycleEngine.cycleFor(day("2024-05-30"), previous))
        assertEquals(range("2024-05-31", "2024-06-30"), PaydayCycleEngine.cycleFor(day("2024-05-31"), previous))
    }

    @Test
    fun recognizesPreviousNominalMonthThatHasNotStartedAfterForwardShift() {
        val next = PaydayRule(31, WeekendAdjustment.NEXT_MONDAY)
        assertEquals(range("2021-06-30", "2021-08-01"), PaydayCycleEngine.cycleFor(day("2021-08-01"), next))
        assertEquals(range("2021-08-02", "2021-08-30"), PaydayCycleEngine.cycleFor(day("2021-08-02"), next))
    }

    @Test
    fun cyclesCrossCalendarYearsAndRespectExactWeekendPreferences() {
        val rule = PaydayRule(25)
        assertEquals(range("2022-12-25", "2023-01-24"), PaydayCycleEngine.cycleFor(day("2022-12-25"), rule))
        assertEquals(range("2023-01-25", "2023-02-24"), PaydayCycleEngine.cycleFor(day("2023-01-25"), rule))
        assertFailsWith<IllegalArgumentException> { PaydayRule(0) }
        assertFailsWith<IllegalArgumentException> { PaydayRule(32) }
    }

    @Test
    fun usesHalfOpenUtcBoundsAtLocalMidnightAndAcrossDaylightSaving() {
        val jakarta = range("2026-04-01", "2026-04-01").inTimeZone(TimeZone.of("Asia/Jakarta"))
        assertEquals(Instant.parse("2026-03-31T17:00:00Z"), jakarta.start)
        assertTrue(Instant.parse("2026-04-01T16:59:59.999999999Z") in jakarta)
        assertFalse(Instant.parse("2026-04-01T17:00:00Z") in jakarta)
        val dst = range("2025-03-09", "2025-03-09").inTimeZone(TimeZone.of("America/New_York"))
        assertEquals(Instant.parse("2025-03-09T05:00:00Z"), dst.start)
        assertEquals(Instant.parse("2025-03-10T04:00:00Z"), dst.endExclusive)
    }
}

internal fun day(value: String) = LocalDate.parse(value)
internal fun range(start: String, end: String) = DateRange(day(start), day(end))
