package app.financialgps.ui.wallets

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.AccountCashflowEngine
import app.financialgps.domain.isCashAccount
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun PayBillSheet(
    account: Account,
    suggested: Long,
    accounts: List<Account>,
    masked: Boolean,
    busy: Boolean,
    error: String?,
    onClose: () -> Unit,
    onPay: (Long, Long) -> Unit,
) {
    val sources = accounts.filter { it.details.group.isCashAccount }
    val owed = AccountCashflowEngine.creditUtilization(account).debt
    var from by remember(account.id) { mutableStateOf(sources.firstOrNull { !it.details.isExcluded }?.id ?: sources.firstOrNull()?.id) }
    var digits by remember(account.id) { mutableStateOf(suggested.coerceIn(0L, owed).takeIf { it > 0 }?.toString().orEmpty()) }
    val source = sources.firstOrNull { it.id == from }
    val amount = digits.toLongOrNull()
    val canSave = !busy && source != null && amount != null && amount in 1..owed
    val save = {
        if (canSave) onPay(checkNotNull(source).id, checkNotNull(amount))
    }
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val focus = remember { FocusRequester() }
    val wide = LocalAppWindowSizeClass.current.isWide
    AdaptiveSheetOrDialog(true, { if (!busy) onClose() }, "Pay Bill", bottomPadding = 16.dp,
        autofocusContent = wide, onPreviewKey = {
            if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                save()
                true
            } else false
        }) {
        ScreenHeader("Pay Bill", onClose)
        FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    SingleLineText("To credit account", style = typography.labelMd, color = colors.onSurfaceVariant)
                    SingleLineText(account.details.name, style = typography.titleMd)
                }
                PrivacyAmountText(owed, masked, style = typography.labelLg)
            }
            if (sources.isEmpty()) {
                Text("Add a cash, bank, or e-wallet account to pay this bill.", style = typography.bodySm)
            } else {
                WalletPickerRow("Pay from", source, sources, { from = it }, !busy)
                RupiahField("Payment amount", digits, { digits = it }, !busy, modifier = Modifier.focusRequester(focus))
                if (amount != null && amount > owed) SetupError("Enter an amount up to the unpaid balance.")
            }
        }
        error?.let { SetupError(it) }
        PrimaryButton("Save Transfer", save, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = canSave)
        if (wide && sources.isNotEmpty()) LaunchedEffect(Unit) { withFrameNanos { }; focus.requestFocus() }
    }
}
