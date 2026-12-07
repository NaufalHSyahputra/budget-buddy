package app.financialgps.ui.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Category
import app.financialgps.domain.CategoryType
import app.financialgps.domain.categoryDisplayName
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus
import app.financialgps.resources.ph_dots_six_vertical
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.theme.*

@Composable
internal fun ColumnScope.CategoryWorkspace(
    data: FinanceScreenData, busy: Boolean, onBack: () -> Unit, onNew: (CategoryType) -> Unit,
    onOpen: (Long) -> Unit, onEdit: (Long) -> Unit, onOrder: (CategoryType, List<Long>) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Long?>(null) }
    val search = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val visible = data.snapshot.categories.filter { !it.isHidden && !it.isSystem && it.name.categoryDisplayName().contains(query.trim(), true) }
    val counts = remember(data.snapshot.ledger) { data.snapshot.ledger.groupingBy { it.details.categoryId }.eachCount() }
    val types = listOf(CategoryType.EXPENSE, CategoryType.INCOME)
    val grouped = visible.groupBy(Category::type)
    val add = { if (!busy) onNew(data.categories[selected]?.type ?: CategoryType.EXPENSE) }
    FinanceWorkspaceKeys(types.flatMap { grouped[it].orEmpty().map(Category::id) }, selected, { selected = it },
        onNew = add, onSearch = { search.requestFocus() }, onEdit = onEdit, onConfirm = onOpen,
        onEscape = { if (query.isEmpty()) false else { query = ""; focus.clearFocus(); true } })

    ScreenHeader("Categories", onBack) { WorkspaceLink("New Category", add, "N", Res.drawable.ph_plus, enabled = !busy) }
    WalletTextField(query, { query = it }, "Search categories", Modifier.fillMaxWidth().focusRequester(search),
        "Search categories", true, trailing = { ShortcutKeycap("F") })
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (group in types) {
            if (group == CategoryType.INCOME) VerticalDivider(color = colors.outlineVariant)
            val rows = grouped[group].orEmpty()
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${group.label()} Categories", Modifier.weight(1f), style = type.titleMd)
                    WorkspaceLink("Add", { onNew(group) }, icon = Res.drawable.ph_plus, enabled = !busy)
                }
                if (rows.isEmpty()) Text("No matching categories", style = type.bodySm, color = colors.onSurfaceVariant)
                ReorderableRows(rows, Category::id, { it.name.categoryDisplayName() }, enabled = !busy && query.isBlank(),
                    onMove = { from, to -> onOrder(group, rows.map(Category::id).moveTo(from, to)) }, spacing = 0.dp) { category, modifier, handle, _ ->
                    val count = counts[category.id] ?: 0
                    HorizontalDivider(color = colors.outlineVariant)
                    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).workspaceRow(category.id == selected)
                        .clickable(enabled = !busy) { selected = category.id }.padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PastelIconBubble(CategoryIcon.fromKey(category.iconKey).resource, PresetColor.fromKey(category.colorKey), size = 28.dp)
                        Column(Modifier.weight(1f)) {
                            SingleLineText(category.name.categoryDisplayName(), style = type.labelLg)
                            StatusPill("$count ${if (count == 1) "transaction" else "transactions"}",
                                colors.surfaceContainerLow, colors.onSurfaceVariant)
                        }
                        WorkspaceLink("Edit", { onEdit(category.id) }, "E".takeIf { category.id == selected }, enabled = !busy)
                        if (query.isBlank()) Box(handle, contentAlignment = Alignment.Center) {
                            FinanceIcon(Res.drawable.ph_dots_six_vertical, 16.dp, colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
