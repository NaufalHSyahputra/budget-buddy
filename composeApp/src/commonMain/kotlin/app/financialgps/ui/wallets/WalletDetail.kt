package app.financialgps.ui.wallets

import app.financialgps.ui.components.FittedNumberText
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.RecurringSeries
import app.financialgps.domain.RecurringStatus
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.addIdr
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.WorkspaceLink
import app.financialgps.data.spendingEligible
import app.financialgps.domain.Account
import app.financialgps.domain.AccountCashflowEngine
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.CreditCardDueAlert
import app.financialgps.domain.CreditUtilization
import app.financialgps.domain.ReminderEngine
import kotlinx.datetime.daysUntil
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.formatIdr
import app.financialgps.domain.isCashAccount
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrows_left_right
import app.financialgps.resources.ph_clock
import app.financialgps.resources.ph_pencil_simple
import app.financialgps.resources.ph_sliders_horizontal
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.budgets.percentLabel
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.PrivacyAmountText
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.StatusPill
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.home.CashflowCard
import app.financialgps.ui.navigation.AppWindowSizeClass
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.GroupedLedger
import org.jetbrains.compose.resources.DrawableResource

@Composable
internal fun WalletDetail(
    data: FinanceScreenData,
    accountId: Long,
    onBack: () -> Unit,
    onEdit: (Account) -> Unit,
    onTransfer: (Account) -> Unit,
    onPay: (Account, Long) -> Unit,
    onAdjust: (Account) -> Unit,
    onEntry: (LedgerEntry) -> Unit,
    masked: Boolean = false,
    onInstallment: (RecurringSeries) -> Unit = {},
    actions: WalletActions,
    busy: Boolean,
) {
    val typography = LocalAppTypography.current
    val account = data.accounts[accountId]
    ScreenHeader("Wallet Details", onBack) {
        if (account != null) HeaderButton(Res.drawable.ph_pencil_simple, "Edit wallet") { onEdit(account) }
    }
    if (account == null) return

    WalletSummary(data, account, onTransfer, onPay, onAdjust, masked, onInstallment)
    WalletPreferenceActions(data, account, actions, masked, busy)
    SingleLineText("Transactions in ${account.details.name}", style = typography.titleMd)
    GroupedLedger(data.walletLedger(accountId), data, onEntry, walletId = accountId, masked = masked)
}

@Composable
internal fun WalletPreferenceActions(
    data: FinanceScreenData, account: Account, actions: WalletActions, masked: Boolean, busy: Boolean,
) {
    if (account.isArchived) return
    val preferences = data.snapshot.walletPreferences
    val favorite = account.id in preferences.favorites
    val default = account.id == preferences.defaultWallet
    if (account.details.group == AccountGroup.E_WALLET && actions.cardReviewStore != null) {
        FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
            app.financialgps.ui.cards.CardBalanceReview(actions.cardReviewStore, account, masked, busy)
        }
    }
    FinanceCard(Modifier.fillMaxWidth()) {
        app.financialgps.ui.components.SecondaryAction("Add Transaction", { actions.onAddTransaction(account.id) },
            Modifier.fillMaxWidth(), enabled = !busy)
        if (account.details.group == AccountGroup.E_WALLET) actions.onCardScan?.let { scan ->
            app.financialgps.ui.components.SecondaryAction("Scan a card", { scan(account.id) },
                Modifier.fillMaxWidth(), enabled = !busy)
        }
        app.financialgps.ui.assets.AssetSwitch("Favorite on Home", favorite, !busy) {
            actions.onFavorite(account.id, it)
        }
        app.financialgps.ui.assets.AssetSwitch("Default transaction wallet", default, !busy) {
            actions.onDefaultWallet(account.id.takeIf { _ -> it })
        }
        if (data.enabled(app.financialgps.domain.FeatureFlag.SAFE_TO_SPEND) && account.details.group != AccountGroup.CREDIT_CARD) {
            app.financialgps.ui.assets.AssetSwitch("Include in Safe-to-Spend", account.spendingEligible(preferences), !busy) {
                actions.onSpendingEligibility(account.id, it)
            }
        }
    }
}

