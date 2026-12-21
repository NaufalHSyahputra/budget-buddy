package app.financialgps.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.financialgps.resources.Res
import app.financialgps.resources.ph_chart_pie_slice
import app.financialgps.resources.ph_squares_four
import app.financialgps.resources.ph_house
import app.financialgps.resources.ph_plus
import app.financialgps.resources.ph_wallet
import app.financialgps.resources.ph_list_bullets
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import org.jetbrains.compose.resources.DrawableResource

internal enum class MainTab(val label: String, val icon: DrawableResource) {
    HOME("Home", Res.drawable.ph_house),
    TRANSACTIONS("Transaction", Res.drawable.ph_list_bullets),
    REPORTS("Reports", Res.drawable.ph_chart_pie_slice),
    WALLETS("Wallets", Res.drawable.ph_wallet),
    MORE("More", Res.drawable.ph_squares_four),
}

internal val compactNavigationSlots = listOf(MainTab.HOME, MainTab.TRANSACTIONS, null, MainTab.REPORTS, MainTab.MORE)
internal val simpleFinanceNavigationSlots = listOf(MainTab.HOME, MainTab.TRANSACTIONS, null, MainTab.WALLETS, MainTab.MORE)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NavigationBar(
    selected: MainTab, onTab: (MainTab) -> Unit, onAdd: () -> Unit, enabled: Boolean, onVoice: (() -> Unit)?,
    simpleFinance: Boolean = false, showReports: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val colors = LocalAppColors.current
    val labelStyle = LocalAppTypography.current.labelSm
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val addSlot = 60.dp
    val transactionsLabel = if (simpleFinance) "Transactions" else MainTab.TRANSACTIONS.label
    val slots = (if (simpleFinance) simpleFinanceNavigationSlots else compactNavigationSlots)
        .filter { showReports || it != MainTab.REPORTS }
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainer.copy(alpha = if (colors.isDark) 0.88f else 0.85f))) {
        HorizontalDivider(color = colors.outline)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(AppSpacing.xs)) {
            val available = maxWidth - addSlot
            val tabs = slots.filterNotNull()
            fun widthFor(label: String) = maxOf(48.dp, with(density) {
                measurer.measure(label, style = labelStyle, softWrap = false, maxLines = 1).size.width.toDp()
            } + AppSpacing.xs)
            val labels = tabs.associateWith { tab ->
                when (tab) {
                    MainTab.TRANSACTIONS -> transactionsLabel
                    MainTab.MORE -> if (simpleFinance) "Manage" else tab.label
                    else -> tab.label
                }
            }
            fun totalWidth(labels: Map<MainTab, String>) = labels.values.fold(0.dp) { sum, label -> sum + widthFor(label) }
            val visualLabels = if (totalWidth(labels) > available) labels + (MainTab.TRANSACTIONS to "History") else labels
            val minWidth = totalWidth(visualLabels)
            val iconsOnly = minWidth > available
            val gap = (available - minWidth) / tabs.size
            Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                slots.forEach { tab ->
                    if (tab != null) {
                        val label = labels.getValue(tab)
                        val visual = visualLabels.getValue(tab).takeUnless { iconsOnly }
                        val active = if (simpleFinance && selected == MainTab.REPORTS) MainTab.MORE else selected
                        val width = if (visual == null) Modifier.weight(1f) else Modifier.width(widthFor(visual) + gap)
                        NavigationTab(tab, label, visual, active, onTab, enabled, width)
                    } else {
                        Box(Modifier.width(addSlot), contentAlignment = Alignment.Center) {
                            Surface(
                                modifier = Modifier.offset(y = (-8).dp).size(48.dp).combinedClickable(
                                    enabled = enabled, role = androidx.compose.ui.semantics.Role.Button,
                                    onClick = onAdd, onLongClickLabel = "Voice entry", onLongClick = onVoice?.let { voice ->
                                        {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            voice()
                                        }
                                    },
                                ),
                                shape = AppShapes.pill, color = colors.primary,
                                border = BorderStroke(2.dp, colors.surface),
                                shadowElevation = 3.dp,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    FinanceIcon(Res.drawable.ph_plus, 22.dp, colors.onPrimary, "Add Transaction")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationTab(tab: MainTab, label: String, visualLabel: String?, selected: MainTab,
    onTab: (MainTab) -> Unit, enabled: Boolean, modifier: Modifier) {
    val colors = LocalAppColors.current
    val tint = if (tab == selected) colors.primary else colors.onSurfaceVariant
    Column(
        modifier.heightIn(min = 56.dp)
            .then(if (visualLabel != label) Modifier.semantics { contentDescription = label } else Modifier)
            .selectable(selected = tab == selected, enabled = enabled, role = Role.Tab, onClick = { onTab(tab) }),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xs, Alignment.CenterVertically),
    ) {
        FinanceIcon(tab.icon, 20.dp, tint)
        if (visualLabel != null) Text(visualLabel,
            modifier = if (visualLabel != label) Modifier.clearAndSetSemantics { } else Modifier,
            color = tint, style = LocalAppTypography.current.labelSm, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
    }
}
