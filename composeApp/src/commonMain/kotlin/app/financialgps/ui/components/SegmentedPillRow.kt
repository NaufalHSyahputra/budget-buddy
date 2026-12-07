package app.financialgps.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.financialgps.domain.ThemePreference
import app.financialgps.ui.theme.AppMotion
import app.financialgps.ui.theme.AppColors
import app.financialgps.ui.theme.PresetColorPair
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals

@Composable
fun <T : Any> SegmentedPillRow(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    groupLabel: String? = null,
    enabled: Boolean = true,
    selectedColors: ((T, AppColors) -> PresetColorPair)? = null,
) {
    val colors = LocalAppColors.current
    Row(
        modifier.fillMaxWidth().selectableGroup()
            .semantics { if (groupLabel != null) contentDescription = groupLabel }
            .background(colors.surfaceContainerLow, AppShapes.pill)
            .padding(horizontal = AppSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            key(option) {
                val isSelected = option == selected
                val interactionSource = remember { MutableInteractionSource() }
                val focused by interactionSource.collectIsFocusedAsState()
                val selection = selectedColors?.invoke(option, colors) ?: PresetColorPair(colors.onPrimaryContainer, colors.primaryContainer)
                val background by animateColorAsState(
                    targetValue = when {
                        !isSelected -> Color.Transparent
                        enabled -> selection.background
                        else -> colors.surfaceContainerHigh
                    },
                    animationSpec = tween(AppMotion.stateChangeMillis, easing = AppMotion.stateChangeEasing),
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected && enabled) selection.foreground else colors.onSurfaceVariant,
                    animationSpec = tween(AppMotion.stateChangeMillis, easing = AppMotion.stateChangeEasing),
                )

                Box(
                    Modifier.weight(1f)
                        .heightIn(min = AppSpacing.minimumTouchTarget)
                        .clip(AppShapes.pill)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            interactionSource = interactionSource,
                            onClick = { if (!isSelected) onSelect(option) },
                        )
                        .border(2.dp, if (focused) colors.brandAccent else Color.Transparent, AppShapes.pill)
                        .padding(vertical = AppSpacing.xs),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 32.dp)
                            .background(background, AppShapes.pill)
                            .padding(AppSpacing.xs),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option),
                            style = LocalAppTypography.current.labelSm.tabularNumerals(),
                            color = textColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Supply the onboarding draft as the selected preference and pass it to the enclosing theme
 * for an immediate preview. Settings can save each selection directly.
 */
@Composable
fun ThemePicker(
    selected: ThemePreference,
    onSelect: (ThemePreference) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = SegmentedPillRow(
    options = ThemePreference.entries,
    selected = selected,
    onSelect = onSelect,
    label = ThemePreference::label,
    modifier = modifier,
    groupLabel = "Theme",
    enabled = enabled,
)