@Composable
internal fun WalletSummary(
    data: FinanceScreenData,
    account: Account,
    onTransfer: (Account) -> Unit,
    onPay: (Account, Long) -> Unit,
    onAdjust: (Account) -> Unit,
    masked: Boolean = false,
    onInstallment: (RecurringSeries) -> Unit = {},
) {
    val billBalance = data.regularCreditAccounts.getValue(account.id).balance
    val due = account.details.dueDay?.takeIf { billBalance < 0L }?.let { day ->
        val date = ReminderEngine.nextDue(data.today, day)
        CreditCardDueAlert(account.id, account.details.name, data.today, date,
            -billBalance, data.today.daysUntil(date))
    }
    val canTransfer = if (account.details.group == AccountGroup.CREDIT_CARD)
        data.accounts.values.any { it.details.group.isCashAccount } else data.accounts.size > 1
    WalletHero(
        account, due, billBalance, canTransfer, onTransfer = { onTransfer(account) },
        onPay = { onPay(account, it) }, onAdjust = { onAdjust(account) }, masked = masked,
    )
    if (account.details.group == AccountGroup.CREDIT_CARD) {
        val series = data.snapshot.recurringSeries.filter {
            it.walletId == account.id && it.installment != null && it.status == RecurringStatus.ACTIVE
        }
        if (series.isNotEmpty()) CreditInstallmentBreakdown(account, series, masked, onInstallment)
    }
    CashflowCard(data.walletCashflow(account.id), masked = masked, wallet = true)
}

@Composable
private fun CreditInstallmentBreakdown(account: Account, series: List<RecurringSeries>, masked: Boolean,
    onInstallment: (RecurringSeries) -> Unit) {
    val type = LocalAppTypography.current
    val use = AccountCashflowEngine.creditUtilization(account)
    val outstanding = series.fold(0L) { total, plan -> addIdr(total, checkNotNull(plan.installment).remaining) }
    val regular = (use.debt - outstanding).coerceAtLeast(0)
    fun amount(value: Long) = if (masked) MaskedIdr else value.formatIdr()
    FinanceCard(Modifier.fillMaxWidth(), padding = 12.dp, spacing = 8.dp) {
        SingleLineText("Credit & Installments", style = type.titleMd)
        use.creditLimit?.let { SingleLineText("Total limit · ${amount(it)}", style = type.bodySm.tabularNumerals()) }
        SingleLineText("Regular debt · ${amount(regular)}", style = type.bodySm.tabularNumerals())
        SingleLineText("Remaining installments · ${amount(outstanding)}", style = type.bodySm.tabularNumerals())
        use.creditLimit?.let { SingleLineText("Available limit · ${amount((it - use.debt).coerceAtLeast(0))}",
            style = type.labelLg.tabularNumerals()) }
        series.forEach { plan ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SingleLineText(plan.title, style = type.labelLg)
                    SingleLineText("Due ${plan.nextDue.shortLabel()}", style = type.labelSm.tabularNumerals())
                }
                WorkspaceLink("Pay Next", { onInstallment(plan) }, enabled = !account.isArchived)
            }
        }
    }
}

