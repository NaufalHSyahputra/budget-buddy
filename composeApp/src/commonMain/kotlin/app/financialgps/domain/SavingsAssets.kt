package app.financialgps.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.roundToLong
import kotlin.time.Instant

internal const val DEFAULT_GOLD_PRICE_ENDPOINT = "https://logam-mulia-api.iamutaki.workers.dev"
internal const val MICROS_PER_UNIT = 1_000_000L

internal enum class AssetGroup { SAVINGS, INVESTMENT }
internal enum class AssetType(val label: String) {
    SAVINGS_POCKET("Savings Pocket"), TIME_DEPOSIT("Time Deposit"), UNIT_ASSET("Unit Asset");
    val group get() = if (this == SAVINGS_POCKET) AssetGroup.SAVINGS else AssetGroup.INVESTMENT
}

internal enum class UnitLabel(val key: String) { GRAM("gram"), UNIT("unit"), VALAS("valas") }

internal enum class GoldSource(val key: String, val label: String) {
    MANUAL("manual", "Manual"),
    PEGADAIAN("pegadaian", "Pegadaian"),
    ANTAM("logammulia", "Antam (Logam Mulia)"),
    GALERI_24("galeri24", "Galeri 24"),
    BRANKAS("brankaslm", "Brankas LM"),
    BSI("bankbsi", "Bank BSI"),
    PLUANG("pluang", "Pluang"),
    TREASURY("treasury", "Treasury"),
    INDOGOLD("indogold", "IndoGold"),
    LAKUEMAS("lakuemas", "Lakuemas"),
    ANEKA_LOGAM("anekalogam", "Aneka Logam"),
    CERMATI("cermati", "Cermati"),
    EMASKU("emasku", "Emasku"),
    HARGA_EMAS_COM("hargaemas-com", "Harga Emas.com"),
    HARGA_EMAS_NET("hargaemas-net", "Harga Emas.net"),
    HARGA_EMAS_ORG("hargaemas-org", "Harga Emas.org"),
    HARTADINATA_ABADI("hartadinataabadi", "Hartadinata Abadi"),
    KURS_DOLAR("kursdolar", "Kurs Dolar"),
    SAKUMAS("sakumas", "Sakumas"),
    SAMPOERNA_GOLD("sampoernagold", "Sampoerna Gold"),
}

internal data class GoldPrice(
    val source: GoldSource,
    val sell: Long,
    val buyback: Long,
    val date: LocalDate,
    val fetchedAt: Instant,
)

internal data class AssetPreferences(
    val autoSync: Boolean = false,
    val baseUrl: String = DEFAULT_GOLD_PRICE_ENDPOINT,
    val maturityReminders: Boolean = true,
    val refreshRequiresConfirmation: Boolean = false,
) {
    val automaticRefreshEnabled get() = autoSync && !refreshRequiresConfirmation
}

internal data class AssetDetails(
    val name: String,
    val type: AssetType,
    val start: LocalDate,
    val institution: String? = null,
    val iconKey: String = "ph-piggy-bank",
    val colorHex: String = "#40A02B",
    val target: Long? = null,
    val annualRate: Double? = null,
    val tax: Boolean = false,
    val maturity: LocalDate? = null,
    val unit: UnitLabel? = null,
    val source: GoldSource? = null,
    val manualPrice: Long? = null,
    val notes: String? = null,
) {
    init {
        require(name.isNotBlank() && name.length <= 120)
        require(colorHex.matches(Regex("#[0-9a-fA-F]{6}")))
        require(target == null || target > 0 && type == AssetType.SAVINGS_POCKET)
        require(annualRate == null || annualRate.isFinite() && annualRate in 0.0..100.0 && type != AssetType.UNIT_ASSET)
        require((type == AssetType.TIME_DEPOSIT) == (maturity != null))
        require(maturity == null || maturity > start && annualRate != null)
        require((type == AssetType.UNIT_ASSET) == (unit != null && source != null))
        require(source == null || source == GoldSource.MANUAL || unit == UnitLabel.GRAM)
        require(manualPrice == null || manualPrice > 0 && type == AssetType.UNIT_ASSET)
    }
}

internal data class SavingsAsset(
    val id: String,
    val details: AssetDetails,
    val principal: Long,
    val quantity: Long?,
    val active: Boolean,
) {
    val group get() = details.type.group

    fun price(quotes: Map<GoldSource, GoldPrice>): Long? = details.manualPrice ?: quotes[details.source]?.buyback

    fun value(quotes: Map<GoldSource, GoldPrice>): Long {
        if (!active) return 0
        val price = price(quotes)
        return if (quantity == null || price == null) principal else assetMultiplyDivide(quantity, price, MICROS_PER_UNIT, round = true)
    }
}

internal enum class AssetEventKind { OPEN, ADD_FUNDS, WITHDRAW, DISBURSE, ROLLOVER, BUY, SELL, REVALUE }

