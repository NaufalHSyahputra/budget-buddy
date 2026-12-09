package app.financialgps.ui.recurring

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.financialgps.domain.*
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.*
import app.financialgps.ui.transactions.CalendarMode
import app.financialgps.ui.transactions.HistoryCalendar
import app.financialgps.ui.transactions.label
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

internal data class RecurringEditRequest(val seriesId: String? = null, val origin: LedgerEntry? = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddEditRecurringSheet(
    request: RecurringEditRequest, data: FinanceScreenData, duplicate: RecurringSeries?,
    busy: Boolean, error: String?, onClose: () -> Unit, onExisting: (RecurringSeries) -> Unit,
    onSave: (RecurringSeries, Boolean) -> Unit,
    onInstallment: (() -> Unit)? = null,
) {
    val old = data.snapshot.recurringSeries.firstOrNull { it.id == request.seriesId }
    val origin = request.origin
    val entry = origin?.details
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val categories = data.snapshot.categories.filter { !it.isHidden && !it.isSystem }
    var type by remember { mutableStateOf(old?.type ?: entry?.type ?: TransactionType.EXPENSE) }
    var title by remember { mutableStateOf(old?.title ?: origin?.let { RecurringPatternDetector.name(it) }
        ?: data.categories[entry?.categoryId]?.name.orEmpty()) }
    var digits by remember { mutableStateOf((old?.amount ?: entry?.amount)?.toString().orEmpty()) }
    var variable by remember { mutableStateOf(old?.variable ?: false) }
    var wallet by remember { mutableStateOf(old?.walletId ?: entry?.accountId ?: data.activeAccounts.firstOrNull()?.id) }
    var destination by remember { mutableStateOf(old?.destinationId ?: entry?.toAccountId) }
    var category by remember { mutableStateOf(old?.categoryId ?: entry?.categoryId) }
    var mode by remember { mutableStateOf(old?.mode ?: RecurringMode.MANUAL_CONFIRM) }
    val originDate = entry?.transactionAt?.let { kotlinxDate(it, data) }
    val originNext = originDate?.plus(DatePeriod(months = 1))
    val initial = old?.nextNominal ?: maxOf(data.today, originNext ?: data.today)
    var start by remember { mutableStateOf(initial) }
    var end by remember { mutableStateOf(old?.endDate) }
    var cadence by remember { mutableStateOf(old?.schedule?.cadence ?: RecurringCadence.MONTHLY) }
    var monthDay by remember { mutableStateOf(old?.schedule?.dayOfMonth ?: originDate?.day ?: start.day) }
    var weekday by remember { mutableStateOf(old?.schedule?.dayOfWeek ?: start.dayOfWeek.ordinal + 1) }
    var weekend by remember { mutableStateOf(old?.schedule?.weekend ?: RecurringWeekend.NONE) }
    var reminder by remember { mutableStateOf(old?.reminderDays ?: 1) }
    var notes by remember { mutableStateOf(old?.notes.orEmpty()) }
    var chooseDate by remember { mutableStateOf<String?>(null) }
    var separate by remember { mutableStateOf(false) }
    val allowedCategories = categories.filter { it.type.name == type.name }
    val transfer = type == TransactionType.TRANSFER
    val schedule = RecurringSchedule(cadence, monthDay.takeIf { cadence.weeks == 0 },
        weekday.takeIf { cadence.weeks > 0 }, weekend)
    var nominal = schedule.firstOnOrAfter(start)
    if (old?.status == RecurringStatus.SUGGESTED || old == null) {
        while (schedule.due(nominal) < start) nominal = schedule.next(nominal)
    }
    val valid = title.isNotBlank() && digits.toLongOrNull()?.let { it > 0 } == true && wallet != null &&
        (if (transfer) destination != null && destination != wallet else allowedCategories.any { it.id == category }) &&
        (end == null || end!! >= schedule.due(nominal) || old?.status == RecurringStatus.INACTIVE)
    val heading = when (old?.status) {
        RecurringStatus.SUGGESTED -> "Confirm recurring pattern"
        null -> "New recurring transaction"
        else -> "Edit recurring transaction"
    }
    AdaptiveSheetOrDialog(chooseDate == null, { if (!busy) onClose() }, paneLabel = heading) {
        RecurringSheetHeader(heading) { if (!busy) onClose() }
        onInstallment?.let { switch ->
            SegmentedPillRow(RecurringEditorMode.entries, RecurringEditorMode.REGULAR, {
                if (it == RecurringEditorMode.INSTALLMENT) switch()
            }, RecurringEditorMode::label, groupLabel = "Plan type", enabled = !busy)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            if (duplicate != null && !separate) {
                FinanceCard(Modifier.fillMaxWidth(), containerColor = colors.warningContainer) {
                    Text("Already covered by ${duplicate.title}", style = typography.bodyMd, color = colors.onWarningContainer)
                    SecondaryAction(if (duplicate.status == RecurringStatus.SUGGESTED) "Confirm Existing" else "View Existing",
                        { onExisting(duplicate) }, Modifier.fillMaxWidth(), enabled = !busy)
                    SecondaryAction("Create Separate Anyway", { separate = true }, Modifier.fillMaxWidth(), enabled = !busy)
                }
            }
            FinanceCard(Modifier.fillMaxWidth()) {
                SegmentedPillRow(TransactionType.entries, type, { type = it }, TransactionType::label, enabled = !busy)
                FieldLabel("Title")
                WalletTextField(title, { title = it.take(120) }, "Recurring title", Modifier.fillMaxWidth(), "Spotify Premium", !busy)
                RupiahField("Base amount", digits, { digits = it }, !busy)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText("Variable bill amount", Modifier.weight(1f), style = typography.labelMd)
                    Switch(variable, { variable = it }, enabled = !busy)
                }
                FieldLabel("Execution mode")
                SegmentedPillRow(RecurringMode.entries, mode, { mode = it }, RecurringMode::label, enabled = !busy)
                Text(if (mode == RecurringMode.MANUAL_CONFIRM) "Confirm before it affects your wallet."
                    else "Records the transaction and updates your wallet on the due date.",
                    style = typography.bodySm, color = colors.onSurfaceVariant)
                val wallets = data.activeAccounts
                WalletPickerRow(if (transfer) "From wallet" else "Wallet", data.accounts[wallet],
                    wallets.filter { !transfer || it.id != destination }, { wallet = it }, !busy)
                if (transfer) WalletPickerRow("To wallet", data.accounts[destination], wallets.filter { it.id != wallet },
                    { destination = it }, !busy)
                else PickerRow("Category", data.categories[category]?.name,
                    allowedCategories.map { it.id to it.name }, { category = it }, !busy,
                    leading = { CategoryBubble(data.categories[category]) }, optionIcon = { CategoryBubble(data.categories[it]) })
            }
            FinanceCard(Modifier.fillMaxWidth()) {
                FieldLabel("Cadence")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    for (option in RecurringCadence.entries) ChoiceChip(option.label, cadence == option, !busy) { cadence = option }
                }
                SelectionRow("Start date", start.shortLabel(), !busy) { chooseDate = "start" }
                if (cadence.weeks == 0) PickerRow("Day of month", monthDay.toString(), (1L..31L).map { it to it.toString() },
                    { monthDay = it.toInt() }, !busy)
                else {
                    val names = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
                    PickerRow("Day of week", names[weekday - 1], names.mapIndexed { index, day -> (index + 1L) to day },
                        { weekday = it.toInt() }, !busy)
                }
                PickerRow("Weekend adjustment", weekend.label, RecurringWeekend.entries.map { it.ordinal.toLong() to it.label },
                    { weekend = RecurringWeekend.entries[it.toInt()] }, !busy)
                SelectionRow("End date", end?.shortLabel() ?: "No end date", !busy) { chooseDate = "end" }
                if (end != null) SecondaryAction("Clear end date", { end = null }, enabled = !busy)
                val reminders = listOf(-1L to "Off", 0L to "Due day") + (1L..30).map { it to if (it == 1L) "1 day before" else "$it days before" }
                PickerRow("Reminder", reminders.first { it.first == reminder.toLong() }.second, reminders,
                    { reminder = it.toInt() }, !busy)
                FieldLabel("Notes")
                WalletTextField(notes, { notes = it.take(500) }, "Notes", Modifier.fillMaxWidth(), "Optional", !busy)
            }
            error?.let { SetupError(it) }
        }
        PrimaryButton(if (old?.status == RecurringStatus.SUGGESTED) "Activate" else "Save recurring transaction", {
            onSave(RecurringSeries(
                old?.id.orEmpty(), title.trim(), old?.matchedRawName ?: origin?.let(RecurringPatternDetector::name), type,
                checkNotNull(digits.toLongOrNull()), checkNotNull(wallet), category.takeUnless { transfer }, schedule, nominal,
                mode, variable, old?.minimum.takeIf { variable }, old?.maximum.takeIf { variable },
                destination.takeIf { transfer }, old?.lastPaid, end,
                old?.status?.takeUnless { it == RecurringStatus.SUGGESTED } ?: RecurringStatus.ACTIVE,
                old?.source ?: RecurringSource.MANUAL, reminder, notes,
            ), separate)
        }, Modifier.fillMaxWidth(), enabled = valid && !busy && (duplicate == null || separate))
    }
    chooseDate?.let { target ->
        val selected = if (target == "start") start else end ?: start
        RecurringCalendar(selected, { chooseDate = null }) {
            if (target == "start") {
                start = it
                monthDay = it.day
                weekday = it.dayOfWeek.ordinal + 1
            } else end = it
            chooseDate = null
        }
    }
}

