package app.financialgps.data

import app.financialgps.data.sql.FinanceQueries
import app.financialgps.data.sql.Recurring_occurrences
import app.financialgps.data.sql.Recurring_series
import app.financialgps.domain.*
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal data class RecurringPosted(
    val occurrenceId: String, val title: String, val type: TransactionType, val amount: Long,
)

internal data class RecurringRefresh(val posted: List<RecurringPosted>, val suggestions: Int)

@OptIn(ExperimentalUuidApi::class)
internal class RecurringRepository(private val store: FinanceStore, private val clock: Clock) {
    fun refresh(zone: TimeZone, scan: Boolean = true): RecurringRefresh = withDatabaseLock {
        if (!store.settings.value.onboardingCompleted || !store.featureFlags.isEnabled(FeatureFlag.RECURRING)) {
            return@withDatabaseLock RecurringRefresh(emptyList(), 0)
        }
        val now = clock.now()
        val today = now.toLocalDateTime(zone).date
        val plans = store.read {
            val noBackfill = featureFlags().executeAsList().any { it.key == RECURRING_NO_BACKFILL && it.is_enabled != 0L }
            val schedule = recurringSeries().executeAsList().map(Recurring_series::asRecurring)
            val all = recurringOccurrences().executeAsList().map(Recurring_occurrences::asOccurrence)
            val bySeries = all.groupBy { it.seriesId }
            val activeWallets = accounts().executeAsList().filter { it.is_archived == 0L }.mapTo(mutableSetOf()) { it.id }
            schedule.filter {
                it.installment == null && it.status == RecurringStatus.ACTIVE && it.walletId in activeWallets &&
                    (it.destinationId == null || it.destinationId in activeWallets)
            }.mapNotNull { series ->
                val old = bySeries[series.id].orEmpty()
                val plan = RecurringEngine.project(series, old, today, horizon(today), autoRecordFrom = today.takeIf { noBackfill })
                val futureOnly = noBackfill && series.mode == RecurringMode.AUTO_RECORD
                val items = plan.occurrences.filter { occurrence ->
                    (!futureOnly || occurrence.date >= today) && occurrence != old.firstOrNull { it.id == occurrence.id }
                }
                val updated = if (futureOnly && plan.record == null) series else plan.series
                if (updated != series || items.isNotEmpty() || plan.record != null)
                    plan.copy(series = updated, occurrences = items) else null
            }
        }
        val posted = plans.mapNotNull { plan ->
            store.write { applyPlan(plan, now, zone) }
        }
        val candidates = if (scan) store.read { suggestions(today, zone) } else emptyList()
        if (candidates.isNotEmpty()) store.write {
            candidates.forEach { persist(it.copy(id = Uuid.random().toString()), now) }
        }
        RecurringRefresh(posted, candidates.size)
    }

    fun save(draft: RecurringSeries, zone: TimeZone, origin: Long? = null, separate: Boolean = false): String = store.write {
        val now = clock.now()
        val today = now.toLocalDateTime(zone).date
        validate(draft.walletId, draft.destinationId, draft.categoryId, draft.type)
        val old = draft.id.takeIf(String::isNotEmpty)?.let { series(it) }
        require(draft.installment == null && old?.installment == null) { "Use the installment editor" }
        if (origin != null && old == null && !separate) {
            val entry = transaction(origin).executeAsOne().toDomain()
            val existing = recurringSeries().executeAsList().map(Recurring_series::asRecurring)
            val entries = recurringOccurrences().executeAsList().map(Recurring_occurrences::asOccurrence)
            require(coveringSeries(existing, entries, entry, zone) == null) { "This transaction is already covered" }
        }
        val next = draft.copy(
            id = old?.id ?: Uuid.random().toString(),
            title = draft.title.trim(), notes = draft.notes?.trim()?.takeIf(String::isNotEmpty),
        )
        require(next.endDate == null || next.endDate >= next.nextDue || old != null) { "End date is before the first due date" }
        if (old != null && (old.schedule != next.schedule || old.nextNominal != next.nextNominal)) {
            removeRecurringProjections(old.id)
        }
        if (next.endDate != null) removeRecurringAfterEnd(next.id, next.endDate.dateEpoch())
        if (old != null && old.amount != next.amount) {
            for (item in occurrences(next.id).filter { it.status == OccurrenceStatus.UPCOMING && it.date >= today }) {
                persist(item.copy(expected = next.amount))
            }
        }
        persist(next, now)
        // Auto-records are performed by refresh, so its confirmation can be delivered and undone.
        if (next.status == RecurringStatus.ACTIVE && next.mode == RecurringMode.MANUAL_CONFIRM) {
            applyPlan(RecurringEngine.project(next, occurrences(next.id), today, horizon(today)), now, zone)
        }
        next.id
    }

