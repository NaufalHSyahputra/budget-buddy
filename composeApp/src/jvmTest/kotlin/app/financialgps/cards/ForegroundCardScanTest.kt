package app.financialgps.cards

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ForegroundCardScanTest {
    @Test
    fun legacyFlagsDefaultToOffAndOptInStaysOnThisInstallation() {
        val directory = java.nio.file.Files.createTempDirectory("budgetbuddy-card-flags").toFile()
        try {
            val store = app.financialgps.data.FinanceStore(directory.resolve("ledger.db").path,
                app.financialgps.data.InMemoryAutomationKeys(), featurePlatform = app.financialgps.domain.FeaturePlatform.ANDROID)
            store.write {
                putFeatureFlag(app.financialgps.data.MINIMAL_FEATURE_DEFAULTS, 0)
                putFeatureFlag(app.financialgps.data.PLATFORM_FEATURE_DEFAULTS, 0)
            }
            val flags = store.featureFlags
            flags.reload()
            val scan = flags.flagsState.value.keys.singleOrNull { it.key == "feature_smart_card_scan_enabled" }
            kotlin.test.assertNotNull(scan, "Smart Card requires a device-local feature flag")
            assertFalse(flags.isEnabled(scan))
            val before = store.syncRevision.value
            runBlocking { flags.setEnabled(scan, true) }
            assertTrue(flags.isEnabled(scan))
            assertEquals(before, store.syncRevision.value)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun firstDetectionEndsTheSessionWithoutSendingCardData() = runBlocking {
        val polling = PollingProbe()
        val scan = async(start = CoroutineStart.UNDISPATCHED) { awaitCardPresentation(register = polling::open) }
        assertTrue(polling.registered, "Scan must start foreground polling")
        polling.notify(CardScanOutcome.UnsupportedProfile)
        polling.notify(CardScanOutcome.Paused)
        assertEquals(CardScanOutcome.UnsupportedProfile, scan.await())
        assertEquals(1, polling.releases)
    }

    @Test
    fun cancellationReleasesPollingAndOldCallbacksCannotCompleteANewSession() = runBlocking {
        val polling = PollingProbe()
        val scan = async(start = CoroutineStart.UNDISPATCHED) { awaitCardPresentation(register = polling::open) }
        assertTrue(polling.registered, "Scan must start foreground polling")
        val staleCallback = polling.notify
        scan.cancelAndJoin()
        assertEquals(1, polling.releases)
        val next = async(start = CoroutineStart.UNDISPATCHED) { awaitCardPresentation(register = polling::open) }
        staleCallback(CardScanOutcome.UnsupportedProfile)
        assertFalse(next.isCompleted)
        polling.notify(CardScanOutcome.Paused)
        assertEquals(CardScanOutcome.Paused, next.await())
        assertEquals(2, polling.releases)
    }

    @Test
    fun timeoutReleasesPolling() = runBlocking {
        val polling = PollingProbe()
        assertEquals(CardScanOutcome.TimedOut, awaitCardPresentation(10, polling::open))
        assertEquals(1, polling.releases)
    }

    private class PollingProbe {
        lateinit var notify: (CardScanOutcome) -> Unit
        val registered get() = ::notify.isInitialized
        var releases = 0
            private set

        fun open(callback: (CardScanOutcome) -> Unit): () -> Unit {
            notify = callback
            return { releases++ }
        }
    }
}
