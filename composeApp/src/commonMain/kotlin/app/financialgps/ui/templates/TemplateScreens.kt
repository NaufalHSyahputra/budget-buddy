package app.financialgps.ui.templates

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.padding
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.TemplateDetails
import app.financialgps.domain.TransactionTemplate
import app.financialgps.domain.TransactionType
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrows_left_right
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.transactions.label
import app.financialgps.ui.transactions.AdminFeeFields
import app.financialgps.ui.transactions.feeAmount
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun TemplatesScreen(
    data: FinanceScreenData,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onOrder: (List<Long>) -> Unit,
    enabled: Boolean,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val templates = data.snapshot.templates
    ScreenHeader("Pinned Templates", onBack) { SecondaryAction("Add", onAdd, icon = Res.drawable.ph_plus) }
    if (templates.isEmpty()) {
        FinanceCard(Modifier.fillMaxWidth()) {
            Text("No pinned templates yet.", style = typography.bodyMd)
            Text("Save a template to reuse its details when adding a transaction.", style = typography.bodySm, color = colors.onSurfaceVariant)
        }
    }
    ReorderableRows(templates, TransactionTemplate::id, { it.details.name }, enabled, { from, to ->
        onOrder(templates.map(TransactionTemplate::id).moveTo(from, to))
    }) { template, modifier, handle, lifted ->
        val details = template.details
        val category = data.categories[details.categoryId]
        val preset = PresetColor.fromKey(category?.colorKey ?: "sapphire")
        val route = listOfNotNull(details.accountId, details.toAccountId)
            .mapNotNull { data.accounts[it]?.details?.name }.joinToString(" → ")
        OrderedCard(modifier, handle, preset.resolve().foreground, lifted, { onEdit(template.id) }) {
            PastelIconBubble(
                painterResource(if (details.type == TransactionType.TRANSFER) Res.drawable.ph_arrows_left_right else CategoryIcon.fromKey(category?.iconKey).resource),
                preset, size = 40.dp,
            )
            Column(Modifier.weight(0.56f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SingleLineText(details.name, style = typography.labelLg)
                SingleLineText(route, style = typography.bodySm, color = colors.onSurfaceVariant)
                FinanceBadge(details.type.label())
            }
            if (details.amount != null) PrivacyAmountText(details.amount, false, Modifier.weight(0.44f), style = typography.labelMd, textAlign = TextAlign.End)
            else SingleLineText("Variable", Modifier.weight(0.44f), style = typography.labelSm, color = colors.onSurfaceVariant, textAlign = TextAlign.End)
        }
    }
}

@Composable
internal fun ColumnScope.TemplateForm(
    data: FinanceScreenData,
    template: TransactionTemplate?,
    saving: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (TemplateDetails) -> Unit,
    onDelete: () -> Unit,
) {
    val original = template?.details
    var type by remember(template?.id) { mutableStateOf(original?.type ?: TransactionType.EXPENSE) }
    var name by remember(template?.id) { mutableStateOf(original?.name.orEmpty()) }
    var note by remember(template?.id) { mutableStateOf(original?.note.orEmpty()) }
    var digits by remember(template?.id) { mutableStateOf(original?.amount?.toString().orEmpty()) }
    var source by remember(template?.id) { mutableStateOf(original?.accountId ?: data.snapshot.accounts.firstOrNull()?.id) }
    var destination by remember(template?.id) { mutableStateOf(original?.toAccountId) }
    var category by remember(template?.id) { mutableStateOf(original?.categoryId) }
    val wallets = data.snapshot.accounts
    val categories = data.snapshot.categories.filter { !it.isHidden && it.type.name == type.name }.map { it.id to it.name.categoryDisplayName() }
    var feeDigits by remember(template?.id) { mutableStateOf(original?.adminFee?.takeIf { it > 0L }?.toString().orEmpty()) }
    val transfer = type == TransactionType.TRANSFER
    val amount = digits.toLongOrNull()?.takeIf { it > 0L }
    val fee = if (transfer) feeAmount(feeDigits, amount) else 0L
    val valid = fee != null && name.isNotBlank() && wallets.any { it.id == source } &&
        (digits.isEmpty() || amount != null) &&
        (if (transfer) destination != source && wallets.any { it.id == destination } else categories.any { it.first == category })

    ScreenHeader(if (template == null) "New Template" else "Edit Template", onClose) {
        if (template != null) DeleteHeaderButton("Delete template", !saving, onDelete)
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        SegmentedPillRow(TransactionType.entries, type, {
            if (type != it) {
                type = it
                category = null
            }
        }, TransactionType::label, Modifier.fillMaxWidth(), "Template transaction type", !saving)
        FinanceCard(Modifier.fillMaxWidth()) {
            FieldLabel("Template Name")
            WalletTextField(name, { name = it }, "Template Name", Modifier.fillMaxWidth(), "e.g. Office Parking", !saving, clearable = true)
            FieldLabel("Default Note")
            WalletTextField(note, { note = it }, "Default Note", Modifier.fillMaxWidth(), "Optional", !saving, clearable = true)
            RupiahField("Amount", digits, { digits = it }, !saving, placeholder = "Optional")
            FormDivider()
            WalletPickerRow(if (transfer) "From Wallet" else "Wallet", data.accounts[source],
                wallets.filter { !transfer || it.id != destination }, { source = it }, !saving)
            FormDivider()
            if (transfer) {
                WalletPickerRow("To Wallet", data.accounts[destination],
                    wallets.filter { it.id != source }, { destination = it }, !saving)
                if (wallets.size < 2) Text("Add another wallet to create a transfer template.", style = LocalAppTypography.current.bodySm)
            } else {
                PickerRow("Category", categories.firstOrNull { it.first == category }?.second, categories,
                    { category = it }, !saving,
                    leading = { CategoryBubble(data.categories[category]) },
                    optionIcon = { id -> CategoryBubble(data.categories[id]) })
            }
            if (transfer) {
                FormDivider()
                AdminFeeFields(feeDigits, { feeDigits = it }, amount, data.accounts[source]?.details?.name, !saving)
            }
        }
        if (digits.isNotEmpty() && amount == null) SetupError("Enter an amount above Rp 0 or leave it blank.")
        error?.let { SetupError(it) }
    }
    PrimaryButton(
        if (saving) "Saving…" else "Save Template",
        onClick = {
            onSave(TemplateDetails(name.trim(), type, amount, checkNotNull(source),
                destination.takeIf { transfer }, category.takeUnless { transfer }, note.trim().ifEmpty { null }, checkNotNull(fee)))
        },
        modifier = Modifier.fillMaxWidth(), enabled = !saving && valid,
    )
}

@Composable
internal fun TemplateDeleteSheet(template: TransactionTemplate, saving: Boolean, error: String?, onClose: () -> Unit, onDelete: () -> Unit) {
    AppBottomSheet(true, { if (!saving) onClose() }, paneLabel = "Delete Template") {
        Text("Delete Template?", style = LocalAppTypography.current.titleMd)
        Text("Remove ${template.details.name} from Pinned Templates?", style = LocalAppTypography.current.bodyMd)
        error?.let { SetupError(it) }
        DestructiveButton("Delete Template", onDelete, Modifier.fillMaxWidth(), enabled = !saving)
        SecondaryAction("Cancel", onClose, Modifier.fillMaxWidth(), enabled = !saving)
    }
}
