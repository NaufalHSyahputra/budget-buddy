package app.financialgps.ui.transactions

import app.financialgps.ui.navigation.workspaceRow

import androidx.compose.ui.text.style.TextAlign
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.displayNote
import app.financialgps.domain.Cashflow
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.DebtEntryRole
import app.financialgps.domain.formatIdr
import app.financialgps.ui.components.FinanceBadge
import app.financialgps.domain.TransactionType
import app.financialgps.domain.addIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrows_left_right
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.CategoryBubble
import app.financialgps.ui.components.clockLabel
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun LedgerRows(
    rows: List<LedgerEntry>,
    data: FinanceScreenData,
    onEntry: (LedgerEntry) -> Unit,
    masked: Boolean = false,
    walletId: Long? = null,
    showDate: Boolean = false,
    onMarkReviewed: ((Long) -> Unit)? = null,
    reviewPending: Boolean = false,
    keyboardSelection: Long? = null,
) {
    val colors = LocalAppColors.current
    FinanceCard(Modifier.fillMaxWidth(), padding = 0.dp, spacing = 0.dp) {
        rows.forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider(color = colors.outlineVariant)
            LedgerRow(entry, data, onEntry = { onEntry(entry) }, masked, walletId, showDate, selected = entry.id == keyboardSelection)
            if (onMarkReviewed != null) {
                TextButton(
                    onClick = { onMarkReviewed(entry.id) },
                    modifier = Modifier.align(Alignment.End).heightIn(min = 44.dp).padding(horizontal = AppSpacing.sm),
                    enabled = !reviewPending,
                ) {
                    SingleLineText("Keep category", style = LocalAppTypography.current.labelMd)
                }
            }
        }
    }
}

@Composable
internal fun GroupedLedger(
    rows: List<LedgerEntry>,
    data: FinanceScreenData,
    onEntry: (LedgerEntry) -> Unit,
    walletId: Long? = null,
    masked: Boolean = false,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    if (rows.isEmpty()) {
        Text("No transactions yet.", style = typography.bodyMd, color = colors.onSurfaceVariant)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        rows.groupBy { it.details.transactionAt.toLocalDateTime(data.zone).date }.forEach { (date, entries) ->
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                LedgerDateHeader(date, data, data.ledgerCashflow(entries, walletId).net, masked = masked)
                LedgerRows(entries, data, onEntry, walletId = walletId, masked = masked)
            }
        }
    }
}

internal fun FinanceScreenData.ledgerCashflow(entries: List<LedgerEntry>, walletId: Long?): Cashflow {
    var inflow = 0L
    var outflow = 0L
    for (entry in entries) {
        if (!countsInCashflow(entry)) continue
        val details = entry.details
        val effect = when {
            walletId != null -> entry.effectOn(walletId)
            details.type == TransactionType.INCOME -> details.amount
            details.type == TransactionType.EXPENSE -> -details.amount
            else -> 0L
        }
        if (effect > 0L) inflow = addIdr(inflow, effect)
        if (effect < 0L) outflow = addIdr(outflow, -effect)
    }
    return Cashflow(inflow, outflow)
}

@Composable
internal fun LedgerDateHeader(
    date: LocalDate, data: FinanceScreenData, net: Long, modifier: Modifier = Modifier, masked: Boolean = false,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val label = when (date) {
        data.today -> "Today · ${date.shortLabel()}"
        data.today.minus(1, DateTimeUnit.DAY) -> "Yesterday · ${date.shortLabel()}"
        else -> "${date.shortLabel()} ${date.year}"
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = AppSpacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SingleLineText(label, Modifier.weight(0.53f).padding(end = AppSpacing.md), style = typography.labelMd)
        PrivacyAmountText(
            net, masked = masked, Modifier.weight(0.47f), style = typography.labelMd, showPlus = true, textAlign = TextAlign.End,
            color = when {
                net > 0 -> colors.onSuccessContainer
                net < 0 -> colors.onErrorContainer
                else -> colors.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun LedgerRow(
    entry: LedgerEntry,
    data: FinanceScreenData,
    onEntry: () -> Unit,
    masked: Boolean,
    walletId: Long?,
    showDate: Boolean,
    selected: Boolean = false,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val row = entry.details
    val category = data.categories[row.categoryId]
    val isTransfer = entry.ledgerType == TransactionType.TRANSFER
    val note = row.title ?: entry.displayNote()
    val wallet = data.accounts[row.accountId]?.details?.name.orEmpty()
    val destination = data.accounts[row.toAccountId]?.details?.name.orEmpty()
    val fallback = if (isTransfer) "Transfer to $destination" else category?.name?.categoryDisplayName() ?: row.type.label()
    val local = row.transactionAt.toLocalDateTime(data.zone)
    val date = if (showDate) "${local.date.shortLabel()}, " else ""
    val context = when {
        entry.isAssetTransfer -> wallet
        isTransfer -> "$wallet → $destination"
        walletId != null -> category?.name?.categoryDisplayName().orEmpty()
        else -> listOfNotNull(category?.name?.categoryDisplayName()?.takeIf { !note.isNullOrBlank() }, wallet.takeIf { it.isNotBlank() })
            .joinToString(" · ")
    }
    val amount = when {
        walletId != null -> entry.effectOn(walletId)
        row.type == TransactionType.EXPENSE -> -row.amount
        else -> row.amount
    }
    val tint = when {
        isTransfer -> colors.onTransferContainer
        category?.isHidden == true -> colors.onSurfaceVariant
        row.type == TransactionType.INCOME -> colors.onSuccessContainer
        else -> colors.onErrorContainer
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).workspaceRow(selected).clickable(onClick = onEntry)
            .padding(horizontal = AppSpacing.md, vertical = AppSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isTransfer) PastelIconBubble(painterResource(Res.drawable.ph_arrows_left_right), PresetColor.SAPPHIRE, size = 40.dp)
        else CategoryBubble(category)
        Column(Modifier.weight(0.54f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SingleLineText(note?.takeIf { it.isNotBlank() } ?: fallback, style = typography.labelLg)
            SingleLineText(
                listOfNotNull(context.takeIf { it.isNotBlank() }, date + local.clockLabel()).joinToString(" · "),
                style = typography.bodySm,
                color = colors.onSurfaceVariant,
            )
            if (row.excludeFromBudget) FinanceBadge("Excluded from budget")
            if (row.adminFee > 0L) FinanceBadge("${if (masked) MaskedIdr else row.adminFee.formatIdr(showPlus = true)} fee")
            entry.debtRole?.let { role ->
                FinanceBadge(when (role) {
                    DebtEntryRole.INITIAL_LEND -> "Money lent"
                    DebtEntryRole.INITIAL_BORROW -> "Money borrowed"
                    DebtEntryRole.COLLECT_LEND, DebtEntryRole.REPAY_BORROW -> "Debt payment"
                    DebtEntryRole.WRITE_OFF_EXPENSE -> "Forgiven debt"
                })
            }
        }
        PrivacyAmountText(amount, masked, Modifier.weight(0.46f), color = tint,
            showPlus = !isTransfer || walletId != null || entry.isAssetTransfer, textAlign = TextAlign.End)
    }
}

internal fun TransactionType.label() = name.lowercase().replaceFirstChar(Char::uppercase)
