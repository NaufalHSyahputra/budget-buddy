package app.financialgps.ui.reports

import app.financialgps.ui.components.PastelIconBubble
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.financialgps.domain.DateRange
import app.financialgps.domain.InsightKind
import app.financialgps.domain.ReportCashflow
import app.financialgps.domain.ReportCategory
import app.financialgps.domain.TransactionType
import app.financialgps.domain.categoryDisplayName
import app.financialgps.resources.Res
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_coffee
import app.financialgps.resources.ph_dots_three_circle
import app.financialgps.resources.ph_receipt
import app.financialgps.resources.ph_calendar_blank
import app.financialgps.resources.ph_trend_up
import app.financialgps.ui.components.CategoryBubble
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.SegmentedPillRow
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.transactions.ReportLedgerFilter

@Composable
internal fun OverviewReport(
    data: ReportCashflow, range: DateRange, wallet: Long?, breakdown: TransactionType,
    onBreakdown: (TransactionType) -> Unit, masked: Boolean, onLedger: (HistoryFilters) -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    CashflowStrip(data.summary, masked)
    FinanceCard(Modifier.fillMaxWidth()) {
        SingleLineText("Income vs. Spending", style = typography.titleMd)
        GroupedCashflowChart(data.buckets, masked)
    }
    FinanceCard(Modifier.fillMaxWidth()) {
        SingleLineText("By Category", style = typography.titleMd)
        SegmentedPillRow(
            listOf(TransactionType.EXPENSE, TransactionType.INCOME), breakdown, onBreakdown,
            { if (it == TransactionType.EXPENSE) "Spending" else "Income" }, groupLabel = "Category breakdown",
        )
        val spending = breakdown == TransactionType.EXPENSE
        val ordered = if (spending) data.spendingCategories else data.incomeCategories
        val total = if (spending) data.summary.expense else data.summary.income
        if (ordered.isEmpty()) {
            SingleLineText(if (spending) "No spending in this period" else "No income in this period",
                style = typography.bodySm, color = colors.onSurfaceVariant)
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val slices = ordered.map { it to (it.category?.colorKey?.let(PresetColor::fromKey)?.resolve()?.foreground
                    ?: colors.onSurfaceVariant) }
                val select: (ReportCategory) -> Unit = { row ->
                    val name = row.category?.name?.categoryDisplayName() ?: "Other categories"
                    onLedger(HistoryFilters(
                        type = breakdown, wallet = wallet, category = row.category?.id, dates = range,
                        report = ReportLedgerFilter(name, categoryIds = row.ids, cashflowOnly = true),
                    ))
                }
                if (maxWidth >= 470.dp) {
                    Row(
                        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                    ) {
                        CategoryRing(total, slices, masked)
                        CategoryRows(slices, masked, select, Modifier.weight(1f))
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                    ) {
                        CategoryRing(total, slices, masked)
                        CategoryRows(slices, masked, select, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
    FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
        SingleLineText("Insights", style = typography.titleMd)
        val empty = when {
            masked -> "Amounts are hidden"
            data.transactionCount < 3 && data.insights.isEmpty() -> "Log a few more transactions to see spending insights"
            data.insights.isEmpty() -> "No spending patterns stood out in this period"
            else -> null
        }
        if (empty != null) SingleLineText(empty, style = typography.bodySm, color = colors.onSurfaceVariant)
        else data.insights.forEach { insight ->
            Row(
                Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.md).padding(AppSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = when (insight.kind) {
                    InsightKind.SMALL_PURCHASES -> Res.drawable.ph_coffee
                    InsightKind.TRANSFER_FEES -> Res.drawable.ph_receipt
                    InsightKind.WEEKEND_PACE -> Res.drawable.ph_calendar_blank
                    InsightKind.CATEGORY_JUMP -> Res.drawable.ph_trend_up
                }
                PastelIconBubble(icon, colors.primary)
                Text(insight.text, Modifier.weight(1f), style = typography.bodySm.tabularNumerals(),
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CategoryRing(total: Long, slices: List<Pair<ReportCategory, Color>>, masked: Boolean) {
    val colors = LocalAppColors.current
    Box(Modifier.size(156.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val width = 12.dp.toPx()
            val frame = Size(size.width - width, size.height - width)
            var start = -90f
            if (masked) drawCircle(colors.outlineVariant, radius = frame.width / 2, style = Stroke(width))
            else slices.forEach { (category, tint) ->
                val sweep = (360 * (category.total.toDouble() / total)).toFloat()
                val gap = if (slices.size == 1) 0f else minOf(sweep * 0.22f, 2f)
                drawArc(tint, start + gap / 2, sweep - gap, false, Offset(width / 2, width / 2), frame,
                    style = Stroke(width))
                start += sweep
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SingleLineText("Total", style = LocalAppTypography.current.labelSm, color = colors.onSurfaceVariant)
            ReportAmount(total, masked)
        }
    }
}

@Composable
private fun CategoryRows(
    slices: List<Pair<ReportCategory, Color>>, masked: Boolean, onSelect: (ReportCategory) -> Unit, modifier: Modifier,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    Column(modifier) {
        slices.forEach { (row, tint) ->
            val category = row.category
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(AppShapes.sm)
                    .clickable(role = Role.Button) { onSelect(row) },
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (category == null) PastelIconBubble(Res.drawable.ph_dots_three_circle, tint)
                else CategoryBubble(category)
                SingleLineText(category?.name?.categoryDisplayName() ?: "Others", Modifier.weight(1f), style = typography.labelLg)
                if (!masked) SingleLineText("${row.share}%", style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
                ReportAmount(row.total, masked, Modifier.weight(0.9f), textAlign = TextAlign.End)
                FinanceIcon(Res.drawable.ph_caret_right, 14.dp, colors.onSurfaceVariant)
            }
        }
    }
}
