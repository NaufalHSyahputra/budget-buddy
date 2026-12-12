package app.financialgps.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.addIdr
import app.financialgps.domain.Account
import app.financialgps.domain.AccountCashflowEngine
import app.financialgps.domain.DashboardDebtPosition
import app.financialgps.domain.DashboardUpcoming
import app.financialgps.domain.DashboardWidget
import app.financialgps.domain.DashboardWidget.*
import app.financialgps.domain.UpcomingKind
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrows_clockwise
import app.financialgps.resources.allDrawableResources
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_credit_card
import app.financialgps.resources.ph_hand_coins
import app.financialgps.resources.ph_piggy_bank
import app.financialgps.resources.ph_plus
import app.financialgps.ui.assets.assetIcon
import app.financialgps.ui.assets.assetPreset
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.budgets.percentLabel
import app.financialgps.ui.components.FinanceBadge
import app.financialgps.ui.components.CategoryBubble
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.StatusPill
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.navigation.BudgetSummary
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.navigation.compareRatios
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.recurring.RecurringCategoryBubble
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.wallets.TactileWalletCard
import app.financialgps.ui.wallets.resolvedCardStyle
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import org.jetbrains.compose.resources.painterResource

internal data class HomeWidgetActions(
    val wallets: () -> Unit,
    val walletDetail: (Long) -> Unit,
    val pay: (Long, Long) -> Unit,
    val upcoming: (DashboardUpcoming) -> Unit,
    val savings: () -> Unit,
    val newPocket: () -> Unit,
    val topUpPocket: (String) -> Unit,
    val review: () -> Unit,
    val budgets: () -> Unit,
    val newBudget: () -> Unit,
    val budget: (Long) -> Unit,
    val debts: () -> Unit,
    val settleDebt: (String) -> Unit,
    val automationInbox: () -> Unit = {},
)

internal val DashboardWidget.icon
    get() = Res.allDrawableResources.getValue(iconKey.replace('-', '_'))

internal val DashboardWidget.iconColor get() = when (this) {
    STAGING_INBOX, MY_WALLETS -> PresetColor.INDIGO
    CREDIT_PAYLATER -> PresetColor.CRIMSON
    UPCOMING_BILLS_MATURITIES -> PresetColor.SAPPHIRE
    SAVINGS_GOALS -> PresetColor.EMERALD
    NEEDS_REVIEW -> PresetColor.AMBER
    CATEGORY_BUDGETS -> PresetColor.MAUVE
    BORROW_LEND -> PresetColor.TEAL
}

@Composable
internal fun HomeWidget(widget: DashboardWidget, data: FinanceScreenData, masked: Boolean, actions: HomeWidgetActions) {
    when (widget) {
        STAGING_INBOX -> app.financialgps.ui.automation.AutomationBanner(data.snapshot.pendingStagingCount, actions.automationInbox)
        MY_WALLETS -> MyWalletsWidget(data.dashboard, masked, actions)
        CREDIT_PAYLATER -> CreditPayLaterWidget(data, masked, actions)
        UPCOMING_BILLS_MATURITIES -> UpcomingWidget(data, masked, actions)
        SAVINGS_GOALS -> SavingsGoalsWidget(data.dashboard, masked, actions)
        NEEDS_REVIEW -> NeedsReviewWidget(data.dashboard, masked, actions.review)
        CATEGORY_BUDGETS -> CategoryBudgetsWidget(data.dashboard, masked, actions)
        BORROW_LEND -> BorrowLendWidget(data, masked, actions)
    }
}

@Composable
internal fun DashboardCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.card(),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, if (LocalAppWindowSizeClass.current.isWide) colors.outlineVariant else colors.outline),
    ) {
        Column(Modifier.padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm), content = content)
    }
}

@Composable
private fun WidgetHeader(widget: DashboardWidget, action: String? = null, onAction: () -> Unit = {}, count: Int? = null) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically) {
        PastelIconBubble(widget.icon, widget.iconColor)
        SingleLineText(widget.title, Modifier.weight(1f), style = typography.titleMd)
        if (count != null) StatusPill(count.toString(), colors.surfaceContainerLow, colors.onSurfaceVariant)
        if (action != null) WidgetAction(action, onAction)
    }
}

@Composable
private fun WidgetAction(label: String, onClick: () -> Unit) {
    TextButton(onClick, Modifier.heightIn(min = 44.dp)) {
        SingleLineText(label, style = LocalAppTypography.current.labelMd, color = LocalAppColors.current.primary)
    }
}

