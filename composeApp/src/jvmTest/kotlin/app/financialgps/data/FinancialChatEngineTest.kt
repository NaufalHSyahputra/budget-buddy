package app.financialgps.data

import app.financialgps.automation.*
import app.financialgps.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant

class FinancialChatEngineTest {
    private val date = LocalDate(2026, 12, 12)
    private val zone = TimeZone.UTC
    private val clock = object : Clock { override fun now() = Instant.parse("2026-12-12T06:00:00Z") }

    @Test
    fun calculatesBudgetPurchaseAndNetWorthFromTheLedger() = withStore { store ->
        val food = store.listCategories().single { it.name == "Food & Drinks" }
        store.createBudget(Budget(food.id, BudgetSchedule.Repeated(date, CycleFrequency.MONTHLY), BudgetTerms(100_000L)))
        val wallet = store.listAccounts().single().id
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 20_000L, wallet, categoryId = food.id, transactionAt = clock.now()), zone)

        fun facts(topic: FinancialTopic, purchase: Long? = null) =
            financialFacts(FinancialChatTool.Insight(topic, hypotheticalAmount = purchase), store.snapshot(), store.settings.value.paydayRule, date, zone)
        assertTrue(80_000L in facts(FinancialTopic.SAFE_TO_SPEND).values)
        assertTrue(50_000L in facts(FinancialTopic.WHAT_IF_PURCHASE, 30_000L).values)
        assertEquals(setOf(20_000L, 80_000L), facts(FinancialTopic.BUDGET_STATUS).values)
        assertEquals(setOf(280_000L, 0L), facts(FinancialTopic.NET_WORTH).values)

        val model = replies(
            """{"name":"query_financial_insight","arguments":{"topic":"BUDGET_STATUS"}}""",
            """"Saldo bersih Rp 999.999"""",
        )
        val response = runBlocking { FinancialChatEngine(store, model, zone, clock).respond("saldo bersih").single() }
        assertEquals(facts(FinancialTopic.NET_WORTH).text, assertIs<FinancialChatMessage.Text>(response).message)
    }

    @Test
    fun expenseSplitAndBudgetStayDraftsUntilExplicitConfirmation() = withStore { store ->
        val initial = store.listTransactions().size
        val engine = FinancialChatEngine(store, replies(
            """{"name":"propose_transaction_action","arguments":{"action":"EXPENSE","amount":10000,"wallet_id":"w1","category_id":"e1"}}""",
            """{"name":"propose_transaction_action","arguments":{"action":"SPLIT_EXPENSE","amount":40000,"wallet_id":"w1","category_id":"e1","counterparty":"Adi","lent_amount":20000}}""",
            """{"name":"propose_planning_or_rule","arguments":{"kind":"CATEGORY_BUDGET","title_or_keyword":"Food","amount_limit":100000,"category_id":"e1","cycle":"MONTHLY"}}""",
        ), zone, clock)
        fun review(text: String) = runBlocking { assertIs<FinancialChatMessage.Review>(engine.respond(text).single()).proposal }
        val expense = review("jajan 10rb pakai Dompet")
        val split = review("patungan makan 40rb, Adi 20rb, pakai Dompet")
        val budget = review("buat budget makan 100rb")
        assertEquals(initial, store.listTransactions().size)
        assertTrue(store.listDebts().isEmpty())
        assertTrue(store.snapshot().budgets.isEmpty())
        assertEquals(300_000L, store.listAccounts().single().balance)

        engine.confirm(expense)
        engine.confirm(split)
        engine.confirm(budget)
        assertEquals(250_000L, store.listAccounts().single().balance)
        assertEquals(20_000L, store.listDebts().single().principal)
        assertEquals(100_000L, store.snapshot().budgets.single().budget.initialTerms.baseLimit)
    }

    @Test
    fun offlineChatProducesOneCardPerSpokenExpense() = withStore { store ->
        val engine = FinancialChatEngine(store, NoOpLocalSlmEngine, zone, clock)
        val result = runBlocking {
            engine.respond("jajan 10ribu beli es teh pakai cash lalu beli kopi 25rb pakai kontan")
        }
        assertEquals(listOf(10_000L, 25_000L), result.map {
            assertIs<FinancialProposal.Transaction>(assertIs<FinancialChatMessage.Review>(it).proposal).amount
        })
        assertEquals(300_000L, store.listAccounts().single().balance)
    }

    private fun replies(vararg outputs: String): LocalSlmEngine = object : LocalSlmEngine {
        override val isSupported = true
        private var index = 0
        override suspend fun complete(prompt: String, grammar: String, timeoutMillis: Long): String? = outputs.getOrNull(index++)
    }

    private fun withStore(test: (FinanceStore) -> Unit) {
        val dir = Files.createTempDirectory("bb-assistant").toFile()
        try {
            val store = FinanceStore(dir.resolve("ledger.db").absolutePath, clock)
            store.completeOnboarding(AppSettings(), listOf(OpeningWallet(AccountDetails("Dompet", AccountGroup.CASH), 300_000L)))
            test(store)
        } finally {
            dir.deleteRecursively()
        }
    }
}
