package app.financialgps.ui.budgets

import app.financialgps.ui.components.MascotEmptyContext
import app.financialgps.ui.components.MascotEmptyState

import app.financialgps.ui.navigation.workspaceRow
import app.financialgps.ui.navigation.workspaceSelection

import androidx.compose.ui.text.style.TextAlign
import app.financialgps.ui.components.FittedNumberText
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.BudgetLifecycle
import app.financialgps.domain.BudgetSchedule
import app.financialgps.domain.BudgetType
import app.financialgps.domain.CycleFrequency
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.resources.ph_pencil_simple
import app.financialgps.domain.BudgetStatus
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.TransactionType
import app.financialgps.domain.formatIdr
import app.financialgps.ui.components.DeleteHeaderButton
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceBadge
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SegmentedPillRow
import app.financialgps.ui.components.StatusPill
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.CategoryBubble
import app.financialgps.ui.components.displayLabel
import app.financialgps.ui.navigation.BudgetSummary
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.navigation.compareRatios
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.GroupedLedger
import kotlinx.datetime.daysUntil

@Composable
internal fun BudgetCard(summary: BudgetSummary, masked: Boolean = false, keyboardSelected: Boolean = false, onClick: (() -> Unit)? = null) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val progress = summary.progress
    val usage = progress.spentAmount.toDouble() / progress.effectiveLimit
    val label = when (progress.status) {
        BudgetStatus.SAFE -> colors.onSuccessContainer
        BudgetStatus.WARNING -> colors.onWarningContainer
        BudgetStatus.OVERSPENT -> colors.onErrorContainer
    }
    val modifier = if (onClick == null) Modifier else Modifier.clip(AppShapes.card()).clickable(onClick = onClick)
    fun money(amount: Long, plus: Boolean = false) = if (masked) MaskedIdr else amount.formatIdr(plus)
    FinanceCard(modifier.fillMaxWidth().workspaceRow(keyboardSelected, card = true), padding = AppSpacing.md, spacing = AppSpacing.sm) {
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryBubble(summary.category)
            Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SingleLineText(summary.category.name.categoryDisplayName(), style = typography.titleMd)
                FinanceBadge(summary.periodLabel())
            }
            val usageLabel = if (progress.status == BudgetStatus.OVERSPENT) "Over"
                else percentLabel(progress.spentAmount, progress.effectiveLimit)
            StatusPill(usageLabel, colors.surfaceContainerLow, label)
        }
        ProgressBar(usage.toFloat(), progress.status.barColor())
        FittedNumberText(
            "${money(progress.spentAmount)} / ${money(progress.effectiveLimit)}",
            Modifier.fillMaxWidth(), style = typography.labelMd,
        )
        if (progress.rolloverAmount > 0L) {
            StatusPill(money(progress.rolloverAmount, plus = true), colors.successContainer, colors.onSuccessContainer)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            val period = when (progress.lifecycle) {
                BudgetLifecycle.UPCOMING -> "Starts ${progress.period.start.dateLabel()}"
                BudgetLifecycle.EXPIRED -> "Expired · ${progress.period.endInclusive.dateLabel()}"
                BudgetLifecycle.ACTIVE -> progress.period.displayLabel()
            }
            SingleLineText(period, Modifier.weight(0.48f).padding(end = AppSpacing.md), style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
            val remaining = progress.remainingAmount
            FittedNumberText(
                if (remaining < 0L) "${money(-remaining)} over budget" else "${money(remaining)} left",
                Modifier.weight(0.52f), style = typography.labelSm, textAlign = TextAlign.End,
                color = if (remaining < 0L) colors.onErrorContainer else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun BudgetStatus.barColor(): Color {
    val colors = LocalAppColors.current
    return when (this) {
        BudgetStatus.SAFE -> colors.success
        BudgetStatus.WARNING -> colors.warning
        BudgetStatus.OVERSPENT -> colors.error
    }
}

internal fun BudgetSummary.periodLabel(): String = when (val schedule = stored.budget.schedule) {
    is BudgetSchedule.OneTime -> {
        val days = schedule.period.start.daysUntil(schedule.period.endInclusive) + 1
        "One-Time · $days ${if (days == 1) "Day" else "Days"}"
    }
    is BudgetSchedule.Repeated -> when (schedule.frequency) {
        CycleFrequency.PAYDAY -> "Payday · ${ordinal(checkNotNull(schedule.paydayRule).day)}"
        CycleFrequency.CUSTOM -> "Every ${schedule.customDays} days"
        else -> schedule.frequency.label()
    }
}

internal fun ordinal(day: Int): String {
    val suffix = if (day % 100 in 11..13) "th" else when (day % 10) {
        1 -> "st"
        2 -> "nd"
        3 -> "rd"
        else -> "th"
    }
    return "$day$suffix"
}

@Composable
internal fun ProgressBar(fraction: Float, color: Color, trackColor: Color = LocalAppColors.current.surfaceContainerLow) {
    val progress = fraction.coerceIn(0f, 1f)
    Box(
        Modifier.fillMaxWidth().height(8.dp).clip(AppShapes.pill)
            .background(trackColor)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
    ) {
        Box(Modifier.fillMaxWidth(progress).height(8.dp).background(color, AppShapes.pill))
    }
}

internal fun percentLabel(amount: Long, limit: Long): String {
    val whole = amount / limit
    val remainder = amount % limit
    var low = 0
    var high = 100
    while (low + 1 < high) {
        val candidate = (low + high) / 2
        if (compareRatios(remainder, limit, candidate.toLong(), 100L) >= 0) low = candidate
        else high = candidate
    }
    val wholeLabel = if (whole == 0L) "" else whole.toString()
    val fraction = if (whole == 0L) low.toString() else low.toString().padStart(2, '0')
    return "$wholeLabel$fraction%"
}

@Composable
internal fun BudgetsScreen(
    data: FinanceScreenData,
    selected: BudgetType,
    onType: (BudgetType) -> Unit,
    onCreate: () -> Unit,
    onBudget: (Long) -> Unit,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit = {},
    masked: Boolean = false,
    onAddEvent: () -> Unit,
    onEvent: (String) -> Unit,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    var showExpired by remember { mutableStateOf(false) }
    fun forType(type: BudgetType) = data.budgets.filter {
        (it.stored.budget.schedule is BudgetSchedule.Repeated) == (type == BudgetType.REPEATED)
    }
    ScreenHeader("Budgets", onBack) { SecondaryAction("New Budget", onCreate, icon = Res.drawable.ph_plus) }
    DailySpendingCard(data, masked)
    SegmentedPillRow(
        BudgetType.entries, selected, onType,
        { "${it.label()} (${forType(it).count { budget -> budget.progress.lifecycle != BudgetLifecycle.EXPIRED }})" },
        Modifier.fillMaxWidth(), groupLabel = "Budget type",
    )
    val budgets = forType(selected)
    val active = budgets.filter { it.progress.lifecycle == BudgetLifecycle.ACTIVE }
    val upcoming = budgets.filter { it.progress.lifecycle == BudgetLifecycle.UPCOMING }.sortedBy { it.progress.period.start }
    val expired = budgets.filter { it.progress.lifecycle == BudgetLifecycle.EXPIRED }.sortedByDescending { it.progress.period.endInclusive }
    val selection = workspaceSelection((active + upcoming + expired.takeIf { showExpired }.orEmpty())
        .map { it.stored.id }, onEdit)
    if (data.budgets.isEmpty()) {
        MascotEmptyState(MascotEmptyContext.BUDGETS, onAction = onCreate)
    } else if (active.isEmpty()) {
        Text("No active ${selected.label().lowercase()} budgets.", style = typography.bodyMd, color = colors.onSurfaceVariant)
    }
    active.forEach { summary -> BudgetCard(summary, keyboardSelected = summary.stored.id == selection, onClick = { onBudget(summary.stored.id) }) }
    if (upcoming.isNotEmpty()) Text("Upcoming", style = typography.titleMd)
    upcoming.forEach { summary -> BudgetCard(summary, keyboardSelected = summary.stored.id == selection, onClick = { onBudget(summary.stored.id) }) }
    if (expired.isNotEmpty()) {
        SecondaryAction(
            if (showExpired) "Hide Expired Budgets (${expired.size})" else "Expired Budgets (${expired.size})",
            { showExpired = !showExpired }, Modifier.fillMaxWidth(),
        )
        if (showExpired) expired.forEach { summary -> BudgetCard(summary, keyboardSelected = summary.stored.id == selection, onClick = { onBudget(summary.stored.id) }) }
    }
    AddedBudgetSection(data, masked, onAddEvent, onEvent)
}

@Composable
internal fun BudgetDetail(
    data: FinanceScreenData,
    id: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onEntry: (LedgerEntry) -> Unit,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val budget = data.budgets.firstOrNull { it.stored.id == id }
    ScreenHeader("Budget Details", onBack) {
        if (budget != null) {
            HeaderButton(Res.drawable.ph_pencil_simple, "Edit Budget", onEdit)
            DeleteHeaderButton("Delete Budget", enabled = true, onDelete)
        }
    }
    if (budget == null) return
    BudgetCard(budget)
    val progress = budget.progress
    budget.stored.budget.revisions.firstOrNull { it.effectiveOn > data.today }?.let { change ->
        FinanceCard(Modifier.fillMaxWidth(), containerColor = colors.primaryContainer, spacing = AppSpacing.xs) {
            SingleLineText("Next cycle · ${change.effectiveOn.dateLabel()}", style = typography.labelMd.tabularNumerals())
            FittedNumberText(
                "${change.terms.baseLimit.formatIdr()} limit · Carryover ${if (change.terms.rolloverEnabled) "on" else "off"}",
                Modifier.fillMaxWidth(), style = typography.bodyMd,
            )
        }
    }
    Text("Budget Transactions", style = typography.titleMd, modifier = Modifier.padding(top = AppSpacing.xs))
    val range = progress.period.inTimeZone(data.zone)
    GroupedLedger(
        if (progress.lifecycle == BudgetLifecycle.UPCOMING) emptyList() else data.snapshot.ledger.filter {
            it.details.type == TransactionType.EXPENSE && it.details.categoryId == budget.category.id && it.details.transactionAt in range
        },
        data, onEntry,
    )
}
