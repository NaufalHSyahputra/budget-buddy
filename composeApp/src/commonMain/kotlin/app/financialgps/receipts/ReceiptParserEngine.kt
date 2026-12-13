package app.financialgps.receipts

import app.financialgps.domain.Account
import app.financialgps.domain.AccountMatcher
import app.financialgps.domain.AccountNumberNormalizer
import app.financialgps.domain.Category
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.MerchantLexicon
import app.financialgps.domain.TransactionType
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Instant

internal data class ParsedReceipt(
    val type: TransactionType,
    val amount: Long?,
    val adminFee: Long,
    val institution: String?,
    val isQris: Boolean,
    val warning: String?,
    val merchantName: String?,
    val accountId: Long?,
    val toAccountId: Long?,
    val categoryId: Long?,
    val at: Instant,
    val historicalCategoryId: Long? = null,
    val title: String? = merchantName,
    val note: String = "",
    val hasRetailItems: Boolean = false,
    val matchedInternal: Boolean = false,
    val externalAccountKey: String? = null,
    val rememberedCategoryId: Long? = null,
)

internal object ReceiptParserEngine {
    private val principalLabel = Regex("""\b(?:nominal|jumlah transfer|nilai transaksi|subtotal|sub total)\b""", RegexOption.IGNORE_CASE)
    private val posTotal = Regex("""^\s*(?:total belanja|total bayar|total)\b(?=\s*(?:$|[:=]|[0-9]|rp\.?\s*\d|idr\s*\d))""", RegexOption.IGNORE_CASE)
    private val channelFee = Regex("""^\s*(?:bi[\s-]*fast|rtol)\b[\s:–-]*(?=rp\b|idr\b|rp\d)""", RegexOption.IGNORE_CASE)
    private val feeLabel = Regex("""\b(?:biaya admin(?:istrasi)?|biaya transaksi|biaya layanan|admin fee)\b""", RegexOption.IGNORE_CASE)
    private val totalLabel = Regex("""\b(?:grand total|total bayar|total pembayaran|total transfer|total transaksi|total)\b""", RegexOption.IGNORE_CASE)
    private val otherMoneyLabel = Regex("""\b(?:harga|jumlah bayar|amount|payment amount|tagihan)\b""", RegexOption.IGNORE_CASE)
    private val nonMonetaryLabel = Regex("""\b(?:rekening|ref(?:erensi|erence)?|rrn|id transaksi|nomor|no[.]?\s+(?:va|trx)|tanggal|waktu|jam|saldo|kembalian|kode)\b""", RegexOption.IGNORE_CASE)
    private val currencyPrefix = Regex("""^(?:rp\.?|idr)\s*(?=\d)""", RegexOption.IGNORE_CASE)
    // Columns and thousands marks can contain incidental spacing from the OCR engine.
    private val moneyCandidate = Regex("""(?<![\p{L}\d.,/])(?:rp\.?\s*|idr\s*)?\d+(?:\s*[.,]\s*\d+)*(?:\s*,\s*-)?(?![\p{L}\d.,/])""", RegexOption.IGNORE_CASE)
    private val groupedInteger = Regex("""\d{1,3}(?:[.,]\d{3})+""")
    private val companyHeader = Regex("""^\s*(?:PT|CV)[.\s]+\p{L}""", RegexOption.IGNORE_CASE)
    private val taggedName = Regex("""^\s*(?:nama merchant|nama toko|merchant(?: name)?|toko|dibayar ke|kepada|nama penerima|penerima|tujuan)\s*(?:[:\-]\s*)?(.*)$""", RegexOption.IGNORE_CASE)
    private val income = Regex("""\b(?:transfer masuk|dana masuk|uang masuk|terima dana|kredit|cashback|refund)\b""", RegexOption.IGNORE_CASE)
    private val transfer = Regex("""\b(?:transfer|bi[\s-]*fast|rtol|top[\s-]*up|isi saldo|virtual account)\b""", RegexOption.IGNORE_CASE)
    private val retailPayment = Regex("""^\s*(?:qris|debit|gopay|ovo|dana|shopeepay|payment|bayar|pembayaran)\b""", RegexOption.IGNORE_CASE)
    private val channelTopUp = Regex("""\b(?:top[ -]*up|isi saldo)\b""", RegexOption.IGNORE_CASE)
    private val sourceApp = Regex("""\b(?:mybca|livin|brimo|wondr)\b""", RegexOption.IGNORE_CASE)
    private val qris = Regex("""\bqris\b""", RegexOption.IGNORE_CASE)
    private val statuses = listOf(
        "Menunggu Pembayaran" to "Awaiting payment", "Dibatalkan" to "Canceled",
        "Expired" to "Expired", "Pending" to "Pending", "Gagal" to "Failed",
    )
    private val institutions = listOf(
        "BCA Mobile" to listOf("mybca", "bca mobile", "bca"),
        "Mandiri" to listOf("livin", "mandiri"),
        "BRI" to listOf("brimo", "bri"),
        "BNI" to listOf("wondr", "bni"),
        "SeaBank" to listOf("seabank", "sea bank"),
        "Jago" to listOf("bank jago", "jago"),
        "Blu" to listOf("blu"),
        "GoPay" to listOf("gopay", "go pay"),
        "OVO" to listOf("ovo"),
        "DANA" to listOf("dana"),
        "ShopeePay" to listOf("shopeepay", "shopee pay"),
    )

