package app.financialgps.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal enum class IconCollection(val label: String) { ACCOUNTS("Accounts"), SAVINGS("Savings"), INVESTMENTS("Investments") }

internal class CatalogIcon(
    val key: String,
    val label: String,
    val group: IconCollection,
    val keywords: String,
    private val path: String,
) {
    val vector: ImageVector by lazy {
        ImageVector.Builder(key, 24.dp, 24.dp, 24f, 24f)
            .addPath(PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()
    }
}

internal object BudgetBuddyIcons {
    private fun accounts(key: String, label: String, tags: String, path: String) =
        CatalogIcon(key, label, IconCollection.ACCOUNTS, tags, path)
    private fun savings(key: String, label: String, tags: String, path: String) =
        CatalogIcon(key, label, IconCollection.SAVINGS, tags, path)
    private fun investments(key: String, label: String, tags: String, path: String) =
        CatalogIcon(key, label, IconCollection.INVESTMENTS, tags, path)

    val all = listOf(
        accounts("wallet", "Wallet", "dompet", "M20 8V6H6a2 2 0 0 0 0 4h14v10H6a2 2 0 0 1-2-2V8m16 4h-5a2 2 0 0 0 0 4h5m-4-2h.1"),
        accounts("bank", "Bank", "rekening bca", "m3 9 9-5 9 5H3zm1 11h16M7 12v5m5-5v5m5-5v5"),
        accounts("credit_card", "Credit card", "paylater kartu kredit", "M3 7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zm0 3h18M6 15h4m3 0h2"),
        accounts("cash_banknote", "Banknote", "cash money tunai uang", "M3 6h18v12H3zm9 3a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM6 12h.1m11.9 0h.1"),
        accounts("coins", "Coins", "uang koin", "M14 7c0 1.7-2.7 3-6 3S2 8.7 2 7s2.7-3 6-3 6 1.3 6 3zm0 0v6c0 1.7-2.7 3-6 3s-6-1.3-6-3V7m0 3c0 1.7 2.7 3 6 3m9-3c3 0 5 1.3 5 3s-2 3-5 3m5-3v4c0 1.7-2 3-5 3-2 0-3.5-.5-4.5-1.2"),
        accounts("smartphone_ewallet", "Phone wallet", "smartphone hp e-wallet gopay digital", "M6 4h12v16H6zm3 8h6v4H9zm0-2h6m-4 8h2"),
        accounts("qr_code", "QR code", "qris scan barcode", "M4 4h5v5H4zm11 0h5v5h-5zM4 15h5v5H4zm8-3h3v3h-3zm5 0h3m0 3v5h-4m-4-2v2h2"),
        accounts("vault_safe", "Vault", "safe brankas", "M3 5h18v14H3zm3 3h12v8H6zm4 4a2 2 0 1 0 4 0 2 2 0 0 0-4 0zm2-2V8m2 4h4M6 19v2m12-2v2"),
        accounts("storefront_business", "Storefront", "toko store shop business", "M3 10l2-5h14l2 5v2c0 2-4 2-4 0 0 2-5 2-5 0 0 2-5 2-5 0 0 2-4 2-4 0zm2 4v6h14v-6M10 20v-4h4v4"),
        accounts("briefcase", "Briefcase", "work kerja salary", "M4 8h16v12H4zm5 0V5h6v3M4 13h16m-9 0v2h2v-2"),
        accounts("family_joint", "Joint account", "users people family keluarga", "M10 5a3 3 0 1 0 0 6 3 3 0 0 0 0-6zm-6 14v-2a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v2m1-14a3 3 0 0 1 0 6m1 3a3 3 0 0 1 3 3v2"),
        accounts("piggy_bank", "Piggy bank", "tabungan saving celengan", "M6 9c1-2 4-3 7-3l4-2v4l2 2h2v5h-3l-2 2v3h-3v-2H9v2H6v-4l-2-2V11L2 9m8 0h3m4 2h.1"),
        accounts("landmark", "Landmark", "government building kantor cabang", "m3 11 9-7 9 7v2H3zm2 8h14M8 13v6m8-6v6m-5-9h2"),
        accounts("receipt", "Receipt", "tag fee biaya struk", "M6 3h12v18l-3-2-3 2-3-2-3 2zm3 5h6m-6 4h6m-6 4h3"),
        accounts("globe_international", "Globe", "international currency global dunia", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zm0 0c-5 5-5 13 0 18 5-5 5-13 0-18zM3 12h18"),
        accounts("shield_check", "Shield check", "secure aman verified", "M12 3l7 3v5c0 4-2.5 7-7 10-4.5-3-7-6-7-10V6zm-3 9 2 2 4-5"),
        accounts("sparkles", "Sparkles", "bonus premium bintang", "M10 3l2 5 5 2-5 2-2 5-2-5-5-2 5-2zm8 11 1 3 3 1-3 1-1 3-1-3-3-1 3-1z"),
        accounts("star", "Star", "favourite favorite bintang", "m12 3 2.7 5.7 6.3.8-4.6 4.4 1.2 6.1-5.6-3-5.6 3 1.2-6.1L3 9.5l6.3-.8z"),
        savings("home_house", "Home", "house rumah property", "m3 11 9-7 9 7M6 10v10h12V10m-8 10v-6h4v6"),
        savings("car", "Car", "mobil vehicle travel", "M4 16v-4l2-5h12l2 5v4H4zm0-4h16M6 16v3m12-3v3M7 14h2m6 0h2"),
        savings("motorcycle", "Motorcycle", "bike motor sepeda scooter", "M6 12a4 4 0 1 0 0 8 4 4 0 0 0 0-8zm12 0a4 4 0 1 0 0 8 4 4 0 0 0 0-8zm-12 4h6l4-7m2 7L15 6h-3M4 9h5l3 7"),
        savings("airplane_travel", "Airplane", "plane pesawat vacation", "M12 3c1 0 1.5 1 1.5 2v5l7 4v2l-7-2v4l2 2v1l-3.5-1-3.5 1v-1l2-2v-4l-7 2v-2l7-4V5c0-1 .5-2 1.5-2z"),
        savings("graduation_cap", "Graduation cap", "school education kuliah", "m2 9 10-5 10 5-10 5zm4 2v5c3 3 9 3 12 0v-5m4-2v6"),
        savings("shield_emergency", "Emergency fund", "shield darurat", "M12 3l7 3v5c0 4-3 8-7 10-4-2-7-6-7-10V6zm0 5v5m0 3h.1"),
        savings("heart_medical", "Medical heart", "stethoscope health kesehatan", "M12 20 4 12C-1 7 7 2 12 8c5-6 13-1 8 4zm-5-8h3l1-2 2 4 1-2h3"),
        savings("ring_wedding", "Wedding ring", "cincin nikah wedding", "M12 10a5 5 0 1 0 0 10 5 5 0 0 0 0-10zm0 0L8 6l2-2h4l2 2z"),
        savings("baby_stroller", "Baby stroller", "baby anak bayi", "M5 10h14c0 4-2 6-7 6-3 0-5-1-7-4zM12 10V4a7 7 0 0 1 7 6M5 10 3 7m5 12h.1m8 0h.1m-4-3v3"),
        savings("laptop_gadget", "Laptop", "computer gadget komputer", "M5 5h14v11H5zm0 11-2 3h18l-2-3m-8 1h2"),
        savings("smartphone_upgrade", "Phone upgrade", "smartphone hp gadget", "M6 3h12v18H6zm4 13h4m-4-5 2-2 2 2m-2-2v5"),
        savings("mosque_pilgrimage", "Mosque", "masjid haji umrah travel", "M5 21V9l2-3 2 3v12m10 0V9l-2-3-2 3v12M9 12c0-2 1-3 3-5 2 2 3 3 3 5m-3-5V4m-3 9h6m-3 4v4"),
        savings("gift_box", "Gift box", "hadiah kado gift", "M4 9h16v4H4zm2 4v7h12v-7m-6-4v11m0-11C7 9 6 4 9 4c2 0 3 3 3 5 0-2 1-5 3-5 3 0 2 5-3 5z"),
        savings("umbrella_rainy_day", "Umbrella", "rainy day payung emergency", "M3 12h18a9 9 0 0 0-18 0zm9 0v6a2 2 0 0 0 4 0"),
        savings("pet_paw", "Paw", "pet paws hewan", "M9 14c-1 2-4 2-4 4 0 3 4 3 7 1 3 2 7 2 7-1 0-2-3-2-4-4-2-3-4-3-6 0zM4 9c2-2 4 1 3 3-2 2-4-1-3-3zm4-4c2-1 4 2 2 4-2 1-4-2-2-4zm8 0c-2-1-4 2-2 4 2 1 4-2 2-4zm4 4c-2-2-4 1-3 3 2 2 4-1 3-3z"),
        savings("camera_hobby", "Camera", "foto photo kamera", "M3 8h5l2-3h4l2 3h5v12H3zm9 2a4 4 0 1 0 0 8 4 4 0 0 0 0-8zm6 0h.1"),
        savings("sofa_furniture", "Sofa", "furniture couch furnitur", "M5 12V7a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v5m-14 0c-3-2-4 1-3 3l2 4h16l2-4c1-2 0-5-3-3l-2 3H7zm1 7v2m12-2v2"),
        savings("tools_renovation", "Wrench", "tools renovation perbaikan", "M14 14 7 21a2 2 0 0 1-3-3l7-7a6 6 0 0 1 7-8l-3 4 2 2 4-3a6 6 0 0 1-7 8z"),
        savings("tree_nature", "Palm", "palmtree tree nature travel beach pantai", "M12 21v-8c0-3 1-5 2-7m-2 7C9 8 6 8 3 10c0-5 5-7 9-4 3-4 7-3 9 1-4-1-6 0-8 3 4-2 7 0 8 3-4 0-5-1-8 1m-5 7h10"),
        savings("target_goal", "Target", "goal sasaran tujuan", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zm0 4a5 5 0 1 0 0 10 5 5 0 0 0 0-10zm0 5h.1"),
        investments("trending_up_stocks", "Trending up", "stocks saham trend growth", "m3 17 6-6 4 4 7-8m-5 0h5v5"),
        investments("gold_bars", "Gold bars", "emas bullion antam", "m3 14 2-5h7l2 5zm7 5 2-5h7l2 5zm5-10 1-4h4l1 4z"),
        investments("pie_chart_mutual_fund", "Pie chart", "mutual fund reksa dana", "M11 3a9 9 0 1 0 10 10H11zm4 0v6h6a7 7 0 0 0-6-6z"),
        investments("building_real_estate", "Real estate", "building2 property properti gedung", "M4 21V8h6m0 13V3h10v18zm-8 0h20M7 12h.1m-.1 4h.1m6-9h3m-3 4h3m-3 4h3m-2 6v-3"),
        investments("certificate_bonds", "Bond certificate", "file text obligasi award", "M5 3h14v11m-9 6H5V3m3 5h8m-8 4h5m4 1a3 3 0 1 0 0 6 3 3 0 0 0 0-6zm-2 5-1 4 3-1 3 1-1-4"),
        investments("percent_dividend", "Percent", "dividend interest bunga", "m5 19 14-14M7 4a3 3 0 1 0 0 6 3 3 0 0 0 0-6zm10 10a3 3 0 1 0 0 6 3 3 0 0 0 0-6z"),
        investments("bar_chart", "Bar chart", "analytics performance chart", "M3 4v16h18M7 17v-5m5 5V6m5 11V9"),
        investments("gem_precious", "Gem", "diamond gemstone berlian", "m3 9 4-5h10l4 5-9 11zm0 0h18M8 9l4 11 4-11m-8 0 4-5 4 5"),
        investments("cpu_crypto", "Crypto chip", "cpu tech technology", "M6 6h12v12H6zm4 4h4v4h-4zM9 3v3m6-3v3M9 18v3m6-3v3M3 9h3m-3 6h3m12-6h3m-3 6h3"),
        investments("layers_etf", "Layers", "etf index funds", "m3 8 9-5 9 5-9 5zm0 4 9 5 9-5M3 16l9 5 9-5"),
        investments("scale_balanced", "Scale", "balance balanced portfolio", "M12 3v17m-6 0h12M4 7h16M6 7l-3 7h6zm12 0-3 7h6z"),
        investments("compass_strategy", "Compass", "strategy navigation plan", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zm4 5-2 6-6 2 2-6z"),
        investments("trophy_milestone", "Trophy", "milestone award piala", "M8 4h8v7a4 4 0 0 1-8 0zm0 2H4v2a4 4 0 0 0 4 4m8-6h4v2a4 4 0 0 1-4 4m-4 3v4m-4 1h8"),
        investments("rocket_growth", "Rocket", "growth startup launch", "M8 16c1-5 5-10 12-12 0 7-4 12-9 13zm1-6H6l-3 5h5m6 2v3l-5 2v-5m-3 1-3 3m12-10a1 1 0 1 0 0-2 1 1 0 0 0 0 2z"),
        investments("anchor_fixed_income", "Anchor", "fixed income stable jangkar", "M12 3a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm0 4v13M8 11h8M3 13v3c0 2 5 4 9 4s9-2 9-4v-3m-3 2 3-2 1 3M6 15l-3-2-1 3"),
        investments("briefcase_portfolio", "Portfolio", "briefcase business sun long-term", "M3 8h18v12H3zm6 0V5h6v3M3 13h18m-12 0v2h6v-2"),
    )

    private val byKey = all.associateBy(CatalogIcon::key)
    private val aliases = mapOf(
        "money" to "cash_banknote", "credit-card" to "credit_card", "piggy-bank" to "piggy_bank",
        "buildings" to "building_real_estate", "phone" to "smartphone_ewallet",
        "trend-up" to "trending_up_stocks", "shield-check" to "shield_check", "compass" to "compass_strategy",
    )
    fun resolve(key: String): CatalogIcon? = key.removePrefix("ph-").let { unprefixed -> byKey[aliases[unprefixed] ?: unprefixed] }

    fun search(group: IconCollection?, query: String): List<CatalogIcon> {
        val words = query.trim().lowercase().split(Regex("""\s+""")).filter(String::isNotEmpty)
        return all.filter { icon ->
            (group == null || group == icon.group) &&
                words.all { it in "${icon.key} ${icon.label.lowercase()} ${icon.keywords}" }
        }
    }
}
