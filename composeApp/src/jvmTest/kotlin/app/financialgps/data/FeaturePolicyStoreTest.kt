package app.financialgps.data

import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.FeaturePlatform
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeaturePolicyStoreTest {
    @Test
    fun freshStoresKeepOptionalToolsOffAcrossPlatformsAndRestarts() = withDirectory { dir ->
        for (platform in FeaturePlatform.entries) {
            val path = dir.resolve("${platform.name}.db").toString()
            val fresh = store(path, platform)
            assertFalse(fresh.settings.value.onboardingCompleted)
            assertEquals(emptySet(), fresh.featureFlags.flagsState.value.filterValues { it }.keys)
            assertEquals(fresh.featureFlags.flagsState.value, store(path, platform).featureFlags.flagsState.value)
        }
    }

    @Test
    fun upgradedPlatformPolicyPreservesImplicitAndExplicitChoices() = withDirectory { dir ->
        val path = dir.resolve("upgraded.db").toString()
        val original = store(path, FeaturePlatform.DESKTOP)
        original.write {
            putFeatureFlag("feature_platform_defaults_v2_1_5", 0)
            putFeatureFlag(PLATFORM_FEATURE_DEFAULTS, 1)
            putFeatureFlag(FeatureFlag.REPORTS.key, 0)
        }
        val upgraded = store(path, FeaturePlatform.DESKTOP)
        assertTrue(upgraded.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        assertTrue(upgraded.featureFlags.isEnabled(FeatureFlag.TIMELINE))
        assertFalse(upgraded.featureFlags.isEnabled(FeatureFlag.REPORTS))
    }

    @Test
    fun emptyLegacyBackupPreservesMissingDefaultsAndExplicitFalse() = withDirectory { dir ->
        val path = dir.resolve("existing.db").toString()
        val seed = store(path, FeaturePlatform.DESKTOP)
        // Recreate the preference rows of a pre-policy database with no wallets or completed onboarding.
        FinanceSchema.open(path).use { it.execSQL("DELETE FROM feature_flags") }
        val legacy = store(path, FeaturePlatform.DESKTOP)
        assertEquals(0L, legacy.walletCount.value)
        assertFalse(legacy.settings.value.onboardingCompleted)
        assertFalse(legacy.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        assertTrue(legacy.featureFlags.isEnabled(FeatureFlag.INTELLIGENCE))
        runBlocking { legacy.featureFlags.setEnabled(FeatureFlag.INTELLIGENCE, false) }
        val backup = dir.resolve("backup.db").toString()
        SQLitePortabilityService(legacy).exportDatabaseFile(backup)

        val portability = SQLitePortabilityService(seed)
        portability.resetAllData()
        assertFalse(seed.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        assertFalse(seed.featureFlags.isEnabled(FeatureFlag.INTELLIGENCE))
        portability.validateAndRestoreDatabaseFile(backup)
        assertFalse(seed.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        assertFalse(seed.featureFlags.isEnabled(FeatureFlag.INTELLIGENCE))
        assertFalse(store(path, FeaturePlatform.DESKTOP).featureFlags.isEnabled(FeatureFlag.INTELLIGENCE))
    }

    @Test
    fun recommendedDefaultsKeepSyncChoiceAndDoNotCreateLedgerChanges() = withDirectory { dir ->
        val store = store(dir.resolve("desktop.db").toString(), FeaturePlatform.DESKTOP)
        val revision = store.syncRevision.value
        val settings = store.settings.value
        runBlocking {
            store.featureFlags.setEnabled(FeatureFlag.SYNC, true)
            store.featureFlags.setEnabled(FeatureFlag.REPORTS, false)
            store.featureFlags.applyRecommendedDefaults()
            store.featureFlags.applyRecommendedDefaults()
        }
        assertTrue(store.featureFlags.isEnabled(FeatureFlag.SYNC))
        assertTrue(store.featureFlags.isEnabled(FeatureFlag.REPORTS))
        assertEquals(revision, store.syncRevision.value)
        assertEquals(settings, store.settings.value)
    }

    @Test
    fun linkedRecommendationSkipSurvivesRestartWithoutEnablingTools() = withDirectory { dir ->
        val path = dir.resolve("linked.db").toString()
        val fresh = store(path, FeaturePlatform.DESKTOP)
        fresh.createAccount(OpeningWallet(app.financialgps.domain.AccountDetails("Restored", app.financialgps.domain.AccountGroup.CASH)))
        fresh.completeLinkedOnboarding()
        assertTrue(fresh.snapshot().recommendLinkedFeatures)
        assertFalse(fresh.featureFlags.isEnabled(FeatureFlag.BUDGETS))
        runBlocking { fresh.featureFlags.finishLinkedRecommendations(emptySet()) }
        val reopened = store(path, FeaturePlatform.DESKTOP)
        assertFalse(reopened.snapshot().recommendLinkedFeatures)
        assertFalse(reopened.featureFlags.isEnabled(FeatureFlag.BUDGETS))
    }

    @Test
    fun availabilitySeparatesUserIntentSetupAndUnsupportedPlatforms() {
        fun capture(allowed: Boolean, platform: FeaturePlatform, configured: Boolean) =
            app.financialgps.domain.featureAvailability(allowed, platform.supports(FeatureFlag.NOTIFICATIONS), configured)

        assertEquals(app.financialgps.domain.FeatureAvailability.DISABLED, capture(false, FeaturePlatform.ANDROID, false))
        assertEquals(app.financialgps.domain.FeatureAvailability.SETUP_REQUIRED, capture(true, FeaturePlatform.ANDROID, false))
        assertEquals(app.financialgps.domain.FeatureAvailability.READY, capture(true, FeaturePlatform.ANDROID, true))
        assertEquals(app.financialgps.domain.FeatureAvailability.UNAVAILABLE, capture(true, FeaturePlatform.WEB, true))
    }

    private fun store(path: String, platform: FeaturePlatform) =
        FinanceStore(path, InMemoryAutomationKeys(), featurePlatform = platform)

    private fun withDirectory(test: (java.nio.file.Path) -> Unit) {
        val dir = Files.createTempDirectory("budgetbuddy-feature-policy")
        try {
            test(dir)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
