package app.financialgps.ui.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.data.RuleApplyScope
import app.financialgps.domain.*
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

internal data class EditorItem<T>(val key: Int, val value: T)
internal fun <T> List<T>.withEditorKeys() = mapIndexed { index, item -> EditorItem(index, item) }

internal val conditionOptions = listOf(
    RuleCondition.TextCondition(TextTarget.BOTH, TextOperator.CONTAINS, ""),
    RuleCondition.WalletCondition(emptySet()),
    RuleCondition.AmountCondition(AmountOperator.EQUALS, -1),
    RuleCondition.TransactionTypeCondition(setOf(TransactionType.EXPENSE)),
    RuleCondition.ScheduleCondition(emptySet()),
).map { it to it.editorLabel }

internal val actionOptions = listOf(
    RuleAction.SetCategory(0L),
    RuleAction.RenameTitle(""),
    RuleAction.SetOrAppendNote("", NoteActionMode.APPEND),
    RuleAction.ExcludeFromBudget(),
    RuleAction.AssignToBudget(""),
).map { it to it.editorLabel }

internal val RuleCondition.editorLabel: String get() = when (this) {
    is RuleCondition.TextCondition -> "Text"
    is RuleCondition.WalletCondition -> "Wallet"
    is RuleCondition.AmountCondition -> "Amount"
    is RuleCondition.TransactionTypeCondition -> "Transaction type"
    is RuleCondition.ScheduleCondition -> "Day and time"
}

internal val RuleAction.editorLabel: String get() = when (this) {
    is RuleAction.SetCategory -> "Set category"
    is RuleAction.RenameTitle -> "Rename title"
    is RuleAction.SetOrAppendNote -> "Update note"
    is RuleAction.ExcludeFromBudget -> "Budget inclusion"
    is RuleAction.AssignToBudget -> "Add to budget"
}

internal fun CategoryRuleDraft?.asEditableRule(): CategoryRuleDraft {
    if (this?.conditions != null) return copy(actions = actionsForRule())
    val minimum = this?.minAmount
    val maximum = this?.maxAmount
    val amount = when {
        minimum != null && maximum != null -> RuleCondition.AmountCondition(AmountOperator.BETWEEN, minimum, maximum)
        minimum != null && minimum > 0 -> RuleCondition.AmountCondition(AmountOperator.GREATER_THAN, minimum - 1)
        maximum != null && maximum < Long.MAX_VALUE -> RuleCondition.AmountCondition(AmountOperator.LESS_THAN, maximum + 1)
        else -> null
    }
    return CategoryRuleDraft(
        keyword = "",
        categoryId = this?.categoryId ?: 0,
        enabled = this?.enabled ?: true,
        ruleName = this?.ruleName,
        conditions = RuleConditionGroup(MatchMode.ALL, listOfNotNull(
            RuleCondition.TextCondition(TextTarget.BOTH,
                this?.matchType?.let { TextOperator.valueOf(it.name) } ?: TextOperator.CONTAINS, this?.keyword.orEmpty()),
            this?.walletId?.let { RuleCondition.WalletCondition(setOf(it)) }, amount,
        )),
        actions = this?.actions ?: listOf(RuleAction.SetCategory(this?.categoryId ?: 0)),
        stopProcessing = this?.stopProcessing ?: true,
    )
}

internal fun RuleCondition.isReady(): Boolean = when (this) {
    is RuleCondition.TextCondition -> value.isNotBlank() &&
        (operator != TextOperator.REGEX || runCatching { Regex(value.trim()) }.isSuccess)
    is RuleCondition.WalletCondition -> walletIds.isNotEmpty()
    is RuleCondition.AmountCondition -> amountIdr >= 0L &&
        (operator != AmountOperator.BETWEEN || maxAmountIdr?.let { it >= amountIdr } == true)
    is RuleCondition.TransactionTypeCondition -> types.isNotEmpty()
    is RuleCondition.ScheduleCondition -> (startMinuteOfDay == null) == (endMinuteOfDay == null) &&
        listOfNotNull(startMinuteOfDay, endMinuteOfDay).all { it in 0..1439 }
}

internal fun RuleAction.isReady(data: FinanceScreenData) = when (this) {
    is RuleAction.SetCategory -> data.categories[categoryId]?.isSystem == false
    is RuleAction.RenameTitle -> newTitle.isNotBlank()
    is RuleAction.SetOrAppendNote -> text.isNotBlank()
    is RuleAction.ExcludeFromBudget -> true
    is RuleAction.AssignToBudget -> data.snapshot.addedBudgets.any { it.id == budgetId }
}

