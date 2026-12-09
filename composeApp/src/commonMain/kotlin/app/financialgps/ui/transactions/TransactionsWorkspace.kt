package app.financialgps.ui.transactions

import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.data.LedgerSelectionEdit
import app.financialgps.data.isOrdinaryLedgerEntry
import app.financialgps.domain.*
import app.financialgps.receipts.trackReceiptTextInput
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.recurring.RecurringCategoryBubble
import app.financialgps.ui.theme.*
import app.financialgps.ui.wallets.walletAccentColor
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

internal data class LedgerWorkspaceActions(
    val add: () -> Unit,
    val edit: (LedgerEntry) -> Unit,
    val change: (LedgerEntry, TransactionDetails, () -> Unit) -> Unit,
    val duplicate: (LedgerEntry) -> Unit,
    val rule: (LedgerEntry) -> Unit,
    val recurring: (LedgerEntry) -> Unit,
    val delete: (LedgerEntry, Boolean?, () -> Unit) -> Unit,
    val bulk: (Set<String>, LedgerSelectionEdit, () -> Unit) -> Unit,
    val review: (Long) -> Unit,
    val openOccurrence: (RecurringItem) -> Unit,
    val payOccurrence: (RecurringItem) -> Unit,
    val confirmOccurrence: (RecurringItem) -> Unit,
    val skipOccurrence: (RecurringItem) -> Unit,
)

private sealed interface WorkspaceLedgerRow {
    val key: String
    data class Posted(val entry: LedgerEntry, override val key: String) : WorkspaceLedgerRow
    data class Projected(val item: RecurringItem) : WorkspaceLedgerRow {
        override val key = "projected:${item.occurrence.id}"
    }
}

private fun FinanceScreenData.hasSplit(row: LedgerEntry) = snapshot.debts.any { it.sourceTransactionId == row.id }
private fun FinanceScreenData.canChange(row: LedgerEntry) = isOrdinaryLedgerEntry(row, categories[row.details.categoryId])
private fun FinanceScreenData.canBatch(row: LedgerEntry) = canChange(row) && !hasSplit(row) && row.id in snapshot.transactionIdentities