@Composable
internal fun DashboardAmount(label: String, amount: Long, masked: Boolean, modifier: Modifier, tint: Color) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SingleLineText(label, style = LocalAppTypography.current.labelSm, color = LocalAppColors.current.onSurfaceVariant)
        PrivacyAmountText(amount, masked, Modifier.fillMaxWidth(), color = tint)
    }
}

@Composable
private fun MyWalletsWidget(dashboard: HomeDashboardData, masked: Boolean, actions: HomeWidgetActions) = DashboardCard {
    WidgetHeader(MY_WALLETS, "Manage", actions.wallets)
    if (dashboard.wallets.isEmpty()) Text("Add a wallet to see its balance here.",
        style = LocalAppTypography.current.bodySm, color = LocalAppColors.current.onSurfaceVariant)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(dashboard.wallets, key = { it.id }) { wallet ->
            val details = wallet.details
            TactileWalletCard(details.name, details.iconKey, details.resolvedCardStyle,
                wallet.balance, compact = true, masked = masked, onClickLabel = "Open wallet details",
                onClick = { actions.walletDetail(wallet.id) })

        }
    }
}

@Composable
private fun CreditPayLaterWidget(data: FinanceScreenData, masked: Boolean, actions: HomeWidgetActions) = DashboardCard {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val dashboard = data.dashboard
    val credit = dashboard.credit
    WidgetHeader(CREDIT_PAYLATER, "View all", actions.wallets)
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.standard).padding(AppSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        DashboardAmount("Total Owed", credit.totalOwed, masked, Modifier.weight(0.85f), colors.onErrorContainer)
        DashboardAmount("Cash left after bills", credit.cashAfterBills, masked, Modifier.weight(1.15f),
            if (credit.cashAfterBills < 0) colors.onErrorContainer else colors.onSuccessContainer)
    }
    credit.accounts.sortedWith(compareByDescending<Account> { it.balance < 0 }.thenBy { it.sortOrder })
        .take(3).forEach { account ->
            val utilization = AccountCashflowEngine.creditUtilization(account)
            val due = dashboard.creditDue[account.id]?.firstOrNull()
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(AppShapes.sm)
                    .clickable(role = Role.Button, onClickLabel = if (utilization.debt > 0) "Pay bill" else "View account") {
                        if (utilization.debt > 0L) actions.pay(account.id, due?.amount ?: utilization.debt)
                        else actions.walletDetail(account.id)
                    }.padding(vertical = AppSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    SingleLineText(account.details.name, Modifier.weight(1f), style = typography.labelLg)
                    PrivacyAmountText(account.balance, masked, Modifier.weight(0.85f),
                        color = if (account.balance < 0) colors.onErrorContainer else colors.onSurface, textAlign = TextAlign.End)
                    FinanceIcon(Res.drawable.ph_caret_right, 14.dp, colors.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically) {
                    val limit = utilization.creditLimit
                    SingleLineText(
                        if (limit == null) "No credit limit set"
                        else if (masked) "Credit limit •••" else "${percentLabel(utilization.debt, limit)} of ${limit.formatIdr()} used",
                        Modifier.weight(1f), style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant,
                    )
                    due?.let { DuePill(it, data.today) }
                }
                utilization.creditLimit?.takeUnless { masked }?.let { limit ->
                    ProgressBar(ratio(utilization.debt, limit), progressTint(utilization.debt, limit))
                }
            }
        }
}

@Composable
private fun UpcomingWidget(data: FinanceScreenData, masked: Boolean, actions: HomeWidgetActions) = DashboardCard {
    val items = data.dashboard.upcoming
    var expanded by rememberSaveable { mutableStateOf(false) }
    WidgetHeader(UPCOMING_BILLS_MATURITIES, count = items.size)
    (if (expanded) items else items.take(4)).forEach { item ->
        val icon = when (item.kind) {
            UpcomingKind.RECURRING -> Res.drawable.ph_arrows_clockwise
            UpcomingKind.CREDIT -> Res.drawable.ph_credit_card
            UpcomingKind.DEPOSIT -> Res.drawable.ph_piggy_bank
            UpcomingKind.BORROW, UpcomingKind.LEND -> Res.drawable.ph_hand_coins
        }
        val inset = LocalAppColors.current
        Row(
            Modifier.fillMaxWidth().clip(AppShapes.standard).background(inset.surfaceContainerLow)
                .clickable(role = Role.Button, onClickLabel = "Open ${item.title}") { actions.upcoming(item) }
                .heightIn(min = 52.dp).padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
        ) {
            val recurring = if (item.kind == UpcomingKind.RECURRING)
                data.openRecurring.firstOrNull { it.occurrence.id == item.id } else null
            if (recurring != null) RecurringCategoryBubble(recurring.series, data)
            else PastelIconBubble(icon, when (item.kind) {
                UpcomingKind.RECURRING -> PresetColor.SAPPHIRE
                UpcomingKind.CREDIT -> PresetColor.CRIMSON
                UpcomingKind.DEPOSIT -> PresetColor.EMERALD
                UpcomingKind.BORROW, UpcomingKind.LEND -> PresetColor.TEAL
            })
            Column(Modifier.weight(1f)) {
                SingleLineText(item.title, style = LocalAppTypography.current.labelMd)
                PrivacyAmountText(item.amount, masked, style = LocalAppTypography.current.labelSm)
            }
            DuePill(item, data.today)
        }
    }
    if (items.size > 4) WidgetAction(if (expanded) "Show fewer" else "See all ${items.size}") { expanded = !expanded }
}

