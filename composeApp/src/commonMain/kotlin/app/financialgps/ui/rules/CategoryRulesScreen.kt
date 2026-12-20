package app.financialgps.ui.rules

import app.financialgps.ui.components.MascotEmptyContext
import app.financialgps.ui.components.MascotEmptyState

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import app.financialgps.data.RuleApplyScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Category
import app.financialgps.domain.CategoryRuleDraft
import app.financialgps.domain.LearnedCategoryRule
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.data.storageDispatcher
import kotlinx.coroutines.withContext
import app.financialgps.domain.UserCategoryRule
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_dots_three_outline
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.LocalInsideFinanceCard
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.CategoryBubble
import app.financialgps.ui.components.SegmentedPillRow
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.StatusPill
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.navigation.KeyboardAction
import app.financialgps.ui.navigation.WorkspaceKeyboardActions
import app.financialgps.ui.navigation.workspaceRow
import app.financialgps.ui.navigation.workspaceSelectionId
import app.financialgps.ui.components.WorkspaceLink
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals

private enum class RulesTab(val label: String) { MINE("My Rules"), LEARNED("Learned") }

internal data class RuleEditorRequest(
    val id: String? = null, val draft: CategoryRuleDraft? = null, val applyScope: RuleApplyScope = RuleApplyScope.UNCATEGORIZED,
    val onSaved: (() -> Unit)? = null,
)

