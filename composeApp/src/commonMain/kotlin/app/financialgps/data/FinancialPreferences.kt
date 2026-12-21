package app.financialgps.data

import app.financialgps.data.sql.FinanceQueries
import app.financialgps.data.sql.Financial_preferences
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AppSettings
import app.financialgps.domain.PaydayRule
import app.financialgps.domain.SafeToSpendMethod
import app.financialgps.domain.WeekendAdjustment

internal const val CYCLE_PREFERENCE = "cycle"
internal const val LEGACY_CYCLE_RESOLVED = "legacy_cycle_choice_resolved_v2_1_5"
internal const val SPENDING_METHOD_PREFERENCE = "spending_method"
internal const val DEFAULT_WALLET_PREFERENCE = "default_wallet"
internal const val FAVORITE_WALLET_PREFIX = "favorite/"
internal const val ELIGIBLE_WALLET_PREFIX = "eligible/"

internal data class WalletPreferences(
    val favorites: Set<Long> = emptySet(),
    val eligibility: Map<Long, Boolean> = emptyMap(),
    val defaultWallet: Long? = null,
)

internal fun PaydayRule.preferenceValue(): String = "$day:${weekendAdjustment.name}"

internal fun String.toPaydayRuleOrNull(): PaydayRule? {
    val parts = split(':', limit = 2)
    val day = parts.first().toIntOrNull()?.takeIf { it in 1..31 } ?: return null
    val adjustment = WeekendAdjustment.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
    return PaydayRule(day, adjustment)
}

internal fun FinanceQueries.readLegacyCycle(): PaydayRule? {
    val flags = featureFlags().executeAsList()
    if (flags.any { (it.key == MINIMAL_FEATURE_DEFAULTS || it.key == LEGACY_CYCLE_RESOLVED) && it.is_enabled != 0L }) {
        return null
    }
    return settings().executeAsOne().toDomain().paydayRule.takeUnless { it == PaydayRule(1) }
}

internal fun FinanceQueries.cycleConflict(): Pair<PaydayRule, PaydayRule>? {
    val legacy = readLegacyCycle() ?: return null
    val shared = financialPreferences().executeAsList().firstOrNull { it.id == CYCLE_PREFERENCE }
        ?.preference_value?.toPaydayRuleOrNull() ?: return null
    return (legacy to shared).takeIf { legacy != shared }
}

internal fun FinanceQueries.applyFinancialSettings(local: AppSettings): AppSettings {
    val values = financialPreferences().executeAsList().associate { it.id to it.preference_value }
    val rawCycle = values[CYCLE_PREFERENCE]
    val cycle = if (rawCycle == null) readLegacyCycle() else rawCycle.toPaydayRuleOrNull()
    return local.copy(
        paydayDay = cycle?.day ?: 1,
        weekendAdjustment = cycle?.weekendAdjustment ?: WeekendAdjustment.EXACT_DATE,
        paydayConfigured = cycle != null,
        paydayInvalid = rawCycle != null && rawCycle != "calendar" && rawCycle.toPaydayRuleOrNull() == null,
        spendingMethod = SafeToSpendMethod.entries.firstOrNull { it.name == values[SPENDING_METHOD_PREFERENCE] }
            ?: if (values[SPENDING_METHOD_PREFERENCE] == null) SafeToSpendMethod.AVAILABLE_CASH else null,
    )
}

internal fun FinanceQueries.readWalletPreferences(): WalletPreferences {
    val values = financialPreferences().executeAsList().associate(Financial_preferences::asPreference)
    val walletIds = accounts().executeAsList().mapNotNull { row -> row.sync_id?.let { it to row.id } }.toMap()
    return WalletPreferences(
        favorites = values.mapNotNull { (key, value) ->
            if (value == "1" && key.startsWith(FAVORITE_WALLET_PREFIX)) walletIds[key.removePrefix(FAVORITE_WALLET_PREFIX)]
            else null
        }.toSet(),
        eligibility = buildMap {
            for ((key, value) in values) {
                if (!key.startsWith(ELIGIBLE_WALLET_PREFIX)) continue
                val wallet = walletIds[key.removePrefix(ELIGIBLE_WALLET_PREFIX)] ?: continue
                if (value == "0" || value == "1") put(wallet, value == "1")
            }
        },
        defaultWallet = walletIds[values[DEFAULT_WALLET_PREFERENCE]],
    )
}

internal fun FinanceQueries.putFinancialPreference(key: String, value: String) {
    insertFinancialPreference(key, value)
    updateFinancialPreference(value, key, value)
}

internal fun Account.spendingEligible(preferences: WalletPreferences): Boolean =
    !isArchived && details.group != AccountGroup.CREDIT_CARD &&
        (preferences.eligibility[id] ?: (details.group != AccountGroup.SAVINGS))

private fun Financial_preferences.asPreference() = id to preference_value

internal fun FinanceStore.setWalletFavorite(walletId: Long, favorite: Boolean) = write {
    val wallet = account(walletId).executeAsOne()
    require(wallet.deleted_at_epoch == null)
    putFinancialPreference(FAVORITE_WALLET_PREFIX + checkNotNull(wallet.sync_id), favorite.toSqlFlag().toString())
}

internal fun FinanceStore.setWalletSpendingEligibility(walletId: Long, eligible: Boolean) = write {
    val wallet = account(walletId).executeAsOne()
    require(wallet.deleted_at_epoch == null && wallet.is_archived == 0L && wallet.account_group != AccountGroup.CREDIT_CARD.name)
    putFinancialPreference(ELIGIBLE_WALLET_PREFIX + checkNotNull(wallet.sync_id), eligible.toSqlFlag().toString())
}

internal fun FinanceStore.setDefaultTransactionWallet(walletId: Long?) = write {
    val reference = walletId?.let {
        val wallet = account(it).executeAsOne()
        require(wallet.deleted_at_epoch == null && wallet.is_archived == 0L)
        checkNotNull(wallet.sync_id)
    }
    putFinancialPreference(DEFAULT_WALLET_PREFERENCE, reference.orEmpty())
}
