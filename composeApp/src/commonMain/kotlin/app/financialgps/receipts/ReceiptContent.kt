package app.financialgps.receipts

import app.financialgps.domain.AccountMatcher
import app.financialgps.domain.AccountNumberNormalizer

internal data class ReceiptParty(val number: String?, val holder: String?) {
    val externalKey: String?
        get() = number?.takeUnless(AccountMatcher::isMasked)?.let(AccountNumberNormalizer::normalizeForMatch)
            ?.takeIf { it.length >= 6 }
}

internal object ReceiptContent {
    private val source = Regex("""^(?:dari|sumber dana|rekening asal|from)\b[\s:–-]*""", RegexOption.IGNORE_CASE)
    private val destination = Regex("""^(?:nama penerima|nomor tujuan|rekening tujuan|tujuan|penerima|ke|to|beneficiary)\b[\s:–-]*""", RegexOption.IGNORE_CASE)
    private val account = Regex("""(?<![\p{L}\d])(?:\+?\d|[*•●xX])(?:[\d*•●xX .()-]{2,30})\d(?![\p{L}\d:/])""")
    private val boundary = Regex("""^(?:no\.?\s*(?:ref|trx)|referensi|id transaksi|rrn|tanggal|waktu|nominal|jumlah|total|biaya|saldo|berita|catatan|keterangan|pesan)\b""", RegexOption.IGNORE_CASE)
    private val noteLabel = Regex("""^(?:berita transfer|berita|catatan|keterangan|pesan|rincian|detail transaksi|note|remarks|memo|description)\b[\s:]*""", RegexOption.IGNORE_CASE)
    private val placeholders = Regex("""^(?:[-–—]+|null|tidak ada (?:catatan|berita)|(?:transaksi|transfer) berhasil|biaya admin.*|rincian|detail transaksi)$""", RegexOption.IGNORE_CASE)
    private val references = Regex("""\b(?:no\.?\s*ref(?:erensi)?|rrn|id transaksi|referensi)\b.*$""", RegexOption.IGNORE_CASE)
    private val timestamps = Regex("""\b(?:\d{4}-\d{1,2}-\d{1,2}|\d{1,2}[/.-]\d{1,2}[/.-]\d{2,4}|\d{1,2}\s+[A-Za-z]{3,9}\s+\d{4}|\d{1,2}[:.]\d{2}(?:[:.]\d{2})?)\b""")
    private val currency = Regex("""\b(?:rp\.?|idr)\s*\d+(?:[.,]\d+)*(?:,-)?""", RegexOption.IGNORE_CASE)
    private val whitespace = Regex("""\s+""")
    private val billers = listOf(
        """token listrik|pln prepaid""" to "Token Listrik / PLN",
        """bpjs(?: kesehatan)?""" to "BPJS Kesehatan",
        """pdam""" to "PDAM", """pulsa""" to "Pulsa", """paket data""" to "Paket Data",
        """e[- ]?toll|mandiri e[- ]?money""" to "E-Toll",
    ).map { (pattern, label) -> Regex("""\b(?:$pattern)\b""", RegexOption.IGNORE_CASE) to label }
    private val virtualAccount = Regex("""\bvirtual account\s*[:–-]?\s+([\p{L}][\p{L} &.-]+)""", RegexOption.IGNORE_CASE)
    private val stores = listOf(
        "Indomaret" to """indomaret|indomarco\s+prismatama""",
        "Alfamart" to """alfamart|sumber\s+alfaria\s+trijaya""",
        "Super Indo" to """super\s*indo""",
        "FamilyMart" to """family\s*mart""",
    ).map { (label, pattern) -> label to Regex("""\b(?:$pattern)\b""", RegexOption.IGNORE_CASE) }
    private val retailMarker = Regex("""^(?:struk|toko|tunai|kembali|total belanja)\b""", RegexOption.IGNORE_CASE)
    private val delimiter = Regex("""^(?:[=-]{3,}|kasir\b|cashier\b)""", RegexOption.IGNORE_CASE)
    private val summary = Regex("""^(?:total\b|harga jual\b|tunai\b|qris\b|debit\b|kembali\b)""", RegexOption.IGNORE_CASE)
    private val ignoredItem = Regex("""\b(?:diskon|potongan|hemat|voucher|ppn|dpp|kantong plastik|poin(?:ku|ta)|ponta)\b""", RegexOption.IGNORE_CASE)
    private val itemColumns = Regex("""(?:\s+\d+\s*[x×@]\s*\d[\d.,]*(?:\s+\d[\d.,]*)*|\s+\d{1,3}(?:\s+\d[\d.,]+)+|\s+\d+[.,]\d{3}(?:[.,]\d{3})*|\s+\d{4,})$""", RegexOption.IGNORE_CASE)