@Composable
private fun DuePill(item: DashboardUpcoming, today: LocalDate) {
    val colors = LocalAppColors.current
    val days = today.daysUntil(item.date)
    val maturity = item.kind == UpcomingKind.DEPOSIT
    val label = when {
        days < 0 && maturity -> "Matured"
        days < 0 -> "Overdue"
        days == 0 && maturity -> "Matures today"
        days == 0 -> "Due today"
        maturity -> "Matures in ${days}d"
        else -> "In ${days}d"
    }
    when {
        maturity -> StatusPill(label, colors.successContainer, colors.onSuccessContainer)
        days < 0 -> StatusPill(label, colors.errorContainer, colors.onErrorContainer)
        else -> StatusPill(label, colors.warningContainer, colors.onWarningContainer)
    }
}

@Composable
private fun SavingsGoalsWidget(dashboard: HomeDashboardData, masked: Boolean, actions: HomeWidgetActions) = DashboardCard {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    WidgetHeader(SAVINGS_GOALS, "Manage", actions.savings)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DashboardAmount("Total saved", dashboard.totalSaved, masked, Modifier.weight(1f), colors.onSurface)
        WidgetAction("Add pocket", actions.newPocket)
    }
    dashboard.pockets.take(3).forEach { pocket ->
        Column(
            Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.standard).padding(horizontal = AppSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        ) {
            val target = pocket.details.target
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                PastelIconBubble(assetIcon(pocket.details.iconKey, pocket.details.type), assetPreset(pocket.details.colorHex),
                    size = 40.dp)
                Column(Modifier.weight(1f).padding(vertical = AppSpacing.xs)) {
                    SingleLineText(pocket.details.name, style = typography.labelMd)
                    if (target != null && !masked) {
                        SingleLineText("${pocket.principal.formatIdr()} / ${target.formatIdr()}", style = typography.labelSm.tabularNumerals())
                    } else PrivacyAmountText(pocket.principal, masked, style = typography.labelSm)
                }
                if (target != null && !masked) {
                    SingleLineText(percentLabel(pocket.principal, target), Modifier.widthIn(max = 66.dp),
                        style = typography.labelSm.tabularNumerals(), color = colors.onSuccessContainer)
                }
                HeaderButton(Res.drawable.ph_plus, "Add funds to ${pocket.details.name}") { actions.topUpPocket(pocket.id) }
            }
            if (target != null && !masked) {
                Column(Modifier.padding(bottom = AppSpacing.sm)) {
                    ProgressBar(ratio(pocket.principal, target), colors.primary, colors.surfaceContainerHigh)
                }
            }
        }
    }
}

@Composable
private fun NeedsReviewWidget(dashboard: HomeDashboardData, masked: Boolean, onReview: () -> Unit) = DashboardCard {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    WidgetHeader(NEEDS_REVIEW, "Review", onReview)
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.standard).padding(AppSpacing.md),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        val count = dashboard.review.count
        val noun = if (count == 1) "transaction" else "transactions"
        val label = if (dashboard.review.allInOthers) "$count $noun in Others" else "$count $noun to review"
        SingleLineText(label, Modifier.weight(1f), style = typography.labelMd.tabularNumerals(), color = colors.onWarningContainer)
        PrivacyAmountText(dashboard.review.amount, masked, Modifier.weight(0.68f), textAlign = TextAlign.End)
    }
}

