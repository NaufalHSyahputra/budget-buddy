package app.financialgps.ui.navigation

import androidx.compose.ui.input.key.Key
import app.financialgps.AppInfo
import app.financialgps.resources.Res
import app.financialgps.resources.ph_wallet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkspacePhaseOneTest {
    @Test
    fun releaseAndWidthBoundaries() {
        assertEquals("2.0.0", AppInfo.VERSION_NAME)
        assertEquals(18, AppInfo.VERSION_CODE)
        val widths = mapOf(
            360f to AppWindowSizeClass.Compact,
            599.99f to AppWindowSizeClass.Compact,
            600f to AppWindowSizeClass.Medium,
            1023.99f to AppWindowSizeClass.Medium,
            1024f to AppWindowSizeClass.Expanded,
            2560f to AppWindowSizeClass.Expanded,
        )
        widths.forEach { (width, expected) -> assertEquals(expected, AppWindowSizeClass.forWidth(width)) }
    }

    @Test
    fun editableFocusKeepsTypingAndArrowKeysWhilePaletteAndEscapeStillWork() {
        val shortcuts = KeyboardShortcutDispatcher().apply { isTextInputFocused = true }
        val editingKeys = listOf(Key.N, Key.F, Key.Slash, Key.R, Key.E, Key.DirectionUp, Key.DirectionDown)
        editingKeys.forEach { assertNull(shortcuts.resolve(it)) }
        assertEquals(KeyboardAction.COMMAND_PALETTE, shortcuts.resolve(Key.K, command = true, modalOpen = true))
        assertEquals(KeyboardAction.ESCAPE, shortcuts.resolve(Key.Escape, modalOpen = true))

        shortcuts.isTextInputFocused = false
        assertEquals(KeyboardAction.NEW_TRANSACTION, shortcuts.resolve(Key.N))
        assertEquals(KeyboardAction.FOCUS_SEARCH, shortcuts.resolve(Key.F))
        assertEquals(KeyboardAction.FOCUS_SEARCH, shortcuts.resolve(Key.Slash))
        assertEquals(KeyboardAction.MAKE_RULE, shortcuts.resolve(Key.R))
        assertEquals(KeyboardAction.EDIT, shortcuts.resolve(Key.E))
        assertEquals(KeyboardAction.PREVIOUS_ROW, shortcuts.resolve(Key.DirectionUp))
        assertEquals(KeyboardAction.NEXT_ROW, shortcuts.resolve(Key.DirectionDown))
        assertNull(shortcuts.resolve(Key.N, modalOpen = true))
        assertNull(shortcuts.resolve(Key.N, command = true))
        assertNull(shortcuts.resolve(Key.One, alt = true))
    }

    @Test
    fun paletteRanksDestinationsActionsAndLocalRecords() {
        val commands = listOf(
            command("Transactions", CommandGroup.DESTINATION, "History ledger"),
            command("New Transfer", CommandGroup.ACTION),
            command("BCA Savings", CommandGroup.WALLET),
            command("Transport", CommandGroup.CATEGORY),
            command("Cloud storage", CommandGroup.RECURRING, "Subscription"),
            command("New Expense", CommandGroup.ACTION),
        )
        assertEquals(commands, filterPaletteCommands(commands, "  "))
        assertEquals("Transactions", filterPaletteCommands(commands, "trnsct").first().title)
        assertEquals("New Transfer", filterPaletteCommands(commands, "new trnsf").first().title)
        assertEquals("BCA Savings", filterPaletteCommands(commands, "BCA sav").first().title)
        assertEquals("Transport", filterPaletteCommands(commands, "transp").first().title)
        assertEquals("Cloud storage", filterPaletteCommands(commands, "subscription cloud").first().title)
        assertEquals("Transactions", filterPaletteCommands(commands, "history").first().title)
        assertEquals("New Expense", filterPaletteCommands(commands, "new expense").first().title)
        assertEquals(emptyList(), filterPaletteCommands(commands, "zzzzz"))
    }

    private fun command(title: String, group: CommandGroup, aliases: String = "") =
        PaletteCommand(title, title, group, Res.drawable.ph_wallet, aliases) {}
}
