package app.financialgps.ui.transactions

import app.financialgps.ui.navigation.LocalAppWindowSizeClass

import app.financialgps.resources.ph_tag
import app.financialgps.ui.components.CategoryBubble
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import app.financialgps.domain.InstallmentDraft
import app.financialgps.ui.budgets.AddedBudgetPicker
import app.financialgps.ui.recurring.InstallmentForm
import app.financialgps.ui.recurring.InstallmentFormState
import app.financialgps.ui.recurring.installmentDue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.domain.RuleMatchType
import app.financialgps.domain.MissingCategorySuggestion
import app.financialgps.domain.CategorySuggestionSource
import app.financialgps.domain.CategorySuggestion
import app.financialgps.domain.CategoryRuleDraft
import app.financialgps.domain.CategorizationResult
import app.financialgps.domain.CategorizationInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.widthIn
import app.financialgps.ui.components.FittedNumberText
import app.financialgps.ui.components.SingleLineText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.Category
import app.financialgps.domain.IdrKeypad
import app.financialgps.domain.IdrOperator
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.ui.theme.PresetColorPair
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_microphone
import app.financialgps.resources.ph_arrow_left
import app.financialgps.resources.ph_backspace
import app.financialgps.resources.ph_calculator
import app.financialgps.resources.ph_push_pin
import app.financialgps.resources.ph_scan
import app.financialgps.receipts.ReceiptLightbox
import app.financialgps.receipts.ReceiptReviewContent
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.debts.CounterpartyField
import app.financialgps.ui.debts.DebtDuePicker
import app.financialgps.ui.debts.ExpenseSplit
import app.financialgps.ui.debts.NewLoan
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

private enum class EntryOverlay { CATEGORY, ADMIN_FEE, RECEIPT_SOURCE, DELETE }
private enum class EntryMode(val transaction: TransactionType?) {
    EXPENSE(TransactionType.EXPENSE), INCOME(TransactionType.INCOME), TRANSFER(TransactionType.TRANSFER), DEBT(null)
}

