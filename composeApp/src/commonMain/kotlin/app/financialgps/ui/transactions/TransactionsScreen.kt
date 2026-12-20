package app.financialgps.ui.transactions

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import app.financialgps.ui.navigation.LocalWorkspaceKeyboard
import app.financialgps.ui.navigation.RegisterWorkspaceModal
import app.financialgps.ui.navigation.ShortcutKeycap
import app.financialgps.ui.navigation.workspaceSelection
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.data.TransactionFilter
import app.financialgps.data.matchesKeyword
import app.financialgps.data.matchesReportScope
import app.financialgps.domain.categoryDisplayName
import app.financialgps.ui.components.FormDivider
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.TransactionType
import app.financialgps.domain.DateRange
import app.financialgps.resources.Res
import app.financialgps.resources.ph_sliders_horizontal
import app.financialgps.resources.ph_wallet
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.recurring.ProjectedRecurring
import app.financialgps.domain.RecurringItem
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private enum class HistoryType(val type: TransactionType?) {
    ALL(null), EXPENSE(TransactionType.EXPENSE), INCOME(TransactionType.INCOME), TRANSFER(TransactionType.TRANSFER);
    fun label() = type?.label() ?: "All"
}

internal data class HistoryFilters(
    val keyword: String = "",
    val type: TransactionType? = null,
    val wallet: Long? = null,
    val category: Long? = null,
    val dates: DateRange? = null,
    val report: ReportLedgerFilter? = null,
) {
    fun toQuery(zone: TimeZone) = TransactionFilter(
        dates?.inTimeZone(zone), wallet, category, type, keyword.trim().ifEmpty { null },
        categoryIds = report?.categoryIds, debtId = report?.debtId, reportCashflowOnly = report?.cashflowOnly == true,
        categoryReviewOnly = report?.categoryReview == true,
    )
}

internal fun transactionEmptyContext(filters: HistoryFilters, currentCycle: DateRange, projectedOnly: Boolean = false): MascotEmptyContext {
    val browsing = filters.copy(keyword = filters.keyword.trim(), dates = filters.dates.takeUnless { it == currentCycle })
    return if (projectedOnly || browsing != HistoryFilters()) MascotEmptyContext.TRANSACTION_FILTERS
        else MascotEmptyContext.TRANSACTIONS
}

