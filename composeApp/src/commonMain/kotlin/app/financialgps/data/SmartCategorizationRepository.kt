package app.financialgps.data

import app.financialgps.data.sql.FinanceQueries
import app.financialgps.data.sql.Learned_category_rules
import app.financialgps.data.sql.User_category_rules
import app.financialgps.domain.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal data class CategorizationRules(
    val userRules: List<UserCategoryRule> = emptyList(),
    val learnedRules: List<LearnedCategoryRule> = emptyList(),
    val suppressed: Set<String> = emptySet(),
)

internal enum class RuleApplyScope { UNCATEGORIZED, ALL }

internal data class HistoricalRuleMatch(
    val transaction: LedgerEntry,
    val uncategorized: Boolean,
    val result: RuleOutcome,
) {
    val differentCategory get() = transaction.details.categoryId != result.categoryId
    fun eligible(scope: RuleApplyScope) =
        result.applyTo(transaction.details) != transaction.details && (scope == RuleApplyScope.ALL || uncategorized)
}

internal fun historicalRuleMatches(
    draft: CategoryRuleDraft, entries: List<LedgerEntry>, categories: Map<Long, Category>,
    zone: TimeZone, budgets: List<AddedBudget> = emptyList(), uncategorized: (Long?) -> Boolean,
): List<HistoricalRuleMatch> = entries.mapNotNull { entry ->
    val details = entry.details
    val input = details.categorizationInput()
    if (!draft.matchesRule(input, zone, categories)) return@mapNotNull null
    val date = details.transactionAt.toLocalDateTime(zone).date
    val result = draft.applyActions(input, details.ruleOutcome(), categories, canAssignBudget = { id ->
        budgets.any { it.id == id && it.includes(date) }
    }) ?: return@mapNotNull null
    HistoricalRuleMatch(entry, details.type != TransactionType.TRANSFER && uncategorized(details.categoryId), result)
}

private fun TransactionDetails.ruleOutcome() = RuleOutcome(title, note, categoryId, excludeFromBudget, addedBudgetId = addedBudgetId)

internal data class ForgottenCategoryRule(val rule: LearnedCategoryRule, val suppressedAt: Long)

@OptIn(ExperimentalUuidApi::class)
internal class SmartCategorizationRepository(private val store: FinanceStore, private val clock: Clock) {
    fun saveRule(draft: CategoryRuleDraft, id: String? = null): String = store.write { persistRule(draft, id) }

    fun preview(draft: CategoryRuleDraft): List<HistoricalRuleMatch> = store.read { historicalMatches(draft) }

    fun previewCounts(rules: List<UserCategoryRule>): Map<String, Int> =
        if (rules.isEmpty()) emptyMap() else store.read { rules.associate { it.id to historicalMatches(it.draft).size } }

    fun saveAndApply(draft: CategoryRuleDraft, id: String?, scope: RuleApplyScope): Int = store.write {
        applyStoredRule(persistRule(draft, id), scope)
    }

    fun applyRuleRetroactively(ruleId: String, scope: RuleApplyScope): Int = store.write {
        applyStoredRule(ruleId, scope)
    }

    private fun FinanceQueries.applyStoredRule(id: String, scope: RuleApplyScope): Int {
        val draft = requireNotNull(userCategoryRule(id).executeAsOneOrNull()).toDomain().draft
        val matches = historicalMatches(draft).filter { it.eligible(scope) }
        val now = clock.now().toEpochMilliseconds()
        for (match in matches) {
            val result = match.result
            updateRuleTransaction(result.categoryId, result.title, result.note, result.excludeFromBudget.toSqlFlag(),
                result.addedBudgetId, now, match.transaction.id)
            if (match.differentCategory) clearCategoryReview(match.transaction.id)
        }
        return matches.size
    }

