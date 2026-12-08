package app.financialgps.ui.assets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AssetAccounting
import app.financialgps.domain.AssetDetails
import app.financialgps.domain.AssetType
import app.financialgps.domain.DateRange
import app.financialgps.domain.GoldSource
import app.financialgps.domain.SavingsAsset
import app.financialgps.domain.UnitLabel
import app.financialgps.domain.formatAssetUnits
import app.financialgps.domain.formatIdr
import app.financialgps.domain.parseAssetMicros
import app.financialgps.ui.budgets.dateLabel
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.CatalogIconField
import app.financialgps.ui.components.IconCollection
import app.financialgps.ui.components.IconPickerSheet
import app.financialgps.ui.components.PresetColorPicker
import app.financialgps.ui.components.ChoiceChip
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.PickerRow
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.RupiahField
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SegmentedPillRow
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.WalletPickerRow
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.CalendarMode
import app.financialgps.ui.transactions.HistoryCalendar
import kotlinx.datetime.LocalDate

internal data class AssetDraftValue(
    val details: AssetDetails,
    val principal: Long,
    val quantity: Long?,
    val wallet: Long?,
    val optIn: Boolean,
)

private val valuationSourceOptions = GoldSource.entries
    .sortedWith(compareBy({ it != GoldSource.MANUAL }, { it.label.lowercase() }))
    .map { it.ordinal.toLong() to it.label }