@Composable
internal fun ColumnScope.CategoryRulesScreen(
    data: FinanceScreenData,
    busy: Boolean,
    onBack: () -> Unit,
    onOpenEditor: (RuleEditorRequest) -> Unit,
    onToggle: (UserCategoryRule, Boolean) -> Unit,
    onForget: (LearnedCategoryRule) -> Unit,
    onScanHistory: () -> Unit,
    onMove: (UserCategoryRule, Int) -> Unit = { _, _ -> },
    matchCounts: (List<UserCategoryRule>) -> Map<String, Int> = { emptyMap() },
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    var tab by remember { mutableStateOf(RulesTab.MINE) }
    val rules = data.snapshot.categorization
    val wide = LocalAppWindowSizeClass.current.isWide
    val ordered = rules.userRules.sortedWith(SmartCategorizationEngine.userOrder)
    val listState = rememberLazyListState()
    var active by remember { mutableStateOf<String?>(null) }
    val cursor = ordered.indexOfFirst { it.id == active }
    val counts by produceState(emptyMap<String, Int>(), ordered, data.snapshot.ledger, wide) {
        if (wide) value = withContext(storageDispatcher) { matchCounts(ordered) }
    }
    LaunchedEffect(cursor, tab) {
        if (cursor >= 0 && tab == RulesTab.MINE && listState.layoutInfo.visibleItemsInfo.none { it.key == active }) {
            listState.scrollToItem(cursor)
        }
    }
    if (wide) WorkspaceKeyboardActions { action ->
        val rule = ordered.getOrNull(cursor)
        if (tab != RulesTab.MINE) false else when (action) {
            KeyboardAction.NEXT_ROW, KeyboardAction.PREVIOUS_ROW -> {
                val delta = if (action == KeyboardAction.NEXT_ROW) 1 else -1
                active = workspaceSelectionId(ordered.map { it.id }, active, delta)
                active != null
            }
            KeyboardAction.MOVE_UP, KeyboardAction.MOVE_DOWN -> if (rule != null && !busy) {
                onMove(rule, if (action == KeyboardAction.MOVE_UP) -1 else 1); true
            } else false
            KeyboardAction.TOGGLE_ROW -> if (rule != null && !busy) { onToggle(rule, !rule.draft.enabled); true } else false
            KeyboardAction.EDIT -> if (rule != null && !busy) { onOpenEditor(RuleEditorRequest(rule.id, rule.draft)); true } else false
            KeyboardAction.ESCAPE -> if (active != null) { active = null; true } else false
            else -> false
        }
    }

    var menu by remember { mutableStateOf(false) }
    ScreenHeader("Auto-Categorize Rules", onBack) {
        Box {
            IconButton(onClick = { menu = true }, enabled = !busy) {
                FinanceIcon(Res.drawable.ph_dots_three_outline, 18.dp, LocalAppColors.current.onSurfaceVariant, "Rule actions")
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Scan Past Transactions") }, onClick = {
                    menu = false
                    onScanHistory()
                })
            }
        }
    }
    SegmentedPillRow(RulesTab.entries, tab, { tab = it }, RulesTab::label, groupLabel = "Rule type", enabled = !busy)

    if (wide && tab == RulesTab.MINE && ordered.isNotEmpty()) {
        val rule = ordered.getOrNull(cursor)
        if (rule != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkspaceLink("Edit", { onOpenEditor(RuleEditorRequest(rule.id, rule.draft)) }, "E", enabled = !busy)
            WorkspaceLink("Move up", { onMove(rule, -1) }, "Alt+↑", enabled = !busy && cursor > 0)
            WorkspaceLink("Move down", { onMove(rule, 1) }, "Alt+↓", enabled = !busy && cursor < ordered.lastIndex)
        }
        RuleTableHeadings()
    }
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(if (wide && tab == RulesTab.MINE) 0.dp else AppSpacing.sm),
    ) {
        if (tab == RulesTab.MINE) {
            if (rules.userRules.isEmpty()) item {
                MascotEmptyState(MascotEmptyContext.RULES)
            }
            itemsIndexed(ordered, key = { _, rule -> rule.id }) { index, rule ->
                val draft = rule.draft
                val category = data.categories[draft.categoryId]
                val learnedOverride = rules.learnedRules.any { learned ->
                    data.categories[learned.categoryId]?.type == category?.type &&
                        draft.matchType.matches(learned.normalizedKeyword, rule.normalizedKeyword)
                }
                val conditions = draft.conditions?.conditions?.joinToString(" · ") { it.editorLabel } ?: listOfNotNull(
                    data.accounts[draft.walletId]?.details?.name,
                    draft.minAmount?.let { "From ${it.formatIdr()}" },
                    draft.maxAmount?.let { "Up to ${it.formatIdr()}" },
                ).joinToString(" · ")

                if (wide) {
                    val detail = listOfNotNull(draft.matchType.label.takeIf { draft.conditions == null }, conditions.takeIf(String::isNotBlank),
                        "Overrides learned rule".takeIf { learnedOverride && draft.enabled }).joinToString(" · ")
                    WideRuleRow(rule, category, index + 1, detail, counts[rule.id], rule.id == active, !busy,
                        onSelect = {
                            if (active == rule.id) onOpenEditor(RuleEditorRequest(rule.id, draft)) else active = rule.id
                        }, onToggle = { onToggle(rule, it) })
                } else RuleCard(Modifier.clickable(enabled = !busy) { onOpenEditor(RuleEditorRequest(rule.id, draft)) }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                        CategoryBubble(category)
                        Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            SingleLineText(draft.displayName, style = typography.titleMd)
                            RuleLabels(category, draft.matchType.label.takeIf { draft.conditions == null })
                            if (conditions.isNotEmpty()) SingleLineText(conditions, style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
                            if (learnedOverride && draft.enabled) SingleLineText("Overrides learned rule", style = typography.bodySm, color = colors.onSurfaceVariant)
                        }
                        Switch(draft.enabled, { onToggle(rule, it) }, enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = "Enable rule for ${draft.displayName}" })
                    }
                    if (ordered.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WorkspaceLink("Move up", { onMove(rule, -1) }, enabled = !busy && index > 0)
                        WorkspaceLink("Move down", { onMove(rule, 1) }, enabled = !busy && index < ordered.lastIndex)
                    }
                }
            }
        } else {
            item {
                if (rules.learnedRules.isEmpty()) {
                    RuleHelp("No learned rules yet. Scan past transactions to find repeat spending.")
                    app.financialgps.ui.components.SecondaryAction("Scan Past Transactions", onScanHistory,
                        Modifier.fillMaxWidth(), enabled = !busy)
                } else RuleHelp("Learned from receipts and notes. Duplicate a rule to customize it.")
            }
            items(rules.learnedRules, key = LearnedCategoryRule::id) { rule ->
                RuleCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                        CategoryBubble(data.categories[rule.categoryId])
                        SingleLineText(rule.keyword, Modifier.weight(1f).padding(end = AppSpacing.md), style = typography.titleMd)
                        Box(Modifier.widthIn(max = 124.dp)) { RuleLabels(data.categories[rule.categoryId]) }
                    }
                    val matches = if (rule.matchCount == 1L) "Matched once" else "Matched ${rule.matchCount} times"
                    SingleLineText("$matches · ${rule.source.label}", style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs, Alignment.End),
                    ) {
                        TextButton(enabled = !busy, onClick = {
                            onOpenEditor(RuleEditorRequest(draft = CategoryRuleDraft(rule.keyword, rule.categoryId)))
                        }) { SingleLineText("Duplicate", style = typography.labelMd) }
                        TextButton(enabled = !busy, onClick = { onForget(rule) }) {
                            SingleLineText("Forget", style = typography.labelMd, color = colors.onErrorContainer)
                        }
                    }
                }
            }
        }
    }

    if (tab == RulesTab.MINE) {
        PrimaryButton("+ Add Rule", { onOpenEditor(RuleEditorRequest()) }, Modifier.fillMaxWidth(), enabled = !busy)
    }
}