    fun changeStatus(id: String, status: RecurringStatus, zone: TimeZone) = store.write {
        val old = series(id)
        require(old.installment == null) { "Use the installment editor" }
        val now = clock.now()
        val today = now.toLocalDateTime(zone).date
        if (status == RecurringStatus.ACTIVE && old.status != RecurringStatus.ACTIVE) {
            var nominal = old.nextNominal
            while (old.schedule.due(nominal) < today) nominal = old.schedule.next(nominal)
            for (item in occurrences(id).filter { it.status.isOpen && it.date < today }) {
                persist(item.copy(status = OccurrenceStatus.SKIPPED, resolvedAt = now))
            }
            persist(old.copy(status = status, nextNominal = nominal), now)
        } else {
            persist(old.copy(status = status), now)
        }
    }

    fun delete(id: String) = store.write {
        deleteRecurringSeries(id)
    }

    fun resolve(
        id: String, zone: TimeZone, amount: Long, scope: RecurringAmountScope,
        payment: TransactionDetails? = null,
    ) = store.write {
        val current = occurrence(id)
        val plan = series(current.seriesId)
        require(plan.status == RecurringStatus.ACTIVE && current.status.isOpen)
        val now = clock.now()
        var changed = plan
        var selected = current
        if (amount != current.expected) {
            val result = RecurringEngine.changeAmount(plan, occurrences(plan.id), current, amount, scope)
            changed = result.first
            result.second.filter { it.id == id || (it.status == OccurrenceStatus.UPCOMING && it.date > current.date) }.forEach {
                if (it.id == id) selected = it
                persist(it)
            }
        }
        if (payment != null) {
            require(payment.type == plan.type && payment.amount == amount &&
                payment.transactionAt.toLocalDateTime(zone).date <= now.toLocalDateTime(zone).date)
            validate(payment.accountId, payment.toAccountId, payment.categoryId, payment.type)
            val id = with(store) { insertLedger(payment, now) }
            val paid = selected.copy(status = OccurrenceStatus.PAID, actual = amount, transactionId = id, resolvedAt = now)
            persist(paid)
            changed = observePayment(changed, paid, now, zone)
        }
        persist(changed, now)
        advanceAfterManual(changed, now, zone)
    }

    fun skip(id: String, zone: TimeZone) = store.write {
        val current = occurrence(id)
        val plan = series(current.seriesId)
        require(plan.status == RecurringStatus.ACTIVE && current.status.isOpen)
        val now = clock.now()
        persist(current.copy(status = OccurrenceStatus.SKIPPED, resolvedAt = now))
        advanceAfterManual(plan, now, zone)
    }

    fun undo(id: String, zone: TimeZone) = store.write {
        val current = occurrence(id)
        require(current.status == OccurrenceStatus.PAID && current.autoRecorded)
        val plan = series(current.seriesId)
        val transactionId = requireNotNull(current.transactionId)
        val entry = transaction(transactionId).executeAsOne().toDomain()
        val fee = feeForTransfer(transactionId.toString()).executeAsOneOrNull()?.toDomain()
        with(store) { applyLedgerChanges(listOfNotNull(entry, fee), emptyList()) }
        deleteTransaction(transactionId)
        val now = clock.now()
        persist(current.copy(status = OccurrenceStatus.SKIPPED, actual = null, transactionId = null,
            autoRecorded = false, resolvedAt = now))
        val past = occurrences(plan.id).filter { it.status == OccurrenceStatus.PAID }
        val last = past.maxOfOrNull { it.date }
        val range = if (plan.variable) observedAmounts(plan, past, now.toLocalDateTime(zone).date, zone) else emptyList()
        persist(plan.copy(lastPaid = last, minimum = range.minOrNull(), maximum = range.maxOrNull()), now)
    }

    fun cleanStale(today: LocalDate): Int = store.write {
        val targets = recurringSeries().executeAsList().map(Recurring_series::asRecurring).filter {
            it.installment == null && RecurringEngine.isStale(it, occurrences(it.id), today)
        }
        val now = clock.now()
        targets.forEach { persist(it.copy(status = RecurringStatus.INACTIVE), now) }
        targets.size
    }

