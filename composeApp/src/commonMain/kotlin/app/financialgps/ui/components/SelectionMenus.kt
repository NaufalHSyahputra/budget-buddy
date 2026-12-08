package app.financialgps.ui.components

import app.financialgps.domain.Account
import app.financialgps.resources.ph_wallet
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.wallets.WalletIcon
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import app.financialgps.ui.wallets.WalletCardIcon
import app.financialgps.ui.wallets.palette
import app.financialgps.ui.wallets.resolvedCardStyle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.resources.Res
import app.financialgps.resources.ph_caret_right
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals

@Composable
internal fun PickerRow(
    label: String,
    value: String?,
    options: List<Pair<Long, String>>,
    onSelect: (Long) -> Unit,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    optionIcon: (@Composable (Long) -> Unit)? = null,
) {
    ChoiceMenu(options, onSelect, enabled, optionIcon) { open ->
        SelectionRow(label, value, enabled && options.isNotEmpty(), leading = leading, onClick = open)
    }
}

@Composable
internal fun ChoiceMenu(
    options: List<Pair<Long, String>>,
    onSelect: (Long) -> Unit,
    enabled: Boolean = true,
    optionIcon: (@Composable (Long) -> Unit)? = null,
    trigger: @Composable (open: () -> Unit) -> Unit,
) {
    val typography = LocalAppTypography.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        trigger { if (enabled && options.isNotEmpty()) expanded = true }
        DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }, modifier = Modifier.widthIn(max = 264.dp)) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { SingleLineText(name, style = typography.labelLg) },
                    leadingIcon = optionIcon?.let { { it(id) } }, onClick = {
                    expanded = false
                    onSelect(id)
                })
            }
        }
    }
}

@Composable
internal fun SelectionRow(
    label: String,
    value: String?,
    enabled: Boolean,
    labelWeight: Float = 0.42f,
    isAmount: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(AppShapes.md)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = AppSpacing.xs, vertical = AppSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        leading?.invoke()
        SingleLineText(label, Modifier.weight(labelWeight).padding(end = AppSpacing.md),
            style = typography.labelMd, color = colors.onSurfaceVariant)
        val valueWidth = Modifier.weight(1f - labelWeight)
        if (isAmount && value != null) {
            FittedNumberText(value, valueWidth, style = typography.labelLg, textAlign = TextAlign.End)
        } else {
            SingleLineText(value ?: "Choose", valueWidth, style = typography.labelLg.tabularNumerals(), textAlign = TextAlign.End)
        }
        FinanceIcon(Res.drawable.ph_caret_right, 16.dp, colors.onSurfaceVariant)
    }
}

@Composable
internal fun WalletPickerRow(
    label: String,
    wallet: Account?,
    options: List<Account>,
    onSelect: (Long) -> Unit,
    enabled: Boolean,
) {
    val colors = LocalAppColors.current
    ChoiceMenu(options.map { it.id to it.details.name }, onSelect, enabled,
        optionIcon = { id -> WalletPickerBadge(options.firstOrNull { it.id == id }) }) { open ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = AppSpacing.minimumTouchTarget).clip(AppShapes.md)
                .clickable(enabled = enabled, role = Role.Button, onClick = open)
                .padding(horizontal = AppSpacing.xs, vertical = AppSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WalletPickerBadge(wallet)
            WalletPickerLabel(label, wallet, Modifier.weight(1f).padding(end = AppSpacing.md), showBalance = true)
            FinanceIcon(Res.drawable.ph_caret_right, 16.dp, colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun WalletPickerBadge(wallet: Account?) {
    val details = wallet?.details
    if (details == null) {
        PastelIconBubble(Res.drawable.ph_wallet, LocalAppColors.current.primary)
    } else {
        val dark = LocalAppColors.current.isDark
        val style = details.resolvedCardStyle
        val colors = remember(style, dark) { style.palette(dark) }
        Box(Modifier.size(40.dp).clip(AppShapes.standard).background(colors.brush()), contentAlignment = Alignment.Center) {
            WalletCardIcon(WalletIcon.fromKey(details.iconKey), colors, compact = true)
        }
    }
}

@Composable
internal fun WalletPickerLabel(label: String, wallet: Account?, modifier: Modifier = Modifier, showBalance: Boolean = false) {
    val typography = LocalAppTypography.current
    Column(modifier) {
        SingleLineText(label, style = typography.labelSm, color = LocalAppColors.current.onSurfaceVariant)
        SingleLineText(wallet?.details?.name ?: "Choose a wallet", style = if (showBalance) typography.titleMd else typography.labelMd)
        if (showBalance && wallet != null) {
            PrivacyAmountText(wallet.balance, masked = false, style = typography.bodySm,
                color = LocalAppColors.current.onSurfaceVariant)
        }
    }
}