@Composable
private fun WalletHero(
    account: Account,
    due: CreditCardDueAlert?,
    billBalance: Long,
    canTransfer: Boolean,
    onTransfer: () -> Unit,
    onPay: (Long) -> Unit,
    onAdjust: () -> Unit,
    masked: Boolean,
) {
    val details = account.details
    val cardColors = rememberWalletCardPalette(details.resolvedCardStyle)
    val typography = LocalAppTypography.current
    val type = WalletType.resolve(details.group, details.creditType, details.name)
    val utilization = if (details.group == AccountGroup.CREDIT_CARD) AccountCashflowEngine.creditUtilization(account) else null
    val owed = due?.amountDue ?: -billBalance.coerceAtMost(0L)
    Column(
        Modifier.fillMaxWidth().walletCardBackground(cardColors).padding(AppSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            WalletCardIcon(details.iconKey, cardColors)
            SingleLineText(details.name, Modifier.weight(1f), style = typography.headlineMd, color = cardColors.onCard)
            StatusPill(type.label, cardColors.iconBadgeBackground, cardColors.onCard)
        }
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            SingleLineText(
                if (due != null) "Unpaid Balance" else "Current Balance",
                style = typography.labelMd, color = cardColors.balanceLabel,
            )
            PrivacyAmountText(
                account.balance, masked = masked, Modifier.fillMaxWidth(), style = typography.displayLgMobile,
                color = cardColors.onCard, hero = true,
            )
        }
        if (utilization != null) CreditWalletTerms(account, utilization, due, cardColors, masked)
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            WalletHeroAction(
                if (utilization != null) "Pay Bill" else "Transfer",
                if (utilization != null) ({ onPay(owed) }) else onTransfer,
                Modifier.weight(1f), Res.drawable.ph_arrows_left_right, cardColors,
                enabled = canTransfer && (utilization == null || owed > 0L),
            )
            WalletHeroAction("Adjust Balance", onAdjust, Modifier.weight(1f), Res.drawable.ph_sliders_horizontal, cardColors)
        }
    }
}

@Composable
private fun CreditWalletTerms(account: Account, utilization: CreditUtilization, due: CreditCardDueAlert?, cardColors: WalletCardPalette, masked: Boolean) {
    val typography = LocalAppTypography.current
    val details = account.details
    val limit = utilization.creditLimit
    val fraction = utilization.fraction
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        if (!masked && limit != null && fraction != null) {
            ProgressBar(fraction.toFloat(), cardColors.onCard, cardColors.iconBadgeBackground)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                FittedNumberText(
                    "${utilization.debt.formatIdr()} / ${limit.formatIdr()}",
                    Modifier.weight(1f), style = typography.bodySm, color = cardColors.onCard,
                )
                FittedNumberText(
                    percentLabel(utilization.debt, limit),
                    Modifier.widthIn(max = 72.dp), style = typography.labelMd, color = cardColors.onCard,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            if (due != null) {
                StatusPill(
                    if (due.daysUntilDue <= 0) "${due.dueLabel()} · ${due.dueDate.shortLabel()}"
                    else "Due ${due.dueDate.shortLabel()} · ${due.daysUntilDue}d",
                    cardColors.iconBadgeBackground, cardColors.onCard, Res.drawable.ph_clock,
                )
            }
            val reminder = if (details.reminderEnabled && details.dueDay != null)
                "Reminder on · ${details.reminderDaysBefore} days before" else "Reminder off"
            StatusPill(reminder, cardColors.iconBadgeBackground, cardColors.onCard)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            details.statementDay?.let { SingleLineText("Statement day $it", style = typography.bodySm.tabularNumerals(), color = cardColors.onCard) }
            details.dueDay?.let { SingleLineText("Due day $it", style = typography.bodySm.tabularNumerals(), color = cardColors.onCard) }
        }
    }
}

@Composable
private fun WalletHeroAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: DrawableResource,
    cardColors: WalletCardPalette,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick, modifier.heightIn(min = 48.dp), enabled = enabled,
        shape = AppShapes.pill,
        border = BorderStroke(1.dp, cardColors.actionBorder),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = cardColors.iconBadgeBackground,
            contentColor = cardColors.onCard,
            disabledContainerColor = cardColors.iconBadgeBackground,
            disabledContentColor = cardColors.balanceLabel,
        ),
        contentPadding = PaddingValues(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
    ) {
        val showIcon = LocalAppWindowSizeClass.current != AppWindowSizeClass.Medium
        if (showIcon) FinanceIcon(icon, 16.dp, LocalContentColor.current)
        SingleLineText(label, if (showIcon) Modifier.padding(start = AppSpacing.xs) else Modifier,
            style = LocalAppTypography.current.labelMd)
    }
}
