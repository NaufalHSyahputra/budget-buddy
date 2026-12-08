package app.financialgps.ui.assets

import app.financialgps.ui.components.MascotEmptyContext
import app.financialgps.ui.components.MascotEmptyState

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.financialgps.domain.AssetBook
import app.financialgps.domain.AssetAccounting
import app.financialgps.domain.AssetGroup
import app.financialgps.domain.AssetType
import app.financialgps.domain.GoldSource
import app.financialgps.data.GoldRefreshResult
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.SavingsAsset
import app.financialgps.domain.assetMultiplyDivide
import app.financialgps.domain.formatAssetUnits
import app.financialgps.domain.formatIdr
import app.financialgps.domain.reportPercent
import app.financialgps.domain.reportMagnitude
import app.financialgps.resources.Res
import app.financialgps.resources.ph_bank
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_trend_up
import app.financialgps.resources.ph_piggy_bank
import app.financialgps.resources.ph_plus
import app.financialgps.resources.ph_shield_check
import app.financialgps.resources.ph_compass
import app.financialgps.resources.ph_wallet
import app.financialgps.ui.budgets.dateLabel
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.reports.ReportAmount
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals
import androidx.compose.ui.graphics.toArgb
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

internal enum class AssetIcon(val key: String, val label: String, val resource: DrawableResource) {
    POCKET("ph-piggy-bank", "Piggy bank", Res.drawable.ph_piggy_bank),
    BANK("ph-bank", "Bank", Res.drawable.ph_bank),
    TREND("ph-trend-up", "Investments", Res.drawable.ph_trend_up),
    SHIELD("ph-shield-check", "Shield", Res.drawable.ph_shield_check),
    WALLET("ph-wallet", "Wallet", Res.drawable.ph_wallet),
    TARGET("ph-compass", "Compass", Res.drawable.ph_compass);

    companion object {
        fun from(key: String) = entries.firstOrNull { it.key == key } ?: if (key == "ph-coins") TREND else POCKET
        fun default(type: AssetType) = when (type) {
            AssetType.SAVINGS_POCKET -> POCKET
            AssetType.TIME_DEPOSIT -> BANK
            AssetType.UNIT_ASSET -> TREND
        }
    }
}

