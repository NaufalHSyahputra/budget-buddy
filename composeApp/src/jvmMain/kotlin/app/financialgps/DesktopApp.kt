package app.financialgps

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.financialgps.data.FinanceStore
import app.financialgps.reminders.rememberReminderPlatform
import app.financialgps.quickactions.AppLaunchInbox
import app.financialgps.quickactions.DesktopLaunchers
import app.financialgps.quickactions.LocalDesktopLaunchers
import app.financialgps.quickactions.rememberReceiptPlatform
import app.financialgps.quickactions.rememberShortcutSyncService
import app.financialgps.receipts.LocalReceiptTextInputFocus
import app.financialgps.receipts.ReceiptTextInputFocus
import app.financialgps.ui.navigation.LocalWorkspaceKeyListener
import app.financialgps.sync.LocalSyncPlatform
import app.financialgps.sync.desktopSyncPlatform
import java.io.File
import javax.imageio.ImageIO

fun main() = application {
    val store = remember {
        val user = File(System.getProperty("user.home"))
        val data = when {
            System.getProperty("os.name").startsWith("Windows") ->
                System.getenv("LOCALAPPDATA")?.let(::File) ?: user
            System.getProperty("os.name").startsWith("Mac") -> user.resolve("Library/Application Support")
            else -> System.getenv("XDG_DATA_HOME")?.let(::File) ?: user.resolve(".local/share")
        }
        // Existing installations use this folder on all desktop platforms.
        FinanceStore(data.resolve("Financial GPS/financial-gps.db").absolutePath)
    }
    val windowIcon = remember {
        val resource = checkNotNull(DesktopLaunchers::class.java.getResource("/budgetbuddy-icon-512x512.png"))
        BitmapPainter(ImageIO.read(resource).toComposeImageBitmap())
    }
    var shortcutTarget by remember { mutableStateOf<DesktopLaunchers?>(null) }
    Window(
        onPreviewKeyEvent = { shortcutTarget?.onWindowKey(it) ?: false },
        onCloseRequest = ::exitApplication,
        title = "BudgetBuddy",
        icon = windowIcon,
        state = rememberWindowState(width = 1200.dp, height = 850.dp),
    ) {
        val inbox = remember { AppLaunchInbox() }
        val focus = remember { ReceiptTextInputFocus() }
        val scope = rememberCoroutineScope()
        val launchers = remember(window) { DesktopLaunchers(window, scope, inbox, focus, ::exitApplication) }
        SideEffect { shortcutTarget = launchers }
        DisposableEffect(launchers) {
            val detach = launchers.attach()
            onDispose {
                detach()
                inbox.clear()
            }
        }
        CompositionLocalProvider(
            LocalDesktopLaunchers provides launchers,
            LocalSyncPlatform provides remember(store, window) { desktopSyncPlatform(store, window) },
            LocalReceiptTextInputFocus provides focus,
            LocalWorkspaceKeyListener provides launchers.workspaceKeyListener,
        ) {
            BudgetBuddyApp(
                store, onResolvedThemeChanged = {}, reminders = rememberReminderPlatform(),
                launchInbox = inbox, receiptPlatform = rememberReceiptPlatform(inbox),
                shortcutSync = rememberShortcutSyncService(),
            )
        }
    }
}
