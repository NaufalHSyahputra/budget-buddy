package app.financialgps.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Cashflow
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrow_down_left
import app.financialgps.resources.ph_arrow_up_right
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun CashflowCard(flow: Cashflow, masked: Boolean = false, wallet: Boolean = false) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.sm) {
        if (wallet) Text("This Payday Cycle", style = typography.labelMd)
        val cells = if (wallet) listOf("Money in" to flow.income, "Money out" to -flow.expense)
            else listOf("Income" to flow.income, "Expense" to -flow.expense, "Net" to flow.net)
        fun amountColor(index: Int) = when (index) {
            0 -> colors.onSuccessContainer
            1 -> colors.onErrorContainer
            else -> colors.onSurface
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val needsWideAmounts = !wallet && !masked && maxWidth < 360.dp &&
                cells.any { (_, amount) -> amount.formatIdr().length > 18 }
            if (needsWideAmounts) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    cells.forEachIndexed { index, (title, amount) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SingleLineText(title, Modifier.weight(0.34f).padding(end = AppSpacing.md),
                                style = typography.labelSm, color = colors.onSurfaceVariant)
                            PrivacyAmountText(amount, false, Modifier.weight(0.66f), style = typography.labelMd,
                                color = amountColor(index), showPlus = index != 1, textAlign = TextAlign.End)
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    cells.forEachIndexed { index, (title, amount) ->
                        Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                                if (wallet) FinanceIcon(
                                    if (index == 0) Res.drawable.ph_arrow_down_left else Res.drawable.ph_arrow_up_right,
                                    16.dp, amountColor(index),
                                )
                                SingleLineText(title, style = typography.labelSm, color = colors.onSurfaceVariant)
                            }
                            PrivacyAmountText(amount, masked, style = typography.labelMd, color = amountColor(index), showPlus = index != 1)
                        }
                    }
                }
            }
        }
    }
}

