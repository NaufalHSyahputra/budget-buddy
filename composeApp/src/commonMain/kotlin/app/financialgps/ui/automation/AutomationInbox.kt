package app.financialgps.ui.automation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.automation.*
import app.financialgps.data.AutomationInboxState
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.TransactionType
import app.financialgps.resources.*
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.KeyboardAction
import app.financialgps.ui.navigation.WorkspaceKeyboardActions
import app.financialgps.ui.navigation.workspaceRow
import app.financialgps.ui.navigation.workspaceSelectionId
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun AutomationBanner(count: Int, open: () -> Unit) {
    if (count == 0) return
    val colors = MaterialTheme.colorScheme
    Surface(open, modifier = Modifier.fillMaxWidth(), color = colors.surfaceContainerLow, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FinanceIcon(Res.drawable.ph_tray_arrow_down, 24.dp, colors.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SingleLineText("Review drafts", style = LocalAppTypography.current.titleMd)
                SingleLineText(if (count == 1) "1 draft to review" else "$count drafts to review",
                    style = LocalAppTypography.current.bodySm, color = colors.onSurfaceVariant)
            }
            FinanceIcon(Res.drawable.ph_caret_right, 16.dp, colors.primary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StagingInboxScreen(
    state: AutomationInboxState, busy: Boolean, masked: Boolean,
    onSettings: () -> Unit, onConfirm: (StagingDraft) -> Unit, onEdit: (StagingDraft) -> Unit,
    onDismiss: (StagingDraft) -> Unit, onUpdate: (StagingDraft) -> Unit, zone: TimeZone,
) {
    val drafts = state.drafts
    val directory = state.directory
    val ids = drafts.map(StagingDraft::id)
    var selected by remember { mutableStateOf<String?>(null) }
    val focused = drafts.firstOrNull { it.id == selected }
    fun canEdit(draft: StagingDraft) = !masked && !draft.isUnclassifiedRefund()
    fun canConfirm(draft: StagingDraft) = canEdit(draft) && draft.isComplete(directory) &&
        (draft.source != AutomationSource.NOTIFICATION && draft.source != AutomationSource.OCR_SHARE || draft.reviewReason == null)
    WorkspaceKeyboardActions { action ->
        when (action) {
            KeyboardAction.PREVIOUS_ROW, KeyboardAction.NEXT_ROW -> {
                selected = workspaceSelectionId(ids, selected, if (action == KeyboardAction.NEXT_ROW) 1 else -1)
                selected != null
            }
            KeyboardAction.EDIT -> focused?.let { if (!busy && canEdit(it)) onEdit(it); true } ?: false
            KeyboardAction.DELETE_ROW -> focused?.let { if (!busy) onDismiss(it); true } ?: false
            KeyboardAction.CONFIRM_ROW -> focused?.takeIf(::canConfirm)?.let { if (!busy) onConfirm(it); true } ?: false
            else -> false
        }
    }
    if (drafts.isEmpty()) {
        MascotEmptyState(MascotEmptyContext.AUTOMATION, onAction = onSettings, enabled = !busy)
        return
    }
    for (draft in drafts) {
        key(draft.id) {
            val colors = MaterialTheme.colorScheme
            Surface(Modifier.fillMaxWidth().workspaceRow(selected == draft.id), shape = RoundedCornerShape(16.dp),
                color = if (selected == draft.id) colors.primaryContainer else colors.surfaceContainerLow) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SingleLineText((if (masked) null else draft.merchant) ?: draft.type.label(), style = LocalAppTypography.current.titleMd)
                            val source = if (draft.source == AutomationSource.NOTIFICATION) draft.sourceApp?.let { pkg ->
                                state.monitoredApps[pkg]?.name?.takeIf(String::isNotBlank) ?: pkg
                            } else draft.source.label()
                            val context = if (masked) draft.source.label() else listOfNotNull(source, draft.type.label(),
                                draft.eventAt.toLocalDateTime(zone).date.toString()).joinToString(" · ")
                            SingleLineText(context, style = LocalAppTypography.current.bodySm, color = colors.onSurfaceVariant)
                        }
                        if (masked || draft.amount > 0) PrivacyAmountText(draft.amount, masked)
                        else Text("Set amount", style = LocalAppTypography.current.labelLg.tabularNumerals())
                    }
                    (if (draft.isUnclassifiedRefund()) "Refund needs separate reconciliation" else draft.reviewReason)?.let { reason ->
                        Text(if (masked) "Needs review" else reason, style = LocalAppTypography.current.bodySm,
                            color = colors.onSurfaceVariant)
                    }
                    if (canEdit(draft)) DraftChoices(draft, directory, !busy, onUpdate)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        TextButton({ onDismiss(draft) }, enabled = !busy) { Text("Dismiss") }
                        TextButton({ onEdit(draft) }, enabled = !busy && canEdit(draft)) { Text("Edit") }
                        Button({ onConfirm(draft) }, enabled = !busy && canConfirm(draft)) { Text("Confirm") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftChoices(
    draft: StagingDraft, directory: AutomationDirectory, enabled: Boolean, onChange: (StagingDraft) -> Unit,
) {
    val wallets = directory.activeWallets.map { it.account.id to it.account.details.name }
    val incoming = draft.type == DraftType.INCOME || draft.direction == DebtDirection.BORROW
    PickerRow(if (draft.type == DraftType.TRANSFER) "From wallet" else "Wallet",
        directory.wallet(draft.wallet)?.details?.name, wallets,
        { onChange(if (incoming) draft.copy(to = it) else draft.copy(from = it)) }, enabled)
    if (draft.type == DraftType.TRANSFER) {
        PickerRow("To wallet", directory.wallet(draft.to)?.details?.name, wallets.filter { it.first != draft.from },
            { onChange(draft.copy(to = it)) }, enabled)
    }
    if (draft.type == DraftType.SAVINGS_TOPUP) {
        val pockets = directory.pockets
        PickerRow("Savings pocket", pockets.firstOrNull { it.id == draft.pocket }?.details?.name,
            pockets.mapIndexed { index, pocket -> index.toLong() to pocket.details.name },
            { onChange(draft.copy(pocket = pockets[it.toInt()].id)) }, enabled)
    }
    if (draft.type in setOf(DraftType.EXPENSE, DraftType.INCOME)) {
        val choices = directory.categories.filter { it.type.name == draft.type.name }
        PickerRow("Category", choices.firstOrNull { it.id == draft.category }?.name,
            choices.map { it.id to it.name }, { onChange(draft.copy(category = it)) }, enabled)
    }
}

@Composable
internal fun EditIncompleteDraft(
    draft: StagingDraft, directory: AutomationDirectory, busy: Boolean, close: () -> Unit, save: (StagingDraft) -> Unit,
) {
    var updated by remember(draft.id) { mutableStateOf(draft) }
    var amount by remember(draft.id) { mutableStateOf(draft.amount.takeIf { it > 0 }?.toString().orEmpty()) }
    var fee by remember(draft.id) { mutableStateOf(draft.adminFee.toString()) }
    AdaptiveSheetOrDialog(true, close, "Edit draft") {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(updated.type.label(), style = LocalAppTypography.current.titleMd)
            if (updated.ledgerType != null) {
                PickerRow("Transaction type", updated.type.label(), TransactionType.entries.map {
                    it.ordinal.toLong() to DraftType.valueOf(it.name).label()
                },
                    { choice ->
                        val type = DraftType.valueOf(TransactionType.entries[choice.toInt()].name)
                        if (type != updated.type) {
                            val wallet = updated.wallet
                            updated = updated.copy(type = type, from = wallet.takeUnless { type == DraftType.INCOME },
                                to = wallet.takeIf { type == DraftType.INCOME }, category = null)
                            fee = "0"
                        }
                    }, !busy)
            }
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(19) }, Modifier.fillMaxWidth(),
                label = { Text("Amount (Rp)") }, singleLine = true, enabled = !busy)
            if (updated.type == DraftType.TRANSFER) {
                OutlinedTextField(fee, { fee = it.filter(Char::isDigit).take(19) }, Modifier.fillMaxWidth(),
                    label = { Text("Admin fee (Rp)") }, singleLine = true, enabled = !busy)
            }
            if (updated.type == DraftType.DEBT) {
                PickerRow("Direction", updated.direction?.name?.lowercase()?.replaceFirstChar(Char::uppercase),
                    listOf(0L to "Lend", 1L to "Borrow"), {
                        val wallet = updated.wallet
                        updated = if (it == 0L) updated.copy(direction = DebtDirection.LEND, from = wallet, to = null)
                            else updated.copy(direction = DebtDirection.BORROW, from = null, to = wallet)
                    }, !busy)
                OutlinedTextField(updated.person.orEmpty(), { updated = updated.copy(person = it.take(160)) }, Modifier.fillMaxWidth(),
                    label = { Text("Name") }, singleLine = true, enabled = !busy)
            }
            DraftChoices(updated, directory, !busy) { updated = it }
            OutlinedTextField(updated.note.orEmpty(), { updated = updated.copy(note = it.take(200)) }, Modifier.fillMaxWidth(),
                label = { Text("Note") }, maxLines = 3, enabled = !busy)
            PrimaryButton("Save draft", {
                save(updated.copy(amount = amount.toLongOrNull() ?: 0, adminFee = fee.toLongOrNull() ?: 0))
            }, enabled = !busy && (amount.isBlank() || amount.toLongOrNull() != null))
        }
    }
}

private fun DraftType.label() = when (this) {
    DraftType.SAVINGS_TOPUP -> "Savings top-up"
    else -> name.lowercase().replaceFirstChar(Char::uppercase)
}

private fun AutomationSource.label() = when (this) {
    AutomationSource.NOTIFICATION -> "Notification"
    AutomationSource.URI_TX, AutomationSource.URI_INGEST -> "Automation link"
    AutomationSource.URI_TEMPLATE -> "Pinned template"
    AutomationSource.OCR_SHARE -> "Receipt or statement"
    AutomationSource.VOICE -> "Voice entry"
}
