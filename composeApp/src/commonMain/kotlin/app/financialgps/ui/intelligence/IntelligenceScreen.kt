package app.financialgps.ui.intelligence

import app.financialgps.domain.FeatureFlag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.financialgps.data.*
import app.financialgps.domain.*
import app.financialgps.ui.components.*
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private enum class BriefingPeriod(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month") }
internal enum class IntelligenceSection(val label: String, val feature: FeatureFlag) {
    OVERVIEW("Overview", FeatureFlag.INTELLIGENCE),
    TIMELINE("Timeline", FeatureFlag.TIMELINE),
    MERCHANTS("Merchants", FeatureFlag.MERCHANTS),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IntelligenceScreen(
    store: FinanceStore,
    today: LocalDate,
    zone: TimeZone,
    masked: Boolean,
    initialSection: IntelligenceSection = IntelligenceSection.OVERVIEW,
    canNotify: Boolean,
    onRequestPermission: () -> Unit,
    onBack: () -> Unit,
    onMask: () -> Unit,
    onAction: (IntelligenceAction) -> Unit,
    onTransaction: (LedgerEntry) -> Unit,
    data: app.financialgps.ui.navigation.FinanceScreenData,
    onMerchantEntry: (app.financialgps.ui.transactions.MerchantEntryContext) -> Unit,
) {
    var range by remember { mutableStateOf(BriefingPeriod.WEEK) }
    val flags by store.featureFlags.flagsState.collectAsState()
    val available = IntelligenceSection.entries.filter { flags[it.feature] == true }
    var requestedSection by remember(initialSection) { mutableStateOf(initialSection) }
    val section = requestedSection.takeIf { it in available } ?: available.firstOrNull() ?: return
    var settings by remember { mutableStateOf(false) }
    var merchantDetail by remember { mutableStateOf<String?>(null) }
    val revision by store.revision.collectAsState()
    var showingEvidence by remember(store, revision, today, zone, range, section) { mutableStateOf<List<Long>?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val result = key(store, revision, today, zone, range, section, retry) {
        produceState<Result<IntelligenceOverview>?>(null) {
            try {
                value = Result.success(withContext(storageDispatcher) {
                    val start = when (range) {
                        BriefingPeriod.DAY -> today
                        BriefingPeriod.WEEK -> today.plusDays(-today.dayOfWeek.ordinal)
                        BriefingPeriod.MONTH -> LocalDate(today.year, today.month, 1)
                    }
                    store.intelligence.overview(IntelligencePeriod(DateRange(start, today), today, zone),
                        includeTimeline = section == IntelligenceSection.TIMELINE,
                        includeAnomalies = section == IntelligenceSection.OVERVIEW,
                        includeSubscriptions = section == IntelligenceSection.MERCHANTS)
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                value = Result.failure(failure)
            }
        }
    }.value

    fun change(operation: () -> Unit, done: () -> Unit = {}) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                withContext(storageDispatcher) { operation() }
                done()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn’t save this change. Review the current details and try again."
            } finally {
                busy = false
            }
        }
    }

    ScreenHeader(when (section) {
        IntelligenceSection.OVERVIEW -> "Financial intelligence"
        IntelligenceSection.TIMELINE -> "Financial timeline"
        IntelligenceSection.MERCHANTS -> if (merchantDetail == null) "Merchants" else "Merchant Details"
    }, {
        if (section == IntelligenceSection.MERCHANTS && merchantDetail != null) merchantDetail = null else onBack()
    }) {
        if (section != IntelligenceSection.MERCHANTS || merchantDetail != null || result?.getOrNull()?.subscriptions?.isNotEmpty() == true) {
            PrivacyToggle(masked) { onMask() }
        }
    }
    error?.let { SetupError(it) }
    val content = result?.getOrNull()
    if (content == null) {
        if (result?.isFailure == true) {
            SetupError("Couldn’t read insights from the ledger.")
            TextButton({ retry++ }) { Text("Retry") }
        } else LinearProgressIndicator(Modifier.fillMaxWidth())
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (available.size > 1) available.forEach {
            ChoiceChip(it.label, section == it, !busy) { requestedSection = it }
        }
        if (section == IntelligenceSection.OVERVIEW || section == IntelligenceSection.TIMELINE)
            TextButton({ settings = true }, enabled = !busy) { Text("Preferences") }
    }
    if (section != IntelligenceSection.MERCHANTS) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BriefingPeriod.entries.forEach { ChoiceChip(it.label, range == it, !busy) { range = it } }
        }
    }
    val typography = LocalAppTypography.current
    when (section) {
        IntelligenceSection.OVERVIEW -> {
            val summary = content.summary
            FinanceCard(Modifier.fillMaxWidth()) {
                Text("Posted spending", style = typography.titleMd)
                Text("${summary.period.dates.start} – ${summary.period.dates.endInclusive} · ${zone.id}", style = typography.bodySm)
                val spending = summary.spending
                if (spending == null) Text("No spending evidence for this period.", style = typography.bodyMd)
                else {
                    PrivacyAmountText(spending.value.expenses.idr, masked, style = typography.headlineLg)
                    Text("Based on the same posted entries as Reports", style = typography.bodySm)
                    Metric("Income", spending.value.income, masked)
                    Metric("Debt principal paid", spending.value.debtPrincipalPaid, masked)
                    Metric("Installment fees", spending.value.installmentFees, masked)
                    Metric("Savings allocated", spending.value.savingsAllocated, masked)
                    TextButton({ showingEvidence = spending.evidence }) { Text("View spending evidence") }
                }
            }
            summary.position?.let { net ->
                var showBreakdown by remember { mutableStateOf(false) }
                FinanceCard(Modifier.fillMaxWidth()) {
                    Text("Current net worth", style = typography.titleMd)
                    Text("As of ${summary.period.asOf}", style = typography.bodySm)
                    Metric("Assets minus liabilities", Money(net.netBalance), masked)
                    Metric("Assets", Money(net.have), masked)
                    Metric("Liabilities", Money(net.owe), masked)
                    TextButton({ showBreakdown = !showBreakdown }) {
                        Text(if (showBreakdown) "Hide net worth breakdown" else "View net worth breakdown")
                    }
                    if (showBreakdown) {
                        Metric("Wallet balances", Money(net.walletsTotal), masked)
                        Metric("Owed to you", Money(net.owedToYouTotal), masked)
                        Metric("Savings", Money(net.savingsTotal), masked)
                        Metric("Investments", Money(net.investmentsTotal), masked)
                        Metric("Credit balance due", Money(net.creditPayLaterTotal), masked)
                        Metric("You owe", Money(net.youOweTotal), masked)
                    }
                }
            }
            summary.cashflow?.let {
                FinanceCard(Modifier.fillMaxWidth()) {
                    Text("Income after spending", style = typography.titleMd)
                    Metric("Posted income minus posted spending", it.value, masked)
                    TextButton({ showingEvidence = it.evidence }) { Text("View cashflow evidence") }
                }
            }
            summary.budgets.forEach { insight ->
                val budget = insight.value
                FinanceCard(Modifier.fillMaxWidth()) {
                    Text(if (masked) "Active budget" else budget.name, style = typography.titleMd)
                    Metric("Spent", budget.spent, masked)
                    Metric("Limit after rollover", budget.limit, masked)
                    if (!masked) budget.usedPercent?.let { Text("$it% of the current limit used") }
                    if (insight.evidence.isNotEmpty()) {
                        TextButton({ showingEvidence = insight.evidence }) { Text("View budget evidence") }
                    }
                }
            }
            content.anomalies.forEach { anomaly ->
                FinanceCard(Modifier.fillMaxWidth()) {
                    Text(if (masked) "Unusual spending" else "Unusual spending · ${anomaly.label}", style = typography.titleMd)
                    Text("Compared with the same weekdays in the previous ${anomaly.comparisons} weeks", style = typography.bodySm)
                    Metric("This week so far", anomaly.current, masked)
                    Metric("Typical amount", anomaly.typical, masked)
                    TextButton({ showingEvidence = anomaly.evidence }) { Text("View anomaly evidence") }
                    TextButton({ change({ store.intelligenceLocal.dismiss(anomaly.fingerprint, anomaly.evidence) }) },
                        enabled = !busy) { Text("Dismiss insight") }
                }
            }
            Actions(content.local.actions, busy) { action ->
                change({ store.intelligenceLocal.recordAction(action) }, { onAction(action) })
            }
        }
        IntelligenceSection.TIMELINE -> {
            FinanceCard(Modifier.fillMaxWidth()) {
                Text("Briefing · as of $today", style = typography.titleMd)
                val drafts = content.briefing.pendingDrafts
                Text(if (drafts == 1) "1 draft to review" else "$drafts drafts to review")
                if (content.briefing.pendingDrafts > 0)
                    TextButton({ onAction(IntelligenceAction.DRAFTS) }) { Text("Open Draft Inbox") }
            }
            content.briefing.savingsGoals.forEach { goal ->
                FinanceCard(Modifier.fillMaxWidth()) {
                    Text(if (masked) "Savings goal" else goal.name, style = typography.titleMd)
                    Metric("Amount remaining", goal.remaining, masked)
                    Text("No scheduled date", style = typography.bodySm)
                }
            }
            if (content.briefing.events.isEmpty() && content.briefing.savingsGoals.isEmpty()) Text("No planned or posted events for this briefing")
            content.briefing.events.take(50).forEach { event ->
                FinanceCard(Modifier.fillMaxWidth(), spacing = 4.dp) {
                    Text(if (masked) event.kind.name.lowercase().replaceFirstChar(Char::uppercase) else event.title,
                        style = typography.titleMd)
                    Text("${event.status.label} · ${event.date}", style = typography.bodySm)
                    PrivacyAmountText(event.amount.idr, masked)
                    event.transactionId?.let { TextButton({ showingEvidence = listOf(it) }) { Text("View transaction evidence") } }
                }
            }
            if (content.briefing.events.size > 50) Text("Showing the first 50 events. Open Transactions to see more history.")
        }
        IntelligenceSection.MERCHANTS -> {
            MerchantControls(content.local.merchants, masked, busy, store.intelligenceLocal, ::change,
                data, onTransaction, onMerchantEntry, merchantDetail, { merchantDetail = it })
            content.subscriptions.takeIf { merchantDetail == null }.orEmpty().forEach { candidate ->
                var confirmation by remember(candidate.fingerprint) { mutableStateOf(false) }
                FinanceCard(Modifier.fillMaxWidth()) {
                    Text(if (masked) "Possible subscription" else candidate.merchant, style = typography.titleMd)
                    Text("${candidate.cadence.label} · ${candidate.evidence.size} posted payments", style = typography.bodySm)
                    PrivacyAmountText(candidate.amount.idr, masked)
                    TextButton({ showingEvidence = candidate.evidence }) { Text("View payment evidence") }
                    Row {
                        TextButton({ confirmation = true }, enabled = !busy) { Text("Create schedule") }
                        TextButton({ change({ store.intelligenceLocal.dismiss(candidate.fingerprint, candidate.evidence, candidate.amount.idr) }) },
                            enabled = !busy) { Text("Reject suggestion") }
                    }
                }
                if (confirmation) AlertDialog(onDismissRequest = { confirmation = false }, title = { Text("Create recurring schedule?") },
                    text = { Text("Each payment will require confirmation.") },
                    confirmButton = { TextButton({
                        change({ store.intelligenceLocal.confirmSubscription(candidate, today, zone) }, { confirmation = false })
                    }, enabled = !busy) { Text("Create schedule") } },
                    dismissButton = { TextButton({ confirmation = false }) { Text("Cancel") } })
            }
        }
    }
    if (settings) IntelligencePreferencesDialog(content.local.preferences, masked, canNotify, busy,
        close = { settings = false }, save = { updated ->
            change({ store.intelligenceLocal.save(updated) }) {
                settings = false
                if (updated.briefingEnabled) onRequestPermission()
            }
        })
    showingEvidence?.let { ids ->
        val rows = ids.mapNotNull(content.evidence::get)
        AlertDialog(onDismissRequest = { showingEvidence = null }, title = { Text("Posted ledger evidence") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (rows.isEmpty()) item { Text("These entries are unavailable") }
                    items(rows, key = LedgerEntry::id) { row ->
                        Column {
                            Text(row.details.transactionAt.toLocalDateTime(zone).date.toString(), style = typography.bodySm)
                            PrivacyAmountText(row.details.amount, masked)
                            if (!masked) TextButton({ showingEvidence = null; onTransaction(row) }) { Text("Open transaction") }
                        }
                    }
                }
            }, confirmButton = { TextButton({ showingEvidence = null }) { Text("Close") } })
    }
}

