package app.financialgps.ui.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EntrySaveFeedbackTest {
    @Test
    fun conciseFeedbackWaitsForTheCommittedRevision() {
        val feedback = EntrySaveFeedback(minimumRevision = 12)
        assertNull(feedback.onSnapshot(11))
        assertEquals("Transaction saved", feedback.onSnapshot(12))
        assertEquals("Transaction saved", feedback.onSnapshot(13))
    }
}
