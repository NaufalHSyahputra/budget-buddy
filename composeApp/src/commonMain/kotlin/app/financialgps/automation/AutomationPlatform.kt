package app.financialgps.automation

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull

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

internal suspend fun SpeechSession.awaitTerminal(onUpdate: (SpeechEvent) -> Unit): SpeechEvent? = try {
    events.firstOrNull { event ->
        when (event) {
            is SpeechEvent.Final, is SpeechEvent.Failed -> true
            else -> {
                onUpdate(event)
                false
            }
        }
    }
} finally {
    close()
}

internal interface SpeechToTextEngine {
    val label: String
    val available: Boolean get() = true
    val usesSystemService: Boolean
    suspend fun listen(silenceMillis: Long, vocabulary: String): SpeechSession
}

internal class MicrophonePermissionDenied : IllegalStateException("Microphone permission is required")

internal data class InstalledAppInfo(val packageName: String, val label: String, val isSuggestedFinanceApp: Boolean)

internal data class NotificationCaptureControls(
    val hasAccess: () -> Boolean,
    val status: StateFlow<NotificationCaptureStatus>,
    val batteryRestricted: Boolean,
    val installedLaunchableApps: suspend () -> List<InstalledAppInfo>,
    val openAccessSettings: () -> Boolean,
    val openBatterySettings: () -> Unit,
)

internal class AutomationPlatform(
    val systemSpeech: SpeechToTextEngine? = null,
    val whisper: SpeechToTextEngine? = null,
    val localSlm: LocalSlmEngine = NoOpLocalSlmEngine,
    private val notificationControls: () -> NotificationCaptureControls? = { null },
    val importStatement: (() -> Unit)? = null,
    val extractPdf: (suspend (ByteArray) -> String)? = null,
    private val modelControls: () -> ModelPackControls? = { null },
) {
    val notificationCapture get() = notificationControls()
    val models get() = modelControls()
    fun speech(selected: String): SpeechToTextEngine? {
        val system = systemSpeech?.takeIf { it.available }
        val offline = whisper?.takeIf { it.available }
        return if (selected == "WHISPER_LOCAL") offline ?: system else system ?: offline
    }
}

internal data class ModelPackControls(
    val supported: Set<ModelPack>,
    val status: StateFlow<Map<ModelPack, ModelPackStatus>>,
    val download: suspend (ModelPack, (Float?) -> Unit) -> Unit,
    val delete: suspend (ModelPack) -> Unit,
)

internal enum class ModelPackStatus { MISSING, CHECKING, INSTALLED, INVALID }

internal enum class ModelPack(val label: String) { QWEN("Qwen 2.5"), WHISPER("Whisper Base") }

internal val LocalAutomationPlatform = staticCompositionLocalOf { AutomationPlatform() }
