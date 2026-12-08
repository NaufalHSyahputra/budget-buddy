package app.financialgps.ui.assets

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.data.GoldRefreshResult
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource

internal data class PortfolioActions(
    val create: (AssetType) -> Unit,
    val edit: (SavingsAsset) -> Unit,
    val setBalance: (SavingsAsset) -> Unit,
    val savePrice: (SavingsAsset, Long) -> Unit,
    val move: (SavingsAsset, AssetAction) -> Unit,
    val refresh: (GoldSource?) -> Unit,
)

private enum class PortfolioFilter(val label: String, val group: AssetGroup?) {
    ALL("All", null), SAVINGS("Savings", AssetGroup.SAVINGS), INVESTMENTS("Investments", AssetGroup.INVESTMENT)
}

@Composable
internal fun ColumnScope.PortfolioWorkspace(
    data: FinanceScreenData, group: AssetGroup?, initialId: String?, masked: Boolean, busy: Boolean, error: String?,
    refreshing: Boolean, refreshResults: Map<GoldSource, GoldRefreshResult>, retryLimited: Set<GoldSource>,
    onBack: () -> Unit, actions: PortfolioActions,
) {
    val book = data.snapshot.assetBook
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    var filter by remember(group) { mutableStateOf(PortfolioFilter.entries.first { it.group == group }) }
    var includeClosed by remember { mutableStateOf(book.holdings.any { it.id == initialId && !it.active }) }
    var wanted by remember(initialId) { mutableStateOf(initialId) }
    var keyword by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var focusPriceFor by remember { mutableStateOf<String?>(null) }
    val search = remember { FocusRequester() }
    val priceField = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val rows = book.holdings.filter { asset ->
        (includeClosed || asset.active) && (asset.group != AssetGroup.INVESTMENT || book.investmentsEnabled) &&
            (filter.group == null || asset.group == filter.group) &&
            (asset.details.name.contains(keyword.trim(), true) || asset.details.institution?.contains(keyword.trim(), true) == true)
    }
    val ids = rows.map { it.id }
    val selected = workspaceSelectionId(ids, wanted)
    val holding = rows.firstOrNull { it.id == selected }
    val sources = book.visible.mapNotNull { it.details.source?.takeUnless { source -> source == GoldSource.MANUAL } }.distinct()
    val create = {
        if (!busy) {
            if (!book.investmentsEnabled || filter == PortfolioFilter.SAVINGS) actions.create(AssetType.SAVINGS_POCKET)
            else adding = true
        }
    }
    FinanceWorkspaceKeys(ids, selected, { wanted = it }, onNew = create, onSearch = { search.requestFocus() },
        onEdit = { id ->
            rows.firstOrNull { it.id == id && it.active }?.let {
                when (it.details.type) {
                    AssetType.SAVINGS_POCKET -> actions.setBalance(it)
                    AssetType.TIME_DEPOSIT -> actions.edit(it)
                    AssetType.UNIT_ASSET -> { wanted = id; focusPriceFor = id }
                }
            }
        }, onEscape = {
            if (keyword.isEmpty()) false else { keyword = ""; focus.clearFocus(); true }
        })
    ScreenHeader("Savings & Investments", onBack) { WorkspaceLink("Add Asset", create, "N", Res.drawable.ph_plus, enabled = !busy) }
    PortfolioTotals(book, data.today, masked)
    error?.let { SetupError(it) }
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(0.60f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WalletTextField(keyword, { keyword = it }, "Search holdings", Modifier.fillMaxWidth().focusRequester(search),
                "Search holdings", true, trailing = { ShortcutKeycap("F") })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PortfolioFilter.entries.filter { it != PortfolioFilter.INVESTMENTS || book.investmentsEnabled }.forEach { choice ->
                    ChoiceChip(choice.label, filter == choice, !busy, minWidth = 44.dp) { filter = choice }
                }
                if (book.holdings.any { !it.active }) WorkspaceLink(if (includeClosed) "Hide Closed" else "Show Closed", { includeClosed = !includeClosed })
            }
            if (sources.isNotEmpty()) {
                WorkspaceLink(if (refreshing) "Refreshing…" else "Refresh Prices", { actions.refresh(null) }, enabled = !refreshing && !busy)
                if (sources.any { it in retryLimited }) GoldRetryStatus()
                sources.forEach { GoldRefreshStatus(it, refreshResults[it], it in book.quotes) }
            }
            if (rows.isEmpty()) {
                val emptyPortfolio = book.visible.none { filter.group == null || it.group == filter.group }
                if (emptyPortfolio && keyword.isBlank()) {
                    val investment = filter == PortfolioFilter.INVESTMENTS
                    MascotEmptyState(MascotEmptyContext.SAVINGS_AND_INVESTMENTS,
                        actionLabel = if (investment) "+ Add Investment" else MascotEmptyContext.SAVINGS_AND_INVESTMENTS.action,
                        onAction = { if (investment) create() else actions.create(AssetType.SAVINGS_POCKET) }, enabled = !busy)
                } else Text("No matching holdings", style = type.bodySm, color = colors.onSurfaceVariant)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth >= 368.dp) 2 else 1
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.chunked(columns).forEach { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            line.forEach { asset ->
                                FinanceCard(Modifier.weight(1f).workspaceRow(asset.id == selected, card = true)
                                    .clickable { wanted = asset.id }, padding = 10.dp, spacing = 6.dp) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PastelIconBubble(painterResource(AssetIcon.from(asset.details.iconKey).resource),
                                            assetPreset(asset.details.colorHex), size = 32.dp)
                                        Column(Modifier.weight(1f)) {
                                            SingleLineText(asset.details.name, style = type.labelLg)
                                            SingleLineText(asset.details.institution ?: asset.details.type.label, style = type.labelSm, color = colors.onSurfaceVariant)
                                        }
                                    }
                                    PrivacyAmountText(asset.value(book.quotes), masked, Modifier.fillMaxWidth(), style = type.labelLg)
                                    if (!asset.active) SingleLineText("Closed", style = type.labelSm, color = colors.onSurfaceVariant)
                                }
                            }
                            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        VerticalDivider(color = colors.outlineVariant)
        Column(Modifier.weight(0.40f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (holding == null) Text("Select a holding to inspect", style = type.bodySm, color = colors.onSurfaceVariant)
            else key(holding.id) {
                if (holding.active) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkspaceLink("Edit", { actions.edit(holding) }, "E".takeIf { holding.details.type == AssetType.TIME_DEPOSIT }, enabled = !busy)
                    if (holding.details.type == AssetType.SAVINGS_POCKET) {
                        WorkspaceLink("Update Balance", { actions.setBalance(holding) }, "E", enabled = !busy)
                    }
                }
                AssetCard(holding, book, data.today, masked, showDepositEstimate = false,
                    onAction = { actions.move(holding, it) })
                if (holding.active) when (holding.details.type) {
                    AssetType.TIME_DEPOSIT -> DepositInterestCalculator(holding, data.today, masked)
                    AssetType.UNIT_ASSET -> BuybackCalculator(holding, book, masked, busy, priceField, focusPriceFor == holding.id,
                        onFocused = { focusPriceFor = null }) { actions.savePrice(holding, it) }
                    AssetType.SAVINGS_POCKET -> Unit
                }
                val events = book.events.filter { it.assetId == holding.id }.sortedByDescending { it.at }
                FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
                    Text("Contribution History", style = type.titleMd)
                    if (events.isEmpty()) Text("No recorded activity", style = type.bodySm, color = colors.onSurfaceVariant)
                    for (event in events) {
                        HorizontalDivider(color = colors.outlineVariant)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                SingleLineText(event.kind.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase), style = type.labelMd)
                                SingleLineText(event.at.toLocalDateTime(data.zone).date.shortLabel(), style = type.labelSm.tabularNumerals(),
                                    color = colors.onSurfaceVariant)
                            }
                            PrivacyAmountText(event.valueDelta, masked, style = type.labelSm, showPlus = true)
                        }
                    }
                }
            }
        }
    }
    if (adding) {
        AdaptiveSheetOrDialog(true, { adding = false }, "Add Asset", bottomPadding = 16.dp) {
            ScreenHeader("Add Asset", { adding = false })
            val options = if (filter == PortfolioFilter.INVESTMENTS) listOf(AssetType.TIME_DEPOSIT, AssetType.UNIT_ASSET)
                else AssetType.entries
            for (kind in options) SecondaryAction(kind.label, { adding = false; actions.create(kind) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun PortfolioTotals(book: AssetBook, today: LocalDate, masked: Boolean) {
    val accounts = book.visible
    val deposits = accounts.filter { it.details.type == AssetType.TIME_DEPOSIT }
    val units = accounts.filter { it.details.type == AssetType.UNIT_ASSET }
    val pocketTotal = book.total(AssetGroup.SAVINGS)
    val depositTotal = deposits.fold(0L) { sum, item -> addIdr(sum, item.principal) }
    val estimates = deposits.map {
        val details = it.details
        val end = today.coerceIn(details.start, requireNotNull(details.maturity))
        runCatching { AssetAccounting.interest(it.principal, requireNotNull(details.annualRate), details.start, end, details.tax).net }.getOrNull()
    }
    val interest = estimates.takeIf { null !in it }?.filterNotNull()?.fold(0L, ::addIdr)
    val value = units.fold(0L) { sum, unit -> addIdr(sum, unit.value(book.quotes)) }
    val basis = units.fold(0L) { sum, unit -> addIdr(sum, unit.principal) }
    val visible = book.investmentsEnabled
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PortfolioKpi("Savings Pockets", pocketTotal, "Active pockets", accounts.count { it.group == AssetGroup.SAVINGS }.toString(),
            masked, Modifier.weight(1f))
        PortfolioKpi("Active Time Deposits", depositTotal.takeIf { visible }, "Accrued interest",
            if (masked) MaskedIdr else interest?.formatIdr() ?: "Outside IDR range", masked, Modifier.weight(1f))
        PortfolioKpi("Unit Investments", value.takeIf { visible }, "Unrealized gain / loss",
            if (masked) MaskedIdr else subtractIdr(value, basis).formatIdr(showPlus = true), masked, Modifier.weight(1f))
    }
}

@Composable
private fun PortfolioKpi(label: String, amount: Long?, caption: String, detail: String, masked: Boolean, modifier: Modifier) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    FinanceCard(modifier, padding = 10.dp, spacing = 4.dp) {
        Text(label, style = type.labelLg, maxLines = 2)
        if (amount == null) Text("Investments hidden", style = type.labelSm, color = colors.onSurfaceVariant)
        else {
            PrivacyAmountText(amount, masked, Modifier.fillMaxWidth(), style = type.titleMd)
            SingleLineText(caption, style = type.labelSm, color = colors.onSurfaceVariant)
            SingleLineText(detail, style = type.labelSm.tabularNumerals())
        }
    }
}

private enum class InterestPeriod(val label: String) {
    TO_DATE("To Date"), AT_MATURITY("At Maturity")
}

@Composable
private fun DepositInterestCalculator(asset: SavingsAsset, today: LocalDate, masked: Boolean) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val details = asset.details
    val maturity = requireNotNull(details.maturity)
    var period by remember { mutableStateOf(InterestPeriod.AT_MATURITY) }
    val end = if (period == InterestPeriod.TO_DATE) today.coerceIn(details.start, maturity) else maturity
    val estimate = remember(asset, end) {
        runCatching { AssetAccounting.interest(asset.principal, requireNotNull(details.annualRate), details.start, end, details.tax) }.getOrNull()
    }
    FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
        Text("Interest Calculator", style = type.titleMd)
        SegmentedPillRow(InterestPeriod.entries, period, { period = it }, InterestPeriod::label, groupLabel = "Interest period")
        SingleLineText(DateRange(details.start, end).displayLabel(), style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
        if (estimate == null) {
            Text("Estimated interest exceeds the IDR limit", style = type.labelSm, color = colors.onSurfaceVariant)
        } else {
            for ((label, value) in listOf("Gross interest" to estimate.gross, "Tax withheld" to estimate.withholding, "Net interest" to estimate.net)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText(label, Modifier.weight(1f), style = type.labelMd)
                    PrivacyAmountText(value, masked, style = type.labelMd)
                }
            }
        }
    }
}

