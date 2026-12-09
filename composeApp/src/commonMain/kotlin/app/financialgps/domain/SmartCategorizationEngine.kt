package app.financialgps.domain

import kotlin.time.Instant

enum class RuleMatchType(val label: String) {
    CONTAINS("Contains"), STARTS_WITH("Starts With"), EXACT("Exact");

    internal fun matches(text: String, pattern: String) = pattern.isNotBlank() && when (this) {
        CONTAINS -> text.contains(pattern)
        STARTS_WITH -> text.startsWith(pattern)
        EXACT -> text == pattern
    }
}
enum class LearnedRuleSource(val label: String) { OCR("Receipt"), MANUAL("Note") }

data class CategoryRuleDraft(
    val keyword: String,
    val categoryId: Long,
    val matchType: RuleMatchType = RuleMatchType.CONTAINS,
    val walletId: Long? = null,
    val minAmount: Long? = null,
    val maxAmount: Long? = null,
    val enabled: Boolean = true,
    val ruleName: String? = null,
    val conditions: RuleConditionGroup? = null,
    val actions: List<RuleAction>? = null,
    val stopProcessing: Boolean = true,
)

data class UserCategoryRule(
    val id: String, val draft: CategoryRuleDraft, val normalizedKeyword: String, val updatedAt: Long = 0,
    val priority: Long? = null,
)

data class LearnedCategoryRule(
    val id: String,
    val keyword: String,
    val normalizedKeyword: String,
    val categoryId: Long,
    val source: LearnedRuleSource,
    val matchCount: Long,
    val lastMatchedAt: Long,
)

data class CategorizationInput(
    val type: TransactionType,
    val rawMerchant: String?,
    val note: String?,
    val walletId: Long?,
    val amount: Long?,
    val title: String? = null,
    val reviewedReceipt: Boolean = false,
    val retailItems: Boolean = false,
    val toWalletId: Long? = null,
    val transactionAt: Instant? = null,
)

enum class CategorySuggestionSource(val badge: String) {
    USER_RULE("From your rule"),
    LEARNED("From past transactions"),
    MERCHANT("Suggested from merchant"),
}

data class CategorySuggestion(val categoryId: Long, val source: CategorySuggestionSource) {
    val sourceBadge: String get() = source.badge
}

data class MissingCategorySuggestion(val name: String, val iconKey: String, val colorKey: String)

data class CategorizationResult(
    val primarySuggestion: CategorySuggestion? = null,
    val alternativeSuggestions: List<CategorySuggestion> = emptyList(),
    val missingCategorySuggestion: MissingCategorySuggestion? = null,
)

object SmartCategorizationEngine {
    private val whitespace = Regex("""\s+""")
    private val codeSuffix = Regex("""(?:[\s,;:#/–-]+(?:id\s*\d+|(?:nmid|ref(?:erensi)?|rrn|terminal|tid|mid|branch|cabang)\s*[:#-]?\s*[a-z]*\d+[a-z0-9-]*|\d{3,}|qris|nmid|tbk)\.?)+$""")
    private val companyPrefix = Regex("""^(?:(?:pt|cv)[.\s]+)+""")
    private val stopWords = setOf(
        "bayar", "beli", "makan", "minum", "jajan", "titip", "transfer", "kirim", "transaksi",
        "pembayaran", "pay", "buy", "payment", "expense", "income", "other", "lainnya",
        "admin", "food", "cash", "qris", "nmid",
    )

    private val channelPrefix = Regex("""^(?:qris(?:\s*[-:]\s*|\s+)|pembayaran\s+|transfer\s+ke\s+|trf\s+|top\s*up\s+)+""")
    private val timeSuffix = Regex("""(?:[\s,;#–-]+(?:\d{4}-\d{2}-\d{2}|\d{1,2}[/-]\d{1,2}(?:[/-]\d{2,4})?|\d{1,2}:\d{2}(?::\d{2})?))+$""")

    fun normalizeKeyword(value: String): String {
        val key = value.trim().lowercase().replace(whitespace, " ").replace(channelPrefix, "").replace(companyPrefix, "")
        return key.replace(codeSuffix, "").replace(timeSuffix, "").replace(codeSuffix, "").trim()
    }

    internal fun keyword(input: CategorizationInput): String? {
        val raw = input.rawMerchant?.takeIf { it.isNotBlank() }
        val key = normalizeKeyword(raw ?: input.title?.takeIf(String::isNotBlank) ?: input.note.orEmpty())
        val words = wordsIn(key)
        return key.takeIf {
            words.any(Char::isLetter) && words.split(' ').any { word -> word !in stopWords } &&
                (raw != null || !input.title.isNullOrBlank() || words.length >= 4)
        }
    }

