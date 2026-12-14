package app.financialgps.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.*
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.AppWindowSizeClass
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.navigation.workspaceRow
import app.financialgps.ui.recurring.RecurringCategoryBubble
import app.financialgps.ui.theme.*
import app.financialgps.ui.transactions.label
import app.financialgps.ui.wallets.*
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime

internal val homeWorkspacePanels = setOf(
    DashboardWidget.MY_WALLETS, DashboardWidget.UPCOMING_BILLS_MATURITIES, DashboardWidget.CATEGORY_BUDGETS,
)

internal data class HomeWorkspaceActions(
    val newTransaction: () -> Unit,
    val transfer: () -> Unit,
    val confirm: (RecurringItem) -> Unit,
    val skip: (RecurringItem) -> Unit,
    val busy: Boolean,
)

@Composable
internal fun ExecutiveStrip(
    data: FinanceScreenData, masked: Boolean, onMaskedChange: (Boolean) -> Unit,
    showSavingsRate: Boolean, celebrating: Boolean, onReports: (() -> Unit)?, actions: HomeWorkspaceActions,
) {
    val kpis = data.dashboard.executive
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FinanceCard(Modifier.weight(1f).heightIn(min = 252.dp), padding = 12.dp, spacing = 8.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                MascotCompanionBadge(data.homeMascotMood(masked, celebrating), 32.dp)
                PrivacyToggle(masked, onMaskedChange)
            }
            Text("Daily Safe-to-Spend", style = type.labelMd, color = colors.onSurfaceVariant, maxLines = 2)
            kpis.safeToSpend?.let {
                PrivacyAmountText(it, masked, Modifier.fillMaxWidth(), style = type.headlineMd, hero = true)
            }
            ProgressBar(kpis.cycleProgress, colors.primary)
            val days = kpis.daysLeft
            SingleLineText(if (days == 1) "Last day of this cycle" else "$days days left in this cycle",
                style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
            val budget = kpis.remainingBudget
            if (budget == null) {
                SingleLineText("No cycle budget set", style = type.labelSm, color = colors.onSurfaceVariant)
            } else {
                SingleLineText("Cycle budget remaining", style = type.labelSm, color = colors.onSurfaceVariant)
                PrivacyAmountText(budget, masked, Modifier.fillMaxWidth(), style = type.labelLg)
            }
            if (kpis.committedBills > 0) {
                SingleLineText("Committed bills", style = type.labelSm, color = colors.onSurfaceVariant)
                PrivacyAmountText(kpis.committedBills, masked, Modifier.fillMaxWidth(), style = type.labelMd)
            }
        }
        FinanceCard(Modifier.weight(1f).heightIn(min = 252.dp), padding = 12.dp, spacing = 8.dp) {
            Text("Cycle Cashflow", style = type.titleMd, maxLines = 2)
            CycleFigure("Total income", kpis.flow.income, masked)
            CycleFigure("Total spending", kpis.flow.expense, masked)
            val tint = if (kpis.flow.net < 0L) colors.onErrorContainer else colors.onSuccessContainer
            CycleFigure("Net cashflow", kpis.flow.net, masked, tint = tint)
            if (!masked) {
                val share = kpis.spendingShare
                ProgressBar(share ?: 0f, colors.onErrorContainer, if (share == null) colors.surfaceContainerHigh else colors.success)
            }
            if (showSavingsRate && !masked) data.dashboard.savingsRate?.let {
                SingleLineText("$it% savings rate", style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
            }
            onReports?.let { WorkspaceLink("View cashflow report", it) }
        }
        FinanceCard(Modifier.weight(1f).heightIn(min = 252.dp), padding = 12.dp, spacing = 8.dp) {
            Text("Net Available Balance", style = type.titleMd, maxLines = 2)
            PrivacyAmountText(kpis.includedBalance, masked, Modifier.fillMaxWidth(), style = type.headlineMd, hero = true)
            CycleFigure("Excluded wallets (${kpis.excludedCount})", kpis.excludedBalance, masked)
            val assetBook = data.snapshot.assetBook
            val holdings = addIdr(assetBook.total(AssetGroup.SAVINGS), assetBook.total(AssetGroup.INVESTMENT))
            val liabilities = addIdr(data.dashboard.credit.totalOwed, data.dashboard.youOwe.amount)
            if (holdings > 0L) CycleFigure("Savings & investments", holdings, masked)
            if (liabilities > 0L) CycleFigure("Liabilities", liabilities, masked)
            WorkspaceLink("New Transaction", actions.newTransaction, "N", enabled = !actions.busy)
            WorkspaceLink("Transfer", actions.transfer, icon = Res.drawable.ph_arrows_left_right,
                enabled = !actions.busy && data.accounts.size > 1)
        }
    }
}