@Composable
internal fun CategoryBudgetsWidget(
    dashboard: HomeDashboardData, masked: Boolean, actions: HomeWidgetActions,
    budgets: List<BudgetSummary> = dashboard.budgets,
) = DashboardCard {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    WidgetHeader(CATEGORY_BUDGETS, "Edit budgets", actions.budgets)
    dashboard.safeToSpendToday?.let { daily ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically) {
            if (budgets.isNotEmpty() && !masked) {
                val limit = budgets.fold(0L) { sum, item -> addIdr(sum, item.progress.effectiveLimit) }
                val spent = budgets.fold(0L) { sum, item -> addIdr(sum, item.progress.spentAmount) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    SingleLineText("Category budgets", style = typography.labelSm, color = colors.onSurfaceVariant)
                    ProgressBar(ratio(spent, limit), progressTint(spent, limit))
                }
            }
            FinanceBadge(if (masked) "Rp ••••••• / day" else "${daily.formatIdr()} / day")
        }
    }
    if (budgets.isEmpty()) {
        Text("Add a budget to track category spending.", style = LocalAppTypography.current.bodySm,
            color = LocalAppColors.current.onSurfaceVariant)
        SecondaryAction("Set Budget", actions.newBudget)
    }
    budgets.take(4).forEach { budget ->
        val progress = budget.progress
        val fraction = ratio(progress.spentAmount, progress.effectiveLimit)
        Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(AppShapes.sm)
            .clickable(role = Role.Button) { actions.budget(budget.stored.id) }.padding(vertical = AppSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                CategoryBubble(budget.category)
                SingleLineText(budget.category.name.categoryDisplayName(), Modifier.weight(1f), style = typography.labelLg)
                if (!masked) SingleLineText(percentLabel(progress.spentAmount, progress.effectiveLimit),
                    Modifier.widthIn(max = 72.dp), style = typography.labelMd.tabularNumerals(), color = progressTint(progress.spentAmount, progress.effectiveLimit))
            }
            if (!masked) {
                ProgressBar(fraction, progressTint(progress.spentAmount, progress.effectiveLimit))
                SingleLineText("${progress.spentAmount.formatIdr()} / ${progress.effectiveLimit.formatIdr()}",
                    style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
                SingleLineText(
                    if (progress.remainingAmount < 0) "${(-progress.remainingAmount).formatIdr()} over budget"
                    else "${progress.remainingAmount.formatIdr()} left",
                    style = typography.labelSm.tabularNumerals(),
                    color = if (progress.remainingAmount < 0) colors.onErrorContainer else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BorrowLendWidget(data: FinanceScreenData, masked: Boolean, actions: HomeWidgetActions) = DashboardCard {
    val dashboard = data.dashboard
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    WidgetHeader(BORROW_LEND, "Open", actions.debts)
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.standard).padding(AppSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        DebtAmount("Owed to You", dashboard.owedToYou, masked, Modifier.weight(1f), colors.onSuccessContainer)
        DebtAmount("You Owe", dashboard.youOwe, masked, Modifier.weight(1f), colors.onErrorContainer)
    }
    dashboard.priorityDebt?.let { debt ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            Column(Modifier.weight(1f)) {
                SingleLineText(debt.counterparty, style = typography.labelLg)
                debt.dueDate?.let { date ->
                    val label = when {
                        date < data.today -> "Overdue · ${date.shortLabel()}"
                        date == data.today -> "Due today"
                        else -> "Due ${date.shortLabel()}"
                    }
                    SingleLineText(label, style = typography.labelSm.tabularNumerals(),
                        color = if (date < data.today) colors.onErrorContainer else colors.onSurfaceVariant)
                }
            }
            WidgetAction("Settle") { actions.settleDebt(debt.id) }
        }
    }
}

@Composable
private fun DebtAmount(label: String, position: DashboardDebtPosition, masked: Boolean, modifier: Modifier, tint: Color) {
    Column(modifier) {
        DashboardAmount(label, position.amount, masked, Modifier.fillMaxWidth(), tint)
        SingleLineText(if (position.people == 1) "1 person" else "${position.people} people",
            style = LocalAppTypography.current.labelSm.tabularNumerals(), color = LocalAppColors.current.onSurfaceVariant)
    }
}

private fun ratio(amount: Long, limit: Long) = (amount.toDouble() / limit).coerceIn(0.0, 1.0).toFloat()

@Composable
private fun progressTint(amount: Long, limit: Long): Color {
    val colors = LocalAppColors.current
    return when {
        amount >= limit -> colors.error
        compareRatios(amount, limit, 4L, 5L) >= 0 -> colors.warning
        else -> colors.success
    }
}
