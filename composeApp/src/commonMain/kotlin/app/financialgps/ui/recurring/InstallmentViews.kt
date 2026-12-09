package app.financialgps.ui.recurring

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x
import app.financialgps.ui.budgets.DateField
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

internal enum class RecurringView(val label: String) {
    ALL("All"), REGULAR("Regular Bills"), INSTALLMENTS("Installments (Cicilan)"),
}

internal enum class RecurringEditorMode(val label: String) {
    REGULAR("Regular Bill / Income"), INSTALLMENT("Installment Plan"),
}

internal class InstallmentFormState {
    var enabled by mutableStateOf(false)
    var tenor by mutableStateOf("12")
    var monthlyInput by mutableStateOf<String?>(null)
    var firstDue by mutableStateOf<LocalDate?>(null)

    fun reset() {
        enabled = false
        tenor = "12"
        monthlyInput = null
        firstDue = null
    }

    fun draft(principal: Long?, defaultDue: LocalDate, purchase: LocalDate, account: Account?): InstallmentDraft? {
        val count = tenor.toIntOrNull()?.takeIf { it in 2..60 } ?: return null
        val total = principal?.takeIf { it > 0L } ?: return null
        val minimum = installmentPrincipalPerMonth(total, count)
        val input = monthlyInput?.takeIf(String::isNotBlank)
        val monthly = if (input == null) minimum else input.toLongOrNull()?.takeIf { it >= minimum } ?: return null
        val due = firstDue ?: defaultDue
        val defaultDay = account?.details?.dueDay ?: account?.details?.statementDay
        return if (due >= purchase) InstallmentDraft(count, monthly, due,
            nominalDay = defaultDay?.takeIf { firstDue == null } ?: due.day) else null
    }
}

internal fun installmentDue(account: Account?, purchase: LocalDate): LocalDate =
    (account?.details?.dueDay ?: account?.details?.statementDay)?.let { ReminderEngine.nextDue(purchase, it) }
        ?: purchase.plusDays(30)

@Composable
internal fun InstallmentForm(
    state: InstallmentFormState, principal: Long?, suggestedDue: LocalDate, today: LocalDate, busy: Boolean,
    showToggle: Boolean = true,
) {
    val type = LocalAppTypography.current
    if (showToggle) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SingleLineText("Convert to Installment (Cicilan)", Modifier.weight(1f), style = type.labelLg)
            Switch(state.enabled, { state.enabled = it }, enabled = !busy)
        }
        if (!state.enabled) return
    }
    if (principal != null && principal > 0) {
        FittedNumberText("Purchase total · ${principal.formatIdr()}", Modifier.fillMaxWidth(), style = type.labelMd)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (term in listOf(3, 6, 12, 24)) {
            Box(Modifier.weight(1f)) {
                ChoiceChip("$term mo", state.tenor == term.toString(), !busy) {
                    state.tenor = term.toString()
                    state.monthlyInput = null
                }
            }
        }
    }
    FieldLabel("Tenor in months")
    WalletTextField(state.tenor, { state.tenor = it.filter(Char::isDigit).take(2); state.monthlyInput = null },
        "Tenor in months", Modifier.fillMaxWidth(), "2 to 60 months", !busy, keyboardType = KeyboardType.Number)
    val suggestedMonthly = state.tenor.toIntOrNull()?.takeIf { it in 2..60 }?.let { tenor ->
        principal?.takeIf { it > 0 }?.let { installmentPrincipalPerMonth(it, tenor).toString() }
    }
    RupiahField("Monthly installment", state.monthlyInput ?: suggestedMonthly.orEmpty(), { state.monthlyInput = it }, !busy)
    DateField("First due date", state.firstDue ?: suggestedDue, today, !busy, optional = false) { state.firstDue = it }
}

