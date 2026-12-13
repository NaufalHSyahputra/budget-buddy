package app.financialgps.ui.automation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.automation.*
import app.financialgps.data.*
import app.financialgps.domain.CategoryType
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.formatIdr
import app.financialgps.receipts.trackReceiptTextInput
import app.financialgps.resources.Res
import app.financialgps.resources.ph_microphone
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.*
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class AssistantSession {
    val lines = mutableStateListOf<AssistantLine>()
    var savingIndex by mutableStateOf<Int?>(null)
        private set

    // Call from the UI context. Finish recording the outcome even if the sheet closes during the write.
    suspend fun confirm(index: Int, proposal: FinancialProposal, save: (FinancialProposal) -> Unit): Boolean {
        val line = lines.getOrNull(index) ?: return false
        if (savingIndex != null || line.saved || line.proposal != proposal) return false
        savingIndex = index
        lines[index] = line.copy(saveFailed = false)
        return withContext(NonCancellable) {
            try {
                withContext(storageDispatcher) { save(proposal) }
                lines[index] = line.copy(saved = true, saveFailed = false)
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                lines[index] = line.copy(saveFailed = true)
                false
            } finally {
                savingIndex = null
            }
        }
    }
}

internal data class AssistantLine(
    val text: String = "",
    val user: Boolean = false,
    val proposal: FinancialProposal? = null,
    val saved: Boolean = false,
    val saveFailed: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinancialAssistantSheet(
    engine: FinancialChatEngine,
    session: AssistantSession,
    inbox: AutomationInboxState,
    prompts: List<String>,
    masked: Boolean,
    onMask: () -> Unit,
    onClose: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit,
    onEdit: (FinancialProposal, () -> Unit) -> Boolean,
) {
    val platform = LocalAutomationPlatform.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val typography = LocalAppTypography.current
    var input by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var speechSession by remember { mutableStateOf<SpeechSession?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var editIndex by remember { mutableStateOf<Int?>(null) }
    val packStatuses = platform.models?.status?.collectAsState()?.value
    val speech = remember(platform, inbox.settings.voiceEngine, packStatuses) { platform.speech(inbox.settings.voiceEngine) }
    val localModelReady = platform.localSlm.isSupported

    fun isBusy() = thinking || session.savingIndex != null
    val busy = isBusy()

    fun send(text: String) {
        val value = text.trim()
        if (value.isEmpty() || isBusy()) return
        recording = false
        thinking = true
        input = ""
        problem = null
        session.lines.add(AssistantLine(value, user = true))
        scope.launch {
            try {
                val replies = engine.respond(value)
                session.lines.addAll(replies.map { reply ->
                    when (reply) {
                        is FinancialChatMessage.Text -> AssistantLine(reply.message)
                        is FinancialChatMessage.Review -> AssistantLine(proposal = reply.proposal)
                    }
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                problem = "Pertanyaan belum bisa diproses. Coba lagi."
            } finally {
                thinking = false
            }
        }
    }

    LaunchedEffect(recording, speech, masked) {
        if (masked) recording = false
        if (!recording || speech == null) return@LaunchedEffect
        val beforeRecording = input
        var submitted = false
        try {
            val vocabulary = (inbox.directory.activeWallets.map { it.account.details.name } +
                inbox.directory.categories.map { it.name } + inbox.directory.pockets.map { it.details.name })
                .joinToString(", ").take(500)
            val active = speech.listen(inbox.settings.silenceMillis, vocabulary)
            speechSession = active
            val result = active.awaitTerminal { event -> if (event is SpeechEvent.Partial) input = event.text }
            when (result) {
                is SpeechEvent.Final -> {
                    if (result.text.isNotBlank()) {
                        submitted = true
                        send(result.text)
                    } else problem = "Tidak ada ucapan yang terbaca. Coba lagi."
                }
                is SpeechEvent.Failed -> problem = result.reason
                else -> problem = "Pengenalan suara berhenti. Coba lagi."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: MicrophonePermissionDenied) {
            problem = "Izinkan akses mikrofon untuk menggunakan masukan suara."
        } catch (_: Exception) {
            problem = "Mikrofon belum bisa digunakan."
        } finally {
            if (!submitted) input = beforeRecording
            speechSession = null
            recording = false
        }
    }

    LaunchedEffect(session.lines.size, thinking) {
        if (session.lines.isNotEmpty()) list.scrollToItem(session.lines.lastIndex + if (thinking) 1 else 0)
    }

    AdaptiveSheetOrDialog(true, { if (!isBusy()) onClose() }, "Financial assistant", centeredWidth = 620.dp.takeIf { LocalAppWindowSizeClass.current.isWide }, fillDialogHeight = true) {
        ScreenHeader("Financial assistant") {
            if (masked) TextButton(onMask) { Text("Show amounts") }
            HeaderButton(Res.drawable.ph_x, "Close", { if (!isBusy()) onClose() })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Tanya tentang catatan keuanganmu", Modifier.weight(1f), style = typography.bodySm)
            TextButton({ session.lines.clear(); editIndex = null; input = ""; problem = null },
                enabled = !busy && !recording && session.lines.isNotEmpty()) { Text("Clear chat") }
        }
        if (speech?.usesSystemService == true) {
            Text("System speech may use an online service", style = typography.bodySm)
        }
        if (!localModelReady && platform.models?.supported?.contains(ModelPack.QWEN) == true) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Pertanyaan dasar tersedia offline", Modifier.weight(1f), style = typography.bodySm)
                    when (packStatuses?.get(ModelPack.QWEN)) {
                        ModelPackStatus.CHECKING -> Text("Checking AI pack", style = typography.bodySm)
                        ModelPackStatus.INSTALLED -> Text("Local AI unavailable", style = typography.bodySm)
                        else -> TextButton(onOpenSettings, enabled = !busy) { Text("AI pack settings") }
                    }
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(session.lines) { index, line ->
                val proposal = line.proposal
                if (masked) {
                    FinanceCard {
                        Text(if (proposal == null) "Message hidden" else "Proposal hidden", style = typography.bodyMd)
                    }
                } else if (proposal == null) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (line.user) Alignment.CenterEnd else Alignment.CenterStart) {
                        Surface(color = if (line.user) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.widthIn(max = 480.dp)) {
                            Text(line.text, Modifier.padding(12.dp), style = typography.bodyMd.tabularNumerals())
                        }
                    }
                } else ProposalCard(
                    proposal, inbox.directory, line.saved, editing = index == editIndex, busy = busy,
                    saving = index == session.savingIndex, saveFailed = line.saveFailed,
                    onChange = { session.lines[index] = line.copy(proposal = it, saveFailed = false) },
                    onEdit = {
                        if (index == editIndex) editIndex = null
                        else if (!onEdit(proposal) { session.lines[index] = AssistantLine("Saved in editor") }) editIndex = index
                    },
                    onSave = {
                        if (!isBusy()) {
                            problem = null
                            scope.launch {
                                if (session.confirm(index, proposal, engine::confirm)) editIndex = null
                            }
                        }
                    },
                )
            }
            if (thinking) item { Text("Thinking…", Modifier.padding(8.dp), style = typography.bodySm) }
        }
        problem?.let { SetupError(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            prompts.forEach { prompt ->
                SuggestionChip(onClick = { send(prompt) }, label = { Text(prompt) }, enabled = !busy && !recording && !masked)
            }
            if (inbox.drafts.isNotEmpty()) {
                SuggestionChip(onClick = onOpenInbox, label = { Text("Review draf baru") }, enabled = !busy)
            }
        }
        Row(Modifier.fillMaxWidth().imePadding(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(if (masked) "" else input, { input = it.take(1000) }, Modifier.weight(1f).trackReceiptTextInput(),
                placeholder = { Text(if (masked) "Show amounts to use chat" else if (recording) "Mendengarkan…" else "Tanya atau catat") },
                trailingIcon = if (speech == null || masked) null else ({
                    HeaderButton(Res.drawable.ph_microphone, if (recording) "Stop listening" else "Voice input", {
                        if (!isBusy()) {
                            if (recording) speechSession?.stop() else { problem = null; recording = true }
                        }
                    })
                }), maxLines = 3, enabled = !busy && !masked)
            FilledTonalButton({ send(input) }, enabled = !busy && !recording && !masked && input.isNotBlank()) { Text("Send") }
        }
    }
}

@Composable
private fun ProposalCard(
    proposal: FinancialProposal,
    directory: AutomationDirectory,
    saved: Boolean,
    editing: Boolean,
    busy: Boolean,
    saving: Boolean,
    saveFailed: Boolean,
    onChange: (FinancialProposal) -> Unit,
    onEdit: () -> Unit,
    onSave: () -> Unit,
) {
    val typography = LocalAppTypography.current
    val wallets = directory.activeWallets.map { it.account.id to it.account.details.name }
    fun walletName(id: Long?) = wallets.firstOrNull { it.first == id }?.second
    val transaction = proposal as? FinancialProposal.Transaction
    val plan = proposal as? FinancialProposal.Plan
    val categoryId = transaction?.categoryId ?: plan?.categoryId
    val categoryRequired = transaction?.action in setOf(TransactionAction.EXPENSE, TransactionAction.INCOME, TransactionAction.SPLIT_EXPENSE) ||
        plan?.kind in setOf(PlanningKind.CATEGORY_BUDGET, PlanningKind.CATEGORY_RULE)
    val categories = directory.categories.filter { !it.isSystem &&
        it.type == if (transaction?.action == TransactionAction.INCOME) CategoryType.INCOME else CategoryType.EXPENSE }
        .map { it.id to it.name }
    val destRequired = transaction?.action == TransactionAction.TRANSFER
    val pocketRequired = transaction?.action == TransactionAction.SAVINGS_TOPUP
    val personRequired = transaction?.action in setOf(TransactionAction.DEBT, TransactionAction.DEBT_REPAYMENT, TransactionAction.SPLIT_EXPENSE)
    val pocketName = directory.pockets.firstOrNull { it.id == transaction?.pocketId }?.details?.name
    val categoryName = categories.firstOrNull { it.first == categoryId }?.second
    val missing = buildList {
        if (transaction != null && walletName(transaction.walletId) == null) add("Wallet")
        if (destRequired && (walletName(transaction?.toWalletId) == null || transaction?.walletId == transaction?.toWalletId)) add("Destination")
        if (categoryRequired && categoryName == null) add("Category")
        if (pocketRequired && pocketName == null) add("Savings pocket")
        if (personRequired && transaction?.counterparty.isNullOrBlank()) add("Person")
        if (transaction?.action == TransactionAction.DEBT && transaction.direction == null) add("Debt direction")
        if (transaction?.action == TransactionAction.SPLIT_EXPENSE && transaction.lentAmount !in 1..transaction.amount) add("Lent amount")
        if (transaction != null && transaction.amount <= 0 || plan?.kind in setOf(PlanningKind.CATEGORY_BUDGET, PlanningKind.EVENT_BUDGET) &&
            (plan?.amountLimit ?: 0) <= 0) add("Amount")
        if (plan != null && plan.titleOrKeyword.isBlank()) add("Name")
    }
    val label = (transaction?.action?.name ?: plan?.kind?.name.orEmpty()).lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)
    FinanceCard {
        Text(if (saved) "Saved" else label, style = typography.titleMd)
        if (saveFailed) SetupError("Belum tersimpan. Periksa rincian dan coba lagi.")
        val amount = transaction?.amount ?: plan?.amountLimit ?: 0L
        if (amount > 0) Text(amount.formatIdr(), style = typography.headlineMd.tabularNumerals())
        val details = listOfNotNull(transaction?.merchant, walletName(transaction?.walletId),
            walletName(transaction?.toWalletId).takeIf { destRequired }, categoryName, pocketName,
            transaction?.counterparty, transaction?.direction?.name, plan?.titleOrKeyword,
            plan?.takeIf { it.kind == PlanningKind.CATEGORY_BUDGET }?.let {
                when (it.cycle) {
                    PlanningCycle.MONTHLY -> "Monthly"
                    PlanningCycle.WEEKLY -> "Weekly"
                    PlanningCycle.PAYDAY -> "Payday cycle"
                    PlanningCycle.ONE_TIME -> "One time"
                }
            },
            transaction?.adminFee?.takeIf { it > 0 }?.let { "Fee ${it.formatIdr()}" },
            transaction?.lentAmount?.takeIf { it > 0 }?.let { "Lent ${it.formatIdr()}" })
        if (details.isNotEmpty()) Text(details.joinToString(" · "), style = typography.bodySm.tabularNumerals())
        if (missing.isNotEmpty() && !saved) Text("Needs ${missing.joinToString(", ")}",
            color = MaterialTheme.colorScheme.error, style = typography.bodySm)
        if (editing && !saved) {
            if (transaction != null) {
                PickerRow("Wallet", walletName(transaction.walletId), wallets, { onChange(transaction.copy(walletId = it)) }, !busy)
                if (destRequired) PickerRow("Destination", walletName(transaction.toWalletId), wallets.filter { it.first != transaction.walletId },
                    { onChange(transaction.copy(toWalletId = it)) }, !busy)
                if (pocketRequired) {
                    val pockets = directory.pockets
                    PickerRow("Savings pocket", pocketName, pockets.mapIndexed { index, pocket -> index.toLong() to pocket.details.name },
                        { onChange(transaction.copy(pocketId = pockets[it.toInt()].id)) }, !busy)
                }
                if (personRequired) OutlinedTextField(transaction.counterparty.orEmpty(), { onChange(transaction.copy(counterparty = it.take(160))) },
                    label = { Text("Person") }, singleLine = true, enabled = !busy)
                if (transaction.action == TransactionAction.DEBT) PickerRow("Debt direction", transaction.direction?.name,
                    DebtDirection.entries.map { it.ordinal.toLong() to it.name }, { onChange(transaction.copy(direction = DebtDirection.entries[it.toInt()])) }, !busy)
                if (transaction.action == TransactionAction.SPLIT_EXPENSE) RupiahField("Lent amount",
                    transaction.lentAmount.takeIf { it > 0 }?.toString().orEmpty(), { onChange(transaction.copy(lentAmount = it.toLongOrNull() ?: 0)) }, !busy)
                RupiahField("Amount", transaction.amount.takeIf { it > 0 }?.toString().orEmpty(),
                    { onChange(transaction.copy(amount = it.toLongOrNull() ?: 0)) }, !busy)
            }
            if (plan != null) {
                OutlinedTextField(plan.titleOrKeyword, { onChange(plan.copy(titleOrKeyword = it.take(160))) },
                    label = { Text("Name or keyword") }, enabled = !busy, singleLine = true)
                if (plan.kind in setOf(PlanningKind.CATEGORY_BUDGET, PlanningKind.EVENT_BUDGET)) RupiahField("Budget limit",
                    plan.amountLimit.takeIf { it > 0 }?.toString().orEmpty(), { onChange(plan.copy(amountLimit = it.toLongOrNull() ?: 0)) }, !busy)
            }
            if (categoryRequired) PickerRow("Category", categoryName, categories, {
                if (transaction != null) onChange(transaction.copy(categoryId = it))
                else if (plan != null) onChange(plan.copy(categoryId = it))
            }, !busy)
        }
        if (!saved) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onSave, enabled = !busy && missing.isEmpty()) { Text(if (saving) "Saving…" else "Save") }
            TextButton(onEdit, enabled = !busy) { Text(if (editing) "Done editing" else "Edit") }
        }
    }
}
