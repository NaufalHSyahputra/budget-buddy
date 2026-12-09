package app.financialgps.ui.recurring

import app.financialgps.ui.navigation.workspaceRow
import app.financialgps.ui.navigation.workspaceSelection

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrows_clockwise
import app.financialgps.resources.ph_dots_three_outline
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.theme.*
import kotlinx.datetime.daysUntil

private enum class RecurringTab(val label: String, val title: String, val type: TransactionType?) {
    BILLS("Bills", "Bills & Subscriptions", TransactionType.EXPENSE),
    INCOME("Income", "Recurring Income", TransactionType.INCOME),
    TRANSFERS("Transfers", "Transfers", TransactionType.TRANSFER),
    INACTIVE("Inactive", "Inactive", null),
}

@Composable
internal fun RecurringScreen(
    data: FinanceScreenData, masked: Boolean, busy: Boolean, onBack: () -> Unit,
    onAdd: () -> Unit, onEdit: (RecurringSeries) -> Unit,
    onStatus: (RecurringSeries, RecurringStatus) -> Unit,
    onScan: () -> Unit, onClean: () -> Unit, onOpen: (RecurringItem) -> Unit, onUndo: (String) -> Unit,
    controls: @Composable () -> Unit, installmentContent: (@Composable () -> Unit)?, showRegular: Boolean,

) {
    var menu by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(RecurringTab.BILLS) }
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    ScreenHeader("Recurring", onBack) {
        SecondaryAction("Add", onAdd, icon = Res.drawable.ph_plus, enabled = !busy, tonal = true)
        Box {
            HeaderButton(Res.drawable.ph_dots_three_outline, "Recurring options") { menu = !busy }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Scan History") }, { menu = false; onScan() })
                DropdownMenuItem({ Text("Clean Up Stale") }, { menu = false; onClean() })
            }
        }
    }
    controls()
    if (!showRegular) {
        installmentContent?.invoke()
        return
    }
    val regular = data.snapshot.recurringSeries.filter { it.installment == null }
    val patterns = regular.filter { it.status == RecurringStatus.SUGGESTED }
    val plans = regular.filter {
        if (tab.type == null) it.status == RecurringStatus.INACTIVE || it.status == RecurringStatus.PAUSED
        else it.type == tab.type && it.status == RecurringStatus.ACTIVE
    }
    val visibleSeries = patterns + plans
    val selection = workspaceSelection(visibleSeries.map { it.id },
        onEdit = { id -> visibleSeries.firstOrNull { it.id == id }?.let(onEdit) })
    if (patterns.isNotEmpty()) {
        SectionHeading("Detected patterns")
        for (pattern in patterns) {
            FinanceCard(Modifier.fillMaxWidth().workspaceRow(pattern.id == selection, card = true)) {
                SeriesHeading(pattern, data, masked)
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    SecondaryAction("Confirm", { onEdit(pattern) }, Modifier.weight(1f), enabled = !busy, tonal = true)
                    SecondaryAction("Dismiss", { onStatus(pattern, RecurringStatus.INACTIVE) }, Modifier.weight(1f), enabled = !busy)
                }
            }
        }
    }
    SegmentedPillRow(RecurringTab.entries, tab, { tab = it }, RecurringTab::label, groupLabel = "Recurring types")
    SectionHeading(tab.title)
    if (regular.isEmpty() && installmentContent == null) {
        MascotEmptyState(MascotEmptyContext.RECURRING, onAction = onAdd, enabled = !busy)
    } else if (plans.isEmpty()) {
        SingleLineText(if (tab == RecurringTab.INACTIVE) "Paused and inactive series appear here." else "No recurring entries in this tab.",
            style = typography.bodySm, color = colors.onSurfaceVariant)
    }
    for (series in plans) key(series.id) {
        var expanded by remember { mutableStateOf(false) }
        val occurrences = data.snapshot.recurringOccurrences.filter { it.seriesId == series.id }
        val open = occurrences.firstOrNull { it.status.isOpen }
        FinanceCard(Modifier.fillMaxWidth().workspaceRow(series.id == selection, card = true)) {
            SeriesHeading(series, data, masked)
            if (series.status == RecurringStatus.ACTIVE && open != null) {
                SecondaryAction(open.status.label, { onOpen(RecurringItem(series, open)) }, enabled = !busy, tonal = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SecondaryAction("Edit", { onEdit(series) }, Modifier.weight(1f), enabled = !busy)
                val active = series.status == RecurringStatus.ACTIVE
                SecondaryAction(if (active) "Pause" else "Resume", {
                    onStatus(series, if (active) RecurringStatus.PAUSED else RecurringStatus.ACTIVE)
                }, Modifier.weight(1f), enabled = !busy)
                SecondaryAction(if (expanded) "Hide history" else "History", { expanded = !expanded }, Modifier.weight(1.2f))
            }
            if (expanded) {
                val history = occurrences.filterNot { it.status.isOpen }.asReversed()
                if (history.isEmpty()) SingleLineText("No completed occurrences", style = typography.bodySm, color = colors.onSurfaceVariant)
                for (item in history) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SingleLineText("${item.status.label} · ${item.date.shortLabel()}", style = typography.labelMd)
                        PrivacyAmountText(item.actual ?: item.expected, masked, style = typography.labelSm)
                    }
                    if (item.autoRecorded && item.transactionId != null && item.status == OccurrenceStatus.PAID) {
                        SecondaryAction("Undo", { onUndo(item.id) }, enabled = !busy)
                    }
                }
            }
        }
    }
    installmentContent?.invoke()
}

