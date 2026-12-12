package app.financialgps.receipts

import app.financialgps.automation.AutomationDirectory
import app.financialgps.automation.AutomationToolCatalog
import app.financialgps.automation.FinancialProposal
import app.financialgps.automation.LocalSlmEngine
import app.financialgps.domain.TransactionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun supplementReceipt(
    parsed: ParsedReceipt,
    lines: List<OcrTextLine>,
    directory: AutomationDirectory,
    model: LocalSlmEngine,
): ParsedReceipt {
    if (!model.isSupported || lines.isEmpty() || (parsed.warning == null && parsed.amount != null &&
            parsed.merchantName != null && (parsed.type != TransactionType.TRANSFER || parsed.toAccountId != null))) {
        return parsed
    }
    val catalog = AutomationToolCatalog(directory)
    val text = lines.joinToString("\n") { it.text }
    val output = try {
        withTimeoutOrNull(10_000) { model.complete(catalog.conversationPrompt(text, receipt = true), catalog.conversationGrammar(true), 10_000) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } ?: return parsed
    val proposal = catalog.parseConversation(output) as? FinancialProposal.Transaction ?: return parsed
    return mergeReceiptSuggestion(parsed, lines, directory, proposal)
}

internal fun mergeReceiptSuggestion(
    parsed: ParsedReceipt,
    lines: List<OcrTextLine>,
    directory: AutomationDirectory,
    proposal: FinancialProposal.Transaction,
): ParsedReceipt {
    val proposedType = TransactionType.entries.firstOrNull { it.name == proposal.action.name } ?: return parsed
    val evidence = ReceiptParserEngine.monetaryEvidence(lines)
    val amount = parsed.amount ?: proposal.amount.takeIf { it in evidence }
    val from = parsed.accountId ?: proposal.walletId
    val to = (parsed.toAccountId ?: proposal.toWalletId).takeIf { it != from }
    val type = when {
        parsed.matchedInternal -> TransactionType.TRANSFER
        proposedType == TransactionType.TRANSFER && to != null -> TransactionType.TRANSFER
        parsed.type == TransactionType.TRANSFER -> parsed.type
        else -> proposedType
    }
    val category = (parsed.categoryId ?: proposal.categoryId).takeIf { type != TransactionType.TRANSFER &&
        directory.categories.any { category -> category.id == it && category.type.name == type.name } }
    val fee = if (type == TransactionType.TRANSFER) parsed.adminFee.takeIf { it > 0 }
        ?: proposal.adminFee.takeIf { it in evidence && amount != null && it <= Long.MAX_VALUE - amount } ?: 0L else 0L
    val merchant = parsed.merchantName ?: proposal.merchant
    return parsed.copy(
        type = type, amount = amount, adminFee = fee, accountId = from,
        toAccountId = to.takeIf { type == TransactionType.TRANSFER }, categoryId = category,
        merchantName = merchant, title = parsed.title ?: merchant, note = parsed.note.ifBlank { proposal.note.orEmpty() },
        matchedInternal = type == TransactionType.TRANSFER && from != null && to != null,
        externalAccountKey = parsed.externalAccountKey.takeUnless { type == TransactionType.TRANSFER && to != null },
    )
}
