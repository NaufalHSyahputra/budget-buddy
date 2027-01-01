package app.financialgps.ui.assets

import app.financialgps.ui.navigation.RegisterWorkspaceModal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.financialgps.data.FinanceStore
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.AssetPreferences
import app.financialgps.domain.DEFAULT_GOLD_PRICE_ENDPOINT
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.AssetGroup
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun OptionalFeaturesScreen(
    store: FinanceStore,
    preferences: AssetPreferences,
    highlight: FeatureFlag?,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
    onRequestPermission: () -> Unit,
    showHeader: Boolean = true,
) {
    val manager = store.featureFlags
    val flags by manager.flagsState.collectAsState()
    val platform = app.financialgps.automation.LocalAutomationPlatform.current
    val cardScanner = app.financialgps.cards.LocalCardScanner.current
    val nfcAvailability = remember(cardScanner, flags[FeatureFlag.SMART_CARD_SCAN]) { cardScanner?.availability() }
    val nfcSupported = cardScanner != null && nfcAvailability != app.financialgps.cards.CardScanOutcome.NoHardware
    val capture = if (flags[FeatureFlag.NOTIFICATIONS] == true) platform.notificationCapture else null
    val listener = capture?.status?.collectAsState()?.value?.listener
    val revision by store.revision.collectAsState()
    val hasCaptureSources by androidx.compose.runtime.produceState(false, store, capture, revision) {
        value = capture != null && withContext(storageDispatcher) {
            store.automation.snapshot().let { it.settings.enabled && it.settings.captureNotifications && it.monitoredApps.isNotEmpty() }
        }
    }
    val supportedModels = if (flags[FeatureFlag.QWEN] == true || flags[FeatureFlag.WHISPER] == true) platform.models else null
    val packs = supportedModels?.status?.collectAsState()?.value.orEmpty()
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val scope = rememberCoroutineScope()
    var warning by remember { mutableStateOf<Pair<FeatureFlag, String>?>(null) }
    var info by remember { mutableStateOf<FeatureFlag?>(null) }
    var confirmDefaults by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var endpoint by remember(preferences.baseUrl) { mutableStateOf(preferences.baseUrl) }

    fun change(action: suspend () -> Unit) {
        if (pending) return
        pending = true
        error = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn't save your settings."
            } finally {
                pending = false
            }
        }
    }

    fun preference(confirmAutoSync: Boolean = false, transform: (AssetPreferences) -> AssetPreferences) = change {
        withContext(storageDispatcher) { store.assetRepository.updatePreferences(confirmAutoSync, transform) }
    }


    if (showHeader) ScreenHeader("Manage features", onBack)
    Text("Choose the tools available on this installation. Saved records and existing obligations stay in your ledger.",
        style = typography.bodySm, color = colors.onSurfaceVariant)
    SecondaryAction("Review defaults", { confirmDefaults = true }, enabled = !pending)
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = 0.dp) {
        FeatureFlag.entries.forEach { flag ->
            val supported = manager.supports(flag) && when (flag) {
                FeatureFlag.NOTIFICATIONS -> capture != null || flags[flag] == false
                FeatureFlag.SMART_CARD_SCAN -> nfcSupported
                else -> true
            }
            val setupComplete = when (flag) {
                FeatureFlag.NOTIFICATIONS -> listener == app.financialgps.automation.NotificationListenerState.CONNECTED &&
                    capture?.hasAccess?.invoke() == true && hasCaptureSources
                FeatureFlag.SMART_CARD_SCAN -> nfcAvailability == null
                FeatureFlag.QWEN -> packs[app.financialgps.automation.ModelPack.QWEN] == app.financialgps.automation.ModelPackStatus.INSTALLED
                FeatureFlag.WHISPER -> packs[app.financialgps.automation.ModelPack.WHISPER] == app.financialgps.automation.ModelPackStatus.INSTALLED
                else -> true
            }
            val state = app.financialgps.domain.featureAvailability(flags.getValue(flag), supported, setupComplete)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .background(if (flag == highlight) colors.primaryContainer else colors.surfaceContainer, AppShapes.md)
                    .padding(AppSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).clickable(onClickLabel = "Feature information") { info = flag }
                    .padding(vertical = AppSpacing.sm)) {
                    Text(flag.title, style = typography.labelLg)
                    when (state) {
                        app.financialgps.domain.FeatureAvailability.UNAVAILABLE -> Text("Unavailable on this device", style = typography.bodySm)
                        app.financialgps.domain.FeatureAvailability.SETUP_REQUIRED -> Text("Setup required", style = typography.bodySm)
                        else -> Unit
                    }
                }
                Switch(flags.getValue(flag), onCheckedChange = { enabled ->
                    change {
                        val message = if (enabled) null else withContext(storageDispatcher) { manager.disableWarning(flag) }
                        if (message != null) warning = flag to message
                        else {
                            manager.setEnabled(flag, enabled)
                        }
                    }
                }, enabled = !pending && manager.supports(flag) &&
                    (flag != FeatureFlag.SMART_CARD_SCAN || supported || flags.getValue(flag)), modifier = Modifier.semantics { contentDescription = flag.title },
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.primary))
            }
        }
    }
    info?.let { flag ->
        val setup = when (flag) {
            FeatureFlag.NOTIFICATIONS -> "Android notification access, a connected listener, and source selection are required."
            FeatureFlag.SYNC -> "Set up and resume your Turso database in Cloud Sync."
            FeatureFlag.QWEN, FeatureFlag.WHISPER -> "Requires a supported native runtime and a model pack."
            FeatureFlag.SAFE_TO_SPEND -> "Available Cash works independently. Budget-based mode requires compatible budgets."
            FeatureFlag.SMART_CARD_SCAN -> "Requires Android NFC. Current builds can detect a tag and show its support status."
            else -> null
        }
        AlertDialog(onDismissRequest = { info = null }, title = { Text(flag.title) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                Text(flag.description)
                val supported = manager.supports(flag) && (flag != FeatureFlag.SMART_CARD_SCAN || nfcSupported)
                Text(if (supported) "Supported on this device" else "Unavailable on this device")
                setup?.let { Text(it) }
                Text("Turning this off hides its tools on this device. Saved data stays in your ledger.")
            }
        }, confirmButton = { TextButton({ info = null }) { Text("Done") } })
    }
    if (flags.getValue(FeatureFlag.INVESTMENTS)) {
        FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md) {
            SingleLineText("Investment Settings", style = typography.titleMd)
            AssetSwitch("Auto-sync gold prices", preferences.automaticRefreshEnabled, !pending) { value ->
                preference(confirmAutoSync = true) { it.copy(autoSync = value) }
            }
            if (preferences.refreshRequiresConfirmation)
                Text("Price refresh was paused before the update. Turn it on to resume.", style = typography.bodySm)
            Text("Fetch prices once a day for gold sources you use.", style = typography.bodySm, color = colors.onSurfaceVariant)
            AssetSwitch("Deposit maturity reminders", preferences.maturityReminders, !pending) { value ->
                preference { it.copy(maturityReminders = value) }
                if (value) onRequestPermission()
            }
            FieldLabel("Gold price server")
            WalletTextField(endpoint, { endpoint = it }, "Gold price server", Modifier.fillMaxWidth(),
                DEFAULT_GOLD_PRICE_ENDPOINT, !pending)
            if (endpoint != preferences.baseUrl) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    SecondaryAction("Use default", { endpoint = DEFAULT_GOLD_PRICE_ENDPOINT }, Modifier.weight(1f))
                    SecondaryAction("Save", { preference { it.copy(baseUrl = endpoint) } }, Modifier.weight(1f),
                        enabled = !pending && endpoint.startsWith("https://"))
                }
            }
        }
    }
    error?.let { SetupError(it) }

    if (confirmDefaults) {
        RegisterWorkspaceModal({ if (!pending) confirmDefaults = false })
        AlertDialog(
            onDismissRequest = { if (!pending) confirmDefaults = false },
            title = { Text("Recommended defaults") },
            text = {
                val changes = manager.recommendedDefaults().filter { (flag, value) -> flags[flag] != value }
                val on = changes.filterValues { it }.keys.joinToString { it.title }
                val off = changes.filterValues { !it }.keys.joinToString { it.title }
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    Text("This changes local feature choices. Your sync choice and saved configuration are preserved.")
                    if (on.isNotEmpty()) Text("Turn on $on")
                    if (off.isNotEmpty()) Text("Turn off $off")
                    if (changes.isEmpty()) Text("This installation already uses the recommended choices.")
                }
            },
            confirmButton = {
                TextButton(enabled = !pending, onClick = {
                    change {
                        manager.applyRecommendedDefaults()
                        confirmDefaults = false
                        onNotice("Recommended defaults applied")
                    }
                }) { Text("Apply") }
            },
            dismissButton = { TextButton({ confirmDefaults = false }, enabled = !pending) { Text("Cancel") } },
        )
    }

    warning?.let { (flag, message) ->
        RegisterWorkspaceModal({ if (!pending) warning = null })
        AlertDialog(
            onDismissRequest = { if (!pending) warning = null },
            title = { SingleLineText("Hide ${flag.title}?", style = typography.titleMd) },
            text = { Text(message, style = typography.bodyMd) },
            confirmButton = {
                TextButton(enabled = !pending, onClick = {
                    change {
                        manager.setEnabled(flag, false)
                        warning = null
                        onNotice("${flag.title} hidden")
                    }
                }) { SingleLineText("Hide Feature", style = typography.labelLg) }
            },
            dismissButton = { TextButton(onClick = { warning = null }) { SingleLineText("Cancel", style = typography.labelLg) } },
        )
    }
}

