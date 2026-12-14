package app.financialgps.ui.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AssetGroup
import app.financialgps.domain.SavingsAsset
import app.financialgps.domain.DateRange
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.DebtRecord
import app.financialgps.domain.NetBalanceCalculator
import app.financialgps.domain.NetBalanceReport
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_credit_card
import app.financialgps.resources.ph_hand_coins
import app.financialgps.resources.ph_receipt
import app.financialgps.resources.ph_wallet
import app.financialgps.resources.ph_piggy_bank
import app.financialgps.resources.ph_trend_up
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.ui.transactions.ReportLedgerFilter
import org.jetbrains.compose.resources.DrawableResource

@Composable
internal fun NetBalanceView(
    data: FinanceScreenData, report: NetBalanceReport, range: DateRange, masked: Boolean,
    onLedger: (HistoryFilters) -> Unit, onAsset: (SavingsAsset) -> Unit,
    split: Boolean = false,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val balance = report.current
    FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.xs) {
        SingleLineText("Net Balance", style = typography.labelLg, color = colors.onSurfaceVariant)
        ReportAmount(balance.netBalance, masked, Modifier.fillMaxWidth(), hero = true)
        if (!masked) {
            val change = report.change
            val positive = change >= 0
            val percent = report.changePercent?.let {
                val sign = if (change > 0) "+" else if (change < 0) "-" else ""
                " · $sign$it%"
            }.orEmpty()
            SingleLineText(change.formatIdr(showPlus = true) + percent,
                Modifier.clip(AppShapes.pill).background(if (positive) colors.successContainer else colors.errorContainer)
                    .padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
                style = typography.labelMd.tabularNumerals(),
                color = if (positive) colors.onSuccessContainer else colors.onErrorContainer)
            SingleLineText("Since ${range.start.shortLabel()}", style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
        }
    }
    FinanceCard(Modifier.fillMaxWidth()) {
        SingleLineText("Net Balance Over Time", style = typography.titleMd)
        ReportLineChart(range, listOf(ReportLine(report.points.map { it.amount }, colors.primary)), masked, fill = true, hoverPoints = split) { index ->
            val point = report.points[index]
            SingleLineText(point.date.shortLabel(), style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
            ReportAmount(point.amount, false)
        }
    }

    val accounts = data.snapshot.accounts
    val book = data.snapshot.assetBook
    val debts = data.snapshot.debts.filter(DebtRecord::isOpen)
    fun accountDetail(account: Account) = HistoryFilters(wallet = account.id, dates = range,
        report = ReportLedgerFilter(account.details.name))
    fun debtDetail(debt: DebtRecord) = HistoryFilters(dates = range,
        report = ReportLedgerFilter(debt.counterparty, debtId = debt.id))

    val assets: @Composable () -> Unit = {
        PositionSection("What You Have", balance.have, colors.onSuccessContainer, masked) {
            PositionAccordion("Wallets", Res.drawable.ph_wallet, PresetColor.INDIGO, balance.walletsTotal, masked) {
                val wallets = accounts.filter { it.details.group != AccountGroup.CREDIT_CARD }
                if (wallets.isEmpty()) PositionEmpty("No wallets")
                wallets.forEach { account ->
                    PositionRow(account.details.name, account.balance, masked) { onLedger(accountDetail(account)) }
                }
            }
            PositionAccordion("Savings", Res.drawable.ph_piggy_bank, PresetColor.EMERALD, balance.savingsTotal, masked) {
                val pockets = book.visible.filter { it.group == AssetGroup.SAVINGS }
                if (pockets.isEmpty()) PositionEmpty("No savings pockets")
                pockets.forEach { asset ->
                    PositionRow(asset.details.name, asset.value(book.quotes), masked) { onAsset(asset) }
                }
            }
            if (book.investmentsEnabled || balance.investmentsTotal != 0L) {
                PositionAccordion("Investments", Res.drawable.ph_trend_up, PresetColor.MAUVE, balance.investmentsTotal, masked) {
                    val holdings = book.holdings.filter { it.active && it.group == AssetGroup.INVESTMENT }
                    if (holdings.isEmpty()) PositionEmpty("No active investments")
                    holdings.forEach { asset ->
                        PositionRow(asset.details.name, asset.value(book.quotes), masked) { onAsset(asset) }
                    }
                }
            }
            PositionAccordion("Owed to You", Res.drawable.ph_hand_coins, PresetColor.TEAL, balance.owedToYouTotal, masked) {
                val lent = debts.filter { it.direction == DebtDirection.LEND }
                if (lent.isEmpty()) PositionEmpty("No money owed to you")
                lent.forEach { debt ->
                    PositionRow(debt.counterparty, debt.remaining, masked) { onLedger(debtDetail(debt)) }
                }
            }
        }
    }
    val liabilities: @Composable () -> Unit = {
        PositionSection("What You Owe", balance.owe, colors.onErrorContainer, masked) {
            PositionAccordion("Credit & PayLater", Res.drawable.ph_credit_card, PresetColor.CRIMSON, balance.creditPayLaterTotal, masked) {
                val credit = accounts.filter { it.details.group == AccountGroup.CREDIT_CARD }
                if (credit.isEmpty()) PositionEmpty("No credit accounts")
                credit.forEach { account ->
                    val limit = account.details.creditLimit?.takeUnless { masked }?.let { "${it.formatIdr()} limit" }
                    PositionRow(account.details.name, NetBalanceCalculator.creditOwed(account.balance), masked, limit) {
                        onLedger(accountDetail(account))
                    }
                }
            }
            PositionAccordion("You Owe", Res.drawable.ph_receipt, PresetColor.PEACH, balance.youOweTotal, masked) {
                val borrowed = debts.filter { it.direction == DebtDirection.BORROW }
                if (borrowed.isEmpty()) PositionEmpty("No outstanding loans")
                borrowed.forEach { debt ->
                    PositionRow(debt.counterparty, debt.remaining, masked) { onLedger(debtDetail(debt)) }
                }
            }
        }
    }
    if (split) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FinanceCard(Modifier.weight(1f)) { assets() }
            FinanceCard(Modifier.weight(1f)) { liabilities() }
        }
    } else FinanceCard(Modifier.fillMaxWidth()) {
        assets()
        liabilities()
    }
}

