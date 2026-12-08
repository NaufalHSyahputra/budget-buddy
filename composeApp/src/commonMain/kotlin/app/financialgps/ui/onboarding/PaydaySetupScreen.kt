package app.financialgps.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.financialgps.domain.PaydayCycleEngine
import app.financialgps.domain.PaydayRule
import app.financialgps.ui.components.ChoiceChip
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.shortLabel
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.datetime.LocalDate

@Composable
internal fun PaydaySetupScreen(
    rule: PaydayRule,
    today: LocalDate,
    onDayChange: (Int) -> Unit,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    saving: Boolean,
    error: String?,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    SetupPage(3, if (saving) "Saving…" else "Start Tracking", onFinish, onBack, busy = saving, error = error) {
        SetupHeading("When do you usually get paid?", "Used to reset your monthly budget cycle and daily Safe-to-Spend.")
        FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.sm, spacing = AppSpacing.md) {
            FlowRow(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                listOf(1 to "1st of month (Flexible)", 25 to "25th", 28 to "28th").forEach { (day, name) ->
                    ChoiceChip(name, selected = rule.day == day, enabled = !saving) { onDayChange(day) }
                }
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(Modifier.horizontalScroll(rememberScrollState()).selectableGroup()) {
                    (1..31).chunked(7).forEach { week ->
                        Row {
                            week.forEach { day ->
                                val active = day == rule.day
                                Box(
                                    Modifier.size(AppSpacing.minimumTouchTarget).clip(AppShapes.md)
                                        .background(if (active) colors.primary else colors.surfaceContainer)
                                        .selectable(active, enabled = !saving, role = Role.RadioButton) { onDayChange(day) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SingleLineText(day.toString(), style = typography.labelLg.tabularNumerals(),
                                        color = if (active) colors.onPrimary else colors.onSurface)
                                }
                            }
                        }
                    }
                }
            }
            val cycle = PaydayCycleEngine.cycleFor(today, rule)
            Column(Modifier.fillMaxWidth().clip(AppShapes.md).background(colors.surfaceContainerLow).padding(AppSpacing.md),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                SingleLineText("Your first cycle", style = typography.labelMd, color = colors.onSurfaceVariant)
                SingleLineText("${cycle.start.shortLabel()} – ${cycle.endInclusive.shortLabel()}",
                    style = typography.titleMd.tabularNumerals())
            }
        }
    }
}
