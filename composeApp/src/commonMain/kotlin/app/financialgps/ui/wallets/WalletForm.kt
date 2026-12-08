package app.financialgps.ui.wallets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import app.financialgps.data.OpeningWallet
import app.financialgps.data.AccountRemoval
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.CreditAccountType
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.AppBottomSheet
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.IconCollection
import app.financialgps.ui.components.IconPickerSheet
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.navigation.RegisterWorkspaceModal
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun ColumnScope.WalletForm(
    existing: Account?,
    occupiedNames: List<String>,
    activeAccounts: List<Account>,
    checkLinks: suspend () -> Boolean,
    saving: Boolean,
    saveError: String?,
    onClose: () -> Unit,
    onSave: (OpeningWallet) -> Unit,
    onDelete: (AccountRemoval, Long?) -> Unit,
    creditDefault: Boolean = false,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    var draft by remember(existing?.id, creditDefault) {
        val defaults = if (creditDefault) WalletDraft(
            group = AccountGroup.CREDIT_CARD, icon = WalletIcon.CREDIT_CARD, creditType = CreditAccountType.CREDIT_CARD,
        )
            else WalletDraft()
        mutableStateOf(existing?.let { WalletDraft.from(OpeningWallet(it.details)) } ?: defaults)
    }
    var validation by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var choosingIcon by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val wide = LocalAppWindowSizeClass.current.isWide
    val closePicker = { choosingIcon = false }
    val selectIcon: (String) -> Unit = {
        draft = draft.copy(chosenIconKey = it)
        closePicker()
    }
    if (wide && choosingIcon) {
        RegisterWorkspaceModal(closePicker)
        IconPickerSheet(draft.iconKey, IconCollection.ACCOUNTS, closePicker, selectIcon)
        return
    }
    if (confirmDelete && existing != null) {
        AccountRemovalContent(existing, activeAccounts, saving, saveError, checkLinks,
            { confirmDelete = false }, onDelete)
        return
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.fillMaxSize().semantics { if (choosingIcon) hideFromAccessibility() },
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            ScreenHeader(if (existing == null) "New Wallet" else "Edit Wallet") {
                HeaderButton(Res.drawable.ph_x, "Close", onClose)
            }
            WalletEditorPreview(draft, existing?.balance)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
            ) {
                WalletEditor(draft, update = {
                    draft = it
                    validation = null
                }, enabled = !saving, showOpening = existing == null, onChooseIcon = { choosingIcon = true })
                if (existing != null) {
                    TextButton(onClick = { confirmDelete = true }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                        Text("Delete Account", style = typography.labelLg, color = colors.onErrorContainer)
                    }
                }
            }
            (validation ?: saveError)?.let { SetupError(it) }
            PrimaryButton(
                if (saving) "Saving…" else "Save Wallet",
                onClick = {
                    val wallet = try {
                        draft.toWallet(occupiedNames)
                    } catch (problem: IllegalArgumentException) {
                        validation = problem.message
                        return@PrimaryButton
                    }
                    onSave(wallet)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !saving,
            )
        }
        if (!wide) {
            AppBottomSheet(choosingIcon, closePicker, paneLabel = "Choose Icon", inWindow = true) {
                IconPickerSheet(draft.iconKey, IconCollection.ACCOUNTS, closePicker, selectIcon)
            }
        }
    }
}
