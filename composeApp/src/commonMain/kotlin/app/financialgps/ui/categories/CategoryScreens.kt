package app.financialgps.ui.categories

import androidx.compose.foundation.layout.padding
import app.financialgps.ui.components.FittedNumberText
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.BudgetLifecycle
import app.financialgps.domain.BudgetStatus
import app.financialgps.domain.Category
import app.financialgps.domain.CategoryType
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.addIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_pencil_simple
import app.financialgps.resources.ph_plus
import app.financialgps.ui.budgets.ProgressBar
import app.financialgps.ui.budgets.percentLabel
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.domain.formatIdr
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.GroupedLedger
import org.jetbrains.compose.resources.painterResource

private val categoryTypes = listOf(CategoryType.EXPENSE, CategoryType.INCOME)

internal fun CategoryType.label() = name.lowercase().replaceFirstChar(Char::uppercase)

internal data class CategoryUsage(val transactions: Int, val templates: Int, val budgets: Int, val recurring: Int = 0) {
    val inUse get() = transactions > 0 || templates > 0 || budgets > 0 || recurring > 0
}

internal fun FinanceScreenData.categoryUsage(id: Long) = CategoryUsage(
    snapshot.ledger.count { it.details.categoryId == id },
    snapshot.templates.count { it.details.categoryId == id },
    snapshot.budgets.count { it.budget.categoryId == id },
    snapshot.recurringSeries.count { it.categoryId == id },
)

@Composable
internal fun CategoriesScreen(
    data: FinanceScreenData,
    selected: CategoryType,
    onSelect: (CategoryType) -> Unit,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (Long) -> Unit,
    onOrder: (List<Long>) -> Unit,
    enabled: Boolean,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val visible = data.snapshot.categories.filterNot(Category::isHidden)
    val shown = visible.filter { it.type == selected }
    val counts = data.snapshot.ledger.groupingBy { it.details.categoryId }.eachCount()
    val budgeted = data.budgets.filter { it.progress.lifecycle == BudgetLifecycle.ACTIVE }.map { it.category.id }.toSet()
    ScreenHeader("Categories", onBack) { SecondaryAction("Add", onAdd, icon = Res.drawable.ph_plus) }
    SegmentedPillRow(
        categoryTypes, selected, onSelect,
        { "${it.label()} (${visible.count { category -> category.type == it }})" },
        Modifier.fillMaxWidth(), "Category type", enabled,
    )
    if (shown.isEmpty()) Text("No ${selected.label().lowercase()} categories yet.", style = typography.bodyMd)
    ReorderableRows(shown, Category::id, { it.name.categoryDisplayName() }, enabled, { from, to ->
        onOrder(shown.map(Category::id).moveTo(from, to))
    }) { category, modifier, handle, lifted ->
        val preset = PresetColor.fromKey(category.colorKey)
        OrderedCard(modifier, handle, preset.resolve().foreground, lifted, { onOpen(category.id) }) {
            CategoryBadge(CategoryIcon.fromKey(category.iconKey), preset)
            Column(Modifier.weight(1f).padding(end = AppSpacing.md), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SingleLineText(category.name.categoryDisplayName(), style = typography.labelLg)
                val count = counts[category.id] ?: 0
                Text("$count ${if (count == 1) "transaction" else "transactions"}", style = typography.bodySm, color = colors.onSurfaceVariant)
                if (category.id in budgeted) FinanceBadge("Budgeted")
            }
        }
    }
}

