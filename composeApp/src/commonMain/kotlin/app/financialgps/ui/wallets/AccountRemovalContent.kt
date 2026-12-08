package app.financialgps.ui.wallets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.financialgps.data.AccountRemoval
import app.financialgps.domain.Account
import app.financialgps.ui.components.DestructiveButton
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun ColumnScope.AccountRemovalContent(
    account: Account,
    activeAccounts: List<Account>,
    busy: Boolean,
    error: String?,
    checkLinks: suspend () -> Boolean,
    onBack: () -> Unit,
    onConfirm: (AccountRemoval, Long?) -> Unit,
) {
    val linked by produceState<Result<Boolean>?>(null, account.id) {
        value = runCatching { checkLinks() }
    }
    val hasLinks = linked?.getOrNull()
    var resolution by remember { mutableStateOf<AccountRemoval?>(null) }
    var target by remember { mutableStateOf<Long?>(null) }
    val choices = activeAccounts.filter { it.id != account.id }
    val name = account.details.name
    val type = LocalAppTypography.current
    val heading = if (hasLinks == true && resolution == null) "Manage Account Removal" else "Delete Account"
    ScreenHeader(heading, { if (!busy) if (resolution == null) onBack() else resolution = null })
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        when {
            linked == null -> Text("Checking linked records…")
            hasLinks == null -> SetupError("Couldn't check linked records.")
            !hasLinks -> {
                Text("Delete '$name'? This account has no transactions.", style = type.bodyMd)
                DestructiveButton("Delete Account", { onConfirm(AccountRemoval.EMPTY, null) }, Modifier.fillMaxWidth(), enabled = !busy)
            }
            resolution == AccountRemoval.CASCADE -> {
                Text("Delete '$name' and its transactions, schedules, and linked savings? Transfers will keep their effect on other accounts.", style = type.bodyMd)
                DestructiveButton("Delete Forever", { onConfirm(AccountRemoval.CASCADE, null) }, Modifier.fillMaxWidth(), enabled = !busy)
            }
            resolution == AccountRemoval.MOVE -> {
                Text("Choose an account to receive the history and linked records from '$name'.", style = type.bodyMd)
                for (choice in choices) {
                    SecondaryAction(choice.details.name, { target = choice.id }, Modifier.fillMaxWidth(),
                        tonal = target == choice.id, enabled = !busy)
                }
                PrimaryButton("Move History & Delete", { onConfirm(AccountRemoval.MOVE, target) },
                    Modifier.fillMaxWidth(), enabled = choices.any { it.id == target } && !busy)
            }
            else -> {
                Text(name, style = type.titleMd)
                if (!account.isArchived) {
                    Text("Keep the history and hide this account from balances and pickers.", style = type.bodyMd)
                    PrimaryButton("Archive Account · Recommended", { onConfirm(AccountRemoval.ARCHIVE, null) },
                        Modifier.fillMaxWidth(), enabled = !busy)
                }
                SecondaryAction("Move History & Delete", { resolution = AccountRemoval.MOVE },
                    Modifier.fillMaxWidth(), enabled = choices.isNotEmpty() && !busy)
                if (choices.isEmpty()) Text("Add another account to move this history.", style = type.bodySm)
                DestructiveButton("Delete Account & All Transactions", { resolution = AccountRemoval.CASCADE },
                    Modifier.fillMaxWidth(), enabled = !busy)
            }
        }
        error?.let { SetupError(it) }
    }
}
