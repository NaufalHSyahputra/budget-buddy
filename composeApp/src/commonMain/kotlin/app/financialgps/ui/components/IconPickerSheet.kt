package app.financialgps.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun CatalogIconField(
    selectedKey: String, enabled: Boolean, onOpen: () -> Unit,
) {
    val selected = BudgetBuddyIcons.resolve(selectedKey)
    SelectionRow("Icon", selected?.label, enabled, leading = selected?.let { icon ->
        { Icon(icon.vector, null, Modifier.size(24.dp), tint = LocalAppColors.current.onSurface) }
    }, onClick = onOpen)
}

@Composable
internal fun ColumnScope.IconPickerSheet(selectedKey: String, initial: IconCollection, onClose: () -> Unit, onSelect: (String) -> Unit) {
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    var query by remember { mutableStateOf("") }
    var collection by remember { mutableStateOf<IconCollection?>(initial) }
    val options = remember(collection, query) { BudgetBuddyIcons.search(collection, query) }
    ScreenHeader("Choose Icon") { HeaderButton(Res.drawable.ph_x, "Close icon picker", onClose) }
    WalletTextField(query, { query = it }, "Search icons", Modifier.fillMaxWidth(),
        placeholder = "Search icons", enabled = true, clearable = true)
    val allLabel = "All (54)"
    val labels = IconCollection.entries.map(IconCollection::label) + allLabel
    SegmentedPillRow(labels, collection?.label ?: allLabel,
        { label -> collection = IconCollection.entries.firstOrNull { it.label == label } },
        { it }, groupLabel = "Icon collection")
    if (options.isEmpty()) {
        SingleLineText("No matching icons", style = type.bodyMd, color = colors.onSurfaceVariant)
    } else LazyVerticalGrid(GridCells.Adaptive(48.dp), Modifier.fillMaxWidth().heightIn(max = 232.dp),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
    ) {
        items(options, key = CatalogIcon::key) { icon ->
            val selected = BudgetBuddyIcons.resolve(selectedKey)?.key == icon.key
            Box(Modifier.fillMaxWidth().height(48.dp).clip(AppShapes.standard)
                .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
                .border(1.dp, if (selected) colors.primary else colors.outlineVariant, AppShapes.standard)
                .selectable(selected, role = Role.RadioButton) { onSelect(icon.key) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon.vector, icon.label, Modifier.size(23.dp),
                    tint = if (selected) colors.onPrimaryContainer else colors.onSurface)
            }
        }
    }
}
