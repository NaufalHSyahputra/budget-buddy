package app.financialgps.ui.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.domain.Cashflow
import app.financialgps.domain.CashflowBucket
import app.financialgps.domain.DateRange
import app.financialgps.domain.formatIdr
import app.financialgps.domain.plusDays
import app.financialgps.resources.Res
import app.financialgps.resources.ph_caret_left
import app.financialgps.resources.ph_caret_right
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.displayLabel
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlin.math.roundToInt

@Composable
internal fun CashflowStrip(totals: Cashflow, masked: Boolean) {
    val colors = LocalAppColors.current
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.md).padding(AppSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        val labels = listOf("Income", "Spending", "Net Saved")
        val values = listOf(totals.income, totals.expense, totals.net)
        val tints = listOf(colors.onSuccessContainer, colors.onErrorContainer, if (totals.net >= 0) colors.onSuccessContainer else colors.onErrorContainer)
        labels.indices.forEach { index ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SingleLineText(labels[index], style = LocalAppTypography.current.labelSm, color = colors.onSurfaceVariant)
                ReportAmount(values[index], masked, Modifier.fillMaxWidth(), signed = index == 2, color = tints[index], compact = true)
            }
        }
    }
}

@Composable
internal fun GroupedCashflowChart(buckets: List<CashflowBucket>, masked: Boolean, spendingOnly: Boolean = false) {
    val colors = LocalAppColors.current
    val type = LocalAppTypography.current
    if (masked) {
        SingleLineText("Amounts are hidden", style = type.bodySm, color = colors.onSurfaceVariant)
        return
    }
    var selected by remember(buckets) { mutableIntStateOf(-1) }
    val peak = buckets.maxOfOrNull {
        if (spendingOnly) it.totals.expense else maxOf(it.totals.income, it.totals.expense)
    } ?: 0L
    if (peak == 0L) {
        SingleLineText(if (spendingOnly) "No spending recorded for this period" else "No income or spending in this period",
            style = type.bodySm, color = colors.onSurfaceVariant)
        return
    }
    if (!spendingOnly) Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        ChartLegend("Income", colors.success)
        ChartLegend("Spending", colors.error)
    }
    if (selected in buckets.indices) {
        val bucket = buckets[selected]
        Column {
            SingleLineText(bucket.range.displayLabel(), style = type.labelMd.tabularNumerals(),
                modifier = Modifier.padding(bottom = AppSpacing.xs))
            if (spendingOnly) SingleLineText(bucket.totals.expense.formatIdr(), style = type.labelLg.tabularNumerals())
            else CashflowStrip(bucket.totals, masked = false)
        }
    }
    val shown = buckets.size
    Box(Modifier.fillMaxWidth().height(if (spendingOnly) 104.dp else 144.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            for (line in 0..3) {
                val y = size.height * line / 3
                drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
        }
        Row(Modifier.fillMaxSize().selectableGroup()) {
            buckets.forEachIndexed { index, bucket ->
                Canvas(
                    Modifier.weight(1f).fillMaxSize().clip(AppShapes.sm)
                        .background(if (selected == index) colors.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
                        .selectable(selected == index, role = Role.Button) { selected = index }
                        .semantics {
                            contentDescription = if (spendingOnly) {
                                "${bucket.range.displayLabel()}, ${bucket.totals.expense.formatIdr()} recorded spending"
                            } else bucket.range.displayLabel()
                        },
                ) {
                    val bar = minOf(size.width * (if (spendingOnly) 0.60f else 0.29f), 20.dp.toPx())
                    val gap = if (spendingOnly) 0f else minOf(size.width * 0.08f, 4.dp.toPx())
                    val series = if (spendingOnly) listOf(bucket.totals.expense to colors.primary)
                        else listOf(bucket.totals.income to colors.success, bucket.totals.expense to colors.error)
                    val left = (size.width - series.size * bar - gap) / 2f
                    series
                        .forEachIndexed { pairIndex, (amount, tint) ->
                            val height = (size.height * (amount.toDouble() / peak)).toFloat()
                            if (height > 0) drawRect(tint, Offset(left + pairIndex * (bar + gap), size.height - height), Size(bar, height))
                        }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        buckets.forEachIndexed { index, bucket ->
            val every = if (shown > 7) 3 else 1
            val label = when {
                index % every != 0 && index != shown - 1 -> ""
                shown <= 6 -> bucket.range.start.shortLabel()
                else -> bucket.range.start.day.toString()
            }
            SingleLineText(label, Modifier.weight(1f), color = colors.onSurfaceVariant,
                style = type.labelSm.tabularNumerals(), textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun ChartLegend(label: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
        Box(Modifier.size(8.dp).background(tint, AppShapes.sm))
        SingleLineText(label, style = LocalAppTypography.current.labelSm, color = LocalAppColors.current.onSurfaceVariant)
    }
}

internal data class ReportLine(val amounts: List<Long?>, val tint: Color, val dashed: Boolean = false)

@Composable
internal fun ReportLineChart(
    range: DateRange, lines: List<ReportLine>, masked: Boolean,
    fill: Boolean = false, dayAxis: Boolean = false, hoverPoints: Boolean = false, useRangeEnd: Boolean = false,
    caption: @Composable (index: Int) -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    if (masked) {
        SingleLineText("Amounts are hidden", style = typography.bodySm, color = colors.onSurfaceVariant)
        return
    }
    val count = lines.maxOfOrNull { it.amounts.size } ?: 0
    val stops = remember(lines) { lines.flatMap { it.amounts.filterNotNull() } }
    if (stops.isEmpty()) {
        SingleLineText("No data for these dates", style = typography.bodySm, color = colors.onSurfaceVariant)
        return
    }
    var selected by remember(range, count) { mutableIntStateOf(-1) }
    val minimum = if (fill) stops.min() else 0L
    val maximum = maxOf(0L, stops.max())
    val span = (maximum.toULong() - minimum.toULong()).toDouble()
    fun x(index: Int, width: Float) = if (count == 1) width / 2 else index.toFloat() * width / (count - 1)
    fun indexAt(position: Float, width: Int) = (position / width * (count - 1)).roundToInt().coerceIn(0, count - 1)

    Canvas(
        Modifier.fillMaxWidth().height(160.dp)
            .then(if (hoverPoints) Modifier.pointerInput(count) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move) {
                            event.changes.firstOrNull()?.let { selected = indexAt(it.position.x, size.width) }
                        }
                    }
                }
            } else Modifier)
            .pointerInput(count) {
                detectTapGestures { selected = indexAt(it.x, size.width) }
            }
            .pointerInput(count) {
                detectHorizontalDragGestures { change, _ -> selected = indexAt(change.position.x, size.width) }
            },
    ) {
        val gutter = 4.dp.toPx()
        val height = size.height - 2 * gutter
        fun y(amount: Long): Float {
            val distance = amount.coerceIn(minimum, maximum).toULong() - minimum.toULong()
            val fraction = if (span == 0.0) 0.5f else (distance.toDouble() / span).toFloat()
            return gutter + height * (1f - fraction)
        }
        for (tick in 0..3) {
            val padding = gutter + height * tick / 3f
            drawLine(colors.outlineVariant, Offset(0f, padding), Offset(size.width, padding), 1.dp.toPx())
        }
        if (minimum < 0L) drawLine(colors.outline, Offset(0f, y(0L)), Offset(size.width, y(0L)), 1.dp.toPx())
        lines.forEach { line ->
            val stride = maxOf(1, line.amounts.size / 240)
            val last = line.amounts.indexOfLast { it != null }
            if (last < 0) return@forEach
            val points = (0..last).mapNotNull { index ->
                if (index % stride != 0 && index != last && index != selected) null
                else line.amounts[index]?.let { Offset(x(index, size.width), y(it)) }
            }
            if (points.isEmpty()) return@forEach
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.zipWithNext().forEach { (a, b) ->
                    if (fill && !line.dashed) {
                        val mid = (a.x + b.x) / 2f
                        cubicTo(mid, a.y, mid, b.y, b.x, b.y)
                    } else lineTo(b.x, b.y)
                }
            }
            if (fill && !line.dashed && points.size > 1) {
                val area = Path().apply {
                    addPath(path)
                    lineTo(points.last().x, y(0L))
                    lineTo(points.first().x, y(0L))
                    close()
                }
                drawPath(area, line.tint.copy(alpha = 0.10f))
            }
            drawPath(path, line.tint, style = Stroke(
                width = if (line.dashed) 1.5.dp.toPx() else 2.5.dp.toPx(),
                pathEffect = if (line.dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null,
            ))
            if (points.size == 1) drawCircle(line.tint, 3.dp.toPx(), points.first())
        }
        if (selected >= 0) {
            val selectedX = x(selected, size.width)
            drawLine(colors.onSurfaceVariant.copy(alpha = 0.45f), Offset(selectedX, 0f),
                Offset(selectedX, size.height), 1.dp.toPx())
            lines.forEach { line -> line.amounts.getOrNull(selected)?.let {
                drawCircle(line.tint, 4.dp.toPx(), Offset(selectedX, y(it)))
            } }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        SingleLineText(if (dayAxis) "Day 1" else range.start.shortLabel(),
            style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
        SingleLineText(if (dayAxis) "Day $count" else (if (useRangeEnd) range.endInclusive else range.start.plusDays(count - 1)).shortLabel(),
            style = typography.labelSm.tabularNumerals(), color = colors.onSurfaceVariant)
    }
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceContainerLow, AppShapes.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { selected = if (selected < 0) count - 1 else selected - 1 }, enabled = selected != 0) {
            FinanceIcon(Res.drawable.ph_caret_left, 18.dp, colors.onSurfaceVariant, "Previous chart point")
        }
        Column(Modifier.weight(1f)) {
            if (selected >= 0) caption(selected)
            else SingleLineText("Inspect chart", style = typography.labelMd, color = colors.onSurfaceVariant)
        }
        IconButton(onClick = { selected++ }, enabled = selected < count - 1) {
            FinanceIcon(Res.drawable.ph_caret_right, 18.dp, colors.onSurfaceVariant, "Next chart point")
        }
    }
}
