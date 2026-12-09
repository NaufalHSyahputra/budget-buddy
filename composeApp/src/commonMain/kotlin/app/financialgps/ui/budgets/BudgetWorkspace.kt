package app.financialgps.ui.budgets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_caret_left
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.*
import kotlinx.coroutines.launch

private data class WorkspaceBudgetHealth(
    val caps: Long, val spent: Long, val projected: Long,
    val cycleSpent: Long, val unbudgeted: List<Pair<Category, Long>>,
)

private fun FinanceScreenData.budgetHealth(): WorkspaceBudgetHealth {
    val active = budgets.filter { it.progress.lifecycle == BudgetLifecycle.ACTIVE }
    val budgeted = active.mapTo(mutableSetOf()) { it.category.id }
    val totals = mutableMapOf<Long, Long>()
    val span = cycle.inTimeZone(zone)
    for (entry in snapshot.ledger) {
        val row = entry.details
        val category = categories[row.categoryId] ?: continue
        if (row.type == TransactionType.EXPENSE && row.transactionAt in span && !category.isSystem &&
            ReportsAnalyticsEngine.includesBudgetExpense(entry, category)) {
            totals[category.id] = addIdr(totals[category.id] ?: 0, row.amount)
        }
    }
    return WorkspaceBudgetHealth(
        active.fold(0L) { sum, row -> addIdr(sum, row.progress.effectiveLimit) },
        active.fold(0L) { sum, row -> addIdr(sum, row.progress.spentAmount) },
        active.fold(0L) { sum, row ->
            val period = row.progress.period
            val elapsed = DateRange(period.start, today).dayCount
            val prediction = runCatching { scaleReportAmount(row.progress.spentAmount, period.dayCount, elapsed) }
                .getOrDefault(Long.MAX_VALUE)
            sum + minOf(Long.MAX_VALUE - sum, prediction)
        },
        totals.values.fold(0L, ::addIdr),
        totals.filterKeys { it !in budgeted }.entries.sortedByDescending { it.value }.map { categories.getValue(it.key) to it.value },
    )
}

