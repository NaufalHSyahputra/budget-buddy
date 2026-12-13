package app.financialgps.ui.budgets

import androidx.compose.foundation.layout.padding
import app.financialgps.ui.components.FittedNumberText
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrows_clockwise
import app.financialgps.resources.ph_calendar_check
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.BudgetSummary
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import kotlin.time.Instant

internal fun CycleFrequency.label() = name.lowercase().replaceFirstChar(Char::uppercase)
internal fun BudgetType.label() = if (this == BudgetType.REPEATED) "Repeated" else "One-Time"

private fun OneTimeDuration.label() = when (this) {
    OneTimeDuration.DAY -> "1 Day"
    OneTimeDuration.WEEK -> "1 Week"
    OneTimeDuration.MONTH -> "1 Month"
    OneTimeDuration.CUSTOM -> "Custom"
}

@Composable
internal fun BudgetTypeSheet(onClose: () -> Unit, onAdded: () -> Unit, onSelect: (BudgetType) -> Unit) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    AdaptiveSheetOrDialog(true, onClose, paneLabel = "New Budget") {
        ScreenHeader("New Budget") { HeaderButton(Res.drawable.ph_x, "Close", onClose) }
        BudgetType.entries.forEach { type ->
            val repeated = type == BudgetType.REPEATED
            FinanceCard(Modifier.fillMaxWidth().clip(AppShapes.card()).clickable { onSelect(type) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                    PastelIconBubble(
                        painterResource(if (repeated) Res.drawable.ph_arrows_clockwise else Res.drawable.ph_calendar_check),
                        if (repeated) PresetColor.INDIGO else PresetColor.TEAL,
                    )
                    Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                        Text("${type.label()} Budget", style = typography.titleMd)
                        Text(
                            if (repeated) "Resets on a schedule. Carry unused budget forward if you choose."
                            else "Tracks spending for a fixed date range.",
                            style = typography.bodySm, color = colors.onSurfaceVariant,
                        )
                    }
                    FinanceIcon(Res.drawable.ph_caret_right, 16.dp, colors.onSurfaceVariant)
                }
            }
        }
        SecondaryAction("Added-Only Budget", onAdded, Modifier.fillMaxWidth())

    }
}

