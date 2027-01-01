package app.financialgps.data

import app.financialgps.data.sql.FinanceQueries
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.FeaturePlatform
import app.financialgps.domain.balanceAfterLedgerChanges
import app.financialgps.domain.subtractIdr
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal data class CardBalanceObservation(val balance: Long, val at: Instant, val zone: TimeZone)

internal fun FinanceQueries.recordCardBalanceObservation(
    walletId: Long, balance: Long, observedAt: Instant, zone: TimeZone, now: Instant, featurePlatform: FeaturePlatform,
): Boolean {
    if (availableCardWallet(walletId, featurePlatform) == null || balance < 0L ||
        observedAt < Instant.fromEpochMilliseconds(0L) || observedAt > now
    ) return false
    val epoch = observedAt.toEpochMilliseconds()
    val current = cardBalanceObservation(walletId).executeAsOneOrNull()
    if (current != null && current.observed_at_epoch >= epoch) {
        return current.observed_at_epoch == epoch && current.balance_idr == balance && current.observed_zone == zone.id
    }
    putCardBalanceObservation(walletId, epoch, zone.id, balance)
    return true
}

internal fun FinanceStore.cardBalanceObservation(walletId: Long): CardBalanceObservation? = read {
    if (availableCardWallet(walletId, featurePlatform) == null) return@read null
    readCardBalanceObservation(walletId)
}

private fun FinanceQueries.readCardBalanceObservation(walletId: Long): CardBalanceObservation? =
    cardBalanceObservation(walletId).executeAsOneOrNull()?.let {
        val zone = try {
            TimeZone.of(it.observed_zone)
        } catch (_: IllegalArgumentException) {
            return null
        }
        CardBalanceObservation(it.balance_idr, Instant.fromEpochMilliseconds(it.observed_at_epoch), zone)
    }

private fun FinanceQueries.availableCardWallet(walletId: Long, platform: FeaturePlatform) =
    if (readFeatureFlags(platform)[FeatureFlag.SMART_CARD_REVIEW] == true) {
        account(walletId).executeAsOneOrNull()?.takeIf {
            it.is_archived == 0L && it.account_group == AccountGroup.E_WALLET.name
        }
    } else null

internal data class CardBalanceComparison(
    val observation: CardBalanceObservation,
    val currentLedgerBalance: Long,
    val ledgerAtObservation: Long?,
    val difference: Long?,
)

internal fun FinanceStore.compareCardBalance(walletId: Long): CardBalanceComparison? = read {
    val wallet = availableCardWallet(walletId, featurePlatform) ?: return@read null
    val observed = readCardBalanceObservation(walletId) ?: return@read null
    val unresolved = CardBalanceComparison(observed, wallet.balance, null, null)
    if (observed.at.toEpochMilliseconds() < wallet.created_at) return@read unresolved

    val observedDay = observed.at.toLocalDateTime(observed.zone).date
    val observedMinute = observed.at.epochSeconds / 60L
    val movements = filteredTransactions(TransactionFilter(accountId = walletId)).filter { it.effectOn(walletId) != 0L }
    // Ledger timestamps have no general precision marker. A same-minute entry or a date-only
    // entry stored at local midnight may straddle the observation even with a stored Instant.
    val ambiguous = movements.any {
        val timestamp = it.details.transactionAt
        val local = timestamp.toLocalDateTime(observed.zone)
        timestamp.epochSeconds / 60L == observedMinute ||
            (local.date == observedDay && local.time == LocalTime(0, 0) && it.details.categoryId != INITIAL_BALANCE_CATEGORY)
    }
    if (ambiguous) return@read unresolved

    val laterMovements = movements.filter { it.details.transactionAt > observed.at }
    try {
        val historical = balanceAfterLedgerChanges(wallet.balance, walletId, laterMovements, emptyList())
        CardBalanceComparison(observed, wallet.balance, historical, subtractIdr(observed.balance, historical))
    } catch (_: IllegalStateException) {
        unresolved
    }
}
