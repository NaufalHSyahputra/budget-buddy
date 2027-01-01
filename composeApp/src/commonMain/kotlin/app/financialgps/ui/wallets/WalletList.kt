package app.financialgps.ui.wallets

import app.financialgps.ui.components.MascotEmptyContext
import app.financialgps.ui.components.MascotEmptyState

import app.financialgps.ui.navigation.workspaceRow

import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.CreditCardDueAlert
import app.financialgps.domain.isCashAccount
import app.financialgps.domain.totalCashBalance
import app.financialgps.ui.debts.DebtPosition
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.ReorderableRows
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.StatusPill
import app.financialgps.ui.components.WorkspaceLink
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals

internal enum class WalletSection(val label: String) {
    CASH_BANK("Cash & Bank"), E_WALLETS("E-Wallets"), SAVINGS("Savings"), CREDIT("Credit & PayLater")
}

internal val AccountGroup.listSection: WalletSection
    get() = when (this) {
        AccountGroup.CASH, AccountGroup.BANK -> WalletSection.CASH_BANK
        AccountGroup.E_WALLET -> WalletSection.E_WALLETS
        AccountGroup.SAVINGS -> WalletSection.SAVINGS
        AccountGroup.CREDIT_CARD -> WalletSection.CREDIT
    }

internal fun walletOrderAfterMove(accounts: List<Account>, from: Long, to: Long): List<Long> {
    val section = accounts.first { it.id == from }.details.group.listSection
    val reordered = accounts.filter { it.details.group.listSection == section }.map(Account::id).toMutableList()
    val toIndex = reordered.indexOf(to)
    require(toIndex >= 0)
    reordered.removeAt(reordered.indexOf(from))
    reordered.add(toIndex, from)
    val ordered = reordered.iterator()
    return accounts.map { if (it.details.group.listSection == section) ordered.next() else it.id }
}

internal data class WalletActions(
    val edit: (Long) -> Unit,
    val transfer: (Account) -> Unit,
    val pay: (Account, Long) -> Unit,
    val adjust: (Account) -> Unit,
    val unarchive: (Long) -> Unit,
    val onCopyResult: (Boolean) -> Unit,
    val installment: (app.financialgps.domain.RecurringSeries) -> Unit = {},
    val onAddTransaction: (Long) -> Unit = {},
    val onFavorite: (Long, Boolean) -> Unit = { _, _ -> },
    val onSpendingEligibility: (Long, Boolean) -> Unit = { _, _ -> },
    val onDefaultWallet: (Long?) -> Unit = {},
    val onCardScan: ((Long?) -> Unit)? = null,
    val cardReviewStore: app.financialgps.data.FinanceStore? = null,

)

@Composable
internal fun WalletsScreen(
    data: FinanceScreenData,
    focusCredit: Boolean,
    focusWalletId: Long?,
    masked: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onAddCredit: () -> Unit,
    onWallet: (Long) -> Unit,
    onOrder: (List<Long>) -> Unit,
    onDebts: () -> Unit,
    actions: WalletActions,
) {
    ScreenHeader("Wallets", onBack) {
        SecondaryAction("Add Account", onAdd, Modifier.heightIn(min = 48.dp),
            icon = Res.drawable.ph_plus, tonal = true, enabled = !busy)
    }
    if (!focusCredit) actions.onCardScan?.let { scan ->
        SecondaryAction("Scan cards", { scan(null) }, enabled = !busy)
    }
    CashBalanceSummary(data.snapshot.accounts, masked)
    WalletAccountSections(data, focusWalletId, focusCredit, masked, busy, dense = false, onOrder,
        onAdd, onAddCredit, onWallet, onWallet, actions)
    if (!masked && data.snapshot.debts.any { it.isOpen }) DebtPosition(data.snapshot.debts, onDebts)
}

