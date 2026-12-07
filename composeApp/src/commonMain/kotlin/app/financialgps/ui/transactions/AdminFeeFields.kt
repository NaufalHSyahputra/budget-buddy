package app.financialgps.ui.transactions

import androidx.compose.foundation.layout.FlowRow
import app.financialgps.ui.components.ChoiceChip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.financialgps.domain.formatIdr
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.LocalInsideFinanceCard
import app.financialgps.ui.components.RupiahField
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals

private val feePresets = listOf(0L, 1_000L, 2_500L, 6_500L)

internal fun feeAmount(digits: String, principal: Long?): Long? {
    val fee = if (digits.isBlank()) 0L else digits.toLongOrNull() ?: return null
    return fee.takeIf { fee >= 0L && fee <= Long.MAX_VALUE - (principal ?: 0L) }
}

@Composable
internal fun AdminFeeFields(digits: String, onChange: (String) -> Unit, principal: Long?, wallet: String?, enabled: Boolean) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val fee = feeAmount(digits, principal)
    val padding = if (LocalInsideFinanceCard.current) 0.dp else AppSpacing.sm
    FinanceCard(Modifier.fillMaxWidth(), padding = padding, spacing = AppSpacing.xs) {
        RupiahField("Transfer Fee", digits, onChange, enabled)
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        ) {
            for (preset in feePresets) {
                ChoiceChip(preset.formatIdr(), fee == preset, enabled) { onChange(preset.toString()) }
            }
        }
        if (fee == null) {
            Text("Enter a smaller Transfer Fee.", color = colors.onErrorContainer, style = typography.bodySm)
        } else if (fee > 0L && wallet != null) {
            Text("Total deducted from $wallet: ${((principal ?: 0L) + fee).formatIdr()}", style = typography.bodySm.tabularNumerals(), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
