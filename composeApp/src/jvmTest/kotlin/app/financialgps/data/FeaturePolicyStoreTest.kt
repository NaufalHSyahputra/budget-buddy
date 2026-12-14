package app.financialgps.data

import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.FeaturePlatform
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeaturePolicyStoreTest {
    @Test
    fun freshDefaultsFollowPlatformBeforeOnboardingAndAfterRestart() = withDirectory { dir ->
        val android = store(dir.resolve("android.db").toString(), FeaturePlatform.ANDROID)
        val desktop = store(dir.resolve("desktop.db").toString(), FeaturePlatform.DESKTOP)
        val web = store(dir.resolve("web.db").toString(), FeaturePlatform.WEB)
        assertFalse(android.settings.value.onboardingCompleted)
        assertTrue(android.featureFlags.isEnabled(FeatureFlag.OCR))
        assertTrue(android.featureFlags.isEnabled(FeatureFlag.WIDGETS))
        assertFalse(android.featureFlags.isEnabled(FeatureFlag.INBOX))
        assertFalse(android.featureFlags.isEnabled(FeatureFlag.VOICE))
        assertTrue(desktop.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        assertTrue(desktop.featureFlags.isEnabled(FeatureFlag.TIMELINE))
        assertFalse(desktop.featureFlags.isEnabled(FeatureFlag.WIDGETS))
        assertTrue(web.featureFlags.isEnabled(FeatureFlag.REPORTS))
        assertFalse(web.featureFlags.isEnabled(FeatureFlag.SYNC))
        runBlocking {
            assertFailsWith<IllegalArgumentException> { web.featureFlags.setEnabled(FeatureFlag.QWEN, true) }
        }
        assertEquals(android.featureFlags.flagsState.value,
            store(android.path.toString(), FeaturePlatform.ANDROID).featureFlags.flagsState.value)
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
        assertTrue(seed.featureFlags.isEnabled(FeatureFlag.INVESTMENTS))
        assertTrue(seed.featureFlags.isEnabled(FeatureFlag.INTELLIGENCE))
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