@Composable
internal fun CashBalanceSummary(accounts: List<Account>, masked: Boolean) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val cash = accounts.filter { it.details.group.isCashAccount }
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.xs) {
        SingleLineText("Total Cash Balance", style = typography.labelMd, color = colors.onSurfaceVariant)
        PrivacyAmountText(totalCashBalance(cash), masked, Modifier.fillMaxWidth(), style = typography.headlineMd, hero = true)
        Text("Available to spend after savings transfers", style = typography.bodySm, color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun WalletAccountSections(
    data: FinanceScreenData,
    selected: Long?,
    scrollToCredit: Boolean,
    masked: Boolean,
    busy: Boolean,
    dense: Boolean,
    onOrder: (List<Long>) -> Unit,
    onAddWallet: () -> Unit,
    onAddCredit: () -> Unit,
    onSelect: (Long) -> Unit,
    onDetails: (Long) -> Unit,
    actions: WalletActions,
) {
    val accounts = data.activeAccounts
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val creditHeading = remember { BringIntoViewRequester() }
    val hasCredit = accounts.any { it.details.group == AccountGroup.CREDIT_CARD }
    if (scrollToCredit) LaunchedEffect(selected, hasCredit) {
        withFrameNanos { }
        creditHeading.bringIntoView()
    }
    SingleLineText("Cash & Accounts", Modifier.padding(horizontal = 4.dp), style = typography.titleMd)
    if (accounts.isEmpty()) {
        MascotEmptyState(MascotEmptyContext.WALLETS, onAction = onAddWallet, enabled = !busy)
    } else if (accounts.none { it.details.group.isCashAccount }) {
        Text("Add a cash, bank, or e-wallet account", style = typography.bodySm, color = colors.onSurfaceVariant)
    }
    for (section in WalletSection.entries) {
        val group = accounts.filter { it.details.group.listSection == section }
        if (section == WalletSection.CREDIT) {
            SingleLineText(section.label, Modifier.fillMaxWidth().bringIntoViewRequester(creditHeading).padding(horizontal = 4.dp),
                style = typography.titleMd)
            if (!hasCredit) MascotEmptyState(MascotEmptyContext.CREDIT_AND_PAYLATER, onAction = onAddCredit, enabled = !busy)
        }
        if (section == WalletSection.SAVINGS && group.isNotEmpty()) {
            SingleLineText("Savings wallets", Modifier.padding(start = 4.dp), style = typography.labelMd, color = colors.onSurfaceVariant)
        }
        if (group.isEmpty()) continue
        ReorderableRows(group, Account::id, { it.details.name }, enabled = !busy,
            onMove = { from, to -> onOrder(walletOrderAfterMove(accounts, from, to)) }) { account, modifier, handle, lifted ->
            if (section == WalletSection.CREDIT) {
                Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CreditFacility(data, account, masked, account.id == selected, busy, Modifier.fillMaxWidth(),
                        onSelect = { onSelect(account.id) }, onEdit = { actions.edit(account.id) },
                        onDetails = { onDetails(account.id) }, onPay = { actions.pay(account, it) },
                        reorder = handle, onCopyResult = actions.onCopyResult)
                }
            } else {
                Column(modifier) {
                    WalletListRow(account, due = null, { onSelect(account.id) },
                        Modifier.workspaceRow(account.id == selected, card = true), handle, lifted,
                        selected = account.id == selected, dense = dense, masked = masked)
                    AccountIdentityRow(account, actions.onCopyResult)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val target = Modifier.heightIn(min = 48.dp)
                        WorkspaceLink("Details", { onDetails(account.id) }, modifier = target, enabled = !busy)
                        WorkspaceLink("Edit", { actions.edit(account.id) }, modifier = target, enabled = !busy)
                        WorkspaceLink("Adjust Balance", { actions.adjust(account) }, modifier = target, enabled = !busy)
                        WorkspaceLink("Transfer", { actions.transfer(account) }, modifier = target, enabled = !busy && accounts.size > 1)
                    }
                }
            }
        }
    }
    val archived = data.snapshot.accounts.filter(Account::isArchived)
    if (archived.isNotEmpty()) {
        ArchivedAccountSection(archived, busy, actions)
    }
}

@Composable
internal fun WalletListRow(
    account: Account,
    due: CreditCardDueAlert?,
    onClick: () -> Unit,
    modifier: Modifier,
    controls: Modifier,
    lifted: Boolean,
    selected: Boolean = false,
    dense: Boolean = false,
    masked: Boolean = false,
) {
    val colors = LocalAppColors.current
    val details = account.details
    TactileWalletCard(details.name, details.iconKey, details.resolvedCardStyle, account.balance,
        modifier = modifier, dragHandle = controls, lifted = lifted, selected = selected, dense = dense, masked = masked, onClick = onClick) {
        if (details.isExcluded || due != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                if (details.isExcluded) StatusPill("Excluded", colors.surfaceContainerHigh, colors.onSurface)
                due?.let { StatusPill(it.dueLabel(), colors.warningContainer, colors.onWarningContainer) }
            }
        }
    }
}

internal fun CreditCardDueAlert.dueLabel(): String = when {
    isOverdue -> "Overdue"
    daysUntilDue == 0 -> "Due today"
    daysUntilDue == 1 -> "Due in 1 day"
    else -> "Due in $daysUntilDue days"
}
