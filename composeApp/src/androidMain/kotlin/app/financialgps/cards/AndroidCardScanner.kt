package app.financialgps.cards

import android.content.ActivityNotFoundException
import android.content.Intent
import android.nfc.NfcAdapter
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class AndroidCardScanner(private val activity: ComponentActivity) : CardScanner {
    private val session = Mutex()

    override fun availability(): CardScanOutcome? = try {
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        when {
            adapter == null -> CardScanOutcome.NoHardware
            !adapter.isEnabled -> CardScanOutcome.NfcOff
            else -> null
        }
    } catch (_: UnsupportedOperationException) {
        CardScanOutcome.NoHardware
    } catch (_: SecurityException) {
        CardScanOutcome.Unavailable
    }

    override fun openNfcSettings(): Boolean = try {
        activity.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    override suspend fun scan(): CardScanOutcome = withContext(Dispatchers.Main.immediate) {
        session.withLock {
            if (activity.lifecycle.currentState != Lifecycle.State.RESUMED) return@withLock CardScanOutcome.Paused
            val adapter = try {
                NfcAdapter.getDefaultAdapter(activity) ?: return@withLock CardScanOutcome.NoHardware
            } catch (_: UnsupportedOperationException) {
                return@withLock CardScanOutcome.NoHardware
            }
            try {
                if (!adapter.isEnabled) return@withLock CardScanOutcome.NfcOff
                awaitCardPresentation { complete ->
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_PAUSE) {
                            complete(CardScanOutcome.Paused)
                        }
                    }
                    activity.lifecycle.addObserver(observer)
                    try {
                        // Discovery only. Ignore the Tag object until a proven issuer adapter exists.
                        adapter.enableReaderMode(activity, { complete(CardScanOutcome.UnsupportedProfile) },
                            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null)
                    } catch (error: RuntimeException) {
                        activity.lifecycle.removeObserver(observer)
                        throw error
                    }
                    val release: () -> Unit = {
                        activity.lifecycle.removeObserver(observer)
                        adapter.disableReaderMode(activity)
                    }
                    release
                }
            } catch (_: UnsupportedOperationException) {
                CardScanOutcome.Unavailable
            } catch (_: SecurityException) {
                CardScanOutcome.Unavailable
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) {
                CardScanOutcome.Unavailable
            }
        }
    }
}
