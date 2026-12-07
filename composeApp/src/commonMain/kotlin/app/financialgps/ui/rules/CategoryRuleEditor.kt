package app.financialgps.ui.rules

import app.financialgps.ui.components.WalletPickerBadge
import app.financialgps.ui.components.CategoryBubble
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.financialgps.domain.CategoryRuleDraft
import app.financialgps.domain.RuleMatchType
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.domain.categoryDisplayName
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.DeleteHeaderButton
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.PickerRow
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.components.RupiahField
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SegmentedPillRow
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun CategoryRuleEditor(
    request: RuleEditorRequest,
    data: FinanceScreenData,
    busy: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (CategoryRuleDraft) -> Unit,
    onDelete: () -> Unit,
) {
    val initial = request.draft
    val title = if (request.id == null) "Add Rule" else "Edit Rule"
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    var keyword by remember(request) { mutableStateOf(initial?.keyword.orEmpty()) }
    var mode by remember(request) { mutableStateOf(initial?.matchType ?: RuleMatchType.CONTAINS) }
    var categoryId by remember(request) { mutableStateOf(initial?.categoryId) }
    var walletId by remember(request) { mutableStateOf(initial?.walletId) }
    var minimum by remember(request) { mutableStateOf(initial?.minAmount?.toString().orEmpty()) }
    var maximum by remember(request) { mutableStateOf(initial?.maxAmount?.toString().orEmpty()) }
    var conditions by remember(request) { mutableStateOf(initial?.let { it.walletId != null || it.minAmount != null || it.maxAmount != null } == true) }
    val categories = data.snapshot.categories.filterNot { it.isSystem }
    val options = categories.map {
        val type = if (it.type.name == "EXPENSE") "Expense" else "Income"
        it.id to "${it.name.categoryDisplayName()} · $type"
    }
    val walletOptions = listOf(0L to "Any wallet") + data.snapshot.accounts.map { it.id to it.details.name }
    val minAmount = minimum.toLongOrNull()
    val maxAmount = maximum.toLongOrNull()
    val invalidRange = (minimum.isNotEmpty() && minAmount == null) || (maximum.isNotEmpty() && maxAmount == null) ||
        (minAmount != null && maxAmount != null && minAmount > maxAmount)
    val canSave = !busy && !invalidRange && SmartCategorizationEngine.normalizeKeyword(keyword).any(Char::isLetter) &&
        categories.any { it.id == categoryId }

    AdaptiveSheetOrDialog(true, { if (!busy) onClose() }, paneLabel = title) {
        ScreenHeader(title, if (busy) null else onClose) {
            if (request.id != null) DeleteHeaderButton("Delete rule", !busy, onDelete)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            RuleCard {
                FieldLabel("Keyword")
                WalletTextField(keyword, { keyword = it }, "Keyword", Modifier.fillMaxWidth(),
                    "e.g. Indomaret or Token listrik", !busy, clearable = true)
                FieldLabel("Match")
                SegmentedPillRow(RuleMatchType.entries, mode, { mode = it }, RuleMatchType::label,
                    groupLabel = "Match", enabled = !busy)
                PickerRow("Category", options.firstOrNull { it.first == categoryId }?.second, options, { categoryId = it }, !busy,
                    leading = { data.categories[categoryId]?.let { CategoryBubble(it) } },
                    optionIcon = { CategoryBubble(data.categories[it]) })
                TextButton(onClick = { conditions = !conditions }, enabled = !busy, modifier = Modifier.align(Alignment.Start)) {
                    SingleLineText(if (conditions) "Hide conditions" else "More conditions", style = typography.labelMd)
                }
                if (conditions) {
                    Column(
                        Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.md).padding(AppSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                    ) {
                        PickerRow("Wallet", data.accounts[walletId]?.details?.name ?: "Any wallet", walletOptions,
                            { walletId = it.takeUnless { id -> id == 0L } }, !busy,
                            leading = { WalletPickerBadge(data.accounts[walletId]) }, optionIcon = { WalletPickerBadge(data.accounts[it]) })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                            Column(Modifier.weight(1f)) { RupiahField("Min amount", minimum, { minimum = it }, !busy, placeholder = "Optional") }
                            Column(Modifier.weight(1f)) { RupiahField("Max amount", maximum, { maximum = it }, !busy, placeholder = "Optional") }
                        }
                    }
                }
            }
            if (invalidRange) SetupError("Enter a valid range. The minimum must be at or below the maximum.")
            error?.let { SetupError(it) }
        }
        PrimaryButton("Save Rule", {
            onSave(CategoryRuleDraft(keyword, checkNotNull(categoryId), mode, walletId, minAmount, maxAmount, initial?.enabled ?: true))
        }, Modifier.fillMaxWidth(), enabled = canSave)
    }
}