internal data class AssetEvent(
    val id: Long,
    val assetId: String,
    val group: AssetGroup,
    val kind: AssetEventKind,
    val valueDelta: Long,
    val walletDelta: Long,
    val walletTx: Long?,
    val profitTx: Long?,
    val profitAffectsWallet: Boolean,
    val at: Instant,
)

internal data class AssetBook(
    val flags: Map<FeatureFlag, Boolean> = emptyMap(),
    val holdings: List<SavingsAsset> = emptyList(),
    val events: List<AssetEvent> = emptyList(),
    val quotes: Map<GoldSource, GoldPrice> = emptyMap(),
    val preferences: AssetPreferences = AssetPreferences(),
) {
    val investmentsEnabled get() = flags[FeatureFlag.INVESTMENTS] ?: FeatureFlag.INVESTMENTS.defaultEnabled
    val visible get() = holdings.filter { it.active && (it.group == AssetGroup.SAVINGS || investmentsEnabled) }
    fun total(group: AssetGroup) = holdings.asSequence().filter { it.active && it.group == group }
        .fold(0L) { sum, asset -> addIdr(sum, asset.value(quotes)) }
}

internal data class DepositInterest(val gross: Long, val withholding: Long) {
    val net get() = gross - withholding
}

internal object AssetAccounting {
    fun defaultTax(principal: Long) = principal > 7_500_000L

    fun interest(principal: Long, annualRate: Double, start: LocalDate, end: LocalDate, tax: Boolean): DepositInterest {
        require(annualRate.isFinite() && annualRate in 0.0..100.0 && end >= start)
        val rateMicros = (annualRate * MICROS_PER_UNIT).roundToLong()
        val gross = assetMultiplyDivide(principal, rateMicros * start.daysUntil(end), 36_500_000_000L, round = true)
        return DepositInterest(gross, if (tax) gross / 5L else 0L)
    }

    fun maturity(start: LocalDate, months: Int): LocalDate {
        require(months in 1..120)
        return start.plus(months, DateTimeUnit.MONTH)
    }

    fun rolloverMaturity(start: LocalDate, end: LocalDate, newStart: LocalDate): LocalDate {
        val months = listOf(1, 3, 6, 12).firstOrNull { maturity(start, it) == end }
        return if (months == null) newStart.plusDays(start.daysUntil(end)) else maturity(newStart, months)
    }

    fun costForSale(principal: Long, held: Long, sold: Long): Long {
        require(sold in 1..held)
        return assetMultiplyDivide(principal, sold, held, round = true)
    }

    fun allocation(principal: Long, wallet: Long?): Long {
        require(principal >= 0)
        return if (wallet == null) 0L else -principal
    }

    fun dailyAllowance(target: Long, spent: Long, walletAssetDelta: Long, daysLeft: Int): Long {
        require(target >= 0L && spent >= 0L && daysLeft > 0)
        return addIdr(target - spent, walletAssetDelta).coerceAtLeast(0L) / daysLeft
    }
}

/** Integer multiply/divide with exact remainder and no overflow in the intermediate product. */
internal fun assetMultiplyDivide(value: Long, factor: Long, divisor: Long, round: Boolean): Long {
    require(value >= 0 && factor >= 0 && divisor > 0)
    if (value == 0L || factor == 0L) return 0L
    if (value <= Long.MAX_VALUE / factor) {
        val product = value * factor
        val result = product / divisor
        return if (round && product % divisor >= divisor / 2 + divisor % 2) addIdr(result, 1) else result
    }

    val quotient = value / divisor
    val remainder = value % divisor
    var total = 0L
    var rest = 0L
    fun carry(amount: Long) {
        if (rest >= divisor - amount) {
            rest -= divisor - amount
            total = addIdr(total, 1L)
        } else rest += amount
    }
    for (bit in (63 - factor.countLeadingZeroBits()) downTo 0) {
        total = addIdr(total, total)
        carry(rest)
        if (factor and (1L shl bit) != 0L) {
            total = addIdr(total, quotient)
            carry(remainder)
        }
    }
    return if (round && rest >= divisor / 2 + divisor % 2) addIdr(total, 1L) else total
}

internal fun parseAssetMicros(text: String): Long? {
    val parts = text.trim().replace(',', '.').split('.')
    if (parts.size !in 1..2 || parts[0].isEmpty() && parts.size == 1 ||
        parts.any { it.any { char -> char !in '0'..'9' } }) return null
    val whole = if (parts[0].isEmpty()) 0L else parts[0].toLongOrNull() ?: return null
    val fraction = parts.getOrElse(1) { "" }
    if (fraction.length > 6 || whole > Long.MAX_VALUE / MICROS_PER_UNIT) return null
    val raw = whole * MICROS_PER_UNIT
    val tail = fraction.padEnd(6, '0').toLong()
    return if (raw <= Long.MAX_VALUE - tail) raw + tail else null
}

internal fun Long.formatAssetUnits(): String {
    val fraction = (this % MICROS_PER_UNIT).toString().padStart(6, '0').trimEnd('0')
    return (this / MICROS_PER_UNIT).toString() + if (fraction.isEmpty()) "" else ".$fraction"
}
