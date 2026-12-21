package app.financialgps.ui.budgets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

@Composable
internal fun DailySpendingCard(data: FinanceScreenData, masked: Boolean, onSettings: () -> Unit) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
        Text("Daily Safe-to-Spend", style = type.titleMd)
        when (val estimate = data.safeToSpend) {
            is app.financialgps.domain.SpendingEstimate.Unavailable -> {
                Text(estimate.reason, style = type.bodySm, color = colors.onSurfaceVariant)
                SecondaryAction("Spending settings", onSettings)
            }
            is app.financialgps.domain.SpendingEstimate.Daily -> {
                fun amount(value: Long) = if (masked) MaskedIdr else value.formatIdr()
                FittedNumberText("${amount(estimate.amountPerDay)} / day", Modifier.fillMaxWidth(), style = type.headlineMd)
                if (estimate.commitments.warnings.isNotEmpty()) Text("Estimate uses incomplete bill information", style = type.bodySm)
                SecondaryAction(if (expanded) "Hide breakdown" else "Show breakdown", { expanded = !expanded })
                if (expanded) {
                    val method = if (estimate.method == app.financialgps.domain.SafeToSpendMethod.AVAILABLE_CASH) "Available Cash" else "Budget-based"
                    Text("$method · ${estimate.days} days remaining", style = type.bodySm)
                    Text("${estimate.period.start.shortLabel()} – ${estimate.period.endInclusive.shortLabel()}", style = type.bodySm)
                    Text("Eligible balance ${amount(estimate.eligibleBalance)}", style = type.bodySm.tabularNumerals())
                    Text("Known commitments ${amount(estimate.commitments.amount)}", style = type.bodySm.tabularNumerals())
                    Text("Available cash ${amount(estimate.availableCash)}", style = type.bodySm.tabularNumerals())
                    if (estimate.availableCash < 0) Text("Known commitments exceed eligible cash", style = type.bodySm)
                    estimate.netBudget?.let { Text("Net budget ${amount(it)}", style = type.bodySm.tabularNumerals()) }
                    estimate.commitments.warnings.forEach { Text(it, style = type.bodySm) }
                    SecondaryAction("Spending settings", onSettings)
                }
            }
        }
    }
}

@Composable
internal fun AddedBudgetSection(data: FinanceScreenData, masked: Boolean, onAdd: () -> Unit, onOpen: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SingleLineText("Event & Added-Only Budgets", Modifier.weight(1f), style = LocalAppTypography.current.titleMd)
        SecondaryAction("Add", onAdd)
    }
    data.addedBudgets.forEach { progress ->
        AddedBudgetCard(progress, masked, Modifier.clickable { onOpen(progress.budget.id) })
    }
}

@Composable
private fun AddedBudgetCard(progress: AddedBudgetProgress, masked: Boolean, modifier: Modifier = Modifier) {
    val draft = progress.budget.draft
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val status = when {
        progress.spent > draft.limit -> BudgetStatus.OVERSPENT
        progress.spent >= draft.limit - draft.limit / 5 -> BudgetStatus.WARNING
        else -> BudgetStatus.SAFE
    }
    FinanceCard(modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SingleLineText(draft.title, Modifier.weight(1f), style = type.titleMd)
            FinanceBadge("Added-Only")
        }
        val range = when {
            draft.start != null && draft.end != null -> "${draft.start.shortLabel()} – ${draft.end.shortLabel()} ${draft.end.year}"
            draft.start != null -> "From ${draft.start.shortLabel()} ${draft.start.year}"
            draft.end != null -> "Until ${draft.end.shortLabel()} ${draft.end.year}"
            else -> "No date limit"
        }
        val count = progress.entries.size
        val transactionCount = if (count == 1) "1 transaction" else "$count transactions"
        SingleLineText("$range · $transactionCount", style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
        if (!masked) ProgressBar((progress.spent.coerceAtMost(draft.limit).toDouble() / draft.limit).toFloat(), status.barColor())
        FittedNumberText(if (masked) MaskedIdr else "${progress.spent.formatIdr()} / ${draft.limit.formatIdr()}",
            Modifier.fillMaxWidth(), style = type.labelMd)
    }
}

