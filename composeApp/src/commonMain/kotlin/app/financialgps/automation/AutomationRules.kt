package app.financialgps.automation

import app.financialgps.domain.AccountMatcher
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.RecurringItem
import app.financialgps.domain.RecurringMode
import app.financialgps.domain.RecurringStatus
import app.financialgps.domain.OccurrenceStatus
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.domain.TransactionType
import app.financialgps.receipts.OcrTextLine
import app.financialgps.receipts.ReceiptParserEngine
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import okio.ByteString.Companion.encodeUtf8
import kotlin.math.abs
import kotlin.time.Instant

internal const val REPLAY_WINDOW_MS = 120_000L
internal const val TRANSFER_WINDOW_MS = 300_000L
internal const val RECURRING_WINDOW_MS = 86_400_000L
internal val transferFees = setOf(0L, 1_000L, 2_500L, 6_500L)
internal const val notificationTransferReview = "Check whether this was a transfer between your wallets"
private val disallowedAlert = Regex("""\b(?:otp|kode verifikasi|verification code|promo|penawaran|cashback hingga|gagal|failed|dibatalkan|canceled|cancelled|expired|pending|menunggu pembayaran|sedang diproses|processing|tagihan siap|tagihan tersedia|tagihan jatuh tempo|bill due|pesanan dikirim|shipped)\b""", RegexOption.IGNORE_CASE)
private val refundAlert = Regex("""\b(?:refund|reversal|pengembalian dana|dana dikembalikan|cashback)\b""", RegexOption.IGNORE_CASE)
private val billAvailability = Regex("""\b(?:tagihan|statement available|payment due)\b""", RegexOption.IGNORE_CASE)
private val completedMovement = Regex("""\b(?:berhasil|success(?:ful)?|completed|pembayaran qris|transfer keluar|transfer masuk|dana masuk|uang masuk|terima dana)\b""", RegexOption.IGNORE_CASE)
private val topUpAlert = Regex("""\b(?:top[ -]?up|isi saldo)\b""", RegexOption.IGNORE_CASE)
private val creditCardAlert = Regex("""\b(?:kartu kredit|credit card)\b""", RegexOption.IGNORE_CASE)
private val cardPurchase = Regex("""\b(?:beli|pembelian|belanja|purchase)\b""", RegexOption.IGNORE_CASE)
private val moneyIndicator = Regex("""(?i)\b(?:rp\.?|idr)\s*[0-9o]""")
private val foreignMoney = Regex("""(?i)\b(?:usd|sgd|myr|aud|eur|gbp|jpy|cny|hkd)\s*[0-9]""")
private val digitMistake = Regex("""(?i)(\b(?:rp\.?|idr)\s*)([0-9o][0-9o.,]*)""")
private val movement = Regex("""\b(?:transfer|trf|bi[ -]?fast|beli|bayar|pembayaran|debit|kredit|top[ -]?up|penerimaan|masuk|keluar|terima|belanja|pembelian|purchase|payment|qris|pinjam|talangin|nabung)\b""", RegexOption.IGNORE_CASE)
private val rawIncome = Regex("""\b(?:transfer masuk|trf masuk|dana masuk|uang masuk|gaji|terima|diterima|kredit|income|refund)\b""", RegexOption.IGNORE_CASE)
private val rawTransfer = Regex("""(?i)\b(?:transfer|trf|kirim)\b.*?\bdari\s+(.+?)\s+ke\s+(.+?)(?=\s+(?:admin|sebesar|rp\b|idr\b|\d)|[\n,;]|$)""")
private val merchantMention = Regex("""(?i)\b(?:di|merchant)\s+([\p{L}][\p{L}\d .&'-]{1,90})(?=\n|[;,]|$)""")
private val spokenAmount = Regex("""(?<![\w.])\d+(?![\w.])""")
private val spokenFee = Regex("""(?i)\badmin(?: fee)?\s+(\d+)\b""")

internal fun automationHash(seed: String, amount: Long, bucket: Long) =
    "$seed\u001f$amount\u001f$bucket".encodeUtf8().sha256().hex()

internal fun merchantKey(name: String?) = name?.let(SmartCategorizationEngine::normalizeKeyword)
    ?.trim()?.takeIf { it.length >= 2 && it.any(Char::isLetter) }

internal sealed interface AutomationPostingDecision {
    data class Duplicate(val reason: String) : AutomationPostingDecision
    data object NeedsReview : AutomationPostingDecision
    data object ReadyToPost : AutomationPostingDecision
}

