package app.financialgps.ui.assets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AssetAccounting
import app.financialgps.domain.DateRange
import app.financialgps.domain.SavingsAsset
import app.financialgps.domain.formatAssetUnits
import app.financialgps.domain.formatIdr
import app.financialgps.domain.parseAssetMicros
import app.financialgps.ui.budgets.dateLabel
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.RupiahField
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.CalendarMode
import app.financialgps.ui.transactions.HistoryCalendar
import kotlinx.datetime.LocalDate

internal data class AssetOperationValue(
    val wallet: Long?, val amount: Long, val quantity: Long?, val compound: Boolean, val nextMaturity: LocalDate?,
)

@Composable
internal fun AssetOperationSheet(
    asset: SavingsAsset,
    action: AssetAction,
    accounts: List<Account>,
    today: LocalDate,
    saving: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (AssetOperationValue) -> Unit,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val details = asset.details
    val settlement = action == AssetAction.DISBURSE || action == AssetAction.ROLLOVER
    val unitMove = action == AssetAction.BUY || action == AssetAction.SELL
    val estimate = remember(asset, action) {
        if (settlement) runCatching {
            AssetAccounting.interest(asset.principal, requireNotNull(details.annualRate), details.start,
                requireNotNull(details.maturity), details.tax).net
        }.getOrNull() else 0L
    }
    val wallets = accounts.filter { it.details.group != AccountGroup.CREDIT_CARD }
    var wallet by remember { mutableStateOf(wallets.firstOrNull()?.id) }
    var amount by remember { mutableStateOf(if (settlement) estimate?.toString().orEmpty() else "") }
    var quantity by remember { mutableStateOf("") }
    var compound by remember { mutableStateOf(false) }
    var externalPurchase by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    var newMaturity by remember { mutableStateOf<LocalDate?>(null) }
    val start = details.maturity?.let { maxOf(it, today) }
    val sameMaturity = start?.let { AssetAccounting.rolloverMaturity(details.start, requireNotNull(details.maturity), it) }

    val parsed = amount.toLongOrNull()
    val count = parseAssetMicros(quantity)
    val needsWallet = when (action) {
        AssetAction.BUY -> !externalPurchase
        AssetAction.ROLLOVER -> !compound && (parsed ?: 0L) > 0L
        else -> true
    }
    val enabled = !saving && parsed != null && (settlement || parsed > 0L) &&
        (!needsWallet || wallets.any { it.id == wallet }) &&
        (!unitMove || (count != null && count > 0L && (action != AssetAction.SELL || count <= (asset.quantity ?: 0L)))) &&
        (action != AssetAction.WITHDRAW || parsed <= asset.principal) &&
        (newMaturity == null || start != null && newMaturity!! > start)

    AdaptiveSheetOrDialog(!pickingDate, onClose, paneLabel = action.label) {
        SingleLineText(action.label, style = typography.titleMd)
        SingleLineText(details.name, style = typography.labelMd, color = colors.onSurfaceVariant)
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 369.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            if (settlement) {
                FinanceCard(Modifier.fillMaxWidth(), containerColor = colors.surfaceContainerLow, padding = AppSpacing.md) {
                    SingleLineText("Principal ${asset.principal.formatIdr()}", style = typography.labelLg.tabularNumerals())
                }
            }
            if (unitMove) {
                AssetTextField("Quantity", quantity, { quantity = it.take(26) }, "0.000000", !saving, KeyboardType.Decimal)
                if (action == AssetAction.SELL) SingleLineText(
                    "${asset.quantity?.formatAssetUnits()} ${details.unit?.key} available", style = typography.bodySm.tabularNumerals(),
                    color = colors.onSurfaceVariant,
                )
            }
            RupiahField(when (action) {
                AssetAction.DISBURSE, AssetAction.ROLLOVER -> "Net interest received"
                AssetAction.BUY -> "Purchase cost"
                AssetAction.SELL -> "Sale proceeds"
                else -> "Amount"
            }, amount, { amount = it }, !saving)
            if (action == AssetAction.ROLLOVER) {
                AssetSwitch("Add interest to principal", compound, !saving) { compound = it }
                (newMaturity ?: sameMaturity)?.let { date ->
                    SecondaryAction("New maturity · ${date.dateLabel()}", { pickingDate = true }, Modifier.fillMaxWidth())
                }
            }
            if (action == AssetAction.BUY) AssetSwitch("Paid elsewhere", externalPurchase, !saving) { externalPurchase = it }
            if (needsWallet) AssetWalletPicker(if (action == AssetAction.ADD || action == AssetAction.BUY) "Pay from Wallet" else "Receive in Wallet",
                wallets, wallet, !saving) { wallet = it }
        }
        error?.let { SetupError(it) }
        PrimaryButton(if (saving) "Saving…" else action.label, {
            if (enabled) onSave(AssetOperationValue(wallet.takeIf { needsWallet }, requireNotNull(parsed), count, compound, newMaturity))
        }, Modifier.fillMaxWidth(), enabled)
    }
    if (pickingDate) {
        val date = requireNotNull(newMaturity ?: sameMaturity)
        HistoryCalendar(CalendarMode.DAY, DateRange(date, date), { pickingDate = false }) {
            newMaturity = it.start
            pickingDate = false
        }
    }
}
