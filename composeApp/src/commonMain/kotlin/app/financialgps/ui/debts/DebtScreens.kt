package app.financialgps.ui.debts

import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.resources.ph_users
import app.financialgps.resources.ph_hand_coins
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.padding
import app.financialgps.ui.components.WalletPickerRow
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import app.financialgps.domain.DebtStatus
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.DebtRecord
import app.financialgps.domain.addIdr
import app.financialgps.domain.formatIdr
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.TransactionDateTimePicker
import app.financialgps.ui.transactions.transactionDateTimeLabel
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

private enum class DebtFilter(val title: String) {
    ALL("All"), LEND("Owed to You"), BORROW("You Owe")
}

@Composable
internal fun DebtPosition(records: List<DebtRecord>, onOpen: (() -> Unit)? = null) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val modifier = if (onOpen == null) Modifier else Modifier.clip(AppShapes.card()).clickable(onClick = onOpen)
    FinanceCard(modifier.fillMaxWidth(), containerColor = if (onOpen != null) colors.primaryContainer else colors.surfaceContainer) {
        if (onOpen != null) Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            PastelIconBubble(Res.drawable.ph_hand_coins, PresetColor.TEAL)
            SingleLineText("Borrow & Lend", Modifier.weight(1f), style = typography.titleMd, color = colors.onPrimaryContainer)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            DebtDirection.entries.forEach { direction ->
                val total = records.filter { it.direction == direction }.fold(0L) { acc, record -> addIdr(acc, record.remaining) }
                Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    SingleLineText(if (direction == DebtDirection.LEND) "Owed to You" else "You Owe",
                        style = typography.labelMd, color = if (onOpen != null) colors.onPrimaryContainer else colors.onSurfaceVariant)
                    PrivacyAmountText(total, false, color = when {
                        onOpen != null -> colors.onPrimaryContainer
                        direction == DebtDirection.LEND -> colors.onSuccessContainer
                        else -> colors.onWarningContainer
                    })
                }
            }
        }
    }
}

