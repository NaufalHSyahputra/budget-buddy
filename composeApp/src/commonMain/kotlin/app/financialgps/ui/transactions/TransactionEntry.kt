package app.financialgps.ui.transactions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.financialgps.data.FinanceStore
import app.financialgps.domain.CategoryRuleDraft
import app.financialgps.domain.InstallmentDraft
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.MissingCategorySuggestion
import app.financialgps.domain.TemplateDetails
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.quickactions.AppLaunchEvent
import app.financialgps.receipts.ReceiptLoadingSheet
import app.financialgps.receipts.ReceiptPlatform
import app.financialgps.receipts.ReceiptReview
import app.financialgps.ui.debts.ExpenseSplit
import app.financialgps.ui.debts.NewLoan
import app.financialgps.ui.navigation.FinanceScreenData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

internal data class EntryRequest(
    val type: TransactionType = TransactionType.EXPENSE,
    val source: Long? = null,
    val destination: Long? = null,
    val amount: Long? = null,
    val entry: LedgerEntry? = null,
    val startInDebt: Boolean = false,
    val template: TemplateDetails? = null,
    val receipt: ReceiptReview? = null,
    val imageUnavailable: Boolean = false,
    val openScanner: Boolean = false,
    val prefill: TransactionDetails? = null,
    val useDetailed: Boolean = false,
    val stagingId: String? = null,
    val initialSplit: ExpenseSplit? = null,
    val onSaved: (() -> Unit)? = null,
)

internal data class TransactionEntryUiState(
    val request: EntryRequest? = null,
    val loadingReceipt: AppLaunchEvent.Receipt? = null,
    val dialogKey: Int = 0,
)

@Stable
internal class TransactionEntryState {
    var uiState by mutableStateOf(TransactionEntryUiState())
        private set

    private var receiptJob: Job? = null

    fun open(request: EntryRequest) {
        uiState = uiState.copy(request = request)
    }

    fun close() {
        uiState = uiState.copy(request = null)
    }

    fun reset() {
        cancelReceipt()
        uiState = TransactionEntryUiState(dialogKey = uiState.dialogKey + 1)
    }

    fun loadReceipt(scope: CoroutineScope, receipt: AppLaunchEvent.Receipt, load: suspend () -> Unit) {
        cancelReceipt()
        uiState = uiState.copy(loadingReceipt = receipt)
        receiptJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                load()
            } finally {
                if (uiState.loadingReceipt === receipt) {
                    uiState = uiState.copy(loadingReceipt = null)
                }
            }
        }
    }

    fun cancelReceipt() {
        uiState = uiState.copy(loadingReceipt = null)
        receiptJob?.cancel()
        receiptJob = null
    }
}

internal data class TransactionEntrySubmission(
    val details: TransactionDetails,
    val allowRuleCategory: Boolean,
    val installment: InstallmentDraft?,
    val split: ExpenseSplit? = null,
    val keepOpen: Boolean = false,
    val preserveLegacyMetadata: Boolean = false,
)

internal class DraftNotPendingException : IllegalStateException("Draft is no longer pending")

internal fun FinanceStore.saveTransactionEntry(
    request: EntryRequest,
    submission: TransactionEntrySubmission,
    zone: TimeZone,
) {
    val (details, allowRuleCategory, installment, split) = submission
    val externalAccount = request.receipt?.parsed?.externalAccountKey
    when {
        request.stagingId != null -> {
            if (!automation.confirmEdited(request.stagingId, details, split?.person, split?.amount ?: 0L, zone)) {
                throw DraftNotPendingException()
            }
        }
        request.entry != null -> editTransaction(
            request.entry.id, details, preserveLegacyMetadata = submission.preserveLegacyMetadata,
            changeAddedBudget = true, zone = zone,
        )
        installment != null -> installments.create(details, installment, zone, allowRuleCategory)
        split != null -> splitExpense(details, split.person, split.amount, externalAccount, allowRuleCategory, zone)
        else -> recordTransaction(details, zone, externalAccount, allowRuleCategory)
    }
}

@Composable
internal fun TransactionEntryDialogs(
    ui: TransactionEntryUiState,
    data: FinanceScreenData,
    wide: Boolean,
    saving: Boolean,
    error: String?,
    receiptPlatform: ReceiptPlatform,
    onClose: () -> Unit,
    onDetailed: (EntryRequest) -> Unit,
    onVoice: (() -> Unit)?,
    onBuildRule: (TransactionDetails) -> Unit,
    onMakeRecurring: (LedgerEntry) -> Unit,
    onEditParent: (Long) -> Unit,
    onViewDebt: (String) -> Unit,
    onViewInstallment: (String) -> Unit,
    onCreateSuggestedCategory: (MissingCategorySuggestion, (Long) -> Unit) -> Unit,
    onCreateRule: (CategoryRuleDraft, () -> Unit) -> Unit,
    onLoan: (NewLoan) -> Unit,
    onDelete: (Long, Boolean?) -> Unit,
    onSave: (EntryRequest, TransactionEntrySubmission, () -> Unit) -> Unit,
) {
    val request = ui.request ?: return
    key(ui.dialogKey, request) {
        val ruleOrRecurringSource = request.entry?.takeIf {
            it.parentTransactionId == null && it.debtRole == null && !it.isAssetTransfer && !it.nonCashAssetProfit &&
                (it.ledgerType == TransactionType.TRANSFER || data.categories[it.details.categoryId]?.isSystem == false)
        }
        val buildRule = ruleOrRecurringSource?.let { row -> { onBuildRule(row.details) } }
        val scan = (receiptPlatform::pickReceipt).takeIf { receiptPlatform.supported }
        if (wide && request.useKeyboardForm(data)) {
            KeyboardTransactionDialog(
                request, data, saving, error,
                onClose = onClose,
                onDetailed = onDetailed,
                onScan = scan,
                onVoice = onVoice,
                onBuildRule = buildRule,
            ) { details, another, allowRuleCategory, installment, done ->
                onSave(request, TransactionEntrySubmission(details, allowRuleCategory, installment, keepOpen = another), done)
            }
        } else {
            TransactionWizard(
                request, data, saving, error,
                onClose = onClose,
                onDelete = { cascade -> request.entry?.let { onDelete(it.id, cascade) } },
                onBuildRule = buildRule,
                onMakeRecurring = ruleOrRecurringSource?.let { row -> { onMakeRecurring(row) } },
                onEditParent = onEditParent,
                onViewDebt = onViewDebt,
                onViewInstallment = onViewInstallment,
                onCreateSuggestedCategory = onCreateSuggestedCategory,
                onCreateRule = onCreateRule,
                onScan = scan,
                onCapture = (receiptPlatform::captureReceipt).takeIf { receiptPlatform.hasCamera },
                onVoice = onVoice.takeIf { request.stagingId == null },
                onLoan = onLoan,
            ) { details, split, allowRuleCategory, installment ->
                onSave(
                    request,
                    TransactionEntrySubmission(details, allowRuleCategory, installment, split, preserveLegacyMetadata = true),
                    {},
                )
            }
        }
    }
}
