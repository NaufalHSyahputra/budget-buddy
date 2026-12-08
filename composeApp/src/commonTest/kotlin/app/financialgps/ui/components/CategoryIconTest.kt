package app.financialgps.ui.components

import app.financialgps.domain.CategoryType
import kotlin.test.Test
import kotlin.test.assertEquals

class CategoryIconTest {
    @Test
    fun exposes55DistinctKeysAndResourcesAcrossEightGroups() {
        assertEquals(55, CategoryIcon.entries.size)
        assertEquals(55, CategoryIcon.entries.map(CategoryIcon::key).toSet().size)
        assertEquals(55, CategoryIcon.entries.map(CategoryIcon::resource).toSet().size)
        assertEquals(
            listOf(9, 6, 6, 5, 6, 7, 9, 7),
            CategoryIcon.groupedFor(CategoryType.EXPENSE).map { it.second.size },
        )
        CategoryIcon.entries.forEach { assertEquals(it, CategoryIcon.fromKey(it.key)) }
    }

    @Test
    fun onlyIncomeMovesItsGroupToTheTop() {
        val expense = CategoryIcon.groupedFor(CategoryType.EXPENSE).map { it.first }
        val income = CategoryIcon.groupedFor(CategoryType.INCOME).map { it.first }
        assertEquals(CategoryIconGroup.FOOD_AND_DRINKS, expense[0])
        assertEquals(CategoryIconGroup.TRANSPORT, expense[1])
        assertEquals(CategoryIconGroup.INCOME, income[0])
        assertEquals(expense.dropLast(1), income.drop(1))
    }

    @Test
    fun resolvesLegacyKeysAndFallsBackToForkAndKnife() {
        assertEquals(CategoryIcon.FIRST_AID_KIT, CategoryIcon.fromKey("first-aid"))
        assertEquals(CategoryIcon.AIRPLANE_TILT, CategoryIcon.fromKey("airplane"))
        assertEquals(CategoryIcon.MOPED, CategoryIcon.fromKey("scooter"))
        assertEquals(CategoryIcon.STETHOSCOPE, CategoryIcon.fromKey("heartbeat"))
        assertEquals(CategoryIcon.FILM_STRIP, CategoryIcon.fromKey("film-strip"))
        assertEquals(CategoryIcon.COINS, CategoryIcon.fromKey("wallet"))
        assertEquals(CategoryIcon.FORK_KNIFE, CategoryIcon.fromKey("unknown-category-icon"))
        assertEquals(CategoryIcon.FORK_KNIFE, CategoryIcon.fromKey(null))
    }
}
