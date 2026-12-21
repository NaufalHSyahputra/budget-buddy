package app.financialgps.ui.automation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import app.financialgps.domain.FeatureFlag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.financialgps.automation.*
import app.financialgps.data.AutomationIngestionEngine
import app.financialgps.data.AutomationInboxState
import app.financialgps.data.monitoredFinancialApps
import app.financialgps.data.storageDispatcher
import app.financialgps.ui.components.*
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AutomationSettingsPane(state: AutomationInboxState, engine: AutomationIngestionEngine,
    openInbox: () -> Unit, openAssistant: () -> Unit, features: Map<FeatureFlag, Boolean>,
) {
    val platform = LocalAutomationPlatform.current
    fun enabled(flag: FeatureFlag) = features[flag] == true
    val capture = platform.notificationCapture
    val captureEnabled = enabled(FeatureFlag.NOTIFICATIONS)
    val captureStatus = capture?.status?.collectAsState()?.value
    val hasAccess = remember(capture, captureStatus?.listener) { capture?.hasAccess?.invoke() == true }
    val settings = state.settings
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var reveal by remember { mutableStateOf(false) }
    var disclosure by remember { mutableStateOf(false) }
    var addApp by remember { mutableStateOf(false) }
    val installedApps by produceState(emptyList<InstalledAppInfo>(), capture, addApp) {
        if (addApp && capture != null) value = capture.installedLaunchableApps()
    }
    val uriEnabled = enabled(FeatureFlag.URI_AUTOMATION)
    LaunchedEffect(engine, uriEnabled) { if (uriEnabled) withContext(storageDispatcher) { engine.loadKey() } }
    var advanced by remember { mutableStateOf(false) }
    var workingPack by remember { mutableStateOf<ModelPack?>(null) }
    var packProgress by remember { mutableStateOf<Float?>(null) }
    val qwenEnabled = enabled(FeatureFlag.QWEN)
    val whisperEnabled = enabled(FeatureFlag.WHISPER)
    val voiceEnabled = enabled(FeatureFlag.VOICE)
    val assistantEnabled = enabled(FeatureFlag.ASSISTANT)
    val models = if (qwenEnabled || whisperEnabled) platform.models else null
    val packs = models?.status?.collectAsState()?.value.orEmpty()
    var amount by remember(settings.maxAmount) { mutableStateOf(settings.maxAmount.toString()) }
    var days by remember(settings.retentionDays) { mutableStateOf(settings.retentionDays.toString()) }
    var silence by remember(settings.silenceMillis) { mutableStateOf(settings.silenceMillis.toString()) }

    fun change(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                withContext(storageDispatcher) { operation() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Couldn’t save automation settings."
            } finally {
                busy = false
            }
        }
    }

    fun packOperation(pack: ModelPack, operation: suspend () -> Unit) {
        if (workingPack != null) return
        workingPack = pack
        packProgress = null
        message = null
        scope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = error.message ?: "Couldn’t update the offline model."
            } finally {
                workingPack = null
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (assistantEnabled || voiceEnabled || qwenEnabled || whisperEnabled) FinanceCard {
            Text("AI assistant & voice", style = LocalAppTypography.current.titleMd)
            if (assistantEnabled) Button(openAssistant, modifier = Modifier.fillMaxWidth()) { Text("Open financial assistant") }
            if (qwenEnabled && models != null && ModelPack.QWEN in models.supported) {
                PackRow(
                    "On-device AI", "Download AI pack (1.1 GB)", ModelPack.QWEN,
                    packs[ModelPack.QWEN], workingPack, packProgress,
                    onRemove = { packOperation(ModelPack.QWEN) { models.delete(ModelPack.QWEN) } },
                ) { packOperation(ModelPack.QWEN) {
                    models.download(ModelPack.QWEN) { packProgress = it }
                } }
            }
            if (whisperEnabled && models != null && ModelPack.WHISPER in models.supported) {
                PickerRow("Speech engine", if (settings.voiceEngine == "WHISPER_LOCAL") "Offline Whisper" else "Automatic (system)",
                    listOf(0L to "Automatic (system)", 1L to "Offline Whisper"),
                    { choice -> change { engine.updateSettings { it.copy(voiceEngine = if (choice == 1L) "WHISPER_LOCAL" else "SYSTEM") } } },
                    !busy)
                PackRow("Offline speech", "Download speech pack", ModelPack.WHISPER, packs[ModelPack.WHISPER], workingPack, packProgress,
                    onRemove = { packOperation(ModelPack.WHISPER) { models.delete(ModelPack.WHISPER) } }) {
                    packOperation(ModelPack.WHISPER) {
                        models.download(ModelPack.WHISPER) { packProgress = it }
                    }
                }
            }
            if (voiceEnabled && platform.speech(settings.voiceEngine) == null) {
                Text("Voice entry is unavailable on this device", style = LocalAppTypography.current.bodySm)
            }
        }
        FinanceCard {
            Text(if (capture != null) "Payment notifications" else "Draft review", style = LocalAppTypography.current.titleMd)
            if (capture != null && captureStatus != null) {
                NotificationCaptureDiagnostics(
                    captureStatus, hasAccess, captureEnabled, settings.enabled && settings.captureNotifications,
                    state.monitoredApps.size,
                )
            }
            if (capture != null && captureEnabled) {
                Text("Capture from apps you select. Review drafts before they enter your ledger.",
                    style = LocalAppTypography.current.bodySm)
                AutomationToggle("Capture payment drafts", settings.captureNotifications, !busy) { enabled ->
                    change { engine.updateSettings { it.copy(captureNotifications = enabled) } }
                }
                if (!hasAccess) TextButton({ disclosure = true }) { Text("Grant notification access") }
                if (capture.batteryRestricted) TextButton(capture.openBatterySettings) { Text("Check battery restrictions") }
            }
            TextButton(openInbox) { Text("Draft Inbox · ${state.drafts.size} pending") }
            if (capture != null && captureEnabled) {
                Text("Monitored apps", style = LocalAppTypography.current.titleMd)
                val installed = installedApps.associateBy(InstalledAppInfo::packageName)
                for ((packageName, app) in state.monitoredApps) {
                    val name = app.name.ifBlank { installed[packageName]?.label ?: monitoredFinancialApps[packageName] ?: packageName }
                    AutomationToggle(name, true, !busy) { change { engine.setMonitoredApp(packageName, false) } }
                    val wallets = state.directory.activeWallets.map { it.account.id to it.account.details.name }
                    PickerRow("Suggested wallet", state.directory.wallet(app.walletId)?.details?.name,
                        listOf(0L to "Detect automatically") + wallets, { wallet ->
                            change { engine.setMonitoredApp(packageName, true, wallet.takeUnless { it == 0L }) }
                        }, !busy)
                }
                TextButton({ addApp = true }, enabled = !busy) { Text("+ Add app") }
            }
        }
        FinanceCard {
            TextButton({ advanced = !advanced }, modifier = Modifier.fillMaxWidth()) {
                Text(if (advanced) "Hide advanced settings" else "Advanced settings")
            }
            if (advanced) {
                AutomationToggle("Enable automation sources", settings.enabled, !busy) { enabled ->
                    change { engine.updateSettings { it.copy(enabled = enabled) } }
                }
                Text("Trusted automation links", style = LocalAppTypography.current.titleMd)
                AutomationToggle("Auto-save trusted links", settings.trusted, !busy) { enabled ->
                    change { engine.updateSettings { it.copy(trusted = enabled) } }
                }
                OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(19) }, Modifier.fillMaxWidth(),
                    label = { Text("IDR limit per transaction") }, supportingText = { Text("0 means no limit") }, singleLine = true)
                TextButton({ change { engine.updateSettings { it.copy(maxAmount = amount.toLong()) } } },
                    enabled = !busy && amount.toLongOrNull() != null && amount.toLongOrNull() != settings.maxAmount) {
                    Text("Save limit")
                }
                for ((merchant, trusted) in state.trustedMerchants) {
                    AutomationToggle(merchant, trusted, !busy) { change { engine.setMerchantTrust(merchant, it) } }
                }
                if (voiceEnabled) AutomationToggle("Auto-save one high-confidence voice entry", settings.voiceAutoConfirm, !busy) { enabled ->
                    change { engine.updateSettings { it.copy(voiceAutoConfirm = enabled) } }
                }

                if (uriEnabled) {
                    Text("External automation shortcuts", style = LocalAppTypography.current.titleMd)
                    Text("Use the local key with MacroDroid, Tasker, or Apple Shortcuts. Keep it private.",
                        style = LocalAppTypography.current.bodySm)
                    val key = settings.localKey
                    if (key != null) Text(if (reveal) key else "••••••••••••••••", style = LocalAppTypography.current.labelLg)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (key != null) {
                            TextButton({ reveal = !reveal }) { Text(if (reveal) "Hide" else "Reveal") }
                            TextButton({ clipboard.setText(AnnotatedString(key)) }) { Text("Copy") }
                        }
                        TextButton({ change { engine.key(regenerate = true) } }, enabled = !busy) {
                            Text(if (key == null) "Generate key" else "Regenerate")
                        }
                    }
                }
                Text("Retention & voice timing", style = LocalAppTypography.current.titleMd)
                OutlinedTextField(days, { days = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(),
                    label = { Text("Keep drafts for (days)") }, singleLine = true)
                TextButton({ change { engine.updateSettings { it.copy(retentionDays = days.toLong()) } } },
                    enabled = !busy && days.toLongOrNull()?.let { it in 1L..3650L } == true && days.toLongOrNull() != settings.retentionDays) {
                    Text("Save retention")
                }
                OutlinedTextField(silence, { silence = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(),
                    label = { Text("Stop after silence (ms)") }, singleLine = true)
                TextButton({ change { engine.updateSettings { it.copy(silenceMillis = silence.toLong()) } } },
                    enabled = !busy && silence.toLongOrNull()?.let { it in 1000L..3000L } == true && silence.toLongOrNull() != settings.silenceMillis) {
                    Text("Save silence time")
                }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    if (addApp && capture != null) {
        MonitoredAppPicker(installedApps.filterNot { it.packageName in state.monitoredApps }, { addApp = false }) { app ->
            addApp = false
            change { engine.setMonitoredApp(app.packageName, true, appName = app.label) }
        }
    }
    if (disclosure && capture != null) {
        AlertDialog(
            onDismissRequest = { disclosure = false }, title = { Text("Allow notification capture?") },
            text = { Text("BudgetBuddy reads payment alerts from apps you select. Review drafts here before saving. Confirmed transactions can sync if you configured a database.") },
            confirmButton = { TextButton({ disclosure = false; capture.openAccessSettings() }) { Text("Open Android settings") } },
            dismissButton = { TextButton({ disclosure = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NotificationCaptureDiagnostics(
    status: NotificationCaptureStatus,
    hasAccess: Boolean,
    featureEnabled: Boolean,
    captureEnabled: Boolean,
    appCount: Int,
) {
    val style = LocalAppTypography.current.bodySm
    Text(if (hasAccess) "Notification access granted" else "Notification access not granted", style = style)
    Text(when {
        !hasAccess -> "Listener unavailable without access"
        status.listener == NotificationListenerState.CONNECTED -> "Listener connected"
        status.listener == NotificationListenerState.DISCONNECTED -> "Listener disconnected"
        else -> "Listener connection unknown"
    }, style = style)
    Text(when (appCount) {
        0 -> "No apps selected"
        1 -> "1 app selected"
        else -> "$appCount apps selected"
    }, style = style)
    Text(when {
        !featureEnabled -> "Notification automation is off in Features"
        !captureEnabled -> "Capture is off"
        !hasAccess -> "Capture unavailable without notification access"
        appCount == 0 -> "Select a payment app to capture"
        status.listener != NotificationListenerState.CONNECTED -> "Waiting for a listener connection"
        else -> when (status.lastEvent) {
            null -> "No eligible event observed in this connection"
            NotificationEventOutcome.OBSERVED -> "Last event: observed, checking for a draft"
            NotificationEventOutcome.DRAFT_STAGED -> "Last event: draft staged for review"
            NotificationEventOutcome.NO_NEW_DRAFT -> "Last event: ignored or no new draft"
            NotificationEventOutcome.FAILED -> "Last event: capture failed"
        }
    }, style = style)
    Text("Event status covers individual notifications and resets on listener reconnect or app restart", style = style)
}

@Composable
private fun AutomationToggle(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = LocalAppTypography.current.bodyMd)
        Switch(checked, change, enabled = enabled)
    }
}

@Composable
private fun PackRow(
    label: String,
    downloadLabel: String,
    pack: ModelPack,
    status: ModelPackStatus?,
    working: ModelPack?,
    progress: Float?,
    onRemove: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        when (status) {
            ModelPackStatus.CHECKING -> Text("Checking $label", style = LocalAppTypography.current.bodyMd)
            ModelPackStatus.INSTALLED, ModelPackStatus.INVALID -> {
                val summary = if (status == ModelPackStatus.INSTALLED) "$label installed" else "$label needs repair"
                Text(summary, Modifier.weight(1f), style = LocalAppTypography.current.bodyMd)
                TextButton(onRemove, enabled = working == null) { Text("Remove") }
                if (status == ModelPackStatus.INVALID) TextButton(onDownload, enabled = working == null) { Text("Repair") }
            }
            else -> TextButton(onDownload, enabled = working == null) { Text(downloadLabel) }
        }
    }
    if (working == pack) {
        if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun MonitoredAppPicker(apps: List<InstalledAppInfo>, onClose: () -> Unit, onPick: (InstalledAppInfo) -> Unit) {
    var query by remember { mutableStateOf("") }
    var financeOnly by remember { mutableStateOf(true) }
    val visible = apps.filter {
        (!financeOnly || it.isSuggestedFinanceApp) &&
            (it.label.contains(query.trim(), ignoreCase = true) || it.packageName.contains(query.trim(), ignoreCase = true))
    }
    AdaptiveSheetOrDialog(true, onClose, "Add monitored app", fillDialogHeight = true) {
        ScreenHeader("Add monitored app", back = onClose)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search apps") })
        SegmentedPillRow(listOf(true, false), financeOnly, { financeOnly = it },
            { if (it) "Finance & e-wallets" else "All installed apps" }, groupLabel = "App types")
        LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            if (visible.isEmpty()) item { Text("No matching apps", Modifier.padding(12.dp)) }
            items(visible, key = InstalledAppInfo::packageName) { app ->
                TextButton({ onPick(app) }, Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        SingleLineText(app.label, style = LocalAppTypography.current.bodyMd)
                        SingleLineText(app.packageName, style = LocalAppTypography.current.bodySm)
                    }
                }
            }
        }
    }
}