    fun reconstructRows(lines: List<OcrTextLine>): List<List<OcrTextLine>> {
        val valid = lines.filter { it.text.isNotBlank() && it.bottom > it.top && it.top.isFinite() && it.bottom.isFinite() }
        if (valid.isEmpty()) return emptyList()
        val heights = valid.map { it.bottom - it.top }.sorted()
        val median = (heights[(heights.size - 1) / 2] + heights[heights.size / 2]) / 2f
        val tolerance = median * 0.6f
        val rows = mutableListOf<MutableList<OcrTextLine>>()
        var rowCenter = 0f
        for (line in valid.sortedBy { (it.top + it.bottom) / 2f }) {
            val cy = (line.top + line.bottom) / 2f
            val row = rows.lastOrNull()
            if (row == null || abs(cy - rowCenter) > tolerance) {
                rows.add(mutableListOf(line))
                rowCenter = cy
            } else {
                row.add(line)
                rowCenter += (cy - rowCenter) / row.size
            }
        }
        return rows.map { row -> row.sortedBy(OcrTextLine::left) }
    }

    fun normalizeIdr(value: String, monetaryRow: Boolean = false): Long? {
        val raw = value.trim()
        val prefixed = currencyPrefix.containsMatchIn(raw)
        val number = raw.replace(currencyPrefix, "").filterNot(Char::isWhitespace)
        if (number.isEmpty() || number.any { it !in '0'..'9' && it !in ".,-" }) return null
        val integer = when {
            number.endsWith(",00") -> number.dropLast(3)
            number.endsWith(",-") -> number.dropLast(2)
            number.endsWith(".00") -> number.dropLast(3)
            else -> number
        }
        if (!integer.all { it in '0'..'9' } && !groupedInteger.matches(integer)) return null
        val digits = integer.filter { it in '0'..'9' }
        if (!prefixed && !monetaryRow && digits.length >= 10) return null
        return digits.toLongOrNull()
    }

