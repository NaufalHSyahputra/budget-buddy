package app.financialgps.ui.rules

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.data.HistoricalRuleMatch
import app.financialgps.data.RuleApplyScope
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.*
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.workspaceTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun RuleBuilderDialog(
    request: RuleEditorRequest, data: FinanceScreenData, busy: Boolean, error: String?, masked: Boolean, onClose: () -> Unit,
    preview: (CategoryRuleDraft) -> List<HistoricalRuleMatch>, onSave: (CategoryRuleDraft) -> Unit,
    onApply: (CategoryRuleDraft, RuleApplyScope) -> Unit, onDelete: () -> Unit,
) {
    val initial = remember(request) { request.draft.asEditableRule() }
    var name by remember(request) { mutableStateOf(initial.ruleName.orEmpty()) }
    var matchMode by remember(request) { mutableStateOf(checkNotNull(initial.conditions).matchMode) }
    var conditions by remember(request) { mutableStateOf(checkNotNull(initial.conditions).conditions.withEditorKeys()) }
    var actions by remember(request) { mutableStateOf(checkNotNull(initial.actions).withEditorKeys()) }
    var nextKey by remember(request) { mutableIntStateOf(maxOf(conditions.size, actions.size)) }
    var active by remember(request) { mutableStateOf(initial.enabled) }
    var stop by remember(request) { mutableStateOf(initial.stopProcessing) }
    var scope by remember(request) { mutableStateOf(request.applyScope) }
    val heading = if (request.id == null) "Add Rule" else "Edit Rule"
    val wide = LocalAppWindowSizeClass.current.isWide
    val canEdit = !busy
    val draft = initial.copy(
        ruleName = name.trim().ifEmpty { null },
        conditions = RuleConditionGroup(matchMode, conditions.map { it.value }),
        actions = actions.map { it.value },
        enabled = active,
        stopProcessing = stop,
    ).withScheduleSafeguard(data.categories).takeIf {
        conditions.isNotEmpty() && actions.isNotEmpty() &&
            conditions.all { item -> item.value.isReady() } &&
            actions.all { item -> item.value.isReady(data) }
    }
    val result by produceState<Pair<CategoryRuleDraft, Result<List<HistoricalRuleMatch>>>?>(null, draft, data.snapshot.ledger) {
        value = null
        if (draft != null) {
            delay(300)
            val matches = try {
                Result.success(withContext(storageDispatcher) { preview(draft) })
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            value = draft to matches
        }
    }
    val loaded = result?.takeIf { it.first == draft }?.second
    val matches = loaded?.getOrNull().orEmpty()
    val changes = matches.count { it.eligible(scope) }
    val form: @Composable ColumnScope.() -> Unit = {
        FieldLabel("Rule name")
        WalletTextField(name, { name = it }, "Rule name", Modifier.fillMaxWidth(), "Optional", canEdit)
        RuleToggle("Active", active, canEdit) { active = it }
        HorizontalDivider(color = LocalAppColors.current.outlineVariant)
        RuleSectionTitle("If")
        SegmentedPillRow(MatchMode.entries, matchMode, { matchMode = it },
            { if (it == MatchMode.ALL) "Match all" else "Match any" }, groupLabel = "Condition logic", enabled = canEdit)
        for (item in conditions) key(item.key) {
            RuleEditorBlock(item.value.editorLabel, canEdit, { conditions = conditions.filterNot { it.key == item.key } }) {
                ConditionEditor(item.value, data, canEdit) { condition ->
                    conditions = conditions.map { if (it.key == item.key) it.copy(value = condition) else it }
                }
            }
        }
        RulePicker("Add condition", null, conditionOptions, canEdit) { conditions = conditions + EditorItem(nextKey++, it) }
        val hasSchedule = conditions.any { it.value is RuleCondition.ScheduleCondition }
        val hasText = conditions.any { it.value is RuleCondition.TextCondition }
        val expenseCategory = actions.any { item ->
            val action = item.value as? RuleAction.SetCategory
            action != null && data.categories[action.categoryId]?.type == CategoryType.EXPENSE
        }
        if (hasSchedule && !hasText && expenseCategory) {
            Text("This schedule applies to expenses only", style = LocalAppTypography.current.bodySm,
                color = LocalAppColors.current.onSurfaceVariant)
        }
        HorizontalDivider(color = LocalAppColors.current.outlineVariant)
        RuleSectionTitle("Then")
        for (item in actions) key(item.key) {
            RuleEditorBlock(item.value.editorLabel, canEdit, { actions = actions.filterNot { it.key == item.key } }) {
                ActionEditor(item.value, data, canEdit) { action ->
                    actions = actions.map { if (it.key == item.key) it.copy(value = action) else it }
                }
            }
        }
        RulePicker("Add action", null, actionOptions, canEdit) { actions = actions + EditorItem(nextKey++, it) }
        RuleToggle("Stop after this rule", stop, canEdit) { stop = it }
    }

    val previews: @Composable ColumnScope.() -> Unit = {
        val type = LocalAppTypography.current
        val colors = LocalAppColors.current
        RuleSectionTitle("Past transactions")
        Text(when {
            draft == null -> "Complete the conditions and actions to see matches"
            loaded == null -> "Checking transactions…"
            loaded?.isFailure == true -> "Couldn't check past transactions"
            matches.size == 1 -> "Matches 1 existing transaction"
            else -> "Matches ${matches.size} existing transactions"
        }, style = type.labelMd.tabularNumerals(), color = colors.onSurfaceVariant)
        for (match in matches.take(3)) {
            val row = match.transaction
            val current = data.categories[row.details.categoryId]
            val updated = data.categories[match.result.categoryId]
            val before = row.workspaceTitle(current)
            val after = match.result.title?.takeIf(String::isNotBlank) ?: before
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleLineText(before, Modifier.weight(1f), style = type.labelLg)
                SingleLineText(if (masked) MaskedIdr else row.details.amount.formatIdr(), style = type.labelLg.tabularNumerals())
            }
            if (after != before) Text("New title: $after", style = type.bodySm, color = colors.onSurfaceVariant)
            val category = updated?.name?.categoryDisplayName() ?: "No category"
            Text(if (match.differentCategory) "New category: $category" else category,
                style = type.bodySm, color = colors.onSurfaceVariant)
            if (match.result.excludeFromBudget) Text("Excluded from budget", style = type.labelSm, color = colors.onSurfaceVariant)
        }
        if (matches.isNotEmpty()) {
            FieldLabel("Apply to")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("Uncategorized", scope == RuleApplyScope.UNCATEGORIZED, canEdit) { scope = RuleApplyScope.UNCATEGORIZED }
                ChoiceChip("All matches", scope == RuleApplyScope.ALL, canEdit) { scope = RuleApplyScope.ALL }
            }
        }
    }

    AdaptiveSheetOrDialog(true, { if (canEdit) onClose() }, paneLabel = heading, centeredWidth = 720.dp.takeIf { wide },
        fillDialogHeight = wide, bottomPadding = 16.dp) {
        ScreenHeader(heading, if (canEdit) onClose else null) {
            if (request.id != null) DeleteHeaderButton("Delete rule", canEdit, onDelete)
        }
        if (wide) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(0.57f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = form)
                Column(Modifier.weight(0.43f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = previews)
            }
        } else Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            form()
            HorizontalDivider(color = LocalAppColors.current.outlineVariant)
            previews()
        }
        error?.let { SetupError(it) }
        if (changes > 0) {
            PrimaryButton("Save & Apply to $changes", { draft?.let { onApply(it, scope) } }, Modifier.fillMaxWidth(), enabled = canEdit)
            SecondaryAction("Save Rule Only", { draft?.let(onSave) }, Modifier.fillMaxWidth(), enabled = canEdit)
        } else PrimaryButton("Save Rule", { draft?.let(onSave) }, Modifier.fillMaxWidth(), enabled = canEdit && draft != null)
    }
}
