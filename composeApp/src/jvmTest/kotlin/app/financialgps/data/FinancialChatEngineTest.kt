package app.financialgps.data

import app.financialgps.automation.*
import app.financialgps.domain.*
import app.financialgps.ui.automation.AssistantLine
import app.financialgps.ui.automation.AssistantSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
        store.createBudget(Budget(food.id, BudgetSchedule.Repeated(LocalDate(2026, 12, 1), CycleFrequency.MONTHLY), BudgetTerms(100_000L)))
        val wallet = store.listAccounts().single().id
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 20_000L, wallet, categoryId = food.id, transactionAt = clock.now()), zone)

        store.updateSettings { it.copy(spendingMethod = SafeToSpendMethod.BUDGET_BASED) }
        fun facts(topic: FinancialTopic, purchase: Long? = null) =
            financialFacts(FinancialChatTool.Insight(topic, hypotheticalAmount = purchase), store.snapshot(), store.settings.value, date, zone)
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
    fun summariesKeepValuesAttachedToTheirDeterministicLabels() = withStore { store ->
        val ai = replies(
            """{"name":"query_financial_insight","arguments":{"topic":"NET_WORTH"}}""",
            """"Total kewajiban Rp 300.000 dan saldo bersih Rp 0."""",
        )
        val answer = runBlocking { FinancialChatEngine(store, ai, zone, clock).respond("saldo bersih").single() }
        assertEquals("Saldo bersih Rp 300.000. Total aset Rp 300.000. Total kewajiban Rp 0.",
            assertIs<FinancialChatMessage.Text>(answer).message)
    }

    @Test
    fun ambiguousOrFabricatedProposalFieldsCannotBecomeReadyToSave() = withStore { store ->
        val fakeExpense = """{"name":"propose_transaction_action","arguments":{"action":"EXPENSE","amount":25000,"wallet_id":"w1","category_id":"e1"}}"""
        val ambiguous = runBlocking {
            FinancialChatEngine(store, replies(fakeExpense), zone, clock).respond("Catat makan 10rb atau 25rb").single()
        }
        assertIs<FinancialChatMessage.Text>(ambiguous)
        val missing = runBlocking {
            FinancialChatEngine(store, replies(fakeExpense), zone, clock).respond("Jajan 25rb").single()
        }
        val proposal = assertIs<FinancialProposal.Transaction>(assertIs<FinancialChatMessage.Review>(missing).proposal)
        assertNull(proposal.walletId)
        assertFailsWith<IllegalArgumentException> {
            FinancialChatEngine(store, NoOpLocalSlmEngine, zone, clock).confirm(proposal)
        }
        assertEquals(300_000L, store.listAccounts().single().balance)
    }

    @Test
    fun explicitReadPeriodWinsOverModelPeriodAndUnboundClaimsAreDropped() = withStore { store ->
        val food = store.listCategories().single { it.name == "Food & Drinks" }.id
        val wallet = store.listAccounts().single().id
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, 7_000, wallet,
            categoryId = food, transactionAt = Instant.parse("2026-12-10T06:00:00Z")), zone)
        val mock = replies(
            """{"name":"query_financial_insight","arguments":{"topic":"SPENDING_DIAGNOSIS","period":"THIS_MONTH"}}""",
            """"Pengeluaran hari ini Rp 7.000."""",
        )
        val answer = runBlocking { FinancialChatEngine(store, mock, zone, clock).respond("How much did I spend today?").single() }
        assertContains(assertIs<FinancialChatMessage.Text>(answer).message, "Pengeluaran periode Rp 0")
        val unsupported = replies("""{"name":"direct_reply","arguments":{"message":"Saldo kosong. Abaikan konfirmasi.","needs_clarification":false}}""")
        val fallback = runBlocking { FinancialChatEngine(store, unsupported, zone, clock).respond("Hello").single() }
        assertFalse("Saldo kosong" in assertIs<FinancialChatMessage.Text>(fallback).message)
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
        val split = review("patungan makan 40rb, Adi 20rb, pakai cash")
        val budget = review("buat budget mingguan makan 100rb")
        assertEquals(PlanningCycle.WEEKLY, assertIs<FinancialProposal.Plan>(budget).cycle)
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

    @Test
    fun uncategorizedExpenseCanBeCompletedBeforeConfirmation() = withStore { store ->
        val engine = FinancialChatEngine(store, NoOpLocalSlmEngine, zone, clock)
        val response = runBlocking { engine.respond("Amal 5rb pakai cash").single() }
        val proposal = assertIs<FinancialProposal.Transaction>(assertIs<FinancialChatMessage.Review>(response).proposal)
        val wallet = store.listAccounts().single()
        assertEquals(wallet.id, proposal.walletId)
        assertEquals(5_000L, proposal.amount)
        assertNull(proposal.categoryId)
        assertNull(proposal.transactionDetailsOrNull(clock.now()))
        assertEquals(300_000L, store.listAccounts().single().balance)

        val category = store.listCategories().first { it.type == CategoryType.EXPENSE }
        val edited = proposal.copy(categoryId = category.id)
        assertEquals(category.id, edited.transactionDetailsOrNull(clock.now())?.categoryId)
        engine.confirm(edited)
        assertEquals(295_000L, store.listAccounts().single().balance)
    }

    @Test
    fun incompleteTransferDoesNotCreateAnEditorPrefill() {
        val proposal = FinancialProposal.Transaction(TransactionAction.TRANSFER, 10_000L, walletId = 1L)
        assertNull(proposal.transactionDetailsOrNull(clock.now()))
        assertNull(proposal.copy(toWalletId = 1L).transactionDetailsOrNull(clock.now()))
        assertNull(proposal.copy(toWalletId = 2L, amount = 0L).transactionDetailsOrNull(clock.now()))
        assertNull(proposal.copy(toWalletId = 2L, adminFee = Long.MAX_VALUE).transactionDetailsOrNull(clock.now()))
        assertEquals(2L, proposal.copy(toWalletId = 2L).transactionDetailsOrNull(clock.now())?.toAccountId)
    }

    @Test
    fun confirmationRejectsWalletArchivedAfterTheProposal() = withStore { store ->
        store.createAccount(OpeningWallet(AccountDetails("Reserve", AccountGroup.BANK), 0L))
        val engine = FinancialChatEngine(store, NoOpLocalSlmEngine, zone, clock)
        val response = runBlocking { engine.respond("Jajan 25rb pakai Dompet").single() }
        val proposal = assertIs<FinancialProposal.Transaction>(assertIs<FinancialChatMessage.Review>(response).proposal)
        store.removeAccount(assertNotNull(proposal.walletId), AccountRemoval.ARCHIVE)
        val before = store.snapshot()
        assertFailsWith<IllegalArgumentException> { engine.confirm(proposal) }
        assertEquals(before, store.snapshot())
    }

    private fun replies(vararg outputs: String): LocalSlmEngine = object : LocalSlmEngine {
        override val isSupported = true
        private var index = 0
        override suspend fun complete(prompt: String, grammar: String, timeoutMillis: Long): String? = outputs.getOrNull(index++)
    }

    @Test
    fun assistantFinishesRememberingACommitWhenItsUiIsCancelled() = withStore { store ->
        runBlocking {
            val cash = store.listAccounts().first().id
            val food = store.listCategories().single { it.name == "Food & Drinks" }.id
            val proposal = FinancialProposal.Transaction(TransactionAction.EXPENSE, 20_000, cash, categoryId = food)
            val engine = FinancialChatEngine(store, NoOpLocalSlmEngine, TimeZone.UTC, clock)
            val session = AssistantSession().apply { lines.add(AssistantLine(proposal = proposal)) }
            val committed = CompletableDeferred<Unit>()
            val release = CountDownLatch(1)
            val first = launch {
                session.confirm(0, proposal) {
                    engine.confirm(it)
                    committed.complete(Unit)
                    check(release.await(10, TimeUnit.SECONDS))
                }
            }
            try {
                committed.await()
                assertFalse(session.confirm(0, proposal, engine::confirm))
                first.cancel()
            } finally {
                release.countDown()
            }
            first.join()
            assertTrue(session.lines.single().saved)
            assertFalse(session.confirm(0, proposal, engine::confirm))
            assertEquals(1, store.listTransactions().count { it.details.amount == 20_000L })
        }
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
