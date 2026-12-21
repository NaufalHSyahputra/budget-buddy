package app.financialgps.data

import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.GoldPrice
import app.financialgps.domain.GoldSource
import app.financialgps.domain.MICROS_PER_UNIT
import app.financialgps.domain.assetMultiplyDivide
import app.financialgps.domain.parseAssetMicros
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock
import kotlin.time.Instant

internal const val GOLD_AUTO_INTERVAL = 86_400_000L
internal const val GOLD_MANUAL_INTERVAL = 60_000L

internal fun goldRefreshDue(now: Long, last: Long?, interval: Long): Boolean =
    last == null || (now >= last && now - last >= interval)

internal enum class GoldRefreshResult { UPDATED, FROM_HISTORY, FROM_CACHE, TRY_AGAIN_SOON, UNAVAILABLE, SKIPPED }

internal class GoldPriceSyncService(
    private val store: FinanceStore,
    private val clock: Clock = Clock.System,
    private val download: suspend (String) -> String = ::downloadGoldPrice,
) {
    private data class Config(val enabled: Boolean, val base: String, val sources: Set<GoldSource>)

    suspend fun run() {
        kotlinx.coroutines.flow.combine(store.revision, store.featureFlags.observe(FeatureFlag.INVESTMENTS)) { _, visible -> visible }
            .map { visible ->
            withContext(storageDispatcher) {
                store.read {
                    val prefs = readAssetPreferences()
                    Config(
                        visible && prefs.automaticRefreshEnabled,
                        prefs.baseUrl, if (visible && prefs.automaticRefreshEnabled) assets().executeAsList().mapNotNull { row ->
                            row.toHolding().takeIf { it.active }?.details?.source?.takeUnless { it == GoldSource.MANUAL }
                        }.toSet() else emptySet(),
                    )
                }
            }
        }.distinctUntilChanged().collectLatest { config ->
            if (!config.enabled || config.sources.isEmpty()) return@collectLatest
            while (true) {
                config.sources.forEach { refresh(it, manual = false) }
                // The database enforces the interval across restarts and failed attempts.
                delay(GOLD_MANUAL_INTERVAL)
            }
        }
    }

    suspend fun refresh(source: GoldSource, manual: Boolean = true): GoldRefreshResult {
        if (source == GoldSource.MANUAL) return GoldRefreshResult.SKIPPED
        val requestedAt = clock.now().toEpochMilliseconds()
        val endpoint = when (val reservation = withContext(storageDispatcher) { reserve(source, requestedAt, manual) }) {
            is Reservation.Ready -> reservation.endpoint
            Reservation.Recent -> return GoldRefreshResult.TRY_AGAIN_SOON
            Reservation.Skipped -> return GoldRefreshResult.SKIPPED
        }
        if (!store.featureFlags.isEnabled(FeatureFlag.INVESTMENTS)) return GoldRefreshResult.SKIPPED
        val url = "$endpoint/api/prices/${source.key}"
        val latest = fetchQuote(url, source)
        // Keep automatic sync to one request. Manual refresh can check the same provider's history.
        val quote = latest ?: if (manual) fetchQuote("$url/history?length=50&material=gold", source, historical = true)
            else null
        return withContext(storageDispatcher) {
            val current = store.read { readGoldPrices()[source] }
            if (quote == null || current?.date?.let { it > quote.date } == true) {
                if (current != null) GoldRefreshResult.FROM_CACHE else GoldRefreshResult.UNAVAILABLE
            } else try {
                store.assetRepository.cachePrices(quote, endpoint, manual)
                if (latest == null) GoldRefreshResult.FROM_HISTORY else GoldRefreshResult.UPDATED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current != null) GoldRefreshResult.FROM_CACHE else GoldRefreshResult.UNAVAILABLE
            }
        }
    }

    private suspend fun fetchQuote(url: String, source: GoldSource, historical: Boolean = false): GoldPrice? =
        try {
            parse(download(url), source, clock.now(), historical)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }

    private sealed interface Reservation {
        data class Ready(val endpoint: String, val lastAutomatic: Long?) : Reservation
        data object Recent : Reservation
        data object Skipped : Reservation
    }

    private fun reserve(source: GoldSource, now: Long, manual: Boolean): Reservation = withDatabaseLock {
        val reservation = store.read {
            val preferences = readAssetPreferences()
            val allowed = store.featureFlags.isEnabled(FeatureFlag.INVESTMENTS) && (manual || preferences.automaticRefreshEnabled)
            if (!allowed) return@read Reservation.Skipped
            if (assets().executeAsList().none { it.is_active != 0L && it.unit_price_source == source.key }) return@read Reservation.Skipped
            val previous = goldAttempt(source.key).executeAsOneOrNull()
            if (!goldRefreshDue(now, previous?.last_request_at, GOLD_MANUAL_INTERVAL)) return@read Reservation.Recent
            val lastAutomatic = previous?.last_auto_at
            if (!manual) {
                val fresh = readGoldPrices()[source]?.fetchedAt?.toEpochMilliseconds()
                if (!goldRefreshDue(now, fresh, GOLD_AUTO_INTERVAL) || !goldRefreshDue(now, lastAutomatic, GOLD_AUTO_INTERVAL)) {
                    return@read Reservation.Skipped
                }
            }
            Reservation.Ready(preferences.baseUrl, if (manual) lastAutomatic else now)
        }
        if (reservation is Reservation.Ready) store.write { putGoldAttempt(source.key, now, reservation.lastAutomatic) }
        reservation
    }

    companion object {
        fun parse(payload: String, source: GoldSource, fetched: Instant, historical: Boolean = false): GoldPrice? = runCatching {
            require(source != GoldSource.MANUAL)
            val root = Json.parseToJsonElement(payload) as? JsonObject ?: return null
            if (root.string("success") == "false") return null
            val prices = when (val data = root["data"]) {
                is JsonArray -> data
                is JsonObject -> data["prices"] as? JsonArray
                else -> null
            } ?: return null
            val defaultDate = date(root.string("timestamp")) ?: fetched.toLocalDateTime(TimeZone.UTC).date
            val rows = prices.mapNotNull { raw ->
                val item = raw as? JsonObject ?: return@mapNotNull null
                if (item.string("weightUnit")?.trim()?.lowercase() !in setOf("gr", "gram", "g")) return@mapNotNull null
                if (item.string("currency")?.uppercase()?.let { it != "IDR" } == true ||
                    item.string("material")?.lowercase()?.let { it !in setOf("gold", "emas") } == true) return@mapNotNull null
                if (item.string("source")?.equals(source.key, ignoreCase = true) == false) return@mapNotNull null
                val weight = item.string("weight")?.let(::parseAssetMicros)?.takeIf { it > 0 } ?: return@mapNotNull null
                val sell = item.string("sellPrice")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                val buyback = item.string("buybackPrice")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                val recorded = date(item.string("recordedDate")) ?: if (historical) return@mapNotNull null else defaultDate
                PriceRow(weight, sell, buyback, recorded)
            }
            val perGram = compareBy<PriceRow> { it.weight != MICROS_PER_UNIT }
            val rank = if (historical) compareByDescending(PriceRow::date).then(perGram) else perGram.thenByDescending { it.date }
            val row = rows.minWithOrNull(rank.thenBy { it.weight }) ?: return null
            val sell = assetMultiplyDivide(row.sell, MICROS_PER_UNIT, row.weight, round = true)
            val buyback = assetMultiplyDivide(row.buyback, MICROS_PER_UNIT, row.weight, round = true)
            GoldPrice(source, sell, buyback, row.date, fetched).takeIf { sell > 0 && buyback > 0 }
        }.getOrNull()

        private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.content?.takeUnless { it == "null" }
        private fun date(value: String?) = value?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        private data class PriceRow(val weight: Long, val sell: Long, val buyback: Long, val date: LocalDate)
    }
}

private suspend fun downloadGoldPrice(url: String): String {
    val client = HttpClient {
        followRedirects = false
        install(HttpTimeout) {
            requestTimeoutMillis = 10_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 10_000
        }
    }
    try {
        val response = client.get(url)
        require(response.status.isSuccess())
        return response.bodyAsText()
    } finally {
        client.close()
    }
}