@Composable
internal fun RuleSectionTitle(text: String) = SingleLineText(text, style = LocalAppTypography.current.titleMd)

@Composable
internal fun RuleToggle(label: String, value: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        SingleLineText(label, Modifier.weight(1f), style = LocalAppTypography.current.labelLg)
        Switch(value, change, enabled = enabled)
    }
}

@Composable
internal fun RuleEditorBlock(title: String, enabled: Boolean, remove: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(LocalAppColors.current.surfaceContainerLow, AppShapes.md).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SingleLineText(title, Modifier.weight(1f), style = LocalAppTypography.current.labelLg)
            TextButton(onClick = remove, enabled = enabled) { Text("Remove") }
        }
        content()
    }
}

@Composable
internal fun ConditionEditor(value: RuleCondition, data: FinanceScreenData, enabled: Boolean, set: (RuleCondition) -> Unit) {
    when (value) {
        is RuleCondition.TextCondition -> {
            RuleOption("Search in", value.target, TextTarget.entries, enabled) { set(value.copy(target = it)) }
            RuleOption("Match", value.operator, TextOperator.entries, enabled) { set(value.copy(operator = it)) }
            WalletTextField(value.value, { set(value.copy(value = it)) }, "Search text", Modifier.fillMaxWidth(),
                if (value.operator == TextOperator.REGEX) "Regular expression" else "e.g. Indomaret", enabled)
            if (value.value.isNotEmpty() && !value.isReady()) Text("Enter a valid pattern", color = LocalAppColors.current.onErrorContainer)
        }
        is RuleCondition.WalletCondition -> RuleChoices(data.activeAccounts.map { it.id to it.details.name }, value.walletIds, enabled) {
            set(value.copy(walletIds = it))
        }
        is RuleCondition.TransactionTypeCondition -> RuleChoices(TransactionType.entries.map { it to it.label() }, value.types, enabled) {
            set(value.copy(types = it))
        }
        is RuleCondition.AmountCondition -> {
            RuleOption("Amount comparison", value.operator, AmountOperator.entries, enabled) { set(value.copy(operator = it)) }
            RupiahField(if (value.operator == AmountOperator.BETWEEN) "Minimum" else "Amount",
                value.amountIdr.takeIf { it >= 0 }?.toString().orEmpty(), { set(value.copy(amountIdr = it.toLongOrNull() ?: -1)) }, enabled)
            if (value.operator == AmountOperator.BETWEEN) RupiahField("Maximum", value.maxAmountIdr?.toString().orEmpty(),
                { set(value.copy(maxAmountIdr = it.toLongOrNull())) }, enabled)
        }
        is RuleCondition.ScheduleCondition -> {
            RuleChoices((1..7).zip(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")), value.daysOfWeek, enabled) {
                set(value.copy(daysOfWeek = it))
            }
            if (value.daysOfWeek.isEmpty()) Text("All days", style = LocalAppTypography.current.bodySm)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RuleTime("Starts at", value.startMinuteOfDay, enabled) { set(value.copy(startMinuteOfDay = it)) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RuleTime("Ends at", value.endMinuteOfDay, enabled) { set(value.copy(endMinuteOfDay = it)) }
                }
            }
            if (!value.isReady()) Text("Enter both times in HH:mm", style = LocalAppTypography.current.bodySm)
        }
    }
}