    fun countSimilar(details: TransactionDetails, exceptId: Long): Int = store.read {
        val key = SmartCategorizationEngine.keyword(details.categorizationInput()) ?: return@read 0
        learningTransactionCandidates().executeAsList().count { row ->
            row.id != exceptId && row.type == details.type.name &&
                SmartCategorizationEngine.keyword(row.toDomain().details.categorizationInput()) == key
        }
    }

    fun applyToNewTransaction(
        queries: FinanceQueries, details: TransactionDetails, zone: TimeZone, allowCategory: Boolean,
    ): TransactionDetails = with(queries) {
        if (!store.featureFlags.isEnabled(FeatureFlag.AUTO_CATEGORIZE)) return@with details
        val rules = enabledCategoryRules().executeAsList().map(User_category_rules::toDomain)
        if (rules.isEmpty()) return@with details
        val date = details.transactionAt.toLocalDateTime(zone).date
        val budgets = if (details.addedBudgetId == null) activeAddedBudgets().filter { it.includes(date) } else emptyList()
        SmartCategorizationEngine.applyRules(details.categorizationInput(), details.ruleOutcome(),
            ruleCategories(), rules, zone, allowCategory, canAssignBudget = { id -> budgets.any { it.id == id } }).applyTo(details)
    }

    fun moveRule(id: String, offset: Int) = store.write {
        val rules = allUserCategoryRules().executeAsList().map(User_category_rules::toDomain)
            .sortedWith(SmartCategorizationEngine.userOrder).toMutableList()
        val from = rules.indexOfFirst { it.id == id }
        if (from < 0) return@write
        val to = (from + offset).coerceIn(rules.indices)
        if (from == to) return@write
        rules.add(to, rules.removeAt(from))
        val now = clock.now().toEpochMilliseconds()
        rules.forEachIndexed { index, rule -> prioritizeUserCategoryRule(index.toLong(), now, rule.id) }
    }

    private fun FinanceQueries.ruleCategories() = categories().executeAsList().map { it.toDomain() }.associateBy(Category::id)

    private fun FinanceQueries.historicalMatches(draft: CategoryRuleDraft): List<HistoricalRuleMatch> {
        val categories = ruleCategories()
        val fallback = categories.values.filter {
            it.name.equals("Others", true) || it.name.equals("Other Income", true) || it.name.equals("Uncategorized", true)
        }.mapTo(mutableSetOf(), Category::id)
        return historicalRuleMatches(draft, ruleTransactionCandidates().executeAsList().map { it.toDomain() },
            categories, TimeZone.currentSystemDefault(), activeAddedBudgets()) { it == null || it in fallback }
    }

