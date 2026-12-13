package app.financialgps.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

enum class BudgetType { REPEATED, ONE_TIME }
enum class CycleFrequency { DAILY, WEEKLY, MONTHLY, PAYDAY, CUSTOM }
enum class BudgetStatus { SAFE, WARNING, OVERSPENT }
enum class BudgetLifecycle { UPCOMING, ACTIVE, EXPIRED }
enum class OneTimeDuration { DAY, WEEK, MONTH, CUSTOM }

sealed interface BudgetSchedule {
    val start: LocalDate

    data class OneTime(val period: DateRange) : BudgetSchedule {
        override val start: LocalDate get() = period.start

        companion object {
            fun from(start: LocalDate, duration: OneTimeDuration, customDays: Int? = null): OneTime {
                val next = when (duration) {
                    OneTimeDuration.DAY -> start.plusDays(1)
                    OneTimeDuration.WEEK -> start.plusDays(7)
                    OneTimeDuration.MONTH -> start.plus(1, DateTimeUnit.MONTH)
                    OneTimeDuration.CUSTOM -> start.plusDays(requireNotNull(customDays).also { require(it >= 1) })
                }
                return OneTime(DateRange(start, next.plusDays(-1)))
            }
        }
    }

    data class Repeated(
        override val start: LocalDate,
        val frequency: CycleFrequency,
        val customDays: Int? = null,
        val paydayRule: PaydayRule? = null,
        val anchorDate: LocalDate = start,
    ) : BudgetSchedule {
        init {
            require(anchorDate <= start)
            require((frequency == CycleFrequency.CUSTOM) == (customDays != null))
            require(customDays == null || customDays >= 1)
            require((frequency == CycleFrequency.PAYDAY) == (paydayRule != null))
        }
    }
}

data class BudgetTerms(val baseLimit: Long, val rolloverEnabled: Boolean = false) {
    init { require(baseLimit > 0) }
}

data class BudgetRevision(val effectiveOn: LocalDate, val terms: BudgetTerms)

data class Budget(
    val categoryId: Long,
    val schedule: BudgetSchedule,
    val initialTerms: BudgetTerms,
    val revisions: List<BudgetRevision> = emptyList(),
) {
    init {
        if (schedule is BudgetSchedule.OneTime) require(!initialTerms.rolloverEnabled && revisions.isEmpty())
        require(revisions.zipWithNext().all { (a, b) -> a.effectiveOn < b.effectiveOn })
        require(revisions.all {
            it.effectiveOn > schedule.start && BudgetEngine.periodFor(schedule, it.effectiveOn).start == it.effectiveOn
        })
    }

    fun termsOn(date: LocalDate): BudgetTerms = revisions.lastOrNull { it.effectiveOn <= date }?.terms ?: initialTerms
}

data class BudgetProgress(
    val period: DateRange,
    val lifecycle: BudgetLifecycle,
    val baseLimit: Long,
    val rolloverAmount: Long,
    val effectiveLimit: Long,
    val spentAmount: Long,
    val remainingAmount: Long,
    val status: BudgetStatus,
)

object BudgetEngine {
    fun periodFor(schedule: BudgetSchedule, date: LocalDate): DateRange {
        if (schedule is BudgetSchedule.OneTime) return schedule.period
        check(schedule is BudgetSchedule.Repeated)
        val observed = maxOf(schedule.start, date)
        val period = when (schedule.frequency) {
            CycleFrequency.DAILY -> DateRange(observed, observed)
            CycleFrequency.WEEKLY -> fixedPeriod(schedule.anchorDate, observed, 7)
            CycleFrequency.CUSTOM -> fixedPeriod(schedule.anchorDate, observed, requireNotNull(schedule.customDays))
            CycleFrequency.MONTHLY -> {
                val start = observed.firstOfMonth()
                DateRange(start, start.plus(1, DateTimeUnit.MONTH).plusDays(-1))
            }
            CycleFrequency.PAYDAY -> PaydayCycleEngine.cycleFor(observed, requireNotNull(schedule.paydayRule))
        }
        return DateRange(maxOf(schedule.start, period.start), period.endInclusive)
    }

