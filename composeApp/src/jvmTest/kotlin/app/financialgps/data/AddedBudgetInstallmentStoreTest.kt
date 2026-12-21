package app.financialgps.data

import app.financialgps.domain.*
import app.financialgps.ui.navigation.FinanceScreenData
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant

class AddedBudgetInstallmentStoreTest {
    private val now = Instant.parse("2026-12-09T03:00:00Z")
    private val date = LocalDate(2026, 12, 9)
    private val clock = object : Clock { override fun now() = this@AddedBudgetInstallmentStoreTest.now }

    @Test
    fun rulesAndManualLinksKeepAddedBudgetsAndCategorySpendSeparate() = fixture { store, cash, _, food ->
        val categoryBudget = Budget(food, BudgetSchedule.Repeated(date, CycleFrequency.PAYDAY, paydayRule = PaydayRule(9)), BudgetTerms(400_000))
        store.createBudget(categoryBudget)
        assertFails { store.createBudget(categoryBudget) }
        val vacation = store.saveAddedBudget(AddedBudgetDraft("Bandung", 500_000, date, date.plusDays(3)))
        val other = store.saveAddedBudget(AddedBudgetDraft("Weekend", 200_000, date, date.plusDays(3), false))
        assertEquals(2, store.snapshot().addedBudgets.size)
        assertTrue(store.snapshot().addedBudgets.all { it.categoryId == null })

        val rule = store.categorization.saveRule(CategoryRuleDraft("trip", food, conditions = RuleConditionGroup(MatchMode.ALL,
            listOf(RuleCondition.TextCondition(TextTarget.NOTE, TextOperator.CONTAINS, "trip"))),
            actions = listOf(RuleAction.AssignToBudget(vacation))))
        val linked = store.recordTransaction(expense(cash, food, 75_000, "Train trip"), TimeZone.UTC).single()
        val included = store.recordTransaction(expense(cash, food, 25_000).copy(addedBudgetId = other), TimeZone.UTC).single()
        val ordinary = store.recordTransaction(expense(cash, food, 10_000), TimeZone.UTC).single()
        fun categorySpent() = BudgetEngine.calculate(categoryBudget, date, TimeZone.UTC, store.snapshot().ledger).spentAmount
        assertEquals(vacation, store.listTransactions().single { it.id == linked }.details.addedBudgetId)
        assertEquals(35_000L, categorySpent())
        val settings = AppSettings(paydayDay = 9, spendingMethod = SafeToSpendMethod.BUDGET_BASED)
        fun dailyAllowance() = (store.snapshot().estimateSpending(settings, date, TimeZone.UTC) as? SpendingEstimate.Daily)?.amountPerDay
        assertEquals(11_774L, dailyAllowance())
        assertEquals(75_000L, store.snapshot().let { snapshot ->
            snapshot.addedBudgets.single { it.id == vacation }.entries(snapshot.ledger, TimeZone.UTC).sumOf { it.details.amount }
        })
        val before = store.listAccounts().single { it.id == cash }.balance
        store.assignAddedBudget(setOf(ordinary, included), vacation, TimeZone.UTC)
        assertEquals(0L, categorySpent())
        assertEquals(12_903L, dailyAllowance())
        store.assignAddedBudget(setOf(linked), null, TimeZone.UTC)
        assertEquals(75_000L, categorySpent())
        store.categorization.deleteRule(rule)
        store.deleteBudget(vacation.toLong())
        assertEquals(110_000L, categorySpent())
        assertEquals(before, store.listAccounts().single { it.id == cash }.balance)
    }

    @Test
    fun originalPurchaseHoldsCreditOnceAndTwelvePaymentsReleaseIt() = fixture { store, cash, credit, food ->
        val id = store.installments.create(expense(credit, food, 12_000_000), InstallmentDraft(12, 1_025_000, date), TimeZone.UTC)
        fun balance(wallet: Long) = store.listAccounts().single { it.id == wallet }.balance
        assertEquals(-12_000_000L, balance(credit))
        assertEquals(8_000_000L, available(store, credit))
        for (month in 1..12) {
            val tx = store.installments.pay(id, cash, early = false, TimeZone.UTC)
            val row = store.listTransactions().single { it.id == tx }.details
            assertEquals(TransactionType.TRANSFER, row.type)
            assertEquals(1_000_000L, row.amount)
            assertEquals(25_000L, row.adminFee)
            assertEquals(id, row.recurringId)
            assertTrue(row.excludeFromBudget)
            assertEquals(8_000_000L + month * 1_000_000L, available(store, credit))
        }
        val series = store.snapshot().recurringSeries.single()
        assertEquals(RecurringStatus.COMPLETED, series.status)
        assertEquals(12, series.installment?.paid)
        assertEquals(12_000_000L, store.listTransactions().filter {
            ReportsAnalyticsEngine.includes(it, store.snapshot().categories.firstOrNull { c -> c.id == it.details.categoryId })
        }.sumOf { it.details.amount })
        assertEquals(7_700_000L, balance(cash))
        assertFails { store.installments.pay(id, cash, false, TimeZone.UTC) }
    }