@Composable
internal fun InstallmentEditorSheet(
    data: FinanceScreenData, existing: RecurringSeries?, sourceEntry: LedgerEntry?, busy: Boolean, error: String?,
    onClose: () -> Unit, onCreate: (TransactionDetails, InstallmentDraft, String, Long?) -> Unit,
    onEdit: (String, Long) -> Unit, onRegular: (() -> Unit)? = null,
) {
    val credit = data.activeAccounts.filter { it.details.group == AccountGroup.CREDIT_CARD }
    val categories = data.snapshot.categories.filter { it.type == CategoryType.EXPENSE && !it.isHidden && !it.isSystem }
    val purchaseDetails = sourceEntry?.details
    var wallet by remember { mutableStateOf(purchaseDetails?.accountId ?: credit.firstOrNull()?.id) }
    var category by remember { mutableStateOf(purchaseDetails?.categoryId) }
    var title by remember { mutableStateOf(existing?.title ?: purchaseDetails?.title ?: purchaseDetails?.note.orEmpty()) }
    var principal by remember { mutableStateOf(purchaseDetails?.amount?.toString().orEmpty()) }
    var monthly by remember { mutableStateOf(existing?.amount?.toString().orEmpty()) }
    val terms = remember { InstallmentFormState() }
    val editing = existing != null
    val payment = monthly.toLongOrNull()
    val amount = principal.toLongOrNull()
    val at = purchaseDetails?.transactionAt ?: remember { Clock.System.now() }
    val purchase = at.toLocalDateTime(data.zone).date
    val draft = terms.draft(amount, installmentDue(data.accounts[wallet], maxOf(data.today, purchase)), purchase, data.accounts[wallet])
    val valid = title.isNotBlank() && if (editing) {
        payment != null && payment >= checkNotNull(existing?.installment).principalPerMonth
    } else draft != null && credit.any { it.id == wallet } && categories.any { it.id == category }
    AdaptiveSheetOrDialog(true, onClose, "Installment plan") {
        ScreenHeader(if (editing) "Edit Installment Plan" else "New Installment Plan") {
            HeaderButton(Res.drawable.ph_x, "Close", onClose)
        }
        onRegular?.let { switch ->
            SegmentedPillRow(RecurringEditorMode.entries, RecurringEditorMode.INSTALLMENT, {
                if (it == RecurringEditorMode.REGULAR) switch()
            }, RecurringEditorMode::label, groupLabel = "Plan type", enabled = !busy)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel("Plan name")
            WalletTextField(title, { title = it }, "Plan name", Modifier.fillMaxWidth(), "e.g. Laptop", !busy)
            if (editing) {
                RupiahField("Monthly installment", monthly, { monthly = it }, !busy)
            } else {
                WalletPickerRow("Credit or PayLater", data.accounts[wallet], credit, { wallet = it; terms.firstDue = null },
                    !busy && sourceEntry == null)
                PickerRow("Category", data.categories[category]?.name, categories.map { it.id to it.name },
                    { category = it }, !busy && sourceEntry == null)
                RupiahField("Total principal", principal, { principal = it }, !busy && sourceEntry == null)
                InstallmentForm(terms, amount, installmentDue(data.accounts[wallet], maxOf(data.today, purchase)),
                    data.today, busy, showToggle = false)
                if (credit.isEmpty()) Text("Add a Credit or PayLater wallet first.", style = LocalAppTypography.current.bodySm)
            }
            error?.let { SetupError(it) }
        }
        PrimaryButton("Save plan", {
            if (editing) onEdit(title, requireNotNull(payment))
            else onCreate(TransactionDetails(TransactionType.EXPENSE, requireNotNull(amount), requireNotNull(wallet),
                categoryId = category, transactionAt = at, title = title.trim()), requireNotNull(draft), title, sourceEntry?.id)
        }, Modifier.fillMaxWidth(), enabled = valid && !busy)
    }
}