@Composable
private fun SeriesHeading(series: RecurringSeries, data: FinanceScreenData, masked: Boolean) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        RecurringCategoryBubble(series, data)
        Column(Modifier.weight(1f)) {
            SingleLineText(series.title, style = typography.titleMd)
            val schedule = if (series.status == RecurringStatus.ACTIVE || series.status == RecurringStatus.SUGGESTED)
                "${series.cadenceLabel()} · Due ${series.nextDue.shortLabel()}" else series.status.name.lowercase().replaceFirstChar(Char::uppercase)
            SingleLineText(schedule, style = typography.labelSm, color = colors.onSurfaceVariant)
        }
        PrivacyAmountText(series.amount, masked, style = typography.labelMd, modifier = Modifier.weight(0.7f))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        WalletPickerBadge(data.accounts[series.walletId])
        Column(Modifier.weight(1f)) {
            SingleLineText(data.accounts[series.walletId]?.details?.name.orEmpty(), style = typography.labelMd)
            StatusPill(series.mode.label, colors.surfaceContainerLow, colors.onSurfaceVariant)
        }
        val low = series.minimum
        val high = series.maximum
        if (series.variable && low != null && high != null && !masked) {
            FittedNumberText("${low.formatIdr()} – ${high.formatIdr()}", Modifier.weight(1f), style = typography.labelSm)
        }
    }
}

private fun RecurringSeries.cadenceLabel() = schedule.cadence.label

@Composable
internal fun RecurringCategoryBubble(series: RecurringSeries, data: FinanceScreenData) {
    val category = data.categories[series.categoryId]
    if (category == null) PastelIconBubble(Res.drawable.ph_arrows_clockwise, PresetColor.SAPPHIRE)
    else CategoryBubble(category)
}

@Composable
internal fun ProjectedRecurring(
    data: FinanceScreenData, masked: Boolean, enabled: Boolean, onOpen: (RecurringItem) -> Unit,
    onConfirm: (RecurringItem) -> Unit, onSkip: (RecurringItem) -> Unit,
) {
    val items = data.openRecurring.filter { data.today.daysUntil(it.occurrence.date) <= 14 }
    if (items.isEmpty()) return
    var show by remember { mutableStateOf(true) }
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SingleLineText("Projected (Next 14 Days)", Modifier.weight(1f), style = typography.titleMd)
            SecondaryAction(if (show) "Hide" else "Show", { show = !show }, enabled = enabled)
        }
        if (show) for (item in items) key(item.occurrence.id) {
            FormDivider()
            Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClickLabel = "Edit occurrence") { onOpen(item) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                RecurringCategoryBubble(item.series, data)
                Column(Modifier.weight(1f)) {
                    SingleLineText(item.series.title, style = typography.labelLg)
                    SingleLineText(item.occurrence.date.shortLabel(), style = typography.labelSm, color = colors.onSurfaceVariant)
                }
                WalletPickerBadge(data.accounts[item.series.walletId])
                PrivacyAmountText(item.occurrence.expected, masked, Modifier.weight(0.8f), style = typography.labelMd)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                verticalAlignment = Alignment.CenterVertically) {
                val status = item.occurrence.status
                val (fill, ink) = when (status) {
                    OccurrenceStatus.DUE_TODAY -> colors.warningContainer to colors.onWarningContainer
                    OccurrenceStatus.OVERDUE -> colors.errorContainer to colors.onErrorContainer
                    else -> colors.primaryContainer to colors.onPrimaryContainer
                }
                StatusPill(status.label, fill, ink)
                SecondaryAction("Confirm", { onConfirm(item) }, Modifier.weight(1f), enabled = enabled, tonal = true)
                if (item.series.installment == null) SecondaryAction("Skip", { onSkip(item) }, Modifier.weight(1f), enabled = enabled)
            }
        }
    }
}
