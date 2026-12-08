package app.financialgps.ui.navigation

import app.financialgps.domain.Account
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.ui.budgets.percentLabel
import app.financialgps.ui.wallets.walletOrderAfterMove
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant

class ScreenCalculationsTest {
    @Test
    fun comparesBudgetRatiosWithoutRoundingOrOverflow() {
        val max = Long.MAX_VALUE
        assertTrue(compareRatios(max - 1, max, max - 2, max - 1) > 0)
        assertEquals(0, compareRatios(5, 10, max / 2, max - 1))
        assertEquals("58%", percentLabel(58, 100))
        assertEquals("101%", percentLabel(101, 100))
        assertEquals("0%", percentLabel(0, 1))
    }

    @Test
    fun walletDragOnlyReordersSlotsInTheSameSection() {
        val wallets = listOf(
            account(1, AccountGroup.BANK), account(2, AccountGroup.E_WALLET),
            account(3, AccountGroup.CASH), account(4, AccountGroup.CREDIT_CARD),
            account(5, AccountGroup.BANK),
        )
        assertEquals(listOf(3L, 2L, 5L, 4L, 1L), walletOrderAfterMove(wallets, 1, 5))
        assertEquals(listOf(5L, 2L, 1L, 4L, 3L), walletOrderAfterMove(wallets, 5, 1))
        assertFailsWith<IllegalArgumentException> { walletOrderAfterMove(wallets, 5, 4) }
    }

    private fun account(id: Long, group: AccountGroup): Account =
        Account(id, AccountDetails("Wallet $id", group), 0, id, Instant.fromEpochMilliseconds(0))
}