@Composable
internal fun ColumnScope.TransactionsWorkspace(
    data: FinanceScreenData, filters: HistoryFilters, onFilters: (HistoryFilters) -> Unit,
    masked: Boolean, busy: Boolean, error: String?, actions: LedgerWorkspaceActions,
) {
    val expanded = LocalAppWindowSizeClass.current == AppWindowSizeClass.Expanded
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    var projectedOnly by remember { mutableStateOf(false) }
    var showProjected by remember { mutableStateOf(true) }
    var active by remember { mutableStateOf<String?>(null) }
    var checked by remember { mutableStateOf(setOf<String>()) }
    var anchor by remember { mutableStateOf<String?>(null) }
    var calendar by remember { mutableStateOf(false) }
    var deleteRows by remember { mutableStateOf<List<WorkspaceLedgerRow.Posted>>(emptyList()) }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    val book = remember(data, filters, projectedOnly) { if (projectedOnly) emptyList() else data.workspaceEntries(filters) }
    val projections = remember(data, filters, projectedOnly) {
        if (projectedOnly || filters.type == null) data.workspaceProjections(filters) else emptyList()
    }
    val plannedRows = projections.map(WorkspaceLedgerRow::Projected)
    val postedRows = book.map { row -> WorkspaceLedgerRow.Posted(row, data.snapshot.transactionIdentities[row.id] ?: "legacy:${row.id}") }
    val rows = (if (projectedOnly || showProjected) plannedRows else emptyList()) + postedRows
    val selection = rows.firstOrNull { it.key == active }
    val marked = postedRows.filter { it.key in checked && data.canBatch(it.entry) }
    val markedIds = marked.mapTo(mutableSetOf()) { it.key }
    val kind = if (projectedOnly) LedgerTypeFilter.PROJECTED else LedgerTypeFilter.entries.first { it.type == filters.type }
    val summary = remember(book, projections, projectedOnly, data, filters.wallet) {
        ledgerFilterSummary(book, if (projectedOnly) projections else emptyList(), filters.wallet, data.ledgerCashflow(book, filters.wallet))
    }

    fun select(row: WorkspaceLedgerRow) {
        focus.clearFocus()
        active = row.key
    }
    fun toggle(row: WorkspaceLedgerRow.Posted, range: Boolean) {
        if (!data.canBatch(row.entry)) return
        val start = postedRows.indexOfFirst { it.key == anchor }
        val end = postedRows.indexOf(row)
        checked = if (range && start >= 0) checked + postedRows.subList(minOf(start, end), maxOf(start, end) + 1)
            .filter { data.canBatch(it.entry) }.map { it.key }
        else if (row.key in checked) checked - row.key else checked + row.key
        anchor = row.key
    }
    fun clearSelection() {
        checked = emptySet()
        anchor = null
    }
    LaunchedEffect(filters, projectedOnly) {
        clearSelection()
    }
    LaunchedEffect(active, rows) {
        val i = rows.indexOfFirst { it.key == active }
        if (i >= 0 && list.layoutInfo.visibleItemsInfo.none { it.key == active }) {
            val hasHeading = !projectedOnly && plannedRows.isNotEmpty()
            val needsPostedHeading = hasHeading && showProjected && i >= plannedRows.size
            list.scrollToItem(i + (if (hasHeading) 1 else 0) + (if (needsPostedHeading) 1 else 0))
        }
    }

    WorkspaceKeyboardActions { action ->
        val posted = selection as? WorkspaceLedgerRow.Posted
        val projected = selection as? WorkspaceLedgerRow.Projected
        when (action) {
            KeyboardAction.FOCUS_SEARCH -> {
                if (!expanded) active = null
                field.requestFocus()
            }
            KeyboardAction.ESCAPE -> when {
                filters.keyword.isNotEmpty() -> { onFilters(filters.copy(keyword = "")); focus.clearFocus(); true }
                selection != null -> { active = null; focus.clearFocus(); true }
                marked.isNotEmpty() -> { clearSelection(); true }
                else -> false
            }
            KeyboardAction.NEXT_ROW, KeyboardAction.PREVIOUS_ROW -> {
                if (rows.isEmpty()) false else {
                    val offset = if (action == KeyboardAction.NEXT_ROW) 1 else -1
                    active = workspaceSelectionId(rows.map { it.key }, selection?.key, offset)
                    true
                }
            }
            KeyboardAction.EDIT -> when {
                posted != null -> { actions.edit(posted.entry); true }
                projected != null -> { actions.openOccurrence(projected.item); true }
                else -> false
            }
            KeyboardAction.MAKE_RULE -> if (posted != null) {
                actions.rule(posted.entry); true
            } else false
            KeyboardAction.DELETE_ROW -> when {
                marked.isNotEmpty() -> { deleteRows = marked; true }
                posted != null && data.canChange(posted.entry) -> { deleteRows = listOf(posted); true }
                else -> false
            }
            else -> false
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleLineText("Transactions", Modifier.weight(1f), style = type.headlineMd)
        PrimaryButton(if (expanded) "+ New Transaction [N]" else "+ New [N]", actions.add, enabled = !busy)
    }
    FinanceCard(Modifier.fillMaxWidth(), padding = 8.dp, spacing = 8.dp) {
        LedgerToolbar(data, filters, field, onFilters, { calendar = true })
        val typePills: @Composable () -> Unit = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (option in LedgerTypeFilter.entries) {
                    ChoiceChip(option.label, selected = option == kind, enabled = true, minWidth = 40.dp, horizontalPadding = 8.dp) {
                        projectedOnly = option == LedgerTypeFilter.PROJECTED
                        val validCategory = filters.category?.takeIf { id -> option.type == null || data.categories[id]?.type?.name == option.type.name }
                        onFilters(filters.copy(type = option.type, category = validCategory,
                            report = filters.report.takeUnless { it?.cashflowOnly == true && option != kind }))
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 840.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    typePills()
                    LedgerLiveSummary(summary, masked, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    typePills()
                    LedgerLiveSummary(summary, masked)
                }
            }
        }
        filters.report?.let { report ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                SingleLineText(report.label, Modifier.weight(1f), style = type.labelMd)
                WorkspaceLink("Clear report filter", { onFilters(HistoryFilters(keyword = filters.keyword)) })
            }
        }
    }
    if (marked.size >= 2) LedgerBulkToolbar(data, marked.map { it.entry }, busy, onClear = ::clearSelection,
        onEdit = { edit -> actions.bulk(markedIds, edit, ::clearSelection) }, onDelete = { deleteRows = marked })
    if (error != null && deleteRows.isEmpty()) SetupError(error)

    val inspect: @Composable () -> Unit = {
        if (selection == null) {
            Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.TopStart) {
                Text("Select a transaction to inspect", style = type.bodySm, color = colors.onSurfaceVariant)
            }
        } else key(selection.key) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText("Transaction Details", Modifier.weight(1f), style = type.titleMd)
                    HeaderButton(Res.drawable.ph_x, "Close inspector") { active = null }
                }
                when (selection) {
                    is WorkspaceLedgerRow.Posted -> LedgerInspector(data, selection.entry, masked, busy, actions,
                        review = filters.report?.categoryReview == true, onDelete = { deleteRows = listOf(selection) })
                    is WorkspaceLedgerRow.Projected -> ProjectedInspector(data, selection.item, masked, busy, actions)
                }
            }
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(if (expanded) 0.68f else 1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LedgerColumnHeadings()
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
                    if (!projectedOnly && plannedRows.isNotEmpty()) item(key = "projected-heading") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SingleLineText("Projected (Next 14 Days)", Modifier.weight(1f), style = type.labelLg)
                            WorkspaceLink(if (showProjected) "Hide" else "Show", { showProjected = !showProjected })
                        }
                    }
                    if (projectedOnly || showProjected) items(plannedRows, key = { it.key }) { row ->
                        ProjectedLedgerRow(data, row.item, row.key == active, masked,
                            onSelect = { select(row) },
                            onConfirm = { actions.confirmOccurrence(row.item) }, onSkip = { actions.skipOccurrence(row.item) },
                            busy = busy)
                    }
                    if (!projectedOnly && showProjected && plannedRows.isNotEmpty() && postedRows.isNotEmpty()) item(key = "posted-heading") {
                        SingleLineText("Posted", Modifier.padding(8.dp), style = type.labelLg)
                    }
                    items(postedRows, key = { it.key }) { row ->
                        PostedLedgerRow(data, row.entry, row.key == active, row.key in checked, masked,
                            selectable = data.canBatch(row.entry), onSelect = { shift ->
                                if (shift) toggle(row, true)
                                select(row)
                            }, onCheck = { toggle(row, it) })
                    }
                    if (rows.isEmpty()) item {
                        val empty = transactionEmptyContext(filters, data.cycle, projectedOnly)
                        MascotEmptyState(empty, enabled = !busy,
                            onAction = if (empty == MascotEmptyContext.TRANSACTIONS) actions.add else ({
                                projectedOnly = false
                                showProjected = true
                                onFilters(HistoryFilters())
                            }))
                    }
                }
            }
            if (expanded) {
                VerticalDivider(color = colors.outlineVariant)
                Box(Modifier.weight(0.32f).fillMaxHeight()) { inspect() }
            }
        }
        if (!expanded && selection != null) {
            Box(Modifier.matchParentSize().background(colors.scrim.copy(alpha = 0.24f))
                .clickable(indication = null, interactionSource = null, onClickLabel = "Close inspector") { active = null })
        }
        if (!expanded) {
            androidx.compose.animation.AnimatedVisibility(selection != null, Modifier.align(Alignment.CenterEnd),
                enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
                Surface(Modifier.widthIn(max = 380.dp).fillMaxWidth().fillMaxHeight(),
                    shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
                    color = colors.surfaceContainer, shadowElevation = 8.dp) { inspect() }
            }
        }
    }

    if (calendar) HistoryCalendar(CalendarMode.RANGE, filters.dates, { calendar = false }) {
        onFilters(filters.copy(dates = it))
        calendar = false
    }
    if (deleteRows.isNotEmpty()) {
        val single = deleteRows.singleOrNull()
        val split = single?.let { data.hasSplit(it.entry) } == true
        var removeDebt by remember(deleteRows) { mutableStateOf(false) }
        val title = if (single == null) "Delete ${deleteRows.size} transactions?" else "Delete transaction?"
        AdaptiveSheetOrDialog(true, { if (!busy) deleteRows = emptyList() }, paneLabel = title) {
            ScreenHeader(title)
            Text("Wallet balances will be updated.", style = type.bodyMd)
            if (split) SegmentedPillRow(listOf(false, true), removeDebt, { removeDebt = it },
                { if (it) "Delete linked debt" else "Keep linked debt" }, groupLabel = "Linked debt", enabled = !busy)
            error?.let { SetupError(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryAction("Cancel", { deleteRows = emptyList() }, Modifier.weight(1f), enabled = !busy)
                DestructiveButton("Delete", {
                    val done = { deleteRows = emptyList(); active = null; clearSelection() }
                    if (single != null) actions.delete(single.entry, removeDebt.takeIf { split }, done)
                    else actions.bulk(deleteRows.mapTo(mutableSetOf()) { it.key }, LedgerSelectionEdit.Delete, done)
                }, Modifier.weight(1f), enabled = !busy)
            }
        }
    }
}

