package app.financialgps.ui.transactions

import app.financialgps.domain.InstallmentDraft
import app.financialgps.ui.budgets.AddedBudgetPicker
import app.financialgps.ui.recurring.InstallmentForm
import app.financialgps.ui.recurring.InstallmentFormState
import app.financialgps.ui.recurring.installmentDue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.financialgps.data.isOrdinaryLedgerEntry
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_microphone
import app.financialgps.receipts.trackReceiptTextInput
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.navigation.RegisterWorkspaceModal
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

internal fun EntryRequest.useKeyboardForm(data: FinanceScreenData): Boolean =
    !useDetailed && !startInDebt && !openScanner && !imageUnavailable && receipt == null &&
        (entry == null || (isOrdinaryLedgerEntry(entry, data.categories[entry.details.categoryId]) &&
            data.snapshot.debts.none { it.sourceTransactionId == entry.id }))

@Composable
internal fun KeyboardTransactionDialog(
    request: EntryRequest, data: FinanceScreenData, busy: Boolean, error: String?, onClose: () -> Unit,
    onDetailed: (EntryRequest) -> Unit, onScan: (() -> Unit)?,
    onBuildRule: (() -> Unit)? = null,
    onVoice: (() -> Unit)? = null,
    onSave: (TransactionDetails, Boolean, Boolean, InstallmentDraft?, () -> Unit) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    val existing = request.entry?.details ?: request.prefill
    val template = request.template
    val editing = request.entry != null
    val heading = if (editing) "Edit Transaction" else "New Transaction"
    val wallets = data.entryWallets
    val walletIds = wallets.map { it.id }
    val defaultSource = existing?.accountId ?: request.source ?: template?.accountId
        ?: data.defaultTransactionWallet ?: data.recentEntry()?.details?.accountId
    val defaultDestination = existing?.toAccountId ?: template?.toAccountId ?: request.destination
    val initialTime = remember(request) { (existing?.transactionAt ?: Clock.System.now()).toLocalDateTime(data.zone) }
    var kind by remember(request) { mutableStateOf(existing?.type ?: template?.type ?: request.type) }
    var digits by remember(request) { mutableStateOf((existing?.amount ?: template?.amount ?: request.amount)?.toString().orEmpty()) }
    var merchant by remember(request) { mutableStateOf((existing?.title ?: existing?.rawMerchant ?: request.merchant?.alias).orEmpty()) }
    var notes by remember(request) { mutableStateOf((existing?.note ?: template?.note).orEmpty()) }
    var category by remember(request) { mutableStateOf(existing?.categoryId ?: request.category ?: template?.categoryId) }
    var route by remember(request) { mutableStateOf(TransferRoute.withDefaults(walletIds, defaultSource, defaultDestination)) }
    var at by remember(request) { mutableStateOf(initialTime) }
    var fee by remember(request) { mutableStateOf((existing?.adminFee ?: template?.adminFee)?.takeIf { it > 0 }?.toString().orEmpty()) }
    var addedBudget by remember(request) { mutableStateOf(existing?.addedBudgetId) }
    val installments = remember(request) { InstallmentFormState() }
    var pickingDate by remember { mutableStateOf(false) }
    var notesFocused by remember { mutableStateOf(false) }
    var pickerClaimsEnter by remember { mutableStateOf(false) }
    var batchMessage by remember { mutableStateOf<String?>(null) }
    var amountFocusRequest by remember { mutableIntStateOf(0) }
    val amountFocus = remember { FocusRequester() }
    val amount = digits.toLongOrNull()?.takeIf { it > 0 }
    val transfer = kind == TransactionType.TRANSFER
    val categories = data.snapshot.categories.filter { !it.isHidden && it.type.name == kind.name }
    val rules = data.snapshot.categorization
    val showMerchant = data.enabled(app.financialgps.domain.FeatureFlag.MERCHANTS)
    val input = CategorizationInput(kind, existing?.rawMerchant,
        notes, route.from, amount, title = merchant.trim().takeIf(String::isNotBlank),
        toWalletId = route.to.takeIf { transfer }, transactionAt = at.toInstant(data.zone))
    val autoCategorize = data.enabled(app.financialgps.domain.FeatureFlag.AUTO_CATEGORIZE)
    val suggestion = remember(input, categories, rules, autoCategorize) {
        if (autoCategorize) SmartCategorizationEngine.evaluate(input, categories, rules.userRules, rules.learnedRules).primarySuggestion
        else null
    }
    val selectedCategory = (category ?: suggestion?.categoryId).takeIf { id -> categories.any { it.id == id } }
    val feeValue = if (!transfer || fee.isBlank()) 0L else fee.toLongOrNull()
    val canUseInstallment = !editing && kind == TransactionType.EXPENSE &&
        data.accounts[route.from]?.details?.group == app.financialgps.domain.AccountGroup.CREDIT_CARD
    val defaultDue = installmentDue(data.accounts[route.from], maxOf(at.date, data.today))
    val installment = if (canUseInstallment && installments.enabled) installments.draft(amount, defaultDue, at.date, data.accounts[route.from]) else null
    val valid = (!canUseInstallment || !installments.enabled || installment != null) && amount != null && route.from in walletIds && feeValue != null && feeValue <= Long.MAX_VALUE - amount &&
        (if (transfer) route.isComplete(walletIds) else selectedCategory != null)
    fun details(): TransactionDetails = TransactionDetails(
        kind, requireNotNull(amount), requireNotNull(route.from), route.to.takeIf { transfer },
        selectedCategory.takeUnless { transfer }, notes.trim().ifBlank { null }, at.toInstant(data.zone), requireNotNull(feeValue),
        rawMerchant = existing?.rawMerchant ?: request.merchant?.let { merchant.trim().ifBlank { null } }, spendingTag = existing?.spendingTag.takeIf { kind == TransactionType.EXPENSE },
        title = if (showMerchant) merchant.trim().ifBlank { null } else existing?.title, excludeFromBudget = existing?.excludeFromBudget == true,
        addedBudgetId = if (!data.enabled(app.financialgps.domain.FeatureFlag.BUDGETS)) existing?.addedBudgetId
        else addedBudget.takeIf { kind == TransactionType.EXPENSE && data.snapshot.addedBudgets.any {
            budget -> budget.id == addedBudget && budget.includes(at.date)
        } },
    )
    fun save(another: Boolean) {
        if (busy || !valid) return
        val row = details()
        val keepOpen = another && !editing && !request.isContextual
        onSave(row, keepOpen, category == null, installment) {
            if (keepOpen) {
                digits = ""
                merchant = ""
                notes = ""
                fee = ""
                category = null
                addedBudget = null
                installments.reset()
                batchMessage = "Saved · Ready for next"
                amountFocusRequest++
            }
        }
    }
    fun advanced(debt: Boolean = false) {
        onDetailed(request.copy(type = kind, source = route.from, destination = route.to.takeIf { transfer },
            amount = amount, useDetailed = true, startInDebt = debt, prefill = if (valid && !debt) details() else existing))
    }
    LaunchedEffect(request, amountFocusRequest) {
        withFrameNanos { }
        amountFocus.requestFocus()
    }

    AdaptiveSheetOrDialog(true, { if (!busy) onClose() }, paneLabel = heading, centeredWidth = 540.dp,
        bottomPadding = 16.dp, autofocusContent = true,
        onPreviewKey = { event ->
            val enter = event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)
            val batch = event.isCtrlPressed || event.isMetaPressed
            if (enter && !event.isAltPressed && !pickingDate && (batch || (!notesFocused && !pickerClaimsEnter))) {
                save(batch)
                true
            } else false
        }) {
        ScreenHeader(heading, back = if (busy) null else onClose) {
            if (onVoice != null && !busy && !editing) HeaderButton(Res.drawable.ph_microphone, "Voice entry", onVoice)
        }
        val options = TransactionType.entries
        SegmentedPillRow(options, kind, { kind = it; category = null }, TransactionType::label,
            groupLabel = "Transaction type", enabled = !busy)
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing && existing?.excludeFromBudget == true) FinanceBadge("Excluded from budget")
            if (onBuildRule != null) SecondaryAction("Create Rule from Transaction", onBuildRule, Modifier.fillMaxWidth(), enabled = !busy)
            RupiahField("Amount", digits, { digits = it; batchMessage = null }, !busy, modifier = Modifier.focusRequester(amountFocus))
            if (showMerchant) MerchantPayeeField(merchant, { merchant = it }, !busy)
            if (!transfer) {
                KeyboardLookup("Category", selectedCategory, categories.map { it.id to it.name.categoryDisplayName() },
                    !busy, onEnterClaim = { pickerClaimsEnter = it }) { category = it }
                if (category == null && suggestion != null) {
                    SingleLineText(suggestion.sourceBadge, style = type.labelSm, color = colors.onSurfaceVariant)
                }
            }
            KeyboardLookup(if (transfer) "From Wallet" else "Wallet", route.from, wallets.map { it.id to it.details.name },
                !busy, onEnterClaim = { pickerClaimsEnter = it }) { route = route.selectFrom(it) }
            if (transfer) {
                KeyboardLookup("To Wallet", route.to, wallets.map { it.id to it.details.name },
                    !busy, onEnterClaim = { pickerClaimsEnter = it }) { route = route.selectTo(it) }
                RupiahField("Admin fee", fee, { fee = it }, !busy)
                if (amount != null && feeValue != null && feeValue > 0L && feeValue <= Long.MAX_VALUE - amount) {
                    SingleLineText("Total deducted · ${(amount + feeValue).formatIdr()}", style = type.labelMd.tabularNumerals())
                }
            }
            if (kind == TransactionType.EXPENSE) {
                AddedBudgetPicker(data, at.toInstant(data.zone), addedBudget, !busy) { addedBudget = it }
                if (canUseInstallment) InstallmentForm(installments, amount, defaultDue, data.today, busy)
            }
            SelectionRow("Date", at.transactionDateTimeLabel(data.today), !busy) { pickingDate = true }
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth().trackReceiptTextInput()
                .onFocusChanged { notesFocused = it.isFocused }, enabled = !busy, minLines = 2, maxLines = 4,
                textStyle = type.bodyMd, label = { Text("Notes") })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceLink("More options", { advanced() }, enabled = !busy)
                if (!editing) {
                    WorkspaceLink("Borrow / Lend", { advanced(debt = true) }, enabled = !busy)
                    onScan?.let { WorkspaceLink("Scan receipt", it, enabled = !busy) }
                }
            }
            batchMessage?.let { Text(it, style = type.bodySm, color = colors.onSuccessContainer) }
            error?.let { SetupError(it) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton("Save [Enter]", { save(false) }, Modifier.weight(1f), enabled = !busy && valid)
            if (!editing && !request.isContextual) SecondaryAction("Save & add another", { save(true) }, enabled = !busy && valid)
        }
    }
    if (pickingDate) {
        RegisterWorkspaceModal { pickingDate = false }
        TransactionDateTimePicker(at, data.today, data.zone, { pickingDate = false }) {
            at = it
            pickingDate = false
        }
    }
}