@Composable
internal fun AddedBudgetEditor(
    budget: AddedBudget?, today: LocalDate, saving: Boolean, error: String?, onClose: () -> Unit,
    initialDraft: AddedBudgetDraft? = null, onSave: (AddedBudgetDraft) -> Unit,
) {
    val initial = budget?.draft ?: initialDraft
    var title by remember(budget?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var digits by remember(budget?.id) { mutableStateOf(initial?.limit?.toString().orEmpty()) }
    var start by remember(budget?.id) { mutableStateOf(initial?.start) }
    var end by remember(budget?.id) { mutableStateOf(initial?.end) }
    var excluded by remember(budget?.id) { mutableStateOf(initial?.excludeFromCategoryBudgets ?: true) }
    val limit = digits.toLongOrNull() ?: 0L
    val startDate = start
    val endDate = end
    val valid = title.isNotBlank() && limit > 0 && (startDate == null || endDate == null || startDate <= endDate)
    AdaptiveSheetOrDialog(true, onClose, "Added-only budget") {
        ScreenHeader(if (budget == null) "New Added-Only Budget" else "Edit Added-Only Budget") {
            HeaderButton(Res.drawable.ph_x, "Close", onClose)
        }
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel("Budget name")
            WalletTextField(title, { title = it }, "Budget name", Modifier.fillMaxWidth(), "e.g. Bandung trip", !saving)
            RupiahField("Budget limit", digits, { digits = it }, !saving)
            DateField("Start date", start, today, !saving, onChange = { start = it })
            DateField("End date", end, today, !saving, onChange = { end = it })
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Exclude linked expenses from category budgets", Modifier.weight(1f), style = LocalAppTypography.current.bodyMd)
                Switch(excluded, { excluded = it }, enabled = !saving)
            }
            if (!valid && startDate != null && endDate != null && startDate > endDate) {
                SetupError("End date must follow the start date.")
            }
            error?.let { SetupError(it) }
        }
        PrimaryButton("Save budget", { onSave(AddedBudgetDraft(title, limit, startDate, endDate, excluded)) },
            Modifier.fillMaxWidth(), enabled = valid && !saving)
    }
}

@Composable
internal fun DateField(
    label: String, value: LocalDate?, today: LocalDate, enabled: Boolean, optional: Boolean = true, onChange: (LocalDate?) -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            SelectionRow(label, value?.let { "${it.shortLabel()} ${it.year}" }, enabled, onClick = { choosing = true })
        }
        if (optional && value != null) HeaderButton(Res.drawable.ph_x, "Clear $label") { if (enabled) onChange(null) }
    }
    if (choosing) BudgetCalendar(value ?: today, null, { choosing = false }) {
        choosing = false
        onChange(it)
    }
}

@Composable
internal fun AddedBudgetDetail(
    progress: AddedBudgetProgress, data: FinanceScreenData, masked: Boolean, saving: Boolean, error: String?,
    onBack: () -> Unit, onEdit: () -> Unit, onEntry: (LedgerEntry) -> Unit, onAssign: (Set<Long>, String?, () -> Unit) -> Unit,
    onDelete: () -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    ScreenHeader("Added-Only Budget", onBack)
    AddedBudgetCard(progress, masked)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryAction("Add Existing Transactions", { picking = true }, Modifier.weight(1f), enabled = !saving, tonal = true)
        SecondaryAction("Edit", onEdit, enabled = !saving)
        DeleteHeaderButton("Delete Budget", !saving) { confirmDelete = true }
    }
    error?.takeUnless { picking }?.let { SetupError(it) }
    if (progress.entries.isEmpty()) Text("Add expenses to track them here.", style = LocalAppTypography.current.bodyMd)
    progress.entries.forEach { entry ->
        BudgetTransactionRow(entry, data, masked, modifier = Modifier.clickable { onEntry(entry) }) {
            SecondaryAction("Remove", { onAssign(setOf(entry.id), null) {} }, enabled = !saving)
        }
    }
    if (picking) AddedBudgetBatchPicker(progress.budget, data, masked, saving, error, { picking = false }) { ids ->
        onAssign(ids, progress.budget.id) { picking = false }
    }
    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this budget?") }, text = { Text("Your transactions will stay in the ledger.") },
            confirmButton = { androidx.compose.material3.TextButton({ confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { androidx.compose.material3.TextButton({ confirmDelete = false }) { Text("Cancel") } })
    }
}

