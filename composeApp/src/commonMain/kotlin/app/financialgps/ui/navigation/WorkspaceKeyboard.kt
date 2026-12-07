package app.financialgps.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.financialgps.ui.theme.LocalAppColors

internal class WorkspaceKeyboard {
    var handler: ((KeyboardAction) -> Boolean)? = null
}

internal val LocalWorkspaceKeyboard = staticCompositionLocalOf<WorkspaceKeyboard?> { null }

@Composable
internal fun WorkspaceKeyboardActions(onAction: (KeyboardAction) -> Boolean) {
    val workspace = LocalWorkspaceKeyboard.current ?: return
    val current by rememberUpdatedState(onAction)
    DisposableEffect(workspace) {
        val handler: (KeyboardAction) -> Boolean = { current(it) }
        workspace.handler = handler
        onDispose { if (workspace.handler === handler) workspace.handler = null }
    }
}

internal fun <T : Any> workspaceSelectionId(ids: List<T>, requested: T?, offset: Int = 0): T? {
    if (ids.isEmpty()) return null
    val index = ids.indexOf(requested)
    return ids[if (index < 0) 0 else (index + offset).coerceIn(ids.indices)]
}

@Composable
internal fun <T : Any> workspaceSelection(
    rows: List<T>,
    onEdit: (T) -> Unit,
    onSearch: (() -> Boolean)? = null,
    onClear: (() -> Boolean)? = null,
    onMakeRule: ((T) -> Unit)? = null,
): T? {
    val workspace = LocalWorkspaceKeyboard.current ?: return null
    var selected by remember { mutableStateOf<T?>(null) }
    val currentRows by rememberUpdatedState(rows)
    val edit by rememberUpdatedState(onEdit)
    val search by rememberUpdatedState(onSearch)
    val clear by rememberUpdatedState(onClear)
    val makeRule by rememberUpdatedState(onMakeRule)
    DisposableEffect(workspace) {
        val handler: (KeyboardAction) -> Boolean = { action ->
            val index = currentRows.indexOf(selected)
            when (action) {
                KeyboardAction.NEXT_ROW, KeyboardAction.PREVIOUS_ROW -> {
                    if (currentRows.isEmpty()) false
                    else {
                        val next = if (index < 0) 0 else index + if (action == KeyboardAction.NEXT_ROW) 1 else -1
                        selected = currentRows[next.coerceIn(currentRows.indices)]
                        true
                    }
                }
                KeyboardAction.EDIT -> currentRows.getOrNull(index)?.let { edit(it); true } ?: false
                KeyboardAction.MAKE_RULE -> {
                    val row = currentRows.getOrNull(index)
                    val actionForRow = makeRule
                    if (row == null || actionForRow == null) false else {
                        actionForRow(row)
                        true
                    }
                }
                KeyboardAction.FOCUS_SEARCH -> search?.invoke() ?: false
                KeyboardAction.ESCAPE -> {
                    val hadSelection = selected != null
                    selected = null
                    clear?.invoke() == true || hadSelection
                }
                else -> false
            }
        }
        workspace.handler = handler
        onDispose { if (workspace.handler === handler) workspace.handler = null }
    }
    return selected?.takeIf { it in rows }
}

@Composable
internal fun Modifier.workspaceRow(selected: Boolean, card: Boolean = false): Modifier {
    if (!LocalAppWindowSizeClass.current.isWide) return this
    val colors = LocalAppColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) {
        if (selected) {
            withFrameNanos { }
            bringIntoView.bringIntoView()
        }
    }
    val row = this.bringIntoViewRequester(bringIntoView).hoverable(interaction).semantics { this.selected = selected }
    if (card) {
        val stroke = if (selected) colors.primary else if (hovered) colors.outline else Color.Transparent
        return row.border(1.dp, stroke, RoundedCornerShape(14.dp))
    }
    val fill = when {
        selected -> colors.primaryContainer
        hovered -> colors.surfaceContainerLow
        else -> Color.Transparent
    }
    return row.background(fill)
}