@Composable
private fun BuybackCalculator(
    asset: SavingsAsset, book: AssetBook, masked: Boolean, busy: Boolean, field: FocusRequester, requestFocus: Boolean,
    onFocused: () -> Unit, onSave: (Long) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val saved = asset.price(book.quotes)
    var input by remember(asset.id, saved, masked) { mutableStateOf(if (masked) "" else saved?.toString().orEmpty()) }
    val price = input.toLongOrNull()?.takeIf { it > 0 }
    val quantity = requireNotNull(asset.quantity)
    val result = price?.let { runCatching { assetMultiplyDivide(quantity, it, MICROS_PER_UNIT, round = true) }.getOrNull() }
    LaunchedEffect(requestFocus) {
        if (requestFocus) { withFrameNanos { }; field.requestFocus(); onFocused() }
    }
    FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
        Text("Buyback Calculator", style = type.titleMd)
        RupiahField("Price per unit", input, { input = it }, !busy, modifier = Modifier.focusRequester(field).onPreviewKeyEvent {
            if (!busy && it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter) && price != null && result != null) {
                onSave(price)
                true
            } else false
        })
        if (result != null) {
            SingleLineText("Estimated value", style = type.labelSm, color = colors.onSurfaceVariant)
            PrivacyAmountText(result, masked, style = type.labelLg)
        }
        WorkspaceLink("Save Buyback Price", { price?.let(onSave) }, "Enter", enabled = !busy && price != null && result != null)
    }
}

