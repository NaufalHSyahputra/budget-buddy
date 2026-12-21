package app.financialgps.data

import app.financialgps.domain.AssetGroup
import app.financialgps.domain.FeatureDisableGuard
import app.financialgps.domain.FeatureAvailability
import app.financialgps.domain.featureAvailability
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.FeatureFlagManager
import app.financialgps.domain.FeaturePlatform
import app.financialgps.data.sql.FinanceQueries
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal const val PLATFORM_FEATURE_DEFAULTS = "feature_platform_defaults_v2_1_2"
internal const val MINIMAL_FEATURE_DEFAULTS = "feature_platform_defaults_v2_1_5"
internal const val LINKED_FEATURE_RECOMMENDATIONS = "linked_feature_recommendations_v2_1_5"
internal const val RECURRING_NO_BACKFILL = "recurring_no_backfill_after_local_pause"
internal const val GOLD_REFRESH_REQUIRES_CONFIRMATION = "gold_refresh_v2_1_2_requires_confirmation"

internal fun FinanceQueries.readFeatureFlags(platform: FeaturePlatform): Map<FeatureFlag, Boolean> {
    val saved = featureFlags().executeAsList().associate { it.key to (it.is_enabled != 0L) }
    val usePlatformDefaults = saved[PLATFORM_FEATURE_DEFAULTS] == true
    val useMinimalDefaults = saved[MINIMAL_FEATURE_DEFAULTS] == true
    return FeatureFlag.entries.associateWith { flag ->
        val desired = saved[flag.key] ?: when {
            useMinimalDefaults -> false
            usePlatformDefaults -> flag.recommended(platform)
            else -> flag.legacyEnabled
        }
        featureAvailability(desired, platform.supports(flag)) == FeatureAvailability.READY
    }
}

internal class FeatureFlagRepository(private val store: FinanceStore) {
    fun load() = store.read { readFeatureFlags(store.featurePlatform) }

    fun save(choices: Map<FeatureFlag, Boolean>) = withDatabaseLock {
        store.write {
            if (choices[FeatureFlag.RECURRING] == false && readFeatureFlags(store.featurePlatform)[FeatureFlag.RECURRING] == true) {
                putFeatureFlag(RECURRING_NO_BACKFILL, 1L)
            }
            choices.forEach { (flag, enabled) -> putFeatureFlag(flag.key, enabled.toSqlFlag()) }
        }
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

        override val warning = "Holdings still count toward Net Balance. This device pauses investment reminders and price refresh."
    })

    override val flagsState = all.asStateFlow()
    override fun observe(flag: FeatureFlag) = perFlag.getValue(flag).asStateFlow()
    override fun isEnabled(flag: FeatureFlag) = all.value.getValue(flag)
    override fun supports(flag: FeatureFlag) = store.featurePlatform.supports(flag)
    override fun recommendedDefaults(): Map<FeatureFlag, Boolean> =
        FeatureFlag.entries.filter { supports(it) && it != FeatureFlag.SYNC }
            .associateWith { it.recommended(store.featurePlatform) }
    override fun disableWarning(flag: FeatureFlag): String? =
        if (!isEnabled(flag)) null else when (flag) {
            FeatureFlag.NOTIFICATIONS, FeatureFlag.INBOX -> store.read {
                "Pending drafts are saved. Enable Draft Inbox or Notification automation to review them."
                    .takeIf { pendingStagingCount().executeAsOne() > 0 }
            }
            FeatureFlag.RECURRING -> store.read {
                "This device stops recurring work. Active schedules and existing entries are saved."
                    .takeIf { recurringSeries().executeAsList().any { it.status == "ACTIVE" } }
            }
            else -> guards[flag]?.takeIf { it.hasActiveData() }?.warning
        }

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

    suspend fun finishLinkedRecommendations(choices: Set<FeatureFlag>) = withContext(storageDispatcher) {
        require(choices.all { it != FeatureFlag.SYNC && supports(it) })
        withDatabaseLock {
            store.write {
                if (featureFlags().executeAsList().any { it.key == LINKED_FEATURE_RECOMMENDATIONS && it.is_enabled == 1L }) {
                    choices.forEach { putFeatureFlag(it.key, 1L) }
                    putFeatureFlag(LINKED_FEATURE_RECOMMENDATIONS, 0L)
                }
            }
            reload()
        }
    }

    fun reload() = publish(repository.load())

    private fun publish(values: Map<FeatureFlag, Boolean>) {
        all.value = values
        perFlag.forEach { (flag, state) -> state.value = values.getValue(flag) }
    }
}