    /** Called inside the same SQL transaction as the ledger insert. */
    fun linkManual(queries: FinanceQueries, id: Long, details: TransactionDetails, now: Instant, zone: TimeZone) = with(queries) {
        if (details.recurringId != null) return@with
        val logged = details.transactionAt.toLocalDateTime(zone).date
        val name = RecurringPatternDetector.normalize(details.rawMerchant?.takeIf(String::isNotBlank) ?: details.note.orEmpty())
        val matched = recurringSeries().executeAsList().map(Recurring_series::asRecurring).asSequence()
            .filter { it.installment == null && it.status == RecurringStatus.ACTIVE && it.mode == RecurringMode.MANUAL_CONFIRM &&
                RecurringPatternDetector.matchesRoute(it, details) &&
                (if (name.isNotBlank()) it.nameKey == name
                else it.categoryId != null && it.categoryId == details.categoryId && !it.variable && it.amount == details.amount) }
            .flatMap { series ->
                occurrences(series.id).asSequence()
                    .filter { it.status.isOpen || it.status == OccurrenceStatus.PAID }
                    .filter { abs(it.date.daysUntil(logged)) <= 5 }
                    .map { RecurringItem(series, it) }
            }.toList().sortedWith(compareBy(
                { abs(it.occurrence.date.daysUntil(logged)) }, { it.occurrence.status.isOpen },
                { it.occurrence.date }, { it.series.id },
            )).firstOrNull() ?: return@with
        if (!matched.occurrence.status.isOpen) return@with
        val paid = matched.occurrence.copy(
            status = OccurrenceStatus.PAID, actual = details.amount, transactionId = id, resolvedAt = now,
        )
        persist(paid)
        val changed = observePayment(matched.series, paid, now, zone)
        persist(changed, now)
        advanceAfterManual(changed, now, zone)
    }

    private fun FinanceQueries.advanceAfterManual(series: RecurringSeries, now: Instant, zone: TimeZone) {
        if (series.mode == RecurringMode.MANUAL_CONFIRM) {
            val today = now.toLocalDateTime(zone).date
            applyPlan(RecurringEngine.project(series, occurrences(series.id), today, horizon(today)), now, zone)
        }
    }

    internal fun linkAutomation(
        queries: FinanceQueries, occurrenceId: String, transactionId: Long, amount: Long, now: Instant, zone: TimeZone,
    ) = with(queries) {
        val current = occurrence(occurrenceId)
        val plan = series(current.seriesId)
        require(plan.status == RecurringStatus.ACTIVE && plan.mode == RecurringMode.MANUAL_CONFIRM && current.status.isOpen)
        val paid = current.copy(status = OccurrenceStatus.PAID, actual = amount, transactionId = transactionId, resolvedAt = now)
        persist(paid)
        val changed = observePayment(plan, paid, now, zone)
        persist(changed, now)
        advanceAfterManual(changed, now, zone)
    }

    private fun FinanceQueries.applyPlan(plan: RecurringProjection, now: Instant, zone: TimeZone): RecurringPosted? {
        val record = plan.record
        for (item in plan.occurrences) {
            if (item.id != record?.id) {
                persist(if (item.status == OccurrenceStatus.MISSED && item.resolvedAt == null) item.copy(resolvedAt = now) else item)
            }
        }
        val series = plan.series
        if (record == null) {
            persist(series, now)
            return null
        }
        validate(series.walletId, series.destinationId, series.categoryId, series.type)
        val details = TransactionDetails(
            series.type, record.expected, series.walletId, series.destinationId, series.categoryId,
            series.notes ?: series.title, record.date.atStartOfDayIn(zone), rawMerchant = series.matchedRawName,
        )
        val id = with(store) { insertLedger(details, now) }
        val paid = record.copy(status = OccurrenceStatus.PAID, actual = details.amount, transactionId = id, autoRecorded = true, resolvedAt = now)
        persist(paid)
        persist(observePayment(series, paid, now, zone), now)
        return RecurringPosted(paid.id, series.title, details.type, details.amount)
    }

    private fun FinanceQueries.observePayment(
        series: RecurringSeries, paid: RecurringOccurrence, now: Instant, zone: TimeZone,
    ): RecurringSeries {
        val updated = series.copy(lastPaid = maxOf(series.lastPaid ?: paid.date, paid.date))
        if (!series.variable) return updated
        val amounts = observedAmounts(series, occurrences(series.id), now.toLocalDateTime(zone).date, zone)
        return updated.copy(minimum = amounts.minOrNull(), maximum = amounts.maxOrNull())
    }

