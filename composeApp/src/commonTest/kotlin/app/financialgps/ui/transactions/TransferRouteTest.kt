package app.financialgps.ui.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TransferRouteTest {
    private val wallets = listOf(42L, 96L, 5L)

    @Test
    fun picksFirstTwoWalletsAndRespectsPrefilledAccounts() {
        assertEquals(TransferRoute(42L, 96L), TransferRoute.withDefaults(wallets))
        assertEquals(TransferRoute(96L, 42L), TransferRoute.withDefaults(wallets, preferredFrom = 96L))
        assertEquals(TransferRoute(96L, 42L), TransferRoute.withDefaults(wallets, preferredFrom = 42L, preferredTo = 42L))
        assertEquals(TransferRoute(5L, 96L), TransferRoute.withDefaults(wallets, preferredFrom = 5L, preferredTo = 96L))
    }

    @Test
    fun selectingTheOppositeWalletSwapsTheRoute() {
        val route = TransferRoute(42L, 96L)
        assertEquals(TransferRoute(96L, 42L), route.swap())
        assertEquals(route.swap(), route.selectFrom(96L))
        assertEquals(route.swap(), route.selectTo(42L))
        assertEquals(TransferRoute(5L, 96L), route.selectFrom(5L))
        assertEquals(TransferRoute(42L, 5L), route.selectTo(5L))
    }

    @Test
    fun requiresTwoDistinctAvailableWalletsToContinue() {
        assertTrue(TransferRoute.withDefaults(wallets).isComplete(wallets))
        assertFalse(TransferRoute.withDefaults(listOf(42L)).isComplete(listOf(42L)))
        assertFalse(TransferRoute.withDefaults(emptyList()).isComplete(emptyList()))
        assertFalse(TransferRoute(42L, 42L).isComplete(wallets))
        assertFalse(TransferRoute(42L, 100L).isComplete(wallets))
    }
}
