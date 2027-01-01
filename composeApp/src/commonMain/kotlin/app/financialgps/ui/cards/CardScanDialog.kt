package app.financialgps.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.financialgps.cards.CardScanOutcome
import app.financialgps.cards.CardScanner
import app.financialgps.ui.navigation.RegisterWorkspaceModal
import app.financialgps.ui.theme.AppSpacing
import kotlin.time.TimeSource

@Composable
internal fun CardScanDialog(scanner: CardScanner, walletName: String?, onClose: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var outcome by remember(attempt) { mutableStateOf<CardScanOutcome?>(null) }
    var elapsedMillis by remember(attempt) { mutableStateOf<Long?>(null) }
    var settingsError by remember { mutableStateOf(false) }
    LaunchedEffect(scanner, attempt) {
        val start = TimeSource.Monotonic.markNow()
        outcome = scanner.scan()
        elapsedMillis = start.elapsedNow().inWholeMilliseconds
    }

    val title = if (walletName == null) "Scan cards" else "Scan a card"
    val message = when (outcome) {
        null -> "Hold one prepaid card against the back of your phone"
        CardScanOutcome.UnsupportedProfile -> "Card detected. BudgetBuddy has no verified reader for this profile."
        CardScanOutcome.NoHardware -> "This device has no NFC reader"
        CardScanOutcome.NfcOff -> "Turn on NFC in Android settings, then try again"
        CardScanOutcome.Paused -> "Scan paused when BudgetBuddy left the foreground"
        CardScanOutcome.TimedOut -> "No card detected. Adjust its position and try again."
        CardScanOutcome.Unavailable -> "The NFC reader is unavailable"
    }
    RegisterWorkspaceModal(onClose)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                if (walletName != null) Text(walletName)
                Text(message)
                if (settingsError) Text("Find NFC in Android settings")
                if (outcome == CardScanOutcome.UnsupportedProfile || outcome == CardScanOutcome.TimedOut) {
                    elapsedMillis?.let { Text("$it ms") }
                }
            }
        },
        confirmButton = {
            when (outcome) {
                null, CardScanOutcome.NoHardware -> Unit
                else -> TextButton(onClick = {
                    settingsError = false
                    attempt++
                }) {
                    Text(if (outcome == CardScanOutcome.UnsupportedProfile && walletName == null) "Scan next card" else "Try again")
                }
            }
        },
        dismissButton = {
            if (outcome == CardScanOutcome.NfcOff) {
                TextButton(onClick = { settingsError = !scanner.openNfcSettings() }) { Text("NFC settings") }
            }
            TextButton(onClick = onClose) { Text(if (outcome == null) "Cancel" else "Done") }
        },
    )
}