@Composable
internal fun AssetSwitch(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        SingleLineText(title, Modifier.weight(1f), style = LocalAppTypography.current.labelLg)
        Switch(checked, onChange, enabled = enabled, modifier = Modifier.semantics { contentDescription = title },
            colors = SwitchDefaults.colors(checkedTrackColor = LocalAppColors.current.primary))
    }
}


@Composable
internal fun LinkedFeatureRecommendations(
    store: FinanceStore,
    snapshot: app.financialgps.data.FinanceSnapshot,
    settings: app.financialgps.domain.AppSettings,
) {
    if (!snapshot.recommendLinkedFeatures) return
    val manager = store.featureFlags
    val features = remember(snapshot, settings) {
        buildList {
            if (snapshot.budgets.isNotEmpty() || snapshot.addedBudgets.isNotEmpty()) add(FeatureFlag.BUDGETS)
            if (snapshot.recurringSeries.any { it.installment == null }) add(FeatureFlag.RECURRING)
            if (snapshot.debts.isNotEmpty()) add(FeatureFlag.DEBT)
            if (snapshot.templates.isNotEmpty()) add(FeatureFlag.TEMPLATES)
            if (snapshot.categorization.userRules.isNotEmpty()) add(FeatureFlag.AUTO_CATEGORIZE)
            if (snapshot.assetBook.holdings.any { it.group == AssetGroup.SAVINGS }) add(FeatureFlag.SAVINGS)
            if (snapshot.assetBook.holdings.any { it.group == AssetGroup.INVESTMENT }) add(FeatureFlag.INVESTMENTS)
            if (settings.paydayConfigured) add(FeatureFlag.PAYDAY)
        }.filter { manager.supports(it) && !manager.isEnabled(it) }
    }
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(emptySet<FeatureFlag>()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun finish(choices: Set<FeatureFlag>) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                manager.finishLinkedRecommendations(choices)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn't save your choices"
            } finally {
                saving = false
            }
        }
    }

    if (features.isEmpty()) {
        androidx.compose.runtime.LaunchedEffect(store) { manager.finishLinkedRecommendations(emptySet()) }
        return
    }
    AlertDialog(onDismissRequest = { finish(emptySet()) }, title = { Text("Tools for this device") }, text = {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            Text("Your restored data uses these tools. Choose which ones to show on this device.")
            for (flag in features) AssetSwitch(flag.title, flag in enabled, !saving) { checked ->
                enabled = if (checked) enabled + flag else enabled - flag
            }
            error?.let { SetupError(it) }
        }
    }, confirmButton = {
        TextButton({ finish(enabled) }, enabled = !saving && enabled.isNotEmpty()) { Text("Enable selected") }
    }, dismissButton = {
        TextButton({ finish(emptySet()) }, enabled = !saving) { Text("Skip") }
    })
}