@Composable
internal fun ColumnScope.NewBudgetForm(
    type: BudgetType,
    data: FinanceScreenData,
    paydayRule: PaydayRule,
    saving: Boolean,
    error: String?,
    onBack: () -> Unit,
    initialCategoryId: Long? = null,
    initialBudget: Budget? = null,
    onSave: (Budget) -> Unit,
) {
    var category by remember { mutableStateOf(initialCategoryId) }
    var digits by remember { mutableStateOf(initialBudget?.initialTerms?.baseLimit?.toString().orEmpty()) }
    var start by remember { mutableStateOf(initialBudget?.schedule?.start ?: data.today) }
    var fixedEnd by remember { mutableStateOf((initialBudget?.schedule as? BudgetSchedule.OneTime)?.period?.endInclusive ?: data.today) }
    var frequency by remember { mutableStateOf((initialBudget?.schedule as? BudgetSchedule.Repeated)?.frequency ?: CycleFrequency.MONTHLY) }
    var duration by remember { mutableStateOf<OneTimeDuration?>(null) }
    var custom by remember { mutableStateOf("") }
    var rollover by remember { mutableStateOf(false) }
    var choosingDate by remember { mutableStateOf<BudgetDate?>(null) }
    val repeated = type == BudgetType.REPEATED
    val customNeeded = if (repeated) frequency == CycleFrequency.CUSTOM else duration == OneTimeDuration.CUSTOM
    val days = custom.toIntOrNull()?.takeIf { it > 0 }
    val end = if (!repeated && duration != null) {
        val selection = checkNotNull(duration)
        if (selection == OneTimeDuration.CUSTOM && days == null) null
        else runCatching { BudgetSchedule.OneTime.from(start, selection, days).period.endInclusive }.getOrNull()
    } else fixedEnd
    val schedule = if (repeated) {
        if (customNeeded && days == null) null else BudgetSchedule.Repeated(
            start, frequency, days.takeIf { customNeeded }, paydayRule.takeIf { frequency == CycleFrequency.PAYDAY },
        ).takeIf { runCatching { BudgetEngine.periodFor(it, start).endInclusive.year in 1..9999 }.getOrDefault(false) }
    } else end?.takeIf { it >= start && it.year in 1..9999 }?.let { BudgetSchedule.OneTime(DateRange(start, it)) }

    val options = data.snapshot.categories.filter { option ->
        option.type == CategoryType.EXPENSE && data.budgets.none { existing ->
            existing.category.id == option.id && (
                existing.progress.lifecycle == BudgetLifecycle.ACTIVE ||
                    schedule?.overlaps(existing.stored.budget.schedule) == true
                )
        }
    }
    val chosen = options.firstOrNull { it.id == category }
    val amount = digits.toLongOrNull()?.takeIf { it > 0L }
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    ScreenHeader("New ${type.label()} Budget", onBack)
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
            PickerRow("Category", chosen?.name?.categoryDisplayName(),
                options.map { it.id to it.name.categoryDisplayName() }, { category = it }, !saving,
                leading = { CategoryBubble(chosen) },
                optionIcon = { id -> CategoryBubble(data.categories[id]) })
            if (options.isEmpty()) Text("No expense categories are available for this budget period.", style = typography.bodySm)
            else if (category != null && chosen == null) {
                Text("Choose an expense category without a Budget for these dates.", color = colors.onErrorContainer, style = typography.bodySm)
            }
        }
        FinanceCard(Modifier.fillMaxWidth()) {
            RupiahField(if (repeated) "Budget Limit" else "Total Budget Limit", digits, { digits = it }, !saving)
        }

        FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
            if (repeated) {
                FieldLabel("Cycle Frequency")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                ) {
                    CycleFrequency.entries.forEach { option ->
                        BudgetOption(option.label(), option == frequency, !saving) {
                            frequency = option
                        }
                    }
                }
                if (frequency == CycleFrequency.PAYDAY) {
                    Text(
                        "Uses Global Payday Date · ${PaydayCycleEngine.cycleFor(data.today, paydayRule).displayLabel()}",
                        style = typography.bodySm, color = colors.onSurfaceVariant,
                    )
                }
            } else {
                FieldLabel("Active Period")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                ) {
                    OneTimeDuration.entries.forEach { option ->
                        BudgetOption(option.label(), option == duration, !saving) { duration = option }
                    }
                }
            }

            if (customNeeded) {
                FieldLabel("Days")
                WalletTextField(custom, {
                    if (it.length <= 10 && it.all { char -> char in '0'..'9' }) custom = it
                }, "Days", Modifier.fillMaxWidth(), "e.g. 14", !saving, keyboardType = KeyboardType.Number)
                if (custom.isNotEmpty() && (days == null || schedule == null)) {
                    Text("Enter a positive number of days within the supported date range.", style = typography.bodySm, color = colors.onErrorContainer)
                }
            }
            SelectionRow("Start Date", start.dateLabel(), !saving) { choosingDate = BudgetDate.START }
            if (!repeated) SelectionRow("End Date", end?.dateLabel(), !saving) { choosingDate = BudgetDate.END }
        }

        if (repeated) RolloverCard(rollover, { rollover = it }, !saving)
        else Text("This budget expires after the end date.", style = typography.bodySm, color = colors.onSurfaceVariant)

        if (digits.isNotEmpty() && amount == null) SetupError("Enter a positive whole-Rupiah budget limit.")
        error?.let { SetupError(it) }
    }
    PrimaryButton(
        if (saving) "Saving…" else "Create Budget",
        onClick = { onSave(Budget(checkNotNull(chosen).id, checkNotNull(schedule), BudgetTerms(checkNotNull(amount), repeated && rollover))) },
        modifier = Modifier.fillMaxWidth(), enabled = !saving && chosen != null && schedule != null && amount != null,
    )
    choosingDate?.let { field ->
        BudgetCalendar(
            selected = if (field == BudgetDate.START) start else end ?: start,
            earliest = start.takeIf { field == BudgetDate.END },
            onClose = { choosingDate = null },
            onDate = {
                if (field == BudgetDate.START) {
                    start = it
                    fixedEnd = maxOf(fixedEnd, it)
                } else {
                    fixedEnd = it
                    duration = null
                }
                choosingDate = null
            },
        )
    }
}

