package app.financialgps.data

import app.financialgps.domain.AssetGroup
import app.financialgps.domain.FeatureDisableGuard
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.FeatureFlagManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal class FeatureFlagRepository(private val store: FinanceStore) {
    fun load() = store.read { readFeatureFlags() }

    fun save(flag: FeatureFlag, enabled: Boolean) = withDatabaseLock {
        store.write { putFeatureFlag(flag.key, enabled.toSqlFlag()) }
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

        override val warning = "Your holdings stay saved on this device. The Investments menu, gold price sync, " +
            "maturity reminders, and the investment total in Net Balance pause until you turn Investments back on."
    })

    override val flagsState = all.asStateFlow()
    override fun observe(flag: FeatureFlag) = perFlag.getValue(flag).asStateFlow()
    override fun isEnabled(flag: FeatureFlag) = all.value.getValue(flag)
    override fun disableWarning(flag: FeatureFlag): String? =
        guards[flag]?.takeIf { isEnabled(flag) && it.hasActiveData() }?.warning

    override suspend fun setEnabled(flag: FeatureFlag, enabled: Boolean) = withContext(storageDispatcher) {
        withDatabaseLock { publish(repository.save(flag, enabled)) }
    }

    fun reload() = publish(repository.load())

    private fun publish(values: Map<FeatureFlag, Boolean>) {
        all.value = values
        perFlag.forEach { (flag, state) -> state.value = values.getValue(flag) }
    }
}
