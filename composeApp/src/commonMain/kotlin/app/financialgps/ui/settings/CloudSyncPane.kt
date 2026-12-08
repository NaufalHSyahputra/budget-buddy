package app.financialgps.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.financialgps.resources.Res
import app.financialgps.resources.ph_eye
import app.financialgps.resources.ph_eye_slash
import app.financialgps.resources.ph_x
import app.financialgps.sync.*
import app.financialgps.sync.qr.QrCode
import app.financialgps.ui.components.*
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import kotlin.math.floor
import kotlin.time.Clock

private enum class CloudSheet { LINK, PAIR, DISCONNECT }

@Composable
internal fun rememberCloudStatus(): Pair<SyncUiState, String> {
    val engine = LocalSyncEngine.current
    val status = engine?.state?.collectAsState()?.value ?: SyncUiState()
    val time by produceState(Clock.System.now().toEpochMilliseconds()) {
        while (true) {
            delay(30_000)
            value = Clock.System.now().toEpochMilliseconds()
        }
    }
    return status to status.label(time)
}

@Composable
internal fun CloudSyncPane() {
    val engine = LocalSyncEngine.current ?: return
    val (state, label) = rememberCloudStatus()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf<CloudSheet?>(null) }
    var pairKey by remember { mutableStateOf<String?>(null) }
    val connected = state.host != null
    val busy = state.status == SyncStatus.SYNCING
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current

    FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
        SingleLineText(label, style = typography.titleMd,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        state.host?.let { SingleLineText(it, style = typography.bodyMd, color = colors.onSurfaceVariant) }
        if (connected) {
            Text(if (state.encrypted) "Sensitive fields are encrypted before upload" else "Sensitive fields use your database’s access controls",
                style = typography.bodySm, color = colors.onSurfaceVariant)
            PrimaryButton("Sync Now", engine::requestSync, Modifier.fillMaxWidth(), enabled = !busy)
        } else {
            Text("Use your own Turso database to sync this ledger across devices. BudgetBuddy works offline.",
                style = typography.bodyMd, color = colors.onSurfaceVariant)
        }
    }
    state.problem?.let { SetupError(it) }

    if (connected) {
        SecondaryAction("Pair Another Device", {
            scope.launch {
                pairKey = engine.pairingKey()
                if (pairKey != null) sheet = CloudSheet.PAIR
            }
        }, Modifier.fillMaxWidth(), enabled = !busy)
        TextButton(onClick = { sheet = CloudSheet.DISCONNECT }, enabled = !busy) {
            SingleLineText("Disconnect Sync", style = typography.labelLg, color = colors.onErrorContainer)
        }
    } else {
        FinanceCard(Modifier.fillMaxWidth()) { SyncConnectionForm(engine, busy) }
        SecondaryAction("Link Existing Sync", { sheet = CloudSheet.LINK }, Modifier.fillMaxWidth(), enabled = !busy)
    }
    when (sheet) {
        CloudSheet.LINK -> CloudLinkSheet(engine, close = { sheet = null })
        CloudSheet.PAIR -> pairKey?.let { key -> PairDeviceSheet(key) { pairKey = null; sheet = null } }
        CloudSheet.DISCONNECT -> AlertDialog(
            onDismissRequest = { sheet = null },
            title = { SingleLineText("Disconnect sync?", style = typography.titleMd) },
            text = { Text("This device will keep its local ledger. Other devices can continue using the Turso database.") },
            confirmButton = {
                TextButton(onClick = { scope.launch { if (engine.disconnect()) sheet = null } }) { Text("Disconnect") }
            },
            dismissButton = { TextButton(onClick = { sheet = null }) { Text("Cancel") } },
        )
        null -> Unit
    }
}

@Composable
private fun SyncConnectionForm(engine: SyncEngine, busy: Boolean) {
    var url by remember { mutableStateOf("") }
    val token = remember { TextFieldState() }
    val passphrase = remember { TextFieldState() }
    var encrypted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val typography = LocalAppTypography.current
    SingleLineText("Connect to Turso", style = typography.titleMd)
    FieldLabel("Turso Database URL")
    WalletTextField(url, { url = it.take(2048) }, "Turso Database URL", Modifier.fillMaxWidth(),
        placeholder = "libsql://your-database.turso.io", enabled = !busy, keyboardType = KeyboardType.Uri)
    SecretField("Auth Token", token, !busy, 8192)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        SingleLineText("End-to-End Encryption", Modifier.weight(1f), style = typography.labelLg)
        Switch(encrypted, { encrypted = it }, enabled = !busy, modifier = Modifier.semantics { contentDescription = "End-to-End Encryption" })
    }
    if (encrypted) SecretField("Sync Passphrase", passphrase, !busy, 512)
    PrimaryButton(if (busy) "Connecting…" else "Test & Connect", {
        scope.launch {
            if (engine.connect(SyncSettingsInput(url, token.text.toString(), encrypted, passphrase.text.toString()))) {
                token.replaceContent("")
                passphrase.replaceContent("")
            }
        }
    }, Modifier.fillMaxWidth(), enabled = !busy && url.isNotBlank() && token.text.isNotBlank() && (!encrypted || passphrase.text.isNotBlank()))
}