internal fun decideAutomationPosting(
    settings: AutomationSettings,
    draft: StagingDraft,
    complete: Boolean,
    requested: Boolean,
    token: String?,
    trustedMerchant: Boolean,
    voiceConfirmed: Boolean,
    allowAutomatic: Boolean,
    duplicateReason: String?,
    requestId: String? = null,
): AutomationPostingDecision = when {
    duplicateReason != null -> AutomationPostingDecision.Duplicate(duplicateReason)
    allowAutomatic && canAutoPost(settings, draft, complete, requested, token, trustedMerchant, voiceConfirmed, requestId) ->
        AutomationPostingDecision.ReadyToPost
    else -> AutomationPostingDecision.NeedsReview
}

internal fun canAutoPost(
    settings: AutomationSettings, draft: StagingDraft, complete: Boolean,
    requested: Boolean, token: String?, trustedMerchant: Boolean, voiceConfirmed: Boolean,
    requestId: String? = null,
): Boolean {
    if (!complete || draft.reviewReason != null || draft.tier == ClassifierTier.LOCAL_SLM || !settings.permits(draft.amount)) return false
    return when (draft.source) {
        AutomationSource.URI_TX, AutomationSource.URI_TEMPLATE ->
            requested && settings.accepts(token) && validAutomationRequestId(requestId)
        AutomationSource.URI_INGEST -> (!requested || settings.accepts(token) && validAutomationRequestId(requestId)) &&
            trustedMerchant && draft.confidence >= 0.90
        AutomationSource.VOICE -> voiceConfirmed && settings.voiceAutoConfirm && draft.confidence >= 0.90
        AutomationSource.NOTIFICATION, AutomationSource.OCR_SHARE -> false
    }
}

private val transferReference = Regex(
    """(?i)\b(?:rrn|ref(?:erensi|erence)?|id transaksi|no\.?\s*trx)\s*[:#-]?\s*([a-z0-9][a-z0-9-]{5,39})\b""",
)
private val transferAccount = Regex(
    """(?im)\b(?:rekening(?:\s+(?:asal|tujuan))?|nomor tujuan|dari|ke|from|to)\s*[:#-]?\s*([0-9*xX•●][0-9*xX•● .-]{3,31})""",
)
private val transferHolder = Regex("""(?im)\b(?:a\.?\s*n\.?|nama (?:penerima|pengirim)|account holder)\s*[:#-]?\s*([^\r\n]+)""")

private val savedReference = Regex("""(?m)^reference-sha256 ([a-f0-9]{64})$""")

internal fun StagingDraft.transactionReferences(): Set<String> = buildSet {
    for (match in savedReference.findAll(raw)) add(match.groupValues[1])
    for (match in transferReference.findAll(raw)) {
        val normalized = match.groupValues[1].lowercase().replace("-", "")
        if (normalized.any(Char::isDigit)) add(normalized.encodeUtf8().sha256().hex())
    }
}

internal fun StagingDraft.isUnclassifiedRefund(): Boolean = source == AutomationSource.NOTIFICATION && refundAlert.containsMatchIn(raw)

private fun StagingDraft.namesAccount(id: Long, directory: AutomationDirectory): Boolean {
    val accounts = directory.activeWallets.map(AutomationWallet::account)
    val holder = transferHolder.find(raw)?.groupValues?.get(1)?.trim()
    return transferAccount.findAll(raw).any { match ->
        AccountMatcher.match(match.groupValues[1].trim(), holder, accounts)?.id == id
    }
}

internal fun transferPair(left: StagingDraft, right: StagingDraft, directory: AutomationDirectory): StagingDraft? {
    if (left.amount <= 0 || right.amount <= 0 ||
        abs((left.eventAt - right.eventAt).inWholeMilliseconds) > TRANSFER_WINDOW_MS) return null
    val outgoing = listOf(left, right).singleOrNull { it.type == DraftType.EXPENSE } ?: return null
    val incoming = listOf(left, right).singleOrNull { it.type == DraftType.INCOME } ?: return null
    if (outgoing.from == null || incoming.to == null || outgoing.from == incoming.to || outgoing.lent > 0) return null
    val outgoingReferences = outgoing.transactionReferences()
    val incomingReferences = incoming.transactionReferences()
    val sharedReference = outgoingReferences.any { it in incomingReferences }
    if (!sharedReference && outgoingReferences.isNotEmpty() && incomingReferences.isNotEmpty()) return null
    if (!sharedReference && !outgoing.namesAccount(incoming.to, directory) && !incoming.namesAccount(outgoing.from, directory)) return null
    val fee = outgoing.amount - incoming.amount
    if (left.source == AutomationSource.NOTIFICATION || right.source == AutomationSource.NOTIFICATION) {
        if (fee < 0 || fee != outgoing.adminFee) return null
    } else if (fee !in transferFees) return null
    return left.copy(type = DraftType.TRANSFER, amount = incoming.amount, adminFee = fee,
        from = outgoing.from, to = incoming.to, category = null, merchant = outgoing.merchant ?: incoming.merchant,
        note = outgoing.note ?: incoming.note, confidence = minOf(outgoing.confidence, incoming.confidence),
        excludeFromBudget = false, pocket = null, recurring = null, occurrence = null, budget = null)
}

