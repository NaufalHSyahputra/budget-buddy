package app.financialgps.data

import app.financialgps.automation.*
import app.financialgps.domain.*
import app.financialgps.receipts.ReceiptParserEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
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
            val tool = if (fallback is FinancialChatTool.Insight) fallback else
                infer(catalog.conversationPrompt(text), catalog.conversationGrammar())
                    ?.let(catalog::parseConversation)?.let { groundedTool(it, text, directory, fallback) } ?: fallback
            when (tool) {
                is FinancialProposal -> FinancialChatMessage.Review(tool)
                is FinancialChatTool.Reply -> FinancialChatMessage.Text(tool.message)
                is FinancialChatTool.Insight -> {
                    val now = clock.now()
                    val facts = withContext(storageDispatcher) {
                        financialFacts(tool, store.snapshot(), store.settings.value.paydayRule, now.toLocalDateTime(zone).date, zone)
                    }
                    FinancialChatMessage.Text(facts.text)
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
        val period = requestedPeriod(prompt)
        val topic = when {
            writeCommand.containsMatchIn(prompt) || budgetCommand.containsMatchIn(prompt) -> null
            listOf("kalau beli", "jika beli", "jika belanja", "what if", "sanggup beli").any { it in prompt } -> FinancialTopic.WHAT_IF_PURCHASE
            listOf("jatah", "safe-to-spend", "sampai gajian").any { it in prompt } -> FinancialTopic.SAFE_TO_SPEND
            "net worth" in prompt || "kekayaan" in prompt || "saldo bersih" in prompt -> FinancialTopic.NET_WORTH
            "tagihan" in prompt || "cek utang" in prompt || "cek hutang" in prompt -> FinancialTopic.DEBTS_AND_BILLS
            "rutin" in prompt || "langganan" in prompt -> FinancialTopic.UPCOMING_RECURRING
            "saldo" in prompt || "wallet balance" in prompt -> FinancialTopic.WALLET_BALANCES
            "sisa budget" in prompt || "anggaran" in prompt && !prompt.startsWith("buat") -> FinancialTopic.BUDGET_STATUS
            "pengeluaran" in prompt || "boros" in prompt || "did i spend" in prompt || "spending" in prompt -> FinancialTopic.SPENDING_DIAGNOSIS
            else -> null
        }
        val categoryHint = directory.categories.filter { it.type == CategoryType.EXPENSE && !it.isSystem }
            .filter { it.name.length > 2 && prompt.contains(it.name, ignoreCase = true) }.maxByOrNull { it.name.length }?.name
        if (topic != null) return FinancialChatTool.Insight(topic, period, categoryHint, singleAmount(text))
        if (budgetCommand.containsMatchIn(prompt) || ruleCommand.containsMatchIn(prompt) || trustCommand.containsMatchIn(prompt)) {
            return FinancialChatTool.Reply("Sebutkan rincian rencana atau aturan yang ingin kamu buat.", true)
        }
        if (financialNumbers(text).none { it > 0 }) return FinancialChatTool.Reply(
            "Tanyakan saldo, anggaran, atau jatah harian. Untuk mencatat transaksi, sertakan nominalnya.", true,
        )
        val now = clock.now()
        val draft = rawAutomationDraft(StagingDraft("", AutomationSource.VOICE, null, text, "", DraftType.EXPENSE, 0, now, now),
            directory, null, zone)
        val fee = feeAmount.find(text).takeIf { draft?.type == DraftType.TRANSFER }
        val amount = singleAmount(fee?.let { text.removeRange(it.range) } ?: text)
        if (draft == null || amount == null) return FinancialChatTool.Reply("Berapa nominal transaksinya?", true)
        val action = TransactionAction.valueOf(draft.type.name)
        if (transactionIntent(prompt)?.let { it != action } == true) {
            return FinancialChatTool.Reply("Sebutkan jenis dan rincian transaksinya.", true)
        }
        return FinancialProposal.Transaction(
            action, amount, draft.wallet, draft.to.takeIf { draft.type == DraftType.TRANSFER },
            draft.pocket, draft.category ?: everydayExpenseCategory(text, directory), fee?.roleAmount() ?: 0L,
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
                store.recordTransaction(requireNotNull(proposal.transactionDetailsOrNull(at)), zone, allowRuleCategory = false)
            TransactionAction.SPLIT_EXPENSE -> store.splitExpense(requireNotNull(proposal.transactionDetailsOrNull(at)),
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

    private fun groundedTool(
        tool: FinancialChatTool, text: String, directory: AutomationDirectory, fallback: FinancialChatTool,
    ): FinancialChatTool? {
        val prompt = text.lowercase()
        val writtenAction = transactionIntent(prompt)
        val category = directory.categories.singleOrNull {
            !it.isSystem && it.type == CategoryType.EXPENSE && text.mentions(it.name)
        }?.id ?: everydayExpenseCategory(text, directory)
        return when (tool) {
            is FinancialChatTool.Insight -> tool.copy(
                period = requestedPeriod(prompt), hypotheticalAmount = singleAmount(text),
                categoryHint = tool.categoryHint?.takeIf { text.mentions(it) },
            ).takeIf { fallback is FinancialChatTool.Reply && writtenAction == null && !writeCommand.containsMatchIn(prompt) }
            is FinancialChatTool.Reply -> null
            is FinancialProposal.Transaction -> groundTransaction(tool, text, writtenAction, directory, fallback as? FinancialProposal.Transaction)
            is FinancialProposal.Plan -> when (tool.kind) {
                PlanningKind.CATEGORY_BUDGET, PlanningKind.EVENT_BUDGET -> {
                    val amount = singleAmount(text)
                    val categoryId = category.takeIf { tool.kind == PlanningKind.CATEGORY_BUDGET }
                    val title = tool.titleOrKeyword.takeIf { text.mentions(it) }
                        ?: directory.categories.firstOrNull { it.id == categoryId }?.name
                    tool.copy(amountLimit = amount ?: 0, categoryId = categoryId, cycle = requestedBudgetCycle(prompt),
                        titleOrKeyword = title.orEmpty()).takeIf {
                        budgetCommand.containsMatchIn(prompt) && amount == tool.amountLimit && it.titleOrKeyword.isNotBlank()
                    }
                }
                PlanningKind.CATEGORY_RULE, PlanningKind.MERCHANT_AUTO_POST -> tool.copy(
                    amountLimit = 0, categoryId = category.takeIf { tool.kind == PlanningKind.CATEGORY_RULE },
                ).takeIf {
                    text.mentions(it.titleOrKeyword) &&
                        (if (it.kind == PlanningKind.CATEGORY_RULE) ruleCommand else trustCommand).containsMatchIn(prompt)
                }
            }
        }
    }
}

private fun groundTransaction(
    proposal: FinancialProposal.Transaction,
    text: String,
    writtenAction: TransactionAction?,
    directory: AutomationDirectory,
    fallback: FinancialProposal.Transaction?,
): FinancialProposal.Transaction? {
    val action = writtenAction ?: fallback?.action ?: return null
    if (proposal.action != action) return null
    val person = proposal.counterparty?.takeIf { text.mentions(it) }
    val auxiliary = when (action) {
        TransactionAction.TRANSFER -> feeAmount.find(text)
        TransactionAction.SPLIT_EXPENSE -> person?.let {
            Regex("""(?i)(?<![\p{L}\d])${Regex.escape(it)}(?![\p{L}\d])\s*[:=]?\s*$idrAmount""").find(text)
        }
        else -> null
    }
    val amount = singleAmount(auxiliary?.let { text.removeRange(it.range) } ?: text) ?: return null
    val fee = auxiliary?.roleAmount()?.takeIf { action == TransactionAction.TRANSFER } ?: 0L
    val lent = auxiliary?.roleAmount()?.takeIf { action == TransactionAction.SPLIT_EXPENSE } ?: 0L
    if (amount != proposal.amount || fee > Long.MAX_VALUE - amount || lent > amount) return null
    val wallet = if (action == TransactionAction.TRANSFER) fallback?.walletId else directory.spokenWallet(text)
    val categoryType = if (action == TransactionAction.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
    val category = directory.categories.singleOrNull { !it.isSystem && it.type == categoryType && text.mentions(it.name) }?.id
        ?: everydayExpenseCategory(text, directory).takeIf { categoryType == CategoryType.EXPENSE }
    return proposal.copy(
        walletId = wallet, toWalletId = fallback?.toWalletId.takeIf { action == TransactionAction.TRANSFER },
        pocketId = directory.pockets.singleOrNull { text.mentions(it.details.name) }?.id.takeIf { action == TransactionAction.SAVINGS_TOPUP },
        categoryId = category, adminFee = fee, lentAmount = lent, counterparty = person,
        merchant = proposal.merchant?.takeIf { text.mentions(it) } ?: fallback?.merchant,
        note = proposal.note?.takeIf { text.mentions(it) } ?: fallback?.note,
        direction = proposal.direction?.takeIf { direction ->
            when (direction) {
                DebtDirection.LEND -> lendCommand.containsMatchIn(text)
                DebtDirection.BORROW -> borrowCommand.containsMatchIn(text)
            }
        },
    )
}

private fun requestedPeriod(prompt: String) = when {
    "hari ini" in prompt || "today" in prompt -> FinancialPeriod.TODAY
    "minggu ini" in prompt || "this week" in prompt -> FinancialPeriod.THIS_WEEK
    "bulan ini" in prompt || "this month" in prompt -> FinancialPeriod.THIS_MONTH
    else -> FinancialPeriod.THIS_CYCLE
}

private fun requestedBudgetCycle(prompt: String) = when {
    "mingguan" in prompt || "weekly" in prompt -> PlanningCycle.WEEKLY
    "bulanan" in prompt || "monthly" in prompt -> PlanningCycle.MONTHLY
    "sekali" in prompt || "one-time" in prompt -> PlanningCycle.ONE_TIME
    else -> PlanningCycle.PAYDAY
}

private fun transactionIntent(text: String): TransactionAction? = when {
    splitCommand.containsMatchIn(text) -> TransactionAction.SPLIT_EXPENSE
    repayCommand.containsMatchIn(text) -> TransactionAction.DEBT_REPAYMENT
    lendCommand.containsMatchIn(text) || borrowCommand.containsMatchIn(text) -> TransactionAction.DEBT
    savingCommand.containsMatchIn(text) -> TransactionAction.SAVINGS_TOPUP
    transferCommand.containsMatchIn(text) -> TransactionAction.TRANSFER
    incomeCommand.containsMatchIn(text) -> TransactionAction.INCOME
    expenseCommand.containsMatchIn(text) -> TransactionAction.EXPENSE
    else -> null
}

private fun String.mentions(value: String) =
    value.isNotBlank() && Regex("""(?i)(?<![\p{L}\d])${Regex.escape(value)}(?![\p{L}\d])""").containsMatchIn(this)

private fun singleAmount(text: String) = numericValues(text).singleOrNull()?.takeIf { it > 0 }

private fun MatchResult.roleAmount() = ReceiptParserEngine.normalizeIdr(groupValues[1], monetaryRow = true)

internal fun categoryBudget(proposal: FinancialProposal.Plan, today: kotlinx.datetime.LocalDate, rule: PaydayRule): Budget {
    val schedule = when (proposal.cycle) {
        PlanningCycle.MONTHLY -> BudgetSchedule.Repeated(today, CycleFrequency.MONTHLY)
        PlanningCycle.WEEKLY -> BudgetSchedule.Repeated(today, CycleFrequency.WEEKLY)
        PlanningCycle.PAYDAY -> BudgetSchedule.Repeated(PaydayCycleEngine.cycleFor(today, rule).start, CycleFrequency.PAYDAY, paydayRule = rule)
        PlanningCycle.ONE_TIME -> BudgetSchedule.OneTime.from(today, OneTimeDuration.MONTH)
    }
    return Budget(requireNotNull(proposal.categoryId), schedule, BudgetTerms(proposal.amountLimit))
}

internal fun FinancialProposal.Transaction.transactionDetailsOrNull(at: kotlin.time.Instant): TransactionDetails? {
    val type = when (action) {
        TransactionAction.EXPENSE, TransactionAction.SPLIT_EXPENSE -> TransactionType.EXPENSE
        TransactionAction.INCOME -> TransactionType.INCOME
        TransactionAction.TRANSFER -> TransactionType.TRANSFER
        else -> return null
    }
    val account = walletId ?: return null
    if (amount <= 0L) return null
    val transfer = type == TransactionType.TRANSFER
    val fee = if (transfer) adminFee else 0L
    if (transfer && (toWalletId == null || toWalletId == account || fee < 0L || fee > Long.MAX_VALUE - amount)) return null
    if (!transfer && categoryId == null) return null
    return TransactionDetails(type, amount, account,
        toAccountId = toWalletId.takeIf { transfer },
        categoryId = categoryId.takeUnless { transfer }, transactionAt = at,
        adminFee = fee, note = note, title = merchant)
}

private val writeCommand = Regex("""^(?:catat|buat|bayar|cicil|transfer|pinjam|nabung|beli|jajan|isi|kirim|terima|simpan)\b""")
private val splitCommand = Regex("""\b(?:patungan|split|talangan|talangin)\b""", RegexOption.IGNORE_CASE)
private val repayCommand = Regex("""\b(?:bayar (?:utang|hutang)|cicil (?:utang|hutang)|repay(?:ment)?)\b""", RegexOption.IGNORE_CASE)
private val lendCommand = Regex("""\b(?:pinjamkan|meminjamkan|lend|lent)\b""", RegexOption.IGNORE_CASE)
private val borrowCommand = Regex("""\b(?:pinjam|meminjam|borrow)\b""", RegexOption.IGNORE_CASE)
private val savingCommand = Regex("""\b(?:nabung|tabung|top up (?:savings|tabungan))\b""")
private val transferCommand = Regex("""\b(?:transfer|kirim|send)\b""")
private val incomeCommand = Regex("""\b(?:gaji|terima|pemasukan|income|salary|received)\b""")
private val expenseCommand = Regex("""\b(?:belanja|beli|jajan|makan|bayar|spent|buy|expense)\b""")
private val budgetCommand = Regex("""\b(?:buat|atur|set|create|add)\b.*\b(?:budget|anggaran)\b""")
private val ruleCommand = Regex("""\b(?:aturan|rule)\b""")
private val trustCommand = Regex("""\b(?:auto[ -]?post|auto[ -]?save|simpan otomatis)\b""")
private const val idrAmount = """(?:rp\.?\s*|idr\s*)?([0-9]+(?:[.,][0-9]+)*)(?![\p{L}\d]|[.,]\d)"""
private val feeAmount = Regex("""\b(?:admin(?: fee)?|biaya(?: admin)?|fee)\b\s*[:=]?\s*$idrAmount""", RegexOption.IGNORE_CASE)
private val numericEvidence = Regex("""(?<![\p{L}\d])(-?)\s*(?:rp\.?\s*|idr\s*)?(-?)\d+(?:[.,]\d+)*(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
internal fun financialNumbers(text: String): Set<Long> = numericValues(text).filterNotNull().toSet()

private fun numericValues(text: String): List<Long?> = numericEvidence.findAll(SpokenIndonesianNormalizer.normalize(text))
    .map { match ->
        val raw = match.value.trim()
        val negative = raw.startsWith('-') || raw.any { it == '-' }
        ReceiptParserEngine.normalizeIdr(raw.replace("-", ""), monetaryRow = true)?.let { if (negative) -it else it }
    }.toList()
