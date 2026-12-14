package app.financialgps.data

import app.financialgps.data.sql.Accounts
import app.financialgps.data.sql.Categories
import app.financialgps.data.sql.Debt_records
import app.financialgps.domain.*

internal data class IntelligenceOverview(
    val summary: IntelligenceSummary,
    val briefing: FinancialBriefing,
    val local: IntelligenceLocalState,
    val anomalies: List<SpendingAnomaly>,
    val subscriptions: List<SubscriptionCandidate>,
    val evidence: Map<Long, LedgerEntry>,
)

/** Read-only projection. Durable settings and user decisions belong to the local repository. */
internal class IntelligenceService(private val store: FinanceStore) {
    private data class Cached(val revision: Long, val period: IntelligencePeriod, val summary: IntelligenceSummary)
    private var cached: Cached? = null

    fun analyze(period: IntelligencePeriod): IntelligenceSummary {
        val existing = withDatabaseLock { cached?.takeIf { it.revision == store.revision.value && it.period == period } }
        if (existing != null) return existing.summary
        val (revision, snapshot) = withDatabaseLock { store.revision.value to store.intelligenceSnapshot(period) }
        return summarize(revision, snapshot, period)
    }

    fun overview(period: IntelligencePeriod, includeTimeline: Boolean = true,
        includeAnomalies: Boolean = true, includeSubscriptions: Boolean = true,
    ): IntelligenceOverview {
        val (revision, snapshot, local) = withDatabaseLock {
            val snapshot = store.intelligenceSnapshot(period)
            Triple(store.revision.value, snapshot, store.intelligenceLocal.state(snapshot.pendingStagingCount))
        }
        val recurring = snapshot.recurringSeries.activeMerchantKeys()
        val briefing = if (includeTimeline) financialTimeline(snapshot, period)
            else FinancialBriefing(emptyList(), snapshot.pendingStagingCount, emptyList())
        val anomalies = if (includeAnomalies) spendingAnomalies(snapshot.ledger, snapshot.categories, local.merchants,
            period.asOf, period.zone, local.preferences, recurring).filterNot { it.fingerprint in local.dismissed } else emptyList()
        val candidates = if (includeSubscriptions) subscriptions(snapshot.ledger, snapshot.categories, local.merchants,
                period.asOf, period.zone, recurring, snapshot.activeIntelligenceWallets())
                .filterNot { it.isSuppressedBy(local.dismissed[it.fingerprint]) } else emptyList()
        return IntelligenceOverview(summarize(revision, snapshot, period), briefing, local, anomalies, candidates,
            snapshot.ledger.associateBy(LedgerEntry::id))
    }

    private fun summarize(revision: Long, snapshot: FinanceSnapshot, period: IntelligencePeriod): IntelligenceSummary {
        withDatabaseLock { cached?.takeIf { it.revision == revision && it.period == period } }?.let { return it.summary }
        val result = intelligenceSummary(snapshot, period)
        withDatabaseLock {
            if (store.revision.value == revision) cached = Cached(revision, period, result)
        }
        return result
    }
}

internal fun FinanceSnapshot.activeIntelligenceWallets() =
    accounts.filterNot(Account::isArchived).mapTo(mutableSetOf(), Account::id)

internal fun FinanceStore.intelligenceSnapshot(period: IntelligencePeriod): FinanceSnapshot = read {
    val (dates, asOf, zone) = period
    val budgets = budgets().executeAsList().map(::loadBudget).filter {
        val schedule = it.budget.schedule
        asOf >= schedule.start && asOf in BudgetEngine.periodFor(schedule, asOf)
    }
    val added = activeAddedBudgets().filter { it.includes(asOf) }
    val budgetStart = budgets.minOfOrNull {
        BudgetEngine.spendingStart(it.budget, BudgetEngine.periodFor(it.budget.schedule, asOf).start)
    } ?: asOf
    val start = minOf(dates.start, asOf.plusDays(-365), budgetStart, added.mapNotNull { it.draft.start }.minOrNull() ?: asOf)
    val ledgerRange = DateRange(start, asOf).inTimeZone(zone)
    val history = dates.inTimeZone(zone)
    val assetBook = readAssetBook(featureFlags.flagsState.value)
    val ledger = ledgerEntries(intelligenceTransactions(ledgerRange.start.databaseBoundary(),
        ledgerRange.endExclusive.databaseBoundary()).executeAsList(), assetBook.events)
    val olderBudgetIds = added.filter { it.draft.start == null }.map { it.id }
    val older = if (olderBudgetIds.isEmpty()) emptyList() else
        intelligenceOlderAddedExpenses(olderBudgetIds, ledgerRange.start.databaseBoundary()).executeAsList().map { it.toDomain() }
    FinanceSnapshot(
        accounts = accounts().executeAsList().map(Accounts::toDomain),
        categories = categories().executeAsList().map(Categories::toDomain),
        ledger = ledger + older,
        budgets = budgets,
        templates = emptyList(),
        debts = allDebts().executeAsList().map(Debt_records::toDomain),
        assetBook = assetBook,
        recurringSeries = recurringSeries().executeAsList().map { it.asRecurring() },
        recurringOccurrences = intelligenceOccurrences(asOf.plusDays(30).dateEpoch(), history.start.databaseBoundary(),
            history.endExclusive.databaseBoundary(), dates.start.dateEpoch(), dates.endInclusive.dateEpoch())
            .executeAsList().map { it.asOccurrence() },
        transactionIdentities = intelligenceIdentities(history.start.databaseBoundary(), history.endExclusive.databaseBoundary())
            .executeAsList().associate { it.transaction_id to it.uuid },
        addedBudgets = added,
        pendingStagingCount = pendingStagingCount().executeAsOne().toInt(),
    )
}
