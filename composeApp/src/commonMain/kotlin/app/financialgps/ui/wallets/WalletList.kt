package app.financialgps.ui.wallets

import app.financialgps.ui.navigation.workspaceRow
import app.financialgps.ui.navigation.workspaceSelection

import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.CreditCardDueAlert
import app.financialgps.ui.debts.DebtPosition
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.ReorderableRows
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.StatusPill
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

@Composable
internal fun WalletsScreen(
    data: FinanceScreenData,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onWallet: (Long) -> Unit,
    onOrder: (List<Long>) -> Unit,
    savingOrder: Boolean,
    onDebts: () -> Unit = {},
    creditOnly: Boolean = false,
    onEdit: (Long) -> Unit = {},
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val accounts = data.snapshot.accounts
    val dueByWallet = data.due.filter { it.daysUntilDue <= 7 }.associateBy(CreditCardDueAlert::accountId)
    val excluded = accounts.count { it.details.isExcluded || it.details.group == AccountGroup.CREDIT_CARD }
    ScreenHeader(if (creditOnly) WalletSection.CREDIT.label else "Wallets", onBack) {
        SecondaryAction("Add", onAdd, icon = Res.drawable.ph_plus, tonal = true)
    }
    if (!creditOnly) {
        FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.xl, spacing = AppSpacing.xs, containerColor = colors.primaryContainer) {
            Text("Available balance", style = typography.labelMd, color = colors.onPrimaryContainer)
            PrivacyAmountText(data.liquidBalance, masked = false, modifier = Modifier.fillMaxWidth(), style = typography.displayLgMobile, color = colors.onPrimaryContainer, hero = true)
            Text("${accounts.size - excluded} included · $excluded excluded", style = typography.bodySm.tabularNumerals(), color = colors.onPrimaryContainer)
        }
        DebtPosition(data.snapshot.debts, onDebts)
    } else if (accounts.none { it.details.group == AccountGroup.CREDIT_CARD }) {
        FinanceCard(Modifier.fillMaxWidth()) {
            Text("No credit or PayLater accounts yet.", style = typography.bodyMd)
        }
    }

    val sections = if (creditOnly) listOf(WalletSection.CREDIT) else WalletSection.entries
    val selection = workspaceSelection(sections.flatMap { section ->
        accounts.filter { it.details.group.listSection == section }.map(Account::id)
    }, onEdit)
    sections.forEach { section ->
        val group = accounts.filter { it.details.group.listSection == section }
        if (group.isNotEmpty()) {
            if (!creditOnly) SingleLineText(section.label, Modifier.padding(start = AppSpacing.xs), style = typography.titleMd)
            ReorderableRows(
                group, Account::id, { it.details.name }, !savingOrder,
                onMove = { from, to -> onOrder(walletOrderAfterMove(accounts, from, to)) },
            ) { account, modifier, handle, lifted ->
                WalletListRow(account, dueByWallet[account.id], { onWallet(account.id) }, modifier.workspaceRow(account.id == selection, card = true), handle, lifted)
            }
        }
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
    TactileWalletCard(details.name, WalletIcon.fromKey(details.iconKey), details.resolvedCardStyle, account.balance,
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