@Composable
internal fun KeyboardLookup(
    label: String, selected: Long?, options: List<Pair<Long, String>>, enabled: Boolean,
    onEnterClaim: (Boolean) -> Unit = {}, leading: (@Composable () -> Unit)? = null, onSelect: (Long) -> Unit,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val focus = LocalFocusManager.current
    var filtering by remember { mutableStateOf(false) }
    val display = options.firstOrNull { it.first == selected }?.second.orEmpty()
    var field by remember { mutableStateOf(TextFieldValue(display)) }
    var index by remember { mutableIntStateOf(0) }
    val matches = if (filtering) options.filter { it.second.contains(field.text, ignoreCase = true) } else options
    LaunchedEffect(display) {
        if (!filtering) field = TextFieldValue(display, TextRange(0, display.length))
    }
    fun choose(option: Pair<Long, String>) {
        onSelect(option.first)
        field = TextFieldValue(option.second, TextRange(0, option.second.length))
        filtering = false
        onEnterClaim(false)
    }
    DisposableEffect(Unit) { onDispose { onEnterClaim(false) } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label)
        OutlinedTextField(field,
            onValueChange = {
                if (it.text != field.text) {
                    index = 0
                    filtering = true
                    onEnterClaim(true)
                }
                field = it
            }, modifier = Modifier.fillMaxWidth().trackReceiptTextInput().semantics { contentDescription = label }.onFocusChanged {
                if (it.isFocused && !filtering) {
                    field = field.copy(selection = TextRange(0, field.text.length))
                } else if (!it.isFocused && filtering) {
                    filtering = false
                    field = TextFieldValue(display)
                    onEnterClaim(false)
                }
            }.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isMetaPressed) false
                else when (event.key) {
                    Key.DirectionDown, Key.DirectionUp -> if (options.isEmpty()) false else {
                        if (!filtering) {
                            filtering = true
                            field = TextFieldValue("")
                            index = 0
                            onEnterClaim(true)
                        } else if (matches.isNotEmpty()) {
                            index = (index + if (event.key == Key.DirectionDown) 1 else -1).coerceIn(matches.indices)
                        }
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> if (!filtering) false else {
                        matches.getOrNull(index)?.let { choose(it); focus.moveFocus(FocusDirection.Next) }
                        true
                    }
                    else -> false
                }
            }, enabled = enabled, singleLine = true, textStyle = typography.bodyMd,
            leadingIcon = leading,
            placeholder = { Text("Type to find ${label.lowercase()}", style = typography.bodyMd) },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colors.brandAccent,
                unfocusedBorderColor = colors.outlineVariant))
        if (filtering) {
            val start = (index - 3).coerceAtLeast(0)
            if (matches.isEmpty()) Text("No matches", style = typography.labelSm)
            matches.drop(start).take(4).forEachIndexed { i, option ->
                ChoiceChip(option.second, selected = start + i == index, enabled = enabled) { choose(option) }
            }
        }
    }
}
