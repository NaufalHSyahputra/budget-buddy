package app.financialgps.ui.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import app.financialgps.data.FinanceStore
import app.financialgps.data.SQLitePortabilityService
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.PaydayRule
import app.financialgps.domain.AccentTheme
import app.financialgps.domain.ThemePreference
import app.financialgps.ui.files.BackupSelection
import app.financialgps.ui.files.UnsupportedBackupFile
import app.financialgps.ui.files.rememberBackupPicker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

private enum class SetupStep { WELCOME, WALLET, PAYDAY }
private enum class SetupWork { PICKING, RESTORING, SAVING }

@Composable
@OptIn(ExperimentalComposeUiApi::class)
internal fun OnboardingFlow(
    store: FinanceStore, theme: ThemePreference, onThemeChange: (ThemePreference) -> Unit,
    accent: AccentTheme, onAccentChange: (AccentTheme) -> Unit,
    onLinkSync: (() -> Unit)? = null, syncMessage: String? = null,
) {
    var step by remember { mutableStateOf(SetupStep.WELCOME) }
    var work by remember { mutableStateOf<SetupWork?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val initialSettings = remember(store) { store.settings.value }
    val configurePayday = remember(store) { store.featureFlags.isEnabled(app.financialgps.domain.FeatureFlag.PAYDAY) }
    var payday by remember { mutableStateOf(25) }
    val existing = remember(store) { store.listAccounts().map { it.details } }
    val existingNames = existing.map { it.name }
    var selected by remember { mutableStateOf(initialSetupWallets(existing)) }
    val scope = rememberCoroutineScope()
    val portability = remember(store) { SQLitePortabilityService(store) }

    fun goTo(target: SetupStep) {
        error = null
        step = target
    }

    fun back() {
        when (step) {
            SetupStep.WELCOME -> Unit
            SetupStep.WALLET -> goTo(SetupStep.WELCOME)
            SetupStep.PAYDAY -> goTo(SetupStep.WALLET)
        }
    }

    BackHandler(enabled = step != SetupStep.WELCOME || work != null) {
        if (work == null) back()
    }

    fun finishSetup() {
        if (work != null) return
        if (selected.isEmpty()) return
        val wallets = selected.map(SetupWallet::openingWallet)
        val preferences = initialSettings.copy(themeMode = theme, paydayDay = if (configurePayday) payday else 1,
            paydayConfigured = configurePayday, accentTheme = accent)
        work = SetupWork.SAVING
        error = null
        scope.launch {
            try {
                withContext(storageDispatcher) { store.completeOnboarding(preferences, wallets) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn't save your setup. Check your wallets and try again."
            } finally {
                work = null
            }
        }
    }

    val pickBackup = rememberBackupPicker { selection ->
        if (work != SetupWork.PICKING) return@rememberBackupPicker
        when (selection) {
            BackupSelection.Cancelled -> work = null
            BackupSelection.Unavailable -> {
                work = null
                error = "Couldn't open the file picker. Try again."
            }
            is BackupSelection.File -> {
                work = SetupWork.RESTORING
                scope.launch {
                    try {
                        withContext(storageDispatcher) { selection.restoreInto(portability, markOnboardingCompleted = true) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: UnsupportedBackupFile) {
                        error = "Choose a BudgetBuddy backup ending in .db or .sqlite."
                    } catch (_: Exception) {
                        error = "Couldn't restore this backup. Choose a valid BudgetBuddy backup that contains at least one wallet."
                    } finally {
                        work = null
                    }
                }
            }
        }
    }

    when (step) {
        SetupStep.WELCOME -> WelcomeScreen(
            theme, onThemeChange, accent, onAccentChange,
            busy = work != null,
            restoring = work == SetupWork.RESTORING,
            error = error,
            onStartFresh = { goTo(SetupStep.WALLET) },
            onLinkSync = onLinkSync, syncMessage = syncMessage,
            onRestore = {
                if (work == null) {
                    error = null
                    work = SetupWork.PICKING
                    pickBackup()
                }
            },
        )
        SetupStep.WALLET -> WalletSetupScreen(
            selected, existingNames, error,
            onToggle = { wallet ->
                val match = selected.firstOrNull { it.shortcut && it.details.name == wallet.details.name }
                selected = if (match == null) selected + wallet else selected - match
                error = null
            },
            onRemove = { selected = selected - it; error = null },
            onBalanceChange = { wallet, raw ->
                val input = startingBalanceInput(raw)
                if (input != null) {
                    selected = selected.map { if (it == wallet) it.copy(balance = input) else it }
                    error = null
                } else {
                    error = "Enter a starting balance in whole Rupiah."
                }
            },
            onAdd = { name ->
                val wallet = customSetupWallet(name, existing + selected.map { it.details })
                if (wallet != null) selected = selected + wallet
                error = if (wallet == null) "Choose a different wallet name." else null
                wallet != null
            },
            onBack = ::back,
            onContinue = { if (configurePayday) goTo(SetupStep.PAYDAY) else finishSetup() },
        )
        SetupStep.PAYDAY -> PaydaySetupScreen(
            PaydayRule(payday, initialSettings.weekendAdjustment),
            today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
            onDayChange = { payday = it },
            onBack = ::back,
            onFinish = ::finishSetup,
            saving = work == SetupWork.SAVING,
            error = error,
        )
    }
}
