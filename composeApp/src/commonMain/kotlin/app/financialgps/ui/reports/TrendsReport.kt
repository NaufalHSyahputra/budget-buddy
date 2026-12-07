package app.financialgps.ui.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.financialgps.domain.CategoryComparison
import app.financialgps.domain.DateRange
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.SpendingPace
import app.financialgps.domain.TransactionType
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.formatIdr
import app.financialgps.resources.Res
import app.financialgps.resources.ph_caret_right
import app.financialgps.ui.components.CategoryBubble
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.transactions.ReportLedgerFilter

@Composable
internal fun TrendsReport(
    pace: SpendingPace, comparisons: List<CategoryComparison>, range: DateRange, wallet: Long?,
    masked: Boolean, onLedger: (HistoryFilters) -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    FinanceCard(Modifier.fillMaxWidth()) {
        SingleLineText("Cumulative Spending Pace", style = typography.titleMd)
        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
            ChartLegend("Spending", colors.primary)
            ChartLegend("Safe pace", colors.onSurfaceVariant)
        }
        ReportLineChart(range, listOf(
            ReportLine(pace.points.map { it.actual }, colors.primary),
            ReportLine(pace.points.map { it.target }, colors.onSurfaceVariant, dashed = true),
        ), masked, dayAxis = true) { index ->
            val point = pace.points[index]
            SingleLineText(point.date.shortLabel(), style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
            SingleLineText(point.actual?.let { "Spent ${it.formatIdr()}" } ?: "No spending recorded yet",
                style = typography.labelMd.tabularNumerals())
            SingleLineText("Target ${point.target.formatIdr()}", style = typography.labelMd.tabularNumerals())
        }
        val remaining = pace.projectedRemaining
        if (!masked && remaining != null) {
            val text = if (remaining >= 0L) "On track. Projected ${remaining.formatIdr()} left at the end of the period."
            else "Spending ahead of pace. Projected ${(-remaining).formatIdr()} over your target."
            Text(
                text, Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.md).padding(AppSpacing.md),
                style = typography.bodySm.tabularNumerals(), maxLines = 3, overflow = TextOverflow.Ellipsis,
                color = if (remaining >= 0L) colors.onSuccessContainer else colors.onWarningContainer,
            )
        }
    }
    FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
        SingleLineText("Category Comparison", style = typography.titleMd)
        if (comparisons.isEmpty()) SingleLineText("No spending to compare", style = typography.bodySm, color = colors.onSurfaceVariant)
        comparisons.forEach { comparison ->
            val category = comparison.category
            val name = category.name.categoryDisplayName()
            val delta = comparison.delta
            val percent = comparison.percent
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(AppShapes.sm).clickable(role = Role.Button) {
                    onLedger(HistoryFilters(type = TransactionType.EXPENSE, wallet = wallet, category = category.id, dates = range,
                        report = ReportLedgerFilter(name, categoryIds = setOf(category.id), cashflowOnly = true)))
                },
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryBubble(category)
                Column(Modifier.weight(1f)) {
                    SingleLineText(name, style = typography.labelLg)
                    SingleLineText("vs ${if (masked) MaskedIdr else comparison.previous.formatIdr()}",
                        style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
                }
                Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.End) {
                    ReportAmount(comparison.current, masked)
                    if (!masked) {
                        val (background, foreground) = when {
                            percent == null -> colors.transferContainer to colors.onTransferContainer
                            delta > 0 -> colors.errorContainer to colors.onErrorContainer
                            delta < 0 -> colors.successContainer to colors.onSuccessContainer
                            else -> colors.surfaceContainerLow to colors.onSurfaceVariant
                        }
                        val direction = if (delta > 0) "+" else if (delta < 0) "-" else ""
                        SingleLineText(if (percent == null) "New" else "$direction$percent%",
                            Modifier.background(background, AppShapes.pill).padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
                            style = typography.labelSm.tabularNumerals(), color = foreground)
                    }
                }
                FinanceIcon(Res.drawable.ph_caret_right, 14.dp, colors.onSurfaceVariant)
            }
        }
    }
}