@Composable
internal fun ConfirmEditOccurrenceSheet(
    item: RecurringItem, data: FinanceScreenData, busy: Boolean, error: String?,
    onClose: () -> Unit, onSave: (Long, RecurringAmountScope, TransactionDetails?) -> Unit, onSkip: () -> Unit,
    payProjected: Boolean = false,
) {
    val (series, occurrence) = item
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    var digits by remember { mutableStateOf(occurrence.expected.toString()) }
    var amountScope by remember { mutableStateOf(if (series.variable) RecurringAmountScope.ONLY_THIS else RecurringAmountScope.FROM_THIS) }
    var wallet by remember { mutableStateOf(series.walletId) }
    var destination by remember { mutableStateOf(series.destinationId) }
    var category by remember { mutableStateOf(series.categoryId) }
    var date by remember { mutableStateOf(data.today) }
    var chooseDate by remember { mutableStateOf(false) }
    val upcoming = occurrence.date > data.today && !payProjected
    val amount = digits.toLongOrNull()?.takeIf { it > 0 }
    val transfer = series.type == TransactionType.TRANSFER
    val heading = if (upcoming) "Edit projected occurrence" else "Confirm occurrence"
    AdaptiveSheetOrDialog(!chooseDate, { if (!busy) onClose() }, paneLabel = heading) {
        RecurringSheetHeader(heading) { if (!busy) onClose() }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            FinanceCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    RecurringCategoryBubble(series, data)
                    Column(Modifier.weight(1f)) {
                        SingleLineText(series.title, style = typography.titleMd)
                        SingleLineText("Due ${occurrence.date.shortLabel()}", style = typography.labelSm, color = colors.onSurfaceVariant)
                    }
                }
                RupiahField("Amount", digits, { digits = it }, !busy)
                if (amount != null && amount != occurrence.expected) {
                    AmountScopeOptions(amountScope, !busy) { amountScope = it }
                }
                if (!upcoming) {
                    val wallets = data.activeAccounts
                    WalletPickerRow(if (transfer) "From wallet" else "Wallet", data.accounts[wallet],
                        wallets.filter { !transfer || it.id != destination }, { wallet = it }, !busy)
                    if (transfer) WalletPickerRow("To wallet", data.accounts[destination], wallets.filter { it.id != wallet },
                        { destination = it }, !busy)
                    else PickerRow("Category", data.categories[category]?.name,
                        data.snapshot.categories.filter { !it.isHidden && !it.isSystem && it.type.name == series.type.name }
                            .map { it.id to it.name }, { category = it }, !busy,
                        leading = { CategoryBubble(data.categories[category]) }, optionIcon = { CategoryBubble(data.categories[it]) })
                    SelectionRow("Payment date", date.shortLabel(), !busy) { chooseDate = true }
                }
            }
            error?.let { SetupError(it) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            SecondaryAction("Skip", onSkip, Modifier.weight(1f), enabled = !busy)
            PrimaryButton(if (upcoming) "Save amount" else "Confirm & pay", {
                val value = checkNotNull(amount)
                val payment = if (upcoming) null else TransactionDetails(series.type, value, wallet, destination,
                    category, series.notes ?: series.title, date.atStartOfDayIn(data.zone), rawMerchant = series.matchedRawName)
                onSave(value, amountScope, payment)
            }, Modifier.weight(2f), enabled = !busy && amount != null && (upcoming || date <= data.today) &&
                (if (transfer) destination != null && destination != wallet else category != null))
        }
    }
    if (chooseDate) RecurringCalendar(date, { chooseDate = false }) {
        date = it
        chooseDate = false
    }
}

