package app.financialgps

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.window.ComposeViewport
import app.financialgps.data.BROWSER_DATABASE
import app.financialgps.data.FinanceStore
import app.financialgps.data.loadBrowserDatabase
import app.financialgps.reminders.rememberReminderPlatform
import app.financialgps.quickactions.AppDeepLinkRouter
import app.financialgps.quickactions.AppLaunchInbox
import app.financialgps.quickactions.clearLaunchQuery
import app.financialgps.quickactions.launchQuery
import app.financialgps.quickactions.rememberReceiptPlatform
import app.financialgps.quickactions.rememberShortcutSyncService
import app.financialgps.ui.navigation.LocalWorkspaceKeyListener
import app.financialgps.ui.navigation.WorkspaceKeyListener
import kotlin.js.JsAny
import app.financialgps.sync.LocalSyncPlatform
import app.financialgps.sync.browserSyncPlatform

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initializeBrowser(
        ready = {
            runCatching {
                loadBrowserDatabase()
                val store = FinanceStore(BROWSER_DATABASE)
                val inbox = AppLaunchInbox()
                AppDeepLinkRouter.parse(launchQuery())?.let { inbox.route(it, ::clearLaunchQuery) }
                val sync = browserSyncPlatform()
                ComposeViewport {
                    CompositionLocalProvider(LocalWorkspaceKeyListener provides browserWorkspaceKeys, LocalSyncPlatform provides sync) {
                        BudgetBuddyApp(
                            store, onResolvedThemeChanged = {}, reminders = rememberReminderPlatform(), launchInbox = inbox,
                            receiptPlatform = rememberReceiptPlatform(inbox), shortcutSync = rememberShortcutSyncService(),
                        )
                    }
                }
                showStartupMessage("")
            }.onFailure { showStartupMessage(it.message ?: "Could not open the local database.") }
        },
        failed = ::showStartupMessage,
    )
}

@JsFun("(ready, failed) => globalThis.fgps.initialize(ready, failed)")
private external fun initializeBrowser(ready: () -> Unit, failed: (String) -> Unit)

@JsFun("(message) => { const status = document.getElementById('startup'); status.textContent = message; status.hidden = !message; }")
private external fun showStartupMessage(message: String)


private val browserWorkspaceKeys = WorkspaceKeyListener { dispatch ->
    val subscription = registerWorkspaceKeys { label, command, alt, shift, editable ->
        val key = when (label.lowercase()) {
            "k" -> Key.K
            "n" -> Key.N
            "f" -> Key.F
            "/" -> Key.Slash
            "r" -> Key.R
            "e" -> Key.E
            "arrowup" -> Key.DirectionUp
            "arrowdown" -> Key.DirectionDown
            "escape" -> Key.Escape
            "delete" -> Key.Delete
            "backspace" -> Key.Backspace
            " " -> Key.Spacebar
            "enter" -> Key.Enter
            else -> Key.Unknown
        }
        key != Key.Unknown && dispatch(key, command, alt, shift, editable)
    }
    val dispose = { unregisterWorkspaceKeys(subscription) }
    dispose
}

@JsFun("""
(dispatch) => {
    const controller = new AbortController();
    let handledEscape = false;
    const options = { signal: controller.signal, capture: true };
    window.addEventListener("keydown", (event) => {
        if (event.defaultPrevented || event.isComposing) return;
        const command = event.ctrlKey || event.metaKey;
        if (event.repeat && command && event.key.toLowerCase() === "k") return;
        const editing = event.composedPath().some(element =>
            element instanceof HTMLInputElement || element instanceof HTMLTextAreaElement ||
            element instanceof HTMLSelectElement || element.isContentEditable === true
        );
        if (dispatch(event.key, command, event.altKey, event.shiftKey, editing)) {
            handledEscape = event.key === "Escape" || handledEscape;
            event.preventDefault();
            event.stopPropagation();
        }
    }, options);
    window.addEventListener("keyup", (event) => {
        if (event.key === "Escape" && handledEscape) {
            handledEscape = false;
            event.preventDefault();
            event.stopPropagation();
        }
    }, options);
    return controller;
}
""")
private external fun registerWorkspaceKeys(dispatch: (String, Boolean, Boolean, Boolean, Boolean) -> Boolean): JsAny

@JsFun("(controller) => controller.abort()")
private external fun unregisterWorkspaceKeys(controller: JsAny)