    private fun FinanceQueries.persistRule(input: CategoryRuleDraft, id: String?): String {
        val categories = ruleCategories()
        val draft = input.withScheduleSafeguard(categories)
        val actions = draft.actionsForRule()
        val target = actions.filterIsInstance<RuleAction.SetCategory>().firstOrNull()?.categoryId
        require(actions.isNotEmpty() && actions.all { action ->
            when (action) {
                is RuleAction.SetCategory -> categories[action.categoryId]?.isSystem == false
                is RuleAction.RenameTitle -> action.newTitle.isNotBlank()
                is RuleAction.SetOrAppendNote -> action.text.isNotBlank()
                is RuleAction.ExcludeFromBudget -> true
                is RuleAction.AssignToBudget -> activeAddedBudgets().any { it.id == action.budgetId }
            }
        }) { "Choose valid rule actions" }
        val keyword = draft.keyword.trim()
        val normalized = SmartCategorizationEngine.normalizeKeyword(keyword)
        val group = draft.conditions
        if (group == null) {
            require(normalized.any(Char::isLetter)) { "Enter a keyword with letters" }
            require(draft.minAmount == null || draft.minAmount >= 0)
            require(draft.maxAmount == null || draft.maxAmount >= (draft.minAmount ?: 0))
            require(draft.walletId == null || account(draft.walletId).executeAsOneOrNull() != null)
        } else {
            require(group.conditions.isNotEmpty() && group.conditions.all { condition ->
                when (condition) {
                    is RuleCondition.TextCondition -> condition.value.isNotBlank() &&
                        (condition.operator != TextOperator.REGEX || runCatching { Regex(condition.value.trim()) }.isSuccess)
                    is RuleCondition.WalletCondition -> condition.walletIds.isNotEmpty() &&
                        condition.walletIds.all { account(it).executeAsOneOrNull() != null }
                    is RuleCondition.AmountCondition -> condition.amountIdr >= 0 &&
                        (condition.operator != AmountOperator.BETWEEN || condition.maxAmountIdr?.let { it >= condition.amountIdr } == true)
                    is RuleCondition.TransactionTypeCondition -> condition.types.isNotEmpty()
                    is RuleCondition.ScheduleCondition -> condition.daysOfWeek.all { it in 1..7 } &&
                        listOfNotNull(condition.startMinuteOfDay, condition.endMinuteOfDay).all { it in 0..1439 }
                }
            }) { "Choose valid rule conditions" }
        }
        val now = clock.now().toEpochMilliseconds()
        val ruleId = id ?: Uuid.random().toString()
        // Older clients read the legacy columns. A protected category keeps older clients from applying advanced rules.
        val legacyTarget = (if (group == null) target else null) ?: INITIAL_BALANCE_CATEGORY
        val legacyKeyword = if (group == null) keyword else "advanced-rule-$ruleId"
        val legacyKey = if (group == null) normalized else legacyKeyword
        val conditions = group?.let { ruleJson.encodeToString(it) }
        val jsonActions = draft.actions?.let { ruleJson.encodeToString(it) }
        val name = draft.ruleName?.trim()?.takeIf(String::isNotBlank)
        val stop = draft.stopProcessing.toSqlFlag()
        if (id == null) {
            insertUserCategoryRule(ruleId, legacyKeyword, legacyKey, draft.matchType.name, legacyTarget.toString(),
                draft.walletId?.toString(), draft.minAmount, draft.maxAmount, draft.enabled.toSqlFlag(), now, now,
                name, conditions, jsonActions, stop)
        } else {
            require(userCategoryRule(id).executeAsOneOrNull() != null) { "This rule no longer exists" }
            updateUserCategoryRule(legacyKeyword, legacyKey, draft.matchType.name, legacyTarget.toString(),
                draft.walletId?.toString(), draft.minAmount, draft.maxAmount, draft.enabled.toSqlFlag(), now,
                name, conditions, jsonActions, stop, id)
        }
        return ruleId
    }

    fun setEnabled(id: String, enabled: Boolean) = store.write {
        toggleUserCategoryRule(enabled.toSqlFlag(), clock.now().toEpochMilliseconds(), id)
    }

    fun deleteRule(id: String) = store.write { deleteUserCategoryRule(id) }

    fun forget(normalizedKeyword: String): ForgottenCategoryRule? = store.write {
        val row = learnedCategoryRule(normalizedKeyword).executeAsOneOrNull()?.toDomain() ?: return@write null
        val at = clock.now().toEpochMilliseconds()
        deleteLearnedCategoryRule(normalizedKeyword)
        deleteLearnedCandidates(normalizedKeyword)
        suppressKeyword(normalizedKeyword, at)
        ForgottenCategoryRule(row, at)
    }

    fun undoForget(forgotten: ForgottenCategoryRule) = store.write {
        val rule = forgotten.rule
        if (suppressedAt(rule.normalizedKeyword).executeAsOneOrNull() != forgotten.suppressedAt) return@write
        unsuppressKeyword(rule.normalizedKeyword, forgotten.suppressedAt)
        if (category(rule.categoryId).executeAsOneOrNull()?.is_system == 0L) save(rule)
    }