@Composable
internal fun DebtHub(data: FinanceScreenData, person: String?, onBack: () -> Unit,
    onPerson: (String) -> Unit, onRecord: (String) -> Unit, onAdd: () -> Unit,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    var filter by remember { mutableStateOf(DebtFilter.ALL) }
    var settled by remember { mutableStateOf(false) }
    val records = data.snapshot.debts
    ScreenHeader(records.firstOrNull { it.normalized == person }?.counterparty ?: "Borrow & Lend", onBack) {
        if (person == null) SecondaryAction(if (settled) "Open Records" else "Settled", { settled = !settled })
    }
    if (person != null) {
        records.filter { it.normalized == person }.forEach { record -> DebtRecordCard(record, data, onRecord) }
        return
    }
    DebtPosition(records)
    if (!settled) SegmentedPillRow(DebtFilter.entries, filter, { filter = it }, DebtFilter::title, groupLabel = "Borrow & Lend filter")
    val visible = records.filter { record ->
        if (settled) !record.isOpen else record.isOpen && when (filter) {
            DebtFilter.ALL -> true
            DebtFilter.LEND -> record.direction == DebtDirection.LEND
            DebtFilter.BORROW -> record.direction == DebtDirection.BORROW
        }
    }
    if (!settled && records.none { it.isOpen }) {
        MascotEmptyState(MascotEmptyContext.BORROW_AND_LEND, onAction = onAdd)
    } else if (visible.isEmpty()) {
        Text(if (settled) "No settled debts" else "No matching debts", style = typography.bodyMd, color = colors.onSurfaceVariant)
    }
    visible.groupBy { it.normalized }.values.forEach { group ->
        FinanceCard(Modifier.fillMaxWidth().clip(AppShapes.card()).clickable {
            val personKey = group.first().normalized
            if (records.count { it.normalized == personKey && it.isOpen != settled } == 1) onRecord(group.first().id)
            else onPerson(personKey)
        }) {
            val latestNote = group.filter { !it.note.isNullOrBlank() }.maxByOrNull { it.createdAt }?.note
            val incoming = group.filter { it.direction == DebtDirection.LEND }.fold(0L) { sum, row -> addIdr(sum, row.remaining) }
            val outgoing = group.filter { it.direction == DebtDirection.BORROW }.fold(0L) { sum, row -> addIdr(sum, row.remaining) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                PastelIconBubble(Res.drawable.ph_users, PresetColor.TEAL)
                Column(Modifier.weight(0.55f).padding(end = AppSpacing.md)) {
                    SingleLineText(group.first().counterparty, style = typography.titleMd)
                    latestNote?.let { SingleLineText(it, style = typography.bodySm, color = colors.onSurfaceVariant) }
                    SingleLineText("${group.size} ${if (group.size == 1) "record" else "records"}", style = typography.bodySm)
                }
                Column(Modifier.weight(0.45f), horizontalAlignment = Alignment.End) {
                    for ((label, value) in listOf("Owed to you" to incoming, "You owe" to outgoing)) {
                        SingleLineText(label, style = typography.labelSm, color = colors.onSurfaceVariant)
                        PrivacyAmountText(value, false, Modifier.fillMaxWidth(), style = typography.bodySm, textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
}

@Composable
private fun DebtRecordCard(record: DebtRecord, data: FinanceScreenData, onRecord: (String) -> Unit) {
    val typography = LocalAppTypography.current
    FinanceCard(Modifier.fillMaxWidth().clip(AppShapes.card()).clickable { onRecord(record.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            PastelIconBubble(Res.drawable.ph_hand_coins, if (record.direction == DebtDirection.LEND) PresetColor.TEAL else PresetColor.PEACH)
            SingleLineText(record.note ?: record.direction.title(), Modifier.weight(1f), style = typography.titleMd)
        }
        FieldLabel("${record.direction.title()} · ${record.status.label()}")
        PrivacyAmountText(record.remaining, false)
        Text("Added ${record.createdAt.toLocalDateTime(data.zone).date.shortLabel()}", style = typography.bodySm.tabularNumerals())
        record.dueDate?.takeIf { record.isOpen }?.let { due ->
            val days = data.today.daysUntil(due)
            FinanceBadge(when {
                days < 0 -> "Overdue"
                days == 0 -> "Due today"
                else -> "Due in $days days"
            })
        }
    }
}

@Composable
internal fun DebtSheet(
    data: FinanceScreenData, record: DebtRecord, busy: Boolean, error: String?, onClose: () -> Unit,
    onRepay: (Long, Long, Instant, String?) -> Unit, onWriteOff: () -> Unit, onDelete: () -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    var confirmation by remember(record.id) { mutableStateOf<DebtConfirmation?>(null) }
    var amount by remember(record.id, record.repaid) { mutableStateOf(record.remaining.toString()) }
    var wallet by remember(record.id) { mutableStateOf(record.walletId) }
    var note by remember(record.id) { mutableStateOf("") }
    var at by remember(record.id) { mutableStateOf(Clock.System.now().toLocalDateTime(data.zone)) }
    var datePicker by remember { mutableStateOf(false) }
    val payment = amount.toLongOrNull()
    val close = {
        if (!busy) {
            if (confirmation == null) onClose() else confirmation = null
        }
    }
    val title = when (confirmation) {
        DebtConfirmation.WRITE_OFF -> "Forgive remaining?"
        DebtConfirmation.DELETE -> "Delete debt?"
        null -> if (record.isOpen) "Log Payment" else "Debt details"
    }
    val wide = LocalAppWindowSizeClass.current.isWide
    val paymentFocus = remember { FocusRequester() }
    val canPay = !busy && payment != null && payment in 1..record.remaining && wallet in data.accounts
    val savePayment = { onRepay(checkNotNull(payment), wallet, at.toInstant(data.zone), note.ifBlank { null }) }
    if (wide && record.isOpen && confirmation == null && !datePicker) LaunchedEffect(record.id) {
        withFrameNanos { }
        paymentFocus.requestFocus()
    }
    AdaptiveSheetOrDialog(true, close, paneLabel = title, autofocusContent = wide && record.isOpen && confirmation == null,
        onPreviewKey = { event ->
            if (wide && !datePicker && confirmation == null && canPay && event.type == KeyEventType.KeyDown &&
                (event.key == Key.Enter || event.key == Key.NumPadEnter)) { savePayment(); true } else false
        }) {
        ScreenHeader(title) {
            if (confirmation == null) DeleteHeaderButton("Delete debt", enabled = !busy) {
                confirmation = DebtConfirmation.DELETE
            }
            HeaderButton(Res.drawable.ph_x, "Close", close)
        }
        val action = confirmation
        if (action != null) {
            Text(if (action == DebtConfirmation.WRITE_OFF)
                "Mark the unpaid balance as settled and count it as an expense?"
            else "Delete this debt and undo its changes to your Wallet balances?", style = typography.bodyMd)
            error?.let { SetupError(it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                SecondaryAction("Cancel", close, Modifier.weight(1f), enabled = !busy)
                if (action == DebtConfirmation.WRITE_OFF) {
                    DestructiveButton("Forgive", onWriteOff, Modifier.weight(1f), enabled = !busy)
                } else {
                    DestructiveButton("Delete", onDelete, Modifier.weight(1f), enabled = !busy)
                }
            }
            return@AdaptiveSheetOrDialog
        }

        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SingleLineText(record.counterparty, style = typography.headlineMd)
                record.note?.let { SingleLineText(it, style = typography.bodyMd) }
                record.dueDate?.let { Text("Due ${it.shortLabel()} ${it.year}", style = typography.bodySm.tabularNumerals()) }
            }
            FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.sm,
                containerColor = colors.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    for ((label, value) in listOf("Total" to record.principal, "Paid" to record.repaid, "Left" to record.remaining)) {
                        Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                            SingleLineText(label, style = typography.labelSm, color = colors.onSurfaceVariant)
                            PrivacyAmountText(
                                value, false, Modifier.fillMaxWidth(),
                                style = typography.bodySm.copy(fontSize = if (value.formatIdr().length > 16) 12.sp else 14.sp),
                            )
                        }
                    }
                }
                ProgressBar((record.repaid.toDouble() / record.principal).toFloat(), colors.success, colors.surfaceContainerHigh)
                if (record.isOpen && record.direction == DebtDirection.LEND) {
                    TextButton(
                        onClick = { confirmation = DebtConfirmation.WRITE_OFF },
                        modifier = Modifier.align(Alignment.End).heightIn(min = AppSpacing.minimumTouchTarget),
                        enabled = !busy,
                    ) { SingleLineText("Forgive remaining", style = typography.labelMd) }
                }
            }

            if (record.isOpen) {
                FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.sm) {
                    RupiahField("Payment amount", amount, { amount = it }, !busy, modifier = if (wide) Modifier.focusRequester(paymentFocus) else Modifier)
                    if (payment != null && payment > record.remaining) {
                        Text("Enter an amount up to ${record.remaining.formatIdr()}", style = typography.bodySm.tabularNumerals(), color = colors.onErrorContainer)
                    }
                    FormDivider()
                    WalletPickerRow(if (record.direction == DebtDirection.LEND) "Receiving Wallet" else "Pay from Wallet",
                        data.accounts[wallet], data.snapshot.accounts, { wallet = it }, !busy)
                    FormDivider()
                    SelectionRow("Date & time", at.transactionDateTimeLabel(data.today), !busy) { datePicker = true }
                    FieldLabel("Note")
                    WalletTextField(note, { note = it }, "Note", Modifier.fillMaxWidth(), "Optional", !busy, clearable = true)
                }
            }
            val history = data.snapshot.repayments.filter { it.debtId == record.id }
            if (history.isNotEmpty()) {
                FieldLabel("Payment history")
                history.forEach { payment ->
                    SingleLineText("${payment.amount.formatIdr()} · ${payment.paidAt.toLocalDateTime(data.zone).date.shortLabel()}" +
                        (payment.note?.let { " · $it" } ?: ""), style = typography.bodySm.tabularNumerals())
                }
            }
            error?.let { SetupError(it) }
        }

        if (record.isOpen) PrimaryButton("Save Repayment", savePayment, Modifier.fillMaxWidth(), enabled = canPay)
    }
    if (datePicker) TransactionDateTimePicker(at, data.today, data.zone, { datePicker = false }) {
        at = it
        datePicker = false
    }
}

private enum class DebtConfirmation { WRITE_OFF, DELETE }
private fun DebtDirection.title() = if (this == DebtDirection.LEND) "I Lent" else "I Borrowed"
private fun DebtStatus.label() = when (this) {
    DebtStatus.OPEN -> "Unpaid"
    DebtStatus.PARTIAL -> "Partly paid"
    DebtStatus.SETTLED -> "Settled"
    DebtStatus.WRITTEN_OFF -> "Forgiven"
}
