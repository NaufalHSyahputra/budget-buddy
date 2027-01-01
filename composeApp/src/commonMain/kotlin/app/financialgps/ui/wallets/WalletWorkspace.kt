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
    return sections.flatMap { section -> accounts.filter { !it.isArchived && it.details.group.listSection == section } }
}

@Composable
internal fun ColumnScope.WalletWorkspace(
    data: FinanceScreenData,
    initialWalletId: Long?,
    focusCredit: Boolean,
    masked: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onAddCredit: () -> Unit,
    onOrder: (List<Long>) -> Unit,
    onDebts: () -> Unit,
    actions: WalletActions,
    onEntry: (LedgerEntry) -> Unit,
) {
    val accounts = data.activeAccounts
    val ordered = remember(accounts) { orderedWallets(accounts, creditOnly = false) }
    val ids = remember(ordered) { ordered.map(Account::id) }
    var requested by rememberSaveable(initialWalletId, focusCredit) { mutableStateOf(initialWalletId ?: orderedWallets(accounts, creditOnly = true).firstOrNull()?.id?.takeIf { focusCredit }) }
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
                actions.edit(selected)
                true
            }
            KeyboardAction.FOCUS_SEARCH -> wallet != null && searchFocus.requestFocus()
            else -> false
        }
    }

    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    val denseCards = LocalAppWindowSizeClass.current == AppWindowSizeClass.Medium
    ScreenHeader("Wallets", onBack) {
        WorkspaceLink("Add Account", onAdd, "N", Res.drawable.ph_plus, modifier = Modifier.heightIn(min = 48.dp), enabled = !busy)
    }
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(0.38f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!focusCredit) actions.onCardScan?.let { scan ->
                SecondaryAction("Scan cards", { scan(null) }, enabled = !busy)
            }
            CashBalanceSummary(accounts, masked)
            WalletAccountSections(data, selected, focusCredit && orderedWallets(accounts, creditOnly = true).isEmpty(),
                masked, busy, denseCards, onOrder, onAdd, onAddCredit, { requested = it }, { requested = it }, actions)
            if (!masked && data.snapshot.debts.any { it.isOpen }) DebtPosition(data.snapshot.debts, onDebts)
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
                    WorkspaceLink("Edit wallet", { actions.edit(wallet.id) }, "E", enabled = !busy)
                }
                WalletSummary(data, wallet, actions.transfer, actions.pay, actions.adjust, masked, actions.installment)
                WalletPreferenceActions(data, wallet, actions, masked, busy)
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
