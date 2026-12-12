package app.financialgps.automation

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow

internal sealed interface SpeechEvent {
    data class Partial(val text: String) : SpeechEvent
    data class Level(val amplitude: Float) : SpeechEvent
    data class Final(val text: String) : SpeechEvent
    data class Failed(val reason: String) : SpeechEvent
}

internal interface SpeechSession {
    val events: Flow<SpeechEvent>
    fun stop()
    fun close()
}

internal interface SpeechToTextEngine {
    val label: String
    val available: Boolean get() = true
    val usesSystemService: Boolean
    suspend fun listen(silenceMillis: Long, vocabulary: String): SpeechSession
}

internal data class InstalledAppInfo(val packageName: String, val label: String, val isSuggestedFinanceApp: Boolean)

internal data class NotificationCaptureControls(
    val hasAccess: Boolean,
    val batteryRestricted: Boolean,
    val installedLaunchableApps: List<InstalledAppInfo>,
    val openAccessSettings: () -> Unit,
    val openBatterySettings: () -> Unit,
)

internal class AutomationPlatform(
    val systemSpeech: SpeechToTextEngine? = null,
    val whisper: SpeechToTextEngine? = null,
    val localSlm: LocalSlmEngine = NoOpLocalSlmEngine,
    val notificationCapture: NotificationCaptureControls? = null,
    val importStatement: (() -> Unit)? = null,
    val extractPdf: (suspend (ByteArray) -> String)? = null,
    val models: ModelPackControls? = null,
) {
    fun speech(selected: String) =
        if (selected == "WHISPER_LOCAL") whisper?.takeIf { it.available } ?: systemSpeech
        else systemSpeech ?: whisper?.takeIf { it.available }
}

internal data class ModelPackControls(
    val supported: Set<ModelPack>,
    val status: () -> Map<ModelPack, Boolean>,
    val download: suspend (ModelPack, (Float?) -> Unit) -> Unit,
    val delete: suspend (ModelPack) -> Unit,
)

internal enum class ModelPack(val label: String) { QWEN("Qwen 2.5"), WHISPER("Whisper Base") }

internal val LocalAutomationPlatform = staticCompositionLocalOf { AutomationPlatform() }
