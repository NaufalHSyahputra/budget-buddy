package app.financialgps.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.financialgps.resources.Res
import app.financialgps.resources.ph_x
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.FinanceIcon
import app.financialgps.ui.components.HeaderButton
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import org.jetbrains.compose.resources.DrawableResource

internal enum class CommandGroup(val label: String) {
    DESTINATION("Go to"), ACTION("Quick action"), WALLET("Wallet"), CATEGORY("Category"), RECURRING("Recurring"),
}

internal data class PaletteCommand(
    val key: String,
    val title: String,
    val group: CommandGroup,
    val icon: DrawableResource,
    val aliases: String = "",
    val run: () -> Unit,
)

internal fun filterPaletteCommands(commands: List<PaletteCommand>, query: String): List<PaletteCommand> {
    val terms = query.trim().lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
    if (terms.isEmpty()) return commands
    return commands.mapNotNull { command ->
        val title = command.title.lowercase()
        val search = "$title ${command.aliases.lowercase()} ${command.group.label.lowercase()}"
        var score = 0
        for (term in terms) {
            score += matchScore(title, term) ?: matchScore(search, term)?.plus(36) ?: return@mapNotNull null
        }
        command to score
    }.sortedBy { it.second }.map { it.first }
}

private fun matchScore(text: String, term: String): Int? {
    if (text == term) return 0
    if (text.startsWith(term)) return 4
    val substring = text.indexOf(term)
    if (substring >= 0) return if (text[substring - 1].isLetterOrDigit()) 14 else 8
    var position = 0
    var start = -1
    for (character in term) {
        val index = text.indexOf(character, position)
        if (index < 0) return null
        if (start < 0) start = index
        position = index + 1
    }
    return 24 + (position - start - term.length).coerceAtMost(10)
}

@Composable
internal fun CommandPalette(
    commands: List<PaletteCommand>,
    onDismiss: () -> Unit,
    onExecute: (PaletteCommand) -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var selected by remember(query) { mutableIntStateOf(0) }
    val matches = remember(commands, query) { filterPaletteCommands(commands, query) }
    val current = selected.coerceAtMost(matches.lastIndex)
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(current) {
        if (current >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == current }) list.scrollToItem(current)
    }
    AdaptiveSheetOrDialog(
        true, onDismiss, "Command Palette", centeredWidth = 540.dp, autofocusContent = true, registerModal = false,
        onPreviewKey = { event ->
            if (event.type != KeyEventType.KeyDown) false
            else when (event.key) {
                Key.DirectionUp -> {
                    selected = (current - 1).coerceAtLeast(0)
                    true
                }
                Key.DirectionDown -> {
                    selected = (current + 1).coerceIn(0, matches.lastIndex.coerceAtLeast(0))
                    true
                }
                Key.Enter, Key.NumPadEnter -> {
                    matches.getOrNull(current)?.let(onExecute)
                    true
                }
                Key.Escape -> {
                    onDismiss()
                    true
                }
                else -> false
            }
        },
    ) {
        ScreenHeader("Jump to") { HeaderButton(Res.drawable.ph_x, "Close command palette", onDismiss) }
        WalletTextField(value = query, onChange = { query = it }, label = "Search commands",
            modifier = Modifier.fillMaxWidth().focusRequester(focus), placeholder = "Search pages, wallets, or actions", enabled = true)
        if (matches.isEmpty()) {
            SingleLineText("No matches", Modifier.padding(12.dp), style = typography.bodyMd, color = colors.onSurfaceVariant)
        } else {
            LazyColumn(state = list, modifier = Modifier.fillMaxWidth().heightIn(max = 352.dp).weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(matches, key = { _, item -> item.key }) { index, item ->
                    val active = index == current
                    val foreground = if (active) colors.onPrimaryContainer else colors.onSurface
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (active) colors.primaryContainer else Color.Transparent)
                        .selectable(active, role = Role.Button) { onExecute(item) }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FinanceIcon(item.icon, 18.dp, foreground)
                        Column(Modifier.weight(1f)) {
                            SingleLineText(item.title, style = typography.labelMd, color = foreground)
                            SingleLineText(item.group.label, style = typography.labelSm,
                                color = if (active) foreground else colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
            verticalAlignment = Alignment.CenterVertically) {
            ShortcutKeycap("↑ ↓")
            SingleLineText("Select", Modifier.weight(1f), style = typography.labelSm, color = colors.onSurfaceVariant)
            ShortcutKeycap("Enter")
            SingleLineText("Open", style = typography.labelSm, color = colors.onSurfaceVariant)
        }
    }
}
