package app.financialgps.domain

import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class MatchMode { ALL, ANY }

@Serializable
enum class TextTarget { TITLE, NOTE, BOTH }

@Serializable
enum class TextOperator { CONTAINS, STARTS_WITH, EXACT, NOT_CONTAINS, REGEX }

@Serializable
enum class AmountOperator { EQUALS, GREATER_THAN, LESS_THAN, BETWEEN }

@Serializable
enum class NoteActionMode { REPLACE, APPEND }

@Serializable
data class RuleConditionGroup(val matchMode: MatchMode, val conditions: List<RuleCondition>) {
    internal fun matches(input: CategorizationInput, zone: TimeZone): Boolean =
        conditions.isNotEmpty() && when (matchMode) {
            MatchMode.ALL -> conditions.all { it.matches(input, zone) }
            MatchMode.ANY -> conditions.any { it.matches(input, zone) }
        }
}

@Serializable
sealed interface RuleCondition {
    @Serializable @SerialName("text")
    data class TextCondition(val target: TextTarget, val operator: TextOperator, val value: String) : RuleCondition

    @Serializable @SerialName("wallet")
    data class WalletCondition(val walletIds: Set<Long>) : RuleCondition

    @Serializable @SerialName("amount")
    data class AmountCondition(val operator: AmountOperator, val amountIdr: Long, val maxAmountIdr: Long? = null) : RuleCondition

    @Serializable @SerialName("transactionType")
    data class TransactionTypeCondition(val types: Set<TransactionType>) : RuleCondition

    @Serializable @SerialName("schedule")
    data class ScheduleCondition(
        val daysOfWeek: Set<Int>, val startMinuteOfDay: Int? = null, val endMinuteOfDay: Int? = null,
    ) : RuleCondition
}

@Serializable
sealed interface RuleAction {
    @Serializable @SerialName("category")
    data class SetCategory(val categoryId: Long) : RuleAction

    @Serializable @SerialName("title")
    data class RenameTitle(val newTitle: String) : RuleAction

    @Serializable @SerialName("note")
    data class SetOrAppendNote(val text: String, val mode: NoteActionMode) : RuleAction

    @Serializable @SerialName("budget")
    data class ExcludeFromBudget(val exclude: Boolean = true) : RuleAction

    @Serializable @SerialName("assign_budget")
    data class AssignToBudget(val budgetId: String) : RuleAction
}

internal val ruleJson = Json { ignoreUnknownKeys = true }

private fun RuleCondition.matches(input: CategorizationInput, zone: TimeZone): Boolean = when (this) {
    is RuleCondition.TextCondition -> {
        val titles = listOfNotNull(input.title, input.rawMerchant)
        val fields = when (target) {
            TextTarget.TITLE -> titles
            TextTarget.NOTE -> listOfNotNull(input.note)
            TextTarget.BOTH -> titles + listOfNotNull(input.note)
        }.map(String::trim)
        val needle = value.trim()
        needle.isNotEmpty() && when (operator) {
            TextOperator.CONTAINS -> fields.any { it.contains(needle, ignoreCase = true) }
            TextOperator.STARTS_WITH -> fields.any { it.startsWith(needle, ignoreCase = true) }
            TextOperator.EXACT -> fields.any { it.equals(needle, ignoreCase = true) }
            TextOperator.NOT_CONTAINS -> fields.none { it.contains(needle, ignoreCase = true) }
            TextOperator.REGEX -> try {
                val regex = Regex(needle, RegexOption.IGNORE_CASE)
                fields.any(regex::containsMatchIn)
            } catch (_: Exception) {
                false
            }
        }
    }
    is RuleCondition.WalletCondition -> input.walletId in walletIds ||
        (input.type == TransactionType.TRANSFER && input.toWalletId in walletIds)
    is RuleCondition.AmountCondition -> input.amount?.let { amount ->
        when (operator) {
            AmountOperator.EQUALS -> amount == amountIdr
            AmountOperator.GREATER_THAN -> amount > amountIdr
            AmountOperator.LESS_THAN -> amount < amountIdr
            AmountOperator.BETWEEN -> maxAmountIdr?.let { amount in amountIdr..it } == true
        }
    } == true
    is RuleCondition.TransactionTypeCondition -> input.type in types
    is RuleCondition.ScheduleCondition -> input.transactionAt?.toLocalDateTime(zone)?.let { local ->
        val minute = local.hour * 60 + local.minute
        (daysOfWeek.isEmpty() || local.dayOfWeek.isoDayNumber in daysOfWeek) &&
            (startMinuteOfDay == null || endMinuteOfDay == null || if (startMinuteOfDay <= endMinuteOfDay) {
                minute in startMinuteOfDay..endMinuteOfDay
            } else minute >= startMinuteOfDay || minute <= endMinuteOfDay)
    } == true
}

