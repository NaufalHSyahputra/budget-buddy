package app.financialgps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.data.FinanceStore
import app.financialgps.data.GoldPriceSyncService
import app.financialgps.reminders.ReminderPlatform
import app.financialgps.quickactions.AppLaunchInbox
import app.financialgps.quickactions.ShortcutSyncService
import app.financialgps.quickactions.observe
import app.financialgps.receipts.ReceiptPlatform
import app.financialgps.ui.navigation.MainShell
import app.financialgps.ui.onboarding.OnboardingFlow
import app.financialgps.ui.theme.AppColors
import app.financialgps.ui.theme.BudgetBuddyTheme
import app.financialgps.ui.theme.LocalAppColors

@Composable
internal fun BudgetBuddyApp(
    store: FinanceStore,
    onResolvedThemeChanged: (AppColors) -> Unit,
    reminders: ReminderPlatform = ReminderPlatform.None,
    launchInbox: AppLaunchInbox? = null,
    receiptPlatform: ReceiptPlatform = ReceiptPlatform.None,
    shortcutSync: ShortcutSyncService = ShortcutSyncService.None,
) {
    LaunchedEffect(store, reminders) { reminders.run(store) }
    LaunchedEffect(store, shortcutSync) { shortcutSync.observe(store) }
    val settings by store.settings.collectAsState()
    val walletCount by store.walletCount.collectAsState()
    val showHome = settings.onboardingCompleted && walletCount > 0L
    val goldPrices = remember(store) { GoldPriceSyncService(store) }
    LaunchedEffect(goldPrices, showHome) { if (showHome) goldPrices.run() }
    SideEffect { launchInbox?.setReady(showHome) }
    var draftTheme by remember(store, showHome) { mutableStateOf(settings.themeMode) }

    var draftAccent by remember(store, showHome) { mutableStateOf(settings.accentTheme) }
    BudgetBuddyTheme(if (showHome) settings.themeMode else draftTheme, onResolvedThemeChanged,
        if (showHome) settings.accentTheme else draftAccent) {
        val colors = LocalAppColors.current
        Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                if (showHome) {
                    MainShell(store, settings, reminders, launchInbox, receiptPlatform, goldPrices)
                } else {
                    Box(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
                        OnboardingFlow(store, draftTheme, { draftTheme = it }, draftAccent) { draftAccent = it }
                    }
                }
            }
        }
    }
}

/** Entry point used by the existing iOS host. */
@Composable
internal fun FinancialGpsApp(store: FinanceStore, onResolvedThemeChanged: (AppColors) -> Unit) =
    BudgetBuddyApp(store, onResolvedThemeChanged)