@Composable
private fun LedgerToolbar(
    data: FinanceScreenData, filters: HistoryFilters, field: FocusRequester,
    onFilters: (HistoryFilters) -> Unit, onDateRange: () -> Unit,
) {
    val search: @Composable (Modifier) -> Unit = { modifier ->
        WalletTextField(filters.keyword, { onFilters(filters.copy(keyword = it)) }, "Search transactions",
            modifier.focusRequester(field), "Search transactions", enabled = true,
            trailing = if (filters.keyword.isEmpty()) ({ ShortcutKeycap("F") }) else ({
                InlineClearButton("Clear search") { onFilters(filters.copy(keyword = "")) }
            }))
    }
    val filterMenus: @Composable () -> Unit = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val periods = listOf(0L to "All dates", 1L to "Payday cycle", 2L to "Date range")
            ChoiceMenu(periods, { id ->
                when (id) {
                    0L -> onFilters(filters.copy(dates = null))
                    1L -> onFilters(filters.copy(dates = data.cycle))
                    else -> onDateRange()
                }
            }) { open -> SecondaryAction(filters.dates?.displayLabel() ?: "Payday cycle / Date range", open) }
            val walletOptions = listOf(0L to "All wallets") + data.snapshot.accounts.map { it.id to it.details.name }
            ChoiceMenu(walletOptions, { id -> onFilters(filters.copy(wallet = id.takeUnless { it == 0L })) }) { open ->
                SecondaryAction(data.accounts[filters.wallet]?.details?.name ?: "Wallet", open, Modifier.widthIn(max = 136.dp))
            }
            val categoryOptions = listOf(0L to "All categories") + data.snapshot.categories.filter {
                !it.isHidden && (filters.type == null || it.type.name == filters.type.name)
            }.map { it.id to it.name.categoryDisplayName() }
            ChoiceMenu(categoryOptions, { id ->
                onFilters(filters.copy(category = id.takeUnless { it == 0L },
                    report = filters.report.takeUnless { it?.cashflowOnly == true }))
            }) { open ->
                SecondaryAction(data.categories[filters.category]?.name?.categoryDisplayName() ?: "Category", open,
                    Modifier.widthIn(max = 140.dp), enabled = filters.type != TransactionType.TRANSFER)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 760.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                search(Modifier.weight(1f))
                filterMenus()
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                search(Modifier.fillMaxWidth())
                filterMenus()
            }
        }
    }
}