    fun parse(
        lines: List<OcrTextLine>,
        accounts: List<Account> = emptyList(),
        categories: List<Category> = emptyList(),
        history: List<LedgerEntry> = emptyList(),
        zone: TimeZone = TimeZone.currentSystemDefault(),
        now: Instant = Clock.System.now(),
    ): ParsedReceipt {
        val rows = reconstructRows(lines).map { row -> row.joinToString(" ") { it.text.trim() } }
        val fullText = rows.joinToString("\n")
        val headerFooter = rows.take(5) + rows.takeLast(3)
        val detected = headerFooter.firstNotNullOfOrNull { row ->
            institutions.firstOrNull { (_, aliases) ->
                aliases.any { alias ->
                    containsWords(row, alias) &&
                        (alias != "dana" || !Regex("""\b(?:dana masuk|terima dana|sumber dana)\b""", RegexOption.IGNORE_CASE).containsMatchIn(row))
                }
            }
        }
        val viaQris = qris.containsMatchIn(fullText)
        val institution = detected?.first ?: "QRIS".takeIf { viaQris }
        val active = accounts.filterNot(Account::isArchived)
        val retail = ReceiptContent.retailTitle(rows)
        val (sourceParty, destinationParty) = if (retail == null) ReceiptContent.parties(rows) else ReceiptParty(null, null) to ReceiptParty(null, null)
        val incoming = income.containsMatchIn(fullText) && retail == null
        val matchedDestination = destinationParty.number?.let { AccountMatcher.match(it, destinationParty.holder, active)?.id }
        val external = destinationParty.externalKey.takeIf { matchedDestination == null && !incoming }
        val retailerPayment = if (retail == null) null else rows.asReversed().firstNotNullOfOrNull { row ->
            if (!retailPayment.containsMatchIn(row)) return@firstNotNullOfOrNull null
            val aliases = institutions.firstOrNull { (_, names) -> names.any { containsWords(row, it) } }?.second
            findAccount(active, aliases ?: listOf("QRIS").takeIf { qris.containsMatchIn(row) }.orEmpty())
        }
        val recipient = if (retail == null) destinationParty.holder ?: findName(rows) else null
        val matchedSource = sourceParty.number?.let { AccountMatcher.match(it, sourceParty.holder, active)?.id }
        val institutionWallet = findAccount(active.filterNot { it.id == matchedDestination },
            detected?.second ?: listOfNotNull(institution))
        val from = (retailerPayment ?: matchedSource ?: institutionWallet).takeUnless { it == matchedDestination }
        val to = matchedDestination ?: recipient?.takeIf { destinationParty.number == null }?.let {
            findAccount(active.filterNot { it.id == from }, listOf(it))
        }
        val type = when {
            retail != null -> TransactionType.EXPENSE
            matchedDestination != null -> TransactionType.TRANSFER
            incoming -> TransactionType.INCOME
            external != null || destinationParty.number != null -> TransactionType.EXPENSE
            transfer.containsMatchIn(fullText) || (to != null && !viaQris) -> TransactionType.TRANSFER
            else -> TransactionType.EXPENSE
        }
        val total = anchoredAmount(rows, if (retail == null) totalLabel else posTotal) {
            !principalLabel.containsMatchIn(it) && !feeLabel.containsMatchIn(it)
        }
        val principal = anchoredAmount(rows, principalLabel)
        val fee = if (retail != null) 0L else anchoredAmount(rows, feeLabel) ?: anchoredAmount(rows, channelFee) ?: 0L
        val other = anchoredAmount(rows, otherMoneyLabel)
        val prefixedFallback = rows.asSequence().filterNot { feeLabel.containsMatchIn(it) || channelFee.containsMatchIn(it) || nonMonetaryLabel.containsMatchIn(it) }
            .mapNotNull { row -> amounts(row, monetaryRow = false, prefixOnly = true).lastOrNull() }.maxOrNull()
        val transferPrincipal = principal ?: total?.minus(fee)?.takeIf { total >= fee } ?: other ?: prefixedFallback
        val amount = when {
            retail != null -> total
            type == TransactionType.TRANSFER -> transferPrincipal
            else -> total ?: principal?.let { if (external != null && it <= Long.MAX_VALUE - fee) it + fee else it } ?: other ?: prefixedFallback
        }?.takeIf { it > 0 }
        val mismatch = type == TransactionType.TRANSFER && principal != null && total != null &&
            (principal > Long.MAX_VALUE - fee || principal + fee != total)
        val warning = statuses.firstOrNull { (keyword, _) -> containsWords(fullText, keyword) }?.let { (_, status) -> "$status. Check the payment before saving." }
        val merchant = recipient ?: rows.take(5).firstOrNull { row ->
            !nonMonetaryLabel.containsMatchIn(row) && !totalLabel.containsMatchIn(row) &&
                (MerchantLexicon.match(row) != null || companyHeader.containsMatchIn(row))
        }
        val explicit = ReceiptContent.explicitNote(rows)
        val retailItems = if (retail == null || explicit != null) null else ReceiptContent.items(rows)
        val channelRecipient = recipient ?: rows.firstOrNull(channelTopUp::containsMatchIn)
        val destinationInstitution = to?.let { id -> active.firstOrNull { it.id == id }?.details?.name }
            ?: institutions.firstOrNull { (_, names) ->
                names.any { name -> channelRecipient?.let { containsWords(it, name) } == true }
            }?.first?.removeSuffix(" Mobile")
        val suffix = destinationInstitution?.let { " ke $it" }.orEmpty()
        val channel = when {
            viaQris -> "Pembayaran QRIS"
            containsWords(fullText, "bi fast") || containsWords(fullText, "bifast") -> "Transfer BI-FAST$suffix"
            containsWords(fullText, "top up") || containsWords(fullText, "topup") || containsWords(fullText, "isi saldo") ->
                destinationInstitution?.let { "Top Up $it" } ?: "Top Up E-Wallet"
            containsWords(fullText, "transfer online") || containsWords(fullText, "rtol") -> "Transfer Online$suffix"
            else -> null
        }
        val note = explicit ?: retailItems ?: ReceiptContent.service(rows)
            ?: channel?.let(ReceiptContent::clean) ?: detected?.first?.let { label ->
                val sourceName = when (headerFooter.firstNotNullOfOrNull { sourceApp.find(it)?.value?.lowercase() }) {
                    "mybca" -> "myBCA"
                    "livin" -> "Livin'"
                    "brimo" -> "BRImo"
                    "wondr" -> "wondr"
                    else -> label
                }
                "Transaksi via $sourceName"
            }.orEmpty()
        val eligible = categories.filter { !it.isSystem && it.type.name == type.name }
        val title = retail ?: merchant ?: external?.let { "Recipient ${AccountNumberNormalizer.masked(it)}" }
        val historicalCategory = title?.let { historicalCategory(it, type, eligible, history) }
        val merchantCategory = if (type == TransactionType.EXPENSE) title?.let {
            MerchantLexicon.match(it)?.resolve(eligible)?.id
        } else null
        return ParsedReceipt(
            type, amount, fee.takeIf { type == TransactionType.TRANSFER && it <= Long.MAX_VALUE - (amount ?: 0L) } ?: 0L,
            institution, viaQris, warning ?: "The receipt total differs from the amount plus fee. Check both before saving.".takeIf { mismatch },
            merchant ?: retail, from, to.takeIf { type == TransactionType.TRANSFER },
            historicalCategory ?: merchantCategory, parseTimestamp(fullText, zone) ?: now, historicalCategory,
            title = title, note = note, hasRetailItems = retailItems != null, matchedInternal = matchedDestination != null,
            externalAccountKey = external,
        )
    }

