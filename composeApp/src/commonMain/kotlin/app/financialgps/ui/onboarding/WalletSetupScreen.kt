package app.financialgps.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.ui.components.RupiahGrouping
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.readableTint
import app.financialgps.ui.wallets.walletAccentColor
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.wallets.WalletIcon

@Composable
internal fun WalletSetupScreen(
    selected: List<SetupWallet>,
    existingNames: List<String>,
    error: String?,
    onToggle: (SetupWallet) -> Unit,
    onRemove: (SetupWallet) -> Unit,
    onBalanceChange: (SetupWallet, String) -> Unit,
    onAdd: (String) -> Boolean,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val focus = LocalFocusManager.current
    var custom by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    SetupPage(2, "Continue", { focus.clearFocus(); onContinue() }, onBack,
        enabled = selected.isNotEmpty(), error = error) {
        SetupHeading("Which wallets do you use?", "Pick your accounts now—you can edit or add more anytime.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            walletShortcuts.forEach { wallet ->
                val checked = selected.any { it.shortcut && it.details.name == wallet.details.name }
                val available = existingNames.none { it.equals(wallet.details.name, true) } &&
                    selected.none { !it.shortcut && it.details.name.equals(wallet.details.name, true) }
                val fill = if (checked) colors.primaryContainer else colors.surfaceContainer
                val ink = if (checked) colors.onPrimaryContainer else colors.onSurface
                val brand = wallet.details.walletAccentColor(colors.isDark)
                Row(
                    Modifier.heightIn(min = AppSpacing.minimumTouchTarget).clip(AppShapes.md)
                        .background(fill)
                        .toggleable(checked, enabled = available, role = Role.Checkbox) { onToggle(wallet) }
                        .padding(horizontal = AppSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs), verticalAlignment = Alignment.CenterVertically,
                ) {
                    FinanceIcon(WalletIcon.fromKey(wallet.details.iconKey).resource, 16.dp, readableTint(brand, fill, ink))
                    SingleLineText(wallet.details.name, style = typography.labelMd, color = ink)
                }
            }
            Row(
                Modifier.heightIn(min = AppSpacing.minimumTouchTarget).clip(AppShapes.md).background(colors.surfaceContainerLow)
                    .clickable(role = Role.Button) { custom = !custom }.padding(horizontal = AppSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs), verticalAlignment = Alignment.CenterVertically,
            ) {
                FinanceIcon(Res.drawable.ph_plus, 16.dp, colors.primary)
                SingleLineText("Custom Wallet", style = typography.labelMd)
            }
        }
        if (custom) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                FieldLabel("Wallet name")
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WalletTextField(name, { name = it }, "Wallet name", Modifier.weight(1f), "e.g., Savings, Credit Card",
                        enabled = true, clearable = true)
                    SecondaryAction("Add", {
                        if (onAdd(name)) {
                            focus.clearFocus()
                            name = ""
                            custom = false
                        }
                    }, enabled = name.isNotBlank())
                }
            }
        }
        if (selected.isNotEmpty()) {
            FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.sm) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SingleLineText("Selected wallets", Modifier.weight(1f), style = typography.labelLg)
                    FieldLabel("Starting balance")
                }
                selected.forEachIndexed { index, wallet ->
                    if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                    key(wallet.details.name) {
                        Row(
                            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PastelIconBubble(
                                WalletIcon.fromKey(wallet.details.iconKey).resource,
                                wallet.details.walletAccentColor(colors.isDark),
                            )
                            SingleLineText(wallet.details.name, Modifier.weight(1f), style = typography.labelLg)
                            StartingBalance(wallet) { onBalanceChange(wallet, it) }
                            if (selected.size > 1) IconButton(onClick = { onRemove(wallet) }) {
                                FinanceIcon(Res.drawable.ph_x, 16.dp, colors.onSurfaceVariant, "Remove ${wallet.details.name}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartingBalance(wallet: SetupWallet, onChange: (String) -> Unit) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val style = typography.labelLg.tabularNumerals()
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = wallet.balance,
        onValueChange = onChange,
        modifier = Modifier.width(116.dp).onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = "Starting balance for ${wallet.details.name}" },
        singleLine = true,
        textStyle = style.copy(color = colors.onSurface),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        cursorBrush = SolidColor(colors.primary),
        visualTransformation = RupiahGrouping,
        decorationBox = { input ->
            val focusRing = if (focused) Modifier.border(1.dp, colors.brandAccent, AppShapes.md) else Modifier
            Box(
                Modifier.fillMaxWidth().heightIn(min = AppSpacing.minimumTouchTarget)
                    .background(colors.surfaceContainerLow, AppShapes.md).then(focusRing).padding(horizontal = AppSpacing.md),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    Modifier.fillMaxWidth().alpha(if (focused) 1f else 0f),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SingleLineText("Rp", Modifier.clearAndSetSemantics {}, style = style, color = colors.onSurfaceVariant)
                    Box(Modifier.weight(1f)) { input() }
                }
                if (!focused) SingleLineText(
                    wallet.startingBalance.formatIdr(),
                    Modifier.fillMaxWidth().clearAndSetSemantics {},
                    style = style,
                )
            }
        },
    )
}
