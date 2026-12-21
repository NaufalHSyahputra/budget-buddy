package app.financialgps.ui.transactions

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.financialgps.data.FinanceStore
import app.financialgps.data.isOrdinaryLedgerEntry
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
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.debts.ExpenseSplit
import app.financialgps.ui.debts.NewLoan
import app.financialgps.ui.navigation.FinanceScreenData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

internal data class MerchantEntryContext(val id: String, val alias: String)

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
    val reviewedDuplicates: Set<String> = emptySet(),
    val initialSplit: ExpenseSplit? = null,
    val category: Long? = null,
    val merchant: MerchantEntryContext? = null,
    val onSaved: (() -> Unit)? = null,
) {
    val isContextual get() = source != null || category != null || merchant != null
}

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

internal const val TransactionSavedMessage = "Transaction saved"

internal data class EntrySaveFeedback(val minimumRevision: Long) {
    fun onSnapshot(revision: Long): String? = TransactionSavedMessage.takeIf { revision >= minimumRevision }
}

internal fun FinanceScreenData.recentEntry(
    type: TransactionType? = null, wallet: Long? = null, category: Long? = null,
): LedgerEntry? = snapshot.ledger.asSequence().filter { row ->
    val details = row.details
    val assignedCategory = categories[details.categoryId]
    accounts[details.accountId]?.isArchived == false && isOrdinaryLedgerEntry(row, assignedCategory) &&
        (type == null || details.type == type) && (wallet == null || details.accountId == wallet) &&
        (category == null || details.categoryId == category) &&
        (details.type == TransactionType.TRANSFER || assignedCategory?.let { !it.isHidden && it.type.name == details.type.name } == true)
}.maxWithOrNull(compareBy(LedgerEntry::createdAt, LedgerEntry::id))

internal fun FinanceScreenData.canUseTemplate(template: TemplateDetails): Boolean =
    accounts[template.accountId]?.isArchived == false &&
        (template.toAccountId == null || accounts[template.toAccountId]?.isArchived == false) &&
        (template.categoryId == null || categories[template.categoryId]?.let {
            !it.isHidden && it.type.name == template.type.name
        } == true)

internal class DraftNotPendingException : IllegalStateException("Draft is no longer pending")

internal fun FinanceStore.saveTransactionEntry(
    request: EntryRequest,
    submission: TransactionEntrySubmission,
    zone: TimeZone,
): Unit = app.financialgps.data.withDatabaseLock {
    val (details, allowRuleCategory, installment, split) = submission
    val merchant = request.merchant
    if (merchant != null && details.rawMerchant == merchant.alias) {
        check(featureFlags.isEnabled(app.financialgps.domain.FeatureFlag.MERCHANTS)) { "Merchant tools are disabled" }
        val resolved = read {
            intelligenceAliases().executeAsList().filter { it.alias == merchant.alias }.singleOrNull()?.merchant_id
        }
        require(resolved == merchant.id) { "This merchant alias changed. Select the merchant again." }
    }
    val externalAccount = request.receipt?.parsed?.externalAccountKey
    when {
        request.stagingId != null -> {
            if (!automation.confirmEdited(request.stagingId, details, split?.person, split?.amount ?: 0L, zone,
                    request.reviewedDuplicates)) {
                throw DraftNotPendingException()
            }
        }
        request.entry != null -> editTransaction(
            request.entry.id, details, preserveLegacyMetadata = submission.preserveLegacyMetadata,
            changeAddedBudget = true, zone = zone, changeTitle = true,
        )
        installment != null -> installments.create(details, installment, zone, allowRuleCategory)
        split != null -> splitExpense(details, split.person, split.amount, externalAccount, allowRuleCategory, zone)
        else -> recordTransaction(details, zone, externalAccount, allowRuleCategory)
    }
}

@Composable
internal fun MerchantPayeeField(value: String, onChange: (String) -> Unit, enabled: Boolean) {
    WalletTextField(value, onChange, "Merchant/Payee (optional)", Modifier.fillMaxWidth(),
        placeholder = "Merchant/Payee (optional)", enabled = enabled)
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
        val buildRule = ruleOrRecurringSource?.takeIf { data.enabled(app.financialgps.domain.FeatureFlag.AUTO_CATEGORIZE) }?.let { row -> { onBuildRule(row.details) } }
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
