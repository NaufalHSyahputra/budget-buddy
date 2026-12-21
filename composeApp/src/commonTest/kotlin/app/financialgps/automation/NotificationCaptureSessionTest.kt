package app.financialgps.automation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NotificationCaptureSessionTest {
    @Test
    fun connectionStartsUnknownAndNewConnectionHasNoObservedEvents() {
        val session = NotificationCaptureSession()
        assertEquals(NotificationListenerState.UNKNOWN, session.status.value.listener)
        assertNull(session.beginEvent())

        session.connected()

        assertEquals(NotificationListenerState.CONNECTED, session.status.value.listener)
        assertNull(session.status.value.lastEvent)
    }

    @Test
    fun reportsObservedEventThenItsStagingOutcome() {
        val session = NotificationCaptureSession()
        session.connected()
        val event = assertNotNull(session.beginEvent())

        assertEquals(NotificationEventOutcome.OBSERVED, session.status.value.lastEvent)
        session.completeEvent(event, NotificationEventOutcome.DRAFT_STAGED)
        assertEquals(NotificationEventOutcome.DRAFT_STAGED, session.status.value.lastEvent)
    }

    @Test
    fun olderCompletionCannotReplaceNewerEventOutcome() {
        val session = NotificationCaptureSession()
        session.connected()
        val earlier = assertNotNull(session.beginEvent())
        val latest = assertNotNull(session.beginEvent())
        session.completeEvent(latest, NotificationEventOutcome.NO_NEW_DRAFT)

        session.completeEvent(earlier, NotificationEventOutcome.FAILED)

        assertEquals(NotificationEventOutcome.NO_NEW_DRAFT, session.status.value.lastEvent)
    }

    @Test
    fun disconnectClearsLastEventAndRejectsCompletionAfterReconnect() {
        val session = NotificationCaptureSession()
        session.connected()
        val event = assertNotNull(session.beginEvent())

        session.disconnected()

        assertEquals(NotificationListenerState.DISCONNECTED, session.status.value.listener)
        assertNull(session.status.value.lastEvent)
        assertNull(session.beginEvent())
        session.connected()
        session.completeEvent(event, NotificationEventOutcome.DRAFT_STAGED)
        assertNull(session.status.value.lastEvent)
    }
}
