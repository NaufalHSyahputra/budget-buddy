package app.financialgps.reminders

import app.financialgps.data.FinanceSnapshot
import app.financialgps.data.FinanceStore
import app.financialgps.data.RecurringPosted
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.projectedInstallment
import app.financialgps.domain.regularCreditLedger
import app.financialgps.domain.regularCreditBalance
import app.financialgps.domain.AppSettings
import app.financialgps.domain.ReminderEngine
import app.financialgps.domain.ReminderTrigger
import app.financialgps.domain.RecurringMode
import app.financialgps.domain.RecurringStatus
import app.financialgps.domain.TransactionType
import app.financialgps.domain.formatIdr
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import app.financialgps.domain.FeatureFlag
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

internal enum class PermissionState { AVAILABLE, PROMPT, DENIED }

internal data class ReminderDestination(
    val accountId: Long? = null, val assetId: String? = null, val recurringId: String? = null,
    val briefing: Boolean = false,
)

internal interface ReminderPlatform {
    val permission: StateFlow<PermissionState>
    val destination: StateFlow<ReminderDestination?>
    val canOpenSettings: Boolean get() = false
    val exactScheduleAllowed: StateFlow<Boolean>? get() = null
    val supportsBriefing: Boolean get() = false
    val fallbackBanner: Boolean get() = false
    fun requestPermission() = Unit
    fun requestExactSchedule() = Unit
    fun openSettings() = Unit
    fun consumeDestination() = Unit
    fun notifyRecurring(trigger: ReminderTrigger) = Unit
    suspend fun run(store: FinanceStore) = Unit

    companion object {
        val None = object : ReminderPlatform {
            override val permission = MutableStateFlow(PermissionState.AVAILABLE)
            override val destination = MutableStateFlow<ReminderDestination?>(null)
        }
    }
}

internal fun reminderTriggers(snapshot: FinanceSnapshot, settings: AppSettings, now: Instant, zone: TimeZone): List<ReminderTrigger> {
    if (!settings.onboardingCompleted || snapshot.accounts.isEmpty()) return emptyList()
    val today = now.toLocalDateTime(zone).date
    val bills = ReminderEngine.bills(snapshot.accounts.map { it.regularCreditBalance(snapshot.recurringSeries) },
        snapshot.ledger.regularCreditLedger(snapshot.recurringSeries), today, zone)
    val logged = ReminderEngine.loggedToday(snapshot.ledger, snapshot.categories, today, zone)
    return ReminderEngine.billTriggers(bills, zone, settings.defaultPrivacyMask) +
        (if (snapshot.assetBook.flags[FeatureFlag.INVESTMENTS] != false)
            ReminderEngine.depositTriggers(snapshot.assetBook, zone, settings.defaultPrivacyMask) else emptyList()) +
        listOfNotNull(ReminderEngine.nextDaily(settings.dailyReminder, now, zone, logged)) +
        recurringReminders(snapshot, settings.defaultPrivacyMask, today, zone)
}

private fun recurringReminders(snapshot: FinanceSnapshot, masked: Boolean, today: kotlinx.datetime.LocalDate, zone: TimeZone): List<ReminderTrigger> {
    val wallets = snapshot.accounts.filterNot { it.isArchived }.mapTo(mutableSetOf()) { it.id }
    val active = snapshot.recurringSeries.filter { series ->
        (series.installment != null || snapshot.assetBook.flags[FeatureFlag.RECURRING] != false) &&
            series.status == RecurringStatus.ACTIVE && series.walletId in wallets &&
            (series.destinationId == null || series.destinationId in wallets)
    }.associateBy { it.id }
    val occurrences = snapshot.recurringOccurrences.filter { it.status.isOpen } + active.values.mapNotNull { it.projectedInstallment(today) }
    return occurrences.flatMap { occurrence ->
        val series = active[occurrence.seriesId] ?: return@flatMap emptyList()
        val due = ReminderEngine.at(occurrence.date, 9, 0, zone)
        if (series.mode == RecurringMode.AUTO_RECORD) {
            listOf(ReminderTrigger(due, recurringId = occurrence.id, runRecurring = true))
        } else if (series.reminderDays >= 0) {
            val amount = if (masked) "Rp •••••••" else occurrence.expected.formatIdr()
            val whenDue = ReminderTrigger(due, title = if (series.installment == null) "Recurring transaction due" else "Installment due",
                body = if (masked) "Open BudgetBuddy to review this payment." else "${series.title} · $amount", recurringId = occurrence.id)
            if (series.reminderDays == 0) listOf(whenDue) else {
                val early = occurrence.date.plus(DatePeriod(days = -series.reminderDays))
                listOf(whenDue, whenDue.copy(at = ReminderEngine.at(early, 9, 0, zone), title = if (series.installment == null) "Upcoming recurring transaction" else "Upcoming installment"))
            }
        } else emptyList()
    }
}

