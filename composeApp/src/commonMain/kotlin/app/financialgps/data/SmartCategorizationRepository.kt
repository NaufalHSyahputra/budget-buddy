package app.financialgps.data

import app.financialgps.data.sql.FinanceQueries
import app.financialgps.data.sql.Learned_category_rules
import app.financialgps.data.sql.User_category_rules
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.CategorizationInput
import app.financialgps.domain.CategoryRuleDraft
import app.financialgps.domain.LearnedCategoryRule
import app.financialgps.domain.LearnedRuleSource
import app.financialgps.domain.RuleMatchType
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.domain.UserCategoryRule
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

internal data class HistoricalRuleMatch(val transaction: LedgerEntry, val uncategorized: Boolean, val differentCategory: Boolean) {
    fun eligible(scope: RuleApplyScope) = differentCategory && (scope == RuleApplyScope.ALL || uncategorized)
}

internal fun historicalRuleMatches(
    draft: CategoryRuleDraft,
    entries: List<LedgerEntry>,
    uncategorized: (Long?) -> Boolean,
): List<HistoricalRuleMatch> {
    val pattern = SmartCategorizationEngine.normalizeKeyword(draft.keyword)
    return entries.mapNotNull { entry ->
        val key = SmartCategorizationEngine.keyword(entry.details.categorizationInput()) ?: return@mapNotNull null
        HistoricalRuleMatch(entry, uncategorized(entry.details.categoryId), entry.details.categoryId != draft.categoryId)
            .takeIf { draft.matchType.matches(key, pattern) }
    }
}

internal data class ForgottenCategoryRule(val rule: LearnedCategoryRule, val suppressedAt: Long)

@OptIn(ExperimentalUuidApi::class)
internal class SmartCategorizationRepository(private val store: FinanceStore, private val clock: Clock) {
    fun saveRule(draft: CategoryRuleDraft, id: String? = null): String = store.write { persistRule(draft, id) }

    fun preview(draft: CategoryRuleDraft): List<HistoricalRuleMatch> = store.read { historicalMatches(draft) }

    fun previewCounts(rules: List<UserCategoryRule>): Map<String, Int> =
        if (rules.isEmpty()) emptyMap() else store.read { rules.associate { it.id to historicalMatches(it.draft).size } }