@Composable
internal fun SavingsBalanceDialog(
    asset: SavingsAsset, accounts: List<Account>, masked: Boolean, busy: Boolean, error: String?,
    onClose: () -> Unit, onSave: (Long, Long) -> Unit,
) {
    val type = LocalAppTypography.current
    val wallets = accounts.filter { it.details.group != AccountGroup.CREDIT_CARD }
    var wallet by remember { mutableStateOf(wallets.firstOrNull()?.id) }
    var digits by remember(asset.id) { mutableStateOf(if (masked) "" else asset.principal.toString()) }
    val target = digits.toLongOrNull()?.takeIf { it != asset.principal }
    val balanceFocus = remember { FocusRequester() }
    val enabled = !busy && target != null && wallet != null
    val save = { if (enabled) onSave(requireNotNull(wallet), requireNotNull(target)) }
    LaunchedEffect(Unit) { withFrameNanos { }; balanceFocus.requestFocus() }
    AdaptiveSheetOrDialog(true, { if (!busy) onClose() }, "Update Savings Balance", bottomPadding = 16.dp,
        autofocusContent = true, onPreviewKey = {
            if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) { save(); true } else false
        }) {
        ScreenHeader("Update Savings Balance", onClose)
        Text(asset.details.name, style = type.bodyMd)
        RupiahField("New balance", digits, { digits = it }, !busy, modifier = Modifier.focusRequester(balanceFocus))
        if (target != null) {
            SingleLineText(if (target > asset.principal) "Transfer into savings" else "Transfer out of savings", style = type.labelMd)
            PrivacyAmountText(kotlin.math.abs(subtractIdr(target, asset.principal)), masked, style = type.labelLg)
        }
        AssetWalletPicker("Wallet", wallets, wallet, !busy) { wallet = it }
        error?.let { SetupError(it) }
        PrimaryButton("Save Balance", save, Modifier.fillMaxWidth(), enabled = enabled)
    }
}
