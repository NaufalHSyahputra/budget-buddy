package app.financialgps.ui.reports

import app.financialgps.ui.components.WalletPickerBadge
import app.financialgps.ui.components.SelectionRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.NetBalanceCalculator
import app.financialgps.domain.NetBalanceReport
import app.financialgps.domain.CategoryComparison
import app.financialgps.domain.PaydayRule
import app.financialgps.domain.ReportPreset
import app.financialgps.domain.ReportCashflow
import app.financialgps.domain.ReportWindow
import app.financialgps.domain.ReportsAnalyticsEngine
import app.financialgps.domain.SpendingPaceCalculator
import app.financialgps.domain.SpendingPace
import app.financialgps.domain.SavingsAsset
import app.financialgps.domain.TransactionType
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_caret_left
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_wallet
import app.financialgps.ui.components.ChoiceChip
import app.financialgps.ui.components.AppBottomSheet
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.FittedNumberText
import app.financialgps.ui.components.PrivacyToggle
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SegmentedPillRow
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.displayLabel
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.CalendarMode
import app.financialgps.ui.transactions.HistoryCalendar
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.wallets.WalletIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

internal enum class ReportsTab(val label: String) { OVERVIEW("Overview"), NET_BALANCE("Net Balance"), TRENDS("Trends") }

internal data class ReportsSelection(
    val tab: ReportsTab = ReportsTab.OVERVIEW,
    val window: ReportWindow = ReportWindow(),
    val wallet: Long? = null,
    val breakdown: TransactionType = TransactionType.EXPENSE,
)

@Composable
internal fun ReportPeriodPresets(window: ReportWindow, onSelect: (ReportPreset) -> Unit) {
    val style = LocalAppTypography.current.labelSm.tabularNumerals()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val spacing = AppSpacing.xs
    val minWidth = with(density) {
        ReportPreset.entries.maxOf { measurer.measure(it.label, style, maxLines = 1).size.width }.toDp() + spacing * 2
    }.coerceAtLeast(AppSpacing.minimumTouchTarget)
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = ((maxWidth + spacing) / (minWidth + spacing)).toInt().coerceIn(1, ReportPreset.entries.size)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            for (presets in ReportPreset.entries.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    for (preset in presets) {
                        val active = window.preset == preset && (preset != ReportPreset.LAST_CYCLE || window.cyclesBack == 1)
                        ChoiceChip(preset.label, active, enabled = true, minWidth = 48.dp, horizontalPadding = spacing,
                            modifier = Modifier.weight(1f), wrapLabel = true) { onSelect(preset) }
                    }
                }
            }
        }
    }
}

private sealed interface ReportContent {
    data class Overview(val cashflow: ReportCashflow) : ReportContent
    data class Balance(val position: NetBalanceReport) : ReportContent
    data class Trends(val pace: SpendingPace, val comparisons: List<CategoryComparison>) : ReportContent
}

