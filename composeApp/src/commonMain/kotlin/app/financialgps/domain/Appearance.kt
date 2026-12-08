package app.financialgps.domain

enum class AccentTheme(val key: String, val displayName: String, val swatchHexLight: String, val swatchHexDark: String) {
    ROSE_FLAMINGO("rose_flamingo", "Rose Flamingo", "#D6336C", "#F5C2E7"),
    LILAC_MAUVE("lilac_mauve", "Lilac Mauve", "#7C3AED", "#CBA6F7"),
    WARM_PEACH("warm_peach", "Warm Peach", "#D9531E", "#FAB387"),
    MATCHA_TEAL("matcha_teal", "Matcha Teal", "#0F766E", "#94E2D5"),
    CLASSIC_PERIWINKLE("classic_periwinkle", "Classic Periwinkle", "#4F63D8", "#B4BEFE");

    companion object {
        fun fromKey(key: String?): AccentTheme = entries.firstOrNull { it.key == key } ?: CLASSIC_PERIWINKLE
    }
}

internal enum class WalletCardFamily { FRESH_BLUES, PLAYFUL_PASTELS, NATURE_AND_WARM, RICH_VELVET }

private const val WALLET_DARK_INK = "#11111B"
private const val WALLET_LIGHT_INK = "#FFFFFF"

enum class WalletCardStyle(
    val key: String,
    val label: String,
    internal val family: WalletCardFamily,
    val startHex: String,
    val endHex: String,
    val onCardHex: String,
) {
    BLU_TOSCA("blu_tosca", "Blu Tosca", WalletCardFamily.FRESH_BLUES, "#74C7EC", "#94E2D5", WALLET_DARK_INK),
    BCA_SAPPHIRE("bca_sapphire", "BCA Sapphire", WalletCardFamily.FRESH_BLUES, "#7287FD", "#89B4FA", WALLET_DARK_INK),
    BRI_CERULEAN("bri_cerulean", "BRI Cerulean", WalletCardFamily.FRESH_BLUES, "#38BDF8", "#818CF8", WALLET_DARK_INK),
    MANDIRI_NAVY("mandiri_navy", "Mandiri Navy", WalletCardFamily.FRESH_BLUES, "#1E3A8A", "#2563EB", WALLET_LIGHT_INK),

    ROSE_QUARTZ("rose_quartz", "Rose Quartz", WalletCardFamily.PLAYFUL_PASTELS, "#F5C2E7", "#F2CDCD", WALLET_DARK_INK),
    SAKURA_BLUSH("shopeepay_coral", "Sakura Blush", WalletCardFamily.PLAYFUL_PASTELS, "#F38BA8", "#FAB387", WALLET_DARK_INK),
    LILAC_LAVENDER("lilac_lavender", "Lilac Lavender", WalletCardFamily.PLAYFUL_PASTELS, "#CBA6F7", "#B4BEFE", WALLET_DARK_INK),
    PEACHY_SUNSET("peachy_sunset", "Peachy Sunset", WalletCardFamily.PLAYFUL_PASTELS, "#FAB387", "#F5C2E7", WALLET_DARK_INK),

    GOPAY_MATCHA("gopay_mint", "GoPay Matcha", WalletCardFamily.NATURE_AND_WARM, "#A6E3A1", "#94E2D5", WALLET_DARK_INK),
    CASH_WARM_SAND("cash_warm_sand", "Cash Warm Sand", WalletCardFamily.NATURE_AND_WARM, "#F9E2AF", "#FAB387", WALLET_DARK_INK),
    JAGO_SUNBURST("jago_sunburst", "Jago Sunburst", WalletCardFamily.NATURE_AND_WARM, "#FAB387", "#CBA6F7", WALLET_DARK_INK),
    PISTACHIO_CREAM("pistachio_cream", "Pistachio Cream", WalletCardFamily.NATURE_AND_WARM, "#CBE4B8", "#94E2D5", WALLET_DARK_INK),

    OVO_ROYAL_PLUM("ovo_plum", "OVO Royal Plum", WalletCardFamily.RICH_VELVET, "#7C3AED", "#9333EA", WALLET_LIGHT_INK),
    BERRY_MAROON("berry_maroon", "Berry Maroon", WalletCardFamily.RICH_VELVET, "#9F1239", "#BE185D", WALLET_LIGHT_INK),
    EMERALD_FOREST("emerald_forest", "Emerald Forest", WalletCardFamily.RICH_VELVET, "#065F46", "#0F766E", WALLET_LIGHT_INK),
    MIDNIGHT_OBSIDIAN("midnight_obsidian", "Midnight Obsidian", WalletCardFamily.RICH_VELVET, "#2B2D42", "#45475A", WALLET_LIGHT_INK);

    val representativeHex: String get() = startHex

    companion object {
        private val names = Regex("[a-z0-9]+")
        private val byKey = entries.associateBy(WalletCardStyle::key)

        fun fromKey(key: String?): WalletCardStyle? = byKey[key]

        fun suggest(name: String, group: AccountGroup): WalletCardStyle {
            val words = names.findAll(name.lowercase()).map { it.value }.toList()
            val compact = words.joinToString("")
            return when {
                "blu" in words || "blubca" in compact || "blusaving" in compact || "bludeposito" in compact -> BLU_TOSCA
                "bca" in words || "jenius" in words || "mybca" in compact -> BCA_SAPPHIRE
                words.any { it == "bri" || it == "brimo" || it == "bni" || it == "dana" } -> BRI_CERULEAN
                "mandiri" in compact || "livin" in words -> MANDIRI_NAVY
                "shopee" in compact || "spay" in compact -> SAKURA_BLUSH
                "gopay" in compact || words.any { it.startsWith("grab") } -> GOPAY_MATCHA
                "jago" in compact -> JAGO_SUNBURST
                "ovo" in words || "bibit" in words -> OVO_ROYAL_PLUM
                "cimb" in compact || "kredivo" in compact || "paylater" in compact -> BERRY_MAROON
                "bsi" in words || "syariah" in compact -> EMERALD_FOREST
                words.any { it == "credit" || it == "kredit" || it == "cc" } -> MIDNIGHT_OBSIDIAN
                group == AccountGroup.CASH || words.any { it == "cash" || it == "tunai" || it == "dompet" } -> CASH_WARM_SAND
                else -> ROSE_QUARTZ
            }
        }
    }
}

enum class SpendingTag(val key: String, val label: String, val colorHexLight: String, val colorHexDark: String) {
    NEEDS("needs", "Kebutuhan", "#1E66F5", "#89B4FA"),
    SELF_REWARD("self_reward", "Self-Reward ✨", "#BB2C60", "#F5C2E7"),
    TREAT_GIFT("treat_gift", "Traktir / Hadiah 🎁", "#AD460D", "#FAB387"),
    IMPULSE("impulse", "Impulsif 😅", "#886008", "#F9E2AF");

    companion object {
        fun fromKey(key: String?): SpendingTag? = entries.firstOrNull { it.key == key }
    }
}