@Composable
private fun PositionSection(label: String, total: Long, color: Color, masked: Boolean, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(LocalAppColors.current.surfaceContainerLow, AppShapes.md)
        .padding(AppSpacing.md)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SingleLineText(label, Modifier.weight(1f), style = LocalAppTypography.current.titleMd)
            ReportAmount(total, masked, Modifier.weight(1f), color = color, textAlign = TextAlign.End)
        }
        content()
    }
}

@Composable
private fun PositionAccordion(label: String, icon: DrawableResource, preset: PresetColor, amount: Long, masked: Boolean, content: @Composable () -> Unit) {
    val colors = LocalAppColors.current
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(AppShapes.sm).clickable(role = Role.Button) { expanded = !expanded }
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        PastelIconBubble(icon, preset)
        SingleLineText(label, Modifier.weight(1f), style = LocalAppTypography.current.labelMd)
        ReportAmount(amount, masked, Modifier.weight(1f), textAlign = TextAlign.End)
        androidx.compose.foundation.layout.Box(Modifier.rotate(if (expanded) 90f else 0f)) {
            FinanceIcon(Res.drawable.ph_caret_right, 14.dp, colors.onSurfaceVariant)
        }
    }
    if (expanded) Column(Modifier.fillMaxWidth().padding(start = AppSpacing.lg)) { content() }
}

@Composable
private fun PositionRow(name: String, amount: Long, masked: Boolean, detail: String? = null, open: () -> Unit) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(AppShapes.sm).clickable(role = Role.Button, onClick = open),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
    ) {
        Column(Modifier.weight(1f)) {
            SingleLineText(name, style = typography.labelMd)
            detail?.let { SingleLineText(it, style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant) }
        }
        ReportAmount(amount, masked, Modifier.weight(1f), textAlign = TextAlign.End)
        FinanceIcon(Res.drawable.ph_caret_right, 14.dp, colors.onSurfaceVariant)
    }
}

@Composable
private fun PositionEmpty(text: String) = SingleLineText(text, style = LocalAppTypography.current.bodySm,
    color = LocalAppColors.current.onSurfaceVariant, modifier = Modifier.padding(vertical = AppSpacing.xs))
