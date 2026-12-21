package app.financialgps.data

import app.financialgps.automation.FinancialChatTool
import app.financialgps.automation.FinancialPeriod
import app.financialgps.automation.FinancialTopic
import app.financialgps.domain.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

internal data class FinancialFacts(val text: String, val values: Set<Long>)

internal fun financialFacts(
    query: FinancialChatTool.Insight,
    snapshot: FinanceSnapshot,
    settings: AppSettings,
    today: LocalDate,
    zone: TimeZone,
): FinancialFacts {
    val wallets = snapshot.accounts.filterNot(Account::isArchived)
    val walletIds = wallets.map(Account::id).toSet()
    val payday = settings.paydayRule
    val cycle = PaydayCycleEngine.cycleFor(today, payday)
    val budgets = snapshot.budgets.map(StoredBudget::budget)
    val activeSeries = snapshot.recurringSeries.filter { it.status == RecurringStatus.ACTIVE && it.walletId in walletIds }
    val facts = mutableSetOf<Long>()
    fun money(label: String, value: Long): String {
        facts += value
        return "$label ${value.formatIdr()}"
    }
    fun result(message: String) = FinancialFacts(message, facts)
    fun matches(name: String) = query.categoryHint.isNullOrBlank() || name.contains(query.categoryHint, ignoreCase = true)
    return when (query.topic) {
        FinancialTopic.SAFE_TO_SPEND, FinancialTopic.WHAT_IF_PURCHASE -> {
            val allowance = snapshot.estimateSpending(settings, today, zone) as? SpendingEstimate.Daily
                ?: return result("Data kas atau anggaran belum cukup untuk menghitung jatah harian.")
            val note = if (allowance.commitments.warnings.isEmpty()) "" else " Sebagian data tagihan belum lengkap."
            if (query.topic == FinancialTopic.SAFE_TO_SPEND) {
                val budget = allowance.netBudget?.let { " ${money("Sisa anggaran", it)}." }.orEmpty()
                result("${money("Jatah harian", allowance.amountPerDay)}. " +
                    "${money("Kas tersedia", allowance.availableCash)}. " +
                    "${money("Tagihan terjadwal", allowance.commitments.amount)}.$budget$note")
            } else {
                val purchase = query.hypotheticalAmount?.takeIf { it > 0 } ?: return result("Berapa harga yang ingin kamu cek?")
                val available = minOf(allowance.availableCash, allowance.netBudget ?: Long.MAX_VALUE).coerceAtLeast(0)
                val remaining = (available - purchase).coerceAtLeast(0L)
                val deficit = (purchase - available).coerceAtLeast(0L)
                val shortfall = if (deficit > 0) " ${money("Kekurangan", deficit)}." else ""
                result("${money("Pembelian", purchase)}. ${money("Sisa setelah pembelian", remaining)}. " +
                    "${money("Jatah harian baru", remaining / allowance.days)}.$shortfall$note")
            }
        }
        FinancialTopic.BUDGET_STATUS -> {
            val rows = budgets.mapNotNull { budget ->
                val category = snapshot.categories.firstOrNull { it.id == budget.categoryId && matches(it.name) } ?: return@mapNotNull null
                val progress = BudgetEngine.calculate(budget, today, zone, snapshot.ledger)
                if (progress.lifecycle != BudgetLifecycle.ACTIVE) null else category.name to progress
            }.take(4)
            result(rows.joinToString("\n") { (name, progress) ->
                "${money("$name terpakai", progress.spentAmount)}. ${money("$name tersisa", progress.remainingAmount)}."
            }.ifBlank { "Belum ada anggaran kategori yang cocok." })
        }
        FinancialTopic.WALLET_BALANCES -> result(
            (listOf(money("Saldo tersedia", AccountCashflowEngine.totalLiquidBalance(wallets))) +
                wallets.take(4).map { money(it.details.name, it.balance) }).joinToString("\n"),
        )
        FinancialTopic.NET_WORTH -> {
            val net = NetBalanceCalculator.calculate(wallets, snapshot.debts, snapshot.assetBook)
            result("${money("Saldo bersih", net.netBalance)}. ${money("Total aset", net.have)}. ${money("Total kewajiban", net.owe)}.")
        }
        FinancialTopic.DEBTS_AND_BILLS -> {
            val debts = splitDebtLedger(snapshot.debts)
            val billWallets = wallets.map { it.regularCreditBalance(snapshot.recurringSeries) }
            val bills = ReminderEngine.bills(billWallets, snapshot.ledger.regularCreditLedger(snapshot.recurringSeries), today, zone)
                .filter { it.inReminderWindow }.take(4)
            result((listOf(
                money("Piutang terbuka", debts.receivables.fold(0L) { sum, debt -> addIdr(sum, debt.remaining) }),
                money("Utang terbuka", debts.payables.fold(0L) { sum, debt -> addIdr(sum, debt.remaining) }),
            ) + bills.map { money("Tagihan ${it.account.details.name}", it.amount) }).joinToString("\n"))
        }
        FinancialTopic.UPCOMING_RECURRING -> result(activeSeries.sortedBy { it.schedule.due(it.nextNominal) }.take(4)
            .joinToString("\n") { money(it.title, it.installment?.nextPayment(it.amount, early = false)?.total ?: it.amount) }
            .ifBlank { "Belum ada jadwal transaksi aktif." })
        FinancialTopic.SPENDING_DIAGNOSIS -> {
            val start = when (query.period) {
                FinancialPeriod.TODAY -> today
                FinancialPeriod.THIS_WEEK -> today.plusDays(-today.dayOfWeek.ordinal)
                FinancialPeriod.THIS_MONTH -> LocalDate(today.year, today.month, 1)
                FinancialPeriod.THIS_CYCLE -> cycle.start
            }
            val range = DateRange(start, today)
            val period = ReportWindow(ReportPreset.CUSTOM, custom = range).resolve(today, payday)
            val report = ReportsAnalyticsEngine.analyze(period, zone, snapshot.ledger, snapshot.categories)
            val pace = SpendingPaceCalculator.calculate(range, today, zone, snapshot.ledger, snapshot.categories, budgets)
            val categories = report.spendingCategories.filter { it.category?.name?.let(::matches) == true }.take(3)
            result((listOf(money("Pengeluaran periode", report.summary.expense)) +
                categories.map { money(it.category?.name ?: "Lainnya", it.total) } +
                listOfNotNull(pace.projectedRemaining?.let { money("Perkiraan sisa", it) })).joinToString("\n"))
        }
    }
}
