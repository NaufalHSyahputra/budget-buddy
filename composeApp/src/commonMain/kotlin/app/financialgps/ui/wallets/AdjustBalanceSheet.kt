package app.financialgps.ui.wallets

import androidx.compose.foundation.layout.padding
import app.financialgps.ui.theme.AppShapes
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextAlign
import app.financialgps.ui.components.FittedNumberText
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.formatIdr
import app.financialgps.domain.subtractIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_receipt
import app.financialgps.ui.components.AppBottomSheet
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.RupiahField
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun AdjustBalanceSheet(
    account: Account,
    saving: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (Long) -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    var actual by remember(account.id) { mutableStateOf(account.balance.toString()) }
    val target = actual.toLongOrNull()
    val difference = target?.let { runCatching { subtractIdr(it, account.balance) }.getOrNull() }
    val canSave = difference != null && difference != 0L && difference != Long.MIN_VALUE
    AppBottomSheet(true, onDismissRequest = { if (!saving) onClose() }, paneLabel = "Adjust Balance") {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            SingleLineText("Adjust ${account.details.name} Balance", style = typography.headlineMd)
            Text(
                "Enter the current balance in this Wallet.",
                style = typography.bodyMd, color = colors.onSurfaceVariant,
            )
            FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText("Recorded Balance", Modifier.weight(0.52f).padding(end = AppSpacing.md), style = typography.labelMd)
                    PrivacyAmountText(account.balance, false, Modifier.weight(0.48f), textAlign = TextAlign.End)
                }
                HorizontalDivider(color = colors.outline)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText("Difference", Modifier.weight(0.52f).padding(end = AppSpacing.md), style = typography.labelMd)
                    val (background, foreground) = when {
                        difference == null || difference == 0L -> colors.surfaceContainerHigh to colors.onSurfaceVariant
                        difference > 0 -> colors.successContainer to colors.onSuccessContainer
                        else -> colors.errorContainer to colors.onErrorContainer
                    }
                    Surface(Modifier.weight(0.48f), shape = AppShapes.pill, color = background) {
                        FittedNumberText(difference?.formatIdr(showPlus = true) ?: "—",
                            Modifier.padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
                            style = typography.labelSm, color = foreground, textAlign = TextAlign.End)
                    }
                }
                HorizontalDivider(color = colors.outline)
                RupiahField("Actual balance", actual, { actual = it }, enabled = !saving, signed = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                FinanceIcon(Res.drawable.ph_receipt, 16.dp, colors.onSurfaceVariant)
                Text(
                    "This changes your Wallet balance. Your income and expenses stay the same.",
                    style = typography.bodySm, color = colors.onSurfaceVariant,
                )
            }
            val validation = if (target != null && (difference == null || difference == Long.MIN_VALUE)) {
                "Enter a smaller balance adjustment."
            } else null
            (validation ?: error)?.let { SetupError(it) }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            PrimaryButton(
                if (saving) "Saving…" else "Save Adjustment",
                { target?.let(onSave) },
                Modifier.fillMaxWidth(),
                enabled = canSave && !saving,
            )
            SecondaryAction("Cancel", onClose, Modifier.fillMaxWidth(), enabled = !saving)
        }
    }
}
