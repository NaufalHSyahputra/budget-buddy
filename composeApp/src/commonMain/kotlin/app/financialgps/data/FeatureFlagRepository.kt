package app.financialgps.data

import app.financialgps.domain.AssetGroup
import app.financialgps.domain.FeatureDisableGuard
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.FeatureFlagManager
import app.financialgps.domain.FeaturePlatform
import app.financialgps.data.sql.FinanceQueries
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal const val PLATFORM_FEATURE_DEFAULTS = "feature_platform_defaults_v2_1_2"
internal const val GOLD_REFRESH_REQUIRES_CONFIRMATION = "gold_refresh_v2_1_2_requires_confirmation"

internal fun FinanceQueries.readFeatureFlags(platform: FeaturePlatform): Map<FeatureFlag, Boolean> {
    val saved = featureFlags().executeAsList().associate { it.key to (it.is_enabled != 0L) }
    val usePlatformDefaults = saved[PLATFORM_FEATURE_DEFAULTS] == true
    return FeatureFlag.entries.associateWith { flag ->
        platform.supports(flag) && (saved[flag.key]
            ?: if (usePlatformDefaults) flag.recommended(platform) else flag.legacyEnabled)
    }
}

internal class FeatureFlagRepository(private val store: FinanceStore) {
    fun load() = store.read { readFeatureFlags(store.featurePlatform) }

    fun save(choices: Map<FeatureFlag, Boolean>) = withDatabaseLock {
        store.write { choices.forEach { (flag, enabled) -> putFeatureFlag(flag.key, enabled.toSqlFlag()) } }
        load()
    }
}

internal class StoreFeatureFlagManager(private val store: FinanceStore) : FeatureFlagManager {
    private val repository = FeatureFlagRepository(store)
    private val all = MutableStateFlow(repository.load())
    private val perFlag = FeatureFlag.entries.associateWith { MutableStateFlow(all.value.getValue(it)) }
    private val guards = mapOf(FeatureFlag.INVESTMENTS to object : FeatureDisableGuard {
        override fun hasActiveData(): Boolean = store.read {
            val quotes = readGoldPrices()
            assets().executeAsList().any {
                val holding = it.toHolding()
                holding.group == AssetGroup.INVESTMENT && holding.active && holding.value(quotes) > 0L
            }
        }

        override val warning = "Holdings still count toward Net Balance. Existing maturity reminders and your gold price settings remain active."
    })

    override val flagsState = all.asStateFlow()
    override fun observe(flag: FeatureFlag) = perFlag.getValue(flag).asStateFlow()
    override fun isEnabled(flag: FeatureFlag) = all.value.getValue(flag)
    override fun supports(flag: FeatureFlag) = store.featurePlatform.supports(flag)
    override fun recommendedDefaults(): Map<FeatureFlag, Boolean> =
        FeatureFlag.entries.filter { supports(it) && it != FeatureFlag.SYNC }
            .associateWith { it.recommended(store.featurePlatform) }
    override fun disableWarning(flag: FeatureFlag): String? =
        guards[flag]?.takeIf { isEnabled(flag) && it.hasActiveData() }?.warning

    override suspend fun setEnabled(flag: FeatureFlag, enabled: Boolean) = withContext(storageDispatcher) {
        require(!enabled || supports(flag)) { "Feature unavailable on this platform" }
        withDatabaseLock { publish(repository.save(mapOf(flag to enabled))) }
    }

    override suspend fun applyRecommendedDefaults() = withContext(storageDispatcher) {
        withDatabaseLock { publish(repository.save(recommendedDefaults())) }
    }

    suspend fun preserveConfiguredSync() = withContext(storageDispatcher) {
        withDatabaseLock {
            val hasChoice = store.read { featureFlags().executeAsList().any { it.key == FeatureFlag.SYNC.key } }
            if (!hasChoice && supports(FeatureFlag.SYNC)) publish(repository.save(mapOf(FeatureFlag.SYNC to true)))
        }
    }

    fun reload() = publish(repository.load())

    private fun publish(values: Map<FeatureFlag, Boolean>) {
        all.value = values
        perFlag.forEach { (flag, state) -> state.value = values.getValue(flag) }
    }
}
