package app.financialgps.ui.home

import app.financialgps.ui.components.PastelIconBubble
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.financialgps.domain.DashboardWidget
import app.financialgps.domain.DashboardWidgetConfig
import app.financialgps.resources.Res
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.AppBottomSheet
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.navigation.LocalAppWindowSizeClass
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun CustomizeHomeSheet(
    visible: Boolean,
    configs: List<DashboardWidgetConfig>,
    showSavingsRate: Boolean,
    enabled: Boolean,
    error: String?,
    onClose: () -> Unit,
    onShowSavingsRate: (Boolean) -> Unit,
    onToggle: (DashboardWidget, Boolean) -> Unit,
    onUp: (DashboardWidget) -> Unit,
    onDown: (DashboardWidget) -> Unit,
    onReset: () -> Unit,
) = AppBottomSheet(visible, onClose, paneLabel = "Customize Home", bottomPadding = AppSpacing.md, inWindow = true) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val closeFocus = remember { FocusRequester() }
    if (visible) LaunchedEffect(Unit) { closeFocus.requestFocus() }
    ScreenHeader("Customize Home") {
        Box(Modifier.focusRequester(closeFocus)) {
            HeaderButton(Res.drawable.ph_x, "Close customization", onClose)
        }
    }
    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
        val rateLabel = "Show Cycle Savings Rate (%)"
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SingleLineText(rateLabel, Modifier.weight(1f), style = typography.labelLg)
            DashboardSwitch(rateLabel, showSavingsRate, enabled, onShowSavingsRate)
        }
        HorizontalDivider(color = colors.outline)
        if (LocalAppWindowSizeClass.current.isWide) {
            androidx.compose.material3.Text(
                "Wallets, upcoming items, and budgets have fixed panels on wide screens. Their switches apply to the compact layout.",
                Modifier.padding(vertical = AppSpacing.sm),
                style = typography.bodySm, color = colors.onSurfaceVariant,
            )
        }
        configs.forEachIndexed { index, config ->
            val widget = config.widget
            key(widget) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row {
                        ReorderButton("Move ${widget.title} up", -90f, enabled && index > 0) { onUp(widget) }
                        ReorderButton("Move ${widget.title} down", 90f, enabled && index < configs.lastIndex) { onDown(widget) }
                    }
                    PastelIconBubble(widget.icon, widget.iconColor)
                    Column(Modifier.weight(1f)) {
                        SingleLineText(widget.title, style = typography.labelMd)
                        SingleLineText(widget.subtitle, style = typography.labelSm, color = colors.onSurfaceVariant)
                    }
                    DashboardSwitch(widget.title, config.isEnabled, enabled) { onToggle(widget, it) }
                }
                HorizontalDivider(color = colors.outlineVariant)
            }
        }
        error?.let { SetupError(it) }
    }
    TextButton(onReset, Modifier.fillMaxWidth().heightIn(min = 44.dp), enabled = enabled) {
        SingleLineText("Reset to Default", style = typography.labelLg, color = colors.primary)
    }
}

@Composable
private fun DashboardSwitch(label: String, checked: Boolean, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Switch(
        checked, onToggle, Modifier.semantics { contentDescription = label }, enabled = enabled,
        colors = SwitchDefaults.colors(checkedTrackColor = LocalAppColors.current.primary),
    )
}

@Composable
private fun ReorderButton(label: String, angle: Float, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(44.dp), enabled = enabled) {
        Icon(painterResource(Res.drawable.ph_caret_right), label, Modifier.size(16.dp).rotate(angle))
    }
}