    private fun anchoredAmount(rows: List<String>, anchor: Regex, accept: (String) -> Boolean = { true }): Long? =
        anchoredAmounts(rows, anchor, accept).firstOrNull()

    private fun anchoredAmounts(rows: List<String>, anchor: Regex, accept: (String) -> Boolean = { true }): Sequence<Long> =
        rows.asSequence().mapIndexedNotNull { index, row ->
            val label = anchor.find(row)?.takeIf { accept(row) } ?: return@mapIndexedNotNull null
            val tail = row.substring(label.range.last + 1)
            if (containsWords(tail, "Gratis")) return@mapIndexedNotNull 0L
            amounts(tail, monetaryRow = true).firstOrNull()?.let { return@mapIndexedNotNull it }
            // A label and its value can also be on consecutive lines.
            rows.getOrNull(index + 1)?.let { normalizeIdr(it, monetaryRow = true) }
        }

    private fun amounts(row: String, monetaryRow: Boolean, prefixOnly: Boolean = false): Sequence<Long> =
        moneyCandidate.findAll(row).mapNotNull { match ->
            val value = match.value
            if (prefixOnly && !currencyPrefix.containsMatchIn(value)) null else normalizeIdr(value, monetaryRow)
        }

    internal fun monetaryEvidence(rows: List<String>, type: TransactionType): Pair<Long?, Long?> {
        val fees = anchoredAmounts(rows, feeLabel).plus(anchoredAmounts(rows, channelFee)).toSet()
        val principals = anchoredAmounts(rows, principalLabel) { !feeLabel.containsMatchIn(it) }.toSet()
        val totals = anchoredAmounts(rows, totalLabel) {
            !principalLabel.containsMatchIn(it) && !feeLabel.containsMatchIn(it)
        }.toSet()
        val other = anchoredAmounts(rows, otherMoneyLabel).toSet()
        val candidates = when {
            type == TransactionType.TRANSFER && principals.isNotEmpty() -> principals
            type == TransactionType.TRANSFER && fees.any { it > 0 } -> other
            totals.isNotEmpty() -> totals
            principals.isNotEmpty() -> principals
            other.isNotEmpty() -> other
            else -> rows.asSequence().filterNot {
                feeLabel.containsMatchIn(it) || channelFee.containsMatchIn(it) || nonMonetaryLabel.containsMatchIn(it)
            }.flatMap { amounts(it, monetaryRow = false, prefixOnly = true) }.toSet()
        }
        return candidates.singleOrNull()?.takeIf { it > 0 } to fees.singleOrNull()
    }

