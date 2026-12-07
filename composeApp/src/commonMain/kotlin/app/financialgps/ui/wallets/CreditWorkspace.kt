package app.financialgps.ui.wallets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_credit_card
import app.financialgps.resources.ph_plus
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.budgets.percentLabel
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.theme.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

@Composable
internal fun ColumnScope.CreditWorkspace(
    data: FinanceScreenData, masked: Boolean, busy: Boolean, onBack: () -> Unit,
    onAdd: () -> Unit, onEdit: (Long) -> Unit, onDetails: (Long) -> Unit, onPay: (Long, Long) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Long?>(null) }
    val search = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val accounts = data.snapshot.accounts.filter { it.details.group == AccountGroup.CREDIT_CARD && it.details.name.contains(query.trim(), true) }
    FinanceWorkspaceKeys(accounts.map(Account::id), selected, { selected = it }, onNew = onAdd,
        onSearch = { search.requestFocus() }, onEdit = onEdit, onConfirm = onDetails,
        onEscape = { if (query.isEmpty()) false else { query = ""; focus.clearFocus(); true } })
    ScreenHeader("Credit & PayLater", onBack) {
        WorkspaceLink("Add Credit Account", onAdd, "N", Res.drawable.ph_plus, enabled = !busy)
    }
    WalletTextField(query, { query = it }, "Search credit accounts", Modifier.fillMaxWidth().focusRequester(search),
        "Search credit accounts", true, trailing = { ShortcutKeycap("F") })
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 4.dp) {
            SingleLineText("Total Owed", style = type.labelMd, color = colors.onSurfaceVariant)
            PrivacyAmountText(accounts.fold(0L) { sum, account -> addIdr(sum, AccountCashflowEngine.creditUtilization(account).debt) },
                masked, style = type.headlineMd)
        }
        if (accounts.isEmpty()) Text("No matching credit accounts", style = type.bodySm, color = colors.onSurfaceVariant)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 1000.dp && accounts.size >= 3) 3 else 2
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                accounts.chunked(columns).forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        line.forEach { account ->
                            CreditFacility(data, account, masked, selected == account.id, busy,
                                Modifier.weight(1f), onSelect = { selected = account.id },
                                onEdit = { onEdit(account.id) }, onDetails = { onDetails(account.id) }, onPay = { onPay(account.id, it) })
                        }
                        repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreditFacility(
    data: FinanceScreenData, account: Account, masked: Boolean, selected: Boolean, busy: Boolean, modifier: Modifier,
    onSelect: () -> Unit, onEdit: () -> Unit, onDetails: () -> Unit, onPay: (Long) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val utilization = AccountCashflowEngine.creditUtilization(account)
    val details = account.details
    val upcoming = remember(account, data) {
        AccountCashflowEngine.unpaidStatements(account, data.snapshot.ledger, data.today, data.zone, Int.MAX_VALUE)
    }
    val nextClosing = details.statementDay?.let { day ->
        val month = data.today.firstOfMonth()
        val current = month.clampDay(day)
        if (current > data.today) current else month.plus(1, DateTimeUnit.MONTH).clampDay(day)
    }
    val estimatedDue = nextClosing?.let { closing ->
        details.dueDay?.let { day ->
            val month = closing.firstOfMonth()
            val current = month.clampDay(day)
            if (current > closing) current else month.plus(1, DateTimeUnit.MONTH).clampDay(day)
        }
    }
    val unbilled = (utilization.debt - upcoming.fold(0L) { sum, bill -> addIdr(sum, bill.amountDue) }).coerceAtLeast(0L)
    val installments = data.openRecurring.filter { (series, occurrence) ->
        occurrence.date in DateRange(data.today, data.today.plusDays(30)) &&
            ((series.walletId == account.id && series.type != TransactionType.INCOME) ||
                (series.destinationId == account.id && series.type == TransactionType.TRANSFER))
    }.sortedBy { it.occurrence.date }
    FinanceCard(modifier.workspaceRow(selected, card = true).clickable(onClick = onSelect), padding = 12.dp, spacing = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PastelIconBubble(Res.drawable.ph_credit_card, PresetColor.fromKey(details.colorKey), size = 32.dp)
            Text(details.name, Modifier.weight(1f), style = type.titleMd, maxLines = 2)
        }
        PrivacyAmountText(utilization.debt, masked, Modifier.fillMaxWidth(), style = type.titleMd)
        utilization.creditLimit?.let { limit ->
            if (!masked) {
                val fraction = (utilization.debt.coerceAtMost(limit).toDouble() / limit).toFloat()
                val color = when {
                    utilization.debt > limit -> colors.error
                    fraction >= 0.8f -> colors.warning
                    else -> colors.primary
                }
                ProgressBar(fraction, color)
                SingleLineText("${percentLabel(utilization.debt, limit)} used · ${limit.formatIdr()} limit", style = type.labelSm.tabularNumerals())
            } else SingleLineText("Credit utilization hidden", style = type.labelSm, color = colors.onSurfaceVariant)
        }
        nextClosing?.let { SingleLineText("Next statement closes ${it.shortLabel()}", style = type.labelMd.tabularNumerals()) }
        estimatedDue?.let { SingleLineText("Next statement due ${it.shortLabel()}", style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant) }
        if (unbilled > 0L) {
            SingleLineText("Unbilled balance", style = type.labelSm, color = colors.onSurfaceVariant)
            PrivacyAmountText(unbilled, masked, style = type.labelMd)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (utilization.debt > 0L) WorkspaceLink("Pay Bill", { onPay(upcoming.minByOrNull { it.dueDate }?.amountDue ?: utilization.debt) }, enabled = !busy)
            WorkspaceLink("Details", onDetails, "Enter".takeIf { selected }, enabled = !busy)
            WorkspaceLink("Edit", onEdit, "E".takeIf { selected }, enabled = !busy)
        }
        if (upcoming.isNotEmpty()) {
            HorizontalDivider(color = colors.outlineVariant)
            Text("Statement Payments", style = type.labelLg)
            for (bill in upcoming.sortedBy { it.dueDate }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        SingleLineText("${if (bill.isOverdue) "Overdue" else "Due"} ${bill.dueDate.shortLabel()}", style = type.labelMd.tabularNumerals(),
                            color = if (bill.isOverdue) colors.onErrorContainer else colors.onSurface)
                        SingleLineText("Closed ${bill.statementDate.shortLabel()}", style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
                    }
                    PrivacyAmountText(bill.amountDue, masked, style = type.labelSm)
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Text("Upcoming Installments", style = type.labelLg)
        if (installments.isEmpty()) Text("No scheduled entries in the next 30 days", style = type.bodySm, color = colors.onSurfaceVariant)
        for ((series, occurrence) in installments) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    SingleLineText(series.title, style = type.labelMd)
                    val direction = if (series.destinationId == account.id) "Planned payment" else "Planned charge"
                    SingleLineText("$direction · ${occurrence.date.shortLabel()}", style = type.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
                }
                PrivacyAmountText(occurrence.expected, masked, style = type.labelSm)
            }
        }
    }
}
