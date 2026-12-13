package app.financialgps.receipts

import app.financialgps.automation.AutomationDirectory
import app.financialgps.automation.AutomationToolCatalog
import app.financialgps.automation.FinancialProposal
import app.financialgps.automation.LocalSlmEngine
import app.financialgps.domain.AccountMatcher
import app.financialgps.domain.MerchantLexicon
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
    val rows = ReceiptParserEngine.reconstructRows(lines).map { row -> row.joinToString(" ") { it.text.trim() } }
    val (source, destination) = ReceiptContent.parties(rows)
    fun wallet(party: ReceiptParty): Long? = if (party.number != null) {
        AccountMatcher.match(party.number, party.holder, directory.activeWallets.map { it.account })?.id
    } else {
        directory.resolveWallet(null, party.holder, null)
    }
    val proposedSource = proposal.walletId?.takeIf { it == wallet(source) }
    val proposedDestination = proposal.toWalletId?.takeIf { it == wallet(destination) }
    val type = if (parsed.type == TransactionType.EXPENSE && proposedType == TransactionType.TRANSFER &&
        proposedDestination != null && (parsed.accountId ?: proposedSource)?.let { it != proposedDestination } == true &&
        !parsed.hasRetailItems && parsed.externalAccountKey == null) TransactionType.TRANSFER else parsed.type
    val from = parsed.accountId ?: proposal.walletId?.takeIf {
        proposedType == type && it == wallet(if (type == TransactionType.INCOME) destination else source)
    }
    val to = (parsed.toAccountId ?: proposedDestination.takeIf { proposedType == type }).takeIf { it != from }
    val (principal, labeledFee) = ReceiptParserEngine.monetaryEvidence(rows, type)
    val amount = parsed.amount.takeIf { type == parsed.type }
        ?: proposal.amount.takeIf { proposedType == type && it == principal }
    val merchantEvidence = listOfNotNull(destination.holder) + rows.mapNotNull { merchantLabel.find(it)?.groupValues?.get(1)?.trim() }
    val merchant = parsed.merchantName ?: proposal.merchant?.takeIf { name -> merchantEvidence.any { it.equals(name, ignoreCase = true) } }
    val suggestedCategory = merchant?.let { MerchantLexicon.match(it)?.resolve(directory.categories)?.id }
    val category = (parsed.categoryId ?: proposal.categoryId?.takeIf { it == suggestedCategory }).takeIf {
        type != TransactionType.TRANSFER &&
        directory.categories.any { category -> category.id == it && category.type.name == type.name } }
    val fee = if (type == TransactionType.TRANSFER) parsed.adminFee.takeIf { it > 0 }
        ?: proposal.adminFee.takeIf { proposedType == type && it == labeledFee && amount != null && it <= Long.MAX_VALUE - amount }
        ?: 0L else 0L
    val evidenceNote = ReceiptContent.explicitNote(rows)
    val note = parsed.note.ifBlank { proposal.note?.takeIf { it == evidenceNote }.orEmpty() }
    return parsed.copy(
        type = type, amount = amount, adminFee = fee, accountId = from,
        toAccountId = to.takeIf { type == TransactionType.TRANSFER }, categoryId = category,
        merchantName = merchant, title = parsed.title ?: merchant, note = note,
        matchedInternal = type == TransactionType.TRANSFER && from != null && to != null,
        externalAccountKey = parsed.externalAccountKey.takeUnless { type == TransactionType.TRANSFER && to != null },
    )
}

private val merchantLabel = Regex("""(?i)^\s*(?:merchant|nama toko|toko)\s*:\s*(.+)$""")
