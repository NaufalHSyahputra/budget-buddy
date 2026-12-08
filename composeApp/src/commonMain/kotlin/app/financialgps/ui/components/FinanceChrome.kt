package app.financialgps.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.financialgps.domain.DateRange
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

internal val LocalInsideFinanceCard = staticCompositionLocalOf { false }

@Composable
internal fun FinanceCard(
    modifier: Modifier = Modifier,
    padding: Dp = AppSpacing.lg,
    spacing: Dp = AppSpacing.md,
    containerColor: Color = LocalAppColors.current.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalAppColors.current
    val isInset = containerColor != colors.surfaceContainer
    val nested = LocalInsideFinanceCard.current
    val wide = LocalAppWindowSizeClass.current.isWide
    Surface(
        modifier = modifier,
        shape = if (nested || isInset) AppShapes.md else AppShapes.card(),
        color = if (nested && !isInset) Color.Transparent else containerColor,
        contentColor = colors.onSurface,
        border = if (nested || isInset) null else BorderStroke(1.dp, if (wide) colors.outlineVariant else colors.outline),
    ) {
        CompositionLocalProvider(LocalInsideFinanceCard provides true) {
            Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
        }
    }
}

@Composable
internal fun FinanceIcon(
    resource: DrawableResource,
    size: Dp,
    color: Color,
    description: String? = null,
) = Icon(painterResource(resource), description, Modifier.size(size), tint = color)

@Composable
internal fun FinanceBadge(label: String, icon: DrawableResource? = null) {
    val colors = LocalAppColors.current
    Surface(shape = AppShapes.pill, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Row(
            Modifier.padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
        ) {
            icon?.let { FinanceIcon(it, 14.dp, colors.onPrimaryContainer) }
            SingleLineText(label, style = LocalAppTypography.current.labelSm.tabularNumerals())
        }
    }
}

internal fun DateRange.displayLabel(): String {
    fun LocalDate.shortDate() = "$day ${month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)}"
    if (start.year != endInclusive.year) return "${start.shortDate()} ${start.year} – ${endInclusive.shortDate()} ${endInclusive.year}"
    return "${start.shortDate()} – ${endInclusive.shortDate()} ${endInclusive.year}"
}