    /** Runs on the caller's connection, in the same transaction as the ledger and wallet updates. */
    fun recordTransactionConfirmation(queries: FinanceQueries, details: TransactionDetails, now: Instant,
        isManualOverride: Boolean = false,
    ) = with(queries) {
        if (!store.featureFlags.isEnabled(FeatureFlag.AUTO_CATEGORIZE) || details.type == TransactionType.TRANSFER) return@with
        val categoryId = details.categoryId ?: return@with
        if (category(categoryId).executeAsOneOrNull()?.is_system != 0L) return@with
        val input = details.categorizationInput()
        val keyword = learningKeyword(input) { key ->
            allSuppressedKeywords().executeAsList().any { SmartCategorizationEngine.normalizeKeyword(it) == key }
        } ?: return@with

        val previous = learnedCategoryRule(keyword).executeAsOneOrNull()?.toDomain()
            ?: allLearnedCategoryRules().executeAsList().firstOrNull {
                SmartCategorizationEngine.normalizeKeyword(it.normalized_keyword) == keyword
            }?.toDomain()
        if (!isManualOverride && previous?.categoryId != categoryId) {
            val rules = enabledCategoryRules().executeAsList().map(User_category_rules::toDomain)
            val outcome = SmartCategorizationEngine.applyRules(input, details.ruleOutcome(), ruleCategories(), rules)
            if (outcome.categoryApplied && outcome.categoryId == categoryId) return@with
        }

        val merchant = input.rawMerchant?.trim()?.takeIf { it.isNotEmpty() }
        val source = if (merchant != null) LearnedRuleSource.OCR else LearnedRuleSource.MANUAL
        val at = now.toEpochMilliseconds()
        val storedCategory = categoryId.toString()
        val sameCategory = previous?.categoryId == categoryId
        val hits = confirmationCount(source, previous?.takeIf { sameCategory }?.matchCount) {
            learnedCandidateHits(keyword, storedCategory).executeAsOneOrNull() ?: 0L
        }
        if (!isManualOverride && source == LearnedRuleSource.MANUAL && hits < 2L) {
            saveLearnedCandidate(keyword, storedCategory, hits, at)
        } else {
            val retainedSource = if (sameCategory && previous?.source == LearnedRuleSource.OCR) previous.source else source
            val display = merchant ?: previous?.keyword?.takeIf { retainedSource == LearnedRuleSource.OCR }
                ?: input.title?.trim()?.takeIf(String::isNotBlank) ?: input.note.orEmpty().trim()
            if (previous != null && previous.normalizedKeyword != keyword) deleteLearnedCategoryRule(previous.normalizedKeyword)
            save(LearnedCategoryRule(previous?.id ?: Uuid.random().toString(), display, keyword, categoryId, retainedSource, hits, at))
            deleteLearnedCandidates(keyword)
        }
    }