    internal val userOrder = compareBy<UserCategoryRule> { it.priority ?: Long.MAX_VALUE }
        .thenByDescending { it.draft.matchType.ordinal }
        .thenByDescending { rule ->
            val draft = rule.draft
            (if (draft.walletId == null) 0 else 1) + (if (draft.minAmount == null) 0 else 1) +
                (if (draft.maxAmount == null) 0 else 1)
        }
        .thenByDescending { it.normalizedKeyword.length }
        .thenByDescending { it.updatedAt }
        .thenBy { it.normalizedKeyword }
        .thenBy { it.id }

    internal fun matchingUserRules(
        input: CategorizationInput,
        key: String,
        categoryIds: Set<Long>,
        rules: List<UserCategoryRule>,
    ): Sequence<UserCategoryRule> = rules.asSequence().filter {
        val rule = it.draft
        rule.enabled && rule.conditions == null && rule.categoryId in categoryIds &&
            (rule.walletId == null || rule.walletId == input.walletId) &&
            (rule.minAmount == null || input.amount?.let { amount -> amount >= rule.minAmount } == true) &&
            (rule.maxAmount == null || input.amount?.let { amount -> amount <= rule.maxAmount } == true) &&
            rule.matchType.matches(key, normalizeKeyword(rule.keyword))
    }.sortedWith(userOrder)

    fun evaluate(
        input: CategorizationInput,
        categories: List<Category>,
        userRules: List<UserCategoryRule> = emptyList(),
        learnedRules: List<LearnedCategoryRule> = emptyList(),
    ): CategorizationResult {
        if (input.type == TransactionType.TRANSFER) return CategorizationResult()
        val keys = ruleKeys(input)
        val eligible = categories.filter { !it.isSystem && it.type.name == input.type.name }
        val categoryIds = eligible.mapTo(mutableSetOf(), Category::id)
        var missing: MissingCategorySuggestion? = null
        val suggestions = keys.asSequence().flatMap { key ->
            val mine = matchingUserRules(input, key, categoryIds, userRules)
                .map { CategorySuggestion(it.draft.categoryId, CategorySuggestionSource.USER_RULE) }
            val learned = learnedRules.asSequence()
                .filter {
                    val normalized = normalizeKeyword(it.normalizedKeyword)
                    it.categoryId in categoryIds && normalized.isNotBlank() &&
                        (key == normalized || (normalized.length >= 4 && key.contains(normalized)))
                }
                .sortedWith(compareByDescending<LearnedCategoryRule> { normalizeKeyword(it.normalizedKeyword) == key }
                    .thenByDescending { it.matchCount }.thenByDescending { it.lastMatchedAt }.thenBy { it.normalizedKeyword })
                .map { CategorySuggestion(it.categoryId, CategorySuggestionSource.LEARNED) }
            val archetype = if (input.type == TransactionType.EXPENSE) MerchantLexicon.match(key) else null
            val resolved = archetype?.resolve(eligible)
            if (missing == null && resolved == null && archetype?.isHighConfidence == true) missing = archetype.suggestion
            val merchant = resolved?.let { CategorySuggestion(it.id, CategorySuggestionSource.MERCHANT) }
            mine + learned + listOfNotNull(merchant).asSequence()
        }.distinctBy { it.categoryId }.take(3).toList()
        if (userRules.none { it.draft.conditions != null }) {
            return CategorizationResult(suggestions.firstOrNull(), suggestions.drop(1), missing)
        }
        val applied = applyRules(input, RuleOutcome(input.title, input.note, null, false),
            categories.associateBy(Category::id), userRules)
        val chosen = applied.categoryId?.let { CategorySuggestion(it, CategorySuggestionSource.USER_RULE) }
        val ranked = (listOfNotNull(chosen) + suggestions.filter { it.source != CategorySuggestionSource.USER_RULE })
            .distinctBy { it.categoryId }.take(3)
        return CategorizationResult(ranked.firstOrNull(), ranked.drop(1), missing)
    }

    internal fun ruleKeys(input: CategorizationInput): List<String> {
        return if (input.reviewedReceipt) {
            val title = input.title?.takeIf(String::isNotBlank) ?: input.rawMerchant
            val titleKey = title?.let(::normalizeKeyword)?.takeIf(String::isNotBlank)
            val noteKey = input.note?.let(::normalizeKeyword)?.takeIf(String::isNotBlank)
            if (input.retailItems) listOfNotNull(noteKey, titleKey).distinct() else listOfNotNull(titleKey, noteKey).distinct()
        } else if (!input.title.isNullOrBlank()) {
            listOfNotNull(keyword(input.copy(rawMerchant = input.title)), keyword(input.copy(rawMerchant = null, title = null))).distinct()
        } else listOfNotNull(keyword(input))
    }

