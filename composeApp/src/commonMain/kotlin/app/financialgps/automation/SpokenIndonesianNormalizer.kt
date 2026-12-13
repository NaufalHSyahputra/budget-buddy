package app.financialgps.automation

internal object SpokenIndonesianNormalizer {
    private val digits = listOf("nol", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan")
    private val small = digits.withIndex().associate { it.value to it.index.toLong() }
    private val slang = mapOf("ceban" to 10_000L, "noceng" to 2_000L, "goceng" to 5_000L,
        "seceng" to 1_000L, "gocap" to 50_000L, "cepek" to 100_000L)
    private val words = (digits + listOf("sepuluh", "sebelas", "seratus", "ratus", "puluh", "belas")).joinToString("|")
    private val scales = mapOf("ribu" to 1_000L, "rebu" to 1_000L, "rb" to 1_000L, "k" to 1_000L,
        "juta" to 1_000_000L, "jt" to 1_000_000L, "miliar" to 1_000_000_000L, "m" to 1_000_000_000L)
    private val units = scales.keys.joinToString("|")
    private val digitWords = digits.joinToString("|")
    private val spokenCount = """(?:$words)(?:\s+(?:$words))*(?:\s+koma\s+(?:$digitWords)(?:\s+(?:$digitWords))*)?"""
    private val numbers = Regex("""\b(?=\S)((?:$spokenCount|\d+(?:[.,]\d+)?)?)\s*(setengah\s*)?($units)\b|\b(?:seribu|sejuta|${slang.keys.joinToString("|")})\b""", RegexOption.IGNORE_CASE)
    private val fee = Regex("""\b(admin(?: fee)?\s+)($words)\s+setengah\b(?!\s*(?:$units)\b)""", RegexOption.IGNORE_CASE)
    private val chunks = Regex("""\s+(?:sama|dan|terus|lalu)\s+(?=(?:beli|bayar|transfer|kirim|terima|pinjam|nabung|isi)\b)""", RegexOption.IGNORE_CASE)
    private val unclearAmount = Regex("""\b(?:koma|setengah|puluh|belas|ratus|ribu|rebu|rb|juta|jt|miliar|minus|negatif|sekitar|kira-kira|kurang lebih)\b""", RegexOption.IGNORE_CASE)

    fun normalize(text: String): String {
        val fees = fee.replace(text) { match ->
            val whole = wordsValue(match.groupValues[2].lowercase().split(' ')) ?: return@replace match.value
            match.groupValues[1] + (whole * 1_000 + 500).toString()
        }
        val matches = numbers.findAll(fees).toList()
        return buildString(fees.length) {
            var index = 0
            var cursor = 0
            while (index < matches.size) {
                val first = matches[index++]
                append(fees, cursor, first.range.first)
                cursor = first.range.last + 1
                var value = amount(first)
                if (value == null) {
                    append(first.value)
                    continue
                }
                var scale = scale(first)
                var overflow = false
                while (index < matches.size) {
                    val next = matches[index]
                    val nextScale = scale(next)
                    val gap = fees.substring(cursor, next.range.first)
                    if (nextScale <= 0 || nextScale >= scale || gap.isEmpty() || !gap.all(Char::isWhitespace)) break
                    val extra = amount(next) ?: break
                    val sum = checkNotNull(value)
                    if (extra > Long.MAX_VALUE - sum) overflow = true else value = sum + extra
                    scale = nextScale
                    cursor = next.range.last + 1
                    index++
                }
                if (overflow) append(fees, first.range.first, cursor) else append(value)
            }
            append(fees, cursor, fees.length)
        }
    }

    fun split(text: String): List<String> = normalize(text).split(chunks)
        .map(String::trim).filter(String::isNotEmpty)

    fun hasUnresolvedAmount(text: String) = unclearAmount.containsMatchIn(text)

    private fun scale(match: MatchResult): Long = when (match.value.lowercase()) {
        "seribu" -> 1_000
        "sejuta" -> 1_000_000
        else -> scales[match.groupValues[3].lowercase()] ?: 0
    }

    private fun amount(match: MatchResult): Long? {
        val value = match.value.lowercase()
        slang[value]?.let { return it }
        when (value) {
            "seribu" -> return 1_000
            "sejuta" -> return 1_000_000
        }
        val scale = scale(match)
        if (scale == 0L) return null
        val half = match.groupValues[2].isNotBlank()
        val whole = match.groupValues[1].lowercase().trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (whole.isEmpty()) return if (half) scale / 2 else null
        val numeric = whole.singleOrNull()?.replace(',', '.')
        val separator = whole.indexOf("koma")
        val integer = if (numeric?.firstOrNull()?.isDigit() == true) numeric.substringBefore('.').toLongOrNull()
            else wordsValue(if (separator >= 0) whole.take(separator) else whole)
        integer ?: return null
        val fraction = if (separator >= 0) {
            val spokenDigits = whole.drop(separator + 1)
            if (half || spokenDigits.isEmpty() || spokenDigits.any { it !in small }) return null
            spokenDigits.joinToString("") { small.getValue(it).toString() }
        } else numeric?.substringAfter('.', "").orEmpty()
        val places = scale.toString().length - 1
        if (fraction.length > places && fraction.drop(places).any { it != '0' }) return null
        val extra = if (half) scale / 2 else fraction.take(places).padEnd(places, '0').toLong()
        return if (integer <= (Long.MAX_VALUE - extra) / scale) integer * scale + extra else null
    }

    private fun wordsValue(words: List<String>): Long? {
        val first = words.firstOrNull() ?: return null
        val hundreds = when {
            first == "seratus" -> 100L
            words.getOrNull(1) == "ratus" -> small[first]?.takeIf { it > 0 }?.times(100) ?: return null
            else -> 0L
        }
        val remainder = words.drop(if (hundreds == 0L) 0 else if (first == "seratus") 1 else 2)
        val rest = when (remainder.size) {
            0 -> 0L
            1 -> when (remainder.single()) {
                "sepuluh" -> 10L
                "sebelas" -> 11L
                else -> small[remainder.single()] ?: return null
            }
            2, 3 -> {
                val tens = small[remainder[0]]?.takeIf { it > 0 } ?: return null
                when {
                    remainder[1] == "belas" && remainder.size == 2 -> 10 + tens
                    remainder[1] == "puluh" -> 10 * tens + (if (remainder.size == 3) small[remainder[2]] ?: return null else 0)
                    else -> return null
                }
            }
            else -> return null
        }
        return hundreds + rest
    }
}
