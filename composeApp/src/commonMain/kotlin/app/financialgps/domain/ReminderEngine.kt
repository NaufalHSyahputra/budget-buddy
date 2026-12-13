package app.financialgps.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal val billReminderLeadTimes = listOf(1, 3, 5, 7)

data class DailyReminderSettings(
    val enabled: Boolean = true,
    val hour: Int = 20,
    val minute: Int = 30,
    val skipIfLogged: Boolean = true,
) {
    init { require(hour in 0..23 && minute in 0..59) }
    val timeLabel: String get() = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
}

internal data class ReminderTrigger(
    val at: Instant,
    val accountId: Long? = null,
    val title: String = "BudgetBuddy",
    val body: String = "Time to log today’s spending. Tap to add a transaction.",
    val assetId: String? = null,
    val recurringId: String? = null,
    val runRecurring: Boolean = false,
    val briefingDate: LocalDate? = null,
)

internal data class BillReminder(
    val account: Account,
    val due: LocalDate,
    val days: Int,
    val urgencySuppressed: Boolean,
) {
    val amount: Long get() = -account.balance
    val inReminderWindow: Boolean
        get() = days <= account.details.reminderDaysBefore && !(days == 1 && urgencySuppressed)
}

internal object ReminderEngine {
    fun depositTriggers(book: AssetBook, zone: TimeZone, masked: Boolean = false): List<ReminderTrigger> {
        if (!book.investmentsEnabled || !book.preferences.maturityReminders) return emptyList()
        return book.holdings.mapNotNull { holding ->
            val maturity = holding.details.maturity ?: return@mapNotNull null
            if (!holding.active) return@mapNotNull null
            ReminderTrigger(at(maturity.plusDays(-3), 9, 0, zone), title = "Deposit matures in 3 days",
                body = if (masked) "Open BudgetBuddy to review the deposit."
                    else "${holding.details.name} matures on $maturity. Tap to review it.",
                assetId = holding.id)
        }
    }
    fun nextDue(today: LocalDate, dueDay: Int): LocalDate =
        today.clampDay(dueDay).let { candidate ->
            if (candidate >= today) candidate else today.firstOfMonth().plus(1, DateTimeUnit.MONTH).clampDay(dueDay)
        }

    fun bills(accounts: List<Account>, ledger: List<LedgerEntry>, today: LocalDate, zone: TimeZone): List<BillReminder> =
        accounts.mapNotNull { account ->
            val details = account.details
            val dueDay = details.dueDay ?: return@mapNotNull null
            if (account.isArchived || details.group != AccountGroup.CREDIT_CARD || !details.reminderEnabled || account.balance >= 0) return@mapNotNull null
            val due = nextDue(today, dueDay)
            val paid = ledger.any { entry ->
                val row = entry.details
                if (row.type != TransactionType.TRANSFER || row.toAccountId != account.id) false
                else {
                    val payment = row.transactionAt.toLocalDateTime(zone).date
                    payment <= today && payment >= due.plusDays(-7) && payment < due
                }
            }
            BillReminder(account, due, today.daysUntil(due), paid)
        }.sortedBy(BillReminder::due)

    fun loggedToday(ledger: List<LedgerEntry>, categories: List<Category>, today: LocalDate, zone: TimeZone): Boolean {
        val system = categories.filter(Category::isSystem).mapTo(mutableSetOf(), Category::id)
        return ledger.any {
            !it.countsAsDebtMovement && it.parentTransactionId == null &&
                it.details.categoryId !in system && it.details.transactionAt.toLocalDateTime(zone).date == today
        }
    }

    fun nextDaily(settings: DailyReminderSettings, now: Instant, zone: TimeZone, logged: Boolean): ReminderTrigger? {
        if (!settings.enabled) return null
        val today = now.toLocalDateTime(zone).date
        val target = at(today, settings.hour, settings.minute, zone)
        val day = if ((settings.skipIfLogged && logged) || target <= now) today.plusDays(1) else today
        return ReminderTrigger(at(day, settings.hour, settings.minute, zone))
    }

    fun billTriggers(bills: List<BillReminder>, zone: TimeZone, masked: Boolean = false): List<ReminderTrigger> = bills.flatMap { bill ->
        val followingDue = bill.due.firstOfMonth().plus(1, DateTimeUnit.MONTH)
            .clampDay(checkNotNull(bill.account.details.dueDay))
        candidates(bill, bill.due, bill.urgencySuppressed, zone, masked) + candidates(bill, followingDue, false, zone, masked)
    }

    private fun candidates(bill: BillReminder, due: LocalDate, suppressUrgency: Boolean, zone: TimeZone, masked: Boolean): List<ReminderTrigger> {
        val leads = listOf(bill.account.details.reminderDaysBefore, 1).distinct().filterNot { it == 1 && suppressUrgency }
        val date = "${due.day.toString().padStart(2, '0')} ${due.month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)} ${due.year}"
        return leads.map { lead ->
            ReminderTrigger(at(due.plusDays(-lead), 9, 0, zone), bill.account.id,
                if (masked) "Bill due soon" else "${bill.account.details.name} Bill Due Soon",
                if (masked) "Payment due on $date" else "Unpaid balance: ${bill.amount.formatIdr()} · Due on $date")
        }
    }

    fun at(date: LocalDate, hour: Int, minute: Int, zone: TimeZone): Instant =
        LocalDateTime(date.year, date.month, date.day, hour, minute).toInstant(zone)
}