internal fun CategoryRuleDraft.actionsForRule(): List<RuleAction> = actions ?: listOf(RuleAction.SetCategory(categoryId))

internal fun CategoryRuleDraft.withScheduleSafeguard(categories: Map<Long, Category>): CategoryRuleDraft {
    val group = conditions ?: return this
    if (group.conditions.none { it is RuleCondition.ScheduleCondition } ||
        group.conditions.any { it is RuleCondition.TextCondition }) return this
    if (actionsForRule().none { it is RuleAction.SetCategory && categories[it.categoryId]?.type == CategoryType.EXPENSE }) return this
    val expenseOnly = RuleCondition.TransactionTypeCondition(setOf(TransactionType.EXPENSE))
    return copy(conditions = group.copy(conditions = group.conditions.filterNot { it is RuleCondition.TransactionTypeCondition } + expenseOnly))
}

internal data class RuleOutcome(
    val title: String?,
    val note: String?,
    val categoryId: Long?,
    val excludeFromBudget: Boolean,
    val categoryApplied: Boolean = false,
    val addedBudgetId: String? = null,
) {
    fun applyTo(details: TransactionDetails) = details.copy(
        title = title, note = note, categoryId = categoryId, excludeFromBudget = excludeFromBudget, addedBudgetId = addedBudgetId,
    )
}

internal fun CategoryRuleDraft.matchesRule(input: CategorizationInput, zone: TimeZone, categories: Map<Long, Category>): Boolean {
    val group = withScheduleSafeguard(categories).conditions
    if (group != null) {
        val hasScheduleGuard = group.conditions.any { it is RuleCondition.ScheduleCondition } &&
            group.conditions.none { it is RuleCondition.TextCondition } &&
            actionsForRule().any { it is RuleAction.SetCategory && categories[it.categoryId]?.type == CategoryType.EXPENSE }
        if (hasScheduleGuard) {
            if (input.type != TransactionType.EXPENSE) return false
            // Keep the injected type outside the user's ALL/ANY expression.
            return group.copy(conditions = group.conditions.filterNot { it is RuleCondition.TransactionTypeCondition }).matches(input, zone)
        }
        return group.matches(input, zone)
    }
    val inputs = SmartCategorizationEngine.ruleKeys(input)
    return categories[categoryId]?.let { !it.isSystem && it.type.name == input.type.name } == true &&
        inputs.any { matchType.matches(it, SmartCategorizationEngine.normalizeKeyword(keyword)) } &&
        (walletId == null || input.walletId == walletId) &&
        (minAmount == null || input.amount?.let { it >= minAmount } == true) &&
        (maxAmount == null || input.amount?.let { it <= maxAmount } == true)
}

internal fun CategoryRuleDraft.applyActions(
    input: CategorizationInput, result: RuleOutcome, categories: Map<Long, Category>, allowCategory: Boolean = true,
    canAssignBudget: (String) -> Boolean = { false },
): RuleOutcome? {
    var next = result
    var applied = false
    for (action in actionsForRule()) {
        when (action) {
            is RuleAction.SetCategory -> {
                val category = categories[action.categoryId] ?: continue
                if (input.type == TransactionType.TRANSFER || category.isSystem || category.type.name != input.type.name) continue
                if (allowCategory) next = next.copy(categoryId = category.id, categoryApplied = true)
            }
            is RuleAction.RenameTitle -> next = next.copy(title = action.newTitle)
            is RuleAction.SetOrAppendNote -> {
                val text = action.text.trim()
                val note = next.note
                next = next.copy(note = when {
                    action.mode == NoteActionMode.REPLACE || note.isNullOrBlank() -> text
                    note.contains(text, ignoreCase = true) -> note
                    else -> "$note · $text"
                })
            }
            is RuleAction.ExcludeFromBudget -> next = next.copy(excludeFromBudget = action.exclude)
            is RuleAction.AssignToBudget -> {
                if (input.type != TransactionType.EXPENSE || !canAssignBudget(action.budgetId)) continue
                next = next.copy(addedBudgetId = action.budgetId)
            }
        }
        applied = true
    }
    return next.takeIf { applied }
}

internal fun SmartCategorizationEngine.applyRules(
    input: CategorizationInput,
    initial: RuleOutcome,
    categories: Map<Long, Category>,
    rules: List<UserCategoryRule>,
    zone: TimeZone = TimeZone.currentSystemDefault(),
    allowCategory: Boolean = true,
    canAssignBudget: (String) -> Boolean = { false },
): RuleOutcome {
    var result = initial
    for (rule in rules.filter { it.draft.enabled }.sortedWith(userOrder)) {
        val current = input.copy(title = result.title, note = result.note)
        if (!rule.draft.matchesRule(current, zone, categories)) continue
        result = rule.draft.applyActions(current, result, categories, allowCategory, canAssignBudget) ?: continue
        if (rule.draft.stopProcessing) break
    }
    return result
}