    private fun FinanceQueries.suggestions(today: LocalDate, zone: TimeZone): List<RecurringSeries> {
        val covered = recurringSeries().executeAsList().map(Recurring_series::asRecurring)
            .filter { it.status != RecurringStatus.INACTIVE || it.source == RecurringSource.AUTO_DETECTED }
        val dateRange = DateRange(today.plus(DatePeriod(months = -6)), today).inTimeZone(zone)
        val linked = recurringOccurrences().executeAsList().mapNotNull { it.linked_transaction_id?.toLongOrNull() }.toSet()
        val accounts = accounts().executeAsList()
        val savings = accounts.filter { it.account_group == AccountGroup.SAVINGS.name }.mapTo(mutableSetOf()) { it.id }
        val active = accounts.filter { it.is_archived == 0L }.mapTo(mutableSetOf()) { it.id }
        val categories = categories().executeAsList().map { it.toDomain() }.associateBy(Category::id)
        val ledger = filteredTransactions(TransactionFilter(period = dateRange)).filter { entry ->
            val details = entry.details
            details.accountId in active && (details.toAccountId == null || details.toAccountId in active)
        }
        return RecurringPatternDetector.detect(ledger, categories, savings, covered, linked, today, zone)
    }

    private fun FinanceQueries.validate(wallet: Long, destination: Long?, category: Long?, type: TransactionType) {
        requireTransactionRoute(type, wallet, destination, category)
        with(store) {
            requireActiveAccount(wallet)
            destination?.let { requireActiveAccount(it) }
        }
        category?.let {
            val target = category(it).executeAsOne().toDomain()
            require(!target.isSystem && target.type.name == type.name)
        }
    }

    private fun FinanceQueries.series(id: String) = recurringSeriesById(id).executeAsOne().asRecurring()
    private fun FinanceQueries.occurrence(id: String) = recurringOccurrenceById(id).executeAsOne().asOccurrence()
    private fun FinanceQueries.occurrences(id: String) = recurringForSeries(id).executeAsList().map(Recurring_occurrences::asOccurrence)

    internal fun FinanceQueries.persist(series: RecurringSeries, now: Instant) {
        val storedStatus = if (series.status == RecurringStatus.COMPLETED) RecurringStatus.INACTIVE else series.status
        if (recurringSeriesById(series.id).executeAsOneOrNull() == null) saveRecurringSeries(
            series.id, series.title, series.matchedRawName, series.type.name, series.mode.name, series.amount,
            series.variable.toSqlFlag(), series.minimum, series.maximum, series.walletId.toString(),
            series.destinationId?.toString(), series.categoryId?.toString(), series.schedule.cadence.name,
            series.schedule.dayOfMonth?.toLong(), series.schedule.dayOfWeek?.toLong(), series.schedule.weekend.name,
            series.nextNominal.dateEpoch(), series.nextDue.dateEpoch(), series.lastPaid?.dateEpoch(),
            series.endDate?.dateEpoch(), storedStatus.name, series.source.name, series.reminderDays.toLong(),
            series.notes, now.toEpochMilliseconds(), now.toEpochMilliseconds(),
        ) else updateRecurringSeries(
            series.title, series.matchedRawName, series.type.name, series.mode.name, series.amount,
            series.variable.toSqlFlag(), series.minimum, series.maximum, series.walletId.toString(),
            series.destinationId?.toString(), series.categoryId?.toString(), series.schedule.cadence.name,
            series.schedule.dayOfMonth?.toLong(), series.schedule.dayOfWeek?.toLong(), series.schedule.weekend.name,
            series.nextNominal.dateEpoch(), series.nextDue.dateEpoch(), series.lastPaid?.dateEpoch(),
            series.endDate?.dateEpoch(), storedStatus.name, series.source.name, series.reminderDays.toLong(),
            series.notes, now.toEpochMilliseconds(), series.id,
        )
        series.installment?.let {
            setInstallmentTerms(it.principal, it.tenor.toLong(), it.paid.toLong(), it.originTransactionId?.toString(), series.id)
        }
    }

    private fun FinanceQueries.persist(item: RecurringOccurrence) {
        val linked = item.transactionId?.toString()
        val resolved = item.resolvedAt?.toEpochMilliseconds()
        if (recurringOccurrenceById(item.id).executeAsOneOrNull() == null) {
            saveRecurringOccurrence(item.id, item.seriesId, item.date.dateEpoch(), item.expected, item.actual,
                item.status.name, linked, resolved, item.autoRecorded.toSqlFlag())
        } else {
            updateRecurringOccurrence(item.expected, item.actual, item.status.name, linked, resolved,
                item.autoRecorded.toSqlFlag(), item.id)
        }
    }

