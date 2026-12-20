package app.financialgps.ui.home

import app.financialgps.ui.components.PastelIconBubble
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.CreditCardDueAlert
import app.financialgps.domain.MascotMood
import app.financialgps.domain.formatIdr
import app.financialgps.ui.components.MascotCompanionBadge
import app.financialgps.ui.components.AnimatedRupiahText
import app.financialgps.ui.theme.heroWash
import app.financialgps.domain.DailyReminderSettings
import app.financialgps.domain.DashboardWidget
import app.financialgps.domain.DashboardWidgetConfig
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.ReminderEngine
import app.financialgps.domain.TemplateDetails
import app.financialgps.resources.Res
import app.financialgps.resources.ph_push_pin
import app.financialgps.resources.ph_scan
import app.financialgps.resources.ph_sliders_horizontal
import app.financialgps.resources.ph_warning_circle
import app.financialgps.resources.ph_wallet
import app.financialgps.resources.ph_x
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
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.theme.AppShapes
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

@Composable
internal fun HomeLanding(
    data: FinanceScreenData,
    widgets: List<DashboardWidgetConfig>,
    showSavingsRate: Boolean,
    celebrating: Boolean,
    workspace: HomeWorkspaceActions?,
    masked: Boolean,
    onMaskedChange: (Boolean) -> Unit,
    onCustomize: () -> Unit,
    onAssistant: (() -> Unit)?,
    onScan: (() -> Unit)?,
    onReports: (() -> Unit)?,
    simpleFinance: Boolean,
    syncStatus: String? = null,
    onTemplate: (TemplateDetails) -> Unit,
    onTransactions: () -> Unit,
    onEntry: (LedgerEntry) -> Unit,
    actions: HomeWidgetActions,
    eveningReminder: DailyReminderSettings?,
    onLog: () -> Unit,
    dismissedReminders: MutableList<String>,
    dismissedReturnFor: LocalDate?,
    onDismissReturn: (LocalDate) -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val dashboard = data.dashboard
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            SingleLineText("BudgetBuddy", style = typography.headlineMd)
            SingleLineText(data.cycle.displayLabel(), style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
        }
        if (workspace == null) HeaderButton(Res.drawable.ph_sliders_horizontal, "Customize Home", onCustomize)
        else SecondaryAction("Customize", onCustomize, icon = Res.drawable.ph_sliders_horizontal)
    }

    syncStatus?.let { SingleLineText(it, style = typography.labelSm, color = colors.onSurfaceVariant) }
    if (simpleFinance) {
        onScan?.let { scan -> SecondaryAction("Scan receipt", scan, icon = Res.drawable.ph_scan) }
    } else if (onAssistant != null) {
        SecondaryAction("Financial assistant", onAssistant, icon = Res.drawable.ph_wallet)
    }

    if (workspace == null) HomeHero(data, masked, onMaskedChange, showSavingsRate, celebrating, onReports)
    else ExecutiveStrip(data, masked, onMaskedChange, showSavingsRate, celebrating, onReports, workspace)

    if (simpleFinance) {
        val lastRecorded = remember(data, dismissedReturnFor) { data.returnPromptDate(dismissedReturnFor) }
        if (lastRecorded != null) {
            FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.sm) {
                Text("Last recorded entry ${lastRecorded.shortLabel()}. Reports reflect recorded activity.",
                    style = typography.bodySm, color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    SecondaryAction("Continue today", { onDismissReturn(lastRecorded) })
                    SecondaryAction("Transaction history", onTransactions)
                    if (data.activeAccounts.isNotEmpty()) SecondaryAction("Review wallets", actions.wallets)
                }
            }
        }
    }

    val templates = remember(data) { data.snapshot.templates.filter { data.canUseTemplate(it.details) } }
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

    if (workspace != null) {
        val showSavingsGoals = widgets.any { it.widget == DashboardWidget.SAVINGS_GOALS && dashboard.visible(it) }
        HomeWorkspacePanels(data, masked, actions, workspace, showSavingsGoals, onTransactions, onEntry)
    }
    val visible = widgets.filter {
        dashboard.visible(it) && (workspace == null || (it.widget !in homeWorkspacePanels && it.widget != DashboardWidget.SAVINGS_GOALS))
    }
    if (visible.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            visible.forEach { config -> key(config.widget) { HomeWidget(config.widget, data, masked, actions) } }
        }
    }
    if (workspace != null) return

    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        SectionHeading("Recent Transactions", onTransactions)
        val recent = data.snapshot.ledger.take(5)
        if (recent.isEmpty()) SingleLineText("Add a transaction when you’re ready.",
            style = typography.bodySm, color = colors.onSurfaceVariant)
        else LedgerRows(recent, data, onEntry, masked, showDate = true)
    }
}

