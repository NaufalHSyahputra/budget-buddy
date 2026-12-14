package app.financialgps.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.financialgps.resources.*
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.DrawableResource
import kotlin.math.roundToInt

private data class RailHint(val label: String, val centerY: Int)

private class RailHints {
    var current by mutableStateOf<RailHint?>(null)
    var railTop by mutableStateOf(0)
}

internal enum class WorkspaceDestination(
    val label: String,
    val icon: DrawableResource,
    val section: String,
    val aliases: String = "",
) {
    DASHBOARD("Dashboard", Res.drawable.ph_house, "Workspace", "Home"),
    TRANSACTIONS("Transactions", Res.drawable.ph_list_bullets, "Workspace", "History ledger"),
    REPORTS("Reports", Res.drawable.ph_chart_pie_slice, "Workspace", "Analysis"),
    WALLETS("Wallets", Res.drawable.ph_wallet, "Accounts & Plans", "Accounts"),
    BUDGETS("Budgets", Res.drawable.ph_calculator, "Accounts & Plans"),
    RECURRING("Recurring", Res.drawable.ph_arrows_clockwise, "Accounts & Plans", "Subscriptions"),
    ASSETS("Savings & Investments", Res.drawable.ph_piggy_bank, "Accounts & Plans", "Assets"),
    DEBTS("Borrow & Lend", Res.drawable.ph_hand_coins, "Accounts & Plans", "Debts"),
    RULES("Auto-Categorize Rules", Res.drawable.ph_sparkle, "Master Data & System", "Rules"),
    CATEGORIES("Categories", Res.drawable.ph_tag, "Master Data & System"),
    TEMPLATES("Pinned Templates", Res.drawable.ph_push_pin, "Master Data & System", "Templates"),
    SETTINGS("Settings", Res.drawable.ph_sliders_horizontal, "Master Data & System", "More"),
}

@Composable
internal fun WorkspaceNavigation(
    size: AppWindowSizeClass,
    selected: WorkspaceDestination?,
    enabled: Boolean,
    cycle: String?,
    recurringCount: Int,
    onNavigate: (WorkspaceDestination) -> Unit,
    onNew: () -> Unit,
    onPalette: () -> Unit,
    onTheme: () -> Unit,
    hasContextualAdd: Boolean = false,
    destinations: List<WorkspaceDestination> = WorkspaceDestination.entries,
) {
    val expanded = size == AppWindowSizeClass.Expanded
    val hints = remember { RailHints() }.takeUnless { expanded }
    Box(Modifier.width(if (expanded) 240.dp else 76.dp).fillMaxHeight().zIndex(1f)
        .onGloballyPositioned { hints?.railTop = it.positionInRoot().y.roundToInt() }) {
        WorkspaceNavigationItems(expanded, selected, enabled, cycle, recurringCount,
            onNavigate, onNew, onPalette, onTheme, hasContextualAdd, hints, destinations)
        hints?.current?.let { hint -> RailTooltip(hint, hints.railTop) }
    }
}

