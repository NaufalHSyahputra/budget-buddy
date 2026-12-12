package app.financialgps.domain

import app.financialgps.AppInfo
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecurringEngineTest {
    private val monthEnd = RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 31)
    private fun date(value: String) = LocalDate.parse(value)
    private fun series(mode: RecurringMode = RecurringMode.MANUAL_CONFIRM) = RecurringSeries(
        "bill", "Electricity", "Electricity", TransactionType.EXPENSE, 150_000, 1, 2, monthEnd, date("2026-01-31"), mode,
    )

    @Test
    fun releaseVersionAndCalendarRules() {
        assertEquals("2.0.0", AppInfo.VERSION_NAME)
        assertEquals(18, AppInfo.VERSION_CODE)
        assertEquals(date("2026-02-28"), monthEnd.next(date("2026-01-31")))
        assertEquals(date("2028-02-29"), monthEnd.next(date("2028-01-31")))
        assertEquals(date("2026-03-31"), monthEnd.next(date("2026-02-28")))
        assertEquals(date("2026-08-31"), monthEnd.due(date("2026-08-31")))
        val monday = monthEnd.copy(weekend = RecurringWeekend.NEXT_MONDAY)
        assertEquals(date("2026-02-02"), monday.due(date("2026-01-31")))
        assertEquals(date("2026-03-02"), monday.due(monday.next(date("2026-01-31"))))
        assertEquals(date("2026-01-30"), monthEnd.copy(weekend = RecurringWeekend.PREVIOUS_FRIDAY).due(date("2026-01-31")))
        val weekly = RecurringSchedule(RecurringCadence.WEEKLY, dayOfWeek = 1)
        assertEquals(date("2026-02-02"), weekly.firstOnOrAfter(date("2026-01-31")))
        assertEquals(date("2026-02-09"), weekly.next(date("2026-02-02")))
        assertEquals(date("2026-02-16"), weekly.copy(cadence = RecurringCadence.BIWEEKLY).next(date("2026-02-02")))
        assertEquals(date("2026-04-30"), monthEnd.copy(cadence = RecurringCadence.QUARTERLY).next(date("2026-01-31")))
        assertEquals(date("2027-02-28"), monthEnd.copy(cadence = RecurringCadence.YEARLY).next(date("2026-02-28")))
    }

    @Test
    fun manualRefreshOnlyProjectsAndTransitionsStatus() {
        val draft = series()
        val before = RecurringEngine.project(draft, emptyList(), date("2026-01-30"))
        assertEquals(OccurrenceStatus.UPCOMING, before.occurrences.first().status)
        val due = RecurringEngine.project(before.series, before.occurrences, date("2026-01-31"))
        assertEquals(OccurrenceStatus.DUE_TODAY, due.occurrences.first().status)
        val late = RecurringEngine.project(due.series, due.occurrences, date("2026-02-02"))
        assertEquals(OccurrenceStatus.OVERDUE, late.occurrences.first().status)
        assertEquals(date("2026-01-31"), late.series.nextDue)
        assertNull(late.record)
    }

    @Test
    fun autoPostsOnlyTheLatestDueCycleAndAdvancesTheSchedule() {
        val draft = series(RecurringMode.AUTO_RECORD)
        val catchup = RecurringEngine.project(draft, emptyList(), date("2026-04-30"))
        assertEquals(date("2026-04-30"), catchup.record?.date)
        assertEquals(listOf(date("2026-01-31"), date("2026-02-28"), date("2026-03-31")),
            catchup.occurrences.filter { it.status == OccurrenceStatus.MISSED }.map { it.date })
        assertEquals(date("2026-05-31"), catchup.series.nextDue)
        assertNull(RecurringEngine.project(catchup.series, catchup.occurrences, date("2026-04-30")).record)
        val ended = RecurringEngine.project(draft.copy(endDate = date("2026-02-28")), emptyList(), date("2026-04-30"))
        assertEquals(RecurringStatus.INACTIVE, ended.series.status)
        assertEquals(date("2026-02-28"), ended.record?.date)
    }

    @Test
    fun amountScopeNeverRewritesPaidOrEarlierUpcomingOccurrences() {
        val draft = series()
        val projected = RecurringEngine.project(draft, emptyList(), date("2026-01-26"), date("2026-04-03")).occurrences
        val past = projected.first().copy(status = OccurrenceStatus.PAID, actual = 145_000, transactionId = 3)
        val items = listOf(past) + projected.drop(1)
        val chosen = items[1]
        val only = RecurringEngine.changeAmount(draft, items, chosen, 165_000, RecurringAmountScope.ONLY_THIS)
        assertEquals(150_000L, only.first.amount)
        assertEquals(listOf(150_000L, 165_000L, 150_000L), only.second.map { it.expected })
        val future = RecurringEngine.changeAmount(draft, items, chosen, 175_000, RecurringAmountScope.FROM_THIS)
        assertEquals(175_000L, future.first.amount)
        assertEquals(listOf(150_000L, 175_000L, 175_000L), future.second.map { it.expected })
        assertEquals(past, only.second.first())
        assertEquals(past, future.second.first())
        assertFailsWith<IllegalArgumentException> {
            RecurringEngine.changeAmount(draft, items, past, 1, RecurringAmountScope.FROM_THIS)
        }
    }

    @Test
    fun staleNeedsBothAConsecutiveStreakAndTheSourceSpecificFloor() {
        val draft = series().copy(nextNominal = date("2026-01-01"), schedule = monthEnd.copy(dayOfMonth = 1))
        val stale = RecurringEngine.project(draft, emptyList(), date("2026-03-03")).occurrences
        val detected = draft.copy(source = RecurringSource.AUTO_DETECTED)
        assertTrue(RecurringEngine.isStale(detected, stale, date("2026-03-03")))
        assertFalse(RecurringEngine.isStale(detected, stale, date("2026-02-22")))
        assertFalse(RecurringEngine.isStale(draft, stale, date("2026-03-03")))
        val older = RecurringEngine.project(draft, emptyList(), date("2026-07-01")).occurrences
        assertTrue(RecurringEngine.isStale(draft, older, date("2026-07-01")))
        val last = stale.last { it.date < date("2026-03-03") }
        assertFalse(RecurringEngine.isStale(detected,
            stale.map { if (it.id == last.id) it.copy(status = OccurrenceStatus.PAID, actual = 150_000) else it }, date("2026-03-03")))
    }
}