@Composable
internal fun InstallmentPaymentSheet(
    series: RecurringSeries, early: Boolean, data: FinanceScreenData, masked: Boolean, busy: Boolean, error: String?,
    onClose: () -> Unit, onPay: (Long) -> Unit,
) {
    val sources = data.activeAccounts.filter { it.details.group.isCashAccount }
    var wallet by remember(series.id) { mutableStateOf(sources.firstOrNull()?.id) }
    val payment = series.installment?.nextPayment(series.amount, early) ?: return
    AdaptiveSheetOrDialog(true, onClose, "Pay installment") {
        ScreenHeader(if (early) "Pay Off Early" else "Pay Installment") { HeaderButton(Res.drawable.ph_x, "Close", onClose) }
        SingleLineText(series.title, style = LocalAppTypography.current.titleMd)
        PrivacyAmountText(payment.total, masked, style = LocalAppTypography.current.headlineMd)
        if (payment.fee > 0) {
            SingleLineText(if (masked) "Includes a monthly fee" else "Includes ${payment.fee.formatIdr()} in fees",
                style = LocalAppTypography.current.bodySm)
        }
        WalletPickerRow("Pay from wallet", data.accounts[wallet], sources, { wallet = it }, !busy)
        if (sources.isEmpty()) Text("Add a cash, bank, or e-wallet to make payments.", style = LocalAppTypography.current.bodySm)
        error?.let { SetupError(it) }
        PrimaryButton("Record payment", { wallet?.let(onPay) }, Modifier.fillMaxWidth(),
            enabled = !busy && sources.any { it.id == wallet })
    }
}

@Composable
internal fun InstallmentList(
    series: List<RecurringSeries>, masked: Boolean, busy: Boolean,
    onPayment: (RecurringSeries, Boolean) -> Unit, onEdit: (RecurringSeries) -> Unit, onDelete: (RecurringSeries) -> Unit,
) {
    val completed = series.filter { it.status == RecurringStatus.COMPLETED }
    var showCompleted by remember { mutableStateOf(false) }
    for (item in series.filter { it.status != RecurringStatus.COMPLETED }) {
        InstallmentCard(item, masked, busy, onPayment, onEdit, onDelete)
    }
    if (completed.isNotEmpty()) {
        SecondaryAction(if (showCompleted) "Hide completed" else "Completed Installments (${completed.size})",
            { showCompleted = !showCompleted }, Modifier.fillMaxWidth())
        if (showCompleted) for (item in completed) InstallmentCard(item, masked, busy, onPayment, onEdit, onDelete)
    }
}

@Composable
private fun InstallmentCard(
    series: RecurringSeries, masked: Boolean, busy: Boolean,
    onPayment: (RecurringSeries, Boolean) -> Unit, onEdit: (RecurringSeries) -> Unit, onDelete: (RecurringSeries) -> Unit,
) {
    val plan = checkNotNull(series.installment)
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SingleLineText(series.title, Modifier.weight(1f), style = type.titleMd)
            FinanceBadge("${plan.paid} / ${plan.tenor} mo")
        }
        ProgressBar(plan.paid.toFloat() / plan.tenor, colors.primary)
        FittedNumberText(if (masked) "$MaskedIdr / mo" else "${series.amount.formatIdr()} / mo",
            Modifier.fillMaxWidth(), style = type.labelLg)
        SingleLineText("Remaining principal · ${if (masked) MaskedIdr else plan.remaining.formatIdr()}",
            style = type.bodySm, color = colors.onSurfaceVariant)
        if (series.status == RecurringStatus.ACTIVE) {
            SingleLineText("Next due ${series.nextDue.shortLabel()}", style = type.bodySm)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryAction("Pay Next (${plan.paid + 1}/${plan.tenor})", { onPayment(series, false) },
                    Modifier.weight(1f), enabled = !busy, tonal = true)
                SecondaryAction("Pay Off Early", { onPayment(series, true) }, Modifier.weight(1f), enabled = !busy)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (series.status != RecurringStatus.COMPLETED) SecondaryAction("Edit", { onEdit(series) }, enabled = !busy)
            DeleteHeaderButton("Delete Installment Plan", !busy) { onDelete(series) }
        }
    }
}