internal fun PresetColor.assetHex() = "#" + (light.foreground.toArgb() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()
internal fun assetPreset(hex: String) = PresetColor.standard.firstOrNull { it.assetHex().equals(hex, true) } ?: PresetColor.INDIGO

internal enum class AssetAction(val label: String) {
    ADD("Add Funds"), WITHDRAW("Withdraw to Wallet"), BUY("Buy More"), SELL("Sell / Redeem"),
    DISBURSE("Disburse to Wallet"), ROLLOVER("Rollover"),
}

@Composable
internal fun AssetsScreen(
    book: AssetBook,
    group: AssetGroup,
    selected: String?,
    today: LocalDate,
    masked: Boolean,
    refreshing: Boolean,
    refreshResults: Map<GoldSource, GoldRefreshResult>,
    retryLimited: Set<GoldSource>,
    onBack: () -> Unit,
    onCreate: (AssetType) -> Unit,
    onOpen: (SavingsAsset) -> Unit,
    onEdit: (SavingsAsset) -> Unit,
    onAction: (SavingsAsset, AssetAction) -> Unit,
    onRefresh: (GoldSource?) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val savings = group == AssetGroup.SAVINGS
    val visible = book.visible.filter { it.group == group }
    val holding = book.holdings.firstOrNull { it.id == selected && it.group == group }
    var showClosed by remember { mutableStateOf(false) }
    var choosingInvestment by remember { mutableStateOf(false) }

    ScreenHeader(holding?.details?.name ?: if (savings) "Savings" else "Investments", onBack) {
        if (holding?.active == true) SecondaryAction("Edit", { onEdit(holding) })
    }
    if (group == AssetGroup.INVESTMENT && !book.investmentsEnabled) {
        SingleLineText("Investments are hidden", style = type.bodyMd)
        return
    }
    if (selected == null) {
        FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.xs) {
            SingleLineText(if (savings) "Total Savings" else "Total Investments", style = type.labelMd,
                color = colors.onSurfaceVariant)
            ReportAmount(book.total(group), masked, Modifier.fillMaxWidth(), hero = true)
            val count = visible.size
            val noun = if (savings) "pocket" else "active holding"
            SingleLineText("$count $noun${if (count == 1) "" else "s"}",
                style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
        }
        if (visible.isEmpty()) {
            MascotEmptyState(MascotEmptyContext.SAVINGS_AND_INVESTMENTS,
                actionLabel = if (savings) MascotEmptyContext.SAVINGS_AND_INVESTMENTS.action else "+ Add Investment",
                onAction = { if (savings) onCreate(AssetType.SAVINGS_POCKET) else choosingInvestment = true })
        } else if (savings) {
            PrimaryButton("New Pocket", { onCreate(AssetType.SAVINGS_POCKET) }, Modifier.fillMaxWidth()) {
                FinanceIcon(Res.drawable.ph_plus, 18.dp, colors.onPrimary)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                SecondaryAction("Time Deposit", { onCreate(AssetType.TIME_DEPOSIT) }, Modifier.weight(1f), icon = Res.drawable.ph_plus)
                SecondaryAction("Unit Asset", { onCreate(AssetType.UNIT_ASSET) }, Modifier.weight(1f), icon = Res.drawable.ph_plus)
            }
            val sources = visible.mapNotNull { it.details.source?.takeUnless { source -> source == GoldSource.MANUAL } }.distinct()
            if (sources.isNotEmpty()) {
                SecondaryAction(if (refreshing) "Refreshing…" else "Refresh Prices", { onRefresh(null) }, enabled = !refreshing)
                if (sources.any { it in retryLimited }) GoldRetryStatus()
                sources.forEach { GoldRefreshStatus(it, refreshResults[it], it in book.quotes) }
            }
        }
        if (choosingInvestment) {
            val close = { choosingInvestment = false }
            AdaptiveSheetOrDialog(true, close, "Add Investment") {
                ScreenHeader("Add Investment", close)
                for (type in listOf(AssetType.TIME_DEPOSIT, AssetType.UNIT_ASSET)) {
                    SecondaryAction(type.label, { close(); onCreate(type) }, Modifier.fillMaxWidth())
                }
            }
        }
        visible.forEach { asset ->
            AssetCard(asset, book, today, masked, onOpen = { onOpen(asset) }, onAction = { onAction(asset, it) })
        }
        val closed = book.holdings.filter { it.group == group && !it.active }
        if (closed.isNotEmpty()) {
            SecondaryAction(if (showClosed) "Hide Closed Holdings" else "Closed Holdings", { showClosed = !showClosed })
            if (showClosed) closed.forEach { asset ->
                AssetCard(asset, book, today, masked, onOpen = { onOpen(asset) }, onAction = {})
            }
        }
        return
    }

    if (holding == null) {
        SingleLineText("Holding unavailable", style = type.bodyMd)
        return
    }
    AssetCard(holding, book, today, masked, onAction = { onAction(holding, it) })
    val source = holding.details.source?.takeUnless { it == GoldSource.MANUAL }
    if (holding.active && source != null) {
        SecondaryAction(if (refreshing) "Refreshing…" else "Refresh Price", { onRefresh(source) }, enabled = !refreshing)
        if (source in retryLimited) GoldRetryStatus()
        GoldRefreshStatus(source, refreshResults[source], source in book.quotes)
    }
    val events = book.events.filter { it.assetId == holding.id }.asReversed()
    if (events.isNotEmpty()) FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
        SingleLineText("Activity", style = type.titleMd)
        events.forEach { event ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                SingleLineText(event.kind.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase),
                    Modifier.weight(1f), style = type.labelLg)
                ReportAmount(event.valueDelta, masked, Modifier.weight(1f), signed = true)
            }
        }
    }
}

