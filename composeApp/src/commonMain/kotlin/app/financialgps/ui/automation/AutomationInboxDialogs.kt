package app.financialgps.ui.automation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.financialgps.automation.StagingDraft
import app.financialgps.automation.StatementRow
import app.financialgps.data.AutomationInboxState
import app.financialgps.data.AutomationIngestionEngine
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.Account
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.PickerRow
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.withContext

internal sealed interface AutomationInboxOverlay {
    data class Draft(val draft: StagingDraft) : AutomationInboxOverlay
    data class Statement(val rows: List<StatementRow>) : AutomationInboxOverlay
    data object Assistant : AutomationInboxOverlay
    data object Voice : AutomationInboxOverlay
    data object SmartPaste : AutomationInboxOverlay
}

@Composable
internal fun rememberAutomationInboxState(engine: AutomationIngestionEngine): State<AutomationInboxState?> =
    produceState<AutomationInboxState?>(null, engine) {
        withContext(storageDispatcher) { engine.prune() }
        engine.observe().collect { value = it }
    }

@Composable
internal fun AutomationInboxDialogs(
    overlay: AutomationInboxOverlay?,
    state: AutomationInboxState?,
    wallets: List<Account>,
    saving: Boolean,
    error: String?,
    voiceTranscript: String? = null,
    onClose: () -> Unit,
    onEditDraft: (StagingDraft) -> Unit,
    onImport: (Long, List<StatementRow>) -> Unit,
    onVoice: (String) -> Unit,
    onSmartPaste: (String) -> Unit,
) {
    when (overlay) {
        is AutomationInboxOverlay.Draft -> if (state != null) {
            EditIncompleteDraft(overlay.draft, state.directory, saving, onClose, onEditDraft)
        }
        is AutomationInboxOverlay.Statement -> StatementImportDialog(overlay.rows, wallets, saving, error, onClose, onImport)
        AutomationInboxOverlay.Voice -> if (state != null) VoiceInputOverlay(state, onClose, onVoice, voiceTranscript)
        AutomationInboxOverlay.SmartPaste -> SmartPasteSheet(onClose, onSmartPaste)
        AutomationInboxOverlay.Assistant, null -> Unit
    }
}

@Composable
private fun StatementImportDialog(
    rows: List<StatementRow>,
    wallets: List<Account>,
    saving: Boolean,
    error: String?,
    onClose: () -> Unit,
    onImport: (Long, List<StatementRow>) -> Unit,
) {
    var walletId by remember(rows) { mutableStateOf(wallets.singleOrNull()?.id) }
    val wallet = wallets.firstOrNull { it.id == walletId }
    AdaptiveSheetOrDialog(true, { if (!saving) onClose() }, paneLabel = "Import statement") {
        Text("Import statement", style = LocalAppTypography.current.titleMd)
        Text("Choose the wallet this statement belongs to. Imported rows go to the Automation Inbox.",
            style = LocalAppTypography.current.bodySm)
        PickerRow("Wallet", wallet?.details?.name, wallets.map { it.id to it.details.name }, { walletId = it }, !saving)
        error?.let { SetupError(it) }
        PrimaryButton(if (saving) "Importing…" else "Import to Inbox", {
            wallet?.let { onImport(it.id, rows) }
        }, Modifier.fillMaxWidth(), enabled = wallet != null && !saving)
    }
}