@Composable
internal fun ColumnScope.BudgetWorkspace(
    data: FinanceScreenData, kind: BudgetType, onKind: (BudgetType) -> Unit, masked: Boolean,
    busy: Boolean, error: String?, onBack: () -> Unit, onNew: () -> Unit, onDetails: (Long) -> Unit,
    onSetLimit: (Long) -> Unit, onSaveLimit: (Long, Long, () -> Unit) -> Unit, onCopy: (() -> Unit) -> Unit,
    onAddEvent: () -> Unit, onEvent: (String) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val health = remember(data) { data.budgetHealth() }
    val all = data.budgets
    var keyword by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Long?>(null) }
    var showExpired by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    val search = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val rows = all.filter {
        ((it.stored.budget.schedule is BudgetSchedule.Repeated) == (kind == BudgetType.REPEATED)) &&
            (showExpired || it.progress.lifecycle != BudgetLifecycle.EXPIRED) &&
            it.category.name.categoryDisplayName().contains(keyword.trim(), ignoreCase = true)
    }
    val copies = remember(data) { all.count {
        BudgetEngine.copyPreviousCycleTerms(it.stored.budget, data.cycle, data.today) != it.stored.budget
    } }
    fun edit(id: Long) {
        if (busy) return
        if (rows.firstOrNull { it.stored.id == id }?.progress?.lifecycle == BudgetLifecycle.EXPIRED) onDetails(id)
        else { selected = id; editing = id }
    }
    FinanceWorkspaceKeys(rows.map { it.stored.id }, selected, { selected = it; editing = null },
        onNew = onNew, onSearch = { editing = null; search.requestFocus() }, onEdit = ::edit,
        onEscape = {
            when {
                editing != null -> { editing = null; focus.clearFocus(); true }
                keyword.isNotBlank() -> { keyword = ""; focus.clearFocus(); true }
                else -> false
            }
        })
    ScreenHeader("Budgets", onBack) {
        WorkspaceLink("Add Budget", onNew, "N", Res.drawable.ph_plus, enabled = !busy)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        for (option in BudgetType.entries) ChoiceChip(option.label(), kind == option, !busy) {
            onKind(option)
            editing = null
        }
        WorkspaceLink("Copy Previous Cycle Budgets", { copying = true }, enabled = !busy && copies > 0)
        if (kind == BudgetType.ONE_TIME && all.any { it.progress.lifecycle == BudgetLifecycle.EXPIRED }) {
            WorkspaceLink(if (showExpired) "Hide Expired" else "Show Expired", { showExpired = !showExpired })
        }
    }
    error?.takeIf { !copying }?.let { SetupError(it) }
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(0.68f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WalletTextField(keyword, { keyword = it }, "Search budgets", Modifier.fillMaxWidth().focusRequester(search),
                "Search budgets", true, trailing = { ShortcutKeycap("F") })
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val tableWidth = maxOf(maxWidth, 520.dp)
                val narrow = tableWidth > maxWidth
                val tableScroll = rememberScrollState()
                val scrollStep = with(LocalDensity.current) { (maxWidth * 0.8f).roundToPx() }.coerceAtLeast(1)
                val scope = rememberCoroutineScope()
                Column(Modifier.fillMaxSize()) {
                    if (narrow) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        WorkspaceLink("Previous Columns", {
                            scope.launch { tableScroll.animateScrollTo((tableScroll.value - scrollStep).coerceAtLeast(0)) }
                        }, icon = Res.drawable.ph_caret_left, enabled = tableScroll.canScrollBackward)
                        WorkspaceLink("More Columns", {
                            scope.launch { tableScroll.animateScrollTo((tableScroll.value + scrollStep).coerceAtMost(tableScroll.maxValue)) }
                        }, icon = Res.drawable.ph_caret_right, enabled = tableScroll.canScrollForward)
                    }
                    val scroll = if (narrow) Modifier.horizontalScroll(tableScroll) else Modifier
                    Box(Modifier.fillMaxWidth().weight(1f).then(scroll)) {
                        Column(Modifier.width(tableWidth).fillMaxHeight().verticalScroll(rememberScrollState())) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                WideBudgetColumns { label, modifier, align ->
                                    SingleLineText(label, modifier, style = type.labelSm, color = colors.onSurfaceVariant, textAlign = align)
                                }
                            }
                            if (rows.isEmpty()) {
                                SingleLineText("No matching budgets", Modifier.padding(8.dp), style = type.bodyMd, color = colors.onSurfaceVariant)
                            }
                            rows.forEach { summary -> key(summary.stored.id) {
                                val id = summary.stored.id
                                HorizontalDivider(color = colors.outlineVariant)
                                AllocationRow(summary, data.today, masked, id == selected, id == editing, busy,
                                    onSelect = { selected = id; if (editing != id) editing = null },
                                    onEdit = { edit(id) }, onCancel = { editing = null; focus.clearFocus() },
                                    onSave = { limit -> onSaveLimit(id, limit) { editing = null; focus.clearFocus() } })
                            } }
                        }
                    }
                }
            }
        }
        VerticalDivider(color = colors.outlineVariant)
        Column(Modifier.weight(0.32f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DailySpendingCard(data, masked)
            FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
                Text("Cycle Budget Summary", style = type.titleMd)
                SingleLineText(data.cycle.displayLabel(), style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
                WorkspaceBudgetAmount("Total budgeted", health.caps, masked)
                WorkspaceBudgetAmount("Spent against budgets", health.spent, masked)
                if (health.caps > 0 && !masked) {
                    val status = if (health.spent > health.caps) BudgetStatus.OVERSPENT else if (health.spent >= health.caps - health.caps / 5) BudgetStatus.WARNING else BudgetStatus.SAFE
                    ProgressBar((health.spent.coerceAtMost(health.caps).toDouble() / health.caps).toFloat(), status.barColor())
                    SingleLineText(percentLabel(health.spent, health.caps), style = type.labelSm.tabularNumerals())
                }
                WorkspaceBudgetAmount("Projected spending", health.projected, masked)
                if (health.caps > 0 && !masked) {
                    val over = health.projected > health.caps
                    SingleLineText(if (over) "Projected over budget" else "On pace", style = type.labelSm,
                        color = if (over) colors.onErrorContainer else colors.onSuccessContainer)
                }
                HorizontalDivider(color = colors.outlineVariant)
                WorkspaceBudgetAmount("All cycle spending", health.cycleSpent, masked)
                val days = DateRange(data.today, data.cycle.endInclusive).dayCount
                SingleLineText("$days days left", style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
            }
            FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
                Text("Unbudgeted Categories", style = type.titleMd)
                if (health.unbudgeted.isEmpty()) {
                    Text("No unbudgeted spending this cycle", style = type.bodySm, color = colors.onSurfaceVariant)
                } else {
                    WorkspaceBudgetAmount("Unbudgeted spending", health.unbudgeted.fold(0L) { sum, item -> addIdr(sum, item.second) }, masked)
                    health.unbudgeted.forEach { (category, amount) ->
                        HorizontalDivider(color = colors.outlineVariant)
                        WorkspaceBudgetAmount(category.name.categoryDisplayName(), amount, masked)
                        WorkspaceLink("Set Limit", { onSetLimit(category.id) }, icon = Res.drawable.ph_plus, enabled = !busy)
                    }
                }
            }
        }
    }
    if (copying) {
        AdaptiveSheetOrDialog(true, { if (!busy) copying = false }, "Copy Previous Cycle Budgets", bottomPadding = 16.dp) {
            ScreenHeader("Copy Previous Cycle Budgets", { if (!busy) copying = false })
            Text("Restore last cycle’s limits and rollover settings for $copies repeating budgets. Future limits stay scheduled.", style = type.bodyMd)
            error?.let { SetupError(it) }
            PrimaryButton("Copy Limits", { onCopy { copying = false } }, Modifier.fillMaxWidth(), enabled = !busy && copies > 0)
            AddedBudgetSection(data, masked, onAddEvent, onEvent)
        }
    }
}

