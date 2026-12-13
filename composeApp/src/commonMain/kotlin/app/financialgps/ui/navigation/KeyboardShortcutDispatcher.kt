package app.financialgps.ui.navigation

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

internal enum class KeyboardAction {
    NEW_TRANSACTION, FOCUS_SEARCH, MAKE_RULE, EDIT, PREVIOUS_ROW, NEXT_ROW, ESCAPE, COMMAND_PALETTE,
    DELETE_ROW, MOVE_UP, MOVE_DOWN, TOGGLE_ROW, CONFIRM_ROW, VOICE_ENTRY,
}

internal class KeyboardShortcutDispatcher {
    var isTextInputFocused: Boolean = false

    fun resolve(
        key: Key,
        command: Boolean = false,
        alt: Boolean = false,
        shift: Boolean = false,
        modalOpen: Boolean = false,
    ): KeyboardAction? {
        if (shift) return KeyboardAction.VOICE_ENTRY.takeIf { command && !alt && !modalOpen && key == Key.V }
        if (alt) {
            if (command || isTextInputFocused || modalOpen) return null
            return when (key) {
                Key.DirectionUp -> KeyboardAction.MOVE_UP
                Key.DirectionDown -> KeyboardAction.MOVE_DOWN
                else -> null
            }
        }
        if (command) return KeyboardAction.COMMAND_PALETTE.takeIf { key == Key.K }
        if (key == Key.Escape) return KeyboardAction.ESCAPE
        if (isTextInputFocused || modalOpen) return null
        return when (key) {
            Key.N -> KeyboardAction.NEW_TRANSACTION
            Key.F, Key.Slash -> KeyboardAction.FOCUS_SEARCH
            Key.R -> KeyboardAction.MAKE_RULE
            Key.E -> KeyboardAction.EDIT
            Key.DirectionUp -> KeyboardAction.PREVIOUS_ROW
            Key.DirectionDown -> KeyboardAction.NEXT_ROW
            Key.Delete, Key.Backspace -> KeyboardAction.DELETE_ROW
            Key.Spacebar -> KeyboardAction.TOGGLE_ROW
            Key.Enter, Key.NumPadEnter -> KeyboardAction.CONFIRM_ROW
            else -> null
        }
    }

    fun resolve(event: KeyEvent, modalOpen: Boolean): KeyboardAction? =
        if (event.type != KeyEventType.KeyDown) null
        else resolve(event.key, event.isCtrlPressed || event.isMetaPressed,
            event.isAltPressed, event.isShiftPressed, modalOpen)
}

internal val LocalModalShortcutHandler = staticCompositionLocalOf<(KeyEvent) -> Boolean> { { false } }

/** Platform event sources that can receive keys outside the focused Compose hierarchy. */
internal fun interface WorkspaceKeyListener {
    fun register(handler: (Key, command: Boolean, alt: Boolean, shift: Boolean, editable: Boolean) -> Boolean): () -> Unit
}

internal val LocalWorkspaceKeyListener = staticCompositionLocalOf<WorkspaceKeyListener?> { null }