@Composable
internal fun CategoryDetail(
    data: FinanceScreenData,
    category: Category,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onBudget: (Long) -> Unit,
    onEntry: (LedgerEntry) -> Unit,
    onAdd: () -> Unit,
    masked: Boolean,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val preset = PresetColor.fromKey(category.colorKey)
    val rows = data.snapshot.ledger.filter { it.details.categoryId == category.id }
    val window = data.cycle.inTimeZone(data.zone)
    val total = rows.filter { it.details.transactionAt in window }.fold(0L) { sum, row -> addIdr(sum, row.details.amount) }
    val budget = data.budgets.firstOrNull {
        it.category.id == category.id && it.progress.lifecycle == BudgetLifecycle.ACTIVE
    }
    ScreenHeader("Category Details", onBack) {
        HeaderButton(Res.drawable.ph_pencil_simple, "Edit category", onEdit)
    }
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.lg) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
            CategoryBadge(CategoryIcon.fromKey(category.iconKey), preset)
            SingleLineText(category.name.categoryDisplayName(), Modifier.weight(1f).padding(end = AppSpacing.md), style = typography.titleMd)
            SingleLineText(category.type.label(), style = typography.labelSm, color = colors.onSurfaceVariant)
        }
        Text(if (category.type == CategoryType.EXPENSE) "Spent this cycle" else "Received this cycle", style = typography.labelMd)
        PrivacyAmountText(total, masked, style = typography.headlineLg)
        Text("${data.cycle.displayLabel()} · ${rows.size} ${if (rows.size == 1) "transaction" else "transactions"}", style = typography.bodySm.tabularNumerals())
        if (budget != null && data.enabled(app.financialgps.domain.FeatureFlag.BUDGETS)) {
            val progress = budget.progress
            val barColor = when (progress.status) {
                BudgetStatus.SAFE -> colors.success
                BudgetStatus.WARNING -> colors.warning
                BudgetStatus.OVERSPENT -> colors.error
            }
            FinanceCard(
                Modifier.fillMaxWidth().clip(AppShapes.md).clickable { onBudget(budget.stored.id) },
                padding = AppSpacing.sm, spacing = AppSpacing.xs, containerColor = colors.surfaceContainerLow,
            ) {
                Text(
                    "Active Budget · ${percentLabel(progress.spentAmount, progress.effectiveLimit)}",
                    style = typography.labelMd.tabularNumerals(),
                )
                ProgressBar((progress.spentAmount.toDouble() / progress.effectiveLimit).toFloat(), barColor)
                FittedNumberText("${progress.spentAmount.formatIdr()} of ${progress.effectiveLimit.formatIdr()}", Modifier.fillMaxWidth(),
                    style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
            }
        }
    }
    if (!category.isHidden && !category.isSystem) app.financialgps.ui.components.SecondaryAction("Add Transaction", onAdd)
    SectionHeading("Transactions in ${category.name.categoryDisplayName()}")
    GroupedLedger(rows, data, onEntry, masked = masked)
}

@Composable
internal fun ColumnScope.CategoryForm(
    data: FinanceScreenData,
    category: Category?,
    initialType: CategoryType,
    saving: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (String, CategoryType, PresetColor, String) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember(category?.id) { mutableStateOf(category?.name?.categoryDisplayName().orEmpty()) }
    var type by remember(category?.id) { mutableStateOf(category?.type ?: initialType) }
    var color by remember(category?.id) { mutableStateOf(PresetColor.fromKey(category?.colorKey)) }
    var icon by remember(category?.id) { mutableStateOf(CategoryIcon.fromKey(category?.iconKey)) }
    val typeLocked = category != null && (category.isSystem || data.categoryUsage(category.id).inUse)
    val duplicate = data.snapshot.categories.any {
        it.id != category?.id && it.type == type && (it.name.equals(name.trim(), ignoreCase = true) || it.name.categoryDisplayName().equals(name.trim(), ignoreCase = true))
    }

    ScreenHeader(if (category == null) "New Category" else "Edit Category", onClose) {
        if (category != null && !category.isSystem) DeleteHeaderButton("Delete category", !saving, onDelete)
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        FinanceCard(Modifier.fillMaxWidth()) {
            FieldLabel("Category Name")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                CategoryBadge(icon, color, size = 44.dp, description = "${icon.label} icon preview")
                WalletTextField(name, { name = it }, "Category Name", Modifier.weight(1f).padding(end = AppSpacing.md), "e.g. Food & Drinks", !saving, clearable = true)
            }
            FieldLabel("Category Type")
            SegmentedPillRow(categoryTypes, type, { type = it }, CategoryType::label, Modifier.fillMaxWidth(), "Category type", !saving && !typeLocked)
        }
        FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.lg) {
            PresetColorPicker(color, onColor = { color = it }, enabled = !saving)
            CategoryIconPicker(type, icon, color, onSelect = { icon = it }, enabled = !saving)
        }
        if (duplicate) SetupError("A category with this name already exists for ${type.label().lowercase()} transactions.")
        error?.let { SetupError(it) }
    }
    PrimaryButton(
        if (saving) "Saving…" else "Save Category", { onSave(category?.name?.takeIf { it.categoryDisplayName() == name.trim() } ?: name, type, color, icon.key) },
        Modifier.fillMaxWidth(), enabled = !saving && name.isNotBlank() && !duplicate,
    )
}

