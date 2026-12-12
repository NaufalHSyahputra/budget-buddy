package app.financialgps.ui.automation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
internal fun AutomationSettingsPane(state: AutomationInboxState, engine: AutomationIngestionEngine, openInbox: () -> Unit) {
    val platform = LocalAutomationPlatform.current
    val capture = platform.notificationCapture
    val settings = state.settings
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var reveal by remember { mutableStateOf(false) }
    var disclosure by remember { mutableStateOf(false) }
    var workingPack by remember { mutableStateOf<ModelPack?>(null) }
    var packProgress by remember { mutableStateOf<Float?>(null) }
    val packs = remember(platform.models, workingPack) { platform.models?.status().orEmpty() }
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
        FinanceCard {
            Text("Capture and review", style = LocalAppTypography.current.titleMd)
            AutomationToggle("Enable automation", settings.enabled, !busy) { change { engine.updateSettings { old -> old.copy(enabled = it) } } }
            TextButton(openInbox) { Text("Open Automation Inbox") }
            OutlinedTextField(days, { days = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(),
                label = { Text("Keep drafts for (days)") }, singleLine = true)
            TextButton({ change { engine.updateSettings { it.copy(retentionDays = days.toLong()) } } },
                enabled = !busy && days.toLongOrNull()?.let { it in 1L..3650L } == true && days.toLongOrNull() != settings.retentionDays) {
                Text("Save retention")
            }
        }
        FinanceCard {
            Text("Automatic posting", style = LocalAppTypography.current.titleMd)
            AutomationToggle("Allow trusted automatic posting", settings.trusted, !busy) { change { engine.updateSettings { old -> old.copy(trusted = it) } } }
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(19) }, Modifier.fillMaxWidth(),
                label = { Text("IDR limit per transaction") }, supportingText = { Text("0 means no limit") }, singleLine = true)
            TextButton({ change { engine.updateSettings { it.copy(maxAmount = amount.toLong()) } } },
                enabled = !busy && amount.toLongOrNull() != null && amount.toLongOrNull() != settings.maxAmount) {
                Text("Save limit")
            }
            for ((merchant, trusted) in state.trustedMerchants) {
                AutomationToggle(merchant, trusted, !busy) { change { engine.setMerchantTrust(merchant, it) } }
            }
        }
        FinanceCard {
            Text("Local Automation Key", style = LocalAppTypography.current.titleMd)
            Text("A link with this key can post transactions within your limit. Keep it private.",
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
        if (capture != null) {
            FinanceCard {
                Text("Monitored apps", style = LocalAppTypography.current.titleMd)
                Text(if (capture.hasAccess) "Notification access granted" else "Notification access is off",
                    style = LocalAppTypography.current.bodySm)
                TextButton({ disclosure = true }) { Text("Notification access") }
                if (capture.batteryRestricted) {
                    Text("Battery settings may delay background capture.", style = LocalAppTypography.current.bodySm)
                    TextButton(capture.openBatterySettings) { Text("Open battery settings") }
                }
                val availableApps = capture.installedApps + state.monitoredApps.keys
                if (availableApps.isEmpty()) {
                    Text("No supported financial apps installed.", style = LocalAppTypography.current.bodySm)
                }
                for ((pkg, name) in monitoredFinancialApps.filterKeys { it in availableApps }) {
                    val monitored = pkg in state.monitoredApps
                    AutomationToggle(name, monitored, !busy) { change { engine.setMonitoredApp(pkg, it) } }
                    if (monitored) {
                        val wallets = state.directory.activeWallets.map { it.account.id to it.account.details.name }
                        PickerRow("Default wallet", state.directory.wallet(state.monitoredApps[pkg])?.details?.name,
                            listOf(0L to "Detect automatically") + wallets,
                            { change { engine.setMonitoredApp(pkg, true, it.takeUnless { id -> id == 0L }) } }, !busy)
                    }
                }
            }
        }
        FinanceCard {
            Text("Voice entry", style = LocalAppTypography.current.titleMd)
            val speech = platform.speech(settings.voiceEngine)
            Text(speech?.label ?: "Speech recognition is unavailable on this device.", style = LocalAppTypography.current.bodySm)
            if (platform.models?.supported?.contains(ModelPack.WHISPER) == true) {
                PickerRow("Speech engine", if (settings.voiceEngine == "WHISPER_LOCAL") "Whisper Offline" else "System speech",
                    listOf(0L to "System speech", 1L to "Whisper Offline"),
                    { choice -> change { engine.updateSettings { it.copy(voiceEngine = if (choice == 1L) "WHISPER_LOCAL" else "SYSTEM") } } },
                    !busy)
            }
            OutlinedTextField(silence, { silence = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(),
                label = { Text("Stop after silence (ms)") }, singleLine = true)
            TextButton({ change { engine.updateSettings { it.copy(silenceMillis = silence.toLong()) } } },
                enabled = !busy && silence.toLongOrNull()?.let { it in 1000L..3000L } == true && silence.toLongOrNull() != settings.silenceMillis) {
                Text("Save silence time")
            }
            AutomationToggle("Auto-post one high-confidence voice entry", settings.voiceAutoConfirm, !busy) {
                change { engine.updateSettings { old -> old.copy(voiceAutoConfirm = it) } }
            }
        }
        val models = platform.models
        if (models != null && models.supported.isNotEmpty()) {
            FinanceCard {
                Text("Offline models", style = LocalAppTypography.current.titleMd)
                for (pack in models.supported) {
                    val installed = packs[pack] == true
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SingleLineText(pack.label, Modifier.weight(1f), style = LocalAppTypography.current.bodyMd)
                        TextButton({
                            packOperation(pack) {
                                if (installed) models.delete(pack) else models.download(pack) { packProgress = it }
                            }
                        }, enabled = workingPack == null) { Text(if (installed) "Delete" else "Download on Wi-Fi") }
                    }
                    if (workingPack == pack) {
                        val progress = packProgress
                        if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    if (disclosure && capture != null) {
        AlertDialog(
            onDismissRequest = { disclosure = false }, title = { Text("Allow notification capture?") },
            text = { Text("BudgetBuddy reads transaction alerts only from the financial apps you select. Drafts and raw alert text stay on this device. Confirmed transactions can sync if you enabled your own database.") },
            confirmButton = { TextButton({ disclosure = false; capture.openAccessSettings() }) { Text("Open Android settings") } },
            dismissButton = { TextButton({ disclosure = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AutomationToggle(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = LocalAppTypography.current.bodyMd)
        Switch(checked, change, enabled = enabled)
    }
}