@Composable
private fun AmountScopeOptions(selected: RecurringAmountScope, enabled: Boolean, onSelect: (RecurringAmountScope) -> Unit) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        for (option in RecurringAmountScope.entries) {
            val checked = option == selected
            Row(Modifier.fillMaxWidth().heightIn(min = AppSpacing.minimumTouchTarget)
                .clip(AppShapes.md).background(if (checked) colors.primaryContainer else colors.surfaceContainerLow)
                .selectable(checked, enabled = enabled, role = Role.RadioButton) { onSelect(option) }
                .padding(horizontal = AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                RadioButton(checked, onClick = null, enabled = enabled)
                SingleLineText(option.label, Modifier.weight(1f), style = typography.labelMd,
                    color = if (checked) colors.onPrimaryContainer else colors.onSurface)
            }
        }
    }
}

@Composable
private fun RecurringSheetHeader(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically) {
        SingleLineText(title, Modifier.weight(1f), style = LocalAppTypography.current.headlineMd)
        HeaderButton(Res.drawable.ph_x, "Close", onClose)
    }
}

@Composable
private fun RecurringCalendar(selected: LocalDate, onClose: () -> Unit, onDate: (LocalDate) -> Unit) =
    HistoryCalendar(CalendarMode.DAY, DateRange(selected, selected), onClose) { onDate(it.start) }

private fun kotlinxDate(instant: kotlin.time.Instant, data: FinanceScreenData): LocalDate =
    instant.toLocalDateTime(data.zone).date