@Composable
private fun LedgerLiveSummary(
    summary: LedgerFilterSummary, masked: Boolean, modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    Row(modifier, horizontalArrangement = Arrangement.End) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(0.6f), horizontalAlignment = Alignment.End) {
                SingleLineText("Count", style = type.labelSm, color = colors.onSurfaceVariant)
                SingleLineText(summary.count.toString(), style = type.labelMd.tabularNumerals())
            }
            for ((label, amount, tint) in listOf(
                Triple("Inflow", summary.inflow, colors.onSuccessContainer),
                Triple("Outflow", -summary.outflow, colors.onErrorContainer),
                Triple("Net", summary.net, colors.onSurface),
            )) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    SingleLineText(label, style = type.labelSm, color = colors.onSurfaceVariant)
                    PrivacyAmountText(amount, masked, Modifier.fillMaxWidth(), style = type.labelMd,
                        color = tint, textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun LedgerBulkToolbar(
    data: FinanceScreenData, selected: List<LedgerEntry>, busy: Boolean, onClear: () -> Unit,
    onEdit: (LedgerSelectionEdit) -> Unit, onDelete: () -> Unit,
) = FinanceCard(Modifier.fillMaxWidth(), padding = 8.dp, spacing = 0.dp) {
    val categoryType = selected.map { it.details.type }.distinct().singleOrNull()?.takeUnless { it == TransactionType.TRANSFER }
    val categories = data.snapshot.categories.filter { !it.isHidden && it.type.name == categoryType?.name }
    val wallets = data.activeAccounts.filter { wallet -> selected.none { it.details.toAccountId == wallet.id } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        SingleLineText("${selected.size} selected", style = LocalAppTypography.current.labelLg.tabularNumerals())
        ChoiceMenu(categories.map { it.id to it.name.categoryDisplayName() }, { onEdit(LedgerSelectionEdit.Category(it)) }) { open ->
            WorkspaceLink("Change Category", open, enabled = !busy && categories.isNotEmpty())
        }
        ChoiceMenu(wallets.map { it.id to it.details.name }, { onEdit(LedgerSelectionEdit.Wallet(it)) }) { open ->
            WorkspaceLink("Move Wallet", open, enabled = !busy && wallets.isNotEmpty())
        }
        WorkspaceLink("Delete Selected", onDelete, enabled = !busy)
        WorkspaceLink("Clear", onClear, enabled = !busy)
    }
}

@Composable
private fun LedgerColumnHeadings() {
    val style = LocalAppTypography.current.labelSm
    val ink = LocalAppColors.current.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Spacer(Modifier.width(40.dp))
        SingleLineText("Date & time", Modifier.weight(0.16f), style = style, color = ink)
        SingleLineText("Title / merchant", Modifier.weight(0.33f), style = style, color = ink)
        SingleLineText("Category", Modifier.weight(0.17f), style = style, color = ink)
        SingleLineText("Wallet", Modifier.weight(0.14f), style = style, color = ink)
        SingleLineText("Amount", Modifier.weight(0.20f), style = style, color = ink, textAlign = TextAlign.End)
    }
}