@Composable
private fun CycleFigure(label: String, value: Long, masked: Boolean, tint: androidx.compose.ui.graphics.Color = LocalAppColors.current.onSurface) {
    val typography = LocalAppTypography.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SingleLineText(label, style = typography.labelSm, color = LocalAppColors.current.onSurfaceVariant)
        PrivacyAmountText(value, masked, Modifier.fillMaxWidth(), style = typography.labelLg, color = tint)
    }
}

@Composable
internal fun HomeWorkspacePanels(
    data: FinanceScreenData, masked: Boolean, actions: HomeWidgetActions, workspace: HomeWorkspaceActions,
    showSavingsGoals: Boolean, onTransactions: () -> Unit, onEntry: (LedgerEntry) -> Unit,
) {
    val left: @Composable ColumnScope.() -> Unit = {
        WalletGrid(data, masked, actions.walletDetail, actions.wallets)
        RecentTransactions(data, masked, onTransactions, onEntry)
    }
    val right: @Composable ColumnScope.() -> Unit = {
        UpcomingPanel(data, masked, actions.upcoming, workspace)
        CategoryBudgetsWidget(data.dashboard, masked, actions, budgets = data.dashboard.activeBudgets)
        if (showSavingsGoals) HomeWidget(DashboardWidget.SAVINGS_GOALS, data, masked, actions)
    }
    if (LocalAppWindowSizeClass.current == AppWindowSizeClass.Expanded) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(0.65f), verticalArrangement = Arrangement.spacedBy(12.dp), content = left)
            Column(Modifier.weight(0.35f), verticalArrangement = Arrangement.spacedBy(12.dp), content = right)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = left)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = right)
    }
}

@Composable
private fun WalletGrid(data: FinanceScreenData, masked: Boolean, onWallet: (Long) -> Unit, onAll: () -> Unit) =
    FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
        WorkspacePanelHeader("My Wallets", "Manage wallets", onAll)
        BoxWithConstraints {
            val columns = if (maxWidth >= 640.dp) 4 else 3
            val accounts = data.dashboard.wallets
            if (accounts.isEmpty()) {
                SingleLineText("No included cash, bank, or e-wallet accounts", style = LocalAppTypography.current.bodySm)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.take(columns).forEach { wallet ->
                        val details = wallet.details
                        TactileWalletCard(details.name, details.iconKey, details.resolvedCardStyle,
                            wallet.balance, modifier = Modifier.weight(1f), compact = true, gridItem = true, masked = masked,
                            onClick = { onWallet(wallet.id) })
                    }
                }
            }
        }
    }

