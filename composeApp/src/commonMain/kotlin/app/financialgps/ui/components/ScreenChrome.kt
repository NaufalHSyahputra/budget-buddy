package app.financialgps.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrow_left
import app.financialgps.resources.ph_trash
import app.financialgps.resources.ph_x
import app.financialgps.ui.navigation.ShortcutKeycap
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.DrawableResource

@Composable
internal fun ScreenHeader(title: String, back: (() -> Unit)? = null, action: @Composable () -> Unit = {}) {
    val centered = LocalCenteredDialog.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (back != null && !centered) HeaderButton(Res.drawable.ph_arrow_left, "Back", back)
        SingleLineText(title, Modifier.weight(1f).padding(end = AppSpacing.md), style = if (back == null) LocalAppTypography.current.headlineLg else LocalAppTypography.current.titleMd)
        action()
        if (back != null && centered) HeaderButton(Res.drawable.ph_x, "Close", back)
    }
}

@Composable
internal fun HeaderButton(icon: DrawableResource, label: String, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    if (LocalCenteredDialog.current && icon == Res.drawable.ph_x) {
        Surface(
            onClick, Modifier.heightIn(min = AppSpacing.minimumTouchTarget), shape = AppShapes.md,
            color = colors.surfaceContainer, border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                FinanceIcon(icon, 16.dp, colors.onSurface, label)
                ShortcutKeycap("Esc")
            }
        }
        return
    }
    Surface(
        onClick = onClick, modifier = Modifier.size(AppSpacing.minimumTouchTarget).semantics { role = Role.Button }, shape = AppShapes.pill,
        color = colors.surfaceContainer, border = BorderStroke(1.dp, colors.outline),
    ) {
        Box(contentAlignment = Alignment.Center) {
            FinanceIcon(icon, 18.dp, colors.onSurface, label)
        }
    }
}

@Composable
internal fun DeleteHeaderButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Box(
        Modifier.size(AppSpacing.minimumTouchTarget).clip(AppShapes.pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = AppShapes.pill, color = colors.errorContainer, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                FinanceIcon(Res.drawable.ph_trash, 18.dp, if (enabled) colors.onErrorContainer else colors.onSurfaceVariant, label)
            }
        }
    }
}

@Composable
internal fun FormDivider() = androidx.compose.material3.HorizontalDivider(color = LocalAppColors.current.outline)

@Composable
internal fun SecondaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: DrawableResource? = null,
    enabled: Boolean = true,
    tactile: Boolean = false,
    tonal: Boolean = false,
) {
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val press = if (tactile) Modifier.tactileCardPress(interaction) else Modifier
    OutlinedButton(
        onClick = onClick, modifier = modifier.then(press).heightIn(min = AppSpacing.minimumTouchTarget), enabled = enabled,
        interactionSource = interaction,
        shape = AppShapes.md, border = BorderStroke(1.dp, colors.outline),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (tonal) colors.primaryContainer else colors.surfaceContainer,
            contentColor = if (tonal) colors.onPrimaryContainer else colors.onSurface,
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = AppSpacing.md, vertical = AppSpacing.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            icon?.let { FinanceIcon(it, 16.dp, if (tonal) colors.onPrimaryContainer else colors.primary) }
            SingleLineText(label, style = LocalAppTypography.current.labelMd)
        }
    }
}

@Composable
internal fun SectionHeading(label: String, onSeeAll: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SingleLineText(label, Modifier.weight(1f).padding(end = AppSpacing.md), style = LocalAppTypography.current.titleMd)
        if (onSeeAll != null) TextButton(onClick = onSeeAll) {
            SingleLineText("See all", style = LocalAppTypography.current.labelMd)
        }
    }
}

@Composable
internal fun StatusPill(label: String, background: Color, foreground: Color, icon: DrawableResource? = null) {
    Surface(shape = AppShapes.pill, color = background, contentColor = foreground) {
        Row(
            Modifier.padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { FinanceIcon(it, 14.dp, foreground) }
            SingleLineText(label, style = LocalAppTypography.current.labelSm.tabularNumerals())
        }
    }
}

internal fun LocalDate.shortLabel() = "$day ${month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)}"

internal fun LocalDateTime.clockLabel() =
    "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

@Composable
internal fun ChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    minWidth: androidx.compose.ui.unit.Dp = 60.dp,
    horizontalPadding: androidx.compose.ui.unit.Dp = AppSpacing.sm,
    modifier: Modifier = Modifier,
    wrapLabel: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    Box(
        modifier.heightIn(min = AppSpacing.minimumTouchTarget).widthIn(min = minWidth, max = 140.dp)
            .clip(AppShapes.md)
            .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, style = LocalAppTypography.current.labelSm.tabularNumerals(),
            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            textAlign = TextAlign.Center, softWrap = wrapLabel,
            maxLines = if (wrapLabel) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
