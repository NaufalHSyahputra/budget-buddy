package app.financialgps.ui.wallets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.AccountNumberNormalizer
import app.financialgps.resources.Res
import app.financialgps.resources.ph_eye
import app.financialgps.resources.ph_eye_slash
import app.financialgps.resources.ph_copy
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import org.jetbrains.compose.resources.painterResource

@Suppress("DEPRECATION")
@Composable
internal fun AccountIdentityRow(account: Account, onCopyResult: (Boolean) -> Unit) {
    val details = account.details
    val number = details.accountNumber?.takeIf(String::isNotBlank) ?: return
    var revealed by remember(account.id, number) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SingleLineText(if (revealed) number else AccountNumberNormalizer.masked(number), Modifier.fillMaxWidth(),
                    style = typography.labelMd.tabularNumerals(), color = colors.onSurface)
                details.accountHolderName?.let {
                    SingleLineText(it, Modifier.fillMaxWidth(), style = typography.labelSm, color = colors.onSurfaceVariant)
                }
            }
            IconButton(onClick = { revealed = !revealed }) {
                Icon(painterResource(if (revealed) Res.drawable.ph_eye_slash else Res.drawable.ph_eye),
                    if (revealed) "Hide account number" else "Show account number", tint = colors.onSurface)
            }
            IconButton(onClick = {
                val suffix = details.accountHolderName?.takeIf(String::isNotBlank)?.let { " a.n. $it" }.orEmpty()
                onCopyResult(runCatching {
                    clipboard.setText(AnnotatedString("${details.name} - $number$suffix"))
                }.isSuccess)
            }) {
                Icon(painterResource(Res.drawable.ph_copy), "Copy account details", tint = colors.onSurface)
            }
        }
    }
}

@Composable
internal fun ArchivedAccountSection(accounts: List<Account>, busy: Boolean, actions: WalletActions) {
    var expanded by remember { mutableStateOf(false) }
    val type = LocalAppTypography.current
    SecondaryAction("Archived Accounts (${accounts.size})", { expanded = !expanded },
        Modifier.fillMaxWidth().heightIn(min = 48.dp), tonal = expanded)
    if (expanded) FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.sm) {
        for (account in accounts) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                verticalAlignment = Alignment.CenterVertically) {
                SingleLineText(account.details.name, Modifier.weight(1f), style = type.labelLg)
                SecondaryAction("Manage", { actions.edit(account.id) }, enabled = !busy)
                SecondaryAction("Restore", { actions.unarchive(account.id) }, enabled = !busy)
            }
        }
    }
}
