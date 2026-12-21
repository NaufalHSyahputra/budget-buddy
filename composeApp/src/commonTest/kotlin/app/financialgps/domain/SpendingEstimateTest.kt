package app.financialgps.domain

import app.financialgps.data.FinanceSnapshot
import app.financialgps.data.StoredBudget
import app.financialgps.data.WalletPreferences
import app.financialgps.data.estimateSpending
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SpendingEstimateTest {
    private val today = LocalDate(2026, 12, 22)
    private val zone = TimeZone.UTC
    private val now = today.atStartOfDayIn(zone)
    private val period = DateRange(LocalDate(2026, 12, 1), LocalDate(2026, 12, 31))
    private val expense = Category(10, "Groceries", CategoryType.EXPENSE, "jade", "tag", false, 0)

    @Test
    fun cashCapsAndSignedValuesUseExactDailyAmounts() {
        data class Example(val cash: Long, val commitments: Long, val budget: Long?, val available: Long, val daily: Long)
        val cases = listOf(
            Example(5_000_000, 1_200_000, null, 3_800_000, 380_000),
            Example(3_000_000, 800_000, null, 2_200_000, 220_000),
            Example(5_000_000, 4_200_000, 2_000_000, 800_000, 80_000),
            Example(3_000_000, 800_000, 1_500_000, 2_200_000, 150_000),
            Example(100_000, 400_000, null, -300_000, 0),
            Example(100_000, 0, -50_000, 100_000, 0),
        )
        cases.forEach { row ->
            val method = if (row.budget == null) SafeToSpendMethod.AVAILABLE_CASH else SafeToSpendMethod.BUDGET_BASED
            val estimate = assertIs<SpendingEstimate.Daily>(SafeToSpendCalculator.estimate(today, period, method,
                listOf(row.cash), SpendingCommitments(row.commitments), row.budget))
            assertEquals(row.available, estimate.availableCash)
            assertEquals(row.daily, estimate.amountPerDay)
        }
    }

    @Test
    fun budgetNetIncludesOverspendingInDisjointCategories() {
        val amounts = listOf(800_000L, 150_000L, -150_000L, 800_000L)
        val categories = amounts.indices.map { expense.copy(id = 10L + it, name = "Category $it") }
        val limits = categories.zip(amounts).map { (category, remaining) ->
            StoredBudget(category.id, Budget(category.id, BudgetSchedule.Repeated(period.start, CycleFrequency.MONTHLY),
                BudgetTerms(if (remaining > 0) remaining else 100_000L)), now, now)
        }
        val spent = LedgerEntry(1, TransactionDetails(TransactionType.EXPENSE, 250_000, 1,
            categoryId = categories[2].id, transactionAt = now))
        val snapshot = snapshot(listOf(account(1, 5_000_000))).copy(categories = categories, budgets = limits, ledger = listOf(spent))
        val method = AppSettings(spendingMethod = SafeToSpendMethod.BUDGET_BASED)
        val result = assertIs<SpendingEstimate.Daily>(snapshot.estimateSpending(method, today, zone))
        assertEquals(1_600_000L, result.netBudget)
        assertEquals(160_000L, result.amountPerDay)
        assertIs<SpendingEstimate.Unavailable>(
            snapshot.copy(budgets = limits + limits.first()).estimateSpending(method, today, zone))
    }

    @Test
    fun partialAndFullStatementPaymentsReduceBothCashAndCommitment() {
        val card = account(2, -1_200_000, AccountGroup.CREDIT_CARD, statementDay = 15, dueDay = 25)
        val cash = account(1, 5_000_000)
        fun position(payment: Long): SpendingEstimate.Daily {
            val rows = if (payment == 0L) emptyList() else listOf(LedgerEntry(1,
                TransactionDetails(TransactionType.TRANSFER, payment, 1, 2, transactionAt = now)))
            return assertIs(snapshot(listOf(cash.copy(balance = cash.balance - payment), card.copy(balance = card.balance + payment)))
                .copy(ledger = rows).estimateSpending(AppSettings(), today, zone))
        }
        for ((payment, remaining) in listOf(0L to 1_200_000L, 200_000L to 1_000_000L, 1_200_000L to 0L)) {
            val result = position(payment)
            assertEquals(remaining, result.commitments.amount)
            assertEquals(3_800_000L, result.availableCash)
            assertEquals(380_000L, result.amountPerDay)
        }
    }

    @Test
    fun unknownCardTermsAndFutureIncomeDoNotIncreaseOrDeductInventedCash() {
        val later = today.plusDays(1).atStartOfDayIn(zone)
        val futureIncome = LedgerEntry(2, TransactionDetails(TransactionType.INCOME, 2_000_000, 1,
            categoryId = 12, transactionAt = later))
        val data = snapshot(listOf(account(1, 3_000_000), account(2, -500_000, AccountGroup.CREDIT_CARD)))
            .copy(ledger = listOf(futureIncome), pendingStagingCount = 1)
        val result = assertIs<SpendingEstimate.Daily>(data.estimateSpending(AppSettings(), today, zone))
        assertEquals(1_000_000L, result.eligibleBalance)
        assertEquals(0L, result.commitments.amount)
        assertTrue(result.commitments.warnings.isNotEmpty())
    }

    @Test
    fun knownOverduePausedOccurrenceRemainsDueAndReservedFundingIsExcluded() {
        val reserved = account(2, 200_000, AccountGroup.SAVINGS)
        val overdue = RecurringSeries("late", "Bill", null, TransactionType.EXPENSE, 100_000, 1, expense.id,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 10), LocalDate(2026, 12, 10),
            status = RecurringStatus.PAUSED)
        val funded = overdue.copy(id = "reserved", walletId = 2, status = RecurringStatus.ACTIVE,
            nextNominal = LocalDate(2026, 12, 25), schedule = RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 25))
        val settled = overdue.copy(id = "paid")
        val result = assertIs<SpendingEstimate.Daily>(snapshot(listOf(account(1, 1_000_000), reserved)).copy(
            recurringSeries = listOf(overdue, funded, settled),
            recurringOccurrences = listOf(
                RecurringOccurrence("o", "late", overdue.nextNominal, 100_000, OccurrenceStatus.OVERDUE),
                RecurringOccurrence("p", "paid", overdue.nextNominal, 100_000, OccurrenceStatus.PAID, actual = 100_000),
            ),
        ).estimateSpending(AppSettings(), today, zone))
        assertEquals(100_000L, result.commitments.amount)
        assertEquals(90_000L, result.amountPerDay)
    }

    @Test
    fun installmentLiabilityIsNotAlsoReservedAsRegularCardDebt() {
        val card = account(2, -700_000, AccountGroup.CREDIT_CARD, statementDay = 15, dueDay = 25)
        val series = RecurringSeries("installment", "Purchase", null, TransactionType.EXPENSE, 350_000, 2, expense.id,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 24), LocalDate(2026, 12, 24),
            installment = InstallmentProgress(700_000, 2))
        val snapshot = snapshot(listOf(account(1, 1_000_000), card)).copy(recurringSeries = listOf(series))
        val estimate = assertIs<SpendingEstimate.Daily>(snapshot.estimateSpending(AppSettings(), today, zone))
        assertEquals(350_000L, estimate.commitments.amount)
        assertEquals(65_000L, estimate.amountPerDay)
    }

    @Test
    fun nextCycleAndCanceledSlotsAreOutsideKnownCommitments() {
        fun monthly(id: String, day: LocalDate, amount: Long) = RecurringSeries(id, id, null, TransactionType.EXPENSE,
            amount, 1, expense.id, RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = day.day), day)
        val due = monthly("due", LocalDate(2026, 12, 27), 100_000)
        val next = monthly("next", LocalDate(2027, 1, 1), 200_000)
        val canceled = monthly("canceled", LocalDate(2026, 12, 26), 50_000)
        val paid = monthly("paid", LocalDate(2026, 12, 25), 50_000)
        val data = snapshot(listOf(account(1, 1_000_000))).copy(
            recurringSeries = listOf(due, next, canceled, paid),
            recurringOccurrences = listOf(
                RecurringOccurrence("skip", canceled.id, canceled.nextDue, 50_000, OccurrenceStatus.SKIPPED),
                RecurringOccurrence("settled", paid.id, paid.nextDue, 50_000, OccurrenceStatus.PAID),
            ),
        )
        val result = assertIs<SpendingEstimate.Daily>(data.estimateSpending(AppSettings(), today, zone))
        assertEquals(100_000L, result.commitments.amount)
        assertEquals(90_000L, result.amountPerDay)
    }

    @Test
    fun transferBetweenEligibleWalletsAndLocalVisibilityDoNotAffectTheEstimate() {
        val before = snapshot(listOf(account(1, 1_000_000), account(2, 0, AccountGroup.BANK)))
        val after = before.copy(accounts = listOf(account(1, 750_000), account(2, 250_000, AccountGroup.BANK)),
            ledger = listOf(LedgerEntry(1, TransactionDetails(TransactionType.TRANSFER, 250_000, 1, 2, transactionAt = now))),
            assetBook = before.assetBook.copy(flags = mapOf(FeatureFlag.RECURRING to false, FeatureFlag.PAYDAY to false)))
        val settings = AppSettings(paydayDay = 28, weekendAdjustment = WeekendAdjustment.PREVIOUS_FRIDAY)
        assertEquals(before.estimateSpending(settings, today, zone), after.estimateSpending(settings, today, zone))
        assertIs<SpendingEstimate.Unavailable>(snapshot(listOf(account(3, 10_000, AccountGroup.SAVINGS)))
            .estimateSpending(settings, today, zone))
    }

    @Test
    fun weeklyBillsReserveEachDueSlotAndHonorPaidSkippedAndEditedOccurrences() {
        val start = LocalDate(2026, 12, 12)
        val weekly = RecurringSeries("weekly", "Bill", null, TransactionType.EXPENSE, 100_000, 1, expense.id,
            RecurringSchedule(RecurringCadence.WEEKLY, dayOfWeek = 6), start)
        val data = snapshot(listOf(account(1, 600_000))).copy(recurringSeries = listOf(weekly))
        val initial = assertIs<SpendingEstimate.Daily>(data.estimateSpending(AppSettings(), start, zone))
        assertEquals(300_000L, initial.commitments.amount)
        val rows = listOf(
            RecurringOccurrence("paid", weekly.id, start, 100_000, OccurrenceStatus.PAID),
            RecurringOccurrence("skip", weekly.id, start.plusDays(7), 100_000, OccurrenceStatus.SKIPPED),
            RecurringOccurrence("edited", weekly.id, start.plusDays(14), 45_000, OccurrenceStatus.UPCOMING),
        )
        val adjusted = assertIs<SpendingEstimate.Daily>(data.copy(recurringOccurrences = rows)
            .estimateSpending(AppSettings(), start, zone))
        assertEquals(45_000L, adjusted.commitments.amount)
        assertEquals(27_750L, adjusted.amountPerDay)
    }

    @Test
    fun favoriteAndTotalInclusionDoNotChangeSpendingEligibility() {
        val data = snapshot(listOf(account(1, 1_000).copy(details = account(1, 0).details.copy(isExcluded = true)),
            account(2, 4_000, AccountGroup.SAVINGS),
            account(3, 8_000, AccountGroup.BANK).copy(isArchived = true)))
        val initial = assertIs<SpendingEstimate.Daily>(data.estimateSpending(AppSettings(), today, zone))
        assertEquals(1_000L, initial.eligibleBalance)
        val changed = data.copy(walletPreferences = WalletPreferences(favorites = setOf(2, 3),
            eligibility = mapOf(2L to true, 3L to true)))
        val result = assertIs<SpendingEstimate.Daily>(changed.estimateSpending(AppSettings(), today, zone))
        assertEquals(5_000L, result.eligibleBalance)
    }

    @Test
    fun finalDayAndShortMonthPaydayUseTheSharedCalendar() {
        val final = assertIs<SpendingEstimate.Daily>(SafeToSpendCalculator.estimate(period.endInclusive, period,
            SafeToSpendMethod.AVAILABLE_CASH, listOf(1_001L), SpendingCommitments(0), null))
        assertEquals(1, final.days)
        assertEquals(1_001L, final.amountPerDay)
        val rounded = assertIs<SpendingEstimate.Daily>(SafeToSpendCalculator.estimate(LocalDate(2026, 12, 29), period,
            SafeToSpendMethod.AVAILABLE_CASH, listOf(1_001L), SpendingCommitments(0), null))
        assertEquals(333L, rounded.amountPerDay)
        val rule = PaydayRule(28, WeekendAdjustment.PREVIOUS_FRIDAY)
        assertEquals(DateRange(LocalDate(2026, 2, 27), LocalDate(2026, 3, 26)),
            PaydayCycleEngine.cycleFor(LocalDate(2026, 2, 28), rule))
        assertEquals(LocalDate(2028, 2, 29), PaydayCycleEngine.effectivePayday(LocalDate(2028, 2, 1), PaydayRule(31)))
    }

    private fun snapshot(accounts: List<Account>) =
        FinanceSnapshot(accounts, listOf(expense), emptyList(), emptyList(), emptyList())

    private fun account(id: Long, balance: Long, group: AccountGroup = AccountGroup.CASH,
        statementDay: Int? = null, dueDay: Int? = null) =
        Account(id, AccountDetails("Wallet $id", group, statementDay = statementDay, dueDay = dueDay), balance, id, now)
}
