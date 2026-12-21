package app.financialgps.ui.home

import app.financialgps.ui.components.PastelIconBubble
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.CreditCardDueAlert
import app.financialgps.domain.MascotMood
import app.financialgps.domain.DailyReminderSettings
import app.financialgps.domain.DashboardWidget
import app.financialgps.domain.DashboardWidgetConfig
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.ReminderEngine
import app.financialgps.domain.ReportWindow
import app.financialgps.domain.TemplateDetails
import app.financialgps.resources.Res
import app.financialgps.resources.ph_push_pin
import app.financialgps.resources.ph_scan
import app.financialgps.resources.ph_sliders_horizontal
import app.financialgps.resources.ph_warning_circle
import app.financialgps.resources.ph_wallet
import app.financialgps.resources.ph_x
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.components.BudgetBuddyMascot
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.PrivacyToggle
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SectionHeading
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.StatusPill
import app.financialgps.ui.components.displayLabel
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.LedgerRows
import app.financialgps.ui.transactions.canUseTemplate
import app.financialgps.ui.transactions.recentEntry
import app.financialgps.ui.wallets.dueLabel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.delay
import kotlin.time.Clock

internal data class HomeReturnDismissal(val dismissedFor: LocalDate?, val dismiss: (LocalDate) -> Unit)

@Composable
internal fun HomeLanding(
    data: FinanceScreenData,
    widgets: List<DashboardWidgetConfig>,
    showSavingsRate: Boolean,
    hasSavedLayout: Boolean,
    refreshing: Boolean,
    workspace: HomeWorkspaceActions?,
    masked: Boolean,
    onMaskedChange: (Boolean) -> Unit,
    onCustomize: () -> Unit,
    onAssistant: (() -> Unit)?,
    onScan: (() -> Unit)?,
    onReports: ((ReportWindow) -> Unit)?,
    onSpendingSettings: (() -> Unit)?,
    simpleFinance: Boolean,
    syncStatus: String? = null,
    onTemplate: (TemplateDetails) -> Unit,
    onTransactions: () -> Unit,
    onEntry: (LedgerEntry) -> Unit,
    actions: HomeWidgetActions,
    eveningReminder: DailyReminderSettings?,
    onLog: () -> Unit,
    dismissedReminders: MutableList<String>,
    returnDismissal: HomeReturnDismissal?,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BudgetBuddyMascot(MascotMood.HAPPY_RELAXED, Modifier.size(32.dp))
        Column(Modifier.weight(1f)) {
            Text("Home", style = typography.headlineMd)
            Text(data.today.shortLabel(), style = typography.bodySm, color = colors.onSurfaceVariant)
        }
        HeaderButton(Res.drawable.ph_sliders_horizontal, "Customize Home", onCustomize)
    }

    if (refreshing) {
        Text("Updating ledger · showing previous figures", style = typography.bodySm, color = colors.onSurfaceVariant)
    }

    if (simpleFinance && !refreshing && !masked && returnDismissal != null) {
        val lastRecorded = remember(data, returnDismissal.dismissedFor) { data.returnPromptDate(returnDismissal.dismissedFor) }
        if (lastRecorded != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                Text("Last entry recorded ${lastRecorded.shortLabel()}", Modifier.weight(1f),
                    style = typography.bodySm, color = colors.onSurfaceVariant)
                HeaderButton(Res.drawable.ph_x, "Dismiss last recorded entry", { returnDismissal.dismiss(lastRecorded) })
            }
        }
    }

    val freshReview = !hasSavedLayout && widgets.any { it.widget == DashboardWidget.STAGING_INBOX && it.isEnabled }
    if (freshReview) HomeWidget(DashboardWidget.STAGING_INBOX, data, masked, actions)

    val overview: @Composable () -> Unit = {
        HomeHero(data, masked, onMaskedChange, showSavingsRate)
        if (onSpendingSettings != null) app.financialgps.ui.budgets.DailySpendingCard(data, masked, onSpendingSettings)
        if (workspace != null) HomeWorkspaceEntryActions(data, workspace)
        if (simpleFinance) {
            onScan?.let { scan -> SecondaryAction("Scan receipt", scan, icon = Res.drawable.ph_scan) }
        } else if (onAssistant != null) {
            SecondaryAction("Financial assistant", onAssistant, icon = Res.drawable.ph_wallet)
        }
    }
    val configuredWidgets: @Composable () -> Unit = {
        if (!hasSavedLayout && workspace == null && widgets.none { it.widget == DashboardWidget.MY_WALLETS && it.isEnabled }) {
            HomeWidget(DashboardWidget.MY_WALLETS, data, masked, actions)
        }
        widgets.forEach { config ->
            if (!config.isEnabled || freshReview && config.widget == DashboardWidget.STAGING_INBOX ||
                workspace != null && (config.widget in homeWorkspacePanels ||
                    !hasSavedLayout && config.widget == DashboardWidget.CATEGORY_BUDGETS)) return@forEach
            key(config.widget) {
                when (config.widget) {
                    DashboardWidget.STAGING_INBOX, DashboardWidget.CATEGORY_BUDGETS,
                    DashboardWidget.RECORDED_SPENDING -> HomeWidget(config.widget, data, masked, actions, onReports)
                    else -> if (data.dashboard.visible(config)) HomeWidget(config.widget, data, masked, actions)
                }
            }
        }
    }

    if (workspace == null) {
        overview()
        configuredWidgets()
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            SectionHeading("Recent transactions", onTransactions)
            val recent = data.snapshot.ledger.take(5)
            if (recent.isEmpty()) Text("No transactions recorded yet", style = typography.bodySm, color = colors.onSurfaceVariant)
            else LedgerRows(recent, data, onEntry, masked, showDate = true)
        }
    } else {
        HomeWorkspacePanels(
            data, masked, actions, workspace, onTransactions, onEntry,
            primary = { overview(); configuredWidgets() },
            planning = {
                if (!hasSavedLayout && widgets.any { it.widget == DashboardWidget.CATEGORY_BUDGETS && it.isEnabled }) {
                    HomeWidget(DashboardWidget.CATEGORY_BUDGETS, data, masked, actions)
                }
            },
        )
    }

    syncStatus?.let { Text(it, style = typography.labelSm, color = colors.onSurfaceVariant) }
    val templates = remember(data) {
        if (data.enabled(app.financialgps.domain.FeatureFlag.TEMPLATES))
            data.snapshot.templates.filter { data.canUseTemplate(it.details) } else emptyList()
    }
    if (templates.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            SingleLineText("Pinned Templates", style = typography.titleMd)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                items(templates, key = { it.id }) { template ->
                    SecondaryAction(template.details.name, { onTemplate(template.details) }, Modifier.widthIn(max = 208.dp),
                        icon = Res.drawable.ph_push_pin, tactile = true)
                }
            }
        }
    }

    if (workspace == null && widgets.none { it.widget == DashboardWidget.UPCOMING_BILLS_MATURITIES && it.isEnabled }) {
        for (bill in data.due) {
            val reminderKey = "${bill.accountId}:${bill.dueDate}"
            if (reminderKey !in dismissedReminders) {
                DueBanner(bill, masked, { dismissedReminders.add(reminderKey) }) { actions.pay(bill.accountId, bill.amountDue) }
            }
        }
    }
    if (eveningReminder?.enabled == true && !data.loggedToday && "evening" !in dismissedReminders) {
        val now by produceState(Clock.System.now()) {
            while (true) {
                delay(30_000)
                value = Clock.System.now()
            }
        }
        if (now >= ReminderEngine.at(data.today, eveningReminder.hour, eveningReminder.minute, data.zone)) {
            FinanceCard(Modifier.fillMaxWidth(), containerColor = colors.primaryContainer, padding = AppSpacing.sm) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SingleLineText("Log today’s transactions", Modifier.weight(1f).padding(end = AppSpacing.sm), style = typography.labelMd)
                    SecondaryAction("Log Now", onLog)
                    HeaderButton(Res.drawable.ph_x, "Dismiss reminder") { dismissedReminders.add("evening") }
                }
            }
        }
    }


}

