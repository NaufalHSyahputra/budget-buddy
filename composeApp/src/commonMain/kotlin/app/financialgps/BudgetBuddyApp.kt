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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import app.financialgps.data.storageDispatcher
import app.financialgps.sync.*
import app.financialgps.ui.settings.CloudLinkSheet
import kotlinx.coroutines.withContext
import kotlin.time.Clock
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
import app.financialgps.ui.home.HomeReturnDismissal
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
    homeReturnDismissal: HomeReturnDismissal? = null,
) {
    LaunchedEffect(store, reminders) { reminders.run(store) }
    LaunchedEffect(store, shortcutSync) { shortcutSync.observe(store) }
    val settings by store.settings.collectAsState()
    val showHome = settings.onboardingCompleted
    val platform = LocalSyncPlatform.current
    val http = remember(platform) { platform?.http?.invoke() }
    DisposableEffect(http) { onDispose { http?.close() } }
    val sync = remember(store, platform, http) {
        if (platform == null || http == null) null else SyncEngine(store, SyncConfigStore(platform.secrets), platform.crypto,
            { url, token -> TursoHranaClient(http, url, token) })
    }
    var linkOpen by remember { mutableStateOf(false) }
    var pairingKey by remember { mutableStateOf<String?>(null) }
    val syncState = sync?.state?.collectAsState()?.value
    val activeWallets by store.walletCount.collectAsState()
    LaunchedEffect(sync, platform) { if (sync != null && platform != null) sync.run(platform.foreground) }
    LaunchedEffect(platform) {
        platform?.incomingPairing?.collect {
            pairingKey = it
            linkOpen = true
        }
    }
    LaunchedEffect(syncState?.status, activeWallets, showHome) {
        if (!showHome && syncState?.status == SyncStatus.SYNCED && activeWallets > 0L) {
            withContext(storageDispatcher) { store.completeLinkedOnboarding() }
        }
    }
    val goldPrices = remember(store) { GoldPriceSyncService(store) }
    LaunchedEffect(goldPrices, showHome) { if (showHome) goldPrices.run() }
    SideEffect { launchInbox?.setReady(showHome) }
    var draftTheme by remember(store, showHome) { mutableStateOf(settings.themeMode) }

    var draftAccent by remember(store, showHome) { mutableStateOf(settings.accentTheme) }
    BudgetBuddyTheme(if (showHome) settings.themeMode else draftTheme, onResolvedThemeChanged,
        if (showHome) settings.accentTheme else draftAccent) {
        val colors = LocalAppColors.current
        CompositionLocalProvider(LocalSyncEngine provides sync) {
            Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                    if (showHome) {
                        MainShell(store, settings, reminders, launchInbox, receiptPlatform, goldPrices, homeReturnDismissal)
                    } else {
                        Box(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
                            OnboardingFlow(store, draftTheme, { draftTheme = it }, draftAccent, { draftAccent = it },
                                onLinkSync = sync?.let { { linkOpen = true } },
                                syncMessage = syncState?.takeIf { it.host != null }?.let {
                                    it.problem ?: if (it.status == SyncStatus.SYNCED && activeWallets == 0L)
                                        "Sync is connected. Add your first wallet to continue"
                                    else it.label(Clock.System.now().toEpochMilliseconds())
                                },
                            )
                        }
                    }
                }
            }
            if (linkOpen && sync != null) CloudLinkSheet(sync, pairingKey, close = {
                pairingKey = null
                linkOpen = false
            })
        }
    }
}

/** Entry point used by the existing iOS host. */
@Composable
internal fun FinancialGpsApp(store: FinanceStore, onResolvedThemeChanged: (AppColors) -> Unit) =
    BudgetBuddyApp(store, onResolvedThemeChanged)
