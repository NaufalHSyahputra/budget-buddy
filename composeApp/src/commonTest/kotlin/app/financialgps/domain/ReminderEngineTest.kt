package app.financialgps.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReminderEngineTest {
    private val zone = TimeZone.of("Asia/Jakarta")

    @Test
    fun dueDayClampsAcrossShortMonthsAndYearBoundaries() {
        assertEquals(date("2023-02-28"), ReminderEngine.nextDue(date("2023-02-02"), 31))
        assertEquals(date("2024-02-29"), ReminderEngine.nextDue(date("2024-02-02"), 31))
        assertEquals(date("2024-04-30"), ReminderEngine.nextDue(date("2024-04-30"), 31))
        assertEquals(date("2024-05-05"), ReminderEngine.nextDue(date("2024-04-30"), 5))
        assertEquals(date("2025-01-01"), ReminderEngine.nextDue(date("2024-12-31"), 1))
    }

    @Test
    fun payBillSuppressesUrgencyAndLeavesTheNextMonthScheduled() {
        val today = date("2024-02-28")
        val due = date("2024-02-29")
        val account = creditAccount()
        val pay = TransactionDetails(TransactionType.TRANSFER, 100_000, 1, 2,
            transactionAt = ReminderEngine.at(date("2024-02-22"), 9, 0, zone))
        val bill = ReminderEngine.bills(listOf(account), listOf(LedgerEntry(1, pay)), today, zone).single()
        assertEquals(due, bill.due)
        assertTrue(bill.urgencySuppressed)
        assertFalse(bill.inReminderWindow)
        assertEquals(listOf(date("2024-02-26"), date("2024-03-28"), date("2024-03-30")).map { ReminderEngine.at(it, 9, 0, zone) },
            ReminderEngine.billTriggers(listOf(bill), zone).map(ReminderTrigger::at))

        val old = pay.copy(transactionAt = ReminderEngine.at(date("2024-02-21"), 23, 59, zone))
        val differentDestination = pay.copy(toAccountId = 3)
        val eligible = ReminderEngine.bills(listOf(account), listOf(LedgerEntry(1, old), LedgerEntry(2, differentDestination)), today, zone).single()
        assertFalse(eligible.urgencySuppressed)
        assertTrue(eligible.inReminderWindow)
        assertTrue(ReminderEngine.billTriggers(listOf(eligible), zone).any { it.at == ReminderEngine.at(today, 9, 0, zone) })
        assertTrue(ReminderEngine.bills(listOf(account.copy(balance = 0)), emptyList(), today, zone).isEmpty())
        assertTrue(ReminderEngine.bills(listOf(account.copy(details = account.details.copy(reminderEnabled = false))), emptyList(), today, zone).isEmpty())
    }

    @Test
    fun recordingTodayReschedulesForTomorrowOnlyWhenSkipIsEnabled() {
        val today = date("2024-04-30")
        val before = ReminderEngine.at(today, 20, 29, zone)
        val todayAt = ReminderEngine.at(today, 20, 30, zone)
        val tomorrow = ReminderEngine.at(date("2024-05-01"), 20, 30, zone)
        val settings = DailyReminderSettings()
        val initial = Category(1, "Initial Balance", CategoryType.SYSTEM, "indigo", "coins", true, 0)
        val movement = TransactionDetails(TransactionType.INCOME, 100_000, 1, categoryId = 1, transactionAt = before)
        val system = LedgerEntry(1, movement)
        val visible = LedgerEntry(2, movement.copy(categoryId = 9))
        assertFalse(ReminderEngine.loggedToday(listOf(system), listOf(initial), today, zone))
        val logged = ReminderEngine.loggedToday(listOf(system, visible), listOf(initial), today, zone)
        assertTrue(logged)
        assertEquals(todayAt, ReminderEngine.nextDaily(settings, before, zone, false)?.at)
        assertEquals(tomorrow, ReminderEngine.nextDaily(settings, before, zone, logged)?.at)
        assertEquals(todayAt, ReminderEngine.nextDaily(settings.copy(skipIfLogged = false), before, zone, logged)?.at)
        assertEquals(tomorrow, ReminderEngine.nextDaily(settings, todayAt, zone, false)?.at)
        assertNull(ReminderEngine.nextDaily(settings.copy(enabled = false), before, zone, false))
    }

    @Test
    fun maskedBillOmitsBalancesAndUserSuppliedPreviewNames() {
        val account = creditAccount()
        val bill = BillReminder(account.copy(details = account.details.copy(name = "Bill Rp 25.000")), date("2024-03-31"), 1, false)
        assertTrue(ReminderEngine.billTriggers(listOf(bill), zone, masked = true).all {
            "Rp" !in it.title && "Rp" !in it.body
        })
    }

    private fun creditAccount() = Account(
        2, AccountDetails("PayLater", AccountGroup.CREDIT_CARD, creditLimit = 2_000_000, statementDay = 15, dueDay = 31),
        -500_000, 0, Instant.parse("2024-01-01T00:00:00Z"),
    )

    private fun date(value: String) = LocalDate.parse(value)
}