@Suppress("DEPRECATION")
@Composable
internal fun CloudLinkSheet(
    engine: SyncEngine, initialKey: String? = null, close: () -> Unit,
) {
    val key = remember(initialKey) { TextFieldState(initialKey.orEmpty()) }
    val passphrase = remember { TextFieldState() }
    var error by remember { mutableStateOf<String?>(null) }
    var scanOptions by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scan = LocalSyncPlatform.current?.scanQr
    val platform = LocalSyncPlatform.current
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val (state, _) = rememberCloudStatus()
    val busy = state.status == SyncStatus.SYNCING
    val bundle = remember(key.text) { runCatching { PairingBundle.decode(key.text.toString()) }.getOrNull() }
    LaunchedEffect(key.text) { error = null }
    LaunchedEffect(closing) {
        if (closing) {
            delay(AppMotion.surfaceExitMillis.toLong())
            close()
        }
    }
    fun dismiss() {
        focus.clearFocus(force = true)
        closing = true
    }
    fun handleScan(useCamera: Boolean) {
        scanOptions = false
        scan?.invoke(useCamera) { value ->
            if (value == null) error = "No connection QR code found"
            else key.replaceContent(value.take(16_384))
        }
    }
    AdaptiveSheetOrDialog(!closing, { if (!busy) dismiss() }, "Link Existing Sync") {
        ScreenHeader("Link Existing Sync") { HeaderButton(Res.drawable.ph_x, "Close") { if (!busy) dismiss() } }
        Column(Modifier.weight(1f, fill = false).heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("On your first device, open Cloud Sync and choose Pair Another Device.")
            SecretField("Connection Key", key, !busy, 16_384, reveal = false)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryAction("Paste Connection Key", {
                    scope.launch {
                        val text = try {
                            platform?.paste?.invoke() ?: clipboard.getText()?.text
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            null
                        }
                        if (text.isNullOrBlank()) error = "Paste the key into the field above"
                        else key.replaceContent(text.take(16_384))
                    }
                }, enabled = !busy)
                if (scan != null) SecondaryAction("Scan QR Code", { scanOptions = !scanOptions }, enabled = !busy)
            }
            if (scanOptions) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryAction("Camera", { handleScan(true) })
                SecondaryAction("Choose Image", { handleScan(false) })
            }
            if (bundle != null) {
                SingleLineText(tursoEndpoint(bundle.url).removePrefix("https://").substringBefore('/'),
                    style = LocalAppTypography.current.labelLg)
                if (bundle.e2ee) SecretField("Sync Passphrase", passphrase, !busy, 512)
            } else if (key.text.isNotBlank()) Text("This connection key is invalid", style = LocalAppTypography.current.bodySm)
            (error ?: state.problem)?.let { SetupError(it) }
        }
        PrimaryButton(if (busy) "Connecting…" else "Link Device", {
            val valid = bundle ?: return@PrimaryButton
            scope.launch {
                if (engine.connect(SyncSettingsInput(valid.url, valid.token, valid.e2ee, passphrase.text.toString(), valid.salt, paired = true))) {
                    dismiss()
                }
            }
        }, Modifier.fillMaxWidth(), enabled = !busy && !closing && bundle != null && (!bundle.e2ee || passphrase.text.isNotBlank()))
    }
}

@Suppress("DEPRECATION")
@Composable
private fun PairDeviceSheet(key: String, close: () -> Unit) {
    val qr = remember(key) { runCatching { QrCode.encodeText(key, QrCode.Ecc.LOW) }.getOrNull() }
    val clipboard = LocalClipboardManager.current
    val platform = LocalSyncPlatform.current
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf<String?>(null) }
    AdaptiveSheetOrDialog(true, close, "Pair Another Device") {
        ScreenHeader("Pair Another Device") { HeaderButton(Res.drawable.ph_x, "Close", close) }
        Text("This key grants access to your Turso database. Share it only with a device you trust.")
        if (qr != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(280.dp).background(Color.White).semantics {
                contentDescription = "Connection QR code"
                role = Role.Image
            }) {
                val module = floor(size.minDimension / (qr.size + 8)).coerceAtLeast(1f)
                val offset = floor((size.minDimension - module * qr.size) / 2)
                for (y in 0 until qr.size) for (x in 0 until qr.size) {
                    if (qr[x, y]) drawRect(Color.Black, Offset(offset + x * module, offset + y * module), Size(module, module))
                }
            }
        } else Text("This key is too long for a QR code. Copy the connection key instead.")
        PrimaryButton("Copy Connection Key", {
            scope.launch {
                try {
                    if (platform?.copy != null) platform.copy.invoke(key) else clipboard.setText(AnnotatedString(key))
                    feedback = "Connection key copied"
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    feedback = "Could not copy the connection key"
                }
            }
        }, Modifier.fillMaxWidth())
        feedback?.let { SingleLineText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = LocalAppTypography.current.labelMd) }
    }
}

@Composable
private fun SecretField(label: String, value: TextFieldState, enabled: Boolean, limit: Int, reveal: Boolean = true) {
    var visible by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label)
        OutlinedSecureTextField(value, Modifier.fillMaxWidth().semantics { contentDescription = label },
            enabled = enabled, shape = AppShapes.md, inputTransformation = InputTransformation.maxLength(limit),
            textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            trailingIcon = if (reveal) ({
                IconButton(onClick = { visible = !visible }, enabled = enabled) {
                    Icon(painterResource(if (visible) Res.drawable.ph_eye_slash else Res.drawable.ph_eye),
                        if (visible) "Hide $label" else "Show $label")
                }
            }) else null)
    }
}

private fun TextFieldState.replaceContent(value: String) = edit { replace(0, length, value) }