@Composable
internal fun ActionEditor(value: RuleAction, data: FinanceScreenData, enabled: Boolean, set: (RuleAction) -> Unit) {
    when (value) {
        is RuleAction.SetCategory -> {
            val available = data.snapshot.categories.filterNot { it.isSystem }
                .map { it.id to "${it.name.categoryDisplayName()} · ${it.type.name.lowercase()}" }
            PickerRow("Category", available.firstOrNull { it.first == value.categoryId }?.second, available,
                { set(value.copy(categoryId = it)) }, enabled)
        }
        is RuleAction.RenameTitle -> WalletTextField(value.newTitle, { set(value.copy(newTitle = it)) }, "New title",
            Modifier.fillMaxWidth(), "e.g. Indomaret", enabled)
        is RuleAction.SetOrAppendNote -> {
            RuleOption("Note action", value.mode, NoteActionMode.entries, enabled) { set(value.copy(mode = it)) }
            WalletTextField(value.text, { set(value.copy(text = it)) }, "Note", Modifier.fillMaxWidth(), "New note text", enabled)
        }
        is RuleAction.AssignToBudget -> {
            val budgets = data.snapshot.addedBudgets
            PickerRow("Added-only budget", budgets.firstOrNull { it.id == value.budgetId }?.draft?.title,
                budgets.map { it.id.toLong() to it.draft.title }, { set(RuleAction.AssignToBudget(it.toString())) }, enabled)
        }
        is RuleAction.ExcludeFromBudget -> RuleToggle("Exclude from budget", value.exclude, enabled) { set(value.copy(exclude = it)) }
    }
}

@Composable
private fun <T : Enum<T>> RuleOption(label: String, selected: T, options: List<T>, enabled: Boolean, set: (T) -> Unit) {
    RulePicker(label, selected.label(), options.map { it to it.label() }, enabled, set)
}

private fun Enum<*>.label() = name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercaseChar)

@Composable
private fun <T> RuleChoices(options: List<Pair<T, String>>, selected: Set<T>, enabled: Boolean, set: (Set<T>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) ->
            ChoiceChip(label, key in selected, enabled) { set(if (key in selected) selected - key else selected + key) }
        }
    }
}

@Composable
private fun RuleTime(label: String, minutes: Int?, enabled: Boolean, set: (Int?) -> Unit) {
    var input by remember {
        mutableStateOf(minutes?.takeIf { it in 0..1439 }?.let {
            "${(it / 60).toString().padStart(2, '0')}:${(it % 60).toString().padStart(2, '0')}"
        }.orEmpty())
    }
    FieldLabel(label)
    WalletTextField(input, { typed ->
        input = typed.take(5)
        val hour = input.substringBefore(':').toIntOrNull()
        val minute = input.substringAfter(':', "").toIntOrNull()
        set(when {
            input.isBlank() -> null
            input.length == 5 && hour != null && minute != null && hour in 0..23 && minute in 0..59 -> hour * 60 + minute
            else -> -1
        })
    }, label, Modifier.fillMaxWidth(), "HH:mm", enabled)
}


@Composable
internal fun <T> RulePicker(label: String, selected: String?, options: List<Pair<T, String>>, enabled: Boolean, set: (T) -> Unit) {
    PickerRow(label, selected, options.mapIndexed { index, item -> index.toLong() to item.second },
        { set(options[it.toInt()].first) }, enabled)
}

internal val CategoryRuleDraft.displayName: String
    get() = ruleName ?: keyword.takeIf(String::isNotBlank)
        ?: conditions?.conditions?.filterIsInstance<RuleCondition.TextCondition>()?.firstOrNull()?.value
        ?: conditions?.conditions?.firstOrNull()?.editorLabel ?: "Rule"

internal fun ruleRequestFromTransaction(
    details: TransactionDetails, applyScope: RuleApplyScope = RuleApplyScope.UNCATEGORIZED,
): RuleEditorRequest {
    val fromSimilarTransactions = applyScope == RuleApplyScope.ALL
    val title = details.title?.takeIf(String::isNotBlank)
    val merchant = details.rawMerchant?.takeIf(String::isNotBlank)
    val source = (if (fromSimilarTransactions) merchant ?: title else title ?: merchant) ?: details.note.orEmpty()
    val keyword = SmartCategorizationEngine.normalizeKeyword(source).ifBlank { source.trim() }
    val target = details.categoryId
    val conditions = listOfNotNull(
        keyword.takeIf(String::isNotEmpty)?.let { RuleCondition.TextCondition(TextTarget.BOTH, TextOperator.CONTAINS, it) },
        RuleCondition.WalletCondition(setOf(details.accountId)).takeUnless { fromSimilarTransactions },
        RuleCondition.TransactionTypeCondition(setOf(details.type)),
    )
    val actions = target?.let { listOf(RuleAction.SetCategory(it)) } ?: emptyList()
    return RuleEditorRequest(draft = CategoryRuleDraft("", target ?: 0, ruleName = source.trim().takeIf(String::isNotBlank),
        conditions = RuleConditionGroup(MatchMode.ALL, conditions), actions = actions), applyScope = applyScope)
}
