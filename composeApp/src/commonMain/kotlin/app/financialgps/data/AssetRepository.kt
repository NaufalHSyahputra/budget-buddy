package app.financialgps.data

import app.financialgps.data.sql.FinanceQueries
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AssetAccounting
import app.financialgps.domain.AssetDetails
import app.financialgps.domain.AssetEventKind
import app.financialgps.domain.AssetGroup
import app.financialgps.domain.AssetPreferences
import app.financialgps.domain.AssetType
import app.financialgps.domain.CategoryType
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.GoldPrice
import app.financialgps.domain.GoldSource
import app.financialgps.domain.reachedSavingsTarget
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.SavingsAsset
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.domain.addIdr
import app.financialgps.domain.subtractIdr
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
internal class AssetRepository(private val store: FinanceStore, private val clock: Clock) {
    private fun FinanceQueries.requireAvailable(type: AssetType) {
        if (type.group == AssetGroup.INVESTMENT) check(store.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
    }

    fun create(
        details: AssetDetails, principal: Long, quantity: Long?, sourceWallet: Long?,
        optIn: Boolean = false, taxOverride: Boolean? = null,
    ): String =
        store.write {
            requireAvailable(details.type)
            require(principal >= 0L && (details.type != AssetType.TIME_DEPOSIT || principal > 0L))
            require(if (details.type == AssetType.UNIT_ASSET) quantity != null && quantity > 0L else quantity == null)
            val date = clock.now()
            val zone = TimeZone.currentSystemDefault()
            require(details.start <= date.toLocalDateTime(zone).date)
            val id = Uuid.random().toString()
            val now = date.toEpochMilliseconds()
            val tax = details.type == AssetType.TIME_DEPOSIT && (taxOverride ?: AssetAccounting.defaultTax(principal))
            insertAsset(
                id, details.name.trim(), details.type.group.name, details.type.name, details.institution.cleanedAssetText(),
                details.iconKey, details.colorHex, principal, details.target, details.annualRate, tax.toSqlFlag(),
                details.start.toEpochDays(), details.maturity?.toEpochDays(), details.unit?.key, quantity,
                details.source?.key, details.manualPrice, details.notes.cleanedAssetText(), now, now,
            )
            sourceWallet?.let { linkAssetWallet(it, id) }
            val holding = requireAsset(id)
            val delta = AssetAccounting.allocation(principal, sourceWallet)
            val at = if (sourceWallet == null && details.type == AssetType.TIME_DEPOSIT && details.start < date.toLocalDateTime(zone).date)
                details.start.atStartOfDayIn(zone) else date
            post(holding, AssetEventKind.OPEN, holding.value(readGoldPrices()), at, sourceWallet, delta,
                principalDelta = principal.takeIf { details.type == AssetType.UNIT_ASSET })
            if (optIn && details.source != null && details.source != GoldSource.MANUAL) {
                savePreferences(readAssetPreferences().copy(autoSync = true))
            }
            id
        }

    fun edit(id: String, details: AssetDetails) = store.write {
        val previous = requireAsset(id)
        require(details.type == previous.details.type && details.start == previous.details.start)
        val at = clock.now()
        val prices = readGoldPrices()
        updateAssetDetails(
            details.name.trim(), details.institution.cleanedAssetText(), details.iconKey, details.colorHex, details.target,
            details.annualRate, details.tax.toSqlFlag(), details.start.toEpochDays(), details.maturity?.toEpochDays(),
            details.unit?.key, details.source?.key, details.manualPrice, details.notes.cleanedAssetText(), at.toEpochMilliseconds(), id,
        )
        val change = subtractIdr(requireAsset(id).value(prices), previous.value(prices))
        if (change != 0L) post(previous, AssetEventKind.REVALUE, change, at)
    }

    fun moveSavings(id: String, wallet: Long, amount: Long, withdraw: Boolean) = store.write {
        val current = requireAsset(id)
        require(amount > 0L)
        val change = if (withdraw) -amount else amount
        changeSavingsBalance(current, wallet, change)
    }

    fun setSavingsBalance(id: String, wallet: Long, target: Long) = store.write {
        val current = requireAsset(id)
        require(target >= 0L)
        val change = subtractIdr(target, current.principal)
        change != 0L && changeSavingsBalance(current, wallet, change)
    }

    internal fun topUpFromAutomation(queries: FinanceQueries, id: String, wallet: Long, amount: Long, at: Instant): Long =
        with(queries) {
            require(amount > 0L)
            changeSavingsBalance(requireAsset(id), wallet, amount, at)
            checkNotNull(lastInsertedAssetWalletTransaction().executeAsOne().wallet_transaction_id)
        }

    private fun FinanceQueries.changeSavingsBalance(
        current: SavingsAsset, wallet: Long, change: Long, at: Instant = clock.now(),
    ): Boolean {
        require(current.details.type == AssetType.SAVINGS_POCKET && change != 0L)
        val updated = current.copy(principal = addIdr(current.principal, change))
        require(updated.principal >= 0L)
        updatePosition(updated, at)
        post(current, if (change < 0L) AssetEventKind.WITHDRAW else AssetEventKind.ADD_FUNDS, change, at, wallet, -change)
        return reachedSavingsTarget(current.principal, updated.principal, current.details.target)
    }

    fun buyMore(id: String, quantity: Long, cost: Long, wallet: Long?) = store.write {
        val current = requireAsset(id)
        val held = requireNotNull(current.quantity)
        require(quantity > 0L && cost > 0L)
        val quotes = readGoldPrices()
        val updated = current.copy(quantity = addIdr(held, quantity), principal = addIdr(current.principal, cost))
        val now = clock.now()
        updatePosition(updated, now)
        post(current, AssetEventKind.BUY, subtractIdr(updated.value(quotes), current.value(quotes)), now, wallet,
            AssetAccounting.allocation(cost, wallet), principalDelta = cost)
    }

    fun sell(id: String, quantity: Long, proceeds: Long, wallet: Long) = store.write {
        val current = requireAsset(id)
        val held = requireNotNull(current.quantity)
        require(proceeds > 0L)
        val cost = AssetAccounting.costForSale(current.principal, held, quantity)
        val updated = current.copy(quantity = held - quantity, principal = current.principal - cost, active = held != quantity)
        val quotes = readGoldPrices()
        val now = clock.now()
        updatePosition(updated, now)
        post(current, AssetEventKind.SELL, subtractIdr(updated.value(quotes), current.value(quotes)), now, wallet,
            // Credit the sale once. The realized gain/loss is a separate reporting entry.
            proceeds, profit = proceeds - cost, profitAffectsWallet = false, principalDelta = -cost)
    }

    fun settleDeposit(id: String, wallet: Long?, interest: Long, rollover: Boolean, compound: Boolean = false,
        nextMaturity: LocalDate? = null) = store.write {
        val current = requireAsset(id)
        require(current.details.type == AssetType.TIME_DEPOSIT && interest >= 0L)
        require(rollover || !compound)
        require(wallet != null || rollover && (compound || interest == 0L))
        val now = clock.now()
        val today = now.toLocalDateTime(TimeZone.currentSystemDefault()).date
        val originalEnd = requireNotNull(current.details.maturity)
        val updated = if (!rollover) current.copy(active = false) else {
            val start = if (today > originalEnd) today else originalEnd
            val maturity = nextMaturity ?: AssetAccounting.rolloverMaturity(current.details.start, originalEnd, start)
            require(maturity > start)
            current.copy(
                details = current.details.copy(start = start, maturity = maturity),
                principal = if (compound) addIdr(current.principal, interest) else current.principal,
            )
        }
        updatePosition(updated, now)
        post(current, if (rollover) AssetEventKind.ROLLOVER else AssetEventKind.DISBURSE,
            (if (updated.active) updated.principal else 0L) - current.principal, now, wallet,
            if (rollover) 0L else current.principal, profit = interest, profitAffectsWallet = !compound)
    }

    fun updatePreferences(confirmAutoSync: Boolean = false, transform: (AssetPreferences) -> AssetPreferences) = store.write {
        val current = readAssetPreferences()
        val updated = transform(current)
        savePreferences(updated)
        if (current.refreshRequiresConfirmation && (confirmAutoSync || !updated.autoSync)) {
            putFeatureFlag(GOLD_REFRESH_REQUIRES_CONFIRMATION, 0L)
        }
    }

    private fun FinanceQueries.savePreferences(settings: AssetPreferences) {
        val base = settings.baseUrl.trim().trimEnd('/')
        val url = Url(base)
        require(base.startsWith("https://", ignoreCase = true) && base.length <= 512 && url.protocol == URLProtocol.HTTPS &&
            url.host.isNotBlank() && url.user == null && url.password == null && base.none { it.isWhitespace() || it in "?#\\" })
        putAssetPreferences(settings.autoSync.toSqlFlag(), base, settings.maturityReminders.toSqlFlag())
    }

    fun cachePrices(price: GoldPrice, endpoint: String, manual: Boolean = true) = store.write {
        val preferences = readAssetPreferences()
        val allowed = if (manual) store.featureFlags.isEnabled(FeatureFlag.INVESTMENTS) else preferences.automaticRefreshEnabled
        require(allowed && preferences.baseUrl == endpoint)
        val before = readGoldPrices()
        val cached = before[price.source]
        if (cached != null && (cached.date > price.date || cached.fetchedAt > price.fetchedAt)) return@write
        putGoldPrice(price.source.key, price.source.label, price.sell, price.buyback, price.date.toString(),
            price.fetchedAt.toEpochMilliseconds())
        val after = before + (price.source to price)
        for (row in assets().executeAsList()) {
            val holding = row.toHolding()
            if (!holding.active || holding.details.source != price.source || holding.details.manualPrice != null) continue
            val delta = subtractIdr(holding.value(after), holding.value(before))
            if (delta != 0L) post(holding, AssetEventKind.REVALUE, delta, price.fetchedAt)
        }
    }

    private fun FinanceQueries.requireAsset(id: String): SavingsAsset {
        val holding = requireNotNull(asset(id).executeAsOneOrNull()) { "Holding no longer exists" }.toHolding()
        requireAvailable(holding.details.type)
        check(holding.active) { "Holding is closed" }
        return holding
    }

    private fun FinanceQueries.updatePosition(holding: SavingsAsset, at: Instant) = updateAssetPosition(
        holding.principal, holding.quantity, holding.active.toSqlFlag(), holding.details.start.toEpochDays(),
        holding.details.maturity?.toEpochDays(), at.toEpochMilliseconds(), holding.id,
    )

    private fun FinanceQueries.post(
        holding: SavingsAsset, kind: AssetEventKind, valueDelta: Long, at: Instant, wallet: Long? = null,
        walletDelta: Long = 0L, profit: Long = 0L, profitAffectsWallet: Boolean = false, principalDelta: Long? = null,
    ) {
        val label = holding.details.name
        val account = wallet?.let { with(store) { requireActiveAccount(it) } }
        require(account == null || account.details.group != AccountGroup.CREDIT_CARD)
        require(walletDelta >= 0L || (account != null && account.balance >= -walletDelta)) { "Not enough in this wallet" }
        wallet?.let { linkAssetWallet(it, holding.id) }
        val transfer = if (walletDelta == 0L) null else
            movement(requireNotNull(wallet), walletDelta, BALANCE_CORRECTION_CATEGORY, "Asset transfer · $label", at)
        val pnl = if (profit == 0L) null else {
            // Compounded interest has no wallet effect. The current wallet is only a ledger label.
            val ledgerWallet = wallet ?: accounts().executeAsList().first { it.is_archived == 0L }.id
            val income = profit > 0
            val title = when {
                holding.details.type == AssetType.TIME_DEPOSIT -> "Interest & Dividends"
                income -> "Investment Gain"
                else -> "Investment Loss"
            }
            val category = with(store) { defaultCategory(title, "mauve", "trend-up",
                type = if (income) CategoryType.INCOME else CategoryType.EXPENSE) }
            movement(ledgerWallet, profit, category, "$title · $label", at)
        }
        val postedAt = clock.now()
        val (transferId, profitId) = with(store) {
            applyLedgerChanges(emptyList(), listOfNotNull(
                transfer?.let { LedgerEntry(0, it, isAssetTransfer = true) },
                pnl?.takeIf { profitAffectsWallet }?.let { LedgerEntry(0, it) },
            ))
            transfer?.let { insertLedger(it, postedAt, applyBalance = false) } to
                pnl?.let { insertLedger(it, postedAt, applyBalance = false) }
        }
        insertAssetEvent(holding.id, kind.name, valueDelta, walletDelta, transferId, profitId,
            profitAffectsWallet.toSqlFlag(), at.toEpochMilliseconds(), principalDelta)
    }

    private fun movement(wallet: Long, delta: Long, category: Long, note: String, at: Instant) = TransactionDetails(
        if (delta > 0L) TransactionType.INCOME else TransactionType.EXPENSE,
        if (delta > 0L) delta else -delta, wallet, categoryId = category, note = note, transactionAt = at,
    )
}

private fun String?.cleanedAssetText() = this?.trim()?.takeIf { it.isNotEmpty() }