internal fun recurringCollision(
    draft: StagingDraft, items: List<RecurringItem>, zone: TimeZone, postedTime: (Long) -> Instant?,
): RecurringItem? {
    if (draft.amount <= 0 || draft.wallet == null) return null
    return items.asSequence().filter { (plan, occurrence) ->
        plan.installment == null && plan.status == RecurringStatus.ACTIVE && plan.type == draft.ledgerType &&
            plan.walletId == draft.wallet && plan.destinationId == draft.to.takeIf { draft.type == DraftType.TRANSFER } &&
            (occurrence.status.isOpen && plan.mode == RecurringMode.MANUAL_CONFIRM ||
                occurrence.status == OccurrenceStatus.PAID && occurrence.transactionId != null)
    }.filter { (plan, occurrence) ->
        val identified = draft.category != null && draft.category == plan.categoryId ||
            merchantKey(draft.merchant)?.let { it == merchantKey(plan.matchedRawName ?: plan.title) } == true
        val expected = occurrence.actual ?: occurrence.expected
        draft.amount == expected && (identified || draft.category == null && draft.merchant.isNullOrBlank()) ||
            plan.variable && identified && abs(draft.amount - expected) <= expected / 20
    }.mapNotNull { item ->
        val at = if (item.occurrence.status == OccurrenceStatus.PAID) {
            item.occurrence.transactionId?.let(postedTime) ?: return@mapNotNull null
        } else item.occurrence.date.atStartOfDayIn(zone)
        val distance = abs((draft.eventAt - at).inWholeMilliseconds)
        (item to distance).takeIf { distance <= RECURRING_WINDOW_MS }
    }.sortedWith(compareBy({ it.second }, { it.first.occurrence.status != OccurrenceStatus.PAID }))
        .firstOrNull()?.first
}