    fun backfillLearnedRulesFromHistory(): Int = store.write {
        val known = allLearnedCategoryRules().executeAsList().map { it.toDomain() }
            .groupBy { SmartCategorizationEngine.normalizeKeyword(it.normalizedKeyword) }
        val blocked = allSuppressedKeywords().executeAsList().mapTo(mutableSetOf(), SmartCategorizationEngine::normalizeKeyword)
        val userRules = enabledCategoryRules().executeAsList().map { it.toDomain().draft }
        val categories = ruleCategories()
        val zone = TimeZone.currentSystemDefault()
        val grouped = learningTransactionCandidates().executeAsList().mapNotNull { row ->
            val details = row.toDomain().details
            val input = details.categorizationInput()
            val key = learningKeyword(input, blocked::contains) ?: return@mapNotNull null
            if (userRules.any { it.matchesRule(input, zone, categories) }) return@mapNotNull null
            key to details
        }.groupBy({ it.first }, { it.second })
        var surfaced = 0
        for ((key, ledger) in grouped) {
            val groups = ledger.groupBy { it.categoryId }
                .values.filter { rows -> rows.size >= 2 || rows.any { !it.rawMerchant.isNullOrBlank() } }
                .sortedWith(compareByDescending<List<TransactionDetails>> { it.size }
                    .thenByDescending { it.first().transactionAt }.thenBy { it.first().categoryId })
            val previous = known[key]?.maxByOrNull { it.lastMatchedAt }
            // A later explicit correction takes precedence over the historical majority.
            val matches = if (previous == null) groups.firstOrNull()
                else groups.firstOrNull { it.first().categoryId == previous.categoryId }
            if (matches == null) continue
            val receipt = matches.firstNotNullOfOrNull { it.rawMerchant?.takeIf(String::isNotBlank) }
            val recent = matches.first()
            val display = receipt ?: recent.title?.takeIf(String::isNotBlank) ?: recent.note.orEmpty()
            known[key]?.filter { it.normalizedKeyword != key }?.forEach { deleteLearnedCategoryRule(it.normalizedKeyword) }
            save(LearnedCategoryRule(previous?.id ?: Uuid.random().toString(), display.trim(), key, checkNotNull(recent.categoryId),
                if (receipt != null || previous?.source == LearnedRuleSource.OCR) LearnedRuleSource.OCR else LearnedRuleSource.MANUAL,
                maxOf(previous?.matchCount ?: 0, matches.size.toLong()),
                maxOf(previous?.lastMatchedAt ?: Long.MIN_VALUE, recent.transactionAt.toEpochMilliseconds())))
            deleteLearnedCandidates(key)
            if (previous == null) surfaced++
        }
        surfaced
    }

}

internal fun TransactionDetails.categorizationInput() =
    CategorizationInput(type, rawMerchant, note, accountId, amount, title,
        toWalletId = toAccountId, transactionAt = transactionAt)

internal inline fun learningKeyword(input: CategorizationInput, isSuppressed: (String) -> Boolean): String? =
    SmartCategorizationEngine.keyword(input)?.takeUnless(isSuppressed)

internal inline fun confirmationCount(source: LearnedRuleSource, current: Long?, candidate: () -> Long): Long {
    val count = current ?: if (source == LearnedRuleSource.OCR) 0L else candidate()
    return if (count == Long.MAX_VALUE) count else count + 1L
}

internal fun FinanceQueries.categorizationRules() = CategorizationRules(
    allUserCategoryRules().executeAsList().map(User_category_rules::toDomain),
    allLearnedCategoryRules().executeAsList().map(Learned_category_rules::toDomain),
    allSuppressedKeywords().executeAsList().toSet(),
)

private fun User_category_rules.toDomain(): UserCategoryRule {
    val group = conditions_json?.let {
        runCatching { ruleJson.decodeFromString<RuleConditionGroup>(it) }
            .getOrDefault(RuleConditionGroup(MatchMode.ALL, emptyList()))
    }
    val actions = actions_json?.let {
        runCatching { ruleJson.decodeFromString<List<RuleAction>>(it) }.getOrDefault(emptyList())
    }
    val target = if (group == null) category_id.toLong()
        else actions?.filterIsInstance<RuleAction.SetCategory>()?.firstOrNull()?.categoryId ?: 0L
    val draft = CategoryRuleDraft(if (group == null) keyword else "", target, RuleMatchType.valueOf(match_type),
        wallet_id?.toLong(), min_amount, max_amount, is_enabled != 0L, rule_name, group, actions, stop_processing != 0L)
    return UserCategoryRule(id, draft, normalized_keyword, updated_at, priority)
}

private fun Learned_category_rules.toDomain() = LearnedCategoryRule(
    id, keyword, normalized_keyword, category_id.toLong(), LearnedRuleSource.valueOf(source_type),
    match_count, last_matched_at,
)

private fun FinanceQueries.save(rule: LearnedCategoryRule) = saveLearnedCategoryRule(
    rule.id, rule.keyword, rule.normalizedKeyword, rule.categoryId.toString(),
    rule.source.name, rule.matchCount, rule.lastMatchedAt,
)
