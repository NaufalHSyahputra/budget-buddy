package app.financialgps.reminders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.financialgps.data.FinanceStore
import app.financialgps.domain.ReminderTrigger
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
internal actual fun rememberReminderPlatform(): ReminderPlatform = remember { BrowserReminders() }

private class BrowserReminders : ReminderPlatform {
    override val permission = MutableStateFlow(browserPermission().toPermissionState())
    override val destination = MutableStateFlow<ReminderDestination?>(null)
    override val fallbackBanner = true

    override fun requestPermission() {
        requestBrowserPermission { permission.value = it.toPermissionState() }
    }

    override fun consumeDestination() {
        destination.value = null
    }

    override suspend fun run(store: FinanceStore) = runReminderTimer(store, deliver = ::notifyRecurring)

    override fun notifyRecurring(trigger: ReminderTrigger) {
        permission.value = browserPermission().toPermissionState()
        notifyBrowser(trigger.title, trigger.body) {
            destination.value = ReminderDestination(trigger.accountId, trigger.assetId, trigger.recurringId)
        }
    }
}

private fun String.toPermissionState() = when (this) {
    "granted" -> PermissionState.AVAILABLE
    "default" -> PermissionState.PROMPT
    else -> PermissionState.DENIED
}

@JsFun("() => globalThis.fgps.notificationPermission()")
private external fun browserPermission(): String

@JsFun("(result) => globalThis.fgps.requestNotifications(result)")
private external fun requestBrowserPermission(result: (String) -> Unit)

@JsFun("(title, body, clicked) => globalThis.fgps.notify(title, body, clicked)")
private external fun notifyBrowser(title: String, body: String, clicked: () -> Unit)