@Composable
private fun PostedLedgerRow(
    data: FinanceScreenData, entry: LedgerEntry, active: Boolean, checked: Boolean, masked: Boolean, selectable: Boolean,
    onSelect: (Boolean) -> Unit, onCheck: (Boolean) -> Unit,
) {
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    val details = entry.details
    val category = data.categories[details.categoryId]
    val wallet = data.accounts[details.accountId]
    val destination = data.accounts[details.toAccountId]
    val title = entry.workspaceTitle(category)
    val date = details.transactionAt.toLocalDateTime(data.zone)
    val recurring = remember(data.snapshot.recurringOccurrences, entry.id) {
        data.snapshot.recurringOccurrences.any { it.transactionId == entry.id }
    }
    val note = entry.displayNote()?.takeIf { it != title }
    val subtitle = listOfNotNull("Excluded from budget".takeIf { details.excludeFromBudget },
        "Recurring".takeIf { recurring }, note).joinToString(" · ")
    var shift by remember { mutableStateOf(false) }
    HorizontalDivider(color = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().height(48.dp).workspaceRow(active)
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) shift = awaitPointerEvent(PointerEventPass.Initial).keyboardModifiers.isShiftPressed
            }
        }.clickable { onSelect(shift) }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
            Checkbox(checked, { onCheck(shift) }, Modifier.size(36.dp).semantics { contentDescription = "Select $title" },
                enabled = selectable)
        }
        Column(Modifier.weight(0.16f)) {
            SingleLineText(date.date.shortLabel(), style = type.labelMd.tabularNumerals())
            SingleLineText(date.clockLabel(), style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
        }
        Row(Modifier.weight(0.33f), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PastelIconBubble(CategoryIcon.fromKey(category?.iconKey).resource,
                PresetColor.fromKey(category?.colorKey), size = 28.dp)
            Column(Modifier.weight(1f)) {
                SingleLineText(title, style = type.labelMd)
                if (subtitle.isNotEmpty()) SingleLineText(subtitle, style = type.labelSm, color = colors.onSurfaceVariant)
            }
        }
        Box(Modifier.weight(0.17f)) {
            val label = category?.name?.categoryDisplayName() ?: entry.ledgerType.label()
            StatusPill(label, PresetColor.fromKey(category?.colorKey).resolve().background, colors.onSurface)
        }
        LedgerWalletPill(wallet, destination, Modifier.weight(0.14f))
        val signed = if (entry.ledgerType == TransactionType.EXPENSE) -details.amount else details.amount
        PrivacyAmountText(signed, masked, Modifier.weight(0.20f), style = type.labelMd, textAlign = TextAlign.End,
            showPlus = entry.ledgerType == TransactionType.INCOME, color = when (entry.ledgerType) {
                TransactionType.EXPENSE -> colors.onErrorContainer
                TransactionType.INCOME -> colors.onSuccessContainer
                TransactionType.TRANSFER -> colors.onSurface
            })
    }
}