@Composable
internal fun CategoryDeleteSheet(
    category: Category,
    data: FinanceScreenData,
    saving: Boolean,
    error: String?,
    onClose: () -> Unit,
    onDelete: (Long?, Boolean) -> Unit,
) {
    val usage = data.categoryUsage(category.id)
    val options = data.snapshot.categories.filter { it.id != category.id && it.type == category.type }
    var replacement by remember(category.id) { mutableStateOf<Long?>(null) }
    var acceptBudgetRemoval by remember(replacement) { mutableStateOf(false) }
    val conflict = usage.budgets > 0 && data.snapshot.budgets.any { it.budget.categoryId == replacement }
    val typography = LocalAppTypography.current
    val title = if (usage.inUse) "Move records and delete" else "Delete Category"
    AppBottomSheet(true, { if (!saving) onClose() }, paneLabel = title) {
        SingleLineText(title, style = typography.titleMd)
        if (usage.inUse) {
            Text("Move the records in ${category.name.categoryDisplayName()} to another ${category.type.label().lowercase()} category.", style = typography.bodyMd)
            val references = listOf("transaction" to usage.transactions, "template" to usage.templates, "budget" to usage.budgets, "recurring series" to usage.recurring)
                .filter { it.second > 0 }
                .joinToString(" · ") { (label, count) -> "$count $label${if (count == 1 || label == "recurring series") "" else "s"}" }
            SingleLineText(references, style = typography.labelMd)
            PickerRow("Move records to", data.categories[replacement]?.name?.categoryDisplayName(),
                options.map { it.id to it.name.categoryDisplayName() }, { replacement = it }, !saving,
                leading = { CategoryBubble(data.categories[replacement]) },
                optionIcon = { id -> CategoryBubble(data.categories[id]) })
            if (options.isEmpty()) Text("Create another category of this type before deleting this one.", style = typography.bodyMd)
            if (conflict) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(acceptBudgetRemoval, { acceptBudgetRemoval = it }, enabled = !saving)
                Text("Remove the budgets for ${category.name.categoryDisplayName()}. The replacement already has a budget.", style = typography.bodyMd)
            }
        } else {
            Text("Permanently delete ${category.name.categoryDisplayName()}?", style = typography.bodyMd)
        }
        error?.let { SetupError(it) }
        DestructiveButton(
            title, { onDelete(replacement, acceptBudgetRemoval) }, Modifier.fillMaxWidth(),
            enabled = !saving && (!usage.inUse || replacement != null) && (!conflict || acceptBudgetRemoval),
        )
        SecondaryAction("Cancel", onClose, Modifier.fillMaxWidth(), enabled = !saving)
    }
}

@Composable
private fun CategoryBadge(icon: CategoryIcon, color: PresetColor, size: Dp = 40.dp, description: String? = null) {
    PastelIconBubble(painterResource(icon.resource), color, size = size, contentDescription = description)
}
