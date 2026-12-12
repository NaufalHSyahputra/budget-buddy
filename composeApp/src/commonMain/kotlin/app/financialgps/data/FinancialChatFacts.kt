package app.financialgps.data

import app.financialgps.automation.FinancialChatTool
import app.financialgps.automation.FinancialPeriod
import app.financialgps.automation.FinancialTopic
import app.financialgps.automation.utf8Prefix
import app.financialgps.domain.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal data class FinancialFacts(val text: String, private val amounts: Map<String, Long>) {
    val values: Set<Long> get() = amounts.values.toSet()
    fun json(): String = JsonObject(amounts.mapValues { JsonPrimitive(it.value) }).toString()
}

internal fun financialFacts(
    query: FinancialChatTool.Insight,
    snapshot: FinanceSnapshot,
    payday: PaydayRule,
    today: LocalDate,
    zone: TimeZone,
): FinancialFacts {
    val wallets = snapshot.accounts.filterNot(Account::isArchived)
    val walletIds = wallets.map(Account::id).toSet()
    val cycle = PaydayCycleEngine.cycleFor(today, payday)
    val budgets = snapshot.budgets.map(StoredBudget::budget)
    val activeSeries = snapshot.recurringSeries.filter { it.status == RecurringStatus.ACTIVE && it.walletId in walletIds }
    val facts = linkedMapOf<String, Long>()
    fun money(label: String, value: Long): String {
        facts["${facts.size + 1} ${label.filter { it.isLetterOrDigit() || it == ' ' }.utf8Prefix(34)}"] = value
        return "$label ${value.formatIdr()}"
    }
    fun result(message: String) = FinancialFacts(message, facts)
    fun matches(name: String) = query.categoryHint.isNullOrBlank() || name.contains(query.categoryHint, ignoreCase = true)
    return when (query.topic) {
        FinancialTopic.SAFE_TO_SPEND, FinancialTopic.WHAT_IF_PURCHASE -> {
            val allowance = SafeToSpendCalculator.calculate(today, cycle.endInclusive.plusDays(1), budgets.map {
                BudgetEngine.calculate(it, today, zone, snapshot.ledger)
            }, activeSeries, snapshot.recurringOccurrences) ?: return result("Belum ada anggaran kategori yang aktif.")
            if (query.topic == FinancialTopic.SAFE_TO_SPEND) result(
                "${money("Jatah harian", allowance.amountPerDay)}. ${money("Sisa anggaran", allowance.remainingBudget)}. ${money("Tagihan terjadwal", allowance.commitments)}.",
            ) else {
                val purchase = query.hypotheticalAmount?.takeIf { it > 0 } ?: return result("Berapa harga yang ingin kamu cek?")
                val available = (allowance.remainingBudget - allowance.commitments).coerceAtLeast(0L)
                val remaining = (available - purchase).coerceAtLeast(0L)
                val deficit = (purchase - available).coerceAtLeast(0L)
                result("${money("Pembelian", purchase)}. ${money("Sisa setelah pembelian", remaining)}. " +
                    "${money("Jatah harian baru", remaining / allowance.days)}." +
                    if (deficit > 0) " ${money("Melebihi anggaran", deficit)}." else "")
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
