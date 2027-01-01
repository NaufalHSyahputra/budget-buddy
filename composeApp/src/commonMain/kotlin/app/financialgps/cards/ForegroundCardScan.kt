package app.financialgps.cards

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal enum class CardScanOutcome {
    UnsupportedProfile, NoHardware, NfcOff, Paused, TimedOut, Unavailable,
}

internal interface CardScanner {
    fun availability(): CardScanOutcome?
    fun openNfcSettings(): Boolean
    suspend fun scan(): CardScanOutcome
}

internal val LocalCardScanner = staticCompositionLocalOf<CardScanner?> { null }

internal suspend fun awaitCardPresentation(
    timeoutMillis: Long = 15_000,
    register: ((CardScanOutcome) -> Unit) -> (() -> Unit),
): CardScanOutcome {
    val outcome = CompletableDeferred<CardScanOutcome>()
    val release = register { outcome.complete(it) }
    return try {
        withTimeoutOrNull(timeoutMillis) { outcome.await() } ?: CardScanOutcome.TimedOut
    } finally {
        outcome.cancel()
        release()
    }
}