@Composable
internal fun AssetEditor(
    kind: AssetType,
    initial: SavingsAsset?,
    accounts: List<Account>,
    today: LocalDate,
    autoSync: Boolean,
    busy: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (AssetDraftValue) -> Unit,
) {
    val old = initial?.details
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val savings = kind == AssetType.SAVINGS_POCKET
    val deposit = kind == AssetType.TIME_DEPOSIT
    val units = kind == AssetType.UNIT_ASSET
    val wallets = accounts.filter { it.details.group != AccountGroup.CREDIT_CARD }
    val walletFallback = wallets.firstOrNull()?.id
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var institution by remember { mutableStateOf(old?.institution.orEmpty()) }
    var notes by remember { mutableStateOf(old?.notes.orEmpty()) }
    var principal by remember { mutableStateOf(initial?.principal?.toString().orEmpty()) }
    var target by remember { mutableStateOf(old?.target?.toString().orEmpty()) }
    var rate by remember { mutableStateOf(old?.annualRate?.toString() ?: if (deposit) "5.5" else "") }
    var taxOverride by remember { mutableStateOf(old?.tax) }
    var start by remember { mutableStateOf(old?.start ?: today) }
    var maturity by remember { mutableStateOf(old?.maturity ?: AssetAccounting.maturity(today, 3)) }
    var tenor by remember { mutableStateOf(if (initial == null) 3 else 0) }
    var quantity by remember { mutableStateOf(initial?.quantity?.formatAssetUnits().orEmpty()) }
    var unit by remember { mutableStateOf(old?.unit ?: UnitLabel.GRAM) }
    var source by remember { mutableStateOf(old?.source ?: GoldSource.MANUAL) }
    var price by remember { mutableStateOf(old?.manualPrice?.toString().orEmpty()) }
    var sync by remember { mutableStateOf(autoSync) }
    var wallet by remember(walletFallback) { mutableStateOf(walletFallback) }
    var existing by remember { mutableStateOf(false) }
    var appearance by remember { mutableStateOf(false) }
    var choosingIcon by remember { mutableStateOf(false) }
    val formScroll = rememberScrollState()
    var icon by remember { mutableStateOf(old?.iconKey ?: defaultAssetIcon(kind)) }
    var color by remember { mutableStateOf(old?.colorHex?.let(::assetPreset) ?: if (savings) PresetColor.EMERALD else PresetColor.MAUVE) }
    var calendar by remember { mutableStateOf<AssetDateField?>(null) }

    val amount = principal.ifEmpty { "0" }.toLongOrNull()
    val goal = target.toLongOrNull()?.takeIf { it > 0L }
    val annual = rate.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..100.0 }
    val tax = deposit && (taxOverride ?: AssetAccounting.defaultTax(amount ?: 0L))
    val quantityMicro = parseAssetMicros(quantity)?.takeIf { it > 0L }
    val manualPrice = price.toLongOrNull()?.takeIf { it > 0L }
    val enabled = !busy && name.isNotBlank() && amount != null &&
        (existing || amount == 0L || wallet in wallets.map { it.id } || initial != null) &&
        (!deposit || amount > 0L && annual != null && maturity > start && start <= today) &&
        (!units || quantityMicro != null && (source != GoldSource.MANUAL || manualPrice != null) &&
            (price.isEmpty() || manualPrice != null) && (initial != null || existing || amount > 0L)) &&
        (!savings || (target.isEmpty() || goal != null) && (rate.isEmpty() || annual != null))

    val heading = if (initial == null) "New ${kind.label}" else "Edit ${kind.label}"
    val closePicker = { choosingIcon = false }
    AdaptiveSheetOrDialog(calendar == null, if (choosingIcon) closePicker else onClose,
        paneLabel = if (choosingIcon) "Choose Icon" else heading) {
        if (choosingIcon) {
            IconPickerSheet(icon, if (savings) IconCollection.SAVINGS else IconCollection.INVESTMENTS, closePicker) {
                icon = it
                closePicker()
            }
            return@AdaptiveSheetOrDialog
        }
        SingleLineText(heading, style = typography.titleMd)
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 418.dp).verticalScroll(formScroll),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            AssetTextField(if (savings) "Pocket name" else if (deposit) "Deposit name" else "Asset name", name,
                { name = it.take(120) }, if (savings) "Emergency fund" else if (deposit) "Blu Deposito" else "Emas Pegadaian", !busy)
            AssetTextField("Institution (optional)", institution, { institution = it.take(100) }, "Blu, Jago, Pegadaian", !busy)
            if (initial == null) {
                RupiahField(if (savings) "Starting balance" else if (units) "Cost basis" else "Principal",
                    principal, { principal = it }, !busy)
                AssetSwitch(if (savings) "Existing balance" else "Existing holding", existing, !busy) { existing = it }
                if (existing) SingleLineText("This keeps your wallet balance as it is", style = typography.bodySm,
                    color = colors.onSurfaceVariant)
                else AssetWalletPicker("Pay from Wallet", wallets, wallet, !busy) { wallet = it }
            }
            if (savings) {
                RupiahField("Target (optional)", target, { target = it }, !busy)
                AssetTextField("Annual interest (optional)", rate, { rate = it }, "% p.a.", !busy, KeyboardType.Decimal)
            }
            if (deposit) {
                AssetTextField("Annual interest", rate, { rate = it }, "% p.a.", !busy, KeyboardType.Decimal)
                if (initial == null) SecondaryAction("Start · ${start.dateLabel()}", { calendar = AssetDateField.START }, Modifier.fillMaxWidth())
                FieldLabel("Term")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    listOf(1, 3, 6, 12).forEach { months ->
                        ChoiceChip("${months}M", tenor == months, !busy, minWidth = 44.dp) {
                            tenor = months
                            maturity = AssetAccounting.maturity(start, months)
                        }
                    }
                }
                SecondaryAction("Maturity · ${maturity.dateLabel()}", { calendar = AssetDateField.MATURITY }, Modifier.fillMaxWidth())
                AssetSwitch("20% PPh Final Tax", tax, !busy) { taxOverride = it }
                Text("Defaults on above Rp 7.500.000. You can change it.", style = typography.bodySm,
                    color = colors.onSurfaceVariant, maxLines = 2)
                if (amount != null && annual != null && maturity > start) {
                    val estimated = remember(amount, annual, start, maturity, tax) {
                        runCatching { AssetAccounting.interest(amount, annual, start, maturity, tax).net }.getOrNull()
                    }
                    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, containerColor = colors.surfaceContainerLow) {
                        SingleLineText(estimated?.let { "Est. net return: ${it.formatIdr(true)} at maturity" }
                            ?: "Estimated return is outside the IDR range", style = typography.labelMd.tabularNumerals())
                    }
                }
            }
            if (units) {
                FieldLabel("Unit")
                SegmentedPillRow(UnitLabel.entries, unit, { selected ->
                    unit = selected
                    if (selected != UnitLabel.GRAM) source = GoldSource.MANUAL
                }, UnitLabel::key, enabled = !busy)
                if (initial == null) AssetTextField("Quantity", quantity, { quantity = it.take(26) }, "2.500000", !busy, KeyboardType.Decimal)
                if (unit == UnitLabel.GRAM) {
                    PickerRow("Valuation source", source.label, valuationSourceOptions,
                        { source = GoldSource.entries[it.toInt()] }, !busy)
                }
                RupiahField(if (source == GoldSource.MANUAL) "Manual price per unit" else "Manual Price Override",
                    price, { price = it }, !busy)
                if (source != GoldSource.MANUAL && !autoSync && initial == null) {
                    AssetSwitch("Auto-sync gold prices", sync, !busy) { sync = it }
                    Text("One price check per day. You can also refresh manually.", style = typography.bodySm, color = colors.onSurfaceVariant)
                }
            }
            SecondaryAction(if (appearance) "Hide appearance" else "Icon and color", { appearance = !appearance })
            if (appearance) {
                CatalogIconField(icon, !busy) { choosingIcon = true }
                PresetColorPicker(color, { color = it }, !busy)
            }
            if (savings) AssetTextField("Note (optional)", notes, { notes = it.take(140) }, "What are you saving for?", !busy)
        }
        error?.let { SetupError(it) }
        PrimaryButton(if (initial == null) "Save ${kind.label}" else "Save Changes", {
            if (enabled) onSave(AssetDraftValue(
                AssetDetails(name.trim(), kind, if (deposit) start else old?.start ?: today, institution,
                    icon, color.assetHex(), goal, annual, tax, maturity.takeIf { deposit }, unit.takeIf { units },
                    source.takeIf { units }, manualPrice, notes),
                amount ?: 0L, quantityMicro.takeIf { units }, wallet.takeUnless { existing }, sync && !autoSync,
            ))
        }, Modifier.fillMaxWidth(), enabled)
    }
    calendar?.let { field ->
        val selected = if (field == AssetDateField.START) start else maturity
        key(field) {
            HistoryCalendar(CalendarMode.DAY, DateRange(selected, selected), { calendar = null }) { chosen ->
                if (field == AssetDateField.START) {
                    start = chosen.start
                    if (tenor > 0) maturity = AssetAccounting.maturity(start, tenor)
                } else {
                    maturity = chosen.start
                    tenor = 0
                }
                calendar = null
            }
        }
    }
}

private enum class AssetDateField { START, MATURITY }

@Composable
internal fun AssetTextField(label: String, value: String, update: (String) -> Unit, placeholder: String, enabled: Boolean,
    keyboard: KeyboardType = KeyboardType.Text,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        FieldLabel(label)
        WalletTextField(value, update, label, Modifier.fillMaxWidth(), placeholder, enabled, keyboardType = keyboard)
    }
}

@Composable
internal fun AssetWalletPicker(label: String, wallets: List<Account>, selected: Long?, enabled: Boolean, onSelect: (Long) -> Unit) {
    WalletPickerRow(label, wallets.firstOrNull { it.id == selected }, wallets, onSelect,
        enabled && wallets.isNotEmpty())
}
