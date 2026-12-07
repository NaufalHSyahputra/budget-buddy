package app.financialgps.ui.wallets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.financialgps.data.matchesKeyword
import app.financialgps.domain.Account
import app.financialgps.domain.CreditCardDueAlert
import app.financialgps.domain.LedgerEntry
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.*
import app.financialgps.ui.debts.DebtPosition
import app.financialgps.ui.navigation.*
import app.financialgps.ui.theme.*
import app.financialgps.ui.transactions.GroupedLedger

internal fun orderedWallets(accounts: List<Account>, creditOnly: Boolean): List<Account> {
    val sections = if (creditOnly) listOf(WalletSection.CREDIT) else WalletSection.entries
    return sections.flatMap { section -> accounts.filter { it.details.group.listSection == section } }
}

@Composable
internal fun ColumnScope.WalletWorkspace(
    data: FinanceScreenData,
    initialWalletId: Long?,
    creditOnly: Boolean,
    masked: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOrder: (List<Long>) -> Unit,
    onDebts: () -> Unit,
    onEdit: (Long) -> Unit,
    onTransfer: (Account) -> Unit,
    onPay: (Account, Long) -> Unit,
    onAdjust: (Account) -> Unit,
    onEntry: (LedgerEntry) -> Unit,
) {
    val accounts = data.snapshot.accounts
    val ordered = remember(accounts, creditOnly) { orderedWallets(accounts, creditOnly) }
    val ids = remember(ordered) { ordered.map(Account::id) }
    var requested by rememberSaveable(initialWalletId, creditOnly) { mutableStateOf(initialWalletId) }
    val selected = workspaceSelectionId(ids, requested)
    val wallet = data.accounts[selected]
    val searchFocus = remember { FocusRequester() }
    WorkspaceKeyboardActions { action ->
        when (action) {
            KeyboardAction.NEXT_ROW, KeyboardAction.PREVIOUS_ROW -> if (selected == null) false else {
                requested = workspaceSelectionId(ids, selected, if (action == KeyboardAction.NEXT_ROW) 1 else -1)
                true
            }
            KeyboardAction.NEW_TRANSACTION -> {
                onAdd()
                true
            }
            KeyboardAction.EDIT -> if (selected == null) false else {
                onEdit(selected)
                true
            }
            KeyboardAction.FOCUS_SEARCH -> wallet != null && searchFocus.requestFocus()
            else -> false
        }
    }

    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    val denseCards = LocalAppWindowSizeClass.current == AppWindowSizeClass.Medium
    val dueByWallet = data.due.filter { it.daysUntilDue <= 7 }.associateBy(CreditCardDueAlert::accountId)
    ScreenHeader(if (creditOnly) "Credit & PayLater" else "Wallets", onBack)
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(0.38f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 4.dp) {
                if (!creditOnly) {
                    SingleLineText("Available balance", style = type.labelMd, color = colors.onSurfaceVariant)
                    PrivacyAmountText(data.liquidBalance, masked, Modifier.fillMaxWidth(), style = type.headlineMd, hero = true)
                }
                WorkspaceLink("Add Wallet", onAdd, "N", Res.drawable.ph_plus, enabled = !busy)
            }
            if (!creditOnly && !masked && data.snapshot.debts.any { it.isOpen }) {
                DebtPosition(data.snapshot.debts, onDebts)
            }
            ordered.groupBy { it.details.group.listSection }.forEach { (section, group) ->
                if (!creditOnly) SingleLineText(section.label, style = type.labelLg)
                ReorderableRows(group, Account::id, { it.details.name }, enabled = !busy,
                    onMove = { from, to -> onOrder(walletOrderAfterMove(accounts, from, to)) }) { account, modifier, handle, lifted ->
                    WalletListRow(account, dueByWallet[account.id], { requested = account.id },
                        modifier.workspaceRow(account.id == selected, card = true), handle, lifted,
                        selected = account.id == selected, dense = denseCards, masked = masked)
                }
            }
        }
        VerticalDivider(color = colors.outlineVariant)
        if (wallet == null) {
            Box(Modifier.weight(0.62f).fillMaxHeight().padding(12.dp), contentAlignment = Alignment.TopStart) {
                SingleLineText("Add a wallet to see its balance and history", style = type.bodyMd, color = colors.onSurfaceVariant)
            }
        } else key(wallet.id) {
            Column(Modifier.weight(0.62f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText("Wallet Details", Modifier.weight(1f), style = type.titleMd)
                    WorkspaceLink("Edit wallet", { onEdit(wallet.id) }, "E", enabled = !busy)
                }
                WalletSummary(data, wallet, onTransfer, onPay, onAdjust, masked)
                WalletActivity(data, wallet, masked, searchFocus, onEntry)
            }
        }
    }
}

private const val WalletHistoryPageSize = 20

@Composable
private fun WalletActivity(
    data: FinanceScreenData, wallet: Account, masked: Boolean, searchFocus: FocusRequester, onEntry: (LedgerEntry) -> Unit,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    var query by rememberSaveable { mutableStateOf("") }
    var visibleCount by rememberSaveable(query) { mutableIntStateOf(WalletHistoryPageSize) }
    val all = remember(data, wallet.id, query) {
        data.walletLedger(wallet.id).filter { entry ->
            entry.matchesKeyword(query.trim(), { data.accounts[it]?.details?.name }, { data.categories[it]?.name })
        }
    }
    SingleLineText("Transactions in ${wallet.details.name}", style = typography.titleMd)
    WalletTextField(query, { query = it }, "Search wallet history", Modifier.fillMaxWidth().focusRequester(searchFocus),
        "Search wallet history", enabled = true)
    if (all.isEmpty() && query.isNotBlank()) {
        SingleLineText("No matching transactions", style = typography.bodySm, color = colors.onSurfaceVariant)
    } else {
        GroupedLedger(all.take(visibleCount), data, onEntry, walletId = wallet.id, masked = masked)
        if (visibleCount < all.size) {
            WorkspaceLink("Show more transactions", { visibleCount += WalletHistoryPageSize })
        }
    }
}