    private fun findName(rows: List<String>): String? = rows.indices.firstNotNullOfOrNull { index ->
        val row = rows[index]
        val inline = taggedName.matchEntire(row)?.groupValues?.get(1)?.trim() ?: return@firstNotNullOfOrNull null
        val name = inline.ifBlank { rows.getOrNull(index + 1)?.trim().orEmpty() }
        name.takeIf {
            it.any(Char::isLetter) && !currencyPrefix.containsMatchIn(it) &&
                !nonMonetaryLabel.containsMatchIn(it) && !totalLabel.containsMatchIn(it) &&
                !it.startsWith("ID ", ignoreCase = true)
        }
    }

    private fun findAccount(accounts: List<Account>, names: List<String>): Long? {
        val normalized = names.map(::matchKey).filter { it.length >= 3 }
        return accounts.firstOrNull { matchKey(it.details.name) in normalized }?.id
            ?: accounts.firstOrNull { account -> normalized.any { containsWords(account.details.name, it) } }?.id
            ?: accounts.firstOrNull { account ->
                val name = matchKey(account.details.name)
                name.length >= 3 && normalized.any { containsWords(it, name) }
            }?.id
    }

    private fun historicalCategory(merchant: String, type: TransactionType, categories: List<Category>, history: List<LedgerEntry>): Long? {
        val key = matchKey(merchant)
        if (type == TransactionType.TRANSFER || key.length < 3) return null
        val eligible = categories.mapTo(mutableSetOf(), Category::id)
        return history.asSequence().filter {
            it.details.type == type && it.debtRole == null && it.parentTransactionId == null &&
                it.details.categoryId in eligible && it.details.rawMerchant == null
        }.filter {
            val note = matchKey((it.details.title ?: it.details.note).orEmpty())
            note.length >= 3 && (containsWords(note, key) || containsWords(key, note))
        }.maxByOrNull { it.details.transactionAt }?.details?.categoryId
    }

    private fun matchKey(input: String) = input.lowercase().replace(Regex("""[^\p{L}\d]+"""), " ").trim()
    private fun containsWords(text: String, words: String): Boolean =
        (" " + matchKey(text) + " ").contains(" " + matchKey(words) + " ")

    private val monthNames = listOf("januari", "februari", "maret", "april", "mei", "juni", "juli", "agustus", "september", "oktober", "november", "desember")
    private val namedDate = Regex("""(?<!\d)(\d{1,2})\s+([A-Za-z]{3,9})\s+(\d{4})(?:[ ,T]+(\d{1,2})[:.](\d{2})(?:[:.](\d{2}))?)?""")
    private val slashedDate = Regex("""(?<!\d)(\d{1,2})/(\d{1,2})/(\d{4})(?:[ ,T]+(\d{1,2})[:.](\d{2})(?:[:.](\d{2}))?)?""")
    private val isoDate = Regex("""(?<!\d)(\d{4})-(\d{2})-(\d{2})(?:[ ,T]+(\d{1,2})[:.](\d{2})(?:[:.](\d{2}))?)?""")

    fun parseTimestamp(text: String, zone: TimeZone): Instant? {
        val candidates = listOf(namedDate, slashedDate, isoDate).flatMap { pattern -> pattern.findAll(text).map { pattern to it }.toList() }
        return candidates.sortedBy { it.second.range.first }.firstNotNullOfOrNull { (pattern, match) ->
            val (_, first, second, third) = match.groupValues
            val (hours, minutes, seconds) = match.groupValues.drop(4)
            val month = when (pattern) {
                namedDate -> monthNames.indexOfFirst { it == second.lowercase() || it.take(3) == second.lowercase() } + 1
                else -> second.toInt()
            }
            val year = if (pattern == isoDate) first.toInt() else third.toInt()
            val day = if (pattern == isoDate) third.toInt() else first.toInt()
            runCatching {
                LocalDateTime(year, month, day, hours.toIntOrNull() ?: 0, minutes.toIntOrNull() ?: 0, seconds.toIntOrNull() ?: 0)
                    .toInstant(zone)
            }.getOrNull()
        }
    }
}
