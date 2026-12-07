package app.financialgps.ui.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.*
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.*
import app.financialgps.ui.transactions.CalendarMode
import app.financialgps.ui.transactions.HistoryCalendar
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.transactions.ReportLedgerFilter
import app.financialgps.ui.wallets.walletAccentColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

private data class WideReportResult(val dashboard: WorkspaceReport, val position: NetBalanceReport?, val pace: SpendingPace?, val comparisons: List<CategoryComparison>)

@Composable
internal fun ColumnScope.ReportsWorkspace(
    data: FinanceScreenData, payday: PaydayRule, selection: ReportsSelection, onSelect: (ReportsSelection) -> Unit,
    masked: Boolean, onMask: (Boolean) -> Unit, onAsset: (SavingsAsset) -> Unit, onLedger: (HistoryFilters) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val period = remember(selection.window, data.today, payday) { selection.window.resolve(data.today, payday) }
    val wallet = selection.wallet?.takeIf { it in data.accounts }
    var calendar by remember { mutableStateOf(false) }
    var keyword by remember { mutableStateOf("") }
    var active by remember(period, wallet, selection.breakdown) { mutableStateOf<Long?>(null) }
    var requestSearch by remember { mutableStateOf(false) }
    val search = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val request = remember(data, period, wallet, selection.tab, selection.breakdown, payday) { Any() }
    val computation by produceState<Pair<Any, Result<WideReportResult>>?>(null, request) {
        val result = try {
            Result.success(withContext(storageDispatcher) {
                val snapshot = data.snapshot
                val dashboard = workspaceReport(period, payday, data.zone, snapshot.ledger, data.categories, wallet, selection.breakdown)
                val position = if (selection.tab == ReportsTab.NET_BALANCE) NetBalanceCalculator.reconstruct(
                    period.range, data.today, data.zone, snapshot.accounts, snapshot.ledger, snapshot.debts, snapshot.repayments, snapshot.assetBook,
                ) else null
                val pace = if (selection.tab == ReportsTab.TRENDS) SpendingPaceCalculator.calculate(period.range, data.today, data.zone,
                    snapshot.ledger, snapshot.categories, snapshot.budgets.map { it.budget }, wallet) else null
                val comparisons = if (pace != null) ReportsAnalyticsEngine.compareSpending(period, data.zone, snapshot.ledger,
                    snapshot.categories, wallet) else emptyList()
                WideReportResult(dashboard, position, pace, comparisons)
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
        value = request to result
    }
    val result = computation?.takeIf { it.first === request }?.second
    val report = result?.getOrNull()
    val rows = report?.dashboard?.categories.orEmpty().filter { it.category.name.categoryDisplayName().contains(keyword.trim(), true) }
    fun drilldown(categoryId: Long) {
        val category = data.categories[categoryId] ?: return
        onLedger(HistoryFilters(wallet = wallet, dates = period.range, type = selection.breakdown,
            report = ReportLedgerFilter(category.name.categoryDisplayName(), setOf(categoryId), cashflowOnly = true)))
    }

    val searchAvailable = selection.tab == ReportsTab.OVERVIEW && report != null
    LaunchedEffect(searchAvailable, requestSearch) {
        if (searchAvailable && requestSearch) {
            withFrameNanos { }
            search.requestFocus()
            requestSearch = false
        }
    }
    FinanceWorkspaceKeys(if (selection.tab == ReportsTab.OVERVIEW) rows.map { it.category.id } else emptyList(),
        active, { active = it }, onSearch = {
            if (searchAvailable) search.requestFocus()
            else { requestSearch = true; onSelect(selection.copy(tab = ReportsTab.OVERVIEW)); true }
        }, onConfirm = ::drilldown, onEscape = {
            if (keyword.isEmpty()) false else { keyword = ""; focus.clearFocus(); true }
        })

    ScreenHeader("Reports & Analysis") { PrivacyToggle(masked, onMask) }
    FinanceCard(Modifier.fillMaxWidth(), padding = 8.dp, spacing = 8.dp) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            ReportPreset.entries.forEach { preset ->
                val selected = selection.window.preset == preset && (preset != ReportPreset.LAST_CYCLE || selection.window.cyclesBack == 1)
                ChoiceChip(preset.label, selected, true, minWidth = 44.dp, horizontalPadding = 8.dp) {
                    if (preset == ReportPreset.CUSTOM) calendar = true else onSelect(selection.copy(window = ReportWindow(preset)))
                }
            }
            if (selection.tab != ReportsTab.NET_BALANCE) {
                val wallets = listOf(0L to "All Wallets") + data.snapshot.accounts.map { it.id to it.details.name }
                ChoiceMenu(wallets, { id -> onSelect(selection.copy(wallet = id.takeUnless { it == 0L })) }) { open ->
                    SecondaryAction(data.accounts[wallet]?.details?.name ?: "All Wallets", open, Modifier.widthIn(max = 144.dp))
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            WorkspaceLink("Previous period", { onSelect(selection.copy(window = selection.window.step(-1, data.today, payday))) })
            SingleLineText(period.range.displayLabel(), style = type.labelMd.tabularNumerals())
            WorkspaceLink("Next period", { onSelect(selection.copy(window = selection.window.step(1, data.today, payday))) }, enabled = period.canStepForward)
        }
    }
    SegmentedPillRow(ReportsTab.entries, selection.tab, { onSelect(selection.copy(tab = it)) }, ReportsTab::label, groupLabel = "Report view")
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            report == null -> if (result?.isFailure == true) SetupError("Couldn't calculate this report")
                else SingleLineText("Preparing report…", style = type.bodySm, color = colors.onSurfaceVariant)
            report.position != null -> NetBalanceView(data, report.position, period.range, masked, onLedger, onAsset, split = true)
            report.pace != null -> {
                CycleTrendChart(report.dashboard.cycles, masked, Modifier.fillMaxWidth())
                TrendsReport(report.pace, report.comparisons, period.range, wallet, masked, onLedger)
            }
            else -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SegmentedPillRow(listOf(TransactionType.EXPENSE, TransactionType.INCOME), selection.breakdown,
                        { onSelect(selection.copy(breakdown = it)) }, { if (it == TransactionType.EXPENSE) "Expense" else "Income" },
                        Modifier.weight(1f), groupLabel = "Breakdown type")
                    WalletTextField(keyword, { keyword = it }, "Search report categories", Modifier.weight(1f).focusRequester(search),
                        "Search categories", true, trailing = { ShortcutKeycap("F") })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DonutBreakdown(report.dashboard.categories, active, masked, Modifier.weight(0.45f))
                    BreakdownTable(rows, active, { active = it }, ::drilldown, masked, Modifier.weight(0.55f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CycleTrendChart(report.dashboard.cycles, masked, Modifier.weight(0.55f))
                    WalletDistribution(data, report.dashboard.wallets, masked, Modifier.weight(0.45f)) { walletId ->
                        val name = data.accounts[walletId]?.details?.name.orEmpty()
                        onLedger(HistoryFilters(type = TransactionType.EXPENSE, dates = period.range, wallet = walletId,
                            report = ReportLedgerFilter(name, cashflowOnly = true)))
                    }
                }
            }
        }
    }
    if (calendar) HistoryCalendar(CalendarMode.RANGE, selection.window.custom, { calendar = false }, data.cycle.endInclusive) {
        calendar = false
        onSelect(selection.copy(window = ReportWindow(ReportPreset.CUSTOM, custom = it)))
    }
}

private data class ArcSlice(val row: WorkspaceCategoryTotal, val start: Float, val sweep: Float, val tint: Color)

@Composable
private fun DonutBreakdown(rows: List<WorkspaceCategoryTotal>, selected: Long?, masked: Boolean, modifier: Modifier) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val overall = remember(rows) { rows.fold(0L) { sum, row -> addIdr(sum, row.amount) } }
    var hovered by remember(rows) { mutableStateOf<Long?>(null) }
    var cursor = 0f
    val arcs = rows.filter { it.amount > 0 }.map { row ->
        val sweep = (row.amount.toDouble() / overall * 360).toFloat()
        ArcSlice(row, cursor, sweep, PresetColor.fromKey(row.category.colorKey).resolve().foreground).also { cursor += sweep }
    }
    val shown = arcs.firstOrNull { it.row.category.id == (hovered ?: selected) }?.row
    FinanceCard(modifier, padding = 12.dp, spacing = 8.dp) {
        Text("Category Share", style = typography.titleMd)
        if (masked || overall == 0L) {
            Text(if (masked) "Amounts are hidden" else "No activity in this period", style = typography.bodySm, color = colors.onSurfaceVariant)
        } else {
            Box(Modifier.fillMaxWidth().height(184.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().pointerInput(arcs) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Exit) hovered = null
                            else if (event.type == PointerEventType.Move) {
                                val point = event.changes.firstOrNull()?.position ?: continue
                                val dx = point.x - size.width / 2f
                                val dy = point.y - size.height / 2f
                                val radius = hypot(dx, dy)
                                val ring = minOf(size.width, size.height) / 2f
                                val degrees = ((atan2(dy, dx) * 180 / PI + 450) % 360).toFloat()
                                hovered = if (radius in ring * 0.68f..ring)
                                    arcs.firstOrNull { degrees >= it.start && degrees < it.start + it.sweep }?.row?.category?.id
                                else null
                            }
                        }
                    }
                }) {
                    val inner = size.minDimension * 0.82f
                    val origin = Offset((size.width - inner) / 2f, (size.height - inner) / 2f)
                    val emphasized = hovered ?: selected
                    for (slice in arcs) {
                        drawArc(slice.tint.copy(alpha = if (emphasized == null || emphasized == slice.row.category.id) 1f else 0.30f),
                            slice.start - 90f, slice.sweep, false, origin, Size(inner, inner),
                            style = Stroke(size.minDimension * 0.15f))
                    }
                }
                Column(Modifier.fillMaxWidth(0.63f), horizontalAlignment = Alignment.CenterHorizontally) {
                    SingleLineText(shown?.let { "${it.share}%" } ?: "Total", style = typography.labelSm.tabularNumerals())
                    PrivacyAmountText(shown?.amount ?: overall, false, style = typography.labelLg)
                }
            }
            SingleLineText(shown?.category?.name?.categoryDisplayName() ?: "Select a category to inspect its share",
                style = typography.labelSm, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun BreakdownTable(
    rows: List<WorkspaceCategoryTotal>, selected: Long?, onSelect: (Long) -> Unit, onLedger: (Long) -> Unit,
    masked: Boolean, modifier: Modifier,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    FinanceCard(modifier, padding = 12.dp, spacing = 8.dp) {
        Text("Category Breakdown", style = type.titleMd)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxOf(maxWidth, 424.dp)
            Box(Modifier.fillMaxWidth().then(if (width > maxWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier)) {
                Column(Modifier.width(width)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        CategoryColumns { label, column, align ->
                            SingleLineText(label, column, style = type.labelSm, color = colors.onSurfaceVariant, textAlign = align)
                        }
                    }
                    for (row in rows) key(row.category.id) {
                        HorizontalDivider(color = colors.outlineVariant)
                        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).workspaceRow(row.category.id == selected)
                            .clickable { onSelect(row.category.id) }.padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            CategoryColumns { label, column, align ->
                                when (label) {
                                    "Category" -> Row(column, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        PastelIconBubble(CategoryIcon.fromKey(row.category.iconKey).resource, PresetColor.fromKey(row.category.colorKey), size = 26.dp)
                                        SingleLineText(row.category.name.categoryDisplayName(), Modifier.weight(1f), style = type.labelMd)
                                    }
                                    "Count" -> SingleLineText(row.count.toString(), column, style = type.labelSm.tabularNumerals(), textAlign = align)
                                    "Share" -> SingleLineText(if (masked) "—" else "${row.share}%", column, style = type.labelSm.tabularNumerals(), textAlign = align)
                                    "Total" -> PrivacyAmountText(row.amount, masked, column, style = type.labelSm, textAlign = align)
                                    else -> PrivacyAmountText(row.delta, masked, column, style = type.labelSm, textAlign = align,
                                        showPlus = true, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (rows.isEmpty()) Text("No matching categories", style = type.bodySm, color = colors.onSurfaceVariant)
        selected?.let { id ->
            WorkspaceLink("View Transactions", { onLedger(id) }, "Enter")
        }
    }
}

@Composable
private fun RowScope.CategoryColumns(content: @Composable (String, Modifier, TextAlign) -> Unit) {
    content("Category", Modifier.weight(0.35f), TextAlign.Start)
    content("Count", Modifier.weight(0.10f), TextAlign.End)
    content("Total", Modifier.weight(0.22f), TextAlign.End)
    content("Share", Modifier.weight(0.10f), TextAlign.End)
    content("vs. Prior Period", Modifier.weight(0.23f), TextAlign.End)
}

@Composable
private fun CycleTrendChart(cycles: List<CashflowBucket>, masked: Boolean, modifier: Modifier) {
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    FinanceCard(modifier, padding = 12.dp, spacing = 8.dp) {
        Text("Cashflow Trend", style = type.titleMd)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChartLegend("Income", colors.onSuccessContainer)
            ChartLegend("Expense", colors.onErrorContainer)
        }
        val range = DateRange(cycles.first().range.start, cycles.last().range.endInclusive)
        ReportLineChart(range, listOf(ReportLine(cycles.map { it.totals.income }, colors.onSuccessContainer),
            ReportLine(cycles.map { it.totals.expense }, colors.onErrorContainer)), masked,
            hoverPoints = true, useRangeEnd = true) { index ->
            val cycle = cycles[index]
            SingleLineText(cycle.range.displayLabel(), style = type.labelSm.tabularNumerals())
            SingleLineText("In ${cycle.totals.income.formatIdr()} · Out ${cycle.totals.expense.formatIdr()}", style = type.labelSm.tabularNumerals())
        }
    }
}

@Composable
private fun WalletDistribution(data: FinanceScreenData, rows: List<WorkspaceWalletSpend>, masked: Boolean, modifier: Modifier, onWallet: (Long) -> Unit) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    FinanceCard(modifier, padding = 12.dp, spacing = 8.dp) {
        Text("Spending by Wallet", style = type.titleMd)
        val sum = rows.fold(0L) { total, item -> addIdr(total, item.amount) }
        if (rows.isEmpty()) Text("No wallet spending in this period", style = type.bodySm, color = colors.onSurfaceVariant)
        rows.forEach { row ->
            val account = data.accounts[row.walletId]
            Column(Modifier.fillMaxWidth().workspaceRow(false).clickable { onWallet(row.walletId) }.padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingleLineText(account?.details?.name ?: "Wallet", Modifier.weight(1f), style = type.labelMd)
                    PrivacyAmountText(row.amount, masked, style = type.labelSm)
                }
                if (!masked && sum > 0) ProgressBar((row.amount.toDouble() / sum).toFloat(),
                    account?.details?.walletAccentColor(colors.isDark) ?: colors.primary)
            }
        }
    }
}
