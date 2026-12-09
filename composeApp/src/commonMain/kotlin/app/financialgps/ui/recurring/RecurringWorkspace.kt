package app.financialgps.ui.recurring

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.*
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

internal enum class RecurringWorkspaceFilter(val label: String) {
    BILLS("Bills"), INCOME("Income"), TRANSFERS("Transfers"), SUGGESTIONS("Suggestions"), INACTIVE("Inactive");

    companion object {
        fun forSeries(series: RecurringSeries): RecurringWorkspaceFilter = when (series.status) {
            RecurringStatus.SUGGESTED -> SUGGESTIONS
            RecurringStatus.PAUSED, RecurringStatus.INACTIVE, RecurringStatus.COMPLETED -> INACTIVE
            RecurringStatus.ACTIVE -> when (series.type) {
                TransactionType.EXPENSE -> BILLS
                TransactionType.INCOME -> INCOME
                TransactionType.TRANSFER -> TRANSFERS
            }
        }
    }
}

internal data class RecurringInspectorState(val schedule: List<RecurringOccurrence>, val history: List<RecurringOccurrence>, val next: RecurringItem?)

internal fun recurringInspector(series: RecurringSeries, occurrences: List<RecurringOccurrence>): RecurringInspectorState {
    val sorted = occurrences.filter { it.seriesId == series.id }.sortedBy { it.date }
    val (open, history) = sorted.partition { it.status.isOpen }
    val active = series.status == RecurringStatus.ACTIVE
    return RecurringInspectorState(
        if (active) open else emptyList(), history,
        open.firstOrNull()?.takeIf { active }?.let { RecurringItem(series, it) },
    )
}

@Composable
internal fun ColumnScope.RecurringWorkspace(
    data: FinanceScreenData, initialId: String?, masked: Boolean, busy: Boolean, error: String?,
    onBack: () -> Unit, onAdd: () -> Unit, onEdit: (RecurringSeries) -> Unit,
    onStatus: (RecurringSeries, RecurringStatus) -> Unit, onDelete: (String) -> Unit,
    onScan: () -> Unit, onClean: () -> Unit, onOpen: (RecurringItem) -> Unit, onUndo: (String) -> Unit,
    onConfirm: (RecurringItem) -> Unit, onSkip: (RecurringItem) -> Unit,
    controls: @Composable () -> Unit, installmentContent: (@Composable () -> Unit)?, showRegular: Boolean,

) {
    var requestedId by rememberSaveable(initialId) { mutableStateOf(initialId) }
    var requestedFilter by rememberSaveable { mutableStateOf(RecurringWorkspaceFilter.BILLS) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val plans = data.snapshot.recurringSeries.filter { it.installment == null }
    val requested = plans.firstOrNull { it.id == requestedId }
    val filter = requested?.let(RecurringWorkspaceFilter::forSeries) ?: requestedFilter
    LaunchedEffect(filter) { requestedFilter = filter }
    val visible = plans.filter { RecurringWorkspaceFilter.forSeries(it) == filter }
    val ids = visible.map { it.id }
    val selectedId = workspaceSelectionId(ids, requestedId)
    val selected = visible.firstOrNull { it.id == selectedId }
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current

    WorkspaceKeyboardActions { action ->
        when (action) {
            KeyboardAction.NEW_TRANSACTION -> { onAdd(); true }
            KeyboardAction.NEXT_ROW, KeyboardAction.PREVIOUS_ROW -> if (selectedId == null) false else {
                requestedId = workspaceSelectionId(ids, selectedId, if (action == KeyboardAction.NEXT_ROW) 1 else -1)
                true
            }
            KeyboardAction.EDIT -> if (selected == null) false else { onEdit(selected); true }
            else -> false
        }
    }

    ScreenHeader("Recurring", onBack)
    if (error != null) SetupError(error)
    controls()
    if (!showRegular) {
        WorkspaceLink("Add Installment Plan", onAdd, "N", Res.drawable.ph_plus, enabled = !busy)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) { installmentContent?.invoke() }
        return
    }

    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceLink("Add", onAdd, "N", Res.drawable.ph_plus, enabled = !busy)
                WorkspaceLink("Scan History", onScan, enabled = !busy)
                WorkspaceLink("Clean Up Stale", onClean, enabled = !busy)
            }
            installmentContent?.invoke()
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RecurringWorkspaceFilter.entries.forEach { tab ->
                    val suggestions = plans.count { it.status == RecurringStatus.SUGGESTED }
                    val label = if (tab == RecurringWorkspaceFilter.SUGGESTIONS && suggestions > 0) "${tab.label} ($suggestions)" else tab.label
                    ChoiceChip(label, filter == tab, enabled = true, minWidth = 44.dp, horizontalPadding = 8.dp) {
                        requestedId = null
                        requestedFilter = tab
                    }
                }
            }
            if (plans.isEmpty() && installmentContent == null) {
                MascotEmptyState(MascotEmptyContext.RECURRING, onAction = onAdd, enabled = !busy)
            } else if (visible.isEmpty()) {
                SingleLineText("No ${filter.label.lowercase()} to show", style = type.bodySm, color = colors.onSurfaceVariant)
            }
            for (series in visible) key(series.id) {
                SeriesListRow(series, data, masked, selectedId == series.id) { requestedId = series.id }
            }
        }
        VerticalDivider(color = colors.outlineVariant)
        if (selected == null) {
            Box(Modifier.weight(0.58f).fillMaxHeight().padding(12.dp), contentAlignment = Alignment.TopStart) {
                if (plans.isNotEmpty()) SingleLineText("Select a series to see its schedule", style = type.bodyMd, color = colors.onSurfaceVariant)
            }
        } else key(selected.id) {
            val inspector = remember(selected, data.snapshot.recurringOccurrences) {
                recurringInspector(selected, data.snapshot.recurringOccurrences)
            }
            LazyColumn(Modifier.weight(0.58f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    SeriesInspectorHeader(selected, data, inspector.next, masked, busy,
                        onEdit = { onEdit(selected) },
                        onToggle = { status -> requestedId = selected.id; onStatus(selected, status) },
                        onDelete = { deleteId = selected.id }, onConfirm = onConfirm, onSkip = onSkip)
                }
                item { SingleLineText("Upcoming Schedule", style = type.titleMd) }
                if (inspector.schedule.isEmpty()) item {
                    SingleLineText("No upcoming occurrences", style = type.bodySm, color = colors.onSurfaceVariant)
                } else {
                    item { OccurrenceTableHeader() }
                    items(inspector.schedule, key = { it.id }) { occurrence ->
                        OccurrenceRow(occurrence, masked, onClick = { onOpen(RecurringItem(selected, occurrence)) })
                    }
                }
                item { SingleLineText("Occurrence History", style = type.titleMd) }
                if (inspector.history.isEmpty()) item {
                    SingleLineText("No completed occurrences", style = type.bodySm, color = colors.onSurfaceVariant)
                } else {
                    item { OccurrenceTableHeader() }
                    items(inspector.history, key = { it.id }) { occurrence ->
                        val canUndo = occurrence.status == OccurrenceStatus.PAID && occurrence.autoRecorded && occurrence.transactionId != null
                        OccurrenceRow(occurrence, masked, onUndo = if (canUndo && !busy) ({ onUndo(occurrence.id) }) else null)
                    }
                }
            }
        }
    }

    val deleteSeries = plans.firstOrNull { it.id == deleteId }
    if (deleteSeries != null) {
        AdaptiveSheetOrDialog(true, { deleteId = null }, paneLabel = "Delete recurring series") {
            ScreenHeader("Delete recurring series?", { deleteId = null })
            Text("Delete the schedule and occurrence history for ${deleteSeries.title}.",
                style = type.bodyMd)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryAction("Cancel", { deleteId = null }, Modifier.weight(1f))
                DestructiveButton("Delete", { deleteId = null; onDelete(deleteSeries.id) }, Modifier.weight(1f), enabled = !busy)
            }
        }
    }
}

