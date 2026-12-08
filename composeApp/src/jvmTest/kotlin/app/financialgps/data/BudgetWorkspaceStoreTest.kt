package app.financialgps.data

import app.financialgps.domain.*
import kotlinx.datetime.LocalDate
import java.nio.file.Files
import kotlin.test.*

class BudgetWorkspaceStoreTest {
    @Test
    fun savesAndCopiesCurrentLimitsInSQLiteWithoutOverwritingFutureTerms() {
        val directory = Files.createTempDirectory("budgetbuddy-allocations").toFile()
        try {
            val file = directory.resolve("test.db")
            val store = FinanceStore(file.absolutePath)
            val category = store.listCategories(CategoryType.EXPENSE).first { !it.isSystem }
            val january = LocalDate(2026, 1, 1)
            val february = LocalDate(2026, 2, 1)
            val now = LocalDate(2026, 2, 10)
            val march = LocalDate(2026, 3, 1)
            val initial = BudgetTerms(350_000, true)
            val id = store.createBudget(Budget(category.id, BudgetSchedule.Repeated(january, CycleFrequency.MONTHLY), initial))
            store.editBudgetTerms(id, BudgetTerms(550_000), now)
            store.setBudgetLimit(id, 450_000, now)
            assertEquals(450_000L, store.listBudgets().single().budget.termsOn(february).baseLimit)
            val cycle = DateRange(february, LocalDate(2026, 2, 28))
            assertEquals(1, store.copyPreviousBudgetCycle(cycle, now))
            assertEquals(0, store.copyPreviousBudgetCycle(cycle, now))
            val reloaded = FinanceStore(file.absolutePath).listBudgets().single().budget
            assertEquals(initial, reloaded.termsOn(january))
            assertEquals(initial, reloaded.termsOn(now))
            assertEquals(BudgetTerms(550_000), reloaded.termsOn(march))
        } finally {
            directory.deleteRecursively()
        }
    }
}
