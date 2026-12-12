package app.financialgps.automation

internal object SpokenIndonesianNormalizer {
    private val digits = listOf("nol", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan")
    private val small = digits.withIndex().associate { it.value to it.index.toLong() } + ("se" to 1L)
    private val slang = mapOf("ceban" to 10_000L, "noceng" to 2_000L, "goceng" to 5_000L,
        "seceng" to 1_000L, "gocap" to 50_000L, "cepek" to 100_000L)
    private val words = (digits + listOf("sepuluh", "sebelas", "seratus", "ratus", "puluh", "belas")).joinToString("|")
    private val scales = mapOf("ribu" to 1_000L, "rebu" to 1_000L, "rb" to 1_000L, "k" to 1_000L,
        "juta" to 1_000_000L, "jt" to 1_000_000L, "miliar" to 1_000_000_000L, "m" to 1_000_000_000L)
    private val units = scales.keys.joinToString("|")
    private val numbers = Regex("""\b((?:(?:$words)(?:\s+(?:$words))*|\d+(?:[.,]\d+)?)?)(?:\s*)(setengah\s*)?($units)\b|\b(?:seribu|sejuta|${slang.keys.joinToString("|")})\b""", RegexOption.IGNORE_CASE)
    private val fee = Regex("""\b(admin(?: fee)?\s+)($words)\s+setengah\b(?!\s*(?:$units)\b)""", RegexOption.IGNORE_CASE)
    private val chunks = Regex("""\s+(?:sama|dan|terus|lalu)\s+(?=(?:beli|bayar|transfer|kirim|terima|pinjam|nabung|isi)\b)""", RegexOption.IGNORE_CASE)

    fun normalize(text: String): String {
        val fees = fee.replace(text) { match ->
            val whole = wordsValue(match.groupValues[2].lowercase().split(' ')) ?: return@replace match.value
            match.groupValues[1] + (whole * 1_000 + 500).toString()
        }
        return numbers.replace(fees) { amount(it)?.toString() ?: it.value }
    }

    fun split(text: String): List<String> = normalize(text).split(chunks)
        .map(String::trim).filter(String::isNotEmpty)

    private fun amount(match: MatchResult): Long? {
        val value = match.value.lowercase()
        slang[value]?.let { return it }
        when (value) {
            "seribu" -> return 1_000
            "sejuta" -> return 1_000_000
        }
        val scale = scales[match.groupValues[3].lowercase()] ?: return null
        val half = match.groupValues[2].isNotBlank()
        val whole = match.groupValues[1].lowercase().trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (whole.isEmpty()) return if (half) scale / 2 else null
        val numeric = whole.singleOrNull()?.replace(',', '.')
        val integer = numeric?.substringBefore('.')?.toLongOrNull() ?: wordsValue(whole) ?: return null
        val fraction = numeric?.substringAfter('.', "")?.takeIf(String::isNotEmpty).orEmpty()
        val places = scale.toString().length - 1
        if (fraction.length > places && fraction.drop(places).any { it != '0' }) return null
        val extra = if (half) scale / 2 else fraction.take(places).padEnd(places, '0').toLong()
        return if (integer <= (Long.MAX_VALUE - extra) / scale) integer * scale + extra else null
    }

    private fun wordsValue(words: List<String>): Long? {
        var total = 0L
        var digit = 0L
        for (word in words) {
            when (word) {
                "sepuluh" -> total += 10
                "sebelas" -> total += 11
                "seratus" -> total += 100
                "belas", "puluh", "ratus" -> {
                    total += when (word) {
                        "belas" -> 10 + digit
                        "puluh" -> 10 * digit
                        else -> 100 * digit
                    }
                    digit = 0
                }
                else -> digit = small[word] ?: return null
            }
        }
        return total + digit
    }
}
