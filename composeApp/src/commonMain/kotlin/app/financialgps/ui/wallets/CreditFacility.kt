package app.financialgps.ui.wallets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import app.financialgps.resources.ph_dots_six_vertical
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.budgets.percentLabel
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.theme.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

@Composable
internal fun CreditFacility(
    data: FinanceScreenData, account: Account, masked: Boolean, selected: Boolean, busy: Boolean, modifier: Modifier,
    onSelect: () -> Unit, onEdit: () -> Unit, onDetails: () -> Unit, onPay: (Long) -> Unit, reorder: Modifier,
    onCopyResult: (Boolean) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val utilization = AccountCashflowEngine.creditUtilization(account)
    val details = account.details
    val regular = data.regularCreditAccounts.getValue(account.id)
    val billBalance = AccountCashflowEngine.creditUtilization(regular).debt
    val upcoming = remember(account, data) {
        AccountCashflowEngine.unpaidStatements(regular, data.regularCreditLedger, data.today, data.zone, Int.MAX_VALUE)
    }
    val nextClosing = details.statementDay?.let { day ->
        val month = data.today.firstOfMonth()
        val current = month.clampDay(day)
        if (current >= data.today) current else month.plus(1, DateTimeUnit.MONTH).clampDay(day)
    }
    val estimatedDue = nextClosing?.let { closing ->
        details.dueDay?.let { day ->
            val month = closing.firstOfMonth()
            val current = month.clampDay(day)
            if (current > closing) current else month.plus(1, DateTimeUnit.MONTH).clampDay(day)
        }
    }
    val unbilled = (billBalance - upcoming.fold(0L) { sum, bill -> addIdr(sum, bill.amountDue) }).coerceAtLeast(0L)
    val installments = data.openRecurring.filter { (series, occurrence) ->
        occurrence.date in DateRange(data.today, data.today.plusDays(30)) &&
            ((series.walletId == account.id && series.type != TransactionType.INCOME) ||
                (series.destinationId == account.id && series.type == TransactionType.TRANSFER))
    }.sortedBy { it.occurrence.date }
    FinanceCard(modifier.workspaceRow(selected, card = true).clickable(onClick = onSelect), padding = 12.dp, spacing = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val icon = BudgetBuddyIcons.resolve(details.iconKey) ?: checkNotNull(BudgetBuddyIcons.resolve("credit_card"))
            PastelIconBubble(rememberVectorPainter(icon.vector), PresetColor.fromKey(details.colorKey), size = 32.dp)
            Text(details.name, Modifier.weight(1f), style = type.titleMd, maxLines = 2)
            Box(reorder, contentAlignment = Alignment.Center) {
                FinanceIcon(Res.drawable.ph_dots_six_vertical, 16.dp, colors.onSurfaceVariant)
            }
        }
        AccountIdentityRow(account, onCopyResult)
        SingleLineText("Used balance", style = type.labelMd, color = colors.onSurfaceVariant)
        PrivacyAmountText(utilization.debt, masked, Modifier.fillMaxWidth(), style = type.titleMd)
        utilization.creditLimit?.let { limit ->
            if (!masked) {
                val fraction = (utilization.debt.coerceAtMost(limit).toDouble() / limit).toFloat()
                val color = when {
                    fraction >= 0.90f -> colors.error
                    fraction >= 0.75f -> colors.warning
                    else -> colors.primary
                }
                ProgressBar(fraction, color)
                SingleLineText("${percentLabel(utilization.debt, limit)} used · ${limit.formatIdr()} limit", style = type.labelSm.tabularNumerals())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SingleLineText("Available credit", Modifier.weight(1f), style = type.labelMd, color = colors.onSurfaceVariant)
                PrivacyAmountText(checkNotNull(utilization.availableCredit), masked, style = type.labelMd)
            }
        }
        val nextBill = upcoming.minByOrNull { it.dueDate }
        val nextDue = nextBill?.dueDate ?: estimatedDue ?: details.dueDay?.let { ReminderEngine.nextDue(data.today, it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            nextClosing?.let { SingleLineText("Statement ${it.shortLabel()}", style = type.labelMd.tabularNumerals()) }
            nextDue?.let {
                val overdue = nextBill?.isOverdue == true
                StatusPill("${if (overdue) "Overdue" else "Due"} ${it.shortLabel()}",
                    if (overdue) colors.errorContainer else colors.surfaceContainerLow,
                    if (overdue) colors.onErrorContainer else colors.onSurface)
            }
        }
        if (unbilled > 0L && upcoming.isNotEmpty()) {
            SingleLineText("Unbilled balance", style = type.labelSm, color = colors.onSurfaceVariant)
            PrivacyAmountText(unbilled, masked, style = type.labelMd)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (billBalance > 0L) PrimaryButton("Pay Bill", { onPay(nextBill?.amountDue ?: billBalance) },
                Modifier.heightIn(min = 48.dp), enabled = !busy)
            WorkspaceLink("Details", onDetails, "Enter".takeIf { selected }, modifier = Modifier.heightIn(min = 48.dp), enabled = !busy)
            WorkspaceLink("Edit", onEdit, "E".takeIf { selected }, modifier = Modifier.heightIn(min = 48.dp), enabled = !busy)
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
        if (installments.isNotEmpty()) {
            HorizontalDivider(color = colors.outlineVariant)
            Text("Upcoming Installments", style = type.labelLg)
        }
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