    internal fun merchantWords(value: String): String = wordsIn(normalizeKeyword(value))

    private fun wordsIn(value: String) = buildString(value.length) {
        var breakPending = false
        for (char in value) {
            if (char.isLetterOrDigit()) {
                if (breakPending && isNotEmpty()) append(' ')
                append(char)
                breakPending = false
            } else {
                breakPending = true
            }
        }
    }
}

internal data class MerchantArchetype(
    val archetypeKey: String,
    val defaultDisplayName: String,
    val defaultIconKey: String,
    val defaultColorKey: String,
    val categoryNameAliases: Set<String>,
    val isHighConfidence: Boolean,
    val keywords: List<String>,
    val legacyIconKey: String? = null,
) {
    val suggestion get() = MissingCategorySuggestion(defaultDisplayName, defaultIconKey, defaultColorKey)

    fun resolve(categories: List<Category>): Category? {
        val ordered = categories.sortedWith(compareBy(Category::sortOrder, Category::id))
        return ordered.firstOrNull { category ->
            category.name.trim().equals(defaultDisplayName, true) || category.name.trim().lowercase() in categoryNameAliases
        } ?: ordered.firstOrNull { it.iconKey.equals(defaultIconKey, true) }
            ?: ordered.firstOrNull { it.iconKey.equals(legacyIconKey, true) }
    }
}

internal object MerchantLexicon {
    private val archetypes = listOf(
        MerchantArchetype("food", "Food & Drinks", "fork-knife", "peach",
            setOf("food", "food and drinks", "makanan", "makanan & minuman", "jajan & kopi", "makan & minum"), false,
            listOf("warung", "resto", "cafe", "kopi", "coffee", "bakso", "soto", "mie", "ayam", "geprek", "padang",
                "nasi", "boba", "teh", "bakery", "gofood", "grabfood", "shopeefood")),
        MerchantArchetype("groceries", "Groceries", "shopping-cart", "emerald",
            setOf("grocery", "belanja bulanan", "belanja pasar", "sembako"), false,
            listOf("indomaret", "alfamart", "alfamidi", "superindo", "super indo", "hypermart", "transitmart", "lottemart",
                "farmers", "sayurbox", "sumber alfaria trijaya")),
        MerchantArchetype("fuel", "Fuel", "gas-pump", "amber",
            setOf("bensin", "bbm", "bahan bakar"), true,
            listOf("pertamina", "spbu", "shell", "bp akr", "vivo")),
        MerchantArchetype("transport", "Transport", "train", "sky",
            setOf("transport & parking", "transportation", "transportasi", "angkutan", "parkir"), true,
            listOf("kai", "commuter", "mrt", "lrt", "transjakarta", "gojek", "grab", "bluebird", "parkir", "toll", "e toll",
                "flazz", "emoney", "e money"), legacyIconKey = "moped"),
        MerchantArchetype("bills", "Bills & Utilities", "lightning", "sapphire",
            setOf("bills", "utilities", "tagihan", "tagihan & utilitas", "listrik & air"), true,
            listOf("pln", "token listrik", "pdam", "bpjs", "indihome", "biznet", "telkomsel", "xl", "indosat", "tri",
                "smartfren", "pulsa", "paket data")),
        MerchantArchetype("health", "Health", "first-aid-kit", "olive",
            setOf("kesehatan", "medical", "obat", "obat & kesehatan"), true,
            listOf("apotek", "kimia farma", "k 24", "century", "guardian", "watsons", "halodoc", "alodokter", "rumah sakit", "klinik"), legacyIconKey = "stethoscope"),
        MerchantArchetype("shopping", "Shopping", "shopping-bag", "rose",
            setOf("belanja", "online shopping"), false,
            listOf("tokopedia", "shopee", "lazada", "blibli", "tiktok shop", "uniqlo", "miniso")),
    )
    private val merchantKeywords = archetypes.flatMap { archetype ->
        archetype.keywords.map { keyword -> " $keyword " to archetype }
    }.sortedByDescending { (keyword, _) -> keyword.length }

    fun match(value: String): MerchantArchetype? {
        val padded = " ${SmartCategorizationEngine.merchantWords(value)} "
        return merchantKeywords.firstOrNull { (keyword, _) -> padded.contains(keyword) }?.second
    }
}