@Composable
private fun RowScope.WideBudgetColumns(cell: @Composable (String, Modifier, TextAlign) -> Unit) {
    cell("Category", Modifier.weight(0.24f), TextAlign.Start)
    cell("Spent", Modifier.weight(0.14f), TextAlign.End)
    cell("Budget Limit", Modifier.weight(0.19f), TextAlign.End)
    cell("Remaining", Modifier.weight(0.15f), TextAlign.End)
    cell("Daily Pace", Modifier.weight(0.14f), TextAlign.End)
    cell("Utilization", Modifier.weight(0.14f), TextAlign.End)
}

@Composable
private fun AllocationRow(
    summary: BudgetSummary, today: kotlinx.datetime.LocalDate, masked: Boolean, selected: Boolean,
    editing: Boolean, busy: Boolean, onSelect: () -> Unit, onEdit: () -> Unit, onCancel: () -> Unit, onSave: (Long) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val progress = summary.progress
    val category = summary.category
    var digits by remember(editing, progress.baseLimit, masked) { mutableStateOf(if (masked) "" else progress.baseLimit.toString()) }
    val field = remember { FocusRequester() }
    LaunchedEffect(editing) {
        if (editing) { withFrameNanos { }; field.requestFocus() }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).workspaceRow(selected)
        .clickable(enabled = !busy, onClick = onSelect).padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        WideBudgetColumns { label, modifier, align ->
            when (label) {
                "Category" -> Row(modifier, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PastelIconBubble(CategoryIcon.fromKey(category.iconKey).resource, PresetColor.fromKey(category.colorKey), size = 28.dp)
                    Column(Modifier.weight(1f)) {
                        SingleLineText(category.name.categoryDisplayName(), style = type.labelMd)
                        SingleLineText(summary.periodLabel(), style = type.labelSm, color = colors.onSurfaceVariant)
                    }
                }
                "Budget Limit" -> if (editing) {
                    WalletTextField(digits, { normalizeRupiahInput(it, false)?.let { value -> digits = value } },
                        "Budget limit", modifier.focusRequester(field).onPreviewKeyEvent {
                            if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                                Key.Enter, Key.NumPadEnter -> { if (!busy) digits.toLongOrNull()?.takeIf { value -> value > 0 }?.let(onSave); true }
                                Key.Escape -> { if (!busy) onCancel(); true }
                                else -> false
                            }
                        }, "0", !busy, KeyboardType.Number, rupiah = true)
                } else Column(modifier.clickable(enabled = !busy, onClick = onEdit), horizontalAlignment = Alignment.End) {
                    DetailBudgetAmount(progress.baseLimit, masked, Modifier.fillMaxWidth(), align)
                    if (progress.rolloverAmount > 0L && !masked) {
                        SingleLineText("Includes rollover in utilization", style = type.labelSm, color = colors.onSurfaceVariant, textAlign = align)
                    }
                }
                "Spent" -> DetailBudgetAmount(progress.spentAmount, masked, modifier, align)
                "Remaining" -> DetailBudgetAmount(progress.remainingAmount, masked, modifier, align)
                "Daily Pace" -> {
                    val remaining = DateRange(maxOf(today, progress.period.start).coerceAtMost(progress.period.endInclusive), progress.period.endInclusive).dayCount
                    if (progress.lifecycle == BudgetLifecycle.ACTIVE) DetailBudgetAmount(progress.remainingAmount.coerceAtLeast(0L) / remaining, masked, modifier, align)
                    else SingleLineText("—", modifier, style = type.labelSm, textAlign = align, color = colors.onSurfaceVariant)
                }
                else -> Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.End) {
                    if (progress.lifecycle == BudgetLifecycle.ACTIVE && !masked) {
                        val fraction = progress.spentAmount.coerceAtMost(progress.effectiveLimit).toDouble() / progress.effectiveLimit
                        ProgressBar(fraction.toFloat(), progress.status.barColor())
                        SingleLineText(percentLabel(progress.spentAmount, progress.effectiveLimit), style = type.labelSm.tabularNumerals())
                    } else SingleLineText(progress.lifecycle.name.lowercase().replaceFirstChar(Char::uppercase), style = type.labelSm)
                }
            }
        }
    }
}

@Composable
private fun DetailBudgetAmount(value: Long, masked: Boolean, modifier: Modifier, align: TextAlign) {
    PrivacyAmountText(value, masked, modifier, style = LocalAppTypography.current.labelSm, textAlign = align)
}

@Composable
private fun WorkspaceBudgetAmount(label: String, value: Long, masked: Boolean) {
    val type = LocalAppTypography.current
    SingleLineText(label, style = type.labelSm, color = LocalAppColors.current.onSurfaceVariant)
    PrivacyAmountText(value, masked, Modifier.fillMaxWidth(), style = type.labelLg)
}
