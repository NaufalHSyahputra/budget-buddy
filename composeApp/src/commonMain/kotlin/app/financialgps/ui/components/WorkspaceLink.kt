package app.financialgps.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.financialgps.ui.navigation.ShortcutKeycap
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import org.jetbrains.compose.resources.DrawableResource

@Composable
internal fun WorkspaceLink(
    label: String,
    onClick: () -> Unit,
    shortcut: String? = null,
    icon: DrawableResource? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tint = if (enabled) colors.primary else colors.onSurfaceVariant
    Row(
        modifier.heightIn(min = 44.dp).clip(AppShapes.sm)
            .background(if (hovered && enabled) colors.surfaceContainerLow else Color.Transparent)
            .hoverable(interaction, enabled).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { FinanceIcon(it, 14.dp, tint) }
        Text(label, Modifier.weight(1f, fill = false), style = LocalAppTypography.current.labelMd,
            color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis)
        shortcut?.let { ShortcutKeycap(it) }
    }
}