@Composable
private fun SeriesListRow(series: RecurringSeries, data: FinanceScreenData, masked: Boolean, selected: Boolean, onSelect: () -> Unit) {
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    FinanceCard(Modifier.fillMaxWidth().clip(AppShapes.card()).workspaceRow(selected, card = true).clickable(onClick = onSelect),
        padding = 8.dp, spacing = 4.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RecurringCategoryBubble(series, data)
            Column(Modifier.weight(1f)) {
                SingleLineText(series.title, style = type.labelLg)
                SingleLineText("Next due ${series.nextDue.shortLabel()}", style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusPill(series.schedule.cadence.label, colors.surfaceContainerLow, colors.onSurfaceVariant)
            StatusPill(if (series.mode == RecurringMode.MANUAL_CONFIRM) "1-Tap" else "Auto",
                colors.primaryContainer, colors.onPrimaryContainer)
        }
        PrivacyAmountText(series.amount, masked, Modifier.fillMaxWidth(), style = type.labelMd, textAlign = TextAlign.End)
    }
}

@Composable
private fun SeriesInspectorHeader(
    series: RecurringSeries, data: FinanceScreenData, next: RecurringItem?, masked: Boolean, busy: Boolean,
    onEdit: () -> Unit, onToggle: (RecurringStatus) -> Unit, onDelete: () -> Unit,
    onConfirm: (RecurringItem) -> Unit, onSkip: (RecurringItem) -> Unit,
) = FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        RecurringCategoryBubble(series, data)
        SingleLineText(series.title, Modifier.weight(1f), style = type.titleMd)
    }
    StatusPill(series.status.name.lowercase().replaceFirstChar(Char::uppercase), colors.surfaceContainerLow, colors.onSurfaceVariant)
    PrivacyAmountText(series.amount, masked, Modifier.fillMaxWidth(), style = type.headlineMd)
    val category = data.categories[series.categoryId]?.name?.categoryDisplayName()
    val wallet = data.accounts[series.walletId]?.details?.name.orEmpty()
    val destination = data.accounts[series.destinationId]?.details?.name
    SeriesFact("Wallet", if (destination == null) wallet else "$wallet → $destination")
    category?.let { SeriesFact("Category", it) }
    SeriesFact("Schedule", "${series.schedule.cadence.label} · ${series.mode.label}")
    val schedule = series.schedule
    schedule.dayOfMonth?.let { SeriesFact("Day of month", it.toString()) }
    schedule.dayOfWeek?.let {
        SeriesFact("Day of week", DayOfWeek.entries[it - 1].name.lowercase().replaceFirstChar(Char::uppercase))
    }
    if (schedule.weekend != RecurringWeekend.NONE) SeriesFact("Weekend adjustment", schedule.weekend.label)
    SeriesFact("Reminder", when (series.reminderDays) {
        -1 -> "Off"
        0 -> "Due day"
        1 -> "1 day before"
        else -> "${series.reminderDays} days before"
    })
    if (series.status == RecurringStatus.ACTIVE) SeriesFact("Next due", dateWithYear(next?.occurrence?.date ?: series.nextDue))
    series.lastPaid?.let { SeriesFact("Last paid", dateWithYear(it)) }
    series.endDate?.let { SeriesFact("Ends", dateWithYear(it)) }
    if (series.variable && !masked) {
        val range = listOfNotNull(series.minimum, series.maximum).distinct().joinToString(" – ") { it.formatIdr() }
        if (range.isNotEmpty()) SeriesFact("Observed amounts", range)
    }
    series.notes?.let { Text(it, style = type.bodySm, color = colors.onSurfaceVariant) }

    if (next != null) {
        HorizontalDivider(color = colors.outlineVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkspaceLink("Confirm Next", { onConfirm(next) }, enabled = !busy)
            WorkspaceLink("Skip Next", { onSkip(next) }, enabled = !busy)
        }
    }
    HorizontalDivider(color = colors.outlineVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WorkspaceLink(if (series.status == RecurringStatus.SUGGESTED) "Review suggestion" else "Edit", onEdit, "E", enabled = !busy)
        when (series.status) {
            RecurringStatus.ACTIVE -> WorkspaceLink("Pause", { onToggle(RecurringStatus.PAUSED) }, enabled = !busy)
            RecurringStatus.PAUSED, RecurringStatus.INACTIVE ->
                WorkspaceLink("Resume", { onToggle(RecurringStatus.ACTIVE) }, enabled = !busy)
            RecurringStatus.SUGGESTED -> WorkspaceLink("Dismiss", { onToggle(RecurringStatus.INACTIVE) }, enabled = !busy)
            RecurringStatus.COMPLETED -> Unit
        }
        WorkspaceLink("Delete", onDelete, enabled = !busy)
    }
}

