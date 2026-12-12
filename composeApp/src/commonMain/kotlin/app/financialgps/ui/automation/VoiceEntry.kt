package app.financialgps.ui.automation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import app.financialgps.automation.*
import app.financialgps.data.AutomationInboxState
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.FinanceBadge
import app.financialgps.ui.components.PrimaryButton
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.CancellationException

@Composable
internal fun VoiceInputOverlay(state: AutomationInboxState, close: () -> Unit, onTranscript: (String) -> Unit, processingTranscript: String? = null) {
    val platform = LocalAutomationPlatform.current
    val engine = platform.speech(state.settings.voiceEngine)
    var session by remember { mutableStateOf<SpeechSession?>(null) }
    var started by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    var finishing by remember { mutableStateOf(false) }
    val stop = {
        if (session != null && !finishing) {
            finishing = true
            session?.stop()
        }
    }
    LaunchedEffect(engine, started) {
        if (engine == null || !started) return@LaunchedEffect
        val vocabulary = buildList {
            addAll(state.directory.activeWallets.map { it.account.details.name })
            addAll(state.directory.categories.map { it.name })
            addAll(state.directory.pockets.map { it.details.name })
            add("QRIS, BI-FAST, admin, talangan, nabung")
        }.joinToString(", ").take(500)
        try {
            val recording = engine.listen(state.settings.silenceMillis, vocabulary)
            session = recording
            try {
                recording.events.collect { event ->
                    when (event) {
                        is SpeechEvent.Level -> level = event.amplitude.coerceIn(0f, 1f)
                        is SpeechEvent.Partial -> partial = event.text
                        is SpeechEvent.Failed -> {
                            error = event.reason
                            started = false
                        }
                        is SpeechEvent.Final -> {
                            val text = event.text.trim()
                            if (text.isBlank()) {
                                error = "No speech detected. Try again."
                                started = false
                            } else {
                                partial = text
                                started = false
                                onTranscript(text)
                            }
                        }
                    }
                }
            } finally {
                recording.close()
                session = null
                finishing = false
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "Couldn’t start speech recognition."
            started = false
        }
    }
    AdaptiveSheetOrDialog(true, { if (processingTranscript == null) close() }, "Voice Entry", onPreviewKey = {
        if (it.type == KeyEventType.KeyDown && it.key in setOf(Key.Spacebar, Key.Enter) && session != null) {
            stop()
            true
        } else false
    }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (engine != null) FinanceBadge(engine.label)
            if (engine == null) Text("Speech recognition is unavailable on this device.")
            if (!started && engine?.usesSystemService == true) {
                Text("Your device or browser may use an online speech service.", style = LocalAppTypography.current.bodySm)
            }
            if (started) {
                val ink = MaterialTheme.colorScheme.primary
                Canvas(Modifier.width(96.dp).height(36.dp)) {
                    for (index in 0 until 7) {
                        val intensity = if (index % 2 == 0) 0.55f else 0.95f
                        val height = size.height * (0.14f + 0.86f * level * intensity)
                        drawRoundRect(ink, Offset(index * size.width / 7f, (size.height - height) / 2f),
                            Size(size.width / 15f, height), CornerRadius(3.dp.toPx()))
                    }
                }
                Text(if (finishing) "Understanding transaction…" else partial.ifBlank { "Listening…" })
            }
            Text("Try “Transfer 500 ribu dari BCA ke GoPay admin seribu”", style = LocalAppTypography.current.bodySm)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (processingTranscript != null) {
                Text(processingTranscript, style = LocalAppTypography.current.bodyMd)
                Text("Understanding transaction…", style = LocalAppTypography.current.bodySm)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (!started && engine != null && processingTranscript == null) PrimaryButton("Start listening", { error = null; partial = ""; started = true })
            if (session != null) PrimaryButton("Done", stop, enabled = !finishing)
        }
    }
}

@Composable
internal fun SmartPasteSheet(close: () -> Unit, submit: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AdaptiveSheetOrDialog(true, close, "Smart paste", autofocusContent = true) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(text, { text = it.take(1000) }, Modifier.fillMaxWidth(),
                label = { Text("Receipt or transaction alert") }, minLines = 3, maxLines = 6)
            PrimaryButton("Create draft", { submit(text) }, enabled = text.isNotBlank())
        }
    }
}