@Composable
private fun RuleTableHeadings() {
    val type = LocalAppTypography.current
    val ink = LocalAppColors.current.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleLineText("Priority", Modifier.width(48.dp), style = type.labelSm, color = ink)
        SingleLineText("Rule", Modifier.weight(0.48f), style = type.labelSm, color = ink)
        SingleLineText("Category", Modifier.weight(0.34f), style = type.labelSm, color = ink)
        SingleLineText("Matches", Modifier.weight(0.18f), style = type.labelSm, color = ink)
        SingleLineText("Active", Modifier.width(56.dp), style = type.labelSm, color = ink)
    }
}

@Composable
private fun WideRuleRow(
    rule: UserCategoryRule, category: Category?, priority: Int, detail: String, count: Int?,
    selected: Boolean, enabled: Boolean, onSelect: () -> Unit, onToggle: (Boolean) -> Unit,
) {
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    HorizontalDivider(color = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).workspaceRow(selected).clickable(enabled = enabled, onClick = onSelect)
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleLineText(priority.toString(), Modifier.width(48.dp), style = type.labelMd.tabularNumerals(), color = colors.onSurfaceVariant)
        Column(Modifier.weight(0.48f)) {
            SingleLineText(rule.draft.displayName, style = type.labelLg)
            SingleLineText(detail, style = type.labelSm, color = colors.onSurfaceVariant)
        }
        Box(Modifier.weight(0.34f)) { RuleLabels(category) }
        SingleLineText(count?.toString() ?: "—", Modifier.weight(0.18f), style = type.labelMd.tabularNumerals())
        Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterStart) {
            Switch(rule.draft.enabled, onToggle, enabled = enabled,
                modifier = Modifier.semantics { contentDescription = "Enable rule for ${rule.draft.displayName}" })
        }
    }
}

@Composable
internal fun RuleCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        CompositionLocalProvider(LocalInsideFinanceCard provides true) {
            Column(Modifier.padding(AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs), content = content)
        }
    }
}

@Composable
private fun RuleLabels(category: Category?, mode: String? = null) {
    val colors = LocalAppColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
        if (mode != null) StatusPill(mode, colors.surfaceContainerLow, colors.onSurfaceVariant)
        if (category != null) {
            val accent = PresetColor.fromKey(category.colorKey).resolve()
            StatusPill(category.name.categoryDisplayName(), accent.background, colors.onSurface)
        }
    }
}

@Composable
private fun RuleHelp(message: String) {
    Text(message, style = LocalAppTypography.current.bodySm, color = LocalAppColors.current.onSurfaceVariant,
        maxLines = 3, overflow = TextOverflow.Ellipsis)
}