@Composable
private fun WorkspaceNavigationItems(
    expanded: Boolean, selected: WorkspaceDestination?, enabled: Boolean, cycle: String?, recurringCount: Int,
    onNavigate: (WorkspaceDestination) -> Unit, onNew: () -> Unit, onPalette: () -> Unit, onTheme: () -> Unit,
    hasContextualAdd: Boolean, hints: RailHints?, destinations: List<WorkspaceDestination>,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    Column(
        Modifier.fillMaxSize().background(colors.surfaceContainer)
            .padding(horizontal = if (expanded) 12.dp else 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        WorkspaceAction("New Transaction", "N".takeUnless { hasContextualAdd }, Res.drawable.ph_plus, expanded, enabled, true, hints, onNew)
        WorkspaceAction("Jump to…", "Ctrl+K", Res.drawable.ph_magnifying_glass, expanded, enabled, false, hints, onPalette)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            destinations.groupBy { it.section }.forEach { (section, destinations) ->
                if (expanded) {
                    SingleLineText(section, Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, bottom = 4.dp),
                        style = typography.labelSm, color = colors.onSurfaceVariant)
                } else {
                    HorizontalDivider(Modifier.padding(vertical = 4.dp, horizontal = 10.dp), color = colors.outlineVariant)
                }
                for (destination in destinations) {
                    val active = destination == selected
                    val interaction = remember { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    val foreground = if (active) colors.onPrimaryContainer else colors.onSurface
                    val fill = when {
                        active -> colors.primaryContainer
                        hovered && enabled -> colors.surfaceContainerLow
                        else -> Color.Transparent
                    }
                    val count = recurringCount.takeIf { destination == WorkspaceDestination.RECURRING && it > 0 }
                    NavigationTooltip(destination.label, hints, hovered) {
                        Row(
                            (if (expanded) Modifier.fillMaxWidth() else Modifier.width(48.dp))
                                .heightIn(min = if (expanded) 40.dp else 44.dp).clip(RoundedCornerShape(10.dp))
                                .background(fill).hoverable(interaction, enabled)
                                .selectable(active, enabled, Role.Tab) { onNavigate(destination) }
                                .padding(horizontal = if (expanded) 12.dp else 0.dp),
                            horizontalArrangement = if (expanded) Arrangement.spacedBy(8.dp) else Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FinanceIcon(destination.icon, 18.dp, foreground, if (expanded) null else destination.label)
                            if (expanded) {
                                SingleLineText(destination.label, Modifier.weight(1f), style = typography.labelMd, color = foreground)
                                count?.let { ShortcutKeycap(it.toString()) }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        if (expanded && cycle != null) {
            SingleLineText(cycle, Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp),
                style = typography.labelSm, color = colors.onSurfaceVariant)
        }
        WorkspaceAction(if (colors.isDark) "Switch to light" else "Switch to dark", null,
            Res.drawable.ph_circle_half, expanded, enabled, false, hints, onTheme)
    }
}

@Composable
private fun WorkspaceAction(
    label: String,
    key: String?,
    icon: DrawableResource,
    expanded: Boolean,
    enabled: Boolean,
    primary: Boolean,
    hints: RailHints?,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val foreground = if (primary) colors.onPrimary else colors.onSurface
    val fill = when {
        primary && hovered -> colors.primary.copy(alpha = 0.92f)
        primary -> colors.primary
        hovered -> colors.surfaceContainerHigh
        else -> colors.surfaceContainerLow
    }
    NavigationTooltip(label, hints, hovered) {
        Surface(onClick, (if (expanded) Modifier.fillMaxWidth() else Modifier.size(48.dp)).heightIn(min = 44.dp)
            .hoverable(interaction, enabled), enabled, shape = RoundedCornerShape(10.dp), color = fill, contentColor = foreground) {
            Row(
                Modifier.padding(horizontal = if (expanded) 10.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expanded) Arrangement.spacedBy(8.dp) else Arrangement.Center,
            ) {
                FinanceIcon(icon, 18.dp, foreground, if (expanded) null else label)
                if (expanded) {
                    SingleLineText(label, Modifier.weight(1f), style = LocalAppTypography.current.labelMd, color = foreground)
                    if (key != null) ShortcutKeycap(key, foreground, if (primary) foreground.copy(alpha = 0.16f) else colors.surfaceContainer)
                }
            }
        }
    }
}

@Composable
private fun NavigationTooltip(label: String, hints: RailHints?, hovered: Boolean, content: @Composable () -> Unit) {
    if (hints == null) {
        content()
        return
    }
    var center by remember { mutableStateOf(0) }
    LaunchedEffect(hovered, label, center) {
        if (!hovered) return@LaunchedEffect
        delay(500)
        val hint = RailHint(label, center)
        hints.current = hint
        try {
            awaitCancellation()
        } finally {
            if (hints.current === hint) hints.current = null
        }
    }
    Box(Modifier.onGloballyPositioned { center = it.positionInRoot().y.roundToInt() + it.size.height / 2 }) { content() }
}

@Composable
private fun RailTooltip(hint: RailHint, railTop: Int) {
    val colors = LocalAppColors.current
    Layout(
        content = {
            SingleLineText(hint.label, Modifier.clearAndSetSemantics { }
                .background(colors.onSurface, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                style = LocalAppTypography.current.labelMd, color = colors.surface)
        },
    ) { measurables, _ ->
        val label = measurables.single().measure(Constraints(maxWidth = 240.dp.roundToPx()))
        // Place the hint beside the rail without creating a popup that can intercept clicks.
        layout(0, 0) { label.place(76.dp.roundToPx(), hint.centerY - railTop - label.height / 2) }
    }
}

@Composable
internal fun ShortcutKeycap(
    label: String,
    foreground: Color = LocalAppColors.current.onSurfaceVariant,
    background: Color = LocalAppColors.current.surfaceContainerHigh,
) {
    Box(Modifier.background(background, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp)) {
        SingleLineText(label, style = LocalAppTypography.current.labelSm, color = foreground)
    }
}