@Composable
private fun RecentTransactions(
    data: FinanceScreenData, masked: Boolean, onTransactions: () -> Unit, onEntry: (LedgerEntry) -> Unit,
) = FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 0.dp) {
    WorkspacePanelHeader("Recent Transactions", "View all in Transactions", onTransactions)
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    val entries = data.snapshot.ledger.take(8)
    if (entries.isEmpty()) SingleLineText("No transactions yet", style = type.bodySm, color = colors.onSurfaceVariant)
    else {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SingleLineText("Date", Modifier.weight(0.16f), style = type.labelSm, color = colors.onSurfaceVariant)
            SingleLineText("Title & category", Modifier.weight(0.36f), style = type.labelSm, color = colors.onSurfaceVariant)
            SingleLineText("Wallet", Modifier.weight(0.20f), style = type.labelSm, color = colors.onSurfaceVariant)
            SingleLineText("Amount", Modifier.weight(0.28f), style = type.labelSm, color = colors.onSurfaceVariant, textAlign = TextAlign.End)
        }
        for (entry in entries) key(entry.id) {
            HorizontalDivider(color = colors.outlineVariant)
            val row = entry.details
            val category = data.categories[row.categoryId]
            val date = row.transactionAt.toLocalDateTime(data.zone).date
            val transfer = entry.ledgerType == TransactionType.TRANSFER
            val label = if (transfer) "Transfer" else category?.name?.categoryDisplayName() ?: row.type.label()
            val account = data.accounts[row.accountId]
            val wallet = account?.details?.name.orEmpty()
            val destination = data.accounts[row.toAccountId]?.details?.name
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).workspaceRow(false).clickable { onEntry(entry) },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SingleLineText(date.shortLabel(), Modifier.weight(0.16f), style = type.labelSm.tabularNumerals())
                Row(Modifier.weight(0.36f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (transfer) PastelIconBubble(Res.drawable.ph_arrows_left_right, PresetColor.SAPPHIRE, size = 24.dp)
                    else PastelIconBubble(CategoryIcon.fromKey(category?.iconKey).resource, PresetColor.fromKey(category?.colorKey), size = 24.dp)
                    Column(Modifier.weight(1f)) {
                        SingleLineText(entry.displayNote()?.takeIf(String::isNotBlank) ?: label, style = type.labelMd)
                        SingleLineText(label, style = type.labelSm, color = colors.onSurfaceVariant)
                    }
                }
                Row(Modifier.weight(0.20f), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    account?.let {
                        Box(Modifier.size(6.dp).background(it.details.walletAccentColor(colors.isDark), CircleShape))
                    }
                    SingleLineText(if (destination == null) wallet else "$wallet → $destination",
                        Modifier.weight(1f), style = type.labelSm, color = colors.onSurfaceVariant)
                }
                val amount = if (row.type == TransactionType.EXPENSE) -row.amount else row.amount
                val tint = when {
                    transfer -> colors.onTransferContainer
                    amount < 0L -> colors.onErrorContainer
                    else -> colors.onSuccessContainer
                }
                PrivacyAmountText(amount, masked, Modifier.weight(0.28f), style = type.labelMd, color = tint,
                    showPlus = !transfer, textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
private fun UpcomingPanel(
    data: FinanceScreenData, masked: Boolean, onUpcoming: (DashboardUpcoming) -> Unit, actions: HomeWorkspaceActions,
) = FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val items = data.dashboard.workspaceUpcoming
    val recurring = data.openRecurring.associateBy { it.occurrence.id }
    var expanded by rememberSaveable { mutableStateOf(false) }
    SingleLineText("Upcoming & Projected", style = type.titleMd)
    SingleLineText("Next 30 days and overdue", style = type.labelSm, color = colors.onSurfaceVariant)
    if (items.isEmpty()) SingleLineText("Nothing due in this window", style = type.bodySm, color = colors.onSurfaceVariant)
    val visibleCount = 5
    (if (expanded) items else items.take(visibleCount)).forEach { item -> key(item.kind, item.id) {
        HorizontalDivider(color = colors.outlineVariant)
        val occurrence = recurring[item.id].takeIf { item.kind == UpcomingKind.RECURRING }
        val buttons: @Composable RowScope.() -> Unit = {
            if (occurrence != null) {
                WorkspaceLink("Confirm", { actions.confirm(occurrence) }, enabled = !actions.busy)
                if (occurrence.series.installment == null) WorkspaceLink("Skip", { actions.skip(occurrence) }, enabled = !actions.busy)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val info: @Composable (Modifier) -> Unit = { modifier ->
                UpcomingInfo(item, occurrence, data, masked, modifier) { onUpcoming(item) }
            }
            if (occurrence == null || maxWidth >= 332.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    info(Modifier.weight(1f))
                    buttons()
                }
            } else {
                Column {
                    info(Modifier.fillMaxWidth())
                    Row(Modifier.padding(start = 44.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
                }
            }
        }
    } }
    if (items.size > visibleCount) WorkspaceLink(if (expanded) "Show fewer" else "Show all ${items.size}", { expanded = !expanded })
}

@Composable
private fun UpcomingInfo(
    item: DashboardUpcoming, occurrence: RecurringItem?, data: FinanceScreenData, masked: Boolean,
    modifier: Modifier, onUpcoming: () -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    Row(modifier.heightIn(min = 44.dp).workspaceRow(false).clickable(onClick = onUpcoming),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (occurrence != null) RecurringCategoryBubble(occurrence.series, data)
        else when (item.kind) {
            UpcomingKind.CREDIT -> PastelIconBubble(Res.drawable.ph_credit_card, PresetColor.CRIMSON, size = 32.dp)
            UpcomingKind.DEPOSIT -> PastelIconBubble(Res.drawable.ph_piggy_bank, PresetColor.EMERALD, size = 32.dp)
            else -> PastelIconBubble(Res.drawable.ph_hand_coins, PresetColor.TEAL, size = 32.dp)
        }
        Column(Modifier.weight(1f)) {
            SingleLineText(item.title, style = type.labelMd)
            val date = item.date.shortLabel()
            val days = data.today.daysUntil(item.date)
            val status = occurrence?.occurrence?.status?.label ?: when {
                days < 0 -> "Overdue"
                days == 0 -> "Due today"
                else -> date
            }
            val tint = when {
                days < 0 -> colors.onErrorContainer
                days == 0 -> colors.onWarningContainer
                else -> colors.onSurfaceVariant
            }
            SingleLineText(if (status == date) date else "$status · $date",
                style = type.labelSm.tabularNumerals(), color = tint)
        }
        PrivacyAmountText(item.amount, masked, Modifier.weight(0.65f), style = type.labelMd, textAlign = TextAlign.End)
    }
}

@Composable
internal fun WorkspacePanelHeader(title: String, action: String, onAction: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val typography = LocalAppTypography.current
        if (maxWidth < 360.dp) {
            Column {
                SingleLineText(title, style = typography.titleMd)
                WorkspaceLink(action, onAction)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleLineText(title, Modifier.weight(1f), style = typography.titleMd)
                WorkspaceLink(action, onAction)
            }
        }
    }
}
