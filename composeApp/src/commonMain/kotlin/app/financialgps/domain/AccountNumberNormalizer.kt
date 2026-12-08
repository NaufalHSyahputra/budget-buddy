package app.financialgps.domain

object AccountNumberNormalizer {
    fun digitsOnly(raw: String): String = raw.filter { it in '0'..'9' }

    fun normalizeForMatch(raw: String): String {
        val digits = digitsOnly(raw)
        return if (digits.length >= 10 && digits.startsWith("62")) "0" + digits.drop(2) else digits
    }

    fun masked(raw: String): String {
        val digits = digitsOnly(raw)
        return "••••" + if (digits.length >= 4) " ${digits.takeLast(4)}" else ""
    }
}

internal object AccountMatcher {
    private val mask = Regex("""[*•●xX]+""")
    private val words = Regex("""[^\p{L}\d]+""")

    fun match(raw: String, holder: String?, accounts: List<Account>): Account? {
        val masked = mask.findAll(raw).lastOrNull()
        val key = if (masked == null) AccountNumberNormalizer.normalizeForMatch(raw)
            else AccountNumberNormalizer.digitsOnly(raw.substring(masked.range.last + 1))
        if (key.length < 4) return null
        val possible = accounts.filter { account ->
            !account.isArchived && account.details.accountNumber?.let { number ->
                val normalized = AccountNumberNormalizer.normalizeForMatch(number)
                if (masked == null) normalized == key else normalized.endsWith(key)
            } == true
        }
        if (possible.size <= 1) return possible.firstOrNull()
        val holderWords = tokens(holder)
        if (holderWords.isEmpty()) return null
        val scores = possible.map { account ->
            val candidate = tokens(account.details.accountHolderName)
            val common = holderWords.intersect(candidate).size
            account to if (common == 0) 0 else 100 * common / (holderWords + candidate).size
        }
        val best = scores.maxOf { it.second }
        return scores.singleOrNull { it.second == best && best > 0 }?.first
    }

    fun isMasked(raw: String): Boolean = mask.containsMatchIn(raw)

    private fun tokens(text: String?): Set<String> = text.orEmpty().lowercase().split(words)
        .filter { it.length >= 2 && it.any(Char::isLetter) }.toSet()
}