internal fun FinanceScreenData.returnPromptDate(dismissedFor: LocalDate?): LocalDate? =
    recentEntry()?.createdAt?.toLocalDateTime(zone)?.date?.takeIf { it != dismissedFor && it.daysUntil(today) >= 7 }

internal fun FinanceScreenData.homeMascotMood(masked: Boolean, celebrating: Boolean) = when {
    celebrating -> MascotMood.CELEBRATING
    masked -> MascotMood.HAPPY_RELAXED
    else -> dashboard.mascotMood
}

@Composable
private fun HomeHero(
    data: FinanceScreenData, masked: Boolean, onMaskedChange: (Boolean) -> Unit,
    showSavingsRate: Boolean, celebrating: Boolean, onReports: (() -> Unit)?,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val dashboard = data.dashboard
    val mood = data.homeMascotMood(masked, celebrating)
    val shape = AppShapes.card(compact = AppShapes.xl)
    val outline = if (LocalAppWindowSizeClass.current.isWide) Modifier.border(1.dp, colors.outlineVariant, shape) else Modifier
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.heroWash()).then(outline).padding(AppSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically) {
            SingleLineText("Wallet balance", Modifier.weight(1f), style = typography.labelMd, color = colors.onHero)
            MascotCompanionBadge(mood, 36.dp)
            PrivacyToggle(masked, onMaskedChange)
        }
        AnimatedRupiahText(dashboard.balance, masked, Modifier.fillMaxWidth(), typography.displayLgMobile, colors.onHero, hero = true)
        Row(
            Modifier.fillMaxWidth().clip(AppShapes.standard).background(colors.surfaceContainerLow)
                .padding(AppSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            Column(Modifier.weight(1f)) {
                SingleLineText("Daily Safe-to-Spend", style = typography.labelMd)
                SingleLineText(if (mood == MascotMood.CAREFUL_SAVING) "Keep an eye on spending" else "Until payday",
                    style = typography.labelSm, color = colors.onSurfaceVariant)
            }
            val allowance = dashboard.safeToSpendToday
            if (allowance == null) {
                SingleLineText("Set a category budget", Modifier.weight(0.72f),
                    style = typography.labelSm, color = colors.onSurfaceVariant)
            } else {
                AnimatedRupiahText(allowance, masked, Modifier.weight(0.72f),
                    typography.labelLg, colors.onSuccessContainer, textAlign = TextAlign.End)
            }
        }
        if (dashboard.committedBills > 0) {
            val amount = if (masked) "Rp •••••••" else dashboard.committedBills.formatIdr()
            SingleLineText("$amount committed bills left this cycle", style = typography.labelSm.tabularNumerals(), color = colors.onHero)
        }
        Row(
            Modifier.fillMaxWidth().clip(AppShapes.standard).background(colors.surfaceContainerLow)
                .then(if (onReports != null) Modifier.clickable(role = Role.Button,
                    onClickLabel = "Open Reports Overview", onClick = onReports) else Modifier)
                .heightIn(min = 44.dp).padding(AppSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DashboardAmount("Income", data.cashflow.income, masked, Modifier.weight(1f), colors.onSuccessContainer)
            DashboardAmount("Spending", data.cashflow.expense, masked, Modifier.weight(1f), colors.onErrorContainer)
            if (showSavingsRate && dashboard.savingsRate != null) {
                Column(Modifier.weight(1f)) {
                    SingleLineText("Savings Rate", style = typography.labelSm, color = colors.onSurfaceVariant)
                    SingleLineText(if (masked) "•••" else "${dashboard.savingsRate}%", style = typography.labelLg.tabularNumerals(),
                        color = if (data.cashflow.expense > data.cashflow.income) colors.onErrorContainer else colors.onSuccessContainer)
                }
            }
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
