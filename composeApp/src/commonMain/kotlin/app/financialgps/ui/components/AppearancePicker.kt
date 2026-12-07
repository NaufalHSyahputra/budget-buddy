package app.financialgps.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.PresetColor
import org.jetbrains.compose.resources.DrawableResource

@Composable
internal fun <T> AppearancePicker(
    color: PresetColor,
    selectedIcon: T,
    icons: List<T>,
    iconResource: (T) -> DrawableResource,
    iconLabel: (T) -> String,
    onColor: (PresetColor) -> Unit,
    onIcon: (T) -> Unit,
    enabled: Boolean,
) {
    PresetColorPicker(color, onColor, enabled)
    IconPicker(selectedIcon, icons, iconResource, iconLabel, onIcon, enabled, color)
}

@Composable
internal fun <T> IconPicker(
    selectedIcon: T,
    icons: List<T>,
    iconResource: (T) -> DrawableResource,
    iconLabel: (T) -> String,
    onIcon: (T) -> Unit,
    enabled: Boolean,
    bubbleColor: PresetColor? = null,
) {
    val colors = LocalAppColors.current
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        FieldLabel("Icon")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            ChoiceGrid(icons, if (maxWidth >= 252.dp) 5 else 3, gap = AppSpacing.sm) { icon, modifier ->
                val selected = icon == selectedIcon
                Box(
                    modifier.heightIn(min = AppSpacing.minimumTouchTarget).clip(AppShapes.md)
                        .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) colors.brandAccent else colors.outlineVariant,
                            AppShapes.md,
                        )
                        .selectable(selected, enabled = enabled, role = Role.RadioButton) { onIcon(icon) }
                        .semantics { contentDescription = "${iconLabel(icon)} icon" },
                    contentAlignment = Alignment.Center,
                ) {
                    if (bubbleColor != null) PastelIconBubble(iconResource(icon), bubbleColor)
                    else FinanceIcon(iconResource(icon), 20.dp, if (selected) colors.onPrimaryContainer else colors.onSurface)
                }
            }
        }
    }
}

@Composable
internal fun PresetColorPicker(color: PresetColor, onColor: (PresetColor) -> Unit, enabled: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        FieldLabel("Color")
        val keyboardGroup = if (LocalAppWindowSizeClass.current.isWide) Modifier.focusGroup() else Modifier
        BoxWithConstraints(Modifier.fillMaxWidth().then(keyboardGroup)) {
            ChoiceGrid(PresetColor.standard + listOfNotNull(color.takeUnless { it in PresetColor.standard }), if (maxWidth >= 264.dp) 6 else 4, gap = 0.dp) { preset, modifier ->
                val selected = preset == color
                val swatch = preset.resolve().foreground
                Box(
                    modifier.heightIn(min = AppSpacing.minimumTouchTarget)
                        .clip(AppShapes.pill)
                        .selectable(selected, enabled = enabled, role = Role.RadioButton) { onColor(preset) }
                        .semantics { contentDescription = preset.key.replaceFirstChar(Char::uppercase) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(40.dp).then(
                            if (selected) Modifier.border(2.dp, LocalAppColors.current.brandAccent, AppShapes.pill) else Modifier,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(32.dp).background(swatch, AppShapes.pill))
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ChoiceGrid(
    options: List<T>,
    columns: Int,
    gap: Dp,
    item: @Composable (T, Modifier) -> Unit,
) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        options.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { item(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

