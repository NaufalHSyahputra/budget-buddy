package app.financialgps.data

import app.financialgps.automation.*
import app.financialgps.domain.*
import app.financialgps.receipts.ReceiptParserEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock

internal sealed interface FinancialChatMessage {
    data class Text(val message: String) : FinancialChatMessage
    data class Review(val proposal: FinancialProposal) : FinancialChatMessage
}

internal class FinancialChatEngine(
    private val store: FinanceStore,
    private val model: LocalSlmEngine,
    private val zone: TimeZone,
    private val clock: Clock = Clock.System,
) {
    suspend fun respond(input: String): List<FinancialChatMessage> {
        val parts = SpokenIndonesianNormalizer.split(input.take(1000)).take(8)
        val directory = withContext(storageDispatcher) { store.automation.snapshot().directory }
        val catalog = AutomationToolCatalog(directory)
        return parts.map { text ->
            val fallback = deterministicTool(text, directory)
            val allowed = financialNumbers(text)
            val selected = infer(catalog.conversationPrompt(text), catalog.conversationGrammar())
                ?.let(catalog::parseConversation)?.takeIf { grounded(it, allowed) }
            val tool = when {
                fallback is FinancialChatTool.Insight -> fallback
                selected is FinancialChatTool.Reply && fallback !is FinancialChatTool.Reply -> fallback
                else -> selected ?: fallback
            }
            when (tool) {
                is FinancialProposal -> FinancialChatMessage.Review(tool)
                is FinancialChatTool.Reply -> FinancialChatMessage.Text(tool.message)
                is FinancialChatTool.Insight -> {
                    val now = clock.now()
                    val facts = withContext(storageDispatcher) {
                        financialFacts(tool, store.snapshot(), store.settings.value.paydayRule, now.toLocalDateTime(zone).date, zone)
                    }
                    val json = facts.json()
                    val answer = infer(
                        "Jelaskan fakta dalam bahasa Indonesia, singkat. Gunakan hanya angka FACTS_JSON dan jangan hitung atau beri saran.\nFACTS_JSON=$json",
                        summaryGrammar,
                    )?.let { runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it) as JsonPrimitive }.getOrNull() }
                        ?.content?.trim()?.takeIf { candidate ->
                            val figures = numericValues(candidate)
                            candidate.isNotEmpty() && figures.all { it != null && it in facts.values } &&
                                (facts.values.isEmpty() || figures.isNotEmpty())
                        }
                    FinancialChatMessage.Text(answer ?: facts.text)
                }
            }
        }
    }

    private suspend fun infer(prompt: String, grammar: String): String? {
        if (!model.isSupported) return null
        return try {
            withTimeoutOrNull(9_000) { model.complete(prompt.utf8Prefix(900), grammar, 9_000) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun deterministicTool(text: String, directory: AutomationDirectory): FinancialChatTool {
        val prompt = text.lowercase()
        val numbers = financialNumbers(text).filter { it > 0 }
        val period = when {
            "hari ini" in prompt -> FinancialPeriod.TODAY
            "minggu ini" in prompt -> FinancialPeriod.THIS_WEEK
            "bulan ini" in prompt -> FinancialPeriod.THIS_MONTH
            else -> FinancialPeriod.THIS_CYCLE
        }
        val topic = when {
            writeCommand.containsMatchIn(prompt) -> null
            listOf("kalau beli", "jika beli", "jika belanja", "what if", "sanggup beli").any { it in prompt } -> FinancialTopic.WHAT_IF_PURCHASE
            listOf("jatah", "safe-to-spend", "sampai gajian").any { it in prompt } -> FinancialTopic.SAFE_TO_SPEND
            "net worth" in prompt || "kekayaan" in prompt || "saldo bersih" in prompt -> FinancialTopic.NET_WORTH
            "tagihan" in prompt || "cek utang" in prompt || "cek hutang" in prompt -> FinancialTopic.DEBTS_AND_BILLS
            "rutin" in prompt || "langganan" in prompt -> FinancialTopic.UPCOMING_RECURRING
            "saldo" in prompt -> FinancialTopic.WALLET_BALANCES
            "sisa budget" in prompt || "anggaran" in prompt && !prompt.startsWith("buat") -> FinancialTopic.BUDGET_STATUS
            "pengeluaran" in prompt || "boros" in prompt -> FinancialTopic.SPENDING_DIAGNOSIS
            else -> null
        }
        val categoryHint = directory.categories.filter { it.type == CategoryType.EXPENSE && !it.isSystem }
            .filter { it.name.length > 2 && prompt.contains(it.name, ignoreCase = true) }.maxByOrNull { it.name.length }?.name
        if (topic != null) return FinancialChatTool.Insight(topic, period, categoryHint, numbers.firstOrNull())
        if (numbers.isEmpty()) return FinancialChatTool.Reply(
            "Tanyakan saldo, anggaran, atau jatah harian. Untuk mencatat transaksi, sertakan nominalnya.", true,
        )
        val now = clock.now()
        val draft = rawAutomationDraft(StagingDraft("", AutomationSource.VOICE, null, text, "", DraftType.EXPENSE, 0, now, now),
            directory, null, zone)
        if (draft == null || draft.amount !in numbers) return FinancialChatTool.Reply("Berapa nominal transaksinya?", true)
        return FinancialProposal.Transaction(
            TransactionAction.valueOf(draft.type.name), draft.amount, draft.wallet, draft.to.takeIf { draft.type == DraftType.TRANSFER },
            draft.pocket, draft.category ?: everydayExpenseCategory(text, directory), draft.adminFee,
            draft.merchant, draft.person, draft.lent, draft.direction, draft.note,
        )
    }

    fun confirm(proposal: FinancialProposal) {
        val now = clock.now()
        when (proposal) {
            is FinancialProposal.Transaction -> confirmTransaction(proposal, now)
            is FinancialProposal.Plan -> when (proposal.kind) {
                PlanningKind.CATEGORY_BUDGET -> store.createBudget(categoryBudget(proposal, now.toLocalDateTime(zone).date, store.settings.value.paydayRule))
                PlanningKind.EVENT_BUDGET -> store.saveAddedBudget(AddedBudgetDraft(proposal.titleOrKeyword, proposal.amountLimit))
                PlanningKind.CATEGORY_RULE -> store.categorization.saveRule(CategoryRuleDraft(proposal.titleOrKeyword, requireNotNull(proposal.categoryId)))
                PlanningKind.MERCHANT_AUTO_POST -> {
                    val merchant = requireNotNull(merchantKey(proposal.titleOrKeyword))
                    require(merchant in store.automation.snapshot().trustedMerchants)
                    store.automation.setMerchantTrust(merchant, true)
                }
            }
        }
    }

    private fun confirmTransaction(proposal: FinancialProposal.Transaction, at: kotlin.time.Instant) {
        val wallet = requireNotNull(proposal.walletId)
        when (proposal.action) {
            TransactionAction.EXPENSE, TransactionAction.INCOME, TransactionAction.TRANSFER ->
                store.recordTransaction(proposal.transactionDetails(at), zone, allowRuleCategory = false)
            TransactionAction.SPLIT_EXPENSE -> store.splitExpense(proposal.transactionDetails(at),
                requireNotNull(proposal.counterparty), proposal.lentAmount, allowRuleCategory = false, zone = zone)
            TransactionAction.DEBT -> store.recordLoan(requireNotNull(proposal.direction), requireNotNull(proposal.counterparty),
                proposal.amount, wallet, at, note = proposal.note)
            TransactionAction.DEBT_REPAYMENT -> {
                val name = requireNotNull(proposal.counterparty)
                val record = store.listDebts().singleOrNull { it.isOpen && it.counterparty.equals(name, ignoreCase = true) &&
                    (proposal.direction == null || proposal.direction == it.direction) }
                store.repayDebt(requireNotNull(record).id, proposal.amount, wallet, at, proposal.note)
            }
            TransactionAction.SAVINGS_TOPUP -> store.write {
                store.assetRepository.topUpFromAutomation(this, requireNotNull(proposal.pocketId), wallet, proposal.amount, at)
            }
        }
    }

    private fun grounded(tool: FinancialChatTool, numbers: Set<Long>): Boolean = when (tool) {
        is FinancialChatTool.Insight -> tool.hypotheticalAmount?.let { it in numbers } ?: true
        is FinancialChatTool.Reply -> numericValues(tool.message).isEmpty()
        is FinancialProposal.Transaction -> tool.amount in numbers && (tool.adminFee == 0L || tool.adminFee in numbers) &&
            (tool.lentAmount == 0L || tool.lentAmount in numbers)
        is FinancialProposal.Plan -> tool.amountLimit == 0L || tool.amountLimit in numbers
    }
}

internal fun categoryBudget(proposal: FinancialProposal.Plan, today: kotlinx.datetime.LocalDate, rule: PaydayRule): Budget {
    val schedule = when (proposal.cycle) {
        PlanningCycle.MONTHLY -> BudgetSchedule.Repeated(today, CycleFrequency.MONTHLY)
        PlanningCycle.WEEKLY -> BudgetSchedule.Repeated(today, CycleFrequency.WEEKLY)
        PlanningCycle.PAYDAY -> BudgetSchedule.Repeated(PaydayCycleEngine.cycleFor(today, rule).start, CycleFrequency.PAYDAY, paydayRule = rule)
        PlanningCycle.ONE_TIME -> BudgetSchedule.OneTime.from(today, OneTimeDuration.MONTH)
    }
    return Budget(requireNotNull(proposal.categoryId), schedule, BudgetTerms(proposal.amountLimit))
}

internal fun FinancialProposal.Transaction.transactionDetails(at: kotlin.time.Instant): TransactionDetails {
    val type = when (action) {
        TransactionAction.INCOME -> TransactionType.INCOME
        TransactionAction.TRANSFER -> TransactionType.TRANSFER
        else -> TransactionType.EXPENSE
    }
    return TransactionDetails(type, amount, requireNotNull(walletId),
        toAccountId = toWalletId.takeIf { type == TransactionType.TRANSFER },
        categoryId = categoryId.takeUnless { type == TransactionType.TRANSFER }, transactionAt = at,
        adminFee = adminFee.takeIf { type == TransactionType.TRANSFER } ?: 0L, note = note, title = merchant)
}

private val writeCommand = Regex("""^(?:catat|buat|bayar|cicil|transfer|pinjam|nabung|beli|jajan|isi|kirim|terima|simpan)\b""")
private val numericEvidence = Regex("""(?<![\p{L}\d])(-?)\s*(?:rp\.?\s*|idr\s*)?(-?)\d+(?:[.,]\d+)*(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
internal fun financialNumbers(text: String): Set<Long> = numericValues(text).filterNotNull().toSet()

private fun numericValues(text: String): List<Long?> = numericEvidence.findAll(SpokenIndonesianNormalizer.normalize(text))
    .map { match ->
        val raw = match.value.trim()
        val negative = raw.startsWith('-') || raw.any { it == '-' }
        ReceiptParserEngine.normalizeIdr(raw.replace("-", ""), monetaryRow = true)?.let { if (negative) -it else it }
    }.toList()

private val summaryGrammar = """root ::= "\"" ([^"\\\x00-\x1F] | "\\" ["\\/bfnrt])* "\"" """
