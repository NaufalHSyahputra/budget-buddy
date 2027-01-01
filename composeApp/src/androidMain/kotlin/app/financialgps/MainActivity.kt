package app.financialgps

import android.content.Intent
import app.financialgps.reminders.ReminderDestination
import app.financialgps.reminders.rememberReminderPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import android.graphics.Color.TRANSPARENT
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.core.content.edit
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.financialgps.quickactions.AppDeepLinkRouter
import app.financialgps.quickactions.AppLaunchInbox
import app.financialgps.quickactions.WIDGET_ROUTE_EXTRA
import app.financialgps.quickactions.readReceiptUri
import app.financialgps.quickactions.rememberReceiptPlatform
import app.financialgps.quickactions.rememberShortcutSyncService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import app.financialgps.cards.AndroidCardScanner
import app.financialgps.cards.LocalCardScanner
import app.financialgps.data.FinanceStore
import app.financialgps.domain.FeatureFlag
import app.financialgps.automation.AndroidFinanceStore
import app.financialgps.automation.LocalAutomationPlatform
import app.financialgps.automation.rememberAndroidAutomation
import android.nfc.NfcAdapter
import app.financialgps.ui.components.BudgetBuddySplashScreen
import app.financialgps.ui.components.SPLASH_FADE_MILLIS
import app.financialgps.ui.home.HomeReturnDismissal
import app.financialgps.ui.theme.AppColors
import app.financialgps.ui.theme.MochaColors
import kotlinx.datetime.LocalDate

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
                briefing = intent.getBooleanExtra("briefing", false),
            )
        }
    }

    private fun receiveLaunch(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW || intent?.action == NfcAdapter.ACTION_NDEF_DISCOVERED) {
            val link = intent.dataString ?: return
            // Launchers can hold explicit intents from widgets and shortcuts pinned before the rename.
            val currentLink = if (link.startsWith("financialgps://", ignoreCase = true)) {
                "budgetbuddy://${link.substringAfter("://")}"
            } else link
            if (currentLink.startsWith("budgetbuddy://pair?data=")) quickLaunch.pairing.trySend(currentLink)
            else AppDeepLinkRouter.parse(currentLink)?.let { route ->
                if (intent.getBooleanExtra(WIDGET_ROUTE_EXTRA, false)) quickLaunch.inbox.widgetRoute(route)
                else quickLaunch.inbox.route(route)
            }
        } else if (intent?.action == Intent.ACTION_SEND && (intent.type?.startsWith("image/") == true || intent.type == "application/pdf")) {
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
                    val allowed = withContext(Dispatchers.IO) {
                        val flags = AndroidFinanceStore.open(applicationContext).featureFlags
                        flags.isEnabled(FeatureFlag.OCR) ||
                            (intent.type == "application/pdf" && flags.isEnabled(FeatureFlag.STATEMENT_IMPORT))
                    }
                    if (!allowed) {
                        launchState.inbox.unavailable()
                        return@launch
                    }
                    val bytes = readReceiptUri(resolver, uri)
                    if (intent.type == "application/pdf") launchState.inbox.document("shared.pdf", bytes, shared = true)
                    else launchState.inbox.receipt(bytes, shared = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    launchState.inbox.unavailable()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setOnExitAnimationListener { provider ->
            provider.view.animate()
                .alpha(0f)
                .setDuration(SPLASH_FADE_MILLIS.toLong())
                .withEndAction { provider.remove() }
                .start()
        }
        receiveReminder(intent)
        if (savedInstanceState == null) receiveLaunch(intent)
        val pairing = quickLaunch.pairing.receiveAsFlow()
        setContent {
            val dark = isSystemInDarkTheme()
            val startup by produceState<Result<FinanceStore>?>(null) {
                value = withContext(Dispatchers.IO) {
                    runCatching { AndroidFinanceStore.open(applicationContext) }
                }
            }
            Crossfade(startup?.getOrNull(), animationSpec = tween(SPLASH_FADE_MILLIS), label = "Startup") { store ->
                if (store == null) {
                    BudgetBuddySplashScreen(dark, openingFailed = startup?.isFailure == true)
                } else {
                    CompositionLocalProvider(
                        LocalCardScanner provides remember { AndroidCardScanner(this) },
                        LocalSyncPlatform provides rememberAndroidSyncPlatform(this, pairing),
                        LocalAutomationPlatform provides rememberAndroidAutomation(this),
                    ) {
                        BudgetBuddyApp(
                            store, onResolvedThemeChanged = ::applyTheme, reminders = rememberReminderPlatform(),
                            launchInbox = quickLaunch.inbox, receiptPlatform = rememberReceiptPlatform(quickLaunch.inbox),
                            shortcutSync = rememberShortcutSyncService(),
                            homeReturnDismissal = rememberHomeReturnDismissal(),
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun rememberHomeReturnDismissal(): HomeReturnDismissal? {
        val dismissal by produceState<HomeReturnDismissal?>(null) {
            val (prefs, savedDate) = withContext(Dispatchers.IO) {
                val prefs = getSharedPreferences("home-ui", MODE_PRIVATE)
                val date = prefs.getString("dismissed_return_for", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                prefs to date
            }
            fun dismiss(date: LocalDate) {
                prefs.edit { putString("dismissed_return_for", date.toString()) }
                value = HomeReturnDismissal(date, ::dismiss)
            }
            value = HomeReturnDismissal(savedDate, ::dismiss)
        }
        return dismissal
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