    fun calculate(budget: Budget, date: LocalDate, zone: TimeZone, ledger: Iterable<LedgerEntry>): BudgetProgress {
        val target = periodFor(budget.schedule, date)
        val lifecycle = when {
            date < budget.schedule.start -> BudgetLifecycle.UPCOMING
            date > target.endInclusive -> BudgetLifecycle.EXPIRED
            else -> BudgetLifecycle.ACTIVE
        }
        val targetTerms = budget.termsOn(target.start)
        if (lifecycle == BudgetLifecycle.UPCOMING) return progress(target, lifecycle, targetTerms, 0, 0)

        var period = periodFor(budget.schedule, spendingStart(budget, target.start))
        val observationRange = DateRange(period.start, target.endInclusive).inTimeZone(zone)
        val spendingByPeriod = mutableMapOf<LocalDate, Long>()
        for (entry in ledger) {
            val transaction = entry.details
            if (entry.countsAsDebtMovement || entry.excludedFromCategoryBudgets || transaction.excludeFromBudget || transaction.type != TransactionType.EXPENSE || transaction.categoryId != budget.categoryId ||
                transaction.transactionAt !in observationRange
            ) continue
            val localDate = transaction.transactionAt.toLocalDateTime(zone).date
            val periodStart = periodFor(budget.schedule, localDate).start
            spendingByPeriod[periodStart] = addIdr(spendingByPeriod[periodStart] ?: 0, transaction.amount)
        }

        var previousSurplus = 0L
        while (period.start < target.start) {
            val terms = budget.termsOn(period.start)
            val carry = if (terms.rolloverEnabled) previousSurplus else 0L
            val effective = addIdr(terms.baseLimit, carry)
            previousSurplus = subtractIdr(effective, spendingByPeriod[period.start] ?: 0L).coerceAtLeast(0L)
            period = periodFor(budget.schedule, period.endInclusive.plusDays(1))
        }
        val carry = if (targetTerms.rolloverEnabled) previousSurplus else 0L
        return progress(target, lifecycle, targetTerms, carry, spendingByPeriod[target.start] ?: 0L)
    }

    internal fun spendingStart(budget: Budget, periodStart: LocalDate): LocalDate {
        // Only look back as far as the most recent change that turned off rollover. A
        // disabled period can still contribute its own unspent base to a later enabled period.
        val lastDisabledStart = budget.revisions.lastOrNull {
            it.effectiveOn <= periodStart && !it.terms.rolloverEnabled
        }?.effectiveOn
        return when {
            !budget.termsOn(periodStart).rolloverEnabled -> periodStart
            lastDisabledStart != null -> lastDisabledStart
            else -> budget.schedule.start
        }
    }

    fun applyEdit(budget: Budget, terms: BudgetTerms, date: LocalDate): Budget {
        if (budget.schedule is BudgetSchedule.OneTime || date < budget.schedule.start) {
            return budget.copy(initialTerms = terms)
        }
        val nextStart = periodFor(budget.schedule, date).endInclusive.plusDays(1)
        val revisions = budget.revisions.filter { it.effectiveOn < nextStart }
        return budget.copy(revisions = revisions + BudgetRevision(nextStart, terms))
    }

    internal fun setCurrentTerms(budget: Budget, terms: BudgetTerms, date: LocalDate): Budget {
        val period = periodFor(budget.schedule, date)
        require(date <= period.endInclusive) { "This budget has ended" }
        if (budget.termsOn(period.start) == terms) return budget
        if (period.start == budget.schedule.start) return budget.copy(initialTerms = terms)
        val revisions = budget.revisions.filterNot { it.effectiveOn == period.start }
        return budget.copy(revisions = (revisions + BudgetRevision(period.start, terms)).sortedBy { it.effectiveOn })
    }

    internal fun copyPreviousCycleTerms(budget: Budget, cycle: DateRange, date: LocalDate): Budget {
        val previousEnd = cycle.start.plusDays(-1)
        if (budget.schedule !is BudgetSchedule.Repeated || budget.schedule.start > previousEnd) return budget
        return setCurrentTerms(budget, budget.termsOn(previousEnd), date)
    }

    internal fun updatePaydayRule(budget: Budget, rule: PaydayRule, asOf: LocalDate): Budget {
        val previous = budget.schedule as? BudgetSchedule.Repeated ?: return budget
        if (previous.frequency != CycleFrequency.PAYDAY || previous.paydayRule == rule) return budget
        val schedule = previous.copy(paydayRule = rule)
        var initialTerms = budget.initialTerms
        val revisions = mutableMapOf<LocalDate, BudgetTerms>()
        var nextCycle = periodFor(schedule, asOf).endInclusive.plusDays(1)

        for (revision in budget.revisions) {
            val effectiveOn = if (revision.effectiveOn <= asOf) {
                periodFor(schedule, revision.effectiveOn).start
            } else {
                // A queued edit remains queued even when the new payday is later this month.
                nextCycle.also { nextCycle = periodFor(schedule, it).endInclusive.plusDays(1) }
            }
            if (effectiveOn == schedule.start) initialTerms = revision.terms
            else revisions[effectiveOn] = revision.terms
        }
        return budget.copy(
            schedule = schedule, initialTerms = initialTerms,
            revisions = revisions.map { (date, terms) -> BudgetRevision(date, terms) },
        )
    }

    private fun fixedPeriod(anchor: LocalDate, date: LocalDate, length: Int): DateRange {
        val elapsed = anchor.daysUntil(date)
        val start = date.plusDays(-(elapsed % length))
        return DateRange(start, start.plusDays(length - 1))
    }

    private fun progress(
        period: DateRange,
        lifecycle: BudgetLifecycle,
        terms: BudgetTerms,
        rollover: Long,
        spent: Long,
    ): BudgetProgress {
        val limit = addIdr(terms.baseLimit, rollover)
        val status = when {
            spent > limit -> BudgetStatus.OVERSPENT
            spent >= limit - limit / 5 -> BudgetStatus.WARNING
            else -> BudgetStatus.SAFE
        }
        return BudgetProgress(period, lifecycle, terms.baseLimit, rollover, limit, spent, subtractIdr(limit, spent), status)
    }
}