internal data class ReportLedgerFilter(
    val label: String,
    val categoryIds: Set<Long>? = null,
    val debtId: String? = null,
    val cashflowOnly: Boolean = false,
    val categoryReview: Boolean = false,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.TransactionsScreen(
    data: FinanceScreenData,
    filters: HistoryFilters,
    onFilters: (HistoryFilters) -> Unit,
    onEntry: (LedgerEntry) -> Unit,
    onAdd: () -> Unit,
    onMarkReviewed: ((Long) -> Unit)? = null,
    reviewPending: Boolean = false,
    masked: Boolean = false,
    onOccurrence: (RecurringItem) -> Unit = {},
    onConfirmOccurrence: (RecurringItem) -> Unit = {},
    onSkipOccurrence: (RecurringItem) -> Unit = {},
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val keyword = filters.keyword
    val kind = HistoryType.entries.first { it.type == filters.type }
    val dates = filters.dates
    var showFilters by remember { mutableStateOf(false) }
    var calendar by remember { mutableStateOf<CalendarMode?>(null) }
    val activeCategory = filters.category?.let(data.categories::get)?.takeUnless { it.isHidden }
    val walletId = filters.wallet?.takeIf { it in data.accounts }
    val walletOptions = listOf(0L to "All Wallets") + data.snapshot.accounts.map { it.id to it.details.name }
    fun chooseWallet(id: Long) = onFilters(filters.copy(wallet = id.takeUnless { it == 0L }))
    val query = keyword.trim()
    val selectedDates = dates
    val rows = remember(data, filters, walletId, activeCategory, query) {
        val filter = filters.toQuery(data.zone)
        val source = filters.report?.debtId?.let { id -> data.snapshot.debts.firstOrNull { it.id == id }?.sourceTransactionId }
        data.snapshot.ledger.filter { entry ->
            val row = entry.details
            (kind.type == null || entry.ledgerType == kind.type) &&
                (walletId == null || row.accountId == walletId || row.toAccountId == walletId) &&
                (activeCategory == null || row.categoryId == activeCategory.id) &&
                (filter.period == null || row.transactionAt in filter.period) &&
                entry.matchesReportScope(filter, data.categories[row.categoryId], source, data.snapshot.reviewedTransactions) &&
                entry.matchesKeyword(query, { data.accounts[it]?.details?.name }, { data.categories[it]?.name })
        }
    }
    val cashflow = remember(rows, data, walletId) { data.ledgerCashflow(rows, walletId) }

    val workspace = LocalWorkspaceKeyboard.current != null
    val search = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val days = remember(rows, data.zone) { rows.groupBy { it.details.transactionAt.toLocalDateTime(data.zone).date } }
    val showProjected = filters.copy(keyword = query) == HistoryFilters()
    val selection = workspaceSelection(
        rows.map { it.id },
        onEdit = { id -> rows.firstOrNull { it.id == id }?.let(onEntry) },
        onSearch = { search.requestFocus() },
        onClear = {
            focus.clearFocus()
            if (keyword.isNotEmpty()) onFilters(filters.copy(keyword = ""))
            keyword.isNotEmpty()
        },
    )
    val historyList = rememberLazyListState()
    LaunchedEffect(selection, days, showProjected) {
        if (selection != null) {
            val day = rows.firstOrNull { it.id == selection }?.details?.transactionAt?.toLocalDateTime(data.zone)?.date
            val index = days.keys.indexOf(day)
            val itemKey = "entries:$day"
            if (index >= 0 && historyList.layoutInfo.visibleItemsInfo.none { it.key == itemKey }) {
                historyList.scrollToItem(2 + 2 * index + if (showProjected) 1 else 0)
            }
        }
    }

    ScreenHeader("Transactions") {
        HeaderButton(Res.drawable.ph_sliders_horizontal, "Transaction filters") { showFilters = true }
    }
    filters.report?.let { report ->
        FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.sm, containerColor = colors.surfaceContainerLow) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = AppSpacing.sm)) {
                    SingleLineText(report.label, style = typography.labelLg)
                    selectedDates?.let { SingleLineText(it.displayLabel(), style = typography.labelSm, color = colors.onSurfaceVariant) }
                }
                TextButton(onClick = { onFilters(HistoryFilters(keyword = keyword)) }) { SingleLineText("Clear filters", style = typography.labelMd) }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WalletTextField(
            keyword, { onFilters(filters.copy(keyword = it)) }, "Search transactions",
            Modifier.weight(1f).padding(end = AppSpacing.md).focusRequester(search),
            "Search transactions", enabled = true,
            trailing = if (keyword.isNotEmpty()) ({
                InlineClearButton("Clear search") { onFilters(filters.copy(keyword = "")) }
            }) else if (workspace) ({ ShortcutKeycap("F") }) else null,
        )
        ChoiceMenu(walletOptions, ::chooseWallet) { open ->
            HeaderButton(Res.drawable.ph_wallet, "Filter by wallet", open)
        }
    }
    SegmentedPillRow(HistoryType.entries, kind, {
        val category = activeCategory?.takeIf { option -> it == HistoryType.ALL || option.type.name == it.type?.name }?.id
        onFilters(filters.copy(type = it.type, category = category,
            report = filters.report.takeUnless { report -> report?.cashflowOnly == true && it.type != filters.type }))
    }, HistoryType::label, groupLabel = "Transaction type filter")
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = historyList, verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
                        Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            FieldLabel("Money in")
                            PrivacyAmountText(cashflow.income, false, showPlus = true, color = colors.onSuccessContainer)
                        }
                        Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            FieldLabel("Money out")
                            PrivacyAmountText(-cashflow.expense, false, color = colors.onErrorContainer)
                        }
                    }
                }
                if (filters.report == null && (walletId != null || activeCategory != null || selectedDates != null)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                        walletId?.let { id -> SecondaryAction(data.accounts.getValue(id).details.name + " ×", { onFilters(filters.copy(wallet = null)) }, Modifier.widthIn(max = 140.dp), tonal = true) }
                        activeCategory?.let { SecondaryAction(it.name.categoryDisplayName() + " ×", { onFilters(filters.copy(category = null)) }, Modifier.widthIn(max = 140.dp), tonal = true) }
                        selectedDates?.let { SecondaryAction(it.displayLabel() + " ×", { onFilters(filters.copy(dates = null)) }, tonal = true) }
                    }
                }
            }
        }
        if (showProjected) item("projected-recurring") {
            ProjectedRecurring(data, masked, !reviewPending, onOccurrence, onConfirmOccurrence, onSkipOccurrence)
        }
        if (rows.isEmpty()) item {
            val empty = transactionEmptyContext(filters, data.cycle)
            MascotEmptyState(empty, onAction = if (empty == MascotEmptyContext.TRANSACTIONS) onAdd else ({ onFilters(HistoryFilters()) }))
        }
        ledgerHistory(days, data, walletId, onEntry, onMarkReviewed.takeIf { filters.report?.categoryReview == true },
            reviewPending, selection)
    }

    if (showFilters) AppBottomSheet(true, { showFilters = false }, paneLabel = "Filter Transactions") {
        Text("Filter Transactions", style = typography.titleMd)
        FinanceCard(Modifier.fillMaxWidth(), spacing = 0.dp) {
            PickerRow("Wallet", data.accounts[walletId]?.details?.name ?: "All Wallets",
                walletOptions, ::chooseWallet)
            val options = data.snapshot.categories.filter { !it.isHidden && (kind.type == null || it.type.name == kind.type?.name) }
            if (kind.type != TransactionType.TRANSFER) {
                FormDivider()
                PickerRow("Category", activeCategory?.name?.categoryDisplayName() ?: "All categories",
                    listOf(0L to "All categories") + options.map { it.id to it.name.categoryDisplayName() },
                    { onFilters(filters.copy(category = it.takeUnless { id -> id == 0L },
                        report = filters.report.takeUnless { it?.cashflowOnly == true })) })
            }
        }
        SingleLineText(dates?.displayLabel() ?: "All Dates", style = typography.labelLg)
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            SecondaryAction("Choose Day", { showFilters = false; calendar = CalendarMode.DAY })
            SecondaryAction("Date Range", { showFilters = false; calendar = CalendarMode.RANGE })
        }
        if (dates != null || walletId != null || activeCategory != null || filters.report != null) {
            SecondaryAction("Clear Filters", { onFilters(HistoryFilters(keyword = keyword)) })
        }
        PrimaryButton("Done", { showFilters = false }, Modifier.fillMaxWidth())
    }
    calendar?.let { mode ->
        HistoryCalendar(mode, dates, { calendar = null }) {
            onFilters(filters.copy(dates = it))
            calendar = null
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.ledgerHistory(
    days: Map<LocalDate, List<LedgerEntry>>,
    data: FinanceScreenData,
    walletId: Long?,
    onEntry: (LedgerEntry) -> Unit,
    onMarkReviewed: ((Long) -> Unit)?,
    reviewPending: Boolean,
    selection: Long?,
) {
    days.forEach { (day, entries) ->
        stickyHeader(key = day.toString()) {
            LedgerDateHeader(
                day, data, data.ledgerCashflow(entries, walletId).net,
                Modifier.background(LocalAppColors.current.surface).padding(vertical = AppSpacing.sm),
            )
        }
        item(key = "entries:$day") {
            LedgerRows(entries, data, onEntry, walletId = walletId, onMarkReviewed = onMarkReviewed,
                reviewPending = reviewPending, keyboardSelection = selection)
        }
    }
}

internal enum class CalendarMode { DAY, RANGE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryCalendar(
    mode: CalendarMode, dates: DateRange?, onClose: () -> Unit,
    lastAllowed: LocalDate? = null, onSelect: (DateRange) -> Unit,
) {
    RegisterWorkspaceModal(onClose)
    val start = dates?.start?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds()
    val end = dates?.endInclusive?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds()
    if (mode == CalendarMode.DAY) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = start)
        DatePickerDialog(
            onDismissRequest = onClose,
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { onSelect(DateRange(it.toCalendarDate(), it.toCalendarDate())) }
                }, enabled = picker.selectedDateMillis != null) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
        ) { DatePicker(picker) }
    } else {
        val allowed = remember(lastAllowed) {
            object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    lastAllowed == null || utcTimeMillis.toCalendarDate() <= lastAllowed

                override fun isSelectableYear(year: Int) = lastAllowed == null || year <= lastAllowed.year
            }
        }
        val picker = rememberDateRangePickerState(
            initialSelectedStartDateMillis = start, initialSelectedEndDateMillis = end, selectableDates = allowed,
        )
        DatePickerDialog(
            onDismissRequest = onClose,
            confirmButton = {
                TextButton(onClick = {
                    val first = picker.selectedStartDateMillis ?: return@TextButton
                    val last = picker.selectedEndDateMillis ?: return@TextButton
                    onSelect(DateRange(first.toCalendarDate(), last.toCalendarDate()))
                }, enabled = picker.selectedEndDateMillis != null) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
        ) { DateRangePicker(picker, Modifier.heightIn(max = 500.dp)) }
    }
}

private fun Long.toCalendarDate(): LocalDate = Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date
