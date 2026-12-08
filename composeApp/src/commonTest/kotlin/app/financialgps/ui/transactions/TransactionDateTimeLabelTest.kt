package app.financialgps.ui.transactions

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class TransactionDateTimeLabelTest {
    @Test
    fun formatsTodayAndPastDatesWithPaddedDayAndClock() {
        val today = LocalDate(2026, 12, 1)
        assertEquals("Today, 23:10", LocalDateTime(2026, 12, 1, 23, 10).transactionDateTimeLabel(today))
        assertEquals("02 Nov 2026, 08:05", LocalDateTime(2026, 11, 2, 8, 5).transactionDateTimeLabel(today))
    }
}
