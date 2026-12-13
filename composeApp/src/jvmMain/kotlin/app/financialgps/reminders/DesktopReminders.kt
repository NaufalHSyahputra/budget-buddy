package app.financialgps.reminders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.financialgps.data.FinanceStore
import app.financialgps.domain.ReminderTrigger
import app.financialgps.quickactions.DesktopLaunchers
import app.financialgps.quickactions.LocalDesktopLaunchers
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
internal actual fun rememberReminderPlatform(): ReminderPlatform {
    val launchers = LocalDesktopLaunchers.current
    return remember(launchers) { if (launchers != null) DesktopReminders(launchers) else ReminderPlatform.None }
}

private class DesktopReminders(private val launchers: DesktopLaunchers) : ReminderPlatform {
    override val permission = MutableStateFlow(PermissionState.AVAILABLE)
    override val destination = launchers.reminderDestination
    override val supportsBriefing get() = java.awt.SystemTray.isSupported()
    override val fallbackBanner = true

    override fun consumeDestination() {
        destination.value = null
    }

    override fun notifyRecurring(trigger: ReminderTrigger) = launchers.notify(trigger)

    override suspend fun run(store: FinanceStore) {
        runReminderTimer(store, supportsBriefing, launchers::notify)
    }
}