    private fun FinanceQueries.observedAmounts(
        series: RecurringSeries, past: List<RecurringOccurrence>, today: LocalDate, zone: TimeZone,
    ): List<Long> {
        val start = today.plus(DatePeriod(months = -6))
        val paid = past.filter {
            it.status == OccurrenceStatus.PAID && (it.resolvedAt?.toLocalDateTime(zone)?.date ?: it.date) >= start
        }.mapNotNull { it.actual }
        if (series.source != RecurringSource.AUTO_DETECTED) return paid
        val categories = categories().executeAsList().map { it.toDomain() }.associateBy(Category::id)
        val historical = filteredTransactions(TransactionFilter(period = DateRange(start, today).inTimeZone(zone)))
            .filter { entry ->
                RecurringPatternDetector.eligible(entry, categories, emptySet()) &&
                    RecurringPatternDetector.matchesRoute(series, entry.details) &&
                    RecurringPatternDetector.normalize(RecurringPatternDetector.name(entry).orEmpty()) == series.nameKey &&
                    RecurringPatternDetector.circularDistance(entry.details.transactionAt.toLocalDateTime(zone).date.day,
                        series.schedule.dayOfMonth ?: series.nextDue.day) <= 5
            }.map { it.details.amount }
        return paid + historical
    }

    private fun horizon(today: LocalDate) = today.plus(DatePeriod(days = 35))
}

internal fun coveringSeries(
    series: List<RecurringSeries>, occurrences: List<RecurringOccurrence>, entry: LedgerEntry, zone: TimeZone,
): RecurringSeries? {
    series.firstOrNull { it.installment?.originTransactionId == entry.id }?.let { return it }
    val matching = series.filter { it.installment == null && (it.status == RecurringStatus.ACTIVE || it.status == RecurringStatus.SUGGESTED) }
    val linked = occurrences.firstOrNull { it.transactionId == entry.id }
    if (linked != null) return matching.firstOrNull { it.id == linked.seriesId }
    val date = entry.details.transactionAt.toLocalDateTime(zone).date
    val name = RecurringPatternDetector.normalize(RecurringPatternDetector.name(entry).orEmpty())
    return matching.firstOrNull { plan ->
        RecurringPatternDetector.matchesRoute(plan, entry.details) &&
            (if (name.isNotBlank()) name == plan.nameKey
            else plan.categoryId != null && plan.categoryId == entry.details.categoryId && plan.amount == entry.details.amount) &&
            when {
                plan.schedule.dayOfMonth != null -> RecurringPatternDetector.circularDistance(plan.schedule.dayOfMonth, date.day) <= 5
                else -> occurrences.any { it.seriesId == plan.id && abs(it.date.daysUntil(date)) <= 5 } ||
                    abs(plan.nextDue.daysUntil(date)) <= 5
            }
    }
}

internal fun Recurring_series.asRecurring() = RecurringSeries(
    id, title, matched_raw_name, TransactionType.valueOf(type), amount_idr, wallet_id.toLong(), category_id?.toLong(),
    RecurringSchedule(RecurringCadence.valueOf(cadence), day_of_month?.toInt(), day_of_week?.toInt(), RecurringWeekend.valueOf(weekend_adjustment)),
    next_nominal_date_epoch.dateKey(), RecurringMode.valueOf(execution_mode), is_variable_amount != 0L,
    amount_min_idr, amount_max_idr, destination_wallet_id?.toLong(), last_paid_date_epoch?.dateKey(), end_date_epoch?.dateKey(),
    if (schedule_type == "INSTALLMENT" && paid_installments == total_installments) RecurringStatus.COMPLETED else RecurringStatus.valueOf(status),
    RecurringSource.valueOf(source), reminder_days_before.toInt(), notes,
    if (schedule_type == "INSTALLMENT") InstallmentProgress(
        requireNotNull(principal_amount_idr), requireNotNull(total_installments).toInt(), paid_installments.toInt(),
        origin_transaction_id?.toLong(),
    ) else null,
)

internal fun Recurring_occurrences.asOccurrence() = RecurringOccurrence(
    id, series_id, scheduled_date_epoch.dateKey(), expected_amount_idr, OccurrenceStatus.valueOf(status),
    actual_amount_idr, linked_transaction_id?.toLong(), resolved_at_epoch?.let(Instant::fromEpochMilliseconds), auto_recorded != 0L,
)

// A due date is a calendar day. UTC keys keep it stable when the device's time zone changes.
internal fun LocalDate.dateEpoch() = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
internal fun Long.dateKey() = Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date