@Composable
private fun ProjectedLedgerRow(
    data: FinanceScreenData, item: RecurringItem, active: Boolean, masked: Boolean,
    onSelect: () -> Unit, onConfirm: () -> Unit, onSkip: () -> Unit, busy: Boolean,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val (series, occurrence) = item
    HorizontalDivider(color = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).workspaceRow(active).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onSelect),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            RecurringCategoryBubble(series, data)
            Column(Modifier.weight(1f)) {
                SingleLineText(series.title, style = type.labelMd)
                SingleLineText("${occurrence.status.label} · ${occurrence.date.shortLabel()}", style = type.labelSm.tabularNumerals(),
                    color = colors.onSurfaceVariant)
            }
            PrivacyAmountText(occurrence.expected, masked, Modifier.weight(0.65f), style = type.labelMd, textAlign = TextAlign.End)
        }
        WorkspaceLink("Confirm", onConfirm, enabled = !busy)
        WorkspaceLink("Skip", onSkip, enabled = !busy)
    }
}

@Composable
private fun LedgerWalletPill(wallet: Account?, destination: Account?, modifier: Modifier) {
    val colors = LocalAppColors.current
    val tint = wallet?.details?.walletAccentColor(colors.isDark) ?: colors.onSurfaceVariant
    val name = wallet?.details?.name.orEmpty()
    val label = if (destination == null) name else "$name → ${destination.details.name}"
    Box(modifier) {
        StatusPill(label, tint.copy(alpha = 0.14f), colors.onSurface)
    }
}

internal fun LedgerEntry.workspaceTitle(category: Category?): String =
    details.title ?: details.rawMerchant?.takeIf(String::isNotBlank) ?: displayNote()?.takeIf(String::isNotBlank)
        ?: category?.name?.categoryDisplayName() ?: ledgerType.label()

