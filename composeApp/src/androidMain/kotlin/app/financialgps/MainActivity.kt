package app.financialgps

import android.content.Intent
import android.content.res.Configuration
import app.financialgps.reminders.ReminderDestination
import app.financialgps.reminders.rememberReminderPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import android.graphics.Color.TRANSPARENT
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.CompositionLocalProvider
import app.financialgps.sync.LocalSyncPlatform
import app.financialgps.sync.rememberAndroidSyncPlatform
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.financialgps.quickactions.AppDeepLinkRouter
import app.financialgps.quickactions.AppLaunchInbox
import app.financialgps.quickactions.readReceiptUri
import app.financialgps.quickactions.rememberReceiptPlatform
import app.financialgps.quickactions.rememberShortcutSyncService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import app.financialgps.data.FinanceStore
import app.financialgps.ui.theme.AppColors
import app.financialgps.ui.theme.resolveAccentColors
import app.financialgps.ui.theme.MochaColors

class MainActivity : ComponentActivity() {
    private val quickLaunch by viewModels<QuickLaunchState>()
    internal val reminderDestination = MutableStateFlow<ReminderDestination?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveReminder(intent)
        receiveLaunch(intent)
    }

    private fun receiveReminder(intent: Intent?) {
        if (intent?.action == "app.financialgps.OPEN_REMINDER") {
            reminderDestination.value = ReminderDestination(
                intent.getLongExtra("account", 0L).takeIf { it > 0L }, intent.getStringExtra("asset"), intent.getStringExtra("recurring"),
            )
        }
    }

    private fun receiveLaunch(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val link = intent.dataString ?: return
            // Launchers can hold explicit intents from widgets and shortcuts pinned before the rename.
            val currentLink = if (link.startsWith("financialgps://", ignoreCase = true)) {
                "budgetbuddy://${link.substringAfter("://")}"
            } else link
            if (currentLink.startsWith("budgetbuddy://pair?data=")) quickLaunch.pairing.trySend(currentLink)
            else AppDeepLinkRouter.parse(currentLink)?.let(quickLaunch.inbox::route)
        } else if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            if (uri == null) {
                quickLaunch.inbox.unavailable()
                return
            }
            val resolver = applicationContext.contentResolver
            val launchState = quickLaunch
            launchState.viewModelScope.launch {
                try {
                    launchState.inbox.receipt(readReceiptUri(resolver, uri))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    launchState.inbox.unavailable()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        receiveReminder(intent)
        if (savedInstanceState == null) receiveLaunch(intent)
        val database = getDatabasePath("financial-gps.db")
        database.parentFile?.mkdirs()
        val settings = FinanceStore(database.absolutePath)
        val systemIsDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val saved = settings.settings.value
        val initialColors = resolveAccentColors(saved.accentTheme, saved.themeMode.isDark(systemIsDark))

        // Match the first app frame to the saved choice before composing any views.
        applyTheme(initialColors)

        val pairing = quickLaunch.pairing.receiveAsFlow()
        setContent {
            CompositionLocalProvider(LocalSyncPlatform provides rememberAndroidSyncPlatform(this, pairing)) {
                BudgetBuddyApp(
                    settings, onResolvedThemeChanged = ::applyTheme, reminders = rememberReminderPlatform(),
                    launchInbox = quickLaunch.inbox, receiptPlatform = rememberReceiptPlatform(quickLaunch.inbox),
                    shortcutSync = rememberShortcutSyncService(),
                )
            }
        }
    }

    private fun applyTheme(colors: AppColors) {
        window.setBackgroundDrawable(colors.surface.toArgb().toDrawable())
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { colors.isDark },
            navigationBarStyle = SystemBarStyle.auto(TRANSPARENT, MochaColors.surface.toArgb()) { colors.isDark },
        )
    }
}

internal class QuickLaunchState : ViewModel() {
    val inbox = AppLaunchInbox()
    val pairing = Channel<String>(Channel.CONFLATED)

    override fun onCleared() {
        inbox.clear()
    }
}