internal fun RecurringPosted.notification(at: Instant, masked: Boolean): ReminderTrigger {
    val signed = if (type == TransactionType.EXPENSE) -amount else amount
    return ReminderTrigger(at, title = if (masked) "Recurring transaction recorded" else "Auto-recorded: $title",
        body = if (masked) "Rp •••••••" else signed.formatIdr(), recurringId = occurrenceId)
}

internal fun nextBriefing(now: Instant, zone: TimeZone, last: LocalDate?): ReminderTrigger {
    val today = now.toLocalDateTime(zone).date
    val first = if (ReminderEngine.at(today, 9, 0, zone) > now) today else today.plus(DatePeriod(days = 1))
    val date = if (last != null && last >= first) last.plus(DatePeriod(days = 1)) else first
    return ReminderTrigger(ReminderEngine.at(date, 9, 0, zone), title = "BudgetBuddy briefing",
        body = "Open BudgetBuddy to review your financial timeline.", briefingDate = date)
}

internal fun scheduledReminders(store: FinanceStore, now: Instant, zone: TimeZone, supportsBriefing: Boolean): List<ReminderTrigger> {
    val preferences = store.settings.value
    val regular = reminderTriggers(store.snapshot(), preferences, now, zone)
    return if (supportsBriefing && preferences.onboardingCompleted &&
        (store.featureFlags.isEnabled(app.financialgps.domain.FeatureFlag.INTELLIGENCE) ||
            store.featureFlags.isEnabled(app.financialgps.domain.FeatureFlag.TIMELINE)) &&
        store.intelligenceLocal.preferences().briefingEnabled)
        regular + nextBriefing(now, zone, store.intelligenceLocal.lastBriefing()) else regular
}

internal suspend fun runReminderTimer(store: FinanceStore, supportsBriefing: Boolean = false, deliver: (ReminderTrigger) -> Unit) = coroutineScope {
    store.revision.collectLatest {
        while (true) {
            val current = Clock.System.now()
            val zone = TimeZone.currentSystemDefault()
            val next = withContext(storageDispatcher) {
                scheduledReminders(store, current, zone, supportsBriefing)
                    .filter { it.at > current }.minOfOrNull(ReminderTrigger::at)
            }
            if (next == null) {
                delay(60_000)
                continue
            }
            val wait = (next - current).inWholeMilliseconds.coerceAtLeast(1)
            delay(minOf(wait, 60_000))
            if (wait <= 60_000 && (Clock.System.now() - next).inWholeSeconds < 60) {
                val fresh = withContext(storageDispatcher) {
                    scheduledReminders(store, current, TimeZone.currentSystemDefault(), supportsBriefing)
                        .filter { it.at == next }
                }
                fresh.filterNot(ReminderTrigger::runRecurring).forEach { trigger ->
                    val date = trigger.briefingDate
                    if (date == null) deliver(trigger)
                    else withContext(NonCancellable) {
                        if (withContext(storageDispatcher) { store.intelligenceLocal.claimBriefing(date) }) deliver(trigger)
                    }
                }
                if (fresh.any(ReminderTrigger::runRecurring)) this@coroutineScope.launch {
                    val posted = withContext(storageDispatcher) {
                        store.recurring.refresh(TimeZone.currentSystemDefault(), scan = false).posted
                    }
                    posted.forEach { deliver(it.notification(next, store.settings.value.defaultPrivacyMask)) }
                }
                delay(1)
            }
        }
    }
}
