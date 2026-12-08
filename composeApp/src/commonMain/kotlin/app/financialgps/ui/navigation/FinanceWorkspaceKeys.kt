package app.financialgps.ui.navigation

import androidx.compose.runtime.Composable

@Composable
internal fun <T : Any> FinanceWorkspaceKeys(
    rows: List<T>, selected: T?, select: (T?) -> Unit,
    onNew: (() -> Unit)? = null, onSearch: (() -> Boolean)? = null,
    onEdit: ((T) -> Unit)? = null, onConfirm: ((T) -> Unit)? = onEdit,
    onEscape: (() -> Boolean)? = null,
) {
    WorkspaceKeyboardActions { action ->
        when (action) {
            KeyboardAction.NEXT_ROW, KeyboardAction.PREVIOUS_ROW -> {
                val offset = if (action == KeyboardAction.NEXT_ROW) 1 else -1
                workspaceSelectionId(rows, selected, offset)?.let { select(it); true } ?: false
            }
            KeyboardAction.FOCUS_SEARCH -> onSearch?.invoke() == true
            KeyboardAction.NEW_TRANSACTION -> onNew?.let { it(); true } ?: false
            KeyboardAction.EDIT -> if (selected in rows && selected != null && onEdit != null) { onEdit(selected); true } else false
            KeyboardAction.CONFIRM_ROW ->
                if (selected in rows && selected != null && onConfirm != null) { onConfirm(selected); true } else false
            KeyboardAction.ESCAPE -> when {
                onEscape?.invoke() == true -> true
                selected != null -> { select(null); true }
                else -> false
            }
            else -> false
        }
    }
}
