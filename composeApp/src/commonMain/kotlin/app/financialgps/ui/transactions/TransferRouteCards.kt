package app.financialgps.ui.transactions

import app.financialgps.ui.components.WalletPickerRow
import app.financialgps.ui.components.WalletPickerBadge
import app.financialgps.ui.components.WalletPickerLabel
import app.financialgps.ui.components.FittedNumberText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrows_left_right
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.SelectionRow
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun TransferRouteCard(
    source: Account?,
    destination: Account?,
    wallets: List<Account>,
    onSource: (Long) -> Unit,
    onDestination: (Long) -> Unit,
    onSwap: () -> Unit,
    canSwap: Boolean,
    enabled: Boolean,
) {
    val colors = LocalAppColors.current
    val canPick = enabled && wallets.size > 1
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.xs, spacing = AppSpacing.xs) {
        Row(
            Modifier.fillMaxWidth().padding(end = AppSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
                WalletPickerRow("From Wallet", source, wallets, onSource, canPick)
                HorizontalDivider(color = colors.outlineVariant)
                WalletPickerRow("To Wallet", destination, wallets, onDestination, canPick)
            }
            Surface(
                onClick = onSwap,
                enabled = enabled && canSwap,
                modifier = Modifier.size(AppSpacing.minimumTouchTarget),
                shape = AppShapes.pill,
                color = colors.surfaceContainerLow,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    FinanceIcon(
                        Res.drawable.ph_arrows_left_right, 19.dp,
                        if (enabled && canSwap) colors.onTransferContainer else colors.onSurfaceVariant.copy(alpha = 0.5f),
                        "Swap Wallets",
                    )
                }
            }
        }
        if (wallets.size < 2) {
            Text(
                "Add another wallet to make a transfer.",
                Modifier.padding(horizontal = AppSpacing.sm),
                style = LocalAppTypography.current.bodySm,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun TransferSummaryCard(
    source: Account?,
    destination: Account?,
    amount: Long?,
    timestamp: String,
    enabled: Boolean,
    onDateTime: () -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.sm, spacing = AppSpacing.xs) {
        Row(
            Modifier.fillMaxWidth().padding(AppSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WalletPickerBadge(source)
            WalletPickerLabel("From Wallet", source, Modifier.weight(1f).padding(end = AppSpacing.md))
            Text("→", style = typography.titleMd, color = colors.onTransferContainer)
            WalletPickerBadge(destination)
            WalletPickerLabel("To Wallet", destination, Modifier.weight(1f).padding(end = AppSpacing.md))
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = AppSpacing.xs, vertical = AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FieldLabel("Amount")
            FittedNumberText(amount?.formatIdr() ?: "—", Modifier.weight(1f), style = typography.titleMd, textAlign = TextAlign.End)
        }
        HorizontalDivider(color = colors.outlineVariant)
        SelectionRow("Date & Time", timestamp, enabled, onClick = onDateTime)
    }
}

