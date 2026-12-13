package app.financialgps.data

import app.financialgps.automation.merchantKey
import app.financialgps.data.sql.FinanceQueries
import app.financialgps.domain.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal enum class IntelligenceAction(val label: String) {
    NEW_TRANSACTION("New transaction"), DRAFTS("Draft Inbox"), BUDGETS("Budgets"), RECURRING("Recurring"),
}

internal data class IntelligenceLocalState(
    val preferences: IntelligencePreferences,
    val merchants: MerchantDirectory,
    val dismissed: Map<String, Long?>,
    val actions: List<IntelligenceAction>,
)

internal class IntelligenceRepository(private val store: FinanceStore) {
    fun preferences(): IntelligencePreferences = store.read { readIntelligencePreferences() }

    fun state(pending: Int): IntelligenceLocalState = store.read {
        val preferences = readIntelligencePreferences()
        val aliases = intelligenceAliases().executeAsList().groupBy { it.merchant_id }
        val merchants = intelligenceMerchants().executeAsList().map {
            MerchantIdentity(it.id, it.name, it.category_id, aliases[it.id].orEmpty().mapTo(mutableSetOf()) { row -> row.alias })
        }
        val usage = if (preferences.personalization) intelligenceActionUsage().executeAsList().associate { it.action to it.uses }
            else emptyMap()
        val actions = IntelligenceAction.entries.sortedWith(
            compareByDescending<IntelligenceAction> { it == IntelligenceAction.DRAFTS && pending > 0 }
                .thenByDescending { usage[it.name] ?: 0L }.thenBy { it.ordinal },
        )
        IntelligenceLocalState(preferences, MerchantDirectory(merchants), intelligenceDecisions().executeAsList().associate { it.fingerprint to it.observed_amount }, actions)
    }

    fun save(preferences: IntelligencePreferences) = store.write {
        saveIntelligencePreferences(preferences.anomaliesEnabled.toSqlFlag(), preferences.historyWeeks.toLong(),
            preferences.minimumIncrease, preferences.minimumPercent.toLong(), preferences.personalization.toSqlFlag(),
            preferences.briefingEnabled.toSqlFlag())
        if (!preferences.personalization) clearIntelligenceUsage()
    }

    fun dismiss(fingerprint: String, evidence: List<Long>, observedAmount: Long? = null) = store.write {
        saveIntelligenceDecision(fingerprint, evidence.distinct().sorted().joinToString(","), observedAmount)
    }

    fun recordAction(action: IntelligenceAction) = withDatabaseLock {
        if (!preferences().personalization) return@withDatabaseLock
        store.write {
            if (intelligenceActionUsage().executeAsList().any { it.action == action.name }) incrementIntelligenceUsage(action.name)
            else seedIntelligenceUsage(action.name)
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    fun split(name: String, alias: String, fromMerchant: String? = null) = store.write {
        val key = confirmedAliasKey(alias)
        val label = name.trim().also { require(it.isNotEmpty() && it.length <= 120) }
        if (fromMerchant != null) {
            require(intelligenceAliasMatches(key).executeAsList().any { it.id == fromMerchant })
            deleteIntelligenceAlias(key, fromMerchant)
        }
        val id = Uuid.random().toString()
        insertIntelligenceMerchant(id, label, null)
        insertIntelligenceAlias(key, id)
    }

    fun addAlias(id: String, alias: String) = store.write {
        require(intelligenceMerchants().executeAsList().any { it.id == id })
        insertIntelligenceAlias(confirmedAliasKey(alias), id)
    }

    fun merge(source: String, target: String) = store.write {
        require(source != target)
        val merchants = intelligenceMerchants().executeAsList().associateBy { it.id }
        val from = merchants.getValue(source)
        val into = merchants.getValue(target)
        intelligenceAliases().executeAsList().filter { it.merchant_id == source }
            .forEach { insertIntelligenceAlias(it.alias, target) }
        // A conflicting category must be chosen again from a confirmed entry.
        if (into.category_id != from.category_id) setIntelligenceMerchantCategory(null, target)
        deleteIntelligenceMerchant(source)
    }

    fun forget(id: String) = store.write { deleteIntelligenceMerchant(id) }

    fun confirmSubscription(candidate: SubscriptionCandidate, today: LocalDate, zone: TimeZone) = withDatabaseLock {
        val snapshot = store.intelligenceSnapshot(IntelligencePeriod(DateRange(today, today), today, zone))
        val state = state(snapshot.pendingStagingCount)
        val current = subscriptions(snapshot.ledger, snapshot.categories, state.merchants, today, zone,
            snapshot.recurringSeries.activeMerchantKeys(), snapshot.activeIntelligenceWallets()).singleOrNull {
                it == candidate && !it.isSuppressedBy(state.dismissed[it.fingerprint])
            } ?: error("This subscription changed. Review the current suggestion.")
        val schedule = if (current.cadence.weeks > 0)
            RecurringSchedule(current.cadence, dayOfWeek = current.lastDate.dayOfWeek.ordinal + 1)
        else RecurringSchedule(current.cadence, dayOfMonth = current.billingDay)
        var next = schedule.next(current.lastDate)
        while (next < today) next = schedule.next(next)
        val rawMerchant = snapshot.ledger.first { it.id == current.evidence.last() }.details.rawMerchant
        store.recurring.save(RecurringSeries("", current.merchant, rawMerchant, TransactionType.EXPENSE,
            current.amount.idr, current.wallet, current.category, schedule, next), zone)
    }

    fun lastBriefing(): LocalDate? = store.read { lastIntelligenceBriefing().executeAsOneOrNull()?.let(LocalDate::parse) }

    fun claimBriefing(date: LocalDate): Boolean = withDatabaseLock {
        if (!preferences().briefingEnabled || lastBriefing()?.let { it >= date } == true) return@withDatabaseLock false
        store.write { saveIntelligenceBriefing(date.toString()) }
        true
    }
}

private fun confirmedAliasKey(alias: String): String {
    require(alias.length <= 120)
    return requireNotNull(merchantKey(alias)?.takeIf(String::isNotBlank))
}

private fun FinanceQueries.readIntelligencePreferences(): IntelligencePreferences = intelligencePreferences().executeAsOneOrNull()?.let {
    IntelligencePreferences(it.anomalies_enabled != 0L, it.history_weeks.toInt(), it.minimum_increase,
        it.minimum_percent.toInt(), it.personalization != 0L, it.briefing_enabled != 0L)
} ?: IntelligencePreferences()

internal fun List<RecurringSeries>.activeMerchantKeys(): Set<String> = filter { it.status == RecurringStatus.ACTIVE }
    .mapNotNull { merchantKey(it.matchedRawName ?: it.title) }.toSet()

internal fun FinanceQueries.learnConfirmedAlias(details: TransactionDetails) {
    val key = merchantKey(details.rawMerchant) ?: return
    val category = details.categoryId ?: return
    val identity = intelligenceAliasMatches(key).executeAsList().singleOrNull() ?: return
    setIntelligenceMerchantCategory(category, identity.id)
}
