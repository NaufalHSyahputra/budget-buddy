package app.financialgps

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.financialgps.data.FinanceStore
import app.financialgps.automation.DesktopLinkSession
import app.financialgps.automation.LocalAutomationPlatform
import app.financialgps.automation.attachDesktopUriHandler
import app.financialgps.automation.desktopAutomation
import app.financialgps.automation.registerDesktopUriScheme
import app.financialgps.quickactions.AppDeepLinkRouter
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import androidx.compose.runtime.LaunchedEffect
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
import app.financialgps.ui.components.BudgetBuddySplashScreen
import app.financialgps.ui.components.SPLASH_FADE_MILLIS
import app.financialgps.ui.theme.LatteColors
import app.financialgps.ui.theme.MochaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.financialgps.sync.DesktopSyncSecrets
import java.awt.Color
import java.io.File
import javax.imageio.ImageIO

fun main(args: Array<String>) {
    val database = File(desktopDatabasePath())
    val inbox = AppLaunchInbox()
    val pairing = Channel<String>(Channel.CONFLATED)
    val incomingPairing = pairing.receiveAsFlow()
    fun deliver(link: String) {
        if (link.startsWith("budgetbuddy://pair?data=")) pairing.trySend(link)
        else AppDeepLinkRouter.parse(link)?.let(inbox::route)
    }
    val session = DesktopLinkSession.open(database.parentFile.toPath(), args.firstOrNull(), ::deliver) ?: return
    session.use {
        application(exitProcessOnExit = false) {
            LaunchedEffect(Unit) {
                runCatching { attachDesktopUriHandler(::deliver) }
                withContext(Dispatchers.IO) { runCatching(::registerDesktopUriScheme) }
            }
            DesktopWindow(inbox, incomingPairing)
        }
    }
}

@androidx.compose.runtime.Composable
private fun androidx.compose.ui.window.ApplicationScope.DesktopWindow(
    inbox: AppLaunchInbox, pairing: kotlinx.coroutines.flow.Flow<String>,
) {
    val windowIcon = remember {
        val resource = checkNotNull(DesktopLaunchers::class.java.getResource("/budgetbuddy-icon-512x512.png"))
        BitmapPainter(ImageIO.read(resource).toComposeImageBitmap())
    }
    var shortcutTarget by remember { mutableStateOf<DesktopLaunchers?>(null) }
    var windowPrepared by remember { mutableStateOf(false) }
    Window(
        visible = windowPrepared,
        onPreviewKeyEvent = { shortcutTarget?.onWindowKey(it) ?: false },
        onCloseRequest = ::exitApplication,
        title = "BudgetBuddy",
        icon = windowIcon,
        state = rememberWindowState(width = 1200.dp, height = 850.dp),
    ) {
        val dark = isSystemInDarkTheme()
        SideEffect {
            if (!windowPrepared) {
                val background = if (dark) MochaColors.surface else LatteColors.surface
                window.background = Color(background.toArgb())
                windowPrepared = true
            }
        }
        val startup by produceState<Result<FinanceStore>?>(null) {
            value = withContext(Dispatchers.IO) { runCatching {
                val database = File(desktopDatabasePath())
                FinanceStore(database.absolutePath,
                    automationKeys = DesktopSyncSecrets(database.parentFile.resolve("automation-vault").toPath()),
                    featurePlatform = app.financialgps.domain.FeaturePlatform.DESKTOP)
            } }
        }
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
        Crossfade(startup?.getOrNull(), animationSpec = tween(SPLASH_FADE_MILLIS), label = "Startup") { store ->
            if (store == null) {
                BudgetBuddySplashScreen(dark, openingFailed = startup?.isFailure == true)
            } else {
                CompositionLocalProvider(
                    LocalDesktopLaunchers provides launchers,
                    LocalAutomationPlatform provides remember(store, launchers) { desktopAutomation(store, launchers) },
                    LocalSyncPlatform provides remember(store, window) { desktopSyncPlatform(store, window, pairing) },
                    LocalReceiptTextInputFocus provides focus,
                    LocalWorkspaceKeyListener provides launchers.workspaceKeyListener,
                ) {
                    BudgetBuddyApp(
                        store,
                        onResolvedThemeChanged = { window.background = Color(it.surface.toArgb()) },
                        reminders = rememberReminderPlatform(),
                        launchInbox = inbox,
                        receiptPlatform = rememberReceiptPlatform(inbox),
                        shortcutSync = rememberShortcutSyncService(),
                    )
                }
            }
        }
    }
}

private fun desktopDatabasePath(): String {
    val user = File(System.getProperty("user.home"))
    val data = when {
        System.getProperty("os.name").startsWith("Windows") ->
            System.getenv("LOCALAPPDATA")?.let(::File) ?: user
        System.getProperty("os.name").startsWith("Mac") -> user.resolve("Library/Application Support")
        else -> System.getenv("XDG_DATA_HOME")?.let(::File) ?: user.resolve(".local/share")
    }
    // Preserve the database location used by existing installations.
    return data.resolve("Financial GPS/financial-gps.db").absolutePath
}
