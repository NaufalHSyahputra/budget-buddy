package app.financialgps.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.financialgps.resources.Res
import app.financialgps.resources.ph_dots_six_vertical
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors

@Composable
internal fun OrderedCard(
    modifier: Modifier,
    handle: Modifier,
    accent: Color,
    lifted: Boolean,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val background = Modifier.clip(AppShapes.card())
            .background(if (lifted) colors.surfaceContainerHigh else colors.surfaceContainer)
            .border(1.dp, colors.outline, AppShapes.lg)
            .drawBehind { drawRect(accent, size = Size(4.dp.toPx(), size.height)) }
    Row(
        modifier.fillMaxWidth().tactileCardPress(interaction).then(background)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, onClick = onClick)
            .padding(start = AppSpacing.md, end = AppSpacing.xs, top = AppSpacing.sm, bottom = AppSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
        Box(handle, contentAlignment = Alignment.Center) {
            FinanceIcon(Res.drawable.ph_dots_six_vertical, 18.dp, colors.onSurfaceVariant)
        }
    }
}