    fun saveAndApply(draft: CategoryRuleDraft, id: String?, scope: RuleApplyScope): Int = store.write {
        persistRule(draft, id)
        val matches = historicalMatches(draft).filter { it.eligible(scope) }
        val now = clock.now().toEpochMilliseconds()
        matches.forEach {
            setTransactionCategory(draft.categoryId, now, it.transaction.id)
            clearCategoryReview(it.transaction.id)
        }
        matches.size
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

    private fun FinanceQueries.historicalMatches(draft: CategoryRuleDraft): List<HistoricalRuleMatch> {
        if (SmartCategorizationEngine.normalizeKeyword(draft.keyword).isBlank()) return emptyList()
        val target = category(draft.categoryId).executeAsOneOrNull()?.takeIf { it.is_system == 0L } ?: return emptyList()
        val fallback = visibleCategories(target.type).executeAsList()
            .filter { it.name.equals("Others", true) || it.name.equals("Other Income", true) || it.name.equals("Uncategorized", true) }
            .mapTo(mutableSetOf()) { it.id }
        val candidates = ruleTransactionCandidates(target.type, draft.walletId, draft.minAmount, draft.maxAmount).executeAsList()
        return historicalRuleMatches(draft, candidates.map { it.toDomain() }) { it == null || it in fallback }
    }

    private fun FinanceQueries.persistRule(draft: CategoryRuleDraft, id: String?): String {
        val keyword = draft.keyword.trim()
        val normalized = SmartCategorizationEngine.normalizeKeyword(keyword)
        require(normalized.any(Char::isLetter)) { "Enter a keyword with letters" }
        require(draft.minAmount == null || draft.minAmount >= 0)
        require(draft.maxAmount == null || draft.maxAmount >= (draft.minAmount ?: 0))
        require(category(draft.categoryId).executeAsOneOrNull()?.let { it.is_system == 0L } == true) {
            "Choose an expense or income category"
        }
        require(draft.walletId == null || account(draft.walletId).executeAsOneOrNull() != null) {
            "Choose an existing wallet"
        }
        val now = clock.now().toEpochMilliseconds()
        val ruleId = id ?: Uuid.random().toString()
        if (id == null) {
            insertUserCategoryRule(ruleId, keyword, normalized, draft.matchType.name, draft.categoryId.toString(),
                draft.walletId?.toString(), draft.minAmount, draft.maxAmount, draft.enabled.toSqlFlag(), now, now)
        } else {
            require(userCategoryRule(id).executeAsOneOrNull() != null) { "This rule no longer exists" }
            updateUserCategoryRule(keyword, normalized, draft.matchType.name, draft.categoryId.toString(),
                draft.walletId?.toString(), draft.minAmount, draft.maxAmount, draft.enabled.toSqlFlag(), now, id)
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
    fun recordTransactionConfirmation(queries: FinanceQueries, details: TransactionDetails, now: Instant) = with(queries) {
        if (details.type == TransactionType.TRANSFER) return@with
        val categoryId = details.categoryId ?: return@with
        if (category(categoryId).executeAsOneOrNull()?.is_system != 0L) return@with
        val input = details.categorizationInput()
        val keyword = learningKeyword(input) { suppressedAt(it).executeAsOneOrNull() != null } ?: return@with

        val previous = learnedCategoryRule(keyword).executeAsOneOrNull()?.toDomain()
        if (previous != null && previous.categoryId != categoryId) {
            val eligible = visibleCategories(details.type.name).executeAsList()
                .filter { it.is_system == 0L }.mapTo(mutableSetOf()) { it.id }
            val overridingRule = SmartCategorizationEngine.matchingUserRules(input, keyword, eligible,
                enabledCategoryRules().executeAsList().map(User_category_rules::toDomain)).firstOrNull()
            if (overridingRule?.draft?.categoryId == categoryId) return@with
        }

        val merchant = input.rawMerchant?.trim()?.takeIf { it.isNotEmpty() }
        val source = if (merchant != null) LearnedRuleSource.OCR else LearnedRuleSource.MANUAL
        val at = now.toEpochMilliseconds()
        val storedCategory = categoryId.toString()
        val sameCategory = previous?.categoryId == categoryId
        val hits = confirmationCount(source, previous?.takeIf { sameCategory }?.matchCount) {
            learnedCandidateHits(keyword, storedCategory).executeAsOneOrNull() ?: 0L
        }
        if (source == LearnedRuleSource.MANUAL && hits < 2L) {
            saveLearnedCandidate(keyword, storedCategory, hits, at)
        } else {
            val retainedSource = if (sameCategory && previous?.source == LearnedRuleSource.OCR) previous.source else source
            val display = merchant ?: previous?.keyword?.takeIf { retainedSource == LearnedRuleSource.OCR } ?: input.note.orEmpty().trim()
            save(LearnedCategoryRule(previous?.id ?: Uuid.random().toString(), display, keyword, categoryId, retainedSource, hits, at))
            deleteLearnedCandidates(keyword)
        }
    }
}

internal fun TransactionDetails.categorizationInput() =
    CategorizationInput(type, rawMerchant.takeIf { title.isNullOrBlank() || title == rawMerchant },
        title?.takeIf(String::isNotBlank) ?: note, accountId, amount)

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

private fun User_category_rules.toDomain() = UserCategoryRule(
    id, CategoryRuleDraft(keyword, category_id.toLong(), RuleMatchType.valueOf(match_type),
        wallet_id?.toLong(), min_amount, max_amount, is_enabled != 0L), normalized_keyword, updated_at, priority,
)

private fun Learned_category_rules.toDomain() = LearnedCategoryRule(
    id, keyword, normalized_keyword, category_id.toLong(), LearnedRuleSource.valueOf(source_type),
    match_count, last_matched_at,
)

private fun FinanceQueries.save(rule: LearnedCategoryRule) = saveLearnedCategoryRule(
    rule.id, rule.keyword, rule.normalizedKeyword, rule.categoryId.toString(),
    rule.source.name, rule.matchCount, rule.lastMatchedAt,
)