@Composable
internal fun GoldRetryStatus() {
    Text("Refresh tried recently. Try again in a minute.", style = LocalAppTypography.current.bodySm,
        color = LocalAppColors.current.onSurfaceVariant)
}

@Composable
internal fun GoldRefreshStatus(source: GoldSource, result: GoldRefreshResult?, hasQuote: Boolean) {
    val message = when (result) {
        GoldRefreshResult.FROM_HISTORY -> "Live price unavailable. Showing the last recorded quote."
        GoldRefreshResult.UNAVAILABLE -> if (hasQuote) "Refresh failed. Showing the saved quote."
            else "No buyback quote available. You can enter a manual price."
        else -> return
    }
    Column {
        SingleLineText(source.label, style = LocalAppTypography.current.labelMd)
        Text(message, style = LocalAppTypography.current.bodySm, color = LocalAppColors.current.onSurfaceVariant)
    }
}

@Composable
internal fun AssetCard(
    asset: SavingsAsset,
    book: AssetBook,
    today: LocalDate,
    masked: Boolean,
    onOpen: (() -> Unit)? = null,
    showDepositEstimate: Boolean = true,
    onAction: (AssetAction) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val details = asset.details
    val value = asset.value(book.quotes)
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.sm) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp)
                .then(if (onOpen == null) Modifier else Modifier.clip(AppShapes.sm).clickable(onClick = onOpen))
                .padding(vertical = AppSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
        ) {
            PastelIconBubble(painterResource(AssetIcon.from(details.iconKey).resource), assetPreset(details.colorHex),
                size = 40.dp)
            Column(Modifier.weight(1f)) {
                SingleLineText(details.name, style = type.titleMd)
                details.institution?.let { SingleLineText(it, style = type.labelSm, color = colors.onSurfaceVariant) }
            }
            if (onOpen != null) FinanceIcon(Res.drawable.ph_caret_right, 16.dp, colors.onSurfaceVariant)
        }
        if (!asset.active) {
            SingleLineText("Closed", style = type.bodySm, color = colors.onSurfaceVariant)
            return@FinanceCard
        }
        when (details.type) {
            AssetType.SAVINGS_POCKET -> {
                ReportAmount(value, masked, Modifier.fillMaxWidth(), hero = true)
                val target = details.target
                if (target != null && !masked) {
                    val fraction = (value.coerceAtMost(target).toDouble() / target).toFloat()
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(AppShapes.sm).background(colors.surfaceContainerLow)) {
                        Box(Modifier.fillMaxWidth(fraction).height(8.dp).background(colors.primary))
                    }
                    val share = reportPercent(value.toULong(), target.toULong())
                    SingleLineText("${value.formatIdr()} of ${target.formatIdr()} ($share%)",
                        style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
                } else if (target == null) {
                    SingleLineText("Open-ended savings", style = type.bodySm, color = colors.onSurfaceVariant)
                }
                details.annualRate?.let {
                    SingleLineText("$it% p.a.", style = type.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
                }
                AssetActions(AssetAction.ADD, AssetAction.WITHDRAW, onAction)
            }
            AssetType.TIME_DEPOSIT -> {
                ReportAmount(value, masked, Modifier.fillMaxWidth(), hero = true)
                val maturity = requireNotNull(details.maturity)
                val days = today.daysUntil(maturity)
                val status = if (days <= 0) "Matured" else "$days ${if (days == 1) "day" else "days"} left"
                SingleLineText("${details.annualRate}% p.a. · $status", style = type.bodySm.tabularNumerals())
                SingleLineText("Matures ${maturity.dateLabel()}", style = type.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
                if (showDepositEstimate) {
                    val interest = remember(asset) {
                        runCatching { AssetAccounting.interest(asset.principal, requireNotNull(details.annualRate),
                            details.start, maturity, details.tax).net }.getOrNull()
                    }
                    val estimate = if (masked) MaskedIdr else interest?.formatIdr(true)
                    SingleLineText(estimate?.let { "Est. net interest $it" } ?: "Estimated interest exceeds the IDR limit",
                        Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.standard).padding(AppSpacing.md),
                        style = type.labelMd.tabularNumerals(), color = colors.onSuccessContainer)
                }
                AssetActions(AssetAction.DISBURSE, AssetAction.ROLLOVER, onAction)
            }
            AssetType.UNIT_ASSET -> {
                val quote = book.quotes[details.source]
                val valuationLabel = when {
                    details.manualPrice != null || quote?.date == today -> "Current Value"
                    quote == null -> "Value at Cost"
                    else -> "Estimated Value"
                }
                SingleLineText(valuationLabel, style = type.labelMd, color = colors.onSurfaceVariant)
                ReportAmount(value, masked, Modifier.fillMaxWidth(), hero = true)
                val basis = if (masked) MaskedIdr else asset.principal.formatIdr()
                SingleLineText("Cost Basis $basis", style = type.labelMd.tabularNumerals())
                if (!masked) {
                    val delta = value - asset.principal
                    val share = if (asset.principal == 0L) "" else {
                        val sign = if (delta > 0) "+" else if (delta < 0) "-" else ""
                        val magnitude = delta.reportMagnitude()
                        val tenths = runCatching {
                            assetMultiplyDivide(magnitude.toLong(), 1000, asset.principal, round = true)
                        }.getOrNull()
                        val percentage = if (tenths == null) reportPercent(magnitude, asset.principal.toULong()).toString()
                            else "${tenths / 10}.${tenths % 10}"
                        " · $sign$percentage%"
                    }
                    SingleLineText(delta.formatIdr(true) + share,
                        Modifier.background(if (delta >= 0L) colors.successContainer else colors.errorContainer, AppShapes.md)
                            .padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
                        color = if (delta >= 0L) colors.onSuccessContainer else colors.onErrorContainer,
                        style = type.labelMd.tabularNumerals())
                }
                val quantity = if (masked) "•••" else requireNotNull(asset.quantity).formatAssetUnits()
                SingleLineText("$quantity ${details.unit?.key} · ${details.source?.label.orEmpty()}", style = type.bodySm.tabularNumerals(),
                    color = colors.onSurfaceVariant)
                when {
                    details.manualPrice != null -> SingleLineText("Manual price", style = type.bodySm, color = colors.onSurfaceVariant)
                    quote != null -> Column(
                        Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.standard).padding(AppSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    ) {
                        SingleLineText("Price dated ${quote.date.dateLabel()}", style = type.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
                        if (!masked) SingleLineText("Buyback ${quote.buyback.formatIdr()} per gram", style = type.labelMd.tabularNumerals(),
                            color = colors.onSurface)
                        if (!masked) SingleLineText("Retail ${quote.sell.formatIdr()} per gram", style = type.bodySm.tabularNumerals(),
                            color = colors.onSurfaceVariant)
                    }
                    else -> SingleLineText("Using cost basis until a price is available", style = type.bodySm,
                        color = colors.onSurfaceVariant)
                }
                AssetActions(AssetAction.BUY, AssetAction.SELL, onAction)
            }
        }
    }
}

@Composable
private fun AssetActions(primary: AssetAction, secondary: AssetAction, onAction: (AssetAction) -> Unit) {
    val longPair = primary == AssetAction.DISBURSE || secondary == AssetAction.WITHDRAW
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        SecondaryAction(primary.label, { onAction(primary) }, Modifier.weight(if (primary == AssetAction.DISBURSE) 1.5f else 1f))
        SecondaryAction(secondary.label, { onAction(secondary) },
            Modifier.weight(if (longPair && secondary == AssetAction.WITHDRAW) 1.5f else 1f))
    }
}