@Composable
private fun LedgerInspector(
    data: FinanceScreenData, entry: LedgerEntry, masked: Boolean, busy: Boolean,
    actions: LedgerWorkspaceActions, review: Boolean, onDelete: () -> Unit,
) {
    val row = entry.details
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val ordinary = data.canChange(entry)
    val split = data.hasSplit(entry)
    var note by remember(entry.id, row.note) { mutableStateOf(row.note.orEmpty()) }
    var amount by remember(entry.id, row.amount) { mutableStateOf(row.amount.toString()) }
    var calendar by remember { mutableStateOf(false) }
    val date = row.transactionAt.toLocalDateTime(data.zone)
    val category = data.categories[row.categoryId]
    val wallet = data.accounts[row.accountId]
    val categories = data.snapshot.categories.filter { !it.isHidden && it.type.name == row.type.name }
    val walletOptions = data.activeAccounts.filterNot { it.id == row.toAccountId }
    val amountValue = amount.toLongOrNull()?.takeIf { it > 0 && it <= Long.MAX_VALUE - row.adminFee }

    FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryBubble(category)
            Text(entry.workspaceTitle(category), Modifier.weight(1f), style = type.titleMd)
        }
        if (ordinary && !masked) {
            RupiahField("Amount", amount, { amount = it }, !busy)
            if (amountValue != null && amountValue != row.amount) {
                WorkspaceLink("Save amount", { actions.change(entry, row.copy(amount = amountValue)) {} }, enabled = !busy)
            }
        } else PrivacyAmountText(row.amount, masked, style = type.headlineMd)
        if (row.type != TransactionType.TRANSFER) {
            PickerRow("Category", category?.name?.categoryDisplayName(), categories.map { it.id to it.name.categoryDisplayName() },
                { id -> actions.change(entry, row.copy(categoryId = id)) {} }, enabled = !busy && ordinary && !split)
        }
        PickerRow("Wallet", wallet?.details?.name, walletOptions.map { it.id to it.details.name },
            { id -> actions.change(entry, row.copy(accountId = id)) {} }, enabled = !busy && ordinary && !split)
        data.accounts[row.toAccountId]?.let {
            SingleLineText("To ${it.details.name}", style = type.labelMd)
        }
        SelectionRow("Date", date.transactionDateTimeLabel(data.today), !busy && ordinary) { calendar = true }
        if (row.adminFee > 0) {
            SingleLineText("Transfer fee", style = type.labelSm, color = colors.onSurfaceVariant)
            PrivacyAmountText(row.adminFee, masked, style = type.labelMd)
        }
        if (ordinary) {
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().trackReceiptTextInput(), enabled = !busy,
                label = { Text("Notes") }, minLines = 2, maxLines = 4, textStyle = type.bodyMd)
            if (note.trim() != row.note.orEmpty()) {
                WorkspaceLink("Save notes", { actions.change(entry, row.copy(note = note.trim().ifBlank { null })) {} }, enabled = !busy)
            }
        } else row.note?.let { Text(it, style = type.bodySm) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WorkspaceLink("Edit", { actions.edit(entry) }, "E", enabled = !busy)
        if (ordinary) {
            WorkspaceLink("Duplicate", { actions.duplicate(entry) }, enabled = !busy)
            WorkspaceLink("Make Recurring", { actions.recurring(entry) }, enabled = !busy)
            WorkspaceLink("Delete", onDelete, enabled = !busy)
        }
        if (entry.details.excludeFromBudget) FinanceBadge("Excluded from budget")
        WorkspaceLink("Create Rule from Transaction", { actions.rule(entry) }, "R", enabled = !busy)
        if (review) WorkspaceLink("Mark reviewed", { actions.review(entry.id) }, enabled = !busy)
    }
    if (calendar) {
        RegisterWorkspaceModal { calendar = false }
        TransactionDateTimePicker(date, data.today, data.zone, { calendar = false }) { chosen ->
            calendar = false
            actions.change(entry, row.copy(transactionAt = chosen.toInstant(data.zone))) {}
        }
    }
}

@Composable
private fun ProjectedInspector(
    data: FinanceScreenData, item: RecurringItem, masked: Boolean, busy: Boolean, actions: LedgerWorkspaceActions,
) = FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
    val type = LocalAppTypography.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RecurringCategoryBubble(item.series, data)
        Text(item.series.title, Modifier.weight(1f), style = type.titleMd)
    }
    SingleLineText("${item.occurrence.status.label} · ${item.occurrence.date.shortLabel()}", style = type.labelMd.tabularNumerals())
    PrivacyAmountText(item.occurrence.expected, masked, style = type.headlineMd)
    SingleLineText(data.accounts[item.series.walletId]?.details?.name.orEmpty(), style = type.labelMd)
    item.series.notes?.let { Text(it, style = type.bodySm) }
    PrimaryButton("Confirm & Pay", { actions.payOccurrence(item) }, Modifier.fillMaxWidth(), enabled = !busy)
    if (item.series.installment == null) WorkspaceLink("Skip", { actions.skipOccurrence(item) }, enabled = !busy)
}
