package app.financialgps.ui.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class EntrySaveFeedbackTest {
    @Test
    fun reportsOnlyACommittedBalanceAndMasksItAtDisplayTime() {
        val feedback = EntrySaveFeedback(minimumRevision = 12, walletId = 42)
        assertNull(feedback.onSnapshot(11, 75_000))
        val saved = assertNotNull(feedback.onSnapshot(12, -25_000))
        assertEquals("Transaction saved · Wallet balance -Rp 25.000", saved.displayMessage(masked = false))
        assertEquals("Transaction saved", saved.displayMessage(masked = true))
        assertEquals("Transaction saved", assertNotNull(feedback.onSnapshot(13, null)).displayMessage(masked = false))
    }
}
