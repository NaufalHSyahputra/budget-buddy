package app.financialgps.data

import app.financialgps.automation.FinancialChatTool
import app.financialgps.automation.FinancialPeriod
import app.financialgps.automation.FinancialTopic
import app.financialgps.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class FinancialRegressionDatasetTest {
    private val zone = TimeZone.of("Asia/Jakarta")
    private val today = LocalDate(2026, 12, 11)
    private val now = today.atStartOfDayIn(zone)

    @Test
    fun monthSpendingAndCurrentPositionAgreeAcrossEquivalentViews() = runBlocking {
        val root = Files.createTempDirectory("budgetbuddy-finance-fixture").toFile()
        try {
            var at = LocalDate(2026, 10, 31).atStartOfDayIn(zone)
            val clock = object : Clock { override fun now() = at }
            val store = FinanceStore(root.resolve("ledger.db").path, clock)
            store.completeOnboarding(AppSettings(), listOf(
                OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 10_000_000),
                OpeningWallet(AccountDetails("Checking", AccountGroup.BANK), 5_000_000),
                OpeningWallet(AccountDetails("Credit", AccountGroup.CREDIT_CARD, creditLimit = 5_000_000)),
            ))
            at = now
            val (cash, bank, credit) = listOf("Cash", "Checking", "Credit").map { name ->
                store.listAccounts().single { it.details.name == name }.id
            }
            val food = store.listCategories().single { it.name == "Food & Drinks" }.id
            val income = store.listCategories(CategoryType.INCOME).first().id
            val november = LocalDate(2026, 11, 1)
            val december = LocalDate(2026, 12, 1)
            fun income(amount: Long, date: LocalDate, note: String) = store.recordTransaction(
                TransactionDetails(TransactionType.INCOME, amount, bank, categoryId = income,
                    transactionAt = date.atStartOfDayIn(zone), note = note), zone)
            fun expense(amount: Long, account: Long, date: LocalDate = today) =
                TransactionDetails(TransactionType.EXPENSE, amount, account, categoryId = food, transactionAt = date.atStartOfDayIn(zone))
            income(1_000_000, november, "Freelance")
            income(7_500_000, december, "Salary")
            income(50_000, today, "Refund")
            store.recordTransaction(TransactionDetails(TransactionType.TRANSFER, 1_000_000, cash, bank,
                transactionAt = now, adminFee = 2_500), zone)
            store.recordTransaction(expense(125_000, cash, december.plusDays(2)), zone)
            store.splitExpense(expense(300_000, cash), "Nina", 100_000, zone = zone)
            store.recordTransaction(expense(300_000, credit), zone)
            store.recordTransaction(TransactionDetails(TransactionType.TRANSFER, 100_000, bank, credit, transactionAt = now), zone)
            val plan = store.installments.create(expense(600_000, credit), InstallmentDraft(3, 210_000, today), zone)
            store.installments.pay(plan, bank, early = false, zone)
            val loan = store.recordLoan(DebtDirection.BORROW, "Co-op", 1_000_000, cash, now)
            store.repayDebt(loan, 250_000, cash, now)
            store.assetRepository.create(AssetDetails("Emergency fund", AssetType.SAVINGS_POCKET, today, target = 800_000),
                500_000, null, cash)
            store.featureFlags.setEnabled(FeatureFlag.INVESTMENTS, true)
            store.assetRepository.create(AssetDetails("Fixed deposit", AssetType.TIME_DEPOSIT, today,
                annualRate = 5.0, maturity = today.plusDays(45)), 750_000, null, bank)
            store.createBudget(Budget(food, BudgetSchedule.Repeated(november, CycleFrequency.MONTHLY),
                BudgetTerms(700_000, rolloverEnabled = true)))

            val thisMonth = IntelligencePeriod(DateRange(december, today), today, zone)
            val priorMonth = IntelligencePeriod(DateRange(november, december.plusDays(-1)), today, zone)
            val overview = store.intelligence.overview(thisMonth)
            val reportSnapshot = store.snapshot()
            val payday = store.settings.value.paydayRule
            val report = ReportsAnalyticsEngine.analyze(ReportWindow(ReportPreset.CUSTOM, custom = thisMonth.dates).resolve(today, payday),
                zone, reportSnapshot.ledger, reportSnapshot.categories)
            val spend = assertNotNull(overview.summary.spending).value
            val position = assertNotNull(overview.summary.position)
            assertEquals(1_227_500L, report.summary.expense)
            assertEquals(report.summary.expense, spend.expenses.idr)
            assertEquals(7_550_000L, spend.income.idr)
            assertEquals(450_000L, spend.debtPrincipalPaid.idr)
            assertEquals(10_000L, spend.installmentFees.idr)
            assertEquals(500_000L, spend.savingsAllocated.idr)
            assertEquals(22_312_500L, position.netBalance)
            assertEquals(600_000L, position.creditPayLaterTotal)
            assertEquals(750_000L, position.investmentsTotal)
            assertEquals(1_225_000L, overview.summary.budgets.single().value.spent.idr)
            assertEquals(1_400_000L, overview.summary.budgets.single().value.limit.idr)
            assertEquals(300_000L, overview.briefing.savingsGoals.single().remaining.idr)
            assertEquals(position, store.intelligence.analyze(priorMonth).position)
            assertEquals(1_000_000L, store.intelligence.analyze(priorMonth).spending?.value?.income?.idr)

            val historical = NetBalanceCalculator.reconstruct(priorMonth.dates, today, zone, reportSnapshot.accounts,
                reportSnapshot.ledger, reportSnapshot.debts, reportSnapshot.repayments, reportSnapshot.assetBook)
            assertEquals(position, historical.current)
            assertEquals(16_000_000L, historical.points.last().amount)
            val assistant = financialFacts(FinancialChatTool.Insight(FinancialTopic.SPENDING_DIAGNOSIS, FinancialPeriod.THIS_MONTH),
                reportSnapshot, AppSettings(paydayDay = payday.day, weekendAdjustment = payday.weekendAdjustment), today, zone)
            assertTrue("Pengeluaran periode Rp 1.227.500" in assistant.text)
            val assistantNet = financialFacts(FinancialChatTool.Insight(FinancialTopic.NET_WORTH),
                reportSnapshot, AppSettings(paydayDay = payday.day, weekendAdjustment = payday.weekendAdjustment), today, zone)
            assertTrue(position.netBalance in assistantNet.values)
        } finally {
            root.deleteRecursively()
        }
    }
}