@Composable
private fun AddedBudgetBatchPicker(
    budget: AddedBudget, data: FinanceScreenData, masked: Boolean, saving: Boolean, error: String?,
    onClose: () -> Unit, onAssign: (Set<Long>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var start by remember { mutableStateOf<LocalDate?>(null) }
    var end by remember { mutableStateOf<LocalDate?>(null) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    val rows = data.snapshot.ledger.filter {
        val tx = it.details
        val date = tx.transactionAt.toLocalDateTime(data.zone).date
        val category = data.categories[tx.categoryId]
        tx.type == TransactionType.EXPENSE && tx.addedBudgetId != budget.id && tx.recurringId == null &&
            it.parentTransactionId == null && !it.countsAsDebtMovement && category?.isSystem == false &&
            budget.includes(date) && (start?.let { date >= it } ?: true) && (end?.let { date <= it } ?: true) &&
            listOfNotNull(tx.title, tx.note, category.name, data.accounts[tx.accountId]?.details?.name)
                .any { text -> text.contains(query.trim(), ignoreCase = true) }
    }
    AdaptiveSheetOrDialog(true, onClose, "Add Existing Transactions") {
        ScreenHeader("Add Existing Transactions") { HeaderButton(Res.drawable.ph_x, "Close", onClose) }
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WalletTextField(query, { query = it }, "Search expenses", Modifier.fillMaxWidth(), "Title, note, category, or wallet", !saving)
            DateField("From", start, data.today, !saving, onChange = { start = it })
            DateField("Until", end, data.today, !saving, onChange = { end = it })
            if (rows.isEmpty()) Text("No expenses match these filters.", style = LocalAppTypography.current.bodySm)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                items(rows, key = LedgerEntry::id) { entry ->
                    val checked = entry.id in selected
                    val toggle = { selected = if (checked) selected - entry.id else selected + entry.id }
                    BudgetTransactionRow(entry, data, masked, modifier = Modifier.clickable(enabled = !saving, onClick = toggle)) {
                        Checkbox(checked, { toggle() }, enabled = !saving)
                    }
                }
            }
            error?.let { SetupError(it) }
        }
        PrimaryButton("Add ${selected.size} selected", { onAssign(selected) }, Modifier.fillMaxWidth(),
            enabled = selected.isNotEmpty() && !saving)
    }
}

@Composable
private fun BudgetTransactionRow(
    entry: LedgerEntry, data: FinanceScreenData, masked: Boolean, modifier: Modifier = Modifier,
    action: @Composable () -> Unit,
) {
    val row = entry.details
    val type = LocalAppTypography.current
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        data.categories[row.categoryId]?.let { CategoryBubble(it) }
        Column(Modifier.weight(1f)) {
            SingleLineText(row.title ?: row.note ?: data.categories[row.categoryId]?.name ?: "Expense", style = type.labelLg)
            SingleLineText(row.transactionAt.toLocalDateTime(data.zone).date.shortLabel(), style = type.labelSm.tabularNumerals())
        }
        PrivacyAmountText(row.amount, masked, Modifier.weight(0.7f), style = type.labelMd)
        action()
    }
}

@Composable
internal fun AddedBudgetPicker(data: FinanceScreenData, date: Instant, selected: String?, enabled: Boolean, onSelect: (String?) -> Unit) {
    val budgets = data.snapshot.addedBudgets.filter { it.includes(date.toLocalDateTime(data.zone).date) }
    if (budgets.isEmpty() && selected == null) return
    PickerRow("Add to Budget", budgets.firstOrNull { it.id == selected }?.draft?.title ?: "None",
        listOf(0L to "None") + budgets.map { it.id.toLong() to it.draft.title },
        { onSelect(it.takeUnless { id -> id == 0L }?.toString()) }, enabled)
}
