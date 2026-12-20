package app.financialgps.ui.transactions

import app.financialgps.data.FinanceSnapshot
import app.financialgps.domain.*
import app.financialgps.ui.navigation.FinanceScreenData
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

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
    fun stalePrefilledAccountsLeaveTheAffectedSideUnselected() {
        assertEquals(TransferRoute(null, 96L), TransferRoute.withDefaults(wallets, preferredFrom = 100L, preferredTo = 96L))
        assertEquals(TransferRoute(42L, null), TransferRoute.withDefaults(wallets, preferredFrom = 42L, preferredTo = 100L))
    }

    @Test
    fun recentEntryDefaultsIgnoreArchivedWalletsAndSystemOrDeletedCategories() {
        val at = Instant.parse("2026-12-01T12:00:00Z")
        val active = Account(42L, AccountDetails("Active", AccountGroup.BANK), 10_000, 0, at)
        val archived = Account(96L, AccountDetails("Archived", AccountGroup.BANK), 10_000, 0, at, isArchived = true)
        val food = Category(1L, "Food", CategoryType.EXPENSE, "peach", "fork-knife", false, 0)
        val correction = food.copy(id = 2L, type = CategoryType.SYSTEM, isSystem = true)
        fun expense(id: Long, wallet: Long, category: Long) = LedgerEntry(id,
            TransactionDetails(TransactionType.EXPENSE, 100, wallet, categoryId = category, transactionAt = at))
        val valid = expense(1, active.id, food.id)
        val snapshot = FinanceSnapshot(listOf(active, archived), listOf(food, correction),
            listOf(valid, expense(2, archived.id, food.id), expense(3, active.id, 999), expense(4, active.id, correction.id)),
            emptyList(), emptyList())
        val data = FinanceScreenData(snapshot, AppSettings(), LocalDate(2026, 12, 1), TimeZone.UTC)

        assertEquals(valid, data.recentEntry())
        assertEquals(food.id, data.recentEntry(TransactionType.EXPENSE, wallet = active.id)?.details?.categoryId)
        assertNull(data.recentEntry(TransactionType.INCOME, wallet = active.id))
        assertNull(data.recentEntry(wallet = archived.id))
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