    @Test
    fun installmentConversionAndEarlyPayoffNeverPostThePurchaseTwice() = fixture { store, cash, credit, food ->
        val origin = store.recordTransaction(expense(credit, food, 12_000_000), TimeZone.UTC).single()
        val feb = LocalDate(2027, 2, 28)
        val id = store.installments.create(expense(credit, food, 12_000_000), InstallmentDraft(12, 1_010_000, feb, 31),
            TimeZone.UTC, originId = origin)
        assertEquals(8_000_000L, available(store, credit))
        assertFails { store.deleteTransaction(origin) }
        store.installments.pay(id, cash, early = false, TimeZone.UTC)
        assertEquals(LocalDate(2027, 3, 31), store.snapshot().recurringSeries.single().nextDue)
        val settled = store.installments.pay(id, cash, early = true, TimeZone.UTC)
        assertEquals(11_000_000L, store.listTransactions().single { it.id == settled }.details.amount)
        assertEquals(20_000_000L, available(store, credit))
        assertEquals(RecurringStatus.COMPLETED, store.snapshot().recurringSeries.single().status)
    }

    @Test
    fun ordinaryBillPaymentsLeaveInstallmentPrincipalHeld() = fixture { store, cash, credit, food ->
        store.recordTransaction(expense(credit, food, 200_000L))
        val id = store.installments.create(expense(credit, food, 12_000_000L), InstallmentDraft(12, 1_000_000L, date), TimeZone.UTC)
        assertFailsWith<IllegalArgumentException> { store.recordBillPayment(cash, credit, 200_001L, TimeZone.UTC) }
        store.recordBillPayment(cash, credit, 200_000L, TimeZone.UTC)
        assertEquals(8_000_000L, available(store, credit))
        store.installments.pay(id, cash, early = false, zone = TimeZone.UTC, expectedPaid = 0)
        assertFailsWith<IllegalArgumentException> { store.installments.pay(id, cash, false, TimeZone.UTC, expectedPaid = 0) }
        assertEquals(9_000_000L, available(store, credit))
    }

    @Test
    fun upgradesVersionTwelveAndPreservesLedgerAndSyncIdentity() = fixture { store, cash, _, food ->
        store.recordTransaction(expense(cash, food, 50_000))
        val before = store.syncChanges("").map { it.id to it.hlc }
        FinanceSchema.open(store.path.toString()).use {
            it.removeV190Schema()
            it.removeIntelligenceSchema()
            it.execSQL("DROP TABLE financial_preferences")
            it.execSQL("PRAGMA user_version = 12")
        }
        val upgraded = FinanceStore(store.path.toString(), clock)
        assertEquals(before, upgraded.syncChanges("").map { it.id to it.hlc })
        assertEquals(19_950_000L, upgraded.listAccounts().single { it.id == cash }.balance)
        FinanceSchema.open(upgraded.path.toString()).use {
            assertEquals(18L, it.longValue("PRAGMA user_version"))
            FinanceSchema.validateBackup(it)
        }
    }

    private fun expense(wallet: Long, food: Long, amount: Long, note: String? = null) =
        TransactionDetails(TransactionType.EXPENSE, amount, wallet, categoryId = food, note = note, transactionAt = now)

    private fun available(store: FinanceStore, credit: Long) =
        20_000_000L - AccountCashflowEngine.creditUtilization(store.listAccounts().single { it.id == credit }).debt

    private fun fixture(test: (FinanceStore, Long, Long, Long) -> Unit) {
        val folder = Files.createTempDirectory("budgetbuddy-v190").toFile()
        try {
            val store = FinanceStore(folder.resolve("ledger.db").path, clock)
            kotlinx.coroutines.runBlocking { store.featureFlags.setEnabled(FeatureFlag.AUTO_CATEGORIZE, true) }
            val cash = store.createAccount(OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 20_000_000L))
            val credit = store.createAccount(OpeningWallet(AccountDetails("Card", AccountGroup.CREDIT_CARD, creditLimit = 20_000_000L)))
            val food = store.listCategories(CategoryType.EXPENSE).first { !it.isSystem }.id
            test(store, cash, credit, food)
        } finally {
            folder.deleteRecursively()
        }
    }
}