@Composable
private fun Metric(label: String, money: Money, masked: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = LocalAppTypography.current.bodySm)
        PrivacyAmountText(money.idr, masked, style = LocalAppTypography.current.titleMd)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(actions: List<IntelligenceAction>, busy: Boolean, onAction: (IntelligenceAction) -> Unit) {
    Text("Quick actions", style = LocalAppTypography.current.titleMd)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { action -> OutlinedButton({ onAction(action) }, enabled = !busy) { Text(action.label) } }
    }
}

@Composable
private fun IntelligencePreferencesDialog(
    preferences: IntelligencePreferences,
    masked: Boolean,
    canNotify: Boolean,
    busy: Boolean,
    close: () -> Unit,
    save: (IntelligencePreferences) -> Unit,
) {
    var anomalies by remember { mutableStateOf(preferences.anomaliesEnabled) }
    var weeks by remember { mutableStateOf(preferences.historyWeeks.toString()) }
    var minimum by remember { mutableStateOf(if (masked) "" else preferences.minimumIncrease.toString()) }
    var percent by remember { mutableStateOf(if (masked) "" else preferences.minimumPercent.toString()) }
    var personalization by remember { mutableStateOf(preferences.personalization) }
    var briefing by remember { mutableStateOf(preferences.briefingEnabled) }
    val valid = weeks.toIntOrNull() in 3..12 && (masked ||
        ((minimum.toLongOrNull() ?: 0) > 0 && percent.toIntOrNull() in 1..1000))
    AlertDialog(onDismissRequest = close, title = { Text("Intelligence preferences") },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PreferenceToggle("Unusual spending insights", anomalies, !busy) { anomalies = it }
                if (anomalies) {
                    NumberSetting("History in weeks (3–12)", weeks) { weeks = it }
                    if (!masked) {
                        NumberSetting("Minimum increase (IDR)", minimum) { minimum = it }
                        NumberSetting("Minimum increase (%)", percent) { percent = it }
                    }
                }
                PreferenceToggle("Personalize quick actions", personalization, !busy) { personalization = it }
                Text("Turning this off clears local action history", style = LocalAppTypography.current.bodySm)
                PreferenceToggle("Daily briefing notification", briefing, !busy && canNotify) { briefing = it }
                if (!canNotify) Text("Notifications are unavailable on this device")
            }
        },
        confirmButton = { TextButton({
            save(IntelligencePreferences(anomalies, weeks.toInt(),
                if (masked) preferences.minimumIncrease else minimum.toLong(),
                if (masked) preferences.minimumPercent else percent.toInt(), personalization, briefing))
        }, enabled = valid && !busy) { Text("Save preferences") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
private fun NumberSetting(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, { change(it.filter(Char::isDigit).take(19)) }, label = { Text(label) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun PreferenceToggle(label: String, value: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, change, enabled = enabled, modifier = Modifier.semantics { contentDescription = label })
    }
}