internal fun rawAutomationDraft(
    draft: StagingDraft, directory: AutomationDirectory, preferredWallet: Long?, zone: TimeZone,
): StagingDraft? {
    val notification = draft.source == AutomationSource.NOTIFICATION
    if (notification &&
        (disallowedAlert.containsMatchIn(draft.raw) || draft.isUnclassifiedRefund() || foreignMoney.containsMatchIn(draft.raw) ||
            billAvailability.containsMatchIn(draft.raw) && !completedMovement.containsMatchIn(draft.raw) || !moneyIndicator.containsMatchIn(draft.raw) ||
            !movement.containsMatchIn(draft.raw))) return null
    val normalized = digitMistake.replace(draft.raw) { it.groupValues[1] + it.groupValues[2].uppercase().replace('O', '0') }
    val rows = normalized.lines().filter(String::isNotBlank).take(80)
    val lines = rows.mapIndexed { index, row ->
        val scale = rows.size.coerceAtLeast(1).toFloat()
        OcrTextLine(row, 0f, index / scale, 1f, (index + 0.8f) / scale)
    }
    val active = directory.activeWallets.map(AutomationWallet::account)
    val parsed = ReceiptParserEngine.parse(lines, active, directory.categories, zone = zone, now = draft.eventAt)
    val voice = draft.source == AutomationSource.VOICE
    val spoken = if (voice) normalized else ""
    val route = rawTransfer.find(spoken)
    val voiceFrom = route?.groupValues?.get(1)?.trim()?.let { directory.resolveWallet(null, it, it) }
    val voiceTo = route?.groupValues?.get(2)?.trim()?.let { directory.resolveWallet(null, it, it) }
    val namedWallet = directory.spokenWallet(spoken)
    val pocket = directory.pockets.singleOrNull { spoken.contains(it.details.name, ignoreCase = true) }
    val creditCard = notification && creditCardAlert.containsMatchIn(normalized)
    val cardSettlement = creditCard && !cardPurchase.containsMatchIn(normalized)
    val type = when {
        voice && pocket != null && Regex("(?i)\\b(nabung|isi|top up)\\b").containsMatchIn(spoken) -> DraftType.SAVINGS_TOPUP
        voice && route != null -> DraftType.TRANSFER
        parsed.matchedInternal -> DraftType.TRANSFER
        cardSettlement -> DraftType.TRANSFER
        creditCard -> DraftType.EXPENSE
        rawIncome.containsMatchIn(normalized) -> DraftType.INCOME
        notification && parsed.type == TransactionType.TRANSFER &&
            parsed.toAccountId == null -> DraftType.EXPENSE
        else -> DraftType.valueOf(parsed.type.name)
    }
    val mappedWallet = directory.wallet(preferredWallet)?.id
    val ambiguousWallet = notification && mappedWallet != null && parsed.accountId != null && mappedWallet != parsed.accountId
    val wallet = if (ambiguousWallet || (cardSettlement && !parsed.matchedInternal)) null
        else mappedWallet ?: parsed.accountId ?: namedWallet
    val fee = when {
        type == DraftType.TRANSFER -> spokenFee.find(spoken)?.groupValues?.get(1)?.toLongOrNull() ?: parsed.adminFee
        notification && type == DraftType.EXPENSE && parsed.type == TransactionType.TRANSFER -> parsed.adminFee
        else -> 0L
    }
    val principal = parsed.amount ?: spokenAmount.find(spoken)?.value?.toLongOrNull() ?: 0L
    val amount = if (type == DraftType.EXPENSE && parsed.type == TransactionType.TRANSFER &&
        principal <= Long.MAX_VALUE - parsed.adminFee) principal + parsed.adminFee else principal
    val merchant = parsed.title ?: merchantMention.find(normalized)?.groupValues?.get(1)?.trim()
    val reviewReason = if (notification) when {
        parsed.warning != null -> parsed.warning
        ambiguousWallet -> "Check which wallet made this payment"
        cardSettlement && !parsed.matchedInternal -> "Choose the funding wallet and the credit card"
        topUpAlert.containsMatchIn(normalized) && !parsed.matchedInternal -> notificationTransferReview
        parsed.type == TransactionType.TRANSFER && type != DraftType.TRANSFER && type != DraftType.INCOME -> notificationTransferReview
        !completedMovement.containsMatchIn(normalized) -> "Check whether this payment completed"
        else -> null
    } else null
    return draft.copy(type = type, amount = amount, adminFee = fee, pocket = pocket?.id,
        from = if (type == DraftType.INCOME) null else voiceFrom ?: wallet,
        to = when {
            type == DraftType.INCOME -> wallet
            cardSettlement && !parsed.matchedInternal -> mappedWallet?.takeIf { directory.wallet(it)?.details?.group == AccountGroup.CREDIT_CARD }
            else -> voiceTo ?: parsed.toAccountId
        },
        category = parsed.categoryId, eventAt = parsed.at, merchant = merchant,
        note = parsed.note.ifBlank { normalized.take(200) },
        reviewReason = reviewReason,
        confidence = when {
            parsed.warning != null || amount <= 0L -> 0.0
            parsed.matchedInternal || voice && wallet != null -> 0.90
            wallet != null -> 0.85
            else -> 0.60
        })
}

internal fun AutomationDirectory.spokenWallet(text: String): Long? {
    if (text.isBlank()) return null
    val accounts = activeWallets.map(AutomationWallet::account)
    val named = accounts.filter {
        Regex("""(?i)(?<![\p{L}\d])${Regex.escape(it.details.name)}(?![\p{L}\d])""").containsMatchIn(text)
    }
    if (named.isNotEmpty()) return named.singleOrNull()?.id
    return accounts.singleOrNull { it.details.group == AccountGroup.CASH && cashWalletWord.containsMatchIn(text) }?.id
}

private val cashWalletWord = Regex("""\b(?:tunai|cash|kontan)\b""", RegexOption.IGNORE_CASE)

internal fun String?.debtDirection(): DebtDirection? =
    DebtDirection.entries.firstOrNull { it.name.equals(this, ignoreCase = true) }

private val everydayFood = Regex("""\b(?:jajan|es teh|kopi|makan|minum|bakso|nasi)\b""", RegexOption.IGNORE_CASE)
private val everydayTransport = Regex("""\b(?:bensin|parkir|ojol|grab|gojek)\b""", RegexOption.IGNORE_CASE)

internal fun everydayExpenseCategory(text: String, directory: AutomationDirectory): Long? {
    val names = when {
        everydayTransport.containsMatchIn(text) -> Regex("""\b(?:transport\w*|fuel|bensin)\b""")
        everydayFood.containsMatchIn(text) -> Regex("""\b(?:food|dining|makan\w*|minum\w*|kuliner)\b""")
        else -> return null
    }
    return directory.categories.firstOrNull {
        it.type == app.financialgps.domain.CategoryType.EXPENSE && !it.isSystem && names.containsMatchIn(it.name.lowercase())
    }?.id
}