@Composable
internal fun TransactionWizard(
    request: EntryRequest,
    data: FinanceScreenData,
    saving: Boolean,
    saveError: String?,
    onClose: () -> Unit,
    onDelete: (Boolean?) -> Unit,
    onMakeRecurring: (() -> Unit)? = null,
    onBuildRule: (() -> Unit)? = null,
    onEditParent: (Long) -> Unit,
    onViewDebt: (String) -> Unit,
    onViewInstallment: (String) -> Unit,
    onLoan: (NewLoan) -> Unit,
    onScan: (() -> Unit)?,
    onCapture: (() -> Unit)?,
    onVoice: (() -> Unit)? = null,
    onCreateSuggestedCategory: (MissingCategorySuggestion, (Long) -> Unit) -> Unit,
    onCreateRule: (CategoryRuleDraft, () -> Unit) -> Unit,
    onSave: (TransactionDetails, ExpenseSplit?, Boolean, InstallmentDraft?) -> Unit,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val existing = request.prefill ?: request.entry?.details
    val editing = request.entry != null
    val parentId = request.entry?.parentTransactionId
    val linkedDebtId = request.entry?.debtRecordId
    val hasSplit = data.snapshot.debts.any { it.sourceTransactionId == request.entry?.id && request.entry != null }
    val installmentId = request.entry?.let { entry ->
        entry.details.recurringId ?: data.snapshot.recurringSeries.firstOrNull { it.installment?.originTransactionId == entry.id }?.id
    }
    val readOnly = installmentId != null || parentId != null || linkedDebtId != null || data.categories[existing?.categoryId]?.isHidden == true
    val parsed = request.receipt?.parsed
    val template = request.template
    val wide = LocalAppWindowSizeClass.current.isWide
    val initialAmount = existing?.amount ?: template?.amount ?: parsed?.amount ?: request.amount
    var stepTwo by remember(request) { mutableStateOf(editing || (request.prefill != null && !request.startInDebt) || template != null || parsed?.amount != null) }
    var expandedDetails by remember(request) { mutableStateOf(false) }
    var type by remember(request) { mutableStateOf(existing?.type ?: template?.type ?: parsed?.type ?: request.type) }
    var debtMode by remember(request) { mutableStateOf(request.startInDebt) }
    var direction by remember(request) { mutableStateOf(DebtDirection.LEND) }
    var person by remember(request) { mutableStateOf(request.initialSplit?.person.orEmpty()) }
    var due by remember(request) { mutableStateOf<LocalDate?>(null) }
    var pickingDue by remember(request) { mutableStateOf(false) }
    var removeLinkedDebt by remember(request) { mutableStateOf(false) }
    var split by remember(request) { mutableStateOf(request.initialSplit != null) }
    var lentDigits by remember(request) { mutableStateOf(request.initialSplit?.amount?.takeIf { it > 0 }?.toString().orEmpty()) }
    var addedBudget by remember(request) { mutableStateOf(existing?.addedBudgetId) }
    val installments = remember(request) { InstallmentFormState() }
    val wallets = data.entryWallets
    val walletIds = wallets.map { it.id }
    val templates = remember(data) {
        if (data.enabled(app.financialgps.domain.FeatureFlag.TEMPLATES))
            data.snapshot.templates.filter { data.canUseTemplate(it.details) } else emptyList()
    }
    val suppliedSource = existing?.accountId ?: request.source ?: template?.accountId ?: parsed?.accountId
    val suppliedDestination = existing?.toAccountId ?: template?.toAccountId ?: parsed?.toAccountId ?: request.destination
    var entryWallet by remember(request) {
        mutableStateOf(if (suppliedSource == null) defaultSource(data, suppliedDestination, initialAmount)
            else suppliedSource.takeIf { it in walletIds })
    }
    var entryWalletChosen by remember(request) { mutableStateOf(suppliedSource != null || suppliedDestination != null) }
    var route by remember(request) {
        val preferredSource = suppliedSource ?: suppliedDestination?.let { defaultSource(data, it, initialAmount) }
        val suggested = TransferRoute.withDefaults(walletIds, preferredSource, suppliedDestination)
        mutableStateOf(if (parsed?.type == TransactionType.TRANSFER && suppliedDestination == null) suggested.copy(to = null) else suggested)
    }
    var selectedCategory by remember(request) { mutableStateOf(request.category ?: template?.categoryId) }
    var overrideRule by remember(request) { mutableStateOf<CategoryRuleDraft?>(null) }
    val ruleSnackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var keypad by remember(request) { mutableStateOf(IdrKeypad(initialAmount?.toString().orEmpty())) }
    var calculator by remember(request) { mutableStateOf(false) }
    var note by remember(request) { mutableStateOf((existing?.note ?: template?.note ?: parsed?.note).orEmpty()) }
    var merchantPayee by remember(request) {
        mutableStateOf((existing?.title ?: existing?.rawMerchant ?: request.merchant?.alias ?: parsed?.title ?: parsed?.merchantName).orEmpty())
    }
    var recordReceiptFee by remember(request) { mutableStateOf(true) }
    val showReceiptFeeToggle = parsed?.matchedInternal == true && parsed.adminFee > 0L
    var debouncedNote by remember(request) { mutableStateOf(note) }
    LaunchedEffect(note) {
        delay(250)
        debouncedNote = note
    }
    val rawMerchant = existing?.rawMerchant ?: parsed?.merchantName?.takeIf { it.isNotBlank() }
        ?: request.merchant?.let { merchantPayee.trim().ifBlank { null } }
    val originalInstant = remember(request) { existing?.transactionAt ?: parsed?.at ?: Clock.System.now() }
    val originalTime = remember(request) { originalInstant.toLocalDateTime(data.zone) }
    var timestamp by remember(request) { mutableStateOf(originalTime) }
    var showDateTimePicker by remember(request) { mutableStateOf(false) }
    var viewingReceipt by remember(request) { mutableStateOf(false) }
    val receiptBitmap = request.receipt?.image
    var fee by remember(request) { mutableStateOf((existing?.adminFee ?: template?.adminFee ?: parsed?.adminFee)?.takeIf { it > 0L }?.toString().orEmpty()) }
    var validation by remember(request) { mutableStateOf<String?>(null) }
    var overlay by remember(request) {
        mutableStateOf(if (request.openScanner && onCapture != null) EntryOverlay.RECEIPT_SOURCE else null)
    }
    LaunchedEffect(request) {
        if (request.openScanner && onCapture == null) {
            withFrameNanos { }
            onScan?.invoke()
        }
    }
    var focusNote by remember(request) { mutableStateOf(if (template != null && initialAmount != null) 1 else 0) }

    val transfer = !debtMode && type == TransactionType.TRANSFER
    val quickEntry = !wide && !stepTwo && !debtMode && !request.useDetailed && parsed == null && request.stagingId == null
    val amount = keypad.amount()
    val adminFee = if (transfer && recordReceiptFee) feeAmount(fee, amount) else 0L
    val lent = lentDigits.toLongOrNull()
    val useSplit = split && !debtMode && type == TransactionType.EXPENSE && !editing
    val names = data.snapshot.debts.map { it.counterparty }
    val categories = data.snapshot.categories.filter { !it.isHidden && it.type.name == type.name }
    val source = if (transfer) route.from else entryWallet
    val showMerchant = data.enabled(app.financialgps.domain.FeatureFlag.MERCHANTS) || parsed != null || request.stagingId != null
    val merchantTitle = if (showMerchant) merchantPayee.trim().ifBlank { null } else existing?.title
    val categorizationInput = CategorizationInput(type, rawMerchant, debouncedNote, source, amount,
        title = merchantTitle, reviewedReceipt = parsed != null,
        retailItems = parsed?.hasRetailItems == true, toWalletId = route.to.takeIf { transfer },
        transactionAt = timestamp.toInstant(data.zone))
    val rules = data.snapshot.categorization
    val autoCategorize = data.enabled(app.financialgps.domain.FeatureFlag.AUTO_CATEGORIZE)
    val smart = remember(stepTwo, quickEntry, readOnly, hasSplit, categorizationInput, categories, rules, parsed, autoCategorize) {
        if (!autoCategorize || (!stepTwo && !quickEntry) || debtMode || readOnly || hasSplit || transfer) CategorizationResult()
        else SmartCategorizationEngine.evaluate(categorizationInput, categories, rules.userRules, rules.learnedRules).let { result ->
            val key = SmartCategorizationEngine.keyword(categorizationInput)
            val historical = parsed?.historicalCategoryId?.takeIf { id ->
                type == parsed.type && key != null && key !in rules.suppressed && categories.any { it.id == id }
            }
            val remembered = parsed?.rememberedCategoryId?.takeIf { id -> categories.any { it.id == id } }
            when {
                remembered != null && result.primarySuggestion?.source != CategorySuggestionSource.USER_RULE -> {
                    val alternatives = (listOfNotNull(result.primarySuggestion) + result.alternativeSuggestions)
                        .filter { it.categoryId != remembered }.take(2)
                    result.copy(primarySuggestion = CategorySuggestion(remembered, CategorySuggestionSource.LEARNED),
                        alternativeSuggestions = alternatives)
                }
                result.primarySuggestion == null && result.missingCategorySuggestion == null && historical != null ->
                    result.copy(primarySuggestion = CategorySuggestion(historical, CategorySuggestionSource.LEARNED))
                else -> result
            }
        }
    }
    val keyword = remember(categorizationInput) { SmartCategorizationEngine.keyword(categorizationInput) }
    val confirmedCategory = existing?.categoryId?.takeIf { existing.type == type }
    val confirmedKeyword = remember(existing) {
        existing?.let {
            SmartCategorizationEngine.keyword(CategorizationInput(it.type, it.rawMerchant, it.note, it.accountId, it.amount))
        }
    }
    val suggestion = smart.primarySuggestion
    val noteReady = rawMerchant != null || note == debouncedNote
    val autoSelect = selectedCategory == null && suggestion != null && noteReady &&
        (confirmedCategory == null || keyword != confirmedKeyword)
    val recentCategory = remember(data, source, type, quickEntry, transfer) {
        if (quickEntry && !transfer && source != null) data.recentEntry(type, wallet = source)?.details?.categoryId else null
    }
    val category = (selectedCategory ?: (if (autoSelect) suggestion?.categoryId else confirmedCategory ?: recentCategory))
        ?.takeIf { id -> categories.any { it.id == id } }
    val activeOverride = overrideRule?.takeIf { it.categoryId == selectedCategory &&
        SmartCategorizationEngine.normalizeKeyword(it.keyword) == keyword &&
        noteReady }
    val eligibleInstallments = request.stagingId == null && !editing && !debtMode && type == TransactionType.EXPENSE && !useSplit &&
        data.accounts[source]?.details?.group == app.financialgps.domain.AccountGroup.CREDIT_CARD
    val suggestDue = installmentDue(data.accounts[source], maxOf(data.today, timestamp.date))
    val installment = if (eligibleInstallments && installments.enabled) installments.draft(amount, suggestDue, timestamp.date, data.accounts[source]) else null
    val installmentRequired = eligibleInstallments && installments.enabled
    val activeDetails = useSplit || installmentRequired || (transfer && fee.isNotBlank())
    val showDetails = stepTwo || quickEntry && (expandedDetails || activeDetails)
    val validRoute = if (transfer) route.isComplete(walletIds) else source in walletIds
    val transferSummary = transfer && stepTwo && !editing && parsed == null && template == null
    val title = when {
        readOnly -> "Transaction Details"
        editing -> "Edit Transaction"
        else -> "New Transaction"
    }

    fun changeType(value: TransactionType) {
        if (value == type) return
        type = value
        installments.reset()
        addedBudget = null
        if (selectedCategory != null && data.categories[selectedCategory]?.type?.name != value.name) {
            selectedCategory = null
            validation = "Choose a category for the new transaction type."
        }
        overrideRule = null
    }

    fun chooseCategory(id: Long) {
        val suggested = smart.primarySuggestion?.categoryId
        val label = rawMerchant ?: categorizationInput.title?.takeIf(String::isNotBlank) ?: debouncedNote
        overrideRule = if (suggested != null && suggested != id && keyword != null &&
            data.categories[id]?.isSystem == false && noteReady) {
            CategoryRuleDraft(label, id, RuleMatchType.EXACT)
        } else null
        selectedCategory = id
        if (!entryWalletChosen) entryWallet = data.recentWallet(id) ?: defaultSource(data, null, null)
        overlay = null
        if (!editing && !quickEntry) focusNote++
    }

    fun save() {
        val at = if (timestamp == originalTime) originalInstant else timestamp.toInstant(data.zone)
        if (debtMode) {
            onLoan(NewLoan(direction, person, checkNotNull(amount), checkNotNull(source), at, due, note.ifBlank { null }))
            return
        }
        validation = null
        onSave(
            TransactionDetails(
                type, checkNotNull(amount), checkNotNull(source),
                toAccountId = route.to.takeIf { transfer }, categoryId = category.takeUnless { transfer },
                note = note.trim().ifEmpty { null }, transactionAt = at, adminFee = checkNotNull(adminFee),
                rawMerchant = rawMerchant, title = merchantTitle,
                excludeFromBudget = existing?.excludeFromBudget == true,
                addedBudgetId = if (!data.enabled(app.financialgps.domain.FeatureFlag.BUDGETS)) existing?.addedBudgetId
                else addedBudget.takeIf { type == TransactionType.EXPENSE && data.snapshot.addedBudgets.any {
                    budget -> budget.id == addedBudget && budget.includes(timestamp.date)
                } },
            ),
            if (useSplit) ExpenseSplit(person, checkNotNull(lent)) else null,
            selectedCategory == null && (autoSelect || recentCategory == null),
            installment,
        )
    }

    val amountFocus = remember { FocusRequester() }
    fun toggleCalculator() {
        if (calculator && keypad.expression.isNotEmpty()) {
            val result = amount
            if (result == null) {
                validation = "Finish the calculation with a positive amount."
                return
            }
            keypad = IdrKeypad(result.toString())
        }
        validation = null
        calculator = !calculator
    }

    AdaptiveSheetOrDialog(true, onDismissRequest = {
        if (!saving) {
            if (viewingReceipt) viewingReceipt = false
            else if (overlay != null) overlay = null else onClose()
        }
    }, paneLabel = title, bottomPadding = AppSpacing.lg, fullscreenOverlay = if (viewingReceipt && receiptBitmap != null) ({
        ReceiptLightbox(receiptBitmap) { viewingReceipt = false }
    }) else null) {
        if (readOnly && existing != null) {
            ScreenHeader(title) {
                if (onVoice != null && !stepTwo) HeaderButton(Res.drawable.ph_microphone, "Voice entry", onVoice)
                HeaderButton(Res.drawable.ph_x, "Close", onClose)
            }
            FinanceCard(Modifier.fillMaxWidth()) {
                Text(
                    when {
                        installmentId != null -> if (existing.recurringId == null) "Installment purchase" else "Installment payment"
                        parentId != null -> "Added automatically from a transfer"
                        linkedDebtId != null -> "Borrow & Lend"
                        else -> data.categories[existing.categoryId]?.name?.categoryDisplayName().orEmpty()
                    },
                    style = typography.titleMd,
                )
                SingleLineText(data.accounts[existing.accountId]?.details?.name.orEmpty(), style = typography.bodyMd)
                PrivacyAmountText(
                    if (existing.type == TransactionType.EXPENSE) -existing.amount else existing.amount,
                    masked = false, style = typography.headlineLg, showPlus = true,
                )
                SingleLineText(timestamp.transactionDateTimeLabel(data.today), style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
            }
            if (installmentId != null && data.snapshot.recurringSeries.any { it.id == installmentId }) {
                PrimaryButton("View Installment Plan", { onViewInstallment(installmentId) }, Modifier.fillMaxWidth())
            } else if (parentId != null && installmentId == null) {
                PrimaryButton("Edit Transfer", { onEditParent(parentId) }, Modifier.fillMaxWidth())
            }
            if (linkedDebtId != null) PrimaryButton("View Debt Record", { onViewDebt(linkedDebtId) }, Modifier.fillMaxWidth())
            return@AdaptiveSheetOrDialog
        }

        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val focusRequester = remember { FocusRequester() }
        val openDateTimePicker = {
            keyboard?.hide()
            focusManager.clearFocus()
            showDateTimePicker = true
        }
        LaunchedEffect(wide, stepTwo, calculator, overlay, viewingReceipt) {
            if (wide && !stepTwo && !calculator && overlay == null && !viewingReceipt) {
                withFrameNanos { }
                amountFocus.requestFocus()
            }
        }
        LaunchedEffect(focusNote, stepTwo, overlay) {
            if (focusNote > 0 && stepTwo && overlay == null && !editing && !debtMode) {
                withFrameNanos { }
                if (focusRequester.requestFocus()) keyboard?.show()
                focusNote = 0
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().wrapContentHeight()) {
            val keypadHeight = minOf(200.dp, maxHeight * if (transfer) 0.26f else 0.45f)
            Box(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().then(if (overlay != null) Modifier.semantics { hideFromAccessibility() } else Modifier),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                        if (stepTwo && !editing) HeaderButton(Res.drawable.ph_arrow_left, "Previous step") {
                            if (!saving) {
                                keyboard?.hide()
                                focusManager.clearFocus()
                                stepTwo = false
                                validation = null
                            }
                        }
                        SingleLineText(title, Modifier.weight(1f).padding(end = AppSpacing.md), style = typography.titleMd)
                        if (editing) DeleteHeaderButton("Delete transaction", enabled = !saving) {
                            keyboard?.hide()
                            focusManager.clearFocus()
                            removeLinkedDebt = false
                            overlay = EntryOverlay.DELETE
                        } else if (!quickEntry) SingleLineText(
                            if (stepTwo) "Step 2 of 2" else "Step 1 of 2",
                            color = colors.onSurfaceVariant, style = typography.labelSm.tabularNumerals(),
                        )
                        HeaderButton(Res.drawable.ph_x, "Close") { if (!saving) onClose() }
                    }

                    key(stepTwo) {
                        Column(
                            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                        ) {
                            request.receipt?.let { review ->
                                ReceiptReviewContent(review, review.parsed.amount == null && amount == null) {
                                    keyboard?.hide()
                                    focusManager.clearFocus()
                                    viewingReceipt = true
                                }
                            }
                            if (request.imageUnavailable) SetupError("Couldn't open the image. Select another receipt or enter the amount manually.")
                            if (request.reviewedDuplicates.isNotEmpty()) {
                                Text("A similar payment already exists. Save only if this is a separate payment.", style = typography.bodySm)
                            }
                            if (editing && existing?.excludeFromBudget == true) FinanceBadge("Excluded from budget")
                            if (onBuildRule != null) {
                                SecondaryAction("Create Rule from Transaction", onBuildRule, Modifier.fillMaxWidth(), enabled = !saving)
                            }
                            if (editing && onMakeRecurring != null) {
                                SecondaryAction("Make Recurring", onMakeRecurring, Modifier.fillMaxWidth(), enabled = !saving)
                            }
                            if (!stepTwo || editing || parsed != null) {
                                val mode = if (debtMode) EntryMode.DEBT else EntryMode.valueOf(type.name)
                                val modes = if (editing || request.stagingId != null || !data.enabled(app.financialgps.domain.FeatureFlag.DEBT)) EntryMode.entries.filter { it.transaction != null } else EntryMode.entries
                                SegmentedPillRow(modes, mode, { chosen ->
                                    debtMode = chosen.transaction == null
                                    chosen.transaction?.let(::changeType)
                                }, { it.transaction?.label() ?: "Debt" }, Modifier.fillMaxWidth(), "Transaction type", !saving && !hasSplit,
                                    selectedColors = { option, palette ->
                                        when (option) {
                                            EntryMode.EXPENSE -> PresetColorPair(palette.onErrorContainer, palette.errorContainer)
                                            EntryMode.INCOME -> PresetColorPair(palette.onSuccessContainer, palette.successContainer)
                                            EntryMode.TRANSFER -> PresetColorPair(palette.onTransferContainer, palette.transferContainer)
                                            EntryMode.DEBT -> PresetColorPair(palette.onPrimaryContainer, palette.primaryContainer)
                                        }
                                    },
                                )
                            }
                            if (!stepTwo) {
                                if (onScan != null || templates.isNotEmpty()) LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                                ) {
                                    if (onScan != null) item {
                                        SecondaryAction("Scan Receipt", {
                                            if (onCapture != null) overlay = EntryOverlay.RECEIPT_SOURCE else onScan()
                                        }, icon = Res.drawable.ph_scan, enabled = !saving)
                                    }
                                    items(templates, key = { it.id }) { template ->
                                        SecondaryAction(template.details.name, {
                                            val values = template.details
                                            if (request.isContextual && values.type != type) {
                                                validation = "This template uses a different transaction type."
                                                return@SecondaryAction
                                            }
                                            debtMode = false
                                            changeType(values.type)
                                            fee = values.adminFee.takeIf { it > 0L }?.toString().orEmpty()
                                            val templateTransfer = values.type == TransactionType.TRANSFER
                                            if (templateTransfer) {
                                                route = TransferRoute.withDefaults(walletIds, values.accountId, values.toAccountId)
                                            } else {
                                                if (!entryWalletChosen) entryWallet = values.accountId
                                                entryWalletChosen = true
                                            }
                                            if (selectedCategory == null) selectedCategory = values.categoryId
                                            overrideRule = null
                                            if (keypad.digits.isEmpty() && keypad.expression.isEmpty()) keypad = IdrKeypad(values.amount?.toString().orEmpty())
                                            if (note.isBlank()) note = values.note.orEmpty()
                                            validation = null
                                            // A transfer summary requires an amount and a complete route.
                                            stepTwo = !templateTransfer || (values.amount != null && route.isComplete(walletIds))
                                            if (stepTwo) focusNote++
                                        }, Modifier.widthIn(max = 140.dp), icon = Res.drawable.ph_push_pin, enabled = !saving)
                                    }
                                }
                                if (debtMode) SegmentedPillRow(
                                    DebtDirection.entries, direction, { direction = it },
                                    { if (it == DebtDirection.LEND) "I Lent" else "I Borrowed" },
                                    groupLabel = "Debt direction", enabled = !saving,
                                )
                            }
                            FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = AppSpacing.xs) {
                                if (!stepTwo) {
                                    if (wide) {
                                        RupiahField("Amount", keypad.digits, { keypad = IdrKeypad(it) }, !saving,
                                            modifier = Modifier.focusRequester(amountFocus))
                                    } else {
                                        KeypadAmount(keypad, calculator, !saving, ::toggleCalculator)
                                    }
                                    FormDivider()
                                }

                                when {
                                    transferSummary -> TransferSummaryCard(
                                        data.accounts[route.from], data.accounts[route.to], amount,
                                        timestamp.transactionDateTimeLabel(data.today), !saving, openDateTimePicker,
                                    )
                                    transfer -> TransferRouteCard(
                                        data.accounts[route.from], data.accounts[route.to], wallets,
                                        onSource = { route = route.selectFrom(it) },
                                        onDestination = { route = route.selectTo(it) },
                                        onSwap = { route = route.swap() },
                                        canSwap = validRoute,
                                        enabled = !saving,
                                    )
                                    else -> {
                                        val label = when {
                                            !debtMode -> "Wallet"
                                            direction == DebtDirection.LEND -> "From Wallet"
                                            else -> "To Wallet"
                                        }
                                        WalletPickerRow(label, data.accounts[entryWallet]?.takeUnless { it.isArchived }, wallets, {
                                            entryWallet = it
                                            entryWalletChosen = true
                                        }, !saving && !hasSplit)
                                        if ((stepTwo || quickEntry) && !debtMode) {
                                            FormDivider()
                                            SelectionRow("Category", data.categories[category]?.name?.categoryDisplayName(), !saving && !hasSplit,
                                                leading = { data.categories[category]?.let { CategoryBubble(it) }
                                                    ?: PastelIconBubble(Res.drawable.ph_tag, colors.primary) }) {
                                                keyboard?.hide()
                                                focusManager.clearFocus()
                                                overlay = EntryOverlay.CATEGORY
                                            }
                                            SmartCategoryOptions(
                                                smart, data.categories, category, autoSelect,
                                                activeOverride?.let { rule ->
                                                    data.categories[rule.categoryId]?.let {
                                                        "Always use ${it.name.categoryDisplayName()} for \"${rule.keyword.trim()}\""
                                                    }
                                                },
                                                !saving && !hasSplit, ::chooseCategory,
                                                add = { missing ->
                                                    onCreateSuggestedCategory(missing) { id ->
                                                        selectedCategory = id
                                                        overrideRule = null
                                                    }
                                                },
                                                saveRule = {
                                                    activeOverride?.let { rule ->
                                                        onCreateRule(rule) {
                                                            overrideRule = null
                                                            scope.launch { ruleSnackbar.showSnackbar("Rule saved") }
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }

                                if (quickEntry && !activeDetails) {
                                    TextButton(onClick = { expandedDetails = !expandedDetails }, enabled = !saving) {
                                        Text(if (expandedDetails) "Hide details" else "More details")
                                    }
                                }

                                if (showDetails && !debtMode && type == TransactionType.EXPENSE) {
                                    if (data.enabled(app.financialgps.domain.FeatureFlag.BUDGETS)) {
                                        AddedBudgetPicker(data, timestamp.toInstant(data.zone), addedBudget, !saving) { addedBudget = it }
                                    }
                                    if (eligibleInstallments) InstallmentForm(installments, amount, suggestDue, data.today, saving)
                                }

                                if (transfer && !stepTwo && !quickEntry) {
                                    FormDivider()
                                    SelectionRow("Transfer Fee", adminFee?.formatIdr() ?: "Check amount", !saving, isAmount = adminFee != null) {
                                        overlay = EntryOverlay.ADMIN_FEE
                                    }
                                    val wallet = data.accounts[route.from]?.details?.name
                                    if (adminFee != null && adminFee > 0L && wallet != null) {
                                        Text("Total deducted from $wallet: ${((amount ?: 0L) + adminFee).formatIdr()}",
                                            style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                if (showDetails) {
                                    FormDivider()
                                    if (debtMode) {
                                        if (parsed != null) SegmentedPillRow(
                                            DebtDirection.entries, direction, { direction = it },
                                            { if (it == DebtDirection.LEND) "I Lent" else "I Borrowed" },
                                            groupLabel = "Debt direction", enabled = !saving,
                                        )
                                        CounterpartyField(person, { person = it }, names, !saving)
                                        FormDivider()
                                        SelectionRow("Due date", due?.let { "${it.shortLabel()} ${it.year}" } ?: "Add date", !saving) {
                                            keyboard?.hide()
                                            focusManager.clearFocus()
                                            pickingDue = true
                                        }
                                        FormDivider()
                                    }
                                    if (stepTwo && !transferSummary && (!debtMode || parsed != null)) {
                                        RupiahField("Amount", keypad.digits, { keypad = IdrKeypad(it) }, !saving)
                                    }
                                    if (!debtMode && showMerchant) MerchantPayeeField(merchantPayee, { merchantPayee = it }, !saving)
                                    DescriptionField(note, { note = it }, data, !saving,
                                        if (editing || debtMode) Modifier else Modifier.focusRequester(focusRequester))
                                    if (!transferSummary) {
                                        FormDivider()
                                        SelectionRow("Date & time", timestamp.transactionDateTimeLabel(data.today), !saving, onClick = openDateTimePicker)
                                    }
                                    if (transfer) {
                                        FormDivider()
                                        if (showReceiptFeeToggle) {
                                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                                .toggleable(recordReceiptFee, enabled = !saving, role = Role.Checkbox) { recordReceiptFee = it },
                                                verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(recordReceiptFee, onCheckedChange = null, enabled = !saving)
                                                Text("Record admin fee (${(fee.toLongOrNull() ?: 0L).formatIdr()}) separately",
                                                    Modifier.weight(1f).padding(start = AppSpacing.sm), style = typography.bodySm)
                                            }
                                        }
                                        if (recordReceiptFee) AdminFeeFields(fee, { fee = it }, amount,
                                            data.accounts[route.from]?.details?.name, !saving)
                                    }
                                    if (data.enabled(app.financialgps.domain.FeatureFlag.DEBT) && !debtMode && !editing &&
                                        type == TransactionType.EXPENSE && !installmentRequired) {
                                        FormDivider()
                                        Row(
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(AppShapes.md)
                                                .toggleable(split, enabled = !saving, role = Role.Switch) { enabled ->
                                                    split = enabled
                                                    if (enabled && lentDigits.isEmpty()) lentDigits = amount?.toString().orEmpty()
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
                                                SingleLineText("Split bill", style = typography.labelLg)
                                                Text("Track what others owe you", style = typography.bodySm, color = colors.onSurfaceVariant)
                                            }
                                            Switch(split, onCheckedChange = null, enabled = !saving)
                                        }
                                        if (split) {
                                            CounterpartyField(person, { person = it }, names, !saving)
                                            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.Bottom) {
                                                Box(Modifier.weight(1f)) {
                                                    RupiahField("Lent amount", lentDigits, { lentDigits = it }, !saving)
                                                }
                                                SecondaryAction("50%", { lentDigits = amount?.let { (it / 2).coerceAtLeast(1).toString() }.orEmpty() },
                                                    enabled = !saving && amount != null)
                                            }
                                            if (amount != null && lent != null && lent in 1..amount) {
                                                FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.sm, containerColor = colors.surfaceContainerLow) {
                                                    val amounts = listOf(
                                                        "Your Expense" to (amount - lent),
                                                        "Lent to ${person.trim().ifEmpty { "others" }}" to lent,
                                                    )
                                                    for ((label, value) in amounts) {
                                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                            SingleLineText(label, Modifier.weight(0.52f).padding(end = AppSpacing.md), style = typography.bodySm)
                                                            PrivacyAmountText(value, false, Modifier.weight(0.48f),
                                                                style = typography.bodySm, textAlign = TextAlign.End)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            (validation ?: saveError?.takeUnless { overlay == EntryOverlay.DELETE })?.let { SetupError(it) }
                        }
                    }

                    PrimaryButton(
                        when {
                            !stepTwo && !quickEntry -> "Next"
                            saving -> "Saving…"
                            request.reviewedDuplicates.isNotEmpty() -> "Save as separate payment"
                            editing -> "Save Changes"
                            debtMode -> "Save Record"
                            else -> "Save Transaction"
                        },
                        onClick = {
                            if (stepTwo || quickEntry) save() else {
                                keypad = IdrKeypad(checkNotNull(amount).toString())
                                stepTwo = true
                                validation = null
                                if (!debtMode) focusNote++
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving && amount != null && validRoute && (!stepTwo && !quickEntry ||
                            (adminFee != null && when {
                                debtMode -> person.isNotBlank()
                                transfer -> true
                                else -> categories.any { it.id == category } && (!installmentRequired || installment != null) &&
                                    (!useSplit || (person.isNotBlank() && lent != null && lent in 1..amount))
                            })),
                    )
                    if (!stepTwo && !wide) {
                        TransactionKeypad(calculator, !saving, Modifier.height(keypadHeight)) { key ->
                            validation = null
                            when (key) {
                                "⌫" -> keypad = keypad.backspace()
                                "=" -> {
                                    val result = keypad.amount()
                                    if (result == null) validation = "Enter a calculation with a positive result."
                                    else keypad = IdrKeypad(result.toString())
                                }
                                else -> {
                                    val operator = IdrOperator.entries.firstOrNull { it.symbol == key }
                                    keypad = if (operator != null) keypad.operator(operator) else keypad.digit(key)
                                }
                            }
                        }
                    }
                }

                SnackbarHost(ruleSnackbar, Modifier.align(Alignment.TopCenter))
                when (overlay) {
                    EntryOverlay.CATEGORY -> EntryPopup("Choose a category", { overlay = null }) {
                        if (categories.isEmpty()) Text("Add a ${type.label().lowercase()} category in More first.", style = typography.bodyMd)
                        CategoryChoices(categories, selected = category) { option -> chooseCategory(option.id) }
                    }
                    EntryOverlay.RECEIPT_SOURCE -> EntryPopup("Scan Receipt", { overlay = null }) {
                        PrimaryButton("Gallery", {
                            overlay = null
                            onScan?.invoke()
                        }, Modifier.fillMaxWidth())
                        SecondaryAction("Camera", {
                            overlay = null
                            onCapture?.invoke()
                        }, Modifier.fillMaxWidth())
                    }
                    EntryOverlay.ADMIN_FEE -> EntryPopup("Transfer Fee", { overlay = null }) {
                        AdminFeeFields(fee, { fee = it }, amount, data.accounts[route.from]?.details?.name, !saving)
                        PrimaryButton("Done", { overlay = null }, Modifier.fillMaxWidth(), enabled = adminFee != null)
                    }
                    EntryOverlay.DELETE -> EntryPopup("Delete Transaction?", { if (!saving) overlay = null }) {
                        Text("Deleting this transaction updates the affected Wallet balances.", style = typography.bodyMd)
                        saveError?.let { SetupError(it) }
                        if (hasSplit) {
                            Text("What should happen to the linked debt and its payments?", style = typography.bodyMd)
                            SegmentedPillRow(listOf(false, true), removeLinkedDebt, { removeLinkedDebt = it },
                                { if (it) "Delete debt" else "Keep debt" }, groupLabel = "Linked debt", enabled = !saving)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                            SecondaryAction("Cancel", { overlay = null }, Modifier.weight(1f), enabled = !saving)
                            DestructiveButton("Delete", { onDelete(removeLinkedDebt.takeIf { hasSplit }) }, Modifier.weight(1f), enabled = !saving)
                        }
                    }
                    null -> Unit
                }
            }
        }
        if (pickingDue) DebtDuePicker(due, data.today, { pickingDue = false }) {
            due = it
            pickingDue = false
        }
        if (showDateTimePicker) TransactionDateTimePicker(
            timestamp, data.today, data.zone,
            onDismiss = { showDateTimePicker = false },
            onConfirm = {
                timestamp = it
                showDateTimePicker = false
            },
        )
    }
}

@Composable
private fun BoxScope.EntryPopup(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAppColors.current
    Box(Modifier.matchParentSize().background(colors.scrim).clickable(
        interactionSource = null, indication = null, onClickLabel = "Dismiss $title", onClick = onClose,
    ))
    Surface(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().semantics { paneTitle = title },
        shape = AppShapes.sheet, color = colors.surfaceContainer,
    ) {
        Column(
            Modifier.padding(AppSpacing.lg).heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SingleLineText(title, Modifier.weight(1f).padding(end = AppSpacing.md), style = LocalAppTypography.current.titleMd)
                HeaderButton(Res.drawable.ph_x, "Close $title", onClose)
            }
            content()
        }
    }
}

@Composable
private fun CategoryChoices(categories: List<Category>, selected: Long?, onClick: (Category) -> Unit) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        categories.forEach { category ->
            val checked = selected == category.id
            val fill = if (checked) colors.primaryContainer else colors.surfaceContainerLow
            val ink = if (checked) colors.onPrimaryContainer else colors.onSurface
            Row(
                Modifier.fillMaxWidth(0.48f).clip(AppShapes.md).background(fill)
                    .clickable(role = Role.Button) { onClick(category) }
                    .semantics { this.selected = checked }.heightIn(min = 48.dp).padding(AppSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                CategoryBubble(category)
                SingleLineText(category.name.categoryDisplayName(), Modifier.weight(1f), style = typography.labelMd, color = ink)
            }
        }
    }
}

@Composable
private fun DescriptionField(
    note: String,
    onNote: (String) -> Unit,
    data: FinanceScreenData,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    var focused by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    val suggestions = remember(note, data, focused, changed) {
        if (!focused || !changed || note.isBlank()) emptyList() else data.snapshot.ledger.asSequence()
            .filter { data.categories[it.details.categoryId]?.isHidden != true }
            .mapNotNull { it.details.note?.trim() }
            .filter { !it.equals(note.trim(), ignoreCase = true) && it.contains(note.trim(), ignoreCase = true) }
            .distinctBy { it.lowercase() }.take(3).toList()
    }
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        FieldLabel("Note")
        WalletTextField(note, {
            changed = true
            onNote(it)
        }, "Note", modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }, "Optional", enabled,
            clearable = true,
        )
        suggestions.forEach { suggestion ->
            SingleLineText(
                suggestion, Modifier.fillMaxWidth().clip(AppShapes.md).background(colors.surfaceContainer)
                    .clickable(enabled = enabled) { onNote(suggestion); changed = false }.padding(AppSpacing.md),
                style = LocalAppTypography.current.bodySm,
            )
        }
    }
}

@Composable
private fun KeypadAmount(keypad: IdrKeypad, calculator: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.sm, spacing = AppSpacing.xs) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
                FieldLabel("Amount")
                val display = if (keypad.expression.isEmpty()) {
                    (keypad.digits.toLongOrNull() ?: 0L).formatIdr()
                } else buildString {
                    append("Rp ")
                    keypad.expression.forEach { (value, operator) ->
                        append(value.formatIdr().removePrefix("Rp "))
                        append(" ${operator.symbol} ")
                    }
                    keypad.digits.toLongOrNull()?.let { append(it.formatIdr().removePrefix("Rp ")) }
                }
                FittedNumberText(display, style = typography.titleMd, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Amount $display" })
            }
            SecondaryAction(if (calculator) "Calculator on" else "Calculator off", onToggle, icon = Res.drawable.ph_calculator, enabled = enabled)
        }
        val result = if (keypad.expression.isEmpty()) null else keypad.amount()
        if (result != null) FittedNumberText("= ${result.formatIdr()}", Modifier.fillMaxWidth(), style = typography.labelMd, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun TransactionKeypad(calculator: Boolean, enabled: Boolean, modifier: Modifier, onKey: (String) -> Unit) {
    val keys = if (calculator) listOf(
        listOf("1", "2", "3", "÷"), listOf("4", "5", "6", "×"),
        listOf("7", "8", "9", "−"), listOf("0", "⌫", "=", "+"),
    ) else listOf(
        listOf("1", "2", "3"), listOf("4", "5", "6"),
        listOf("7", "8", "9"), listOf("000", "0", "⌫"),
    )
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        keys.forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                row.forEach { key ->
                    val special = key == "=" || IdrOperator.entries.any { it.symbol == key }
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(AppShapes.sm)
                            .background(if (special) colors.primaryContainer else colors.surfaceContainerLow)
                            .clickable(enabled = enabled, role = Role.Button) { onKey(key) }
                            .semantics { if (key == "⌫") contentDescription = "Backspace" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (key == "⌫") FinanceIcon(Res.drawable.ph_backspace, 20.dp, colors.onSurfaceVariant)
                        else SingleLineText(key, style = typography.titleMd.tabularNumerals(), color = if (special) colors.onPrimaryContainer else colors.onSurface)
                    }
                }
            }
        }
    }
}

private fun FinanceScreenData.recentWallet(category: Long? = null): Long? = recentEntry(category = category)?.details?.accountId

private fun defaultSource(data: FinanceScreenData, except: Long?, amount: Long?): Long? {
    if (except != null) {
        val other = data.activeAccounts.filter { it.id != except }
        val funding = other.filter { it.details.group != AccountGroup.CREDIT_CARD }
        return (
            funding.firstOrNull { !it.details.isExcluded && it.balance >= (amount ?: 0L) }
                ?: funding.firstOrNull { it.balance >= (amount ?: 0L) }
                ?: funding.firstOrNull()
                ?: other.firstOrNull()
            )?.id
    }
    return data.defaultTransactionWallet ?: data.recentWallet() ?: data.activeAccounts.firstOrNull()?.id
}

