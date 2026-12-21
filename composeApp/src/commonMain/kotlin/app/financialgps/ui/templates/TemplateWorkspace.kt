package app.financialgps.ui.templates

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import app.financialgps.domain.TransactionTemplate
import app.financialgps.domain.TransactionType
import app.financialgps.domain.categoryDisplayName
import app.financialgps.resources.Res
import app.financialgps.resources.ph_arrows_left_right
import app.financialgps.resources.ph_plus
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.*
import app.financialgps.ui.theme.*
import app.financialgps.ui.transactions.label
import app.financialgps.ui.wallets.walletAccentColor

@Composable
internal fun ColumnScope.TemplateWorkspace(
    data: FinanceScreenData, masked: Boolean, busy: Boolean, onBack: () -> Unit,
    onNew: () -> Unit, onUse: (TransactionTemplate) -> Unit, onEdit: (Long) -> Unit, onOrder: (List<Long>) -> Unit,
) {
    val type = LocalAppTypography.current
    val colors = LocalAppColors.current
    var keyword by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Long?>(null) }
    val focus = LocalFocusManager.current
    val search = remember { FocusRequester() }
    val templates = data.snapshot.templates
    val visible = templates.filter {
        val key = keyword.trim()
        it.details.name.contains(key, true) || data.accounts[it.details.accountId]?.details?.name?.contains(key, true) == true ||
            data.categories[it.details.categoryId]?.name?.categoryDisplayName()?.contains(key, true) == true
    }
    val order = templates.map(TransactionTemplate::id)
    val position = order.indexOf(selected)
    FinanceWorkspaceKeys(visible.map(TransactionTemplate::id), selected, { selected = it },
        onNew = onNew, onSearch = { search.requestFocus() }, onEdit = onEdit, onConfirm = { id ->
            visible.firstOrNull { it.id == id }?.let(onUse)
        }, onEscape = { if (keyword.isEmpty()) false else { keyword = ""; focus.clearFocus(); true } })

    ScreenHeader("Pinned Templates", onBack) {
        if (visible.isNotEmpty()) WorkspaceLink("New Template", onNew, "N", Res.drawable.ph_plus, enabled = !busy)
    }
    WalletTextField(keyword, { keyword = it }, "Search templates", Modifier.fillMaxWidth().focusRequester(search),
        "Search templates", true, trailing = { ShortcutKeycap("F") })
    if (position >= 0 && keyword.isBlank()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WorkspaceLink("Move Earlier", { onOrder(order.moveTo(order[position], order[position - 1])) }, enabled = !busy && position > 0)
        WorkspaceLink("Move Later", { onOrder(order.moveTo(order[position], order[position + 1])) }, enabled = !busy && position < order.lastIndex)
    }
    if (templates.isEmpty()) {
        MascotEmptyState(MascotEmptyContext.TEMPLATES, onAction = onNew, enabled = !busy)
        return
    }
    if (visible.isEmpty()) {
        Text("No matching templates", style = type.bodyMd, color = colors.onSurfaceVariant)
        WorkspaceLink("Clear search", { keyword = ""; search.requestFocus() })
        return
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val columns = if (maxWidth >= 944.dp) 4 else 3
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visible.chunked(columns).forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { template ->
                        val details = template.details
                        val category = data.categories[details.categoryId]
                        val wallet = data.accounts[details.accountId]
                        val destination = data.accounts[details.toAccountId]
                        val route = listOfNotNull(wallet?.details?.name, destination?.details?.name).joinToString(" → ")
                        val preset = PresetColor.fromKey(category?.colorKey ?: "sapphire")
                        FinanceCard(Modifier.weight(1f).workspaceRow(template.id == selected, card = true).clickable { selected = template.id },
                            padding = 10.dp, spacing = 6.dp) {
                            PastelIconBubble(if (details.type == TransactionType.TRANSFER) Res.drawable.ph_arrows_left_right
                                else CategoryIcon.fromKey(category?.iconKey).resource, preset, size = 32.dp)
                            SingleLineText(details.name, style = type.labelLg)
                            SingleLineText(category?.name?.categoryDisplayName() ?: details.type.label(), style = type.labelSm,
                                color = colors.onSurfaceVariant)
                            StatusPill(route, (wallet?.details?.walletAccentColor(colors.isDark) ?: colors.primary).copy(alpha = 0.14f),
                                colors.onSurface)
                            if (details.amount == null) SingleLineText("Variable amount", style = type.labelSm, color = colors.onSurfaceVariant)
                            else PrivacyAmountText(details.amount, masked, Modifier.fillMaxWidth(), style = type.labelLg)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                WorkspaceLink("Use Template", { onUse(template) }, enabled = !busy)
                                WorkspaceLink("Edit", { onEdit(template.id) }, "E".takeIf { selected == template.id }, enabled = !busy)
                            }
                        }
                    }
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
