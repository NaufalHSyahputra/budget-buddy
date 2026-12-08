package app.financialgps.ui.debts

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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_hand_coins
import app.financialgps.resources.ph_plus
import app.financialgps.resources.ph_receipt
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.theme.*
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun ColumnScope.DebtWorkspace(
    data: FinanceScreenData, initialPerson: String?, masked: Boolean, busy: Boolean,
    onBack: () -> Unit, onAdd: () -> Unit, onRecord: (String) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    var searchText by remember(initialPerson) { mutableStateOf(initialPerson?.let { id ->
        data.snapshot.debts.firstOrNull { it.normalized == id }?.counterparty
    }.orEmpty()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var settled by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    val search = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val ledger = remember(data, settled, searchText) { splitDebtLedger(data.snapshot.debts, settled, searchText) }
    val rows = ledger.receivables + ledger.payables
    val debts = remember(data) { data.snapshot.debts.associateBy { it.id } }
    val selectedRecord = debts[selected]
    FinanceWorkspaceKeys(rows.map { it.id }, selected, { selected = it },
        onNew = onAdd, onSearch = { search.requestFocus() }, onEdit = { if (!busy) onRecord(it) },
        onEscape = {
            when {
                history -> { history = false; true }
                searchText.isNotEmpty() -> { searchText = ""; focus.clearFocus(); true }
                else -> false
            }
        })
    ScreenHeader("Borrow & Lend", onBack) { WorkspaceLink("New Loan", onAdd, "N", Res.drawable.ph_plus, enabled = !busy) }
    WalletTextField(searchText, { searchText = it }, "Search counterparties", Modifier.fillMaxWidth().focusRequester(search),
        "Search counterparties", true, trailing = { ShortcutKeycap("F") })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        ChoiceChip("Open", !settled, true) { settled = false }
        ChoiceChip("Settled", settled, true) { settled = true }
        WorkspaceLink(if (history) "Hide Settlement History" else "Settlement History", { history = !history })
    }
    if (!settled && !history && data.snapshot.debts.none { it.isOpen }) {
        MascotEmptyState(MascotEmptyContext.BORROW_AND_LEND, onAction = onAdd, enabled = !busy)
        return
    }
    Row(Modifier.weight(if (history) 0.65f else 1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DebtColumn("Owed to You", "Receivables", ledger.receivables, selected, masked, busy, !settled,
            { selected = it }, onRecord, Modifier.weight(1f))
        VerticalDivider(color = colors.outlineVariant)
        DebtColumn("You Owe", "Payables", ledger.payables, selected, masked, busy, !settled,
            { selected = it }, onRecord, Modifier.weight(1f))
    }
    if (history) {
        val visibleIds = if (selectedRecord == null) (if (searchText.isBlank()) debts.keys else rows.mapTo(mutableSetOf()) { it.id })
            else setOf(selectedRecord.id)
        val payments = data.snapshot.repayments.filter { it.debtId in visibleIds }.sortedByDescending { it.paidAt }
        FinanceCard(Modifier.weight(0.35f).fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SingleLineText(selectedRecord?.let { "${it.counterparty} · Settlement History" } ?: "Settlement History",
                    Modifier.weight(1f), style = type.titleMd)
                if (selectedRecord != null) WorkspaceLink("All Payments", { selected = null })
                if (selectedRecord?.isOpen == true) WorkspaceLink("Record Payment", { onRecord(selectedRecord.id) }, "E", enabled = !busy)
            }
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (payments.isEmpty()) Text("No payments recorded", style = type.bodySm, color = colors.onSurfaceVariant)
                for (payment in payments) {
                    val debt = debts[payment.debtId]
                    val wallet = data.accounts[payment.walletId]
                    HorizontalDivider(color = colors.outlineVariant)
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).workspaceRow(false).clickable { onRecord(payment.debtId) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SingleLineText(payment.paidAt.toLocalDateTime(data.zone).date.shortLabel(), Modifier.weight(0.18f),
                            style = type.labelSm.tabularNumerals())
                        Column(Modifier.weight(0.54f)) {
                            SingleLineText(debt?.counterparty.orEmpty(), style = type.labelLg)
                            SingleLineText(listOfNotNull(wallet?.details?.name, payment.note).joinToString(" · "),
                                style = type.labelSm, color = colors.onSurfaceVariant)
                        }
                        PrivacyAmountText(if (debt?.direction == DebtDirection.BORROW) -payment.amount else payment.amount,
                            masked, Modifier.weight(0.28f), style = type.labelMd, showPlus = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun DebtColumn(
    title: String, subtitle: String, rows: List<DebtRecord>, selected: String?, masked: Boolean, busy: Boolean, open: Boolean,
    onSelect: (String) -> Unit, onRecord: (String) -> Unit, modifier: Modifier,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val receivables = title == "Owed to You"
    Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 4.dp) {
            Text(title, style = type.titleMd)
            SingleLineText(subtitle, style = type.labelSm, color = colors.onSurfaceVariant)
            PrivacyAmountText(rows.fold(0L) { sum, row -> addIdr(sum, if (open) row.remaining else row.repaid) }, masked,
                Modifier.fillMaxWidth(), style = type.titleMd, color = if (receivables) colors.onSuccessContainer else colors.onWarningContainer)
        }
        if (rows.isEmpty()) Text("No matching records", style = type.bodySm, color = colors.onSurfaceVariant)
        for (record in rows) key(record.id) {
            FinanceCard(Modifier.fillMaxWidth().workspaceRow(record.id == selected, card = true).clickable { onSelect(record.id) },
                padding = 10.dp, spacing = 6.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PastelIconBubble(if (receivables) Res.drawable.ph_hand_coins else Res.drawable.ph_receipt,
                        if (receivables) PresetColor.TEAL else PresetColor.PEACH, size = 28.dp)
                    SingleLineText(record.counterparty, Modifier.weight(1f), style = type.labelLg)
                }
                PrivacyAmountText(if (open) record.remaining else record.repaid, masked, style = type.labelMd)
                if (open) record.dueDate?.let { SingleLineText("Due ${it.shortLabel()}", style = type.labelSm.tabularNumerals()) }
                record.note?.takeIf { it.isNotBlank() }?.let { SingleLineText(it, style = type.labelSm, color = colors.onSurfaceVariant) }
                WorkspaceLink(if (open) "Record Payment" else "View Details", { onRecord(record.id) },
                    "E".takeIf { record.id == selected }, enabled = !busy)
            }
        }
    }
}
