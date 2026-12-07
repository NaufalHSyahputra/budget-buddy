package app.financialgps.domain

import kotlinx.coroutines.flow.StateFlow

enum class FeatureFlag(
    val key: String,
    val defaultEnabled: Boolean,
    val title: String,
    val description: String,
    val iconKey: String,
) {
    INVESTMENTS(
        "feature_investments_enabled", false, "Investments",
        "Track time deposits (Deposito Blu/Jago), gold, and unit-based assets.", "ph-trend-up",
    ),
}

internal interface FeatureDisableGuard {
    fun hasActiveData(): Boolean
    val warning: String
}

internal interface FeatureFlagManager {
    val flagsState: StateFlow<Map<FeatureFlag, Boolean>>
    fun observe(flag: FeatureFlag): StateFlow<Boolean>
    fun isEnabled(flag: FeatureFlag): Boolean
    fun disableWarning(flag: FeatureFlag): String?
    suspend fun setEnabled(flag: FeatureFlag, enabled: Boolean)
}