internal fun FinanceScreenData.returnPromptDate(dismissedFor: LocalDate?): LocalDate? {
    if (snapshot.pendingStagingCount > 0) return null
    return recentEntry()?.createdAt?.toLocalDateTime(zone)?.date?.takeIf { it != dismissedFor && it.daysUntil(today) >= 7 }
}

@Composable
private fun HomeHero(
    data: FinanceScreenData,
    masked: Boolean,
    onMaskedChange: (Boolean) -> Unit,
    showSavingsRate: Boolean,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val kpis = data.dashboard.executive
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.xl, spacing = AppSpacing.sm) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Included wallet balance", Modifier.weight(1f), style = typography.labelMd, color = colors.onSurfaceVariant)
            PrivacyToggle(masked, onMaskedChange)
        }
        PrivacyAmountText(kpis.includedBalance, masked, Modifier.fillMaxWidth(), style = typography.displayLgMobile, hero = true)
        Text("Cycle · ${data.cycle.displayLabel()}", style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
        Text("Next cycle ${data.nextCycle.shortLabel()} · ${kpis.daysLeft} ${if (kpis.daysLeft == 1) "day" else "days"}",
            style = typography.labelMd.tabularNumerals())
        ProgressBar(kpis.cycleProgress.coerceIn(0f, 1f), colors.primary)
        if (showSavingsRate && !masked) data.dashboard.savingsRate?.let {
            Text("$it% cycle savings rate", style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun DueBanner(alert: CreditCardDueAlert, masked: Boolean, onDismiss: () -> Unit, onPay: () -> Unit) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    FinanceCard(Modifier.fillMaxWidth(), containerColor = colors.warningContainer, padding = AppSpacing.sm) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically) {
            PastelIconBubble(Res.drawable.ph_warning_circle, colors.onWarningContainer)
            Column(Modifier.weight(1f)) {
                SingleLineText(alert.accountName, style = typography.labelLg, color = colors.onWarningContainer)
                StatusPill(alert.dueLabel(), colors.surfaceContainerLow, colors.onWarningContainer)
                PrivacyAmountText(alert.amountDue, masked, style = typography.labelSm, color = colors.onWarningContainer)
            }
            TextButton(onClick = onPay, modifier = Modifier.heightIn(min = 44.dp)) {
                SingleLineText("Pay", style = typography.labelMd, color = colors.onWarningContainer)
            }
            HeaderButton(Res.drawable.ph_x, "Dismiss bill reminder", onDismiss)
        }
    }
}
