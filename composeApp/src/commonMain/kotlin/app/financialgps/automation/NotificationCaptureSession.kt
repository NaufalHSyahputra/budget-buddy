package app.financialgps.automation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class NotificationListenerState { UNKNOWN, CONNECTED, DISCONNECTED }

internal enum class NotificationEventOutcome { OBSERVED, DRAFT_STAGED, NO_NEW_DRAFT, FAILED }

internal data class NotificationCaptureStatus(
    val listener: NotificationListenerState = NotificationListenerState.UNKNOWN,
    val lastEvent: NotificationEventOutcome? = null,
)

/** Process-local status. The Android listener updates it on the main thread. */
internal class NotificationCaptureSession {
    private val current = MutableStateFlow(NotificationCaptureStatus())
    private var latestEvent: Any? = null
    val status = current.asStateFlow()

    fun connected() {
        latestEvent = null
        current.value = NotificationCaptureStatus(NotificationListenerState.CONNECTED)
    }

    fun disconnected() {
        latestEvent = null
        current.value = NotificationCaptureStatus(NotificationListenerState.DISCONNECTED)
    }

    fun beginEvent(): Any? {
        if (current.value.listener != NotificationListenerState.CONNECTED) return null
        val event = Any()
        latestEvent = event
        current.value = current.value.copy(lastEvent = NotificationEventOutcome.OBSERVED)
        return event
    }

    fun completeEvent(event: Any, outcome: NotificationEventOutcome) {
        if (latestEvent === event) {
            current.value = current.value.copy(lastEvent = outcome)
        }
    }
}