@Composable
private fun SeriesFact(label: String, value: String) {
    if (value.isBlank()) return
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleLineText(label, Modifier.weight(0.35f), color = colors.onSurfaceVariant, style = typography.labelSm)
        Text(value, Modifier.weight(0.65f), style = typography.labelMd.tabularNumerals())
    }
}

@Composable
private fun OccurrenceTableHeader() {
    val type = LocalAppTypography.current
    val muted = LocalAppColors.current.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleLineText("Date", Modifier.weight(0.35f), style = type.labelSm, color = muted)
        SingleLineText("Status", Modifier.weight(0.26f), style = type.labelSm, color = muted)
        SingleLineText("Amount", Modifier.weight(0.39f), style = type.labelSm, color = muted, textAlign = TextAlign.End)
    }
}

@Composable
private fun OccurrenceRow(
    occurrence: RecurringOccurrence, masked: Boolean, onClick: (() -> Unit)? = null, onUndo: (() -> Unit)? = null,
) = FinanceCard(Modifier.fillMaxWidth(), padding = 8.dp, spacing = 4.dp) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val clickable = if (onClick == null) Modifier else Modifier.workspaceRow(false).clickable(onClick = onClick)
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).then(clickable),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val tint = when (occurrence.status) {
            OccurrenceStatus.OVERDUE -> colors.onErrorContainer
            OccurrenceStatus.DUE_TODAY -> colors.onWarningContainer
            OccurrenceStatus.PAID -> colors.onSuccessContainer
            else -> colors.onSurfaceVariant
        }
        SingleLineText(dateWithYear(occurrence.date), Modifier.weight(0.35f), style = type.labelSm.tabularNumerals())
        SingleLineText(occurrence.status.label, Modifier.weight(0.26f), style = type.labelSm, color = tint)
        PrivacyAmountText(occurrence.actual ?: occurrence.expected, masked, Modifier.weight(0.39f),
            style = type.labelMd, textAlign = TextAlign.End)
    }
    onUndo?.let { WorkspaceLink("Undo", it) }
}

private fun dateWithYear(date: LocalDate) = "${date.shortLabel()} ${date.year}"
