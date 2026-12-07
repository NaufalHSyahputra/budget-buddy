package app.financialgps.ui.categories

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.financialgps.domain.CategoryType
import app.financialgps.ui.components.CategoryIcon
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.AppMotion
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@Composable
internal fun CategoryIconPicker(
    type: CategoryType,
    selectedIcon: CategoryIcon,
    color: PresetColor,
    onSelect: (CategoryIcon) -> Unit,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        FieldLabel("Icon")
        key(type) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)
                    .then(if (LocalAppWindowSizeClass.current.isWide) Modifier.focusGroup() else Modifier).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                CategoryIcon.groupedFor(type).forEach { (group, icons) ->
                    item(key = group.name, span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            group.label,
                            modifier = Modifier.padding(top = AppSpacing.xs, bottom = AppSpacing.xs).semantics { heading() },
                            style = LocalAppTypography.current.labelSm,
                            color = LocalAppColors.current.onSurfaceVariant,
                        )
                    }
                    items(icons, key = { it.key }) { icon ->
                        CategoryIconTile(icon, color, icon == selectedIcon, enabled) { onSelect(icon) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryIconTile(icon: CategoryIcon, color: PresetColor, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    val motion = tween<Color>(AppMotion.stateChangeMillis, easing = AppMotion.stateChangeEasing)
    val background by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainerLow, motion, label = "Icon tile background",
    )
    val outline by animateColorAsState(
        if (selected) colors.brandAccent else colors.outline, motion, label = "Icon tile outline",
    )
    Box(
        Modifier.fillMaxWidth().heightIn(min = AppSpacing.minimumTouchTarget)
            .clip(AppShapes.standard).background(background)
            .border(if (selected) 1.5.dp else 1.dp, outline, AppShapes.standard)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "${icon.label} icon" },
        contentAlignment = Alignment.Center,
    ) {
        PastelIconBubble(icon.resource, color)
    }
}