    fun retailTitle(rows: List<String>): String? {
        if (rows.none { delimiter.containsMatchIn(it) || retailMarker.containsMatchIn(it) }) return null
        return rows.take(8).firstNotNullOfOrNull { row ->
            stores.firstOrNull { (_, pattern) -> pattern.containsMatchIn(row) }?.first
        }
    }

    fun parties(rows: List<String>): Pair<ReceiptParty, ReceiptParty> = party(rows, source) to party(rows, destination)

    private fun party(rows: List<String>, anchor: Regex): ReceiptParty {
        var number: String? = null
        val holderParts = linkedSetOf<String>()
        for ((index, row) in rows.withIndex()) {
            val label = anchor.find(row) ?: continue
            val next = rows.drop(index + 1).take(3).takeWhile {
                !source.containsMatchIn(it) && !destination.containsMatchIn(it) && !boundary.containsMatchIn(it)
            }
            for (value in listOf(row.drop(label.value.length)) + next) {
                if (currency.containsMatchIn(value) || timestamps.containsMatchIn(value) || boundary.containsMatchIn(value)) continue
                val match = account.findAll(value).firstOrNull {
                    val digits = AccountNumberNormalizer.digitsOnly(it.value)
                    digits.length in (if (AccountMatcher.isMasked(it.value)) 4 else 6)..24
                }
                if (number == null) number = match?.value?.trim()
                val name = clean(if (match == null) value else value.removeRange(match.range))
                if (name != null && name.any(Char::isLetter) &&
                    !name.matches(Regex("""(?i)(?:bank|rekening|account|nomor|nama|a\.n\.)"""))) holderParts += name
            }
        }
        return ReceiptParty(number, holderParts.joinToString(" ").takeIf(String::isNotBlank))
    }

    fun explicitNote(rows: List<String>): String? = rows.indices.firstNotNullOfOrNull { index ->
        val row = rows[index]
        val label = noteLabel.find(row) ?: return@firstNotNullOfOrNull null
        val own = row.drop(label.value.length)
        if (own.isNotBlank()) clean(own)
        else rows.getOrNull(index + 1)?.takeUnless {
            boundary.containsMatchIn(it) || source.containsMatchIn(it) || destination.containsMatchIn(it) || noteLabel.containsMatchIn(it)
        }?.let(::clean)
    }

    fun service(rows: List<String>): String? = rows.firstNotNullOfOrNull { row ->
        billers.firstOrNull { (pattern, _) -> pattern.containsMatchIn(row) }?.second
            ?: virtualAccount.find(row)?.groupValues?.get(1)?.let { clean("Virtual Account $it") }
    }

    fun items(rows: List<String>): String? {
        val end = rows.indexOfFirst { summary.containsMatchIn(it) }
        if (end < 0) return null
        // A second separator directly above the summary is a footer, not the start of the items.
        val start = rows.take(end).indexOfFirst { delimiter.containsMatchIn(it) }
        if (start < 0) return null
        val products = rows.subList(start + 1, end).mapNotNull { row ->
            if (ignoredItem.containsMatchIn(row) || delimiter.containsMatchIn(row) || boundary.containsMatchIn(row)) return@mapNotNull null
            val chars = row.count { !it.isWhitespace() }
            if (chars == 0 || row.count { !it.isLetterOrDigit() && !it.isWhitespace() } * 10 > chars * 3) return@mapNotNull null
            val name = row.replace(itemColumns, "").trim()
            if (name.count(Char::isLetter) < 3) return@mapNotNull null
            name.lowercase().split(whitespace).joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
        }
        if (products.isEmpty()) return null
        val parts = products.take(3).toMutableList()
        var remaining = products.size - parts.size
        while (parts.isNotEmpty()) {
            val suffix = if (remaining > 0) " (+$remaining more items)" else ""
            val joined = parts.joinToString(", ")
            if (joined.length + suffix.length <= 80) return joined + suffix
            if (parts.size == 1) return cap(joined, 80 - suffix.length) + suffix
            parts.removeAt(parts.lastIndex)
            remaining++
        }
        return null
    }

    fun clean(value: String): String? {
        val initial = value.trim()
        if (placeholders.matches(initial)) return null
        val clean = initial.replace(references, "").replace(timestamps, "").replace(currency, "")
            .replace(whitespace, " ").trim(' ', ':', ',', '-', '–')
        if (!clean.any(Char::isLetter) || placeholders.matches(clean) ||
            boundary.containsMatchIn(clean) && clean.equals(initial, ignoreCase = true)) return null
        return cap(clean, 80)
    }

    private fun cap(text: String, limit: Int): String {
        if (text.length <= limit) return text
        return text.take(limit).substringBeforeLast(' ', text.take(limit)).trimEnd(',', ' ')
    }
}