@Composable
internal fun ColumnScope.ReportsScreen(
    data: FinanceScreenData,
    rule: PaydayRule,
    selection: ReportsSelection,
    onSelect: (ReportsSelection) -> Unit,
    masked: Boolean,
    onMask: (Boolean) -> Unit,
    onAsset: (SavingsAsset) -> Unit,
    onLedger: (HistoryFilters) -> Unit,
    onBack: () -> Unit,
) {
    val period = remember(selection.window, data.today, rule) { selection.window.resolve(data.today, rule) }
    val wallet = selection.wallet?.let(data.accounts::get)
    val scope = wallet?.id.takeUnless { selection.tab == ReportsTab.NET_BALANCE }
    var calendar by remember { mutableStateOf(false) }
    var pickingWallet by remember { mutableStateOf(false) }
    val colors = LocalAppColors.current
    ScreenHeader("Reports & Analysis", onBack) { PrivacyToggle(masked, onMask) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        ReportPeriodPresets(selection.window) { preset ->
            if (preset == ReportPreset.CUSTOM) calendar = true
            else onSelect(selection.copy(window = ReportWindow(preset)))
        }
        Row(
            Modifier.fillMaxWidth().background(colors.primaryContainer, AppShapes.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onSelect(selection.copy(window = selection.window.step(-1, data.today, rule))) }) {
                FinanceIcon(Res.drawable.ph_caret_left, 18.dp, colors.onPrimaryContainer, "Previous period")
            }
            SingleLineText(
                period.range.displayLabel(), Modifier.weight(1f), style = LocalAppTypography.current.labelLg.tabularNumerals(),
                textAlign = TextAlign.Center, color = colors.onPrimaryContainer,
            )
            IconButton(
                onClick = { onSelect(selection.copy(window = selection.window.step(1, data.today, rule))) },
                enabled = period.canStepForward,
            ) {
                FinanceIcon(Res.drawable.ph_caret_right, 18.dp,
                    colors.onPrimaryContainer.copy(alpha = if (period.canStepForward) 1f else 0.38f), "Next period")
            }
        }
        if (selection.tab != ReportsTab.NET_BALANCE) {
            SecondaryAction(wallet?.details?.name ?: "All Wallets", { pickingWallet = true },
                icon = wallet?.details?.iconKey?.let(WalletIcon::fromKey)?.resource ?: Res.drawable.ph_wallet,
                modifier = Modifier.widthIn(max = 200.dp), tonal = true)
        }
    }
    SegmentedPillRow(ReportsTab.entries, selection.tab, { onSelect(selection.copy(tab = it)) }, ReportsTab::label,
        groupLabel = "Report view")

    val request = remember(data, period, scope, selection.tab) { Any() }
    val computed by produceState<Pair<Any, Result<ReportContent>>?>(null, request) {
        val result = withContext(storageDispatcher) {
            try {
                val snapshot = data.snapshot
                val content = when (selection.tab) {
                    ReportsTab.OVERVIEW -> ReportContent.Overview(
                        ReportsAnalyticsEngine.analyze(period, data.zone, snapshot.ledger, snapshot.categories, scope),
                    )
                    ReportsTab.NET_BALANCE -> ReportContent.Balance(
                        NetBalanceCalculator.reconstruct(period.range, data.today, data.zone,
                            snapshot.accounts, snapshot.ledger, snapshot.debts, snapshot.repayments, snapshot.assetBook),
                    )
                    ReportsTab.TRENDS -> ReportContent.Trends(
                        SpendingPaceCalculator.calculate(period.range, data.today, data.zone, snapshot.ledger,
                            snapshot.categories, snapshot.budgets.map { it.budget }, scope),
                        ReportsAnalyticsEngine.compareSpending(period, data.zone, snapshot.ledger, snapshot.categories, scope),
                    )
                }
                Result.success(content)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }
        value = request to result
    }
    val result = computed?.takeIf { it.first === request }?.second
    val report = result?.getOrNull()
    val scroll = key(selection.tab) { rememberScrollState() }
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(bottom = AppSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
    ) {
        when (report) {
            is ReportContent.Overview -> OverviewReport(report.cashflow, period.range, scope,
                selection.breakdown, { onSelect(selection.copy(breakdown = it)) }, masked, onLedger)
            is ReportContent.Balance -> NetBalanceView(data, report.position, period.range, masked, onLedger, onAsset)
            is ReportContent.Trends -> TrendsReport(report.pace, report.comparisons, period.range, scope, masked, onLedger)
            null -> if (result?.isFailure == true) SetupError("Couldn't calculate this report. Try a shorter date range.")
            else SingleLineText("Preparing report…", Modifier.heightIn(min = 44.dp), style = LocalAppTypography.current.bodySm, color = colors.onSurfaceVariant)
        }
    }
    if (calendar) {
        HistoryCalendar(CalendarMode.RANGE, selection.window.custom, { calendar = false },
            lastAllowed = data.cycle.endInclusive) { dates ->
            calendar = false
            onSelect(selection.copy(window = ReportWindow(ReportPreset.CUSTOM, custom = dates)))
        }
    }
    AppBottomSheet(pickingWallet, { pickingWallet = false }, paneLabel = "Report wallets") {
        SingleLineText("Report wallets", style = LocalAppTypography.current.titleMd)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 352.dp), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            item {
                SecondaryAction("All Wallets", {
                    pickingWallet = false
                    onSelect(selection.copy(wallet = null))
                }, Modifier.fillMaxWidth(), icon = Res.drawable.ph_wallet)
            }
            items(data.snapshot.accounts, key = { it.id }) { account ->
                SelectionRow(account.details.name, if (wallet?.id == account.id) "Selected" else "", enabled = true,
                    labelWeight = 0.75f, leading = { WalletPickerBadge(account) }) {
                    pickingWallet = false
                    onSelect(selection.copy(wallet = account.id))
                }
            }
        }
    }
}

@Composable
internal fun ReportAmount(
    amount: Long, masked: Boolean, modifier: Modifier = Modifier, signed: Boolean = false,
    color: androidx.compose.ui.graphics.Color = LocalAppColors.current.onSurface,
    hero: Boolean = false, compact: Boolean = false, textAlign: TextAlign = TextAlign.Start,
) {
    val type = LocalAppTypography.current
    val label = if (masked) MaskedIdr else amount.formatIdr(signed)
    val size = when {
        hero && label.length > 20 -> 20.sp
        hero && label.length > 15 -> 24.sp
        hero -> 30.sp
        compact && label.length > 15 -> 12.sp
        else -> 14.sp
    }
    FittedNumberText(label, modifier, (if (hero) type.displayLgMobile else type.labelLg).copy(fontSize = size), color,
        textAlign, minimumSize = if (hero) 20.sp else 12.sp)
}
