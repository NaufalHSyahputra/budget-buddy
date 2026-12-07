package app.financialgps.receipts

import app.financialgps.domain.Account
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
)

internal object ReceiptParserEngine {
    private val principalLabel = Regex("""\b(?:nominal|jumlah transfer|nilai transaksi|subtotal|sub total)\b""", RegexOption.IGNORE_CASE)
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
    private val transfer = Regex("""\b(?:transfer|bi[\s-]*fast|top[\s-]*up|isi saldo|virtual account)\b""", RegexOption.IGNORE_CASE)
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
        val from = findAccount(accounts, detected?.second ?: listOfNotNull(institution))
        val recipient = findName(rows)
        val to = recipient?.let { findAccount(accounts.filterNot { it.id == from }, listOf(it)) }
        val type = when {
            income.containsMatchIn(fullText) -> TransactionType.INCOME
            transfer.containsMatchIn(fullText) || (to != null && !viaQris) -> TransactionType.TRANSFER
            else -> TransactionType.EXPENSE
        }
        val total = anchoredAmount(rows, totalLabel) { !principalLabel.containsMatchIn(it) && !feeLabel.containsMatchIn(it) }
        val principal = anchoredAmount(rows, principalLabel)
        val fee = anchoredAmount(rows, feeLabel) ?: 0L
        val other = anchoredAmount(rows, otherMoneyLabel)
        val prefixedFallback = rows.asSequence().filterNot { feeLabel.containsMatchIn(it) || nonMonetaryLabel.containsMatchIn(it) }
            .mapNotNull { row -> amounts(row, monetaryRow = false, prefixOnly = true).lastOrNull() }.maxOrNull()
        val transferPrincipal = principal ?: total?.minus(fee)?.takeIf { total >= fee } ?: other ?: prefixedFallback
        val amount = (if (type == TransactionType.TRANSFER) transferPrincipal else total ?: principal ?: other ?: prefixedFallback)
            ?.takeIf { it > 0 }
        val mismatch = type == TransactionType.TRANSFER && principal != null && total != null &&
            (principal > Long.MAX_VALUE - fee || principal + fee != total)
        val warning = statuses.firstOrNull { (keyword, _) -> containsWords(fullText, keyword) }?.let { (_, status) -> "$status. Check the payment before saving." }
        val merchant = recipient ?: rows.take(5).firstOrNull { row ->
            !nonMonetaryLabel.containsMatchIn(row) && !totalLabel.containsMatchIn(row) &&
                (MerchantLexicon.match(row) != null || companyHeader.containsMatchIn(row))
        }
        val eligible = categories.filter { !it.isSystem && it.type.name == type.name }
        val historicalCategory = merchant?.let { historicalCategory(it, type, eligible, history) }
        val merchantCategory = if (type == TransactionType.EXPENSE) merchant?.let {
            MerchantLexicon.match(it)?.resolve(eligible)?.id
        } else null
        return ParsedReceipt(
            type, amount, fee.takeIf { type == TransactionType.TRANSFER && it <= Long.MAX_VALUE - (amount ?: 0L) } ?: 0L,
            institution, viaQris, warning ?: "The receipt total differs from the amount plus fee. Check both before saving.".takeIf { mismatch },
            merchant, from, to.takeIf { type == TransactionType.TRANSFER },
            historicalCategory ?: merchantCategory, parseTimestamp(fullText, zone) ?: now, historicalCategory,
        )
    }

    private fun anchoredAmount(rows: List<String>, anchor: Regex, accept: (String) -> Boolean = { true }): Long? {
        for ((index, row) in rows.withIndex()) {
            val label = anchor.find(row) ?: continue
            if (!accept(row)) continue
            val tail = row.substring(label.range.last + 1)
            if (containsWords(tail, "Gratis")) return 0L
            amounts(tail, monetaryRow = true).firstOrNull()?.let { return it }
            // A label and its value can also be on consecutive lines.
            val next = rows.getOrNull(index + 1) ?: continue
            if (next.firstOrNull()?.isDigit() == true || currencyPrefix.containsMatchIn(next)) {
                normalizeIdr(next, monetaryRow = true)?.let { return it }
            }
        }
        return null
    }

    private fun amounts(row: String, monetaryRow: Boolean, prefixOnly: Boolean = false): Sequence<Long> =
        moneyCandidate.findAll(row).mapNotNull { match ->
            val value = match.value
            if (prefixOnly && !currencyPrefix.containsMatchIn(value)) null else normalizeIdr(value, monetaryRow)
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
