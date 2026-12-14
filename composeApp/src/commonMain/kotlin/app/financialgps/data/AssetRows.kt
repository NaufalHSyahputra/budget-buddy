package app.financialgps.data

import app.financialgps.data.sql.AssetEvents
import app.financialgps.data.sql.FinanceQueries
import app.financialgps.data.sql.Gold_price_cache
import app.financialgps.data.sql.Savings_investment_accounts
import app.financialgps.domain.AssetBook
import app.financialgps.domain.AssetDetails
import app.financialgps.domain.AssetEvent
import app.financialgps.domain.AssetEventKind
import app.financialgps.domain.AssetGroup
import app.financialgps.domain.AssetPreferences
import app.financialgps.domain.AssetType
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.FeaturePlatform
import app.financialgps.domain.GoldPrice
import app.financialgps.domain.GoldSource
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.SavingsAsset
import app.financialgps.domain.UnitLabel
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

internal fun FinanceQueries.readAssetPreferences() = assetPreferences().executeAsOneOrNull()?.let {
    AssetPreferences(it.auto_sync_gold_price != 0L, it.gold_price_base_url, it.maturity_reminders != 0L,
        it.auto_sync_gold_price != 0L && featureFlags().executeAsList().any {
            flag -> flag.key == GOLD_REFRESH_REQUIRES_CONFIRMATION && flag.is_enabled == 1L
        })
} ?: AssetPreferences()

internal fun FinanceQueries.readGoldPrices() = goldPrices().executeAsList().mapNotNull(Gold_price_cache::toQuote)
    .associateBy(GoldPrice::source)

private fun Gold_price_cache.toQuote(): GoldPrice? {
    val source = GoldSource.entries.firstOrNull { it.key == source_key } ?: return null
    return GoldPrice(source, sell_price_idr, buyback_price_idr, LocalDate.parse(recorded_date),
        Instant.fromEpochMilliseconds(fetched_at_epoch))
}

internal fun Savings_investment_accounts.toHolding(): SavingsAsset {
    val type = AssetType.valueOf(asset_type)
    val details = AssetDetails(
        name, type, LocalDate.fromEpochDays(start_date_epoch), institution_name, icon_key, color_hex, target_idr,
        annual_rate_percent, tax_enabled != 0L, maturity_date_epoch?.let(LocalDate::fromEpochDays),
        UnitLabel.entries.firstOrNull { it.key == unit_label },
        GoldSource.entries.firstOrNull { it.key == unit_price_source }, manual_unit_price_idr, notes,
    )
    return SavingsAsset(id, details, principal_idr, unit_quantity_micro, is_active != 0L)
}

internal fun AssetEvents.toEvent() = AssetEvent(
    id, asset_id, AssetGroup.valueOf(module_group), AssetEventKind.valueOf(kind),
    value_delta_idr, wallet_delta_idr, wallet_transaction_id, profit_transaction_id,
    profit_affects_wallet != 0L, Instant.fromEpochMilliseconds(event_at),
)

internal fun FinanceQueries.readAssetBook(flags: Map<FeatureFlag, Boolean> = emptyMap()): AssetBook {
    val holdings = assets().executeAsList().map(Savings_investment_accounts::toHolding)
    val ids = holdings.mapTo(mutableSetOf()) { it.id }
    return AssetBook(flags, holdings,
        assetEvents().executeAsList().filter { it.asset_id in ids }.map(AssetEvents::toEvent), readGoldPrices(), readAssetPreferences())
}

internal fun List<LedgerEntry>.attachAssetLinks(events: List<AssetEvent>): List<LedgerEntry> {
    if (events.isEmpty()) return this
    val transfers = events.mapNotNull { event -> event.walletTx?.let { it to event.assetId } }.toMap()
    val profits = events.mapNotNull { event -> event.profitTx?.let { it to event } }.toMap()
    return map { entry ->
        val transfer = transfers[entry.id]
        val profit = profits[entry.id]
        when {
            transfer != null -> entry.copy(assetId = transfer, isAssetTransfer = true)
            profit != null -> entry.copy(assetId = profit.assetId, nonCashAssetProfit = !profit.profitAffectsWallet)
            else -> entry
        }
    }
}