@Composable
internal fun ColumnScope.EditBudgetForm(
    summary: BudgetSummary,
    today: LocalDate,
    saving: Boolean,
    error: String?,
    onBack: () -> Unit,
    onSave: (BudgetTerms) -> Unit,
    onDelete: () -> Unit,
) {
    val budget = summary.stored.budget
    val progress = summary.progress
    val pending = budget.revisions.firstOrNull { it.effectiveOn > today }
    val current = budget.termsOn(progress.period.start)
    val editable = pending?.terms ?: current
    val repeated = budget.schedule is BudgetSchedule.Repeated
    var digits by remember(summary.stored.id) { mutableStateOf(editable.baseLimit.toString()) }
    var rollover by remember(summary.stored.id) { mutableStateOf(editable.rolloverEnabled) }
    val terms = digits.toLongOrNull()?.takeIf { it > 0L }?.let { BudgetTerms(it, repeated && rollover) }
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    ScreenHeader("Edit Budget", onBack) { DeleteHeaderButton("Delete Budget", !saving, onDelete) }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                PastelIconBubble(painterResource(CategoryIcon.fromKey(summary.category.iconKey).resource), PresetColor.fromKey(summary.category.colorKey))
                Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
                    SingleLineText(summary.category.name.categoryDisplayName(), style = typography.titleMd)
                    Text("Budget category", style = typography.bodySm, color = colors.onSurfaceVariant)
                }
                FinanceBadge(summary.periodLabel())
            }
            FittedNumberText("Cycle spent · ${progress.spentAmount.formatIdr()} / ${progress.effectiveLimit.formatIdr()}", Modifier.fillMaxWidth(),
                style = typography.bodySm.tabularNumerals())
            SingleLineText(progress.period.displayLabel(), style = typography.bodySm, color = colors.onSurfaceVariant)
            ProgressBar((progress.spentAmount.toDouble() / progress.effectiveLimit).toFloat(), progress.status.barColor())
        }
        FinanceCard(Modifier.fillMaxWidth()) { RupiahField("Budget Limit", digits, { digits = it }, !saving) }
        if (repeated) {
            RolloverCard(rollover, { rollover = it }, !saving)
            if (progress.lifecycle == BudgetLifecycle.ACTIVE) {
                val next = BudgetEngine.periodFor(budget.schedule, today).endInclusive.plusDays(1)
                FinanceCard(Modifier.fillMaxWidth(), containerColor = colors.primaryContainer) {
                    Text("Changes take effect on ${next.dateLabel()}, when the next cycle starts.", style = typography.bodyMd)
                }
            }
        }
        if (terms == null && digits.isNotEmpty()) SetupError("Enter a positive whole-Rupiah budget limit.")
        error?.let { SetupError(it) }
    }
    PrimaryButton(
        if (saving) "Saving…" else "Save Changes", { onSave(checkNotNull(terms)) },
        Modifier.fillMaxWidth(), enabled = !saving && terms != null && terms != editable,
    )
}

@Composable
internal fun DeleteBudgetSheet(summary: BudgetSummary, saving: Boolean, error: String?, onClose: () -> Unit, onDelete: () -> Unit) {
    val typography = LocalAppTypography.current
    AdaptiveSheetOrDialog(true, { if (!saving) onClose() }, paneLabel = "Delete Budget") {
        Text("Delete Budget?", style = typography.titleMd)
        Text("Remove the budget for ${summary.category.name.categoryDisplayName()}? Its transactions will stay in your history.", style = typography.bodyMd)
        error?.let { SetupError(it) }
        DestructiveButton("Delete Budget", onDelete, Modifier.fillMaxWidth(), enabled = !saving)
        SecondaryAction("Cancel", onClose, Modifier.fillMaxWidth(), enabled = !saving)
    }
}

@Composable
private fun RolloverCard(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean) {
    val typography = LocalAppTypography.current
    FinanceCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SingleLineText("Carry over unused Budget", style = typography.labelLg)
                Text("Add what’s left to the next cycle.", style = typography.bodySm, color = LocalAppColors.current.onSurfaceVariant)
            }
            Switch(checked, onChange, enabled = enabled, modifier = Modifier.semantics { contentDescription = "Carry over unused Budget" })
        }
    }
}

@Composable
private fun BudgetOption(label: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val colors = LocalAppColors.current
    androidx.compose.material3.FilterChip(
        selected, onSelect, { SingleLineText(label, style = LocalAppTypography.current.labelMd) }, enabled = enabled,
        shape = AppShapes.pill,
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
            selectedContainerColor = colors.primaryContainer, selectedLabelColor = colors.onPrimaryContainer,
        ),
    )
}

private enum class BudgetDate { START, END }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetCalendar(selected: LocalDate, earliest: LocalDate?, onClose: () -> Unit, onDate: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = selected.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(),
        yearRange = minOf(1900, selected.year)..maxOf(2100, selected.year),
    )
    val date = state.selectedDateMillis?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date }
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClick = { date?.let(onDate) }, enabled = date != null && (earliest == null || date >= earliest)) {
                Text("Apply")
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    ) { DatePicker(state) }
}

private fun BudgetSchedule.overlaps(other: BudgetSchedule): Boolean {
    val end = (this as? BudgetSchedule.OneTime)?.period?.endInclusive
    val otherEnd = (other as? BudgetSchedule.OneTime)?.period?.endInclusive
    return (end == null || end >= other.start) && (otherEnd == null || otherEnd >= start)
}

internal fun LocalDate.dateLabel() = "${shortLabel()} $year"
